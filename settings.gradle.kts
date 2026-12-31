pluginManagement {
    repositories {
        // CI reconstructs the SHA-256-pinned Microsoft ONNX Runtime Android AAR here.
        maven { url = uri("$rootDir/.ci/maven") }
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
        maven { url = uri("https://jitpack.io") }
    }
}
rootProject.name = "DEADSHOT-AI"
include(":app")
