plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
}

android {
    namespace = "dev.depish.money_time.data"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        // Lowest of the two app modules, so the phone app can consume this library too.
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    api(libs.room.runtime)
    api(libs.room.ktx)
    ksp(libs.room.compiler)
    api(libs.kotlinx.coroutines.android)
    // The sync lives here so the watch and the phone run the exact same protocol.
    api(libs.play.services.wearable)
    // Only for the shared category icon mapping: it returns an ImageVector but is not @Composable,
    // so this module still needs no Compose compiler plugin.
    api(platform(libs.compose.bom))
    api(libs.ui.graphics)
    api(libs.material.icons.extended)
    implementation(libs.kotlinx.coroutines.play.services)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
