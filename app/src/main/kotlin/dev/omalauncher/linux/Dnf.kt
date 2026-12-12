package dev.omalauncher.linux

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import dev.omalauncher.R
import dev.omalauncher.upgrade.Managed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File

data class Package(
    val name: String,
    val version: String,
    val description: String,
    val repo: String?,
    val installed: Boolean,
)

/**
 * Fedora's package manager. The guest is Fedora, so everything here is dnf and rpm: no AUR, and a package
 * database rpm owns (/usr/lib/sysimage/rpm), not one dnf keeps itself.
 */
class Dnf(
    private val context: Context,
    private val proot: Proot,
) {
    val lock = Mutex()

    val states = mutableStateMapOf<String, JobState>()

    val revision = mutableIntStateOf(0)

    /** `dnf remove` would take dnf, bash or the release packages with them; dnf refuses too, and the app doesn't offer it. */
    val core =
        CORE_PACKAGES +
            setOf(
                "bash", "coreutils", "dnf5", "rpm", "glibc", "sudo", "systemd",
                "fedora-release-common", "fedora-release-wsl", "fedora-repos",
            )

    suspend fun search(query: String): List<Package> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isEmpty()) return@withContext emptyList()
            val local = installedNames()
            val found = searchAvailable(q)
            val names = found.mapTo(LinkedHashSet()) { it.name }
            val described = describe(names)
            val lower = q.lowercase()
            found
                .map { pkg ->
                    val more = described[pkg.name]
                    pkg.copy(
                        version = more?.version ?: pkg.version,
                        description = more?.description?.takeIf { it.isNotEmpty() } ?: pkg.description,
                        installed = pkg.name in local,
                    )
                }.sortedWith(
                    compareBy<Package>(
                        { it.name != lower },
                        { !it.name.startsWith(lower) },
                        { lower !in it.name },
                        { it.name },
                    ),
                ).take(MAX_RESULTS)
        }

    /**
     * `dnf search` prints a "Matched fields: …" line, then a tab and `name.arch` and the summary for each match;
     * the summary carries the package's own text, so a match on it still shows something useful.
     */
    private suspend fun searchAvailable(q: String): List<Package> {
        val out = output("LANG=C dnf -q search ${shellQuote(q)}")
        return out.lines().mapNotNull { line ->
            val match = SEARCH_LINE.find(line) ?: return@mapNotNull null
            val (nameWithArch, summary) = match.destructured
            Package(
                name = nameWithArch.substringBeforeLast('.'),
                version = "",
                description = summary.trim(),
                repo = null,
                installed = false,
            )
        }.distinctBy { it.name }
    }

    /** Versions and summaries for the names `dnf search` found, in one call: dnf's search output has neither. */
    private suspend fun describe(names: Collection<String>): Map<String, Package> {
        if (names.isEmpty()) return emptyMap()
        val out = output("dnf -q repoquery --available ${QUERY_FORMAT} ${names.joinToString(" ") { shellQuote(it) }}")
        return out
            .lines()
            .mapNotNull { line ->
                val fields = line.split('|', limit = 3)
                if (fields.size < 2) return@mapNotNull null
                fields[0].takeIf { it.isNotEmpty() }?.let { name ->
                    name to Package(name, fields[1], fields.getOrElse(2) { "" }, null, false)
                }
            }.toMap()
    }

    /** What the user asked for: dnf's `--userinstalled` leaves out what came in as a dependency, as pacman's explicit list did. */
    suspend fun installed(): List<Package> =
        withContext(Dispatchers.IO) {
            val out = output("dnf -q repoquery --userinstalled $QUERY_FORMAT")
            if (out.isBlank()) return@withContext installedFromRpm()
            out.lines().mapNotNull { line ->
                val fields = line.split('|', limit = 3)
                if (fields.size < 2 || fields[0].isEmpty()) return@mapNotNull null
                Package(fields[0], fields[1], fields.getOrElse(2) { "" }, null, installed = true)
            }.sortedBy { it.name }
        }

    /** An older dnf5 has no --userinstalled; rpm's own list then, which is every package. */
    private suspend fun installedFromRpm(): List<Package> {
        val out = output("rpm -qa --qf '%{NAME}\\t%{VERSION}-%{RELEASE}\\t%{SUMMARY}\\n'")
        return out.lines().mapNotNull { line ->
            val fields = line.split('\t')
            if (fields.size < 2 || fields[0].isEmpty()) return@mapNotNull null
            Package(fields[0], fields[1], fields.getOrElse(2) { "" }, null, installed = true)
        }.sortedBy { it.name }
    }

    /** Every installed package: a search result shows "remove" also for what came in as a dependency. */
    private suspend fun installedNames(): Set<String> =
        output("rpm -qa --qf '%{NAME}\\n'").lines().filterTo(HashSet()) { it.isNotBlank() }

    suspend fun install(pkg: Package) = run(pkg.name, R.string.linux_job_installing, dnfInstall(listOf(pkg.name)))

    fun managed(): List<Managed> = emptyList()

    suspend fun remove(name: String) = run(name, R.string.linux_job_removing, "dnf -y remove ${shellQuote(name)} && dnf -y autoremove && $CLEAN_DNF_CACHE")

    private val shell = GuestShell(proot)

    private suspend fun output(script: String): String =
        runCatching { shell.run(script, timeoutSeconds = 45).out }.getOrElse {
            Log.w(TAG, "dnf query failed", it)
            ""
        }

    private suspend fun run(
        name: String,
        @StringRes action: Int,
        script: String,
    ): Boolean {
        val (ok, _) = proot.trackedJob(action, script, lock) { if (it == JobState.Idle) states.remove(name) else states[name] = it }
        Log.i(TAG, "${context.getString(action)} $name: ${if (ok) "ok" else "failed"}")
        revision.intValue++
        return ok
    }

    companion object {
        private const val TAG = "dnf"

        private const val MAX_RESULTS = 100

        private val SEARCH_LINE = Regex("""^\s*(\S+)\t(.*)$""")

        internal const val QUERY_FORMAT = "--qf '%{name}|%{evr}|%{summary}\\n'"

        /**
         * The lock files a killed dnf leaves behind: rpm's, where its transaction ran, and dnf5's per-repository
         * one. Both are empty, and a stale one only gets in the way; callers stop the guest first.
         */
        fun release(rootfs: File): List<String> =
            LOCKS.filter { File(rootfs, it).isFile }.filter { File(rootfs, it).delete() }

        /** dnf's lines when no mirror answers, before it changes anything. */
        fun downloadFailed(output: List<String>) =
            output.any {
                "Failed to download metadata" in it ||
                    "Cannot download repomd.xml" in it ||
                    "Failed to download repodata" in it ||
                    "Curl error" in it
            }
    }
}

private val LOCKS =
    listOf(
        "usr/lib/sysimage/rpm/.rpm.lock",
        "usr/lib/sysimage/rpm/.keyring.lock",
        "var/lib/rpm/.rpm.lock",
        "var/lib/dnf/system-repo.lock",
    )
