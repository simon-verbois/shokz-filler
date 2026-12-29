import java.net.URI
import java.security.MessageDigest
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// yt-dlp ages quickly: ship a pinned release instead of the older one inside the library.
val ytdlpVersion = "2026.12.12"
val ytdlpSha256 = "64dc23fcd1838b1c085d20b4e60c63add7d8847f93348f58f28dc91ddf9a07cf"

abstract class FetchYtDlp : DefaultTask() {
    @get:Input abstract val version: Property<String>

    @get:Input abstract val sha256: Property<String>

    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction
    fun fetch() {
        val url = "https://github.com/yt-dlp/yt-dlp/releases/download/${version.get()}/yt-dlp"
        val bytes = URI(url).toURL().readBytes()
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check(actual == sha256.get()) { "yt-dlp checksum mismatch: $actual" }
        output.file("raw/ytdlp").get().asFile.apply { parentFile.mkdirs() }.writeBytes(bytes)
    }
}

// Offline Piper speech. The static-link build carries its own ONNX runtime.
val sherpaVersion = "1.13.8"
val sherpaSha256 = "b22c3fc1b6a45666d28892bb2f7694beeb77a8362d7ebd77c1a5431ec9435471"
val sherpa = layout.projectDirectory.file("libs/sherpa-onnx-$sherpaVersion.aar").asFile

fun fetchSherpa() {
    if (sherpa.isFile) return
    val url =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$sherpaVersion/" +
            "sherpa-onnx-static-link-onnxruntime-$sherpaVersion.aar"
    val bytes = URI(url).toURL().readBytes()
    val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    check(actual == sherpaSha256) { "sherpa-onnx checksum mismatch: $actual" }
    sherpa.parentFile.mkdirs()
    sherpa.writeBytes(bytes)
}

fetchSherpa()

// VERSION is the single source: displayed version and versionCode (docs/releasing.md).
val appVersion = rootProject.file("VERSION").readText().trim()
val appVersionCode =
    if (appVersion == "0.1.0") {
        1 // Development version, never released.
    } else {
        val parts = requireNotNull(Regex("(\\d{4})\\.([1-9]|[1-4]\\d|5[0-3])\\.([1-9]\\d{0,3})").matchEntire(appVersion)) {
            "VERSION must follow YYYY.W.N"
        }.groupValues.drop(1).map(String::toInt)
        parts[0] * 1_000_000 + parts[1] * 10_000 + parts[2]
    }

// The distribution key, from the environment or the ignored .local/signing folder. The same key
// signs every build installed on a phone: without it Android refuses to update the application.
val signingFolder = rootProject.file(".local/signing")
val signing =
    Properties().apply {
        val file = signingFolder.resolve("signing.properties")
        if (file.isFile) file.inputStream().use(::load)
    }
val keystorePath: String? =
    System.getenv("SHOKZ_KEYSTORE_PATH")
        ?: signingFolder.resolve("release.jks").takeIf { it.isFile }?.path
fun secret(name: String): String = requireNotNull(System.getenv(name) ?: signing.getProperty(name)) { "$name is missing" }

val changelog =
    tasks.register<Copy>("copyChangelog") {
        from(rootProject.file("CHANGELOG.md"))
        into(layout.buildDirectory.dir("generated/changelog"))
    }

val fetchYtDlp =
    tasks.register<FetchYtDlp>("fetchYtDlp") {
        version.set(ytdlpVersion)
        sha256.set(ytdlpSha256)
    }

android {
    namespace = "ovh.verbois.shokzfiller"
    compileSdk = 37

    defaultConfig {
        applicationId = "ovh.verbois.shokzfiller"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
        buildConfigField("String", "YTDLP_VERSION", "\"$ytdlpVersion\"")
    }

    signingConfigs {
        if (keystorePath != null) {
            create("distribution") {
                storeFile = file(keystorePath)
                storePassword = secret("SHOKZ_KEYSTORE_PASSWORD")
                keyAlias = secret("SHOKZ_KEY_ALIAS")
                keyPassword = secret("SHOKZ_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        val distribution = signingConfigs.findByName("distribution")
        debug { distribution?.let { signingConfig = it } }
        // What is installed on phones: Compose is far slower in debug builds.
        release {
            signingConfig = distribution
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    sourceSets.getByName("main").assets.directories.add("build/generated/changelog")

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Python, ffmpeg and QuickJS are executed from the extracted native library directory.
    packaging { jniLibs.useLegacyPackaging = true }

    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

androidComponents {
    onVariants { it.sources.res?.addGeneratedSourceDirectory(fetchYtDlp, FetchYtDlp::output) }
}

kotlin {
    jvmToolchain(21)
    compilerOptions { optIn.add("androidx.compose.material3.ExperimentalMaterial3Api") }
}

tasks.configureEach {
    if (name.startsWith("merge") && name.endsWith("Assets") || name.contains("Lint", true)) dependsOn(changelog)
}

dependencies {
    implementation(files(sherpa))
    implementation(libs.compose.icons)
    implementation(libs.haze)
    implementation(libs.haze.glass)
    implementation(libs.commons.compress)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
    implementation(libs.youtubedl.library)
    implementation(libs.youtubedl.ffmpeg)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.org.json)
    testImplementation(libs.commons.compress)
}
