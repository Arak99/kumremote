// แอปจำลอง "แอปอื่นในมือถือที่ใช้ไมค์" (เช่น โหมดคุยเสียงของแอป Claude) — ใช้ในชุดทดสอบเท่านั้น ไม่ได้แจกให้ใคร
plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.arak.othermic"
    compileSdk = 34
    defaultConfig { applicationId = "com.arak.othermic"; minSdk = 24; targetSdk = 34; versionCode = 1; versionName = "1.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
