package app.vaniala.pair

/** Devolvem a mensagem de erro, ou null se está tudo certo. */
object Validators {
    private val emailPattern = Regex("""^[^@\s]+@[^@\s]+\.[^@\s]+$""")

    fun email(value: String): String? =
        if (emailPattern.matches(value.trim())) null else "Digite um e-mail válido."

    fun password(value: String): String? =
        if (value.length >= 8) null else "A senha precisa ter pelo menos 8 caracteres."

    fun register(name: String, email: String, password: String, confirmation: String): String? = when {
        name.isBlank() -> "Digite seu nome."
        else -> email(email) ?: password(password)
            ?: if (password == confirmation) null else "As senhas não são iguais."
    }
}
