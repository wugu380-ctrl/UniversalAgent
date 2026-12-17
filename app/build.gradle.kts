import java.io.File
import java.io.OutputStream
import java.net.URL
import java.nio.file.Files
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.HexFormat
import java.util.zip.ZipFile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "ai.universal.agent"
    compileSdk = 35
    defaultConfig {
        applicationId = "ai.universal.agent"
        minSdk = 26
        targetSdk = 35
        versionCode = 16
        versionName = "0.2.5"
        testInstrumentationRunner = "ai.universal.agent.voice.AsrProbe"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    buildFeatures { compose = true; buildConfig = true }
    buildTypes {
        create("preview") {
            initWith(getByName("release"))
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    androidResources { noCompress += "onnx" }
    sourceSets["androidTest"].assets.srcDir(rootProject.file("build/asr24/wav"))
    testBuildType = "preview"
    packaging.resources.excludes += setOf("META-INF/LICENSE*", "META-INF/NOTICE*")
}

// The release archive contains the offline recognizer and model. Licenses live in Git.
val speechAar = "libs/sherpa-onnx-static-link-onnxruntime-2.0.4.aar"
val speechAssets = "src/main/assets/speech/asr"
val speechFiles = mapOf(
    speechAar to "0a8a733aeec4da28f0a22375606ee1c7d8b9c7125babd707a9a0d4e3a3975087",
    "$speechAssets/encoder.int8.onnx" to "db6f51551762e40e549166fe041ea3e45464370b595e9ad23f06478ec3794fbb",
    "$speechAssets/decoder.onnx" to "89be509a83175261695bdef5fd1c7b9ab1129a663d1284e7ba9f8507b21e0906",
    "$speechAssets/joiner.int8.onnx" to "bdda356d6f9b8c2d7cee9ee0e26075fa537490f7fd06520be408d287073667b9",
    "$speechAssets/tokens.txt" to "a8e0e4ec53810e433789b54a5c0134a7eaa2ffca595a6334d54c00da858841d3"
)
val speechZipName = "UniversalAgent-0.2.5-speech.zip"
val speechZipUrl = "https://github.com/wugu380-ctrl/UniversalAgent/releases/download/v0.2.5-preview/$speechZipName"
val speechZipSha256 = "53cd37b8e6477076a96bd897e96b1cccac6189d1975160b98de90cb9420ab5f3"
val speechOverride = providers.gradleProperty("speechZip").orNull
val speechArchive = rootProject.file(speechOverride ?: speechZipName)
val offlineBuild = gradle.startParameter.isOffline
val appRoot = projectDir.canonicalFile

val prepareSpeech by tasks.registering {
    group = "build setup"
    description = "Verify or restore the pinned offline speech runtime and model."
    doLast {
        fun verify(file: File, expected: String) {
            val digest = MessageDigest.getInstance("SHA-256")
            DigestInputStream(file.inputStream(), digest).use { it.copyTo(OutputStream.nullOutputStream()) }
            check(HexFormat.of().formatHex(digest.digest()) == expected) {
                "SHA-256 mismatch for $file. Move the file aside before retrying. Expected $expected"
            }
        }
        // Resolve only our own fixed paths, never paths supplied by ZIP entries.
        val missing = speechFiles.filter { (path, hash) ->
            val target = appRoot.resolve(path)
            check(target.canonicalFile == target) { "Refusing linked speech path: $target" }
            if (target.exists()) verify(target, hash)
            !target.exists()
        }
        if (missing.isEmpty()) return@doLast
        val archive = if (speechArchive.isFile) speechArchive else {
            check(!offlineBuild && speechOverride == null) {
                "Missing $speechArchive. Download $speechZipUrl or supply -PspeechZip=/path/to/$speechZipName"
            }
            logger.lifecycle("Fetching $speechZipUrl")
            val download = temporaryDir.resolve(speechZipName)
            URL(speechZipUrl).openConnection().apply {
                connectTimeout = 30000
                readTimeout = 120000
            }.getInputStream().use { input -> download.outputStream().use { input.copyTo(it) } }
            download
        }
        verify(archive, speechZipSha256)
        ZipFile(archive).use { zip ->
            missing.forEach { (path, hash) ->
                val target = appRoot.resolve(path)
                val entry = requireNotNull(zip.getEntry("app/$path")) { "Missing app/$path in $archive" }
                val temp = temporaryDir.resolve(target.name)
                zip.getInputStream(entry).use { input -> temp.outputStream().use { input.copyTo(it) } }
                verify(temp, hash)
                Files.createDirectories(target.parentFile.toPath())
                Files.move(temp.toPath(), target.toPath()) // Never replace an existing file.
            }
        }
    }
}
tasks.named("preBuild") { dependsOn(prepareSpeech) }

dependencies {
    implementation(files(speechAar).builtBy(prepareSpeech))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.noties.markwon:core:4.6.2")
    implementation("io.noties.markwon:ext-tables:4.6.2")
    implementation("io.noties.markwon:ext-strikethrough:4.6.2")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
