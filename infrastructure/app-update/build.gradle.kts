plugins {
    id("inktone.android.library")
    alias(libs.plugins.kotlin.serialization)
}

// Mise à jour depuis les releases GitHub (ADR-037), embarquée dans la seule variante
// `complete` : Google Play interdit à une app de se mettre à jour hors du Store.
android {
    namespace = "com.inktone.infrastructure.appupdate"
}

dependencies {
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    // FileProvider : l'installateur du système lit l'APK téléchargé.
    implementation("androidx.core:core-ktx:1.13.1")

    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
}
