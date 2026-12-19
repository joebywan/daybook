pluginManagement {
    // No Gradle Plugin Portal: every plugin here is on Google's repository or Maven Central, and the portal serves its
    // own copy of the Kotlin and Compose plugin markers with different checksums. When Central refused a download
    // (429), Gradle fell back to the portal and dependency verification failed, which CI reported as "plugin not
    // found" (2026-12-18/19), and the portal's copy stayed in the Gradle cache for later runs.
    repositories {
        google()
        mavenCentral()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()

        // The web build's toolchain (Node, Yarn, Binaryen). Kotlin's Gradle plugin normally adds
        // these repositories to the project itself, which FAIL_ON_PROJECT_REPOS rejects, so they are
        // declared here instead and the plugin's own download URLs are switched off in the root
        // build file. Each is scoped to its one module so nothing else resolves from them.
        ivy("https://nodejs.org/dist") {
            name = "Node.js"
            patternLayout { artifact("v[revision]/[artifact](-v[revision]-[classifier]).[ext]") }
            metadataSources { artifact() }
            content { includeModule("org.nodejs", "node") }
        }
        ivy("https://github.com/yarnpkg/yarn/releases/download") {
            name = "Yarn"
            patternLayout { artifact("v[revision]/[artifact](-v[revision]).[ext]") }
            metadataSources { artifact() }
            content { includeModule("com.yarnpkg", "yarn") }
        }
        ivy("https://github.com/WebAssembly/binaryen/releases/download") {
            name = "Binaryen"
            patternLayout { artifact("version_[revision]/[module]-version_[revision]-[classifier].[ext]") }
            metadataSources { artifact() }
            content { includeModule("com.github.webassembly", "binaryen") }
        }
    }
}

rootProject.name = "Daybook"
include(":app")
include(":web")
