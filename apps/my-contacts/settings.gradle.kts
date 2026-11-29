pluginManagement {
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
rootProject.name = "MyContacts"
include(":app")

// Shared AdMob helper (banner + consent) lives in the monorepo at libs/ads-core
include(":ads-core")
project(":ads-core").projectDir = file("../../libs/ads-core")
