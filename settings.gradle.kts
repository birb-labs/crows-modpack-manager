rootProject.name = "crows-modpack-manager"

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

include("core", "starter", "app", "release")
