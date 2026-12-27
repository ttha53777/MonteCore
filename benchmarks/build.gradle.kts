plugins {
    id("montecore.java-conventions")
    application
}

description = "JMH benchmarks. Development only; nothing depends on this module."

dependencies {
    implementation(project(":coordinator"))
    implementation(project(":engine"))
    implementation(project(":worker"))
    implementation(testFixtures(project(":engine")))
    implementation(libs.jmh.core)
    annotationProcessor(libs.jmh.generator)
}

application {
    mainClass = "io.github.ttha53777.montecore.benchmarks.BenchmarkMain"
}

// Example: ./gradlew :benchmarks:jmh --args="BlockBenchmark -p assets=50"
tasks.register<JavaExec>("jmh") {
    group = "verification"
    description = "Runs benchmarks and writes the results and environment to build/results/jmh."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "io.github.ttha53777.montecore.benchmarks.BenchmarkMain"
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
    val results = layout.buildDirectory.dir("results/jmh").get().asFile
    systemProperty("montecore.results", results.path)
    outputs.upToDateWhen { false }
}

// Example, for 500 portfolios from number 5000: ./gradlew :benchmarks:screeningStudy --args="5000 500"
tasks.register<JavaExec>("screeningStudy") {
    group = "verification"
    description = "Compares pricing some paths with pricing all of them, on random portfolios."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "io.github.ttha53777.montecore.benchmarks.ScreeningStudyMain"
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
}
