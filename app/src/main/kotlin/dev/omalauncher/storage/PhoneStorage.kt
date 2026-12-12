package dev.omalauncher.storage

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import dev.omalauncher.system.hasPermission
import java.io.File

/**
 * Android shows an app without the storage permission only the files it made in shared storage itself, and lets it
 * make them only where they belong (any file in Download and Documents, pictures in Pictures and DCIM, …). Android 10
 * gives it no path into it at all. With "All files access" the app sees the whole storage, as Termux and Android's
 * shell do, and so does Linux's /sdcard.
 */
object PhoneStorage {
    /** Where Linux sees it, as Termux and Android's own shell do: a guest path, not Android's. */
    @SuppressLint("SdCardPath")
    const val GUEST = "/sdcard"

    /** Android 11 and newer, where all files is a switch the user turns on for the app. */
    fun supported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /** Android 10 and newer, where the storage can be reached at all: by that switch, or its legacy mode. */
    fun shared(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** The storage itself, /storage/emulated/0 for the phone's owner. */
    val root: File get() = Environment.getExternalStorageDirectory()

    /** Android 11 and newer's switch, or the install-time permission Android 10 has instead. */
    fun allFiles(context: Context): Boolean =
        if (supported()) {
            Environment.isExternalStorageManager()
        } else {
            context.hasPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    /**
     * Android's own page for it: no app can grant itself this, as with every permission. The phone's all-files page
     * instead, where an app has no page of its own (a ROM without ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).
     */
    fun settings(context: Context): Intent {
        val packageUri = Uri.parse("package:${context.packageName}")
        val intent =
            if (supported()) {
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, packageUri)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
            }
        if (supported() && context.packageManager.resolveActivity(intent, 0) == null) {
            return Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
