# Pair

App para casais. Plano completo em [ROADMAP.md](ROADMAP.md).

## Estrutura
- `backend/`: Node (contas, casal)
- `shared/`: Kotlin Multiplatform (login, validações, cartas, favoritas)
- `androidApp/`: Jetpack Compose
- `iosApp/`: SwiftUI

## Rodar no computador
Backend (o login é do Firebase; o servidor confere o token e guarda o casal):

    cd backend && npm install && cp -n .env.example .env && npm run dev

Android com cabo (o `adb reverse` faz o celular enxergar o backend):

    adb reverse tcp:3000 tcp:3000
    ./gradlew :androidApp:installDebug

iOS: abra `iosApp/iosApp.xcodeproj` e rode o esquema `Pair` no simulador.

Para apontar para um servidor publicado: `-PapiUrl=https://...` no Android e `API_URL` nos Build Settings do iOS.

## Testes
    cd backend && npm test
    ./gradlew :shared:testDebugUnitTest :shared:iosSimulatorArm64Test

## Configuração do Firebase (não vai para o git)
Estes arquivos ficam só no seu computador (estão no `.gitignore`). Ao clonar o projeto, copie os modelos e preencha com os dados do console do Firebase:
- `androidApp/google-services.json` ← de `google-services.json.example`
- `iosApp/iosApp/GoogleService-Info.plist` ← de `GoogleService-Info.plist.example` (não é usado na compilação, só guardado)
- `iosApp/Firebase.xcconfig` ← de `Firebase.xcconfig.example` (chave da API e ids do app iOS)
- `backend/.env` ← de `.env.example`; a chave de serviço (`FIREBASE_SERVICE_ACCOUNT`) fica só aí e no Render, nunca em arquivo do projeto.

## Qual servidor os apps usam
Por padrão, o de produção (`https://pair-api-ozov.onrender.com`). Para usar o do computador (`cd backend && npm start`):
- Android: `./gradlew :androidApp:assembleDebug -PapiUrl=http://localhost:3000` e `adb reverse tcp:3000 tcp:3000`.
- iOS: troque `API_URL` por `http://localhost:3000` nas configurações do alvo Pair, no Xcode.
