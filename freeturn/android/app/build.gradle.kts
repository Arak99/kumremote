plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.arak.freeturn"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.arak.freeturn"
        minSdk = 26
        targetSdk = 34
        versionCode = (project.findProperty("vc") as String?)?.toInt() ?: 6
        versionName = (project.findProperty("vn") as String?) ?: "1.5"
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
    buildTypes {
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("rel") }
        debug { signingConfig = signingConfigs.getByName("rel") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("junit:junit:4.13.2")
}
