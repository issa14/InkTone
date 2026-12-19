plugins {
    id("inktone.android.library")
    alias(libs.plugins.kotlin.serialization)
}

// Edge TTS, moteur cloud optionnel (ADR-024) : API Microsoft non officielle, embarquée
// dans la seule variante `complete` de l'app, jamais dans `play` (ADR-035).
android {
    namespace = "com.inktone.infrastructure.tts.edge"

    // Les tests JVM du client appellent android.util.Log sur leurs chemins d'erreur.
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    // Client WebSocket Bing sur OkHttp brut, comme infrastructure/sync et infrastructure/opds.
    implementation(libs.okhttp)
    // État du service Edge publié à distance.
    implementation(libs.kotlinx.serialization.json)

    // Protocole WebSocket, authentification et nouvelles tentatives testés sans réseau réel.
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(project(":core:testing"))

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(project(":core:testing"))
}
