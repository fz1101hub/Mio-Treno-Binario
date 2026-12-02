rootProject.name = "MioTreno"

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
    }
}

include(":shared")
// Le app si aggiungono solo se la cartella c'è (utile mentre il progetto cresce).
listOf("androidApp", "wearApp").filter { file(it).isDirectory }.forEach { include(":$it") }
