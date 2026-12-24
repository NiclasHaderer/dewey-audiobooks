plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
    alias(libs.plugins.shadow)
    application
    // Bundles third-party-licenses.json into the jar for the /api/licenses endpoint
    id("dewey.license-report")
}

application {
    // :taglib reaches TagLib through the FFM API, which needs native access granted.
    applicationDefaultJvmArgs = listOf("-Dio.ktor.development=true", "--enable-native-access=ALL-UNNAMED")
    mainClass.set("io.dewey.server.ApplicationKt")
    tasks.run.get().workingDir = rootProject.projectDir
}

// Shadow task depends on Jar task, so these configs are reflected for Shadow as well
tasks.jar {
    manifest.attributes["Main-Class"] = "io.dewey.server.ApplicationKt"
    manifest.attributes["Enable-Native-Access"] = "ALL-UNNAMED"
}

tasks.shadowJar {
    archiveFileName = "dewey.jar"
    // Hoplite's config parsers, Exposed's factories and the webp reader come from ServiceLoader, so their
    // META-INF/services entries must be concatenated, which needs the duplicates kept.
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    mergeServiceFiles()
}

dependencies {
    // Other projects
    implementation(project(":openapi"))
    implementation(project(":auth"))
    implementation(project(":auth-models"))

    // Metadata
    implementation(libs.jsoup)

    // Lets ImageIO read webp covers
    runtimeOnly(libs.imageio.webp)
    // Reads how a photo has to be turned
    implementation(libs.imageio.metadata)

    // Database
    implementation(libs.bundles.exposed)
    // Drivers
    implementation(libs.sqlite.jdbc)
    implementation(libs.hikaricp)

    // JWT
    implementation(libs.java.jwt)

    // Config
    implementation(libs.bundles.hoplite)

    // Serialization
    implementation(libs.kotlinx.serialization.json)

    // Dependency Injection
    implementation(libs.koin.ktor)

    // Audio file processing
    implementation(project(":taglib"))
    // Folder watching
    implementation(libs.directory.watcher)
    // Search
    implementation(libs.fuzzywuzzy)
    // Logging
    implementation(libs.kotlin.logging)
    implementation(libs.slf4j.jdk14)
    // Scheduler
    implementation(libs.cron.utils)

    // Ktor
    implementation(libs.ktor.server.compression)
    implementation(libs.ktor.server.partial.content)
    implementation(libs.ktor.server.data.conversion)
    implementation(libs.ktor.server.call.logging)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.content.negotiation.jvm)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.ktor.server.core.jvm)
    implementation(libs.ktor.server.auth.jvm)
    implementation(libs.ktor.server.auth.jwt)
    implementation(libs.ktor.server.host.common.jvm)
    implementation(libs.ktor.server.resources)
    implementation(libs.ktor.server.websockets.jvm)
    implementation(libs.ktor.server.netty.jvm)
    implementation(libs.ktor.client.core.jvm)
    implementation(libs.ktor.client.okhttp)

    // Openapi
    implementation(libs.swagger.models)
    // Tests
    testImplementation(libs.ktor.server.test.host)
    testImplementation(project(":client"))
}

tasks.test {
    systemProperty("java.util.logging.config.file", file("src/main/resources/logging.properties").absolutePath)
}

tasks.register<JavaExec>("generateClients") {
    group = "build"
    description = "Regenerates the Kotlin and TypeScript API clients from the current routes"
    mainClass.set("io.dewey.server.GenerateClientsKt")
    classpath = sourceSets["main"].runtimeClasspath
    workingDir = rootProject.projectDir
}
