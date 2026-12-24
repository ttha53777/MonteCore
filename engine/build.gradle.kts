plugins {
    `java-library`
    alias(libs.plugins.errorprone)
    alias(libs.plugins.spotless)
}

description = "Deterministic financial computation. No I/O, networking, or runtime dependencies."

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

// This module must have no runtime dependencies; see docs/architecture.md.
dependencies {
    errorprone(libs.errorprone.core)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.test {
    useJUnitPlatform()
}

spotless {
    java {
        googleJavaFormat(libs.versions.google.java.format.get())
    }
}
