plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.oddf0x.halynmotion"
    compileSdk = 35
    defaultConfig {
        val studioRebuild = project.findProperty("studioRebuild")?.toString() == "true"
        val glassDockPreview = project.findProperty("glassDockPreview")?.toString() == "true"
        val previewBuild = project.findProperty("quietPreview")?.toString() == "true"
        val repairPreview = project.findProperty("repairPreview")?.toString() == "true"
        val livingPreview = project.findProperty("livingPreview")?.toString() == "true"
        val fluidPreview = project.findProperty("fluidPreview")?.toString() == "true"
        applicationId = when {
            studioRebuild -> "com.oddf0x.halynmotion.rebuild"
            glassDockPreview -> "com.oddf0x.halynmotion.dockstudiopreview"
            repairPreview -> "com.oddf0x.halynmotion.repairpreview"
            fluidPreview -> "com.oddf0x.halynmotion.fluidpreview"
            livingPreview -> "com.oddf0x.halynmotion.livingpreview"
            previewBuild -> "com.oddf0x.halynmotion.quietpreview"
            else -> "com.oddf0x.halynmotion"
        }
        manifestPlaceholders["launcherActivity"] = if (studioRebuild)
            "com.oddf0x.halynmotion.RebuiltStudioActivity" else "com.oddf0x.halynmotion.MainActivity"
        manifestPlaceholders["appTitle"] = when {
            studioRebuild -> "HALYN Rebuilt"
            glassDockPreview -> "HALYN Dock Studio"
            repairPreview -> "HALYN Repair Test"
            fluidPreview -> "HALYN Fluid Preview"
            livingPreview -> "HALYN Living Preview"
            previewBuild -> "HALYN Quiet Preview"
            else -> "@string/app_name"
        }
        manifestPlaceholders["wallpaperTitle"] = when {
            studioRebuild -> "HALYN Rebuilt Wallpaper"
            glassDockPreview -> "HALYN Dock Studio Wallpaper"
            repairPreview -> "HALYN Repair Wallpaper"
            fluidPreview -> "HALYN Fluid Wallpaper"
            livingPreview -> "HALYN Living Wallpaper"
            previewBuild -> "HALYN Quiet Preview Wallpaper"
            else -> "@string/wallpaper_name"
        }
        minSdk = 33
        targetSdk = 35
        versionCode = 100
        versionName = "1.0.0-preview.1"
    }
    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    implementation("com.google.android.gms:play-services-base:18.11.1")
}
