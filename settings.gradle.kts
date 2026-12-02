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

rootProject.name = "AsterionArt"
include(":creation", ":writer-core", ":sound-core", ":foundry-core", ":app")

if (providers.gradleProperty("asterionNativeWriter").orNull == "true") {
    val brain = file("writer-native-upstream/brain")
    require(brain.isDirectory) { "Prepare the pinned native Writer donor checkout first" }
    include(":writer-native")
    project(":writer-native").projectDir = brain
}
