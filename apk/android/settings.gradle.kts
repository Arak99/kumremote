pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }
rootProject.name = "Sabaijai"
include(":app")
include(":fakemusic") // แอปจำลอง YouTube Music สำหรับชุดทดสอบเท่านั้น
