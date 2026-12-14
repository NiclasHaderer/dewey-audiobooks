plugins {
    kotlin("jvm")
    id("dewey.native-library")
}

nativeLibrary {
    libraryName = "argon2"
    header = "argon2/include/argon2.h"
    bindingsPackage = "io.dewey.argon2.ffi"
    bindingsClass = "Argon2C"
}

dependencies {
    implementation(project(":native-loader"))
}
