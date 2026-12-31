import java.util.Properties
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("com.android.application")
    kotlin("android")
}

// The My Day card for Robert's phone. Not a watch app: install it with deploy-phone.ps1.

val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
fun quoted(key: String) = "\"" + localProps.getProperty(key, "").trim().replace("\\", "\\\\").replace("\"", "\\\"") + "\""

// The bell schedule and the home air reader are the watch app's own files, copied at build time, so
// there is one bell schedule. AirQualityRepository is left out because it needs the watch app's settings.
val sharedSchool by tasks.registering(Sync::class) {
    from("../app/src/main/java") {
        include("com/shieldrj/schoolperiod/engine/**", "com/shieldrj/schoolperiod/model/**", "com/shieldrj/schoolperiod/airquality/**")
        exclude("**/AirQualityRepository.kt")
    }
    into(layout.buildDirectory.dir("shared-school"))
}

android {
    namespace = "com.shieldrj.myday"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.shieldrj.myday"
        minSdk = 34
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "AIR_TOKEN", quoted("airgradient.token"))
        buildConfigField("String", "AIR_SERIAL", quoted("airgradient.serialno"))
    }
    buildTypes { debug { applicationIdSuffix = ".debug" } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlinOptions { jvmTarget = "21" }
    buildFeatures { buildConfig = true }
    sourceSets["main"].kotlin.srcDir(layout.buildDirectory.dir("shared-school"))
}

tasks.withType<KotlinCompile>().configureEach { dependsOn(sharedSchool) }

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
    // Android's own org.json is an empty shell in unit tests.
    testImplementation("org.json:json:20240303")
}
