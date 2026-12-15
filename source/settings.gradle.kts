pluginManagement {
    repositories {
        // The pinned KSP marker and implementation are published on Maven Central.
        // Do not ask Google Maven for these coordinates before consulting Central.
        google {
            content {
                excludeGroup("com.google.devtools.ksp")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "HalaqatiNative"
include(":app", ":offline-db")
if (providers.gradleProperty("includeBenchmark").orNull == "true") include(":benchmark")
