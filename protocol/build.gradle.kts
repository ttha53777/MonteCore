plugins {
    id("montecore.java-conventions")
    `java-library`
    alias(libs.plugins.protobuf)
}

description = "Messages between coordinator and workers, and their conversion to the engine's types."

dependencies {
    api(project(":engine"))
    api(libs.protobuf.java)

    testImplementation(testFixtures(project(":engine")))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

protobuf {
    protoc {
        artifact = libs.protobuf.protoc.get().toString()
    }
}

tasks.compileJava {
    // The generated code would give these warnings, which the build treats as errors.
    options.compilerArgs.add("-Xlint:-fallthrough,-serial")
}
