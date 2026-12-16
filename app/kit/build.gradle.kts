import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.android.library)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
}

android {
  namespace = "bot.charlies.androiddesign.preview.kit"
  compileSdk {
    version =
      release(37) {
        minorApiLevel = 1
      }
  }

  defaultConfig { minSdk = 34 }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  testOptions { unitTests { isReturnDefaultValues = true } }

  lint {
    abortOnError = true
    warningsAsErrors = false
  }
}

composeCompiler { includeSourceInformation = true }

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
  api(project(":core:model"))
  api(project(":core:domain"))
  api(platform(libs.androidx.compose.bom))
  api(libs.androidx.compose.ui)
  api(libs.androidx.compose.foundation)
  api(libs.androidx.compose.material3)
  api(libs.androidx.compose.material3.navigation.suite)
  api(libs.androidx.compose.material.icons.core)
  api(libs.androidx.navigationevent)
  api(libs.androidx.navigationevent.compose)
  api(libs.androidx.navigation3.runtime)
  api(libs.androidx.navigation3.ui)
  api(libs.androidx.adaptive)
  api(libs.androidx.adaptive.layout)
  api(libs.androidx.adaptive.navigation3)
  api(libs.androidx.wear.compose.foundation)
  api(libs.androidx.wear.compose.material3)
  api(libs.androidx.wear.compose.navigation3)
  api(libs.material.kolor)
  api(libs.kotlinx.coroutines.android)
  api(libs.kotlinx.serialization.json)

  testImplementation(libs.junit4)
}
