plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
    id("com.google.gms.google-services")
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

android {
    namespace = "app.vaniala.pair.android"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.vaniala.pair"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
        // Padrão: servidor de produção. Para usar o do computador: ./gradlew ... -PapiUrl=http://localhost:3000 (com `adb reverse tcp:3000 tcp:3000`).
        val apiUrl = providers.gradleProperty("apiUrl").getOrElse("https://pair-api-ozov.onrender.com")
        buildConfigField("String", "API_URL", "\"$apiUrl\"")
        // Chave pública do app no Firebase (a mesma do google-services.json; não é segredo).
        val firebaseKey = Regex("\"current_key\"\\s*:\\s*\"([^\"]+)\"")
            .find(file("google-services.json").takeIf { it.exists() }?.readText() ?: error("Falta androidApp/google-services.json: copie de google-services.json.example e preencha (veja o README)."))?.groupValues?.get(1)
            ?: error("google-services.json sem current_key")
        buildConfigField("String", "FIREBASE_API_KEY", "\"$firebaseKey\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment:1.8.5")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
}
