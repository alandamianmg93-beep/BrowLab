import java.net.URL
import java.security.MessageDigest

val stableDebugStoreFile = providers.environmentVariable("BROWLAB_SIGNING_STORE_FILE").orNull
val stableDebugStorePassword = providers.environmentVariable("BROWLAB_SIGNING_STORE_PASSWORD").orNull
val stableDebugKeyAlias = providers.environmentVariable("BROWLAB_SIGNING_KEY_ALIAS").orNull
val stableDebugKeyPassword = providers.environmentVariable("BROWLAB_SIGNING_KEY_PASSWORD").orNull

if (!stableDebugStoreFile.isNullOrBlank()) {
    check(!stableDebugStorePassword.isNullOrBlank()) { "Missing BROWLAB_SIGNING_STORE_PASSWORD." }
    check(!stableDebugKeyAlias.isNullOrBlank()) { "Missing BROWLAB_SIGNING_KEY_ALIAS." }
    check(!stableDebugKeyPassword.isNullOrBlank()) { "Missing BROWLAB_SIGNING_KEY_PASSWORD." }
}

plugins {
    id("com.android.application")
}

android {
    namespace = "com.browlab.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.browlab.app"
        minSdk = 28
        targetSdk = 35
        versionCode = 16
        versionName = "0.5.3"

        // The first supported build targets modern arm64 Android phones.
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    signingConfigs {
        if (!stableDebugStoreFile.isNullOrBlank()) {
            create("browlabStableDebug") {
                storeFile = file(stableDebugStoreFile)
                storePassword = stableDebugStorePassword
                keyAlias = stableDebugKeyAlias
                keyPassword = stableDebugKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // CI debug builds use a persistent key when configured. Without it,
            // Android/Gradle falls back to the runner's temporary debug key.
            if (!stableDebugStoreFile.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("browlabStableDebug")
            }
        }
    }
}

val modelFile = layout.projectDirectory.file("src/main/assets/face_landmarker.task")
val modelUrl = "https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task"
val expectedModelSha256 = "64184e229b263107bc2b804c6625db1341ff2bb731874b0bcc2fe6544e0bc9ff"

val fetchFaceLandmarkerModel by tasks.registering {
    outputs.file(modelFile)
    doLast {
        val destination = modelFile.asFile
        destination.parentFile.mkdirs()
        if (!destination.exists() || destination.length() == 0L) {
            logger.lifecycle("BrowLab: downloading the official Face Landmarker model...")
            URL(modelUrl).openStream().use { input ->
                destination.outputStream().use { output -> input.copyTo(output) }
            }
        }
        val digest = MessageDigest.getInstance("SHA-256")
        destination.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (actual != expectedModelSha256) {
            destination.delete()
            error("Face Landmarker model SHA-256 mismatch. Expected $expectedModelSha256, got $actual. The invalid file was removed; run the build again to redownload it.")
        }
        logger.lifecycle("BrowLab: model verified ($actual)")
    }
}

tasks.named("preBuild").configure {
    dependsOn(fetchFaceLandmarkerModel)
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")

    val cameraX = "1.6.2"
    implementation("androidx.activity:activity:1.10.1")
    implementation("androidx.core:core:1.16.0")
    implementation("androidx.camera:camera-camera2:$cameraX")
    implementation("androidx.camera:camera-lifecycle:$cameraX")
    implementation("androidx.camera:camera-view:$cameraX")
    implementation("com.google.mediapipe:tasks-vision:1.5.0")
}
