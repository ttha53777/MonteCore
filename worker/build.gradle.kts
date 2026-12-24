plugins {
    id("montecore.java-conventions")
    application
}

description = "Simulates blocks for a coordinator."

dependencies {
    implementation(project(":engine"))
    implementation(project(":protocol"))
    implementation(libs.grpc.netty)
}

application {
    mainClass = "io.github.ttha53777.montecore.worker.WorkerMain"
    // A worker that ran out of memory must not linger. Others will repeat its blocks.
    applicationDefaultJvmArgs = listOf("-XX:+ExitOnOutOfMemoryError")
}
