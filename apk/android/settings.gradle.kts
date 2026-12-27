pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral(); maven("https://jitpack.io") } }
rootProject.name = "Sabaijai"
include(":app")
include(":fakemic") // PhoneMic จำลอง (ใช้ไฟล์แบ่งเสียงตัวจริง WakeShare.kt) สำหรับชุดทดสอบเท่านั้น
include(":fakemusic") // แอปจำลอง YouTube Music สำหรับชุดทดสอบเท่านั้น
