pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "DMC-TV-OS"
include(":Common", ":Launcher", ":DMCStream", ":DMCRemote", ":TouchTest", ":RetroDMC")
