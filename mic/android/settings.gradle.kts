pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }
rootProject.name = "SabaijaiMic"
include(":app")
include(":othermic") // แอปจำลองสำหรับชุดทดสอบเท่านั้น
