pluginManagement {
    // No Gradle Plugin Portal: every plugin here is on Google's repository or Maven Central, and the portal serves its
    // own copy of the Kotlin and Compose plugin markers with different checksums. When Central refused a download
    // (429), Gradle fell back to the portal and dependency verification failed, which CI reported as "plugin not
    // found" (2026-12-18/19), and the portal's copy stayed in the Gradle cache for later runs.
    // Central itself refuses GitHub's runners now and then (429), and Gradle neither retries a 429 nor tries the next
    // repository: it reports "plugin not found" (a job or two of most runs, 2026-12-19). So Google's mirror of Central
    // comes first: the same files byte for byte, so verification is unchanged. Central stays for anything it lacks.
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Google's mirror of Central before Central itself (see pluginManagement above).
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()

        // The web build's toolchain (Node, Yarn, Binaryen). Kotlin's Gradle plugin normally adds
        // these repositories to the project itself, which FAIL_ON_PROJECT_REPOS rejects, so they are
        // declared here instead and the plugin's own download URLs are switched off in the root
        // build file. Each is exclusive to its one module: nothing else resolves from it, and it is asked
        // nowhere else (Central was asked for Node first, so a refusal there failed the web build).
        // f-droid.org deletes these blocks with sed, from the line that opens the ivy repository to the next brace at this
        // indent, so each block opens on one line. tools/fdroid/check-prebuild.sh (CI) fails if that stops working.
        exclusiveContent { forRepository { ivy("https://nodejs.org/dist") {
                    name = "Node.js"
                    patternLayout { artifact("v[revision]/[artifact](-v[revision]-[classifier]).[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("org.nodejs", "node") }
        }
        exclusiveContent { forRepository { ivy("https://github.com/yarnpkg/yarn/releases/download") {
                    name = "Yarn"
                    patternLayout { artifact("v[revision]/[artifact](-v[revision]).[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("com.yarnpkg", "yarn") }
        }
        exclusiveContent { forRepository { ivy("https://github.com/WebAssembly/binaryen/releases/download") {
                    name = "Binaryen"
                    patternLayout { artifact("version_[revision]/[module]-version_[revision]-[classifier].[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("com.github.webassembly", "binaryen") }
        }
    }
}

rootProject.name = "Daybook"
include(":app")
include(":web")
