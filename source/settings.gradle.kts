pluginManagement {
    val ciAlternateKsp = providers.environmentVariable("HALAQATI_CI_KSP_REPO1").orNull == "1"
    repositories {
        // Scoped fallback only for isolated CI retry, with the identical Maven Central artifacts.
        if (ciAlternateKsp) {
            maven {
                name = "KspMavenCentralAlternate"
                url = uri("https://repo1.maven.org/maven2")
                content { includeGroup("com.google.devtools.ksp") }
            }
        }
        // The pinned KSP marker and implementation are published on Maven Central.
        // Do not ask Google Maven for these coordinates before consulting Central.
        google {
            content {
                excludeGroup("com.google.devtools.ksp")
            }
        }
        mavenCentral {
            if (ciAlternateKsp) content { excludeGroup("com.google.devtools.ksp") }
        }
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
