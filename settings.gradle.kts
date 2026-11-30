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
                includeVersionByRegex(
                    "top\\.yukonga\\.miuix\\.kmp",
                    "miuix-(blur|core|glass|icons-symbol|material|nav|preference|squircle|ui)-android",
                    "0\\.9\\.5-rc02-melox-[a-f0-9]+",
                )
            }
        }
        google()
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
