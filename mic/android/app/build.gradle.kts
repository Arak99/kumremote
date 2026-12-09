plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.arak.sabaijaimic"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.arak.sabaijaimic"
        minSdk = 24
        targetSdk = 34
        versionCode = (project.findProperty("vc") as String?)?.toInt() ?: 19
        versionName = (project.findProperty("vn") as String?) ?: "2.10"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        create("rel") {
            storeFile = file("../signing/sabaijaimic.jks")
            storePassword = "sabaijaimic"
            keyAlias = "sabaijaimic"
            keyPassword = "sabaijaimic"
        }
    }
    buildTypes {
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("rel") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("junit:junit:4.13.2")
}
