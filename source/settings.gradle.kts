pluginManagement {
    val ciKspRepository = when (providers.environmentVariable("HALAQATI_CI_KSP_REPO").orNull) {
        "mirror" -> "https://maven-central.storage-download.googleapis.com/maven2"
        "repo1" -> "https://repo1.maven.org/maven2"
        else -> null
    }
    repositories {
        // Scoped fallback only for isolated CI retry, with the identical Maven Central artifacts.
        if (ciKspRepository != null) {
            maven {
                name = "KspMavenCentralAlternate"
                url = uri(ciKspRepository)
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
            if (ciKspRepository != null) content { excludeGroup("com.google.devtools.ksp") }
        }
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    val ciRobolectricRepository = when (providers.environmentVariable("HALAQATI_CI_ROBOLECTRIC_REPO").orNull) {
        "mirror" -> "https://maven-central.storage-download.googleapis.com/maven2"
        "repo1" -> "https://repo1.maven.org/maven2"
        else -> null
    }
    repositories {
        google()
        mavenCentral()
        if (ciRobolectricRepository != null) {
            exclusiveContent {
                forRepository {
                    maven {
                        name = "RobolectricRuntimeMavenCentralAlternate"
                        url = uri(ciRobolectricRepository)
                    }
                }
                filter { includeVersion("org.robolectric", "nativeruntime-dist-compat", "1.0.16") }
            }
        }
    }
}
rootProject.name = "HalaqatiNative"
include(":app", ":offline-db")
if (providers.gradleProperty("includeBenchmark").orNull == "true") include(":benchmark")
