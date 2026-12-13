plugins {
    kotlin("jvm")
    id("dewey.native-library")
}

nativeLibrary {
    libraryName = "tag_c"
    header = "taglib/bindings/c/tag_c.h"
    bindingsPackage = "io.dewey.taglib.ffi"
    bindingsClass = "TagLibC"
}

dependencies {
    implementation(project(":native-loader"))
}
