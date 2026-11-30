// แอปจำลอง "YouTube Music" ใช้ในเครื่องจำลองเท่านั้น: รับลิงก์ music.youtube.com แล้ว "เล่น" เสียงเงียบ + รับปุ่มหยุด/ต่อไป แล้วจดลง log
plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.arak.fakemusic"
    compileSdk = 34
    defaultConfig { applicationId = "com.google.android.apps.youtube.music"; minSdk = 24; targetSdk = 34; versionCode = 1; versionName = "test" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
