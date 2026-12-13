// Builds the shared library defined by the module's native/CMakeLists.txt for the host and bundles it as a resource at
// native/<os>-<arch>/, where io.dewey.nativeloader.NativeLoader finds it. CI drops every other target it builds into
// the same directory.

interface NativeLibraryExtension {
    /** The CMake target, which is also the name NativeLoader.load is called with. */
    val libraryName: Property<String>

    /** The C header the FFM bindings are generated from, relative to native/. */
    val header: Property<String>

    val bindingsPackage: Property<String>
    val bindingsClass: Property<String>
}

val nativeLibrary = extensions.create<NativeLibraryExtension>("nativeLibrary")

val hostTarget =
    run {
        val os = System.getProperty("os.name").lowercase()
        val arch = System.getProperty("os.arch").lowercase()
        val osName =
            when {
                os.startsWith("mac") || os.startsWith("darwin") -> "macos"
                os.startsWith("win") -> "windows"
                os.startsWith("linux") -> "linux"
                else -> throw GradleException("Unsupported OS for the native build: $os")
            }
        val archName =
            when (arch) {
                "aarch64", "arm64" -> "arm64"
                "x86_64", "amd64" -> "x64"
                else -> throw GradleException("Unsupported architecture for the native build: $arch")
            }
        "$osName-$archName"
    }

val nativeSourceDir = layout.projectDirectory.dir("native")
val nativeBuildDir = layout.buildDirectory.dir("native/$hostTarget")
val nativeResourceDir = layout.buildDirectory.dir("nativeResources")
val cmakeExecutable = providers.gradleProperty("cmake").orElse("cmake")

// CI and Docker build every platform's library in its own job or stage and drop it into nativeResources, so the
// steps that only consume them skip CMake, and with it the submodule checkout.
val prebuiltNatives = providers.gradleProperty("prebuiltNatives").isPresent

val cmakeConfigureNativeHost =
    tasks.register<Exec>("cmakeConfigureNativeHost") {
        description = "Configures the CMake build of the native library for the host platform."
        group = "native"
        enabled = !prebuiltNatives
        inputs.file(nativeSourceDir.file("CMakeLists.txt"))
        outputs.dir(nativeBuildDir)
        executable = cmakeExecutable.get()
        args(
            "-S",
            nativeSourceDir.asFile.absolutePath,
            "-B",
            nativeBuildDir.get().asFile.absolutePath,
            "-DCMAKE_BUILD_TYPE=Release",
        )
    }

val buildNativeHost =
    tasks.register<Exec>("buildNativeHost") {
        description = "Builds the native library for the host platform into the module's resources."
        group = "native"
        enabled = !prebuiltNatives
        dependsOn(cmakeConfigureNativeHost)
        inputs.dir(nativeSourceDir)
        inputs.property("libraryName", nativeLibrary.libraryName)
        outputs.dir(nativeResourceDir)
        executable = cmakeExecutable.get()
        // A bare --parallel is an unbounded make -j, which runs every compiler at once and runs out of memory on
        // small machines
        args(
            "--build",
            nativeBuildDir.get().asFile.absolutePath,
            "--config",
            "Release",
            "--parallel",
            Runtime.getRuntime().availableProcessors().toString(),
        )
        doLast {
            val name = nativeLibrary.libraryName.get()
            val built =
                nativeBuildDir.get().asFile.walkTopDown().firstOrNull {
                    it.isFile && it.name.matches(Regex("""(lib)?${Regex.escape(name)}\.(dylib|so|dll)"""))
                } ?: throw GradleException("CMake build produced no $name shared library in ${nativeBuildDir.get()}")
            copy {
                from(built)
                into(nativeResourceDir.get().dir("native/$hostTarget"))
            }
        }
    }

// Not wired into the build: the output is committed, so only a C API change needs jextract.
tasks.register<Exec>("jextract") {
    description = "Regenerates the committed FFM bindings from the native library's header."
    group = "native"
    val generatedDir = layout.projectDirectory.dir("src/main/java")
    val packageDir = nativeLibrary.bindingsPackage.map { generatedDir.dir(it.replace('.', '/')) }
    executable = providers.gradleProperty("jextract").orElse("jextract").get()
    argumentProviders.add {
        listOf(
            "--output",
            generatedDir.asFile.absolutePath,
            "--target-package",
            nativeLibrary.bindingsPackage.get(),
            "--header-class-name",
            nativeLibrary.bindingsClass.get(),
            "@${nativeSourceDir.file("jextract.args").asFile.absolutePath}",
            nativeSourceDir.file(nativeLibrary.header.get()).asFile.absolutePath,
        )
    }
    doFirst { delete(packageDir) }
    // The bindings are committed once and shipped to every platform, but jextract resolves size_t to the host's C long
    // and writes that as C_LONG. Every shipped target has a 64-bit size_t, while C long is 32 bits on Windows, so
    // C_LONG would pass size_t arguments at half width there. Neither header uses a plain C long, so C_LONG is
    // pinned to size_t's layout instead.
    doLast {
        val shared = packageDir.get().file("${nativeLibrary.bindingsClass.get()}\$shared.java").asFile
        val declaration = Regex("""ValueLayout(\.Of\w+)? C_LONG = \(ValueLayout(\.Of\w+)?\) (.*)\.get\("long"\);""")
        shared.writeText(
            shared.readText().replace(declaration) {
                "ValueLayout.OfLong C_LONG = (ValueLayout.OfLong) ${it.groupValues[3]}.get(\"size_t\");"
            },
        )
    }
}

the<SourceSetContainer>().named("main") {
    resources.srcDir(nativeResourceDir)
}

tasks.named("processResources") { dependsOn(buildNativeHost) }

tasks.withType<Test>().configureEach {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
