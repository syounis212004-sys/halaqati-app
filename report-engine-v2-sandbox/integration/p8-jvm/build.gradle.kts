plugins {
    kotlin("jvm") version "2.2.21"
    application
}
repositories { mavenCentral() }
kotlin {
    jvmToolchain(17)
    sourceSets.main {
        kotlin.srcDir("../pinned-p8-host")
        kotlin.srcDir("../pinned-p8-contract")
    }
}
application { mainClass.set("com.mohammedsamir.halaqati.perf.ReportPerformanceV2HostMainKt") }
