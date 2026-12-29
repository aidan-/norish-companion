// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    base
    alias(libs.plugins.ktlint)
    alias(libs.plugins.android.application) apply false
    // Align AGP's built-in Kotlin compiler with the Compose compiler.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

tasks.check {
    dependsOn("ktlintCheck", ":app:check")
}
