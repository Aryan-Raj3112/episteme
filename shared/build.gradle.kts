import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import java.io.File
import org.gradle.api.GradleException
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.tasks.Exec

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kover) apply false
}

compose.resources {
    publicResClass = false
    packageOfResClass = "com.aryan.reader.shared.generated.resources"
    generateResClass = always
}

fun isDesktopOnlyBuild(): Boolean {
    providers.gradleProperty("desktopOnly").orNull
        ?.let { return it.equals("true", ignoreCase = true) }

    val requestedTasks = gradle.startParameter.taskNames
    return requestedTasks.isNotEmpty() && requestedTasks.all { taskName ->
        val normalized = taskName.removePrefix(":")
        normalized.startsWith("desktopApp:")
    }
}

val desktopOnlyBuild = isDesktopOnlyBuild()

if (!desktopOnlyBuild) {
    apply(plugin = "com.android.kotlin.multiplatform.library")
} else {
    apply(plugin = "org.jetbrains.kotlinx.kover")
}

kotlin {
    if (!desktopOnlyBuild) {
        (this as ExtensionAware).extensions.configure<KotlinMultiplatformAndroidLibraryTarget>("android") {
            namespace = "com.aryan.reader.shared"
            compileSdk {
                version = release(36)
            }
            minSdk {
                version = release(26)
            }
            androidResources {
                enable = true
            }
            withHostTest {
                isReturnDefaultValues = true
            }
        }
        iosArm64()
        iosSimulatorArm64()
    }
    jvm("desktop")
    jvmToolchain(21)

    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        val pdfiumVariant = if (name.contains("Simulator", ignoreCase = true)) {
            "ios-simulator-arm64"
        } else {
            "ios-device-arm64"
        }
        val pdfiumRoot = rootProject.layout.projectDirectory.dir("third_party/pdfium/$pdfiumVariant")
        val mobiSdk = if (name.contains("Simulator", ignoreCase = true)) "iphonesimulator" else "iphoneos"
        val mobiRoot = layout.buildDirectory.dir("native/libmobi/$name")
        val libarchiveRoot = layout.buildDirectory.dir("native/libarchive/$name")
        val officeOxideRoot = layout.buildDirectory.dir("native/officeOxide/$name")
        // cargo target triple per Kotlin/Native target.
        val officeOxideTriple = when {
            name.contains("Simulator", ignoreCase = true) -> "aarch64-apple-ios-sim"
            name.startsWith("ios") -> "aarch64-apple-ios"
            else -> null
        }

        /** Resolves `cargo`, falling back to rustup's default location when the
         *  Gradle daemon's PATH does not include it (common when an IDE starts
         *  the daemon). */
        fun resolveCargoExecutable(): String? {
            val pathEntries = System.getenv("PATH")
                .orEmpty()
                .split(File.pathSeparator)
                .filter { it.isNotBlank() }
            val candidates = buildList {
                addAll(pathEntries.map { File(it, "cargo") })
                add(File(System.getProperty("user.home"), ".cargo/bin/cargo"))
            }
            return candidates.firstOrNull { it.canExecute() }?.absolutePath
        }

        val buildOfficeOxideTask = tasks.register<Exec>("buildOfficeOxide${name.replaceFirstChar(Char::uppercaseChar)}") {
            val officeOxideCrateDir = rootProject.layout.projectDirectory.dir("rust/office-oxide-bridge")
            val triple = officeOxideTriple
            if (triple == null) {
                enabled = false
            } else {
                // Resolved here, at configuration time, into plain Strings: the
                // task then carries no closures, which keeps it compatible
                // with the configuration cache. Lenient on purpose: without
                // the Rust toolchain the task skips via onlyIf (IDE sync and
                // partial builds must still configure); CMake fails later with
                // an actionable message if the .a is actually needed.
                val cargo: String? = resolveCargoExecutable()
                if (cargo == null) {
                    logger.warn(
                        "office_oxide: cargo not found; buildOfficeOxide* tasks will skip. " +
                            "Install the Rust toolchain from https://rustup.rs to build native Office support."
                    )
                }
                val outputDirectory = officeOxideRoot.get().asFile
                workingDir = officeOxideCrateDir.asFile
                onlyIf("Rust toolchain (cargo) is installed") { cargo != null }
                inputs.dir(officeOxideCrateDir.dir("src").asFile)
                inputs.files(
                    officeOxideCrateDir.file("Cargo.toml").asFile,
                    officeOxideCrateDir.file("Cargo.lock").asFile,
                    officeOxideCrateDir.file("rust-toolchain.toml").asFile,
                )
                outputs.file(outputDirectory.resolve("liboffice_oxide_bridge.a"))
                commandLine(
                    cargo ?: "cargo",
                    "build",
                    "--release",
                    "--lib",
                    "--target",
                    triple,
                    "--target-dir",
                    officeOxideCrateDir.dir("target").asFile.absolutePath,
                )
                // Copy the archive out of cargo's target dir so the cinterop link
                // flags below refer to a stable, per-target path. doLast only
                // touches task-local state (no script captures), so it is
                // configuration-cache safe.
                val builtArchive = officeOxideCrateDir
                    .dir("target/$triple/release/liboffice_oxide_bridge.a")
                    .asFile
                doLast {
                    if (!builtArchive.exists()) {
                        throw GradleException("cargo did not produce $builtArchive")
                    }
                    outputDirectory.mkdirs()
                    builtArchive.copyTo(outputDirectory.resolve("liboffice_oxide_bridge.a"), overwrite = true)
                }
            }
        }

        val buildMobiTask = tasks.register<Exec>("buildMobi${name.replaceFirstChar(Char::uppercaseChar)}") {
            val outputDirectory = mobiRoot.get().asFile
            inputs.files(
                rootProject.fileTree("app/src/main/cpp/libmobi/src") {
                    include("*.c", "*.h")
                },
                project.file("src/nativeInterop/cinterop/mobi_reader_bridge.c"),
                project.file("src/nativeInterop/cinterop/mobi_reader_bridge.h")
            )
            inputs.file(rootProject.file("scripts/build_ios_libmobi.sh"))
            outputs.file(outputDirectory.resolve("libmobi.a"))
            commandLine(
                "sh",
                rootProject.file("scripts/build_ios_libmobi.sh").absolutePath,
                mobiSdk,
                "arm64",
                outputDirectory.absolutePath
            )
            environment("DEVELOPER_DIR", "/Applications/Xcode.app/Contents/Developer")
        }
        val buildLibarchiveTask = tasks.register<Exec>("buildLibarchive${name.replaceFirstChar(Char::uppercaseChar)}") {
            val outputDirectory = libarchiveRoot.get().asFile
            inputs.files(
                rootProject.fileTree("third_party/libarchive"),
                rootProject.fileTree("third_party/xz")
            )
            inputs.file(rootProject.file("scripts/build_ios_libarchive.sh"))
            outputs.file(outputDirectory.resolve("libreaderarchive.a"))
            commandLine(
                "sh",
                rootProject.file("scripts/build_ios_libarchive.sh").absolutePath,
                mobiSdk,
                "arm64",
                outputDirectory.absolutePath
            )
            environment("DEVELOPER_DIR", "/Applications/Xcode.app/Contents/Developer")
        }

        compilations.getByName("main") {
            cinterops {
                val pdfium by creating {
                    defFile(project.file("src/nativeInterop/cinterop/pdfium.def"))
                    compilerOpts("-I${pdfiumRoot.dir("include").asFile.absolutePath}")
                }
                val mobi by creating {
                    defFile(project.file("src/nativeInterop/cinterop/mobi.def"))
                    compilerOpts(
                        "-I${rootProject.file("app/src/main/cpp/libmobi/src").absolutePath}",
                        "-I${project.file("src/nativeInterop/cinterop").absolutePath}"
                    )
                    // Static link (same pattern as libarchive): the archive is
                    // merged into the static ReaderShared framework, so Xcode
                    // must not link or embed any libmobi dylib.
                    extraOpts(
                        "-libraryPath", mobiRoot.get().asFile.absolutePath,
                        "-staticLibrary", "libmobi.a"
                    )
                    tasks.named(interopProcessingTaskName).configure {
                        dependsOn(buildMobiTask)
                    }
                }
                val libarchive by creating {
                    defFile(project.file("src/nativeInterop/cinterop/libarchive.def"))
                    compilerOpts("-I${rootProject.file("third_party/libarchive/libarchive").absolutePath}")
                    extraOpts(
                        "-libraryPath", libarchiveRoot.get().asFile.absolutePath,
                        "-staticLibrary", "libreaderarchive.a"
                    )
                    tasks.named(interopProcessingTaskName).configure {
                        dependsOn(buildLibarchiveTask)
                    }
                }
                val officeOxide by creating {
                    defFile(project.file("src/nativeInterop/cinterop/office_oxide.def"))
                    compilerOpts("-I${rootProject.file("rust/office-oxide-bridge/include").absolutePath}")
                    // Static link (same pattern as mobi and libarchive): the
                    // archive is merged into the static ReaderShared framework.
                    extraOpts(
                        "-libraryPath", officeOxideRoot.get().asFile.absolutePath,
                        "-staticLibrary", "liboffice_oxide_bridge.a"
                    )
                    tasks.named(interopProcessingTaskName).configure {
                        dependsOn(buildOfficeOxideTask)
                    }
                }
            }
        }

        // libpdfium.dylib's LC_ID_DYLIB is "./libpdfium.dylib" (CWD-relative), so a plain
        // -L/-lpdfium records a dependency the simulator test runner cannot resolve
        // (dyld looks under RuntimeRoot). Stage a copy with id "@rpath/libpdfium.dylib"
        // and link with -rpath so the staged dir is searched. An absolute install name
        // is too long for install_name_tool (no headerpad in the shipped dylib).
        val stagedPdfiumDir = layout.buildDirectory.dir("native/pdfium/$name")
        val stagePdfiumTask = tasks.register("stagePdfium${name.replaceFirstChar(Char::uppercaseChar)}") {
            inputs.file(pdfiumRoot.file("lib/libpdfium.dylib"))
            outputs.file(stagedPdfiumDir.map { it.file("libpdfium.dylib") })
            doLast {
                val dest = stagedPdfiumDir.get().asFile.resolve("libpdfium.dylib")
                dest.parentFile.mkdirs()
                pdfiumRoot.file("lib/libpdfium.dylib").asFile.copyTo(dest, overwrite = true)
                val process = ProcessBuilder(
                    "install_name_tool",
                    "-id", "@rpath/libpdfium.dylib",
                    dest.absolutePath,
                ).redirectErrorStream(true).start()
                val output = process.inputStream.bufferedReader().readText()
                if (process.waitFor() != 0) {
                    throw GradleException("install_name_tool failed for $dest:\n$output")
                }
            }
        }
        binaries.configureEach {
            // Test executables also need pdfium; previously only the framework
            // was linked, so wiring iosTest made linkDebugTest* fail on FPDF_*.
            linkTaskProvider.configure { dependsOn(stagePdfiumTask) }
            val stagedLibDir = stagedPdfiumDir.get().asFile.absolutePath
            linkerOpts(
                "-L$stagedLibDir",
                "-lpdfium",
                "-Wl,-rpath,$stagedLibDir"
            )
        }
        binaries.framework {
            baseName = "ReaderShared"
            binaryOption("bundleId", "com.aryan.reader.shared")
            isStatic = true
        }
    }

    sourceSets {
        val commonMain by getting
        val desktopMain by getting
        // Skia-backed image decoding shared by iOS and desktop. Kept in its own
        // intermediate source set because commonMain cannot import org.jetbrains.skia.
        val coverSkiaMain by creating {
            dependsOn(commonMain)
        }
        // Shared phone/tablet UI. Android remains the behavioral and visual
        // reference while ownership moves here incrementally.
        val mobileMain by creating {
            dependsOn(commonMain)
            dependencies {
                implementation(compose.ui)
                implementation(compose.foundation)
                implementation(compose.material3)
            }
        }
        val readerJvmMain by creating {
            dependsOn(commonMain)
            dependencies {
                implementation("org.jsoup:jsoup:1.17.2")
                // Charset detection for legacy "ANSI" text files (GBK, Big5,
                // Shift-JIS, EUC-KR, windows-125x) shared by Android + desktop.
                implementation("com.github.albfernandez:juniversalchardet:2.5.0")
            }
        }
        if (!desktopOnlyBuild) {
            val androidMain by getting {
                dependencies {
                    implementation(libs.androidx.core.ktx)
                    implementation("io.coil-kt:coil:2.7.0")
                    implementation("io.coil-kt:coil-svg:2.7.0")
                    implementation("io.legere:pdfiumandroid:2.0.0")
                }
            }
            androidMain.dependsOn(mobileMain)
            androidMain.dependsOn(readerJvmMain)
            val iosMain by creating {
                dependsOn(mobileMain)
                dependsOn(coverSkiaMain)
            }
            val iosArm64Main by getting {
                dependsOn(iosMain)
            }
            val iosSimulatorArm64Main by getting {
                dependsOn(iosMain)
            }
            // Tests for code that only exists in mobileMain (shared phone/tablet UI,
            // media overlay playback). commonTest has to stay target-agnostic: the
            // desktop target never sees mobileMain, so keeping these there broke
            // `:shared:compileTestKotlinDesktop` and every desktop parser test with it.
            val mobileTest by creating {
                dependsOn(commonTest.get())
                dependencies {
                    implementation(kotlin("test"))
                }
            }
            val androidHostTest by getting {
                dependsOn(mobileTest)
            }
            // Manual iosMain intermediates above skip the default hierarchy's iosTest
            // wiring; without this, src/iosTest is never compiled or run.
            val iosTest by creating {
                dependsOn(commonTest.get())
                dependsOn(mobileTest)
            }
            val iosArm64Test by getting {
                dependsOn(iosTest)
            }
            val iosSimulatorArm64Test by getting {
                dependsOn(iosTest)
            }
        }
        desktopMain.dependsOn(readerJvmMain)
        desktopMain.dependsOn(coverSkiaMain)

        commonMain.dependencies {
            implementation(compose.foundation)
            implementation(compose.material3)
            // `compose.material3` still resolves the stable 1.9.0 line, which predates Material 3
            // Expressive; the iOS klib happens to arrive at 1.11.0-alpha03 through materialkolor
            // while Android and desktop stayed behind, so the same commonMain file compiled on one
            // target and not the others. One explicit version aligns all of them, and 1.11.0-alpha03
            // is what iOS was already building against.
            implementation(libs.compose.material3.multiplatform)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-protobuf:1.7.3")
            implementation("com.materialkolor:material-kolor:5.0.0-alpha07")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        val desktopTest by getting {
            dependencies {
                runtimeOnly(compose.desktop.currentOs)
            }
        }
    }
}

val verifyPortableSharedSources by tasks.registering {
    group = "verification"
    description = "Rejects platform APIs from portable shared source sets."
    val portableSources = files(
        fileTree("src/commonMain/kotlin") { include("**/*.kt") },
        fileTree("src/mobileMain/kotlin") { include("**/*.kt") },
    )
    inputs.files(portableSources)
    doLast {
        val forbiddenImport = Regex("(?m)^import\\s+(android|java|javax)\\.")
        val violations = inputs.files.files
            .filter { forbiddenImport.containsMatchIn(it.readText()) }
            .map { it.path }
            .sorted()
        check(violations.isEmpty()) {
            "Portable shared sources must use expect/actual or platform ports; forbidden imports: ${violations.joinToString()}"
        }
    }
}

tasks.matching { it.name == "check" }.configureEach {
    dependsOn(verifyPortableSharedSources)
}

// Gradle 9.3.1 cannot read the Kotlin/Native test-event stream written by Kotlin 2.3.10's plugin:
// its own `BaseSerializerFactory$EnumSerializer` throws `ArrayIndexOutOfBoundsException` while
// deserializing a `TestOutputEvent`, from inside `DefaultBuildOperationQueue.markFinished`.
// That kills the test task *after* the tests have run, so a fully green native suite reports as a
// failed build — and because report generation is what crashed, neither HTML nor XML is written.
//
// Both report formats are therefore turned off for the native test tasks. The suite still gates the
// build on real failures (the task's exit status), and the console summary still prints counts, so
// nothing is masked — only the two generated artefacts are lost, and both are redundant with the
// console.
//
// This is a Gradle downgrade away from being fixed properly, and that is deliberately not done here:
// the wrapper is shared by every module, so trading the whole build's toolchain to recover an HTML
// page would be a bad trade. Re-check when Gradle or Kotlin is next bumped.
//
// `AbstractTestTask`, not `Test`: the Kotlin/Native test tasks extend the former, so a `Test` matcher
// silently matches nothing and the build fails exactly as before.
tasks.withType<AbstractTestTask>().matching { it.name.startsWith("ios") }.configureEach {
    reports.html.required.set(false)
    reports.junitXml.required.set(false)
}
