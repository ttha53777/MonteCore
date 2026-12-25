plugins {
    id("montecore.java-conventions")
    application
}

description = "Compares risk estimates with what happened next. Development only; nothing depends on this module."

dependencies {
    implementation(project(":engine"))
}

application {
    mainClass = "io.github.ttha53777.montecore.backtest.BacktestMain"
}

tasks.run {
    workingDir = layout.settingsDirectory.asFile // So that file names mean what they do in the shell.
}
