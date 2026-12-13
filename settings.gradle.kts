pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // r229: GeckoView is published to Mozilla's Maven repo, not Maven Central.
        maven { url = uri("https://maven.mozilla.org/maven2/") }
    }
}

rootProject.name = "Gearslip"
include(":gearslip")
// include(":ksdump")
 