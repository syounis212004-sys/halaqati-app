plugins { kotlin("jvm") version "2.2.21" }
repositories { mavenCentral() }
kotlin {
    jvmToolchain(17)
    sourceSets.main {
        kotlin.srcDir("../../../source/app/src/main/java/com/mohammedsamir/halaqati/domain/report/v2")
        kotlin.srcDir("../../data/jvm/src/main/kotlin")
        kotlin.srcDir("../../state/jvm/src/main/kotlin")
        kotlin.srcDir("../pinned-p6-source")
        kotlin.srcDir("../pinned-p2-source")
    }
}
dependencies { testImplementation("junit:junit:4.13.2") }
tasks.test { useJUnit(); testLogging { events("passed","failed","skipped") } }
