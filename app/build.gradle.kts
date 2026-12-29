// Build date for the diagnostic report: the time of the HEAD commit, so it is the same for every build of a commit
// and never invalidates the configuration cache between commits. Reads the commit through a provider (cache-safe).
fun headCommitDate(format: String): String =
    providers.exec {
        commandLine("git", "log", "-1", "--format=$format")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().ifEmpty { "desconocida" }

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// The schema of every version is exported to the repo: each change needs a migration with its test (docs/adr/0006).
room {
    schemaDirectory("$projectDir/schemas")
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
        versionCode = 2
        versionName = "0.2.0"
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
            // How long a loosening change waits (RF-52, RF-85).
            buildConfigField("long", "CHANGE_DELAY_MINUTES", "1440L")
            // Exact commit time, with its time zone offset (%cI is ISO 8601).
            buildConfigField("String", "BUILD_DATE", "\"${headCommitDate("%cI")}\"")
        }
        // Versión de prueba: se instala aparte de la diaria, con datos separados (ver docs/adr/0005).
        debug {
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            buildConfigField("String", "LOG_TAG", "\"syt-dev\"")
            buildConfigField("long", "CHANGE_DELAY_MINUTES", "1L")
            // Commit day only, so the test build doesn't change its inputs on every commit of the same day.
            buildConfigField("String", "BUILD_DATE", "\"${headCommitDate("%cs")}\"")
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

    // The migration tests (Robolectric) read the exported schemas from the debug build's assets; the release build
    // doesn't include them.
    sourceSets.getByName("debug").assets.directories.add("$projectDir/schemas")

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
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)

    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.room.testing)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
