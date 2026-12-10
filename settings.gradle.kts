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

rootProject.name = "infinitum-android"

include(
    ":core:designsystem",
    ":core:auth",
    ":core:network",
    ":core:wallet",
    ":core:ai",
    ":core:analytics",
    ":core:crashlog",
    ":core:updates",
    ":core:share",
    ":core:shortcuts",
    ":core:offline",
    ":core:deeplink",
    ":core:redact",
    ":core:search",
    ":core:consent",
    ":core:format",
    ":core:session",
    ":core:export",
    ":core:a11y",
    ":core:support",
    ":core:power",
    ":core:persist",
    ":apps:metatron",
    ":apps:scalvs",
    ":apps:architect",
    ":apps:cumulus",
    ":apps:firmwallet",
    ":apps:veil",
    ":apps:fabric",
    ":apps:spectre",
    ":apps:gnosis",
    ":apps:eidetic",
    ":apps:hrvst",
    ":apps:node",
    ":apps:throne",
)
