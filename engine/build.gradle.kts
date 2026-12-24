plugins {
    id("montecore.java-conventions")
    `java-library`
    `java-test-fixtures`
}

description = "Deterministic financial computation. No I/O, networking, or runtime dependencies."

// This module must have no runtime dependencies; see docs/architecture.md.
dependencies {
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
