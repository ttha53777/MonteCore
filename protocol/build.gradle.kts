plugins {
    id("montecore.java-conventions")
    `java-library`
    alias(libs.plugins.protobuf)
}

description = "Messages between coordinator and workers, and their conversion to the engine's types."

dependencies {
    api(project(":engine"))
    api(libs.grpc.protobuf)
    api(libs.grpc.stub)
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
    plugins {
        create("grpc") {
            artifact = libs.grpc.codegen.get().toString()
        }
    }
    generateProtoTasks {
        all().configureEach {
            plugins.create("grpc")
        }
    }
}

tasks.compileJava {
    // The generated code would give these warnings, which the build treats as errors.
    options.compilerArgs.add("-Xlint:-fallthrough,-serial")
}

// Identifies the code that decides results, so that a coordinator can refuse workers that differ.
val sourceDigest = tasks.register<SourceDigest>("sourceDigest") {
    sources.from(layout.settingsDirectory.dir("engine/src/main"), "src/main")
    outputDirectory = layout.buildDirectory.dir("generated/digest")
}

sourceSets.main {
    resources.srcDir(sourceDigest)
}
