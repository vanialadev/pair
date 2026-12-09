package app.vaniala.pair

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class EventKind(val title: String, val emoji: String, val repeatsByDefault: Boolean) {
    @SerialName("anniversary") ANNIVERSARY("Aniversário de namoro/casamento", "💍", true),
    @SerialName("birthday") BIRTHDAY("Aniversário", "🎂", true),
    @SerialName("trip") TRIP("Viagem", "✈️", false),
    @SerialName("other") OTHER("Outra data", "📅", false),
}

/** Uma data do casal. [next] e [daysUntil] vêm prontos do servidor (já no horário do Brasil). */
@Serializable
data class CoupleEvent(
    val id: Int,
    val title: String,
    val day: String,
    val kind: EventKind,
    val yearly: Boolean,
    val next: String,
    val daysUntil: Int,
) {
    /** "Hoje!", "Amanhã", "Faltam 12 dias" ou "Já passou". */
    val countdown: String
        get() = when {
            daysUntil < 0 -> "Já passou"
            daysUntil == 0 -> "Hoje!"
            daysUntil == 1 -> "Amanhã"
            else -> "Faltam $daysUntil dias"
        }

    /** 2026-06-15 → 15/06/2026 */
    val nextFormatted: String get() = formatDay(next)
}

fun formatDay(day: String): String = day.split("-").let { if (it.size == 3) "${it[2]}/${it[1]}/${it[0]}" else day }

/** A data que vai para a home: a próxima que ainda não passou. */
fun List<CoupleEvent>.upcoming(): CoupleEvent? = filter { it.daysUntil >= 0 }.minByOrNull { it.daysUntil }
