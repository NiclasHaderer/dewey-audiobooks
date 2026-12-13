plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

dependencies {
    implementation(project(":openapi"))
    implementation(project(":auth-models"))
    implementation(project(":argon2"))

    implementation(libs.kotlin.logging)

    // Ktor
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.server.resources)
    implementation(libs.ktor.server.data.conversion)
    implementation(libs.ktor.server.auth)
    implementation(libs.ktor.server.auth.jvm)
    implementation(libs.ktor.server.auth.jwt)

    // Security
    implementation(libs.java.jwt)
}
