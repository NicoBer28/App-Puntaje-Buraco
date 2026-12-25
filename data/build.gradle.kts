import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Capa de datos: implementa los repositorios del dominio con Firestore, DataStore y LiteRT.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val propiedadesLocales: Properties? = rootProject.file("local.properties").takeIf { it.exists() }?.let { archivo ->
    Properties().apply { archivo.inputStream().use(::load) }
}

/** Un valor que se indica con -P<nombre>=... o con esa misma clave en local.properties (que no se versiona). */
fun propiedadLocal(nombre: String): String? =
    providers.gradleProperty(nombre).orNull ?: propiedadesLocales?.getProperty(nombre)

/** El valor como literal de Java para un campo de BuildConfig, o null si no está. */
fun comoCampo(valor: String?): String = valor?.let { "\"$it\"" } ?: "null"

// Host de los emuladores de Firebase para el build de debug (ver docs/ARQUITECTURA.md), por ejemplo
// emuladoresFirebase=10.0.2.2. Sin él, la app usa el proyecto real.
val hostEmuladores: String? = propiedadLocal("emuladoresFirebase")

// Adónde se mandan las fotos para reentrenar el detector (ver scripts/envio-fotos/README.md). Sin
// las dos, la app no envía nada y la opción no aparece en Configuración.
val urlEnvioFotos: String? = propiedadLocal("urlEnvioFotos")
val claveEnvioFotos: String? = propiedadLocal("claveEnvioFotos")

android {
    namespace = "com.example.puntajeburaco20.data"
    compileSdk = 37

    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")
        buildConfigField("String", "HOST_EMULADORES", "null")
        buildConfigField("String", "URL_ENVIO_FOTOS", comoCampo(urlEnvioFotos))
        buildConfigField("String", "CLAVE_ENVIO_FOTOS", comoCampo(claveEnvioFotos))
    }

    buildTypes {
        debug {
            buildConfigField("String", "HOST_EMULADORES", comoCampo(hostEmuladores))
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    api(project(":domain"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.work.runtime.ktx)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)

    implementation(libs.litert)

    testImplementation(libs.junit)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}
