pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven {
            url = uri("third_party/media3-exoplayer/maven")
            content {
                includeModule("androidx.media3", "media3-exoplayer")
            }
        }
        maven {
            url = uri("third_party/compose-ui/maven")
            content {
                includeModule("androidx.compose.ui", "ui-android")
            }
        }
        exclusiveContent {
            forRepository { maven { url = uri("third_party/miuix/maven") } }
            filter {
                includeModuleByRegex(
                    "top\\.yukonga\\.miuix\\.kmp",
                    "miuix-(blur|core|glass|icons-symbol|material|nav|preference|squircle|ui)(-android)?",
                )
            }
        }
        exclusiveContent {
            forRepository { maven { url = uri("https://jitpack.io") } }
            filter { includeModule("com.github.HChenX", "SuperLyricApi") }
        }
        google()
        maven {
            url = uri("https://repo1.maven.org/maven2")
        }
        mavenCentral()
        maven {
            url = uri("https://maven.aliyun.com/repository/public")
            content {
                includeGroup("com.github.promeg")
            }
        }
    }
}

rootProject.name = "Melox"
include(":app")
