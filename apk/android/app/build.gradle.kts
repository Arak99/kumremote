plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.arak.sabaijai"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.arak.sabaijai"
        minSdk = 24
        targetSdk = 34
        versionCode = 246
        versionName = "2.46"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        create("rel") {
            storeFile = file("../signing/sabaijai.jks")
            storePassword = "sabaijai"
            keyAlias = "sabaijai"
            keyPassword = "sabaijai"
        }
    }
    buildTypes {
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("rel") }
        debug { signingConfig = signingConfigs.getByName("rel") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
dependencies {
    implementation("androidx.core:core:1.13.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("junit:junit:4.13.2")
}
