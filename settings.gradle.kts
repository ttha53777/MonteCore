plugins {
    // Lets Gradle download the Java 21 toolchain when it is not installed locally.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
    }
}

rootProject.name = "montecore"

include("backtest")
include("benchmarks")
include("cli")
include("cluster")
include("coordinator")
include("data")
include("engine")
include("protocol")
include("worker")
