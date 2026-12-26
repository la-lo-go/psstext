import java.net.URI
import java.security.MessageDigest
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// The upload key values come from the git-ignored root keystore.properties file, else from the PSSTEXT_* environment variables.
// The release build stays unsigned unless all four values exist (docs/RELEASE.md).
val keystoreProperties = Properties().apply { rootProject.file("keystore.properties").takeIf { it.isFile }?.inputStream()?.use(::load) }
val releaseSigning = listOf(
    "storeFile" to "PSSTEXT_KEYSTORE_FILE",
    "storePassword" to "PSSTEXT_KEYSTORE_PASSWORD",
    "keyAlias" to "PSSTEXT_KEY_ALIAS",
    "keyPassword" to "PSSTEXT_KEY_PASSWORD",
).mapNotNull { (property, variable) ->
    (keystoreProperties.getProperty(property) ?: providers.environmentVariable(variable).orNull)?.takeIf(String::isNotBlank)
}.takeIf { it.size == 4 }

// Pinned binary inputs. Gradle downloads each file once into .deps/ and stops the build on a SHA-256 mismatch. No remote build script runs.
val deps = rootProject.file(".deps")

fun pinned(url: String, sha256: String, path: String): File = deps.resolve(path).also { dest ->
    if (dest.exists()) return@also
    dest.parentFile.mkdirs()
    val part = File(dest.path + ".part")
    URI(url).toURL().openStream().use { input -> part.outputStream().use { input.copyTo(it) } }
    val digest = MessageDigest.getInstance("SHA-256").digest(part.readBytes()).joinToString("") { "%02x".format(it) }
    check(digest == sha256) { "SHA-256 mismatch for $url: $digest" }
    check(part.renameTo(dest)) { "Cannot move $part" }
}

// v1.12.29 is the last release with onnxruntime 1.17.1. Later releases (onnxruntime 1.23 and later) crash in a static
// constructor under the ARM translation of x86_64 emulators, so the E2E harness cannot run them (docs/ENGINE-FAILURES.md E14).
val sherpaAar = pinned(
    "https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.12.29/sherpa-onnx-1.12.29.aar",
    "2beeb891a6f07043a7993d9957fdd4d6a67ec9b8ccdb573cb9fe57c4834f3376",
    "sherpa-onnx-1.12.29.aar",
)
val needleRev = "https://huggingface.co/Cactus-Compute/needle3/resolve/2ae11323dc000f5e70c49f7403efa6af12ba9e67"
pinned("$needleRev/android-arm64/needle.h", "914bbd00423939b02fc349f91cdb7c12531b3f5bb7105b743e0e93c7e409d7b1", "needle/needle.h")
pinned("$needleRev/android-arm64/libneedle.a", "4522a16eebaaf569ebacd0ac682712a8d91acc88a2a50a44fd65f332c8ebfdbb", "needle/arm64-v8a/libneedle.a")
pinned(
    "https://huggingface.co/Cactus-Compute/whistle/resolve/b358ddadd89b7a713b5aa131f23032d3cca1b251/whistle.cact",
    "b6e02f048568ac5d01a2042556c658061e699acbc0aa2a1439f52f3d461dffeb",
    "assets/whistle.cact",
)
pinned(
    "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx",
    "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6",
    "assets/silero_vad.onnx",
)

android {
    namespace = "dev.lalogo.psstext"
    compileSdk = 37
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "dev.lalogo.psstext"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The Whistle engine ships for arm64 only. Emulators run it through the ARM translation layer.
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DNEEDLE_DIR=${deps.resolve("needle").invariantSeparatorsPath}", "-DANDROID_STL=c++_static", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    releaseSigning?.let { (file, storePass, alias, keyPass) ->
        signingConfigs.create("release") {
            storeFile = rootProject.file(file)
            storePassword = storePass
            keyAlias = alias
            keyPassword = keyPass
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // -PlocalReleaseSign=true signs with the debug keystore, for local checks only. Google Play refuses that key.
            signingConfig = if (providers.gradleProperty("localReleaseSign").orNull == "true") signingConfigs.getByName("debug") else signingConfigs.findByName("release")
        }
    }

    // sherpa-onnx and onnxruntime-android both carry libonnxruntime.so 1.17.1. One copy serves both (docs/CLASSIFY-FAILURES.md K1).
    packaging.jniLibs.pickFirsts += "**/libonnxruntime.so"

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets.getByName("main").assets.srcDir(deps.resolve("assets"))
    // The test process stands alone. Copy the app assets and native libraries into the test APK.
    sourceSets.getByName("androidTest").assets.srcDir("build/intermediates/assets/debug/mergeDebugAssets")
    // Debug builds carry the E2E corpus: the corpus benchmark (E2E-WER) runs inside the app. The test APK gets it through the merged debug assets.
    sourceSets.getByName("debug").assets.srcDir(rootProject.file("e2e"))
    sourceSets.getByName("androidTest").jniLibs.srcDir("build/intermediates/merged_native_libs/debug/mergeDebugNativeLibs/out/lib")
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// The test process must not run inside the app process. Tests clear and kill the app. Point the instrumentation at the test package.
abstract class RetargetManifestTask : DefaultTask() {
    @get:InputFile abstract val input: RegularFileProperty
    @get:OutputFile abstract val output: RegularFileProperty

    @TaskAction
    fun run() = output.get().asFile.writeText(
        input.get().asFile.readText().replace(Regex("android:targetPackage=\"[^\"]*\""), "android:targetPackage=\"dev.lalogo.psstext.test\""),
    )
}

androidComponents.onVariants { variant ->
    val task = tasks.register<RetargetManifestTask>("retarget${variant.name}TestManifest")
    variant.androidTest?.artifacts?.use(task)?.wiredWithFiles(RetargetManifestTask::input, RetargetManifestTask::output)
        ?.toTransform(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST)
}

val appClassesJar = tasks.register<Jar>("appClassesJar") {
    dependsOn("compileDebugKotlin")
    from(layout.buildDirectory.dir("intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"))
    archiveFileName.set("app-classes.jar")
}

// AGP removes libraries shared with the app from the test APK. The test process stands alone, so add them back as plain jars.
dependencies {
    androidTestImplementation(files(appClassesJar))
    androidTestImplementation(
        files(
            provider {
                configurations.getByName("debugRuntimeClasspath").incoming.artifactView {
                    attributes.attribute(Attribute.of("artifactType", String::class.java), "android-classes-jar")
                }.files
            },
        ),
    )
}

tasks.configureEach {
    if (name == "mergeDebugAndroidTestAssets" || name == "mergeDebugAndroidTestJniLibFolders") dependsOn("mergeDebugAssets", "mergeDebugNativeLibs")
}

val detektCli by configurations.creating

dependencies {
    implementation(files(sherpaAar))
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.process)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.adaptive)
    implementation(libs.compose.material3.adaptive.layout)
    implementation(libs.material.kolor)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    implementation(libs.koin.android)
    implementation(libs.koin.compose)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.work.runtime)
    implementation(libs.datastore.preferences)
    implementation(libs.coroutines.android)
    implementation(libs.coroutines.play.services)
    implementation(libs.coroutines.guava)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.language.id)
    implementation(libs.mlkit.genai.summarization)
    implementation(libs.mlkit.genai.prompt)
    implementation(libs.onnxruntime.android)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(libs.core.ktx)
    androidTestImplementation(libs.test.ext.junit)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.uiautomator)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    detektCli(libs.detekt.cli)
}

tasks.register<JavaExec>("detektComplexity") {
    group = "verification"
    description = "Checks Kotlin cyclomatic and cognitive complexity."
    classpath = detektCli
    mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
    args(
        "--input", projectDir.resolve("src/main/java").absolutePath,
        "--config", "${rootProject.projectDir}/config/detekt-complexity.yml",
        "--report", "txt:${layout.buildDirectory.get()}/reports/detekt/complexity.txt",
    )
}
