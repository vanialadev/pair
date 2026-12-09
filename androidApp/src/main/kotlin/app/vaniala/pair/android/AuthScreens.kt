package app.vaniala.pair.android

import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.launch

private enum class AuthStep { LOGIN, REGISTER, FORGOT }

@Composable
fun AuthFlow(model: AppModel) {
    var step by rememberSaveable { mutableStateOf(AuthStep.LOGIN) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmation by rememberSaveable { mutableStateOf("") }
    var sent by rememberSaveable { mutableStateOf(false) }
    val go = { next: AuthStep ->
        step = next
        sent = false
    }
    BackHandler(enabled = step != AuthStep.LOGIN) { go(AuthStep.LOGIN) }

    Page {
        Text("Pair", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        when (step) {
            AuthStep.LOGIN -> {
                val device = model.deviceLogin
                val activity = LocalContext.current as FragmentActivity
                val scope = rememberCoroutineScope()
                var deviceError by remember { mutableStateOf<String?>(null) }
                if (device != null && hasBiometrics(activity)) {
                    Button(
                        onClick = { askBiometrics(activity) { scope.launch { deviceError = model.loginWithDevice() } } },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Entrar como ${device.name} com digital ou rosto") }
                }
                deviceError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Field(email, { email = it }, "E-mail", KeyboardType.Email)
                Field(password, { password = it }, "Senha", KeyboardType.Password)
                ActionButton("Entrar") { model.login(email, password) }
                TextButton(onClick = { go(AuthStep.FORGOT) }) { Text("Esqueci minha senha") }
                TextButton(onClick = { go(AuthStep.REGISTER) }) { Text("Criar conta") }
            }
            AuthStep.REGISTER -> {
                Field(name, { name = it }, "Seu nome")
                Field(email, { email = it }, "E-mail", KeyboardType.Email)
                Field(password, { password = it }, "Senha (8+ caracteres)", KeyboardType.Password)
                Field(confirmation, { confirmation = it }, "Repita a senha", KeyboardType.Password)
                ActionButton("Criar conta") { model.register(name, email, password, confirmation) }
                TextButton(onClick = { go(AuthStep.LOGIN) }) { Text("Já tenho conta") }
            }
            AuthStep.FORGOT -> {
                Field(email, { email = it }, "E-mail", KeyboardType.Email)
                ActionButton("Enviar link") {
                    model.forgotPassword(email).also { sent = it == null }
                }
                if (sent) Text("Se existir uma conta com esse e-mail, o link chega em instantes.")
                TextButton(onClick = { go(AuthStep.LOGIN) }) { Text("Voltar ao login") }
            }
        }
    }
}

/** Há digital ou rosto cadastrado e o Android deixa os apps usarem. */
fun hasBiometrics(context: android.content.Context): Boolean =
    BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

/** Pede digital ou rosto; o PIN do aparelho serve de reserva. */
private fun askBiometrics(activity: FragmentActivity, onSuccess: () -> Unit) {
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
        },
    )
    prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder()
            .setTitle("Entrar no Pair")
            .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
            .build(),
    )
}

/** App com sessão salva, esperando a digital ou o rosto. */
@Composable
fun LockScreen(model: AppModel) {
    val activity = LocalContext.current as FragmentActivity
    val unlock = { askBiometrics(activity) { model.unlock() } }
    LaunchedEffect(Unit) { unlock() }
    Page {
        Text("Oi, ${model.profile?.name.orEmpty()}!", style = MaterialTheme.typography.headlineMedium)
        Button(onClick = unlock, modifier = Modifier.fillMaxWidth()) { Text("Entrar com digital ou rosto") }
        TextButton(onClick = { model.logout() }) { Text("Entrar com e-mail e senha") }
    }
}
