package dev.omalauncher.linux

import dev.omalauncher.upgrade.Managed
import dev.omalauncher.upgrade.Policy
import java.io.File

const val FILES_COMMAND = "omarchy-files"

const val VOICE_COMMAND = "omarchy-voice"

const val TERMINAL_COMMAND = "foot"

const val EDIT_COMMAND = "omarchy-edit"

private fun entry(
    name: String,
    exec: String,
    terminal: Boolean = true,
    icon: String? = null,
) = buildString {
    append("[Desktop Entry]\nType=Application\nName=$name\nExec=$exec\nTerminal=$terminal\n")
    if (icon != null) append("Icon=$icon\n")
}

/** A file in ~/.local/share/applications overrides the package's entry of the same name, as XDG specifies. */
private val CURATED =
    mapOf(
        "foot" to entry("Terminal", TERMINAL_COMMAND, terminal = false, icon = "foot"),
        "btop" to entry("btop", "btop", icon = "btop"),
        "omarchy-files" to entry("Files", FILES_COMMAND, terminal = false, icon = bundledIcon("files")),
        "micro" to entry("Editor", EDIT_COMMAND, terminal = false, icon = bundledIcon("editor")),
        "omarchy-voice" to entry("Voice", VOICE_COMMAND, terminal = false, icon = bundledIcon("voice")),
        "cliamp" to entry("Cliamp", "cliamp", icon = bundledIcon("cliamp")),
    )

private val HIDDEN = listOf("avahi-discover", "bssh", "bvnc", "footclient", "foot-server", "vim", "nvim", "yazi")

/**
 * Chromium and VS Code refuse to start as root without these, and the guest only has root: tapping their icon did
 * nothing. Fedora's chromium-browser takes no per-user flags file, so a shim in /usr/local/bin, which comes before
 * /usr/bin on PATH, adds the flag and execs the real one; VS Code (from Microsoft's own repo) gets the same, with
 * the data directory it uses anyway named.
 */
private val ROOT_SHIMS =
    mapOf(
        "chromium" to "exec /usr/bin/chromium-browser --no-sandbox \"\$@\"\n",
        "chromium-browser" to "exec /usr/bin/chromium-browser --no-sandbox \"\$@\"\n",
        "code" to
            "exec /usr/share/code/code --no-sandbox --user-data-dir=${Proot.GUEST_HOME}/.config/Code \"\$@\"\n",
    )

fun rootShims(rootfs: File): List<Managed> =
    ROOT_SHIMS.map { (name, body) ->
        Managed.text(File(rootfs, "usr/local/bin/$name"), Policy.Owned, executable = true) {
            "#!/bin/sh\n# omalauncher: the guest has only root, and this program won't run as root without the flag.\n$body"
        }
    }

fun defaultApps(applications: File): List<Managed> {
    val hidden = HIDDEN.associateWith { "[Desktop Entry]\nType=Application\nName=$it\nNoDisplay=true\n" }
    return (CURATED + hidden).map { (id, content) -> Managed.text(File(applications, "$id.desktop"), Policy.Seeded) { content } }
}
