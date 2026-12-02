// Top-level build file where you can add configuration options common to all sub-projects/modules.
buildscript {
    dependencies {
        // AGP 9 has built-in Kotlin, pinned to 2.2. AndroidX and Filament now ship
        // Kotlin 2.4 metadata, so raise the Kotlin Gradle plugin AGP runs on.
        // Kept on the same catalog version as the Compose compiler plugin.
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
