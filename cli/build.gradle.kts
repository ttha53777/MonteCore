plugins {
    id("montecore.java-conventions")
    application
}

description = "Command-line tool that reports the risk of a portfolio."
version = "0.2.0-SNAPSHOT"

dependencies {
    implementation(project(":data"))
    implementation(project(":engine"))
    implementation(libs.jackson.databind)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

application {
    applicationName = "montecore"
    mainClass = "io.github.ttha53777.montecore.cli.Main"
}

distributions.main {
    distributionBaseName = "montecore"
    contents {
        val root = layout.settingsDirectory
        from(root.file("LICENSE"))
        // Enough to try it without cloning the repository.
        into("examples") {
            from(root.file("examples/portfolio.json"))
            from(root.file("datasets/synthetic-prices.csv")) { rename { "prices.csv" } }
        }
    }
}

tasks.processResources {
    val properties = mapOf("version" to version.toString())
    inputs.properties(properties)
    filesMatching("**/version.txt") { expand(properties) }
}

// The tests run the example in the README, so that it cannot become wrong.
tasks.test {
    val root = layout.settingsDirectory
    inputs.files(root.file("README.md"), root.dir("examples"), root.dir("datasets"))
        .withPropertyName("example")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("montecore.root", root.asFile.path)
}
