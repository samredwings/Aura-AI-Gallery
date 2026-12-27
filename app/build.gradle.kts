import java.net.URL
import java.net.URI
import java.io.File
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.roborazzi)
}

dependencyLocking {
    lockAllConfigurations()
}

configurations.configureEach {
    if (name.startsWith("_internal-unified-test-platform-")) {
        resolutionStrategy.eachDependency {
            if (requested.group == "io.netty") {
                useVersion("4.1.137.Final")
                because("Fix GHSA-c4c3-7fpv-j4q5 in host-side Android test-platform dependencies.")
            }
        }
    }
}

val githubRunNumber = System.getenv("GITHUB_RUN_NUMBER")?.toLongOrNull()?.takeIf { it > 0L }
val resolvedRunNumber = githubRunNumber ?: 1L
val generatedVersionCode = (resolvedRunNumber.coerceAtMost(Int.MAX_VALUE.toLong() - 1_000L) + 1_000L).toInt()
val tagVersionName = System.getenv("GITHUB_REF_NAME")
    ?.takeIf { it.startsWith("v") }
    ?.removePrefix("v")
val releaseVersionPattern = Regex("""\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?(?:\+[0-9A-Za-z.-]+)?""")
require(tagVersionName == null || releaseVersionPattern.matches(tagVersionName)) {
    "Release tags must use vMAJOR.MINOR.PATCH (optional pre-release/build metadata), got: ${System.getenv("GITHUB_REF_NAME")}"
}
val generatedVersionName = tagVersionName ?: githubRunNumber?.let { "0.1.0-$it" } ?: "0.1.0-dev"

val supportedAbis = setOf("arm64-v8a", "armeabi-v7a", "x86_64")
val requestedAbis = providers.gradleProperty("auraAbiFilters")
    .orNull
    ?.split(',')
    ?.map(String::trim)
    ?.filter(String::isNotEmpty)
    ?.toSet()
    ?: supportedAbis
require(requestedAbis.isNotEmpty() && requestedAbis.all(supportedAbis::contains)) {
    "auraAbiFilters must contain one or more supported ABIs: ${supportedAbis.joinToString()}"
}

val releaseSigningValues = listOf(
    "AURA_RELEASE_STORE_FILE",
    "AURA_RELEASE_STORE_PASSWORD",
    "AURA_RELEASE_KEY_ALIAS",
    "AURA_RELEASE_KEY_PASSWORD",
).associateWith { System.getenv(it)?.takeIf(String::isNotBlank) }
val releaseSigningConfigured = releaseSigningValues.values.all { it != null }

val NCNN_RELEASE_TAG = "20261020"
val NCNN_ANDROID_ARCHIVE_SHA256 = "6e0c5f9b397faf32b923de2ef6210af9bf375851869dceff06a8005331981086"
val NCNN_ANDROID_ARCHIVE_URL =
    "https://github.com/Tencent/ncnn/releases/download/20261020/ncnn-20261020-android-vulkan.zip"

val ncnnPackageRoot = layout.buildDirectory.dir("ncnn/ncnn-20261020-android-vulkan")
val ncnnArchiveFile = layout.buildDirectory.file("ncnn/ncnn-20261020-android-vulkan.zip")

fun calculateSha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
}

val downloadNcnnAndroid by tasks.registering {
    val requiredAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64")
    val archive = ncnnArchiveFile.get().asFile
    val packageRoot = ncnnPackageRoot.get().asFile
    val configFiles = requiredAbis.map { abi ->
        File(packageRoot, "$abi/lib/cmake/ncnn/ncnnConfig.cmake")
    }

    outputs.file(archive)
    outputs.dir(packageRoot)
    outputs.upToDateWhen {
        archive.isFile &&
            calculateSha256(archive) == NCNN_ANDROID_ARCHIVE_SHA256 &&
            configFiles.all { it.isFile }
    }

    doLast {
        archive.parentFile.mkdirs()
        if (!archive.isFile || calculateSha256(archive) != NCNN_ANDROID_ARCHIVE_SHA256) {
            val temporaryArchive = File(archive.parentFile, archive.name + ".download")
            try {
                URI.create(NCNN_ANDROID_ARCHIVE_URL).toURL()
                    .openConnection().apply {
                        connectTimeout = 60_000
                        readTimeout = 180_000
                    }
                    .getInputStream().use { input ->
                        temporaryArchive.outputStream().buffered().use(input::copyTo)
                    }
                val actualSha256 = calculateSha256(temporaryArchive)
                check(actualSha256 == NCNN_ANDROID_ARCHIVE_SHA256) {
                    "NCNN Android archive SHA-256 mismatch: $actualSha256"
                }
                Files.move(
                    temporaryArchive.toPath(),
                    archive.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } finally {
                temporaryArchive.delete()
            }
        }

        if (!configFiles.all(File::isFile)) {
            val temporaryRoot = File(packageRoot.parentFile, packageRoot.name + ".extracting")
            temporaryRoot.deleteRecursively()
            temporaryRoot.mkdirs()
            try {
                val canonicalRoot = temporaryRoot.canonicalFile
                val archiveTopLevel = "ncnn-$NCNN_RELEASE_TAG-android-vulkan/"
                ZipFile(archive).use { zip ->
                    zip.entries().asSequence().forEach { entry ->
                        require(entry.name.startsWith(archiveTopLevel)) {
                            "NCNN archive contains an unexpected top-level path: ${entry.name}"
                        }
                        val relativePath = entry.name.removePrefix(archiveTopLevel)
                        if (relativePath.isEmpty()) return@forEach

                        val destination = File(canonicalRoot, relativePath).canonicalFile
                        require(destination.toPath().startsWith(canonicalRoot.toPath())) {
                            "NCNN archive contains an unsafe path: ${entry.name}"
                        }
                        if (entry.isDirectory) {
                            destination.mkdirs()
                        } else {
                            destination.parentFile.mkdirs()
                            zip.getInputStream(entry).use { input ->
                                destination.outputStream().buffered().use(input::copyTo)
                            }
                        }
                    }
                }

                val missingConfigs = requiredAbis.filter { abi ->
                    !File(temporaryRoot, "$abi/lib/cmake/ncnn/ncnnConfig.cmake").isFile
                }
                check(missingConfigs.isEmpty()) {
                    "NCNN archive is missing CMake packages for ABIs: ${missingConfigs.joinToString()}"
                }

                packageRoot.deleteRecursively()
                Files.move(temporaryRoot.toPath(), packageRoot.toPath())
            } finally {
                temporaryRoot.deleteRecursively()
            }
        }
    }
}

val sceneEmbeddingModel = layout.projectDirectory.file("src/main/assets/mobilenet_v3_small.tflite")
val sceneEmbeddingModelSha256 = "bbbb4c51a55a53905af1daec995ca1aae355046f8839bb8c9f5ce9271394bc40"
val downloadSceneEmbeddingModel by tasks.registering {
    outputs.file(sceneEmbeddingModel)
    outputs.upToDateWhen {
        val file = sceneEmbeddingModel.asFile
        file.isFile && file.inputStream().use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
            digest.digest().joinToString("") { byte -> "%02x".format(byte) } == sceneEmbeddingModelSha256
        }
    }
    doLast {
        val output = sceneEmbeddingModel.asFile
        output.parentFile.mkdirs()
        if (!output.isFile || !outputs.files.singleFile.inputStream().use { input ->
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
                digest.digest().joinToString("") { byte -> "%02x".format(byte) } == sceneEmbeddingModelSha256
            }) {
            val temporary = output.resolveSibling(output.name + ".download")
            try {
                URI.create("https://storage.googleapis.com/mediapipe-models/image_embedder/mobilenet_v3_small/float32/1/mobilenet_v3_small.tflite").toURL()
                    .openConnection().apply { connectTimeout = 30_000; readTimeout = 60_000 }
                    .getInputStream().use { input -> temporary.outputStream().use(input::copyTo) }
                val digest = MessageDigest.getInstance("SHA-256")
                temporary.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        digest.update(buffer, 0, count)
                    }
                }
                val actual = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
                check(actual == sceneEmbeddingModelSha256) { "Scene embedding model checksum mismatch: $actual" }
                Files.move(temporary.toPath(), output.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } finally {
                temporary.delete()
            }
        }
    }
}

val faceEmbeddingModel = layout.projectDirectory.file("src/main/assets/sface_2021dec_int8.onnx")
val faceEmbeddingModelSha256 = "2b0e941e6f16cc048c20aee0c8e31f569118f65d702914540f7bfdc14048d78a"
val downloadFaceEmbeddingModel by tasks.registering {
    outputs.file(faceEmbeddingModel)
    outputs.upToDateWhen {
        val file = faceEmbeddingModel.asFile
        file.isFile && file.inputStream().use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
            digest.digest().joinToString("") { byte -> "%02x".format(byte) } == faceEmbeddingModelSha256
        }
    }
    doLast {
        val output = faceEmbeddingModel.asFile
        output.parentFile.mkdirs()
        val temporary = output.resolveSibling(output.name + ".download")
        try {
            URI.create("https://huggingface.co/opencv/opencv_zoo/resolve/main/models/face_recognition_sface/face_recognition_sface_2021dec_int8.onnx")
                .toURL().openConnection().apply { connectTimeout = 30_000; readTimeout = 120_000 }
                .getInputStream().use { input -> temporary.outputStream().use(input::copyTo) }
            val digest = MessageDigest.getInstance("SHA-256")
            temporary.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            val actual = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
            check(actual == faceEmbeddingModelSha256) { "SFace model checksum mismatch: $actual" }
            Files.move(temporary.toPath(), output.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temporary.delete()
        }
    }
}

tasks.named("preBuild").configure {
    dependsOn(downloadSceneEmbeddingModel, downloadFaceEmbeddingModel, downloadNcnnAndroid)
}

// CMake configuration happens before the Android preBuild task. Make the pinned NCNN package
// available before every ABI/variant native configure and build task.
tasks.configureEach {
    if (name.startsWith("configureCMake") || name.startsWith("buildCMake")) {
        dependsOn(downloadNcnnAndroid)
    }
}

android {
    namespace = "ai.sakana.aura.gallery"
    compileSdk = 36
    ndkVersion = "30.0.16248370"

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    defaultConfig {
        applicationId = "ai.sakana.aura.gallery"
        minSdk = 26
        targetSdk = 36
        versionCode = generatedVersionCode
        versionName = generatedVersionName

        ndk {
            abiFilters += requestedAbis
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DNCNN_ROOT=${ncnnPackageRoot.get().asFile.absolutePath}",
                    "-DAURA_NCNN_VERSION=$NCNN_RELEASE_TAG",
                )
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = file(releaseSigningValues.getValue("AURA_RELEASE_STORE_FILE")!!)
                storeType = System.getenv("AURA_RELEASE_STORE_TYPE")?.takeIf(String::isNotBlank) ?: "PKCS12"
                storePassword = releaseSigningValues.getValue("AURA_RELEASE_STORE_PASSWORD")
                keyAlias = releaseSigningValues.getValue("AURA_RELEASE_KEY_ALIAS")
                keyPassword = releaseSigningValues.getValue("AURA_RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            // Once repository signing secrets are configured, use one stable
            // identity for CI debug APKs and signed release builds.
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        release {
            isMinifyEnabled = true
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    constraints {
        implementation("com.google.guava:guava:33.7.2-android") {
            because("Fix CVE-2026-102554 in the MediaPipe Android runtime dependency graph.")
        }
        implementation("com.google.protobuf:protobuf-javalite:4.27.5") {
            because("Fix CVE-2024-7254 in the MediaPipe Android runtime dependency graph.")
        }
    }
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.runtime)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.core.ktx)
    implementation(libs.coil.compose)
    implementation(libs.coil)
    implementation(libs.mediapipe.tasks.vision)
    implementation(libs.mlkit.face.detection)
    implementation(libs.onnxruntime.android)
    implementation(libs.litertlm.android)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.androidx.exifinterface)
    implementation(libs.gson)
    implementation(libs.okhttp)
    // Room 2.8.5 migration tooling uses serialization 1.8.1; align the app runtime
    // with it to avoid resolving the older lifecycle-transitive 1.7.3 core.
    implementation(libs.kotlinx.serialization.core)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    ksp(libs.room.compiler)
    ksp(libs.androidx.hilt.compiler)
    ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:2.4.21")
    // LiteRT-LM 0.19.x carries Kotlin metadata 2.4; keep Hilt 2.52 on AGP 8.13
    // by supplying a reader that understands that metadata on the KSP processor path.

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)

    implementation(libs.timber)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.security.crypto)
    implementation(libs.play.services.auth)

    testImplementation(libs.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.espresso.core)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
    releaseImplementation(libs.compose.ui.test.manifest)
}

// Room's schema export directory is shared by Android variants. Serialize the two KSP
// compiler tasks so debug and release cannot read/write the same schema JSON concurrently.
tasks.matching { it.name == "kspReleaseKotlin" }.configureEach {
    mustRunAfter("kspDebugKotlin")
}

tasks.register("printResolvedVersion") {
    group = "verification"
    description = "Print the generated Android version values for CI verification."
    doLast {
        println("AURA_VERSION_CODE=$generatedVersionCode")
        println("AURA_VERSION_NAME=$generatedVersionName")
    }
}

roborazzi {
    outputDir.set(file("src/screenshots"))
}
