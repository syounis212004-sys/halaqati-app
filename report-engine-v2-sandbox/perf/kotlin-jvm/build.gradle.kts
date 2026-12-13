plugins {
    kotlin("jvm") version "2.2.21"
    application
}

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(17)
}

sourceSets {
    main {
        kotlin.srcDir("../../../../source/app/src/main/java/com/mohammedsamir/halaqati/domain/report/v2")
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

application {
    mainClass.set("com.mohammedsamir.halaqati.perf.ReportPerformanceV2HostMainKt")
}
