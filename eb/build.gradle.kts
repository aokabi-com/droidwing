import org.gradle.internal.os.OperatingSystem

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.aokabi.android.droidwing.eb"
    compileSdk = 37
    ndkVersion = "30.0.16248370"

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64", "armeabi-v7a")
        }
        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "4.1.2"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    testImplementation(libs.junit)
}

// JVM unit tests exercise the real native code against the dictionaries in
// ../dict. A host (Linux/macOS) build of the JNI library is made with the
// system C compiler, CMake and Ninja.
val hostNativeDir = layout.buildDirectory.dir("host-native")
val buildHostNative by tasks.registering(Exec::class) {
    val sourceDir = file("src/main/cpp")
    val outDir = hostNativeDir.get().asFile
    inputs.dir(sourceDir)
    outputs.dir(outDir)
    onlyIf { !OperatingSystem.current().isWindows }
    environment("JAVA_HOME", javaToolchains.launcherFor {
        languageVersion = JavaLanguageVersion.of(21)
    }.get().metadata.installationPath.asFile.absolutePath)
    commandLine(
        "sh", "-c",
        "cmake -S '$sourceDir' -B '$outDir' -G Ninja -DCMAKE_BUILD_TYPE=Debug > /dev/null && ninja -C '$outDir'",
    )
}

tasks.withType<Test>().configureEach {
    dependsOn(buildHostNative)
    systemProperty("java.library.path", hostNativeDir.get().asFile.absolutePath)
    systemProperty("droidwing.dictDir", rootProject.file("dict").absolutePath)
}
