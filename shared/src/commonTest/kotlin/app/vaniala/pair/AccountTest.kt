package app.vaniala.pair

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest

class AccountTest {
    private class MemorySession : SessionStore {
        var value: String? = null
        override fun read() = value
        override fun write(value: String?) { this.value = value }
    }

    private val profile = """{"name":"Ana","email":"ana@exemplo.com","inviteCode":"ABCD2345","partner":null}"""
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val tokens = """{"idToken":"id1","refreshToken":"r1"}"""

    private fun account(storage: SessionStore, device: SessionStore, engine: MockEngine) =
        AccountRepository("http://teste", "chave", storage, device, engine)

    @Test
    fun loginGoesThroughFirebaseAndIsSaved() = runTest {
        val storage = MemorySession()
        val urls = mutableListOf<String>()
        val sent = mutableListOf<String>()
        val engine = MockEngine { request ->
            urls += request.url.toString()
            sent += (request.body as? TextContent)?.text.orEmpty()
            if (request.url.host == "identitytoolkit.googleapis.com") respond(tokens, headers = json) else respond(profile, headers = json)
        }
        assertNull(account(storage, MemorySession(), engine).login("ana@exemplo.com", "senha-de-teste"))
        assertTrue(sent[0].contains("\"returnSecureToken\":true"), "o Firebase só devolve tokens se isso for enviado")
        assertTrue(urls[0].contains("signInWithPassword?key=chave"))
        assertEquals("http://teste/me", urls[1])
        assertEquals("Ana", account(storage, MemorySession(), engine).profile?.name)
    }

    @Test
    fun wrongPasswordShowsFriendlyMessage() = runTest {
        val engine = MockEngine { respond("""{"error":{"code":400,"message":"INVALID_LOGIN_CREDENTIALS"}}""", HttpStatusCode.BadRequest, json) }
        val ana = account(MemorySession(), MemorySession(), engine)
        assertEquals("E-mail ou senha incorretos.", ana.login("ana@exemplo.com", "senha-errada"))
        assertNull(ana.profile)
    }

    @Test
    fun registerCreatesFirebaseAccountThenSendsTheName() = runTest {
        var named: String? = null
        val engine = MockEngine { request ->
            when {
                request.url.encodedPath.endsWith(":signUp") -> respond(tokens, headers = json)
                request.url.encodedPath == "/me" -> { named = request.body.toString(); respond(profile, headers = json) }
                else -> error("chamada inesperada")
            }
        }
        assertNull(account(MemorySession(), MemorySession(), engine).register("Ana", "ana@exemplo.com", "senha-de-teste", "senha-de-teste"))
        assertNotNull(named)
    }

    @Test
    fun expiredIdTokenIsRenewedAndRetried() = runTest {
        val storage = MemorySession()
        var meCalls = 0
        val engine = MockEngine { request ->
            when {
                request.url.host == "identitytoolkit.googleapis.com" -> respond(tokens, headers = json)
                request.url.host == "securetoken.googleapis.com" -> respond("""{"id_token":"id2","refresh_token":"r2"}""", headers = json)
                else -> if (++meCalls == 2) respond("""{"error":"venceu"}""", HttpStatusCode.Unauthorized, json) else respond(profile, headers = json)
            }
        }
        val ana = account(storage, MemorySession(), engine)
        ana.login("ana@exemplo.com", "senha-de-teste")
        assertNull(ana.refresh())
        assertTrue(storage.value!!.contains("id2"))
        assertEquals("Ana", ana.profile?.name)
    }

    @Test
    fun refusedRefreshSignsOut() = runTest {
        val storage = MemorySession()
        var logged = false
        val engine = MockEngine { request ->
            when {
                request.url.host == "identitytoolkit.googleapis.com" -> respond(tokens, headers = json)
                !logged -> { logged = true; respond(profile, headers = json) }
                request.url.host == "securetoken.googleapis.com" -> respond("""{"error":{"message":"TOKEN_EXPIRED"}}""", HttpStatusCode.BadRequest, json)
                else -> respond("""{"error":"Entre na sua conta de novo."}""", HttpStatusCode.Unauthorized, json)
            }
        }
        val ana = account(storage, MemorySession(), engine)
        ana.login("ana@exemplo.com", "senha-de-teste")
        assertEquals("Entre na sua conta de novo.", ana.refresh())
        assertNull(ana.profile)
        assertNull(storage.value)
    }

    @Test
    fun invalidDataNeverReachesTheServer() = runTest {
        val ana = account(MemorySession(), MemorySession(), MockEngine { error("não deveria chamar") })
        assertNotNull(ana.login("sem-arroba", "senha-de-teste"))
        assertNotNull(ana.register("Ana", "ana@exemplo.com", "senha-de-teste", "diferente"))
        assertNotNull(ana.connect("  "))
    }

    @Test
    fun deviceKeySurvivesLogoutAndIsDroppedWhenRefused() = runTest {
        var refuse = false
        val engine = MockEngine { request ->
            when {
                request.url.host == "identitytoolkit.googleapis.com" -> respond(tokens, headers = json)
                request.url.encodedPath == "/device" -> respond("""{"key":"chave"}""", headers = json)
                request.url.encodedPath == "/auth/device" ->
                    if (refuse) respond("""{"error":"venceu"}""", HttpStatusCode.Unauthorized, json)
                    else respond("""{"customToken":"custom"}""", headers = json)
                else -> respond(profile, headers = json)
            }
        }
        val device = MemorySession()
        val ana = account(MemorySession(), device, engine)
        ana.login("ana@exemplo.com", "senha-de-teste")
        assertNull(ana.rememberDevice())
        ana.logout()
        assertNull(ana.profile)

        val reopened = account(MemorySession(), device, engine)
        assertEquals("Ana", reopened.deviceLogin?.name)
        assertNull(reopened.loginWithDevice())
        assertEquals("Ana", reopened.profile?.name)

        reopened.logout()
        refuse = true
        assertEquals("venceu", reopened.loginWithDevice())
        assertNull(reopened.deviceLogin)
        assertNull(device.value)
    }

    @Test
    fun pushTokenIsSentOnlyWhenLoggedIn() = runTest {
        val seen = mutableListOf<String>()
        val engine = MockEngine { request ->
            seen += "${request.method.value} ${request.url.encodedPath} ${(request.body as? TextContent)?.text.orEmpty()}"
            if (request.url.host == "identitytoolkit.googleapis.com") respond(tokens, headers = json)
            else if (request.url.encodedPath == "/push-token") respond("", HttpStatusCode.NoContent)
            else respond(profile, headers = json)
        }
        val ana = account(MemorySession(), MemorySession(), engine)
        assertNull(ana.registerPush("fcm-123", "android"))
        assertTrue(seen.isEmpty(), "sem login não chama o servidor")
        assertNull(ana.login("ana@exemplo.com", "senha-de-teste"))
        seen.clear()
        assertNull(ana.registerPush("fcm-123", "android"))
        assertNull(ana.unregisterPush("fcm-123"))
        assertEquals("POST /push-token {\"token\":\"fcm-123\",\"platform\":\"android\"}", seen[0])
        assertEquals("DELETE /push-token {\"token\":\"fcm-123\"}", seen[1])
    }

    @Test
    fun calendarLoadsSavesAndDeletes() = runTest {
        val seen = mutableListOf<String>()
        val list = """[{"id":1,"title":"Viagem","day":"2026-07-01","kind":"trip","yearly":false,"next":"2026-07-01","daysUntil":3},
            {"id":2,"title":"Namoro","day":"2020-06-15","kind":"anniversary","yearly":true,"next":"2027-06-15","daysUntil":300}]"""
        val engine = MockEngine { request ->
            seen += "${request.method.value} ${request.url.encodedPath} ${(request.body as? TextContent)?.text.orEmpty()}"
            when {
                request.url.host == "identitytoolkit.googleapis.com" -> respond(tokens, headers = json)
                request.url.encodedPath == "/events" && request.method.value == "GET" -> respond(list, headers = json)
                request.url.encodedPath.startsWith("/events") && request.method.value == "DELETE" -> respond("", HttpStatusCode.NoContent)
                request.url.encodedPath.startsWith("/events") -> respond(list.removePrefix("[").substringBefore("},") + "}", HttpStatusCode.Created, json)
                else -> respond(profile, headers = json)
            }
        }
        val ana = account(MemorySession(), MemorySession(), engine)
        assertNull(ana.login("ana@exemplo.com", "senha-de-teste"))
        assertNull(ana.loadEvents())
        assertEquals(listOf("Viagem", "Namoro"), ana.events.map { it.title })
        assertEquals("Faltam 3 dias", ana.events[0].countdown)
        assertEquals(1, ana.events.upcoming()?.id)
        assertEquals("01/07/2026", ana.events[0].nextFormatted)
        assertEquals("Dê um nome para a data.", ana.saveEvent(null, "  ", "2026-07-01", EventKind.TRIP, false))
        assertNull(ana.saveEvent(null, "Viagem", "2026-07-01", EventKind.TRIP, false))
        assertTrue(seen.any { it == "POST /events {\"title\":\"Viagem\",\"day\":\"2026-07-01\",\"kind\":\"trip\",\"yearly\":false}" })
        assertNull(ana.saveEvent(2, "Namoro", "2020-06-15", EventKind.ANNIVERSARY, true))
        assertTrue(seen.any { it.startsWith("PUT /events/2 ") })
        assertNull(ana.deleteEvent(1))
        assertTrue(seen.any { it.startsWith("DELETE /events/1") })
    }

    @Test
    fun countdownTexts() {
        fun at(days: Int) = CoupleEvent(1, "x", "2026-01-01", EventKind.OTHER, false, "2026-01-01", days)
        assertEquals("Hoje!", at(0).countdown)
        assertEquals("Amanhã", at(1).countdown)
        assertEquals("Já passou", at(-3).countdown)
        assertNull(listOf(at(-3)).upcoming())
    }

    @Test
    fun hugsLoadAndSend() = runTest {
        val seen = mutableListOf<String>()
        val engine = MockEngine { request ->
            seen += "${request.method.value} ${request.url.encodedPath}"
            when {
                request.url.host == "identitytoolkit.googleapis.com" -> respond(tokens, headers = json)
                request.url.encodedPath == "/hugs" -> respond(
                    """{"sent":2,"received":3,"lastReceivedAt":"2026-12-09T12:00:00.000Z"}""", HttpStatusCode.OK, json,
                )
                else -> respond(profile, headers = json)
            }
        }
        val ana = account(MemorySession(), MemorySession(), engine)
        assertNull(ana.login("ana@exemplo.com", "senha-de-teste"))
        assertNull(ana.loadHugs())
        assertEquals(3, ana.hugs.received)
        assertNull(ana.sendHug())
        assertEquals(2, ana.hugs.sent)
        assertEquals("POST /hugs", seen.last())
    }

    @Test
    fun wishListsLoadSaveAndMarkBought() = runTest {
        val seen = mutableListOf<String>()
        val lists = """{"mine":[{"id":1,"title":"Perfume","kind":"gift","note":"o azul"}],
            "partner":[{"id":2,"title":"Paris","kind":"place","note":"","bought":false}]}"""
        val engine = MockEngine { request ->
            seen += "${request.method.value} ${request.url.encodedPath} ${(request.body as? TextContent)?.text.orEmpty()}"
            when {
                request.url.host == "identitytoolkit.googleapis.com" -> respond(tokens, headers = json)
                request.url.encodedPath == "/wishes" && request.method.value == "GET" -> respond(lists, headers = json)
                request.url.encodedPath.startsWith("/wishes") && request.method.value == "DELETE" -> respond("", HttpStatusCode.NoContent)
                request.url.encodedPath.startsWith("/wishes") -> respond("""{"id":1,"title":"x","kind":"gift","note":""}""", headers = json)
                else -> respond(profile, headers = json)
            }
        }
        val ana = account(MemorySession(), MemorySession(), engine)
        assertNull(ana.login("ana@exemplo.com", "senha-de-teste"))
        assertNull(ana.loadWishes())
        assertNull(ana.wishes.mine[0].bought, "a minha lista não tem marca de comprado")
        assertEquals(false, ana.wishes.partner[0].bought)
        assertEquals(WishKind.PLACE, ana.wishes.partner[0].kind)
        assertEquals("Escreva o que você quer.", ana.saveWish(null, " ", WishKind.GIFT, ""))
        assertNull(ana.saveWish(null, "Perfume", WishKind.GIFT, "o azul"))
        assertTrue(seen.any { it == "POST /wishes {\"title\":\"Perfume\",\"kind\":\"gift\",\"note\":\"o azul\"}" })
        assertNull(ana.setBought(2, true))
        assertTrue(seen.any { it == "POST /wishes/2/bought {\"bought\":true}" })
        assertNull(ana.deleteWish(1))
    }
}
