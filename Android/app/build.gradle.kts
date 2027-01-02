import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// İmza anahtarı depoda durmaz. Yeri `-PimzaDosyasi=...` ile verilir, verilmezse deneme anahtarı kullanılır.
val signing = (findProperty("imzaDosyasi") as String?)?.let { path -> Properties().apply { file(path).inputStream().use(::load) } }

android {
    namespace = "com.olcayaksoy01.olcstream"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    buildToolsVersion = "36.1.0"

    defaultConfig {
        applicationId = "com.olcayaksoy01.olcstream"
        minSdk = 24
        targetSdk = 36
        versionCode = 42
        versionName = "1.0.21.40"
        // Telefon ve televizyon kutuları. x86_64 yalnızca deneme makinesi için eklenir.
        ndk { abiFilters += ((findProperty("islemci") as String?) ?: "arm64-v8a,armeabi-v7a").split(",") }
    }

    signingConfigs {
        if (signing != null) create("release") {
            storeFile = file(signing.getProperty("dosya"))
            storePassword = signing.getProperty("parola")
            keyAlias = signing.getProperty("ad")
            keyPassword = signing.getProperty("parola")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        // Android 7'de tarih ve saat sınıfları yok.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging {
        // mpv ile VLC aynı C++ kitaplığını getirir, biri yeter. 32 bitte hangisi olduğu aşağıda seçilir.
        jniLibs { useLegacyPackaging = true; pickFirsts += "**/libc++_shared.so" }
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/LICENSE*")
    }
    lint { checkReleaseBuilds = false }
    testOptions { unitTests.isReturnDefaultValues = true }
}

/** VLC'nin 32 bit C++ kitaplığı eskidir, mpv onunla açılmaz ve uygulama kapanır. Orada mpv'ninki kullanılır, 64 bitte VLC'ninki daha yenidir. */
abstract class NewerCxx : DefaultTask() {
    @get:InputFiles abstract val archives: ConfigurableFileCollection
    @get:OutputDirectory abstract val folder: DirectoryProperty
    @get:Inject abstract val files: FileSystemOperations
    @get:Inject abstract val zips: ArchiveOperations
    @TaskAction fun copy() {
        files.sync {
            from(archives.map { zips.zipTree(it) }) { include("jni/armeabi-v7a/libc++_shared.so", "jni/x86/libc++_shared.so"); eachFile { path = path.removePrefix("jni/") }; includeEmptyDirs = false }
            into(folder)
        }
    }
}
val mpv = "dev.jdtech.mpv:libmpv:1.1.0"
val mpvArchive: Configuration by configurations.creating { isTransitive = false }
val newerCxx = tasks.register<NewerCxx>("newerCxx") { archives.from(mpvArchive) }
androidComponents { onVariants { it.sources.jniLibs?.addGeneratedSourceDirectory(newerCxx, NewerCxx::folder) } }

dependencies {
    mpvArchive("$mpv@aar")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.media3:media3-exoplayer:1.11.2")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.2")
    implementation("androidx.media3:media3-datasource-okhttp:1.11.2")
    implementation("androidx.media3:media3-session:1.11.2")
    implementation("androidx.media3:media3-ui:1.11.2")
    implementation("androidx.media3:media3-effect:1.11.2")
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1")
    implementation("org.videolan.android:libvlc-all:3.7.8")
    implementation(mpv)
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:5.5.1")
    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.google.zxing:core:3.6.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    testImplementation("junit:junit:4.13.2")
}
