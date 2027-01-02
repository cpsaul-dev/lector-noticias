import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.ksp)
  alias(libs.plugins.room)
  alias(libs.plugins.kover)
}

val stage = providers.gradleProperty("noticias.stage").getOrElse("final")

room {
  schemaDirectory("$projectDir/schemas")
}

android {
  namespace = "dev.cpsaul.noticias"
  compileSdk { version = release(37) { minorApiLevel = 2 } }

  // Para compilar las voces de Sapere (rust/voces).
  ndkVersion = "28.2.13676358"

  defaultConfig {
    applicationId = "dev.cpsaul.noticias"
    minSdk = 34
    targetSdk = 37
    versionCode = 127
    versionName = "2.12.1"
    versionNameSuffix = if (stage == "final") null else "-$stage"
    buildConfigField("String", "STAGE", "\"$stage\"")
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    // Librerías nativas de la voz natural (sherpa-onnx): solo móviles de 64 bits y el emulador.
    ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
  }

  val keystorePropsFile = rootProject.file("keystore.properties")
  val releaseStoreFile = System.getenv("RELEASE_STORE_FILE")
    ?: if (keystorePropsFile.exists()) {
      Properties().apply { keystorePropsFile.inputStream().use { load(it) } }.getProperty("storeFile")
    } else null

  signingConfigs {
    if (!releaseStoreFile.isNullOrBlank()) {
      val props = Properties().apply {
        if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
      }
      create("release") {
        storeFile = file(releaseStoreFile)
        storePassword = System.getenv("RELEASE_STORE_PASSWORD") ?: props.getProperty("storePassword")
        keyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: props.getProperty("keyAlias")
        keyPassword = System.getenv("RELEASE_KEY_PASSWORD") ?: props.getProperty("keyPassword")
      }
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (!releaseStoreFile.isNullOrBlank()) {
        signingConfig = signingConfigs.getByName("release")
      }
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
    }
  }

  packaging {
    // ML Kit Translation: 16 MB por arquitectura. Solo para móviles; en el emulador no traduce en el móvil.
    jniLibs.excludes += "lib/x86_64/libtranslate_jni.so"
  }

  sourceSets {
    getByName("test").assets.directories.add("$projectDir/schemas")
  }
}

kover {
  reports {
    filters {
      includes {
        packages(
          "dev.cpsaul.noticias.domain.engine",
          "dev.cpsaul.noticias.data.remote",
          "dev.cpsaul.noticias.ai"
        )
      }
    }
    verify {
      rule("Target packages coverage >= 70% (Ola 1 baseline)") {
        bound { minValue = 70 }
      }
    }
  }
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.appcompat)
  implementation(libs.androidx.browser)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material3.navigation.suite)

  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.room.ktx)
  ksp(libs.androidx.room.compiler)

  implementation(libs.androidx.work.runtime)
  implementation(libs.androidx.profileinstaller)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.jsoup)
  implementation(libs.okhttp)
  implementation(libs.conectoria.client)
  implementation(libs.sherpa.onnx)
  implementation(libs.commons.compress)
  implementation(libs.mlkit.translate)

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.turbine)
  testImplementation(libs.okhttp.mockwebserver)
  testImplementation(libs.androidx.room.testing)
  testImplementation(libs.robolectric)
  testImplementation(libs.androidx.test.core)
  testImplementation(libs.androidx.test.ext.junit)
  // Robolectric: la app arrancada en la JVM, con Compose, Room y WorkManager de verdad.
  testImplementation(platform(libs.androidx.compose.bom))
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.work.testing)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  testImplementation("org.json:json:20260814")
}

// Traza completa de los tests que fallan en el registro de la CI (no se pueden bajar los informes).
tasks.withType<Test>().configureEach {
  testLogging {
    events("failed")
    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
  }
}

/** Compila el motor de voces de Sapere (Rust). Cargo ya sabe qué está al día. Solo ARM de 64 bits: en el emulador lee la voz de siempre. */
abstract class CargoBuild : DefaultTask() {
  @get:Input abstract val linker: Property<String>
  @get:Internal abstract val crate: DirectoryProperty
  @get:OutputDirectory abstract val libraries: DirectoryProperty
  @get:Inject abstract val exec: ExecOperations

  init {
    outputs.upToDateWhen { false }
  }

  @TaskAction
  fun build() {
    val target = "aarch64-linux-android"
    val folder = crate.get().asFile
    // Los errores de Rust llevan la ruta del código: sin esto saldría la carpeta de quien compila.
    val home = System.getProperty("user.home")
    val cargo = System.getenv("CARGO_HOME") ?: "$home/.cargo"
    exec.exec {
      workingDir = folder
      environment("CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER", linker.get())
      environment("CARGO_ENCODED_RUSTFLAGS", "--remap-path-prefix=$home=/home\u001f--remap-path-prefix=$cargo=/cargo")
      commandLine("cargo", "build", "--locked", "--release", "--target", target)
    }
    folder.resolve("target/$target/release/libvoces.so")
      .copyTo(libraries.get().asFile.resolve("arm64-v8a/libvoces.so"), overwrite = true)
  }
}

val cargoBuild = tasks.register<CargoBuild>("cargoBuild") {
  val host = if (System.getProperty("os.name").startsWith("Mac")) "darwin-x86_64" else "linux-x86_64"
  linker = androidComponents.sdkComponents.ndkDirectory.map {
    it.file("toolchains/llvm/prebuilt/$host/bin/aarch64-linux-android34-clang").asFile.path
  }
  crate = rootProject.layout.projectDirectory.dir("rust/voces")
  libraries = layout.buildDirectory.dir("rust")
}

androidComponents.onVariants { variant ->
  variant.sources.jniLibs?.addGeneratedSourceDirectory(cargoBuild, CargoBuild::libraries)
}
