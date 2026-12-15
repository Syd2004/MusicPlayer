package com.veritas.musicplayer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Enforces component package boundaries (C10, Section 3.1/3.2) and offline/backup manifest rules.
 */
class ArchitectureBoundaryTest {

    private val basePackage = "com.veritas.musicplayer"

    private val allowedDependencies: Map<String, Set<String>> = mapOf(
        "data" to setOf("common"),
        "diagnostics" to setOf("common"),
        "settings" to setOf("common"),
        "tags" to setOf("diagnostics", "common"),
        "library" to setOf("tags", "data", "settings", "diagnostics", "common"),
        "sound" to setOf("data", "settings", "diagnostics", "common"),
        "stats" to setOf("data", "diagnostics", "common"),
        "playback" to setOf("sound", "stats", "data", "settings", "diagnostics", "common"),
        "ui" to setOf("playback", "sound", "stats", "library", "tags", "data", "settings", "diagnostics","common"),
    )

    @Test
    fun componentPackageDependenciesAreRespected() {
        val appDir = resolveAppDir()
        val srcRoot = File(appDir, "src/main/java/com/veritas/musicplayer")
        assertTrue("Expected source root at ${srcRoot.absolutePath}", srcRoot.isDirectory)

        val violations = mutableListOf<String>()
        val importPrefix = "import $basePackage."

        srcRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val rel = file.relativeTo(srcRoot).invariantSeparatorsPath
                val sourceComponent = rel.substringBefore('/', missingDelimiterValue = "")
                val allowed = allowedDependencies[sourceComponent] ?: return@forEach

                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith(importPrefix)) {
                        val importedRest = trimmed.removePrefix(importPrefix)
                        val targetComponent = importedRest.substringBefore('.')
                        if (targetComponent in allowedDependencies &&
                            targetComponent != sourceComponent &&
                            targetComponent !in allowed
                        ) {
                            violations.add(
                                "$rel:${idx + 1}: '$sourceComponent' must not depend on '$targetComponent' ($trimmed)",
                            )
                        }
                    }
                }
            }

        assertTrue(
            "Architecture boundary violations found:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun manifestDeclaresNoInternetAndDisablesCloudBackup() {
        val appDir = resolveAppDir()
        val manifest = File(appDir, "src/main/AndroidManifest.xml")
        assertTrue("Expected manifest at ${manifest.absolutePath}", manifest.isFile)
        val text = manifest.readText()
        assertFalse("Manifest must not declare INTERNET permission (NFR-6)", text.contains("android.permission.INTERNET"))
        assertTrue("Manifest must disable cloud backup (C2)", text.contains("android:allowBackup=\"false\""))
    }

    private fun resolveAppDir(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (cwd.name == "app") cwd else File(cwd, "app")
    }
}
