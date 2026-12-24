plugins {
    id("montecore.java-conventions")
    `java-library`
}

description = "Reads local datasets into the engine's types."

dependencies {
    api(project(":engine"))

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    val datasets = layout.settingsDirectory.dir("datasets")
    inputs.dir(datasets).withPropertyName("datasets").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("montecore.datasets", datasets.asFile.path)
}
