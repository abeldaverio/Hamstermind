// Gradle reads this file before any build script, so it is where repositories
// and the module list are declared.

pluginManagement {
    repositories {
        // `google()` is filtered to the groups it actually serves. Without the
        // filter Gradle asks dl.google.com for every plugin — including Kotlin,
        // which only lives on Maven Central — and each miss is a wasted HTTP
        // round trip on a cold build.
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
    // Refuse per-module repositories. A module that declares its own is how a
    // build ends up resolving the same artifact from two places with different
    // contents, which is both a reproducibility and a supply-chain problem.
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

// Shows up as the project name in Android Studio. The APK name comes from the
// module (`app`), not from this.
rootProject.name = "Hamstermind"

include(":app")
