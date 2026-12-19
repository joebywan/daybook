plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.compose.multiplatform) apply false
}

// The web module's toolchain downloads come from repositories declared in settings.gradle.kts;
// left to itself the Kotlin plugin would add them per project, which the settings forbid.
// set(null) alone is not enough: it falls back to the plugin's convention, which is the URL.
fun Property<String>.noDownload() {
    convention(null as String?)
    set(null as String?)
}

@OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
allprojects {
    plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin> {
        the<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec>().downloadBaseUrl.noDownload()
    }
    plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsRootPlugin> {
        the<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec>().downloadBaseUrl.noDownload()
    }
    plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnPlugin> {
        the<org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnRootEnvSpec>().downloadBaseUrl.noDownload()
    }
    plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenPlugin> {
        the<org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenEnvSpec>().downloadBaseUrl.noDownload()
    }
}

// `./gradlew --refresh-dependencies --write-verification-metadata sha256 resolveAllDependencies` records every
// checksum the build needs without compiling or testing anything: renovate.yml's checksum job, and the command in
// CLAUDE.md. The full build it replaced ran out of memory and hit Maven Central's rate limit (2026-12-18). Each
// project resolves all its configurations; the root adds the few downloads made only when a task runs (aapt2, the
// web toolchain, Compose resources), found by diffing against the full build's checksums from an empty file.
// --refresh-dependencies because a BOM a pom imports is read, and so recorded, only when the pom is parsed afresh.
allprojects {
    tasks.register("resolveAllDependencies") {
        val all = buildscript.configurations + configurations
        // The Skia runtime jar (skiko-wasm) comes from a variant of the web classpath only this task asks for. Matched by
        // prefix: Compose Multiplatform renamed it (unpackSkikoWasmRuntime in 1.12, unpackSkikoRuntimeForWasmJs in 1.13).
        dependsOn(tasks.matching { it.name.startsWith("unpackSkiko") })
        doLast {
            all.filter { it.isCanBeResolved }.forEach { c ->
                // External modules only: the test classpaths also name :app itself, whose variants cannot be told
                // apart outside a real task. Strict, so a refused download fails the run instead of leaving a gap.
                c.incoming.artifactView {
                    componentFilter { it is org.gradle.api.artifacts.component.ModuleComponentIdentifier }
                }.files.files
            }
        }
    }
}
tasks.named("resolveAllDependencies") {
    dependsOn(
        ":app:processDebugResources",
        ":kotlinWasmNodeJsSetup",
        ":kotlinWasmYarnSetup",
        ":web:kotlinWasmBinaryenSetup",
        ":web:wasmJsResolveResourcesFromDependencies",
    )
}
// processDebugResources (for aapt2) runs checkDebugAarMetadata, which fails a dependency update that needs a newer
// compileSdk (#561). That is CI's to report, not a reason to leave the branch without checksums.
gradle.taskGraph.whenReady {
    if (hasTask(":resolveAllDependencies")) {
        allTasks.filter { it.name.endsWith("AarMetadata") }.forEach { it.enabled = false }
    }
}
