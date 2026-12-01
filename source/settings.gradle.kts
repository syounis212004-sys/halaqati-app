pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "HalaqatiNative"
include(":app", ":offline-db")
if (providers.gradleProperty("includeBenchmark").orNull == "true") include(":benchmark")
