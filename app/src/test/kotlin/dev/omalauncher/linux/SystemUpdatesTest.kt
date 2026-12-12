package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class SystemUpdatesTest {
    private fun check(
        dir: File,
        script: String,
        path: File,
    ): String {
        val process = ProcessBuilder("sh", "-c", script.replace("/tmp/omalauncher-updates", dir.path)).redirectErrorStream(true)
        process.environment()["PATH"] = "${path.path}:${System.getenv("PATH")}"
        return process.start().inputStream.bufferedReader().use { it.readText() }
    }

    @Test fun checkJoinsNewVersionsWithInstalledOnes() {
        val dir = createTempDirectory("updates").toFile()
        val bin = File(dir, "bin").apply { mkdirs() }
        File(bin, "dnf").apply {
            writeText(
                """
                #!/bin/sh
                case "${'$'}*" in
                  *makecache*) exit 0 ;;
                  *--upgrades*) printf 'bash 5.3-2\ncurl 8.2-2\n' ;;
                esac
                exit 0
                """.trimIndent(),
            )
            setExecutable(true)
        }
        // jq is installed and unchanged: it isn't an upgrade, so it isn't in dnf's list.
        File(bin, "rpm").apply {
            writeText("#!/bin/sh\nprintf 'bash 5.3-1\\ncurl 8.2-1\\njq 1.8-1\\n'\n")
            setExecutable(true)
        }

        val out = check(dir, SystemUpdates.CHECK_SCRIPT, bin)

        assertTrue(out, out.startsWith("#dnf\nbash 5.3-1 -> 5.3-2\ncurl 8.2-1 -> 8.2-2\n"))
        assertEquals("#mise\n", out.substringAfter("#mise"))
        dir.deleteRecursively()
    }

    @Test fun aCheckThatCantReachAMirrorSaysSo() {
        val dir = createTempDirectory("updates").toFile()
        val bin = File(dir, "bin").apply { mkdirs() }
        File(bin, "dnf").apply {
            writeText("#!/bin/sh\nexit 1\n")
            setExecutable(true)
        }

        val out = check(dir, SystemUpdates.CHECK_SCRIPT, bin)

        assertTrue(out, out.startsWith("#dnf-error\n"))
        dir.deleteRecursively()
    }
}
