pluginManagement {
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "org.jetbrains.kotlin.jvm") {
                requested.version?.let { useModule("org.jetbrains.kotlin:kotlin-gradle-plugin:$it") }
            }
            if (requested.id.id == "org.jetbrains.kotlin.plugin.serialization") {
                requested.version?.let { useModule("org.jetbrains.kotlin:kotlin-serialization:$it") }
            }
            if (requested.id.id == "org.jetbrains.kotlin.plugin.compose") {
                requested.version?.let { useModule("org.jetbrains.kotlin:compose-compiler-gradle-plugin:$it") }
            }
        }
    }

    repositories {
        // Pinned official Krusty release; scoped to its plugin coordinates.
        maven {
            url = uri("gradle/krusty-gradle-plugin-2.4.21-build.2589/repository")
            content { includeGroup("dev.krustythecompiler") }
        }

        google()

        mavenCentral()

        gradlePluginPortal()

        google {

            content {

                includeGroupByRegex("com\\.android.*")

                includeGroupByRegex("com\\.google.*")

                includeGroupByRegex("androidx.*")

            }

        }

    }

}

dependencyResolutionManagement {

    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)

    repositories {

        google()

        mavenCentral()

        gradlePluginPortal()
        
        maven { url = uri("https://www.jitpack.io") }

    }

}

rootProject.name = "Yhchat Canary"

include(":app")
include(":data")
include(":service")
include(":markdown")
include(":htmltext")
include(":javascript")
include(":player")
include(":live")
include(":rhino-android")
include(":screenshotedit")
project(":screenshotedit").projectDir = file("screenshotedit/app")
