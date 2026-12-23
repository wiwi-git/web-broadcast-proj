pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "DuseLive"
// 의존 방향: app → controllers → domain, app → data → domain. controllers와 data는 서로 모른다
include(":domain", ":data", ":controllers", ":app")
