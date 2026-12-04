plugins {
  alias(libs.plugins.kotlin.jvm)
}

dependencies {
  api(project(":core:model"))
  api(project(":core:domain"))
  implementation(libs.kotlin.compiler.embeddable)
  testImplementation(kotlin("test"))
}
