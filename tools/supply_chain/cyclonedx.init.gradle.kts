import org.cyclonedx.gradle.CyclonedxPlugin

// Keep the SBOM generator outside the application plugin catalog so this
// reporting tool does not change the app's runtime or release dependency graph.
initscript {
    repositories {
        gradlePluginPortal()
    }
    dependencies {
        classpath("org.cyclonedx.bom:org.cyclonedx.bom.gradle.plugin:3.6.1")
    }
}

rootProject {
    apply<CyclonedxPlugin>()
}
