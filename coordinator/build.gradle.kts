plugins {
    id("montecore.java-conventions")
    `java-library`
}

description = "Runs a job on workers that connect over the network."

dependencies {
    api(project(":engine"))
    implementation(project(":protocol"))
    implementation(libs.grpc.netty)

    testImplementation(project(":worker"))
    testImplementation(testFixtures(project(":engine")))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
