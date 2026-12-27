// PhoneMic จำลอง ใช้ในเครื่องจำลองเท่านั้น: ชื่อแอปเดียวกับตัวจริง + ไฟล์ WakeShare.kt ตัวจริง (คัดลอกจาก mic/ ตอนสร้าง) → ทดสอบการแบ่งเสียงข้ามแอปจริงๆ
plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
copy { from("../../../mic/android/app/src/main/java/com/arak/sabaijaimic/WakeShare.kt"); into("src/main/java/com/arak/sabaijaimic") }
android {
    namespace = "com.arak.sabaijaimic"
    compileSdk = 34
    defaultConfig { applicationId = "com.arak.sabaijaimic"; minSdk = 24; targetSdk = 34; versionCode = 1; versionName = "test" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
