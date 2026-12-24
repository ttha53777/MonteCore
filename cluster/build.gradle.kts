plugins {
    id("montecore.java-conventions")
    application
}

description = "Checks a Docker cluster against known results. Development only; nothing depends on this module."

dependencies {
    implementation(project(":coordinator"))
    implementation(testFixtures(project(":engine")))
}

application {
    mainClass = "io.github.ttha53777.montecore.cluster.ClusterCheck"
}
