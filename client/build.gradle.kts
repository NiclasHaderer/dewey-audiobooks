plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

dependencies {
    api(project(":openapi-models"))
    api(libs.ktor.client.core)
    implementation(libs.ktor.client.java)
    implementation(libs.kotlin.reflect)
}
