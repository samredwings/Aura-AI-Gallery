pluginManagement {
    // LiteRT-LM 0.19.x resolves Kotlin 2.4 metadata. AGP 8.13.2 embeds
    // R8 8.13.x, which only supports Kotlin metadata through 2.3. Override
    // the embedded shrinker with the first stable R8 line that supports 2.4.
    buildscript {
        repositories {
            mavenCentral()
            maven { url = uri("https://storage.googleapis.com/r8-releases/raw") }
        }
        dependencies {
            classpath("com.android.tools:r8:9.1.29")
        }
    }
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "AuraGallery"
include(":app")
