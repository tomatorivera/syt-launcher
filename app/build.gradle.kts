plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "tomatorivera.syt.launcher"
    // Solo afecta la compilación: lo exigen las bibliotecas de Compose. La app sigue apuntando a Android 13.
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "tomatorivera.syt.launcher"
        minSdk = 33
        targetSdk = 33
        versionCode = 1
        versionName = "0.1.0"
    }

    // La versión diaria se firma con la clave de release, que llega por variables de entorno
    // (en CI, desde los secretos de GitHub). Sin ellas, el release queda sin firmar.
    val keystorePath = providers.environmentVariable("SYT_KEYSTORE_PATH").orNull
    val releaseSigning = keystorePath?.let {
        signingConfigs.create("release") {
            storeFile = file(it)
            storePassword = providers.environmentVariable("SYT_KEYSTORE_PASSWORD").get()
            keyAlias = providers.environmentVariable("SYT_KEY_ALIAS").get()
            keyPassword = providers.environmentVariable("SYT_KEYSTORE_PASSWORD").get()
        }
    }

    buildTypes {
        release {
            signingConfig = releaseSigning
            buildConfigField("String", "LOG_TAG", "\"syt\"")
        }
        // Versión de prueba: se instala aparte de la diaria, con datos separados (ver docs/adr/0005).
        debug {
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            buildConfigField("String", "LOG_TAG", "\"syt-dev\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Tests de integración en la PC con Robolectric, sin celular ni emulador (ver docs/agents/workflow.md).
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// AGP only creates unit tests for the debug variant by default. The release ones check what the daily build lacks.
androidComponents {
    beforeVariants(selector().withBuildType("release")) { variant ->
        variant.hostTests["UnitTest"]?.enable = true
    }
}

dependencies {
    implementation(project(":rules"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)

    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
