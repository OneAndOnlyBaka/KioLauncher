// SPDX-License-Identifier: GPL-3.0-or-later
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // The SIP library of the telephone app is published by its makers only here.
        maven("https://download.linphone.org/maven_repository") {
            content { includeGroup("org.linphone") }
        }
    }
}

rootProject.name = "KioLauncher"
include(":app", ":phone")
