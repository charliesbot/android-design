import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.tasks.compile.JavaCompile
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

require(JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_21)) {
  "android-design-preview requires Java 21 or newer (running on Java ${JavaVersion.current()}). Set JAVA_HOME to JDK 21+ or Android Studio's JBR."
}

plugins {
  alias(libs.plugins.kotlin.jvm) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.kotlin.serialization) apply false
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.library) apply false
  alias(libs.plugins.spotless)
}

spotless {
  kotlin {
    target("**/*.kt")
    targetExclude("**/build/**", ".gradle/**")
    ktfmt().googleStyle()
  }
  kotlinGradle {
    target("**/*.gradle.kts")
    targetExclude("**/build/**", ".gradle/**")
    ktfmt().googleStyle()
  }
}

subprojects {
  plugins.withId("org.jetbrains.kotlin.jvm") {
    // Layoutlib requires Java 21 bytecode; all other JVM modules stay on Java 17 so Android
    // modules (:kit, :host) can consume :core:model and :core:domain cleanly.
    val isRender = path == ":render"
    val javaVersion = if (isRender) JavaVersion.VERSION_21 else JavaVersion.VERSION_17
    val releaseVersion = if (isRender) 21 else 17
    val kotlinJvmTarget = if (isRender) JvmTarget.JVM_21 else JvmTarget.JVM_17

    extensions.configure<JavaPluginExtension> {
      sourceCompatibility = javaVersion
      targetCompatibility = javaVersion
    }
    tasks.withType<JavaCompile>().configureEach { options.release.set(releaseVersion) }
    extensions.configure<KotlinJvmProjectExtension> {
      compilerOptions {
        jvmTarget.set(kotlinJvmTarget)
        freeCompilerArgs.add("-Xjdk-release=$releaseVersion")
      }
    }

    dependencies {
      add("testImplementation", platform(rootProject.libs.junit.bom))
      add("testImplementation", kotlin("test"))
      add("testRuntimeOnly", "org.junit.platform:junit-platform-launcher")
    }

    tasks.withType<Test>().configureEach {
      useJUnitPlatform()
      testLogging { events("failed") }
    }
  }
}
