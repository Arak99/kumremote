plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.arak.freeturn"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.arak.freeturn"
        minSdk = 26
        targetSdk = 34
        versionCode = (project.findProperty("vc") as String?)?.toInt() ?: 28
        versionName = (project.findProperty("vn") as String?) ?: "2.17"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        create("rel") {
            storeFile = file("../signing/freeturn.jks")
            storePassword = "freeturn"
            keyAlias = "freeturn"
            keyPassword = "freeturn"
        }
    }
    sourceSets.getByName("androidTest").assets.srcDirs("../testvideos", "../testhd")
    buildTypes {
        release { isMinifyEnabled = false; ndk { abiFilters += "arm64-v8a" }; signingConfig = signingConfigs.getByName("rel") }
        debug { ndk { abiFilters += "x86_64" }; signingConfig = signingConfigs.getByName("rel") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    packaging { jniLibs { useLegacyPackaging = true } }   // บีบไฟล์ให้เล็ก โหลดเร็ว
    lint { abortOnError = false; checkReleaseBuilds = false }
}
dependencies {
    implementation("org.videolan.android:libvlc-all:3.6.5")   // เล่นวิดีโอชนิดที่มือถือเล่นเองไม่ได้ (LGPL 2.1)
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("junit:junit:4.13.2")
}
