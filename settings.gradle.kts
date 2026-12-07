pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/") {
            name = "Fabric"
        }
        // Stonecutter
        maven("https://maven.kikugie.dev/snapshots") {
            content {
                includeGroupAndSubgroups("dev.kikugie")
            }
        }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("dev.kikugie.stonecutter") version "0.9.7"
}

rootProject.name = "kai"
// The shared build script lives in root.gradle.kts so that Stonecutter can own the root build.gradle.kts
rootProject.buildFileName = "root.gradle.kts"

stonecutter {
    create(rootProject) {
        versions("26.1.2", "26.2", "26.3")
        vcsVersion = "26.3"
    }
}
