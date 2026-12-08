import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

// The maintainer's signing key lives outside the repository (`~/.margin/keystore.properties`).
// Without it (anyone else, or CI), debug builds use Android's own debug key and release builds stay unsigned.
val marginKeystore: Properties? = file("${System.getProperty("user.home")}/.margin/keystore.properties")
  .takeIf { it.exists() }
  ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }

android {
  namespace = "app.margin"
  compileSdk = 37
  defaultConfig {
    applicationId = "app.margin"
    minSdk = 34
    targetSdk = 37
    versionCode = 1
    versionName = "0.1.0"
  }

  signingConfigs {
    if (marginKeystore != null) {
      create("margin") {
        storeFile = file(marginKeystore.getProperty("storeFile"))
        storePassword = marginKeystore.getProperty("storePassword")
        keyAlias = marginKeystore.getProperty("keyAlias")
        keyPassword = marginKeystore.getProperty("keyPassword")
      }
    }
  }

  buildTypes {
    release {
      // Shrunk and optimised by R8, which also strips debug information
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfigs.findByName("margin")?.let { signingConfig = it }
    }
    debug {
      signingConfigs.findByName("margin")?.let { signingConfig = it }
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = false
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  implementation(project(":core"))

  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  // Background retries of waiting notes
  implementation(libs.androidx.work.runtime)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)
}
