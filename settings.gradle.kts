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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "VideoEditor"

include(":app")

// Kern: reines Datenmodell, Persistenz, Designsystem
include(":core:model")
include(":core:motion")
include(":core:data")
include(":core:designsystem")

// Engine: plattformneutrale Schnittstellen + Android-Implementierung
include(":engine:api")
include(":engine:android")

// Features: je ein Bildschirmbereich
include(":feature:projects")
include(":feature:newproject")
include(":feature:editor")
include(":feature:settings")
include(":feature:media")
include(":feature:sfx")

// Werkzeuge: Screenshot-Tests aller Bildschirme (Paparazzi, ohne Gerät)
include(":tools:screenshots")
