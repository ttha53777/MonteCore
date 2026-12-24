import net.ltgt.gradle.errorprone.errorprone

// Build rules shared by every Java module.
plugins {
    java
    id("com.diffplug.spotless")
    id("net.ltgt.errorprone")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

dependencies {
    errorprone(libs.findLibrary("errorprone-core").get())
}

tasks.withType<JavaCompile>().configureEach {
    // Otherwise a build that also formats could compile a file while it is being rewritten.
    mustRunAfter("spotlessApply")
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
    options.errorprone.excludedPaths = ".*/build/generated/.*"
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

spotless {
    java {
        target("src/*/java/**/*.java")
        googleJavaFormat(libs.findVersion("google-java-format").get().requiredVersion)
    }
}
