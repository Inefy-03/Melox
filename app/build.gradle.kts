import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

val localPropertiesFile = rootProject.file("local.properties")
val localProperties = Properties().apply {
    if (localPropertiesFile.isFile) {
        localPropertiesFile.inputStream().use { input ->
            load(input)
        }
    }
}

val releaseKeystorePath = localProperties.getProperty("melox.keystore.path")
val releaseStorePassword = localProperties.getProperty("melox.store.password")
val releaseKeyPassword = localProperties.getProperty("melox.key.password")
val releaseKeyAlias = localProperties.getProperty("melox.key.alias")
val releaseKeystoreFile = releaseKeystorePath
    ?.takeIf { it.isNotBlank() }
    ?.let { rootProject.file(it) }

val releaseSigningValues = listOf(
    "melox.keystore.path" to releaseKeystorePath,
    "melox.store.password" to releaseStorePassword,
    "melox.key.password" to releaseKeyPassword,
    "melox.key.alias" to releaseKeyAlias,
)
val releaseSigningConfigured = localPropertiesFile.isFile &&
    releaseKeystoreFile?.isFile == true &&
    releaseSigningValues.all { (_, value) -> !value.isNullOrBlank() }
val appVersionName = "2.3.0-" + ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
    .format(DateTimeFormatter.ofPattern("yyMMddHHmm"))
val releaseTaskRequested = gradle.startParameter.taskNames.any { taskName ->
    taskName.equals("assemble", ignoreCase = true) ||
        taskName.endsWith(":assemble", ignoreCase = true) ||
        taskName.contains("release", ignoreCase = true)
}

if (releaseTaskRequested && !releaseSigningConfigured) {
    val missingValues = buildList {
        if (!localPropertiesFile.isFile) {
            add("local.properties")
        }
        if (!releaseKeystorePath.isNullOrBlank() && releaseKeystoreFile?.isFile != true) {
            add("keystore file: $releaseKeystorePath")
        }
        addAll(
            releaseSigningValues
                .filter { (_, value) -> value.isNullOrBlank() }
                .map { (name, _) -> name },
        )
    }.joinToString()
    throw GradleException(
        "Release signing is required for release builds. Missing: $missingValues. " +
            "Add melox.keystore.path, melox.store.password, melox.key.password, and melox.key.alias to local.properties.",
    )
}

android {
    ndkVersion = "30.0.16248370"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    sourceSets.getByName("main").kotlin.directories.addAll(listOf(
        "../third_party/miuix/glass/src/com",
        "../third_party/miuix/glass/src/top/yukonga/miuix/kmp/upstream/glass",
    ))

    namespace = "com.melox.player"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.melox.player"
        minSdk = 28
        targetSdk = 37
        versionCode = 14
        versionName = appVersionName

        ndk {
            abiFilters += setOf("arm64-v8a")
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = requireNotNull(releaseKeystoreFile)
                storePassword = releaseStorePassword
                keyPassword = releaseKeyPassword
                keyAlias = releaseKeyAlias
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        localeFilters += setOf(
            "en", "zh-rCN", "b+zh+Hant", "ja", "ko", "in", "de", "es", "fr", "pt-rBR", "vi", "tr", "ru",
        )
    }
    packaging {
        dex {
            useLegacyPackaging = true
        }
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

@DisableCachingByDefault(because = "The renamed APK is copied after the packaged release APK.")
abstract class RenameReleaseApkTask : DefaultTask() {
    @get:Internal
    abstract val apkDirectory: DirectoryProperty

    @get:Input
    abstract val versionName: Property<String>

    @TaskAction
    fun copyVersionedApk() {
        val outputDirectory = apkDirectory.get().asFile
        val targetFile = outputDirectory.resolve("Melox_${versionName.get()}.apk")
        val sourceFile = outputDirectory
            .listFiles { candidate ->
                candidate.isFile &&
                    candidate.extension == "apk" &&
                    !candidate.name.startsWith("Melox_")
            }
            ?.maxByOrNull { candidate -> candidate.lastModified() }

        check(sourceFile?.isFile == true) {
            "Release APK was not generated in ${outputDirectory.absolutePath}"
        }

        sourceFile.copyTo(targetFile, overwrite = true)
        targetFile.setLastModified(System.currentTimeMillis())
        logger.lifecycle("Versioned release APK: ${targetFile.absolutePath}")
    }
}

val renameReleaseApk = tasks.register<RenameReleaseApkTask>("renameReleaseApk") {
    group = "build"
    description = "Copies the release APK to a versioned filename."
    dependsOn("packageRelease")
    apkDirectory.set(layout.buildDirectory.dir("outputs/apk/release"))
    versionName.set(appVersionName)
}

tasks.matching { task -> task.name == "assembleRelease" }.configureEach {
    dependsOn(renameReleaseApk)
}

configurations.configureEach {
    // Media3's version alignment otherwise prefers the unpatched release over its local variant.
    resolutionStrategy.force("androidx.media3:media3-exoplayer:${libs.versions.media3Exoplayer.get()}")
    resolutionStrategy.dependencySubstitution {
        substitute(module("androidx.compose.ui:ui-android"))
            .using(module("androidx.compose.ui:ui-android:${libs.versions.composeUiPatch.get()}"))
            .because("Allow detached lazy layouts to clean up prefetch without requiring an owner")
    }
}

dependencies {
    implementation(files("libs/media3-decoder-ffmpeg-1.12.0-rc01-ffmpeg9.1-arm64-v8a.aar"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.window)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.markdown)
    implementation(libs.material.color.utilities)
    implementation(libs.miuix.blur)
    implementation(libs.miuix.glass)
    implementation(libs.miuix.symbols)
    implementation(libs.miuix.material)
    implementation(libs.miuix.nav)
    implementation(libs.miuix.preference)
    implementation(libs.miuix.ui)
    implementation(libs.okhttp)
    implementation(libs.reorderable)
    implementation(libs.lyricon.provider)
    implementation(libs.superlyric)
    implementation(files("../third_party/taglib/taglib-scan.aar"))
    implementation(libs.tinypinyin)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
