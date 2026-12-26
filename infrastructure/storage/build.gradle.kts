plugins {
    id("inktone.android.library")
}

android {
    namespace = "com.inktone.infrastructure.storage"
}

dependencies {
    implementation(libs.androidx.core.ktx)
    // Archives .tar.bz2 et .tar.gz des dictionnaires StarDict.
    implementation(libs.commons.compress)
    // Archives .tar.xz de FreeDict.
    implementation(libs.xz)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
