import org.gradle.process.ExecOperations
import java.net.URI
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// yt-dlp inside the APK. To update it, change both lines: the hash is the one of the file
// "yt-dlp" in SHA2-256SUMS of that release. It must support the library's Python (3.12).
val ytDlpVersion = "2026.12.12"
val ytDlpSha256 = "64dc23fcd1838b1c085d20b4e60c63add7d8847f93348f58f28dc91ddf9a07cf"

// Release signature: VORTEX_FIRMA (Gradle property or environment variable) is the path of a
// file with storeFile, storePassword, keyAlias and keyPassword. That file never goes in the repository.
val signingFile = providers.gradleProperty("VORTEX_FIRMA")
    .orElse(providers.environmentVariable("VORTEX_FIRMA"))
    .orNull?.takeIf { it.isNotBlank() }?.let { file(it) }
val signingKeys = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
val signing = Properties().apply {
    if (signingFile?.isFile == true) signingFile.inputStream().use { load(it) }
}
val signingStore = signing.getProperty("storeFile")?.let { signingFile!!.parentFile.resolve(it) }

/** Why a release cannot be signed, or null if it can. It never includes the values. */
val signingProblem: String? = when {
    signingFile == null -> "falta VORTEX_FIRMA, con la ruta del archivo firma.properties"
    !signingFile.isFile -> "VORTEX_FIRMA apunta a un archivo que no existe"
    signingKeys.any { signing.getProperty(it).isNullOrBlank() } ->
        "al archivo de VORTEX_FIRMA le falta " + signingKeys.filter { signing.getProperty(it).isNullOrBlank() }.joinToString()
    !signingStore!!.isFile -> "no existe el almacén de claves (storeFile) indicado en el archivo de VORTEX_FIRMA"
    else -> null
}

// A release without its own signature must not exist, neither unsigned nor with the debug one.
gradle.taskGraph.whenReady {
    val packagesRelease = listOf("packageRelease", "packageReleaseBundle", "signReleaseBundle")
        .any { hasTask("${project.path}:$it") }
    if (packagesRelease && signingProblem != null) {
        throw GradleException("No se puede firmar la versión release: $signingProblem.")
    }
}

android {
    namespace = "com.vortexwc.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.vortexwc.app"
        minSdk = 24
        targetSdk = 34
        versionCode = 11
        versionName = "1.5.1"
        buildConfigField("String", "YTDLP_VERSION", "\"$ytDlpVersion\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    signingConfigs {
        if (signingProblem == null) {
            create("release") {
                storeFile = signingStore
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isDebuggable = false
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

/** Downloads the pinned pure-Python packages and zips them with our script as an app asset. */
abstract class PackageGalleryPython : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val requirements: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val script: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val execOps: ExecOperations

    @TaskAction
    fun run() {
        val packages = temporaryDir.resolve("packages")
        packages.deleteRecursively()
        val windows = System.getProperty("os.name").startsWith("Windows")
        execOps.exec {
            // Python 3.12 is the version inside youtubedl-android 0.18.1.
            commandLine(
                if (windows) "python" else "python3", "-m", "pip", "install",
                "--quiet", "--disable-pip-version-check", "--no-deps", "--no-compile",
                "--require-hashes", "--only-binary=:all:",
                "--platform", "any", "--implementation", "py", "--abi", "none", "--python-version", "3.12",
                "--target", packages.absolutePath,
                "-r", requirements.get().asFile.absolutePath,
            )
        }
        script.get().asFile.copyTo(packages.resolve("vortex_gallery.py"))

        val zipFile = outputDir.get().asFile.resolve("vortex_python.zip")
        zipFile.parentFile.mkdirs()
        ZipOutputStream(zipFile.outputStream().buffered()).use { zip ->
            packages.walkTopDown()
                .filter { it.isFile }
                .map { it to it.relativeTo(packages).invariantSeparatorsPath }
                .filterNot { (_, name) -> name.startsWith("bin/") || name.startsWith("share/") }
                .sortedBy { (_, name) -> name }
                .forEach { (file, name) ->
                    zip.putNextEntry(ZipEntry(name).apply { time = 0L })
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
        }
    }
}

/** Downloads the pinned yt-dlp as res/raw/ytdlp, which replaces the older one of the library. */
abstract class PackageYtDlp : DefaultTask() {
    @get:Input
    abstract val version: Property<String>

    @get:Input
    abstract val sha256: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() {
        val url = "https://github.com/yt-dlp/yt-dlp/releases/download/${version.get()}/yt-dlp"
        val bytes = URI(url).toURL().openStream().use { it.readBytes() }
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        if (actual != sha256.get()) throw GradleException("yt-dlp ${version.get()}: unexpected SHA-256 $actual")
        val file = outputDir.get().asFile.resolve("raw/ytdlp")
        file.parentFile.mkdirs()
        file.writeBytes(bytes)
    }
}

androidComponents {
    onVariants { variant ->
        val suffix = variant.name.replaceFirstChar { it.uppercase() }
        val packageYtDlp = tasks.register<PackageYtDlp>("package${suffix}YtDlp") {
            version.set(ytDlpVersion)
            sha256.set(ytDlpSha256)
        }
        variant.sources.res?.addGeneratedSourceDirectory(packageYtDlp, PackageYtDlp::outputDir)
        val packagePython = tasks.register<PackageGalleryPython>("package${suffix}GalleryPython") {
            requirements.set(layout.projectDirectory.file("src/main/python/requirements.txt"))
            script.set(layout.projectDirectory.file("src/main/python/vortex_gallery.py"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(packagePython, PackageGalleryPython::outputDir)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.2")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Native yt-dlp + FFmpeg engine on Android (runs directly with the phone's IP)
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")

    // Thumbnails of the images found in a post
    implementation("io.coil-kt:coil-compose:2.6.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // the one of Android is an empty shell in unit tests
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.2")
}
