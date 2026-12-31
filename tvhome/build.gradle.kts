import java.util.Properties
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("com.android.application")
    kotlin("android")
}

// The Los Angeles panel for Robert's Google TV. Not a watch or phone app: install it with deploy-tv.ps1.

val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}

// The calendar, weather and Bengals readers are My Day's own files, copied at build time, so there is one of each.
val sharedDay by tasks.registering(Sync::class) {
    from("../myday/src/main/java") {
        include(listOf("Agenda", "Alerts", "Bengals", "Data", "Weather").map { "com/shieldrj/myday/$it.kt" })
    }
    from("../app/src/main/java") {
        include("com/shieldrj/schoolperiod/airquality/**", "com/shieldrj/schoolperiod/engine/**", "com/shieldrj/schoolperiod/model/**")
        exclude("**/AirQualityRepository.kt")
    }
    into(layout.buildDirectory.dir("shared-day"))
}

android {
    namespace = "com.shieldrj.tvhome"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.shieldrj.tvhome"
        minSdk = 34
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "PLACE", "\"" + localProps.getProperty("tv.place", "").trim() + "\"")
    }
    buildTypes { debug { applicationIdSuffix = ".debug" } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlinOptions { jvmTarget = "21" }
    buildFeatures { buildConfig = true }
    sourceSets["main"].kotlin.srcDir(layout.buildDirectory.dir("shared-day"))
}

tasks.withType<KotlinCompile>().configureEach { dependsOn(sharedDay) }

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
