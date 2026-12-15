import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

// Build date for the diagnostic report. A value source (not a plain call) so Gradle's configuration cache
// notices when the formatted date changes and doesn't keep serving an old one.
abstract class BuildDate : ValueSource<String, BuildDate.Params> {
    interface Params : ValueSourceParameters {
        val pattern: Property<String>
    }

    override fun obtain(): String = DateTimeFormatter.ofPattern(parameters.pattern.get()).format(ZonedDateTime.now())
}

fun buildDate(pattern: String): String = providers.of(BuildDate::class) {
    parameters.pattern.set(pattern)
}.get()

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
            // Exact time: the daily build comes from CI and is built once per release.
            buildConfigField("String", "BUILD_DATE", "\"${buildDate("yyyy-MM-dd HH:mm")}\"")
        }
        // Versión de prueba: se instala aparte de la diaria, con datos separados (ver docs/adr/0005).
        debug {
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            buildConfigField("String", "LOG_TAG", "\"syt-dev\"")
            // Day resolution, so the build cache isn't broken on every compilation.
            buildConfigField("String", "BUILD_DATE", "\"${buildDate("yyyy-MM-dd")}\"")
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
