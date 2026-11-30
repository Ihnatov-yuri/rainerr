// Code the phone app and the watch app share: the forecast models, the Open-Meteo and MET Norway
// clients, the domain logic that turns a forecast into what is shown, and the weather icons.
// Nothing here knows about screens, widgets or where the settings are stored.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.rainerr.weather.core"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Fixtures.kt and the recorded API responses, used by the tests here and the app's screenshot tests.
    testFixtures {
        enable = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    // The parsers take kotlinx JSON objects, so the library is part of this module's API.
    api(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
