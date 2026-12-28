plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.ktlint)
}

val releaseVersion = providers.gradleProperty("norishVersion").get()
val component = "(0|[1-9][0-9]{0,2})"
val (major, minor, patch) = requireNotNull(
    Regex("$component\\.$component\\.$component").matchEntire(releaseVersion)
) { "norishVersion must be MAJOR.MINOR.PATCH (0–999 per component)" }.destructured
val releaseCode = major.toInt() * 1_000_000 + minor.toInt() * 1_000 + patch.toInt()
require(releaseCode > 0) { "Android requires a positive version code" }

android {
    namespace = "au.aidan.norishcompanion"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "au.aidan.norishcompanion"
        minSdk = 26
        targetSdk = 37
        versionCode = releaseCode
        versionName = releaseVersion

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    sourceSets.getByName("androidTest").assets.srcDir("schemas")
}

tasks.named("check") {
    dependsOn("ktlintCheck")
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.work)
    implementation(libs.okhttp)
    implementation(libs.json)
    implementation(libs.datastore)
    implementation(libs.coroutines.android)
    implementation(libs.androidx.lifecycle.compose)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.coroutines.test)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.icons)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.mockwebserver)
    androidTestImplementation(libs.room.testing)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
