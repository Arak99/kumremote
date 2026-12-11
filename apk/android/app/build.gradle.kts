plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.arak.sabaijai"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.arak.sabaijai"
        minSdk = 24
        targetSdk = 34
        versionCode = 264
        versionName = "2.64"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }   // v2.61 มือถือจริง (arm64) + เครื่องจำลองที่ใช้ทดสอบ (x86_64) — ไฟล์แอปไม่บวม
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
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17; isCoreLibraryDesugaringEnabled = true }
    packaging { resources { excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/*.kotlin_module", "META-INF/versions/9/OSGI-INF/MANIFEST.MF") } }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
dependencies {
    implementation("androidx.core:core:1.13.1")
    // v2.47 เครื่องเล่นเพลงในแอป: Media3 (เล่น + หน้าล็อก/แจ้งเตือน) · NewPipeExtractor (ดึงเพลงจาก YouTube, GPLv3) · PoToken ผ่าน WebView
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")
    implementation("com.github.TeamNewPipe:nanojson:e9d656ddb49a412a5a0a5d5ef20ca7ef09549996")   // PoToken ใช้อ่าน JSON
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.reactivex.rxjava3:rxjava:3.1.9")
    implementation("io.reactivex.rxjava3:rxandroid:3.0.2")
    implementation("androidx.webkit:webkit:1.11.0")
    // v2.61 เรียก "สบายใจ" ฟังในเครื่อง ไม่ต้องสมัคร: sherpa-onnx (Apache-2.0) — ไฟล์ AAR โหลดตอน build (app.yml) จาก GitHub ของ k2-fsa
    implementation(files("libs/sherpa-onnx-2.0.4.aar"))
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("junit:junit:4.13.2")
}
