package dev.omalauncher.ui.settings

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.net.LocalNetwork
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.storage.PhoneStorage
import dev.omalauncher.system.declares
import dev.omalauncher.system.hasPermission
import dev.omalauncher.ui.ActionsRow
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.appDetails
import dev.omalauncher.ui.card
import dev.omalauncher.ui.rememberAskPermission
import dev.omalauncher.widgets.runtime.PhoneCalls
import dev.omalauncher.widgets.runtime.VoipCalls

private class Permission(
    @StringRes val title: Int,
    val uses: String,
    val granted: Boolean,
    val turnOn: () -> Unit,
    val turnOff: () -> Unit,
)

private fun packageSettingsIntent(
    action: String,
    context: Context,
): Intent = Intent(action, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

private fun hasUsageAccess(context: Context): Boolean {
    val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
    val mode =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
    return mode == AppOpsManager.MODE_ALLOWED
}

/** Android keeps the switches: an app can't give a permission back itself, so turning one off opens its page. */
@Composable
fun PermissionsScreen(
    runtime: Runtime,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val changed = {
        tick++
        runtime.location.recheck()
        runtime.calendar.recheck()
        runtime.widgets.calls.recheck()
        runtime.widgets.sms.recheck()
        runtime.widgets.airpods.recheck()
        runtime.widgets.volume.recheck()
    }
    LifecycleResumeEffect(Unit) {
        changed()
        onPauseOrDispose {}
    }
    val answered = { _: Boolean -> changed() }
    val appDetails: () -> Unit = { runCatching { context.startActivity(appDetails(context)) } }
    val openIntent: (Intent) -> Unit = { intent -> runCatching { context.startActivity(intent) }.onFailure { appDetails() } }
    val notificationSettings =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    val askMic = rememberAskPermission(Manifest.permission.RECORD_AUDIO, then = answered)
    val askLocation = rememberAskPermission(Manifest.permission.ACCESS_COARSE_LOCATION, then = answered)
    val askFineLocation = rememberAskPermission(Manifest.permission.ACCESS_FINE_LOCATION, then = answered)
    val askCalendar = rememberAskPermission(Manifest.permission.READ_CALENDAR, then = answered)
    val askCallLog = rememberAskPermission(Manifest.permission.READ_CALL_LOG, then = answered)
    val askContacts = rememberAskPermission(Manifest.permission.READ_CONTACTS, then = answered)
    val askCalling = rememberAskPermission(Manifest.permission.CALL_PHONE, then = answered)
    val askSms = rememberAskPermission(Manifest.permission.READ_SMS, then = answered)
    val askCamera = rememberAskPermission(Manifest.permission.CAMERA, then = answered)

    @SuppressLint("InlinedApi")
    val askBluetooth = rememberAskPermission(Manifest.permission.BLUETOOTH_CONNECT, then = answered)

    @SuppressLint("InlinedApi")
    val askNotifications = rememberAskPermission(Manifest.permission.POST_NOTIFICATIONS, notificationSettings, answered)
    val askLocalNetwork = rememberAskPermission(LocalNetwork.PERMISSION, then = answered)

    val sdk = Build.VERSION.SDK_INT
    val runtimeBatch =
        remember(sdk) {
            buildList {
                add(Manifest.permission.RECORD_AUDIO)
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                add(Manifest.permission.READ_CALENDAR)
                add(Manifest.permission.WRITE_CALENDAR)
                add(Manifest.permission.READ_CONTACTS)
                add(Manifest.permission.WRITE_CONTACTS)
                add(Manifest.permission.CALL_PHONE)
                add(Manifest.permission.READ_CALL_LOG)
                add(Manifest.permission.WRITE_CALL_LOG)
                add(Manifest.permission.READ_SMS)
                add(Manifest.permission.SEND_SMS)
                add(Manifest.permission.CAMERA)
                if (sdk >= Build.VERSION_CODES.S) add(Manifest.permission.BLUETOOTH_CONNECT)
                if (sdk >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
                if (sdk < Build.VERSION_CODES.R) {
                    add(Manifest.permission.READ_EXTERNAL_STORAGE)
                    add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            }.filter { context.declares(it) && !context.hasPermission(it) }
        }
    val askAllRuntime =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            changed()
        }

    OverlayPanel(stringResource(R.string.permissions_title), onDismiss, contentWidth = ReadingWidth) {
        tick
        val notifications = context.getSystemService(NotificationManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        val rows =
            listOfNotNull(
                if (context.declares(Manifest.permission.MANAGE_EXTERNAL_STORAGE) || context.declares(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                    Permission(
                        R.string.permissions_all_files,
                        stringResource(R.string.permissions_all_files_uses),
                        PhoneStorage.hasAllFilesAccess(context),
                        turnOn = { openIntent(PhoneStorage.allFilesIntent(context)) },
                        turnOff = { openIntent(PhoneStorage.allFilesIntent(context)) },
                    )
                } else {
                    null
                },
                if (context.declares(Manifest.permission.WRITE_SETTINGS)) {
                    Permission(
                        R.string.permissions_write_settings,
                        stringResource(R.string.permissions_write_settings_uses),
                        Settings.System.canWrite(context),
                        turnOn = { openIntent(packageSettingsIntent(Settings.ACTION_MANAGE_WRITE_SETTINGS, context)) },
                        turnOff = { openIntent(packageSettingsIntent(Settings.ACTION_MANAGE_WRITE_SETTINGS, context)) },
                    )
                } else {
                    null
                },
                if (context.declares(Manifest.permission.REQUEST_INSTALL_PACKAGES)) {
                    Permission(
                        R.string.permissions_install_packages,
                        stringResource(R.string.permissions_install_packages_uses),
                        context.packageManager.canRequestPackageInstalls(),
                        turnOn = { openIntent(packageSettingsIntent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, context)) },
                        turnOff = { openIntent(packageSettingsIntent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, context)) },
                    )
                } else {
                    null
                },
                if (context.declares(Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)) {
                    Permission(
                        R.string.permissions_battery_unrestricted,
                        stringResource(R.string.permissions_battery_unrestricted_uses),
                        power?.isIgnoringBatteryOptimizations(context.packageName) == true,
                        turnOn = { openIntent(packageSettingsIntent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, context)) },
                        turnOff = { openIntent(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                    )
                } else {
                    null
                },
                if (context.declares(Manifest.permission.SYSTEM_ALERT_WINDOW)) {
                    Permission(
                        R.string.permissions_overlay,
                        stringResource(R.string.permissions_overlay_uses),
                        Settings.canDrawOverlays(context),
                        turnOn = { openIntent(packageSettingsIntent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, context)) },
                        turnOff = { openIntent(packageSettingsIntent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, context)) },
                    )
                } else {
                    null
                },
                if (context.declares(Manifest.permission.PACKAGE_USAGE_STATS)) {
                    Permission(
                        R.string.permissions_usage_access,
                        stringResource(R.string.permissions_usage_access_uses),
                        hasUsageAccess(context),
                        turnOn = { openIntent(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                        turnOff = { openIntent(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                    )
                } else {
                    null
                },
                Permission(
                    R.string.permissions_mic,
                    stringResource(R.string.permissions_mic_uses),
                    context.hasPermission(Manifest.permission.RECORD_AUDIO),
                    askMic,
                    appDetails,
                ),
                if (context.declares(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    Permission(
                        R.string.permissions_fine_location,
                        stringResource(R.string.permissions_fine_location_uses),
                        context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION),
                        askFineLocation,
                        appDetails,
                    )
                } else {
                    null
                },
                Permission(
                    R.string.permissions_location,
                    stringResource(R.string.permissions_location_uses),
                    context.hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION),
                    askLocation,
                    appDetails,
                ),
                Permission(
                    R.string.permissions_calendar,
                    stringResource(R.string.permissions_calendar_uses),
                    context.hasPermission(Manifest.permission.READ_CALENDAR),
                    askCalendar,
                    appDetails,
                ),
                if (context.declares(Manifest.permission.CAMERA)) {
                    Permission(
                        R.string.permissions_camera,
                        stringResource(R.string.permissions_camera_uses),
                        context.hasPermission(Manifest.permission.CAMERA),
                        askCamera,
                        appDetails,
                    )
                } else {
                    null
                },
                if (context.declares(Manifest.permission.READ_CALL_LOG)) {
                    Permission(
                        R.string.permissions_call_log,
                        stringResource(R.string.permissions_call_log_uses),
                        context.hasPermission(Manifest.permission.READ_CALL_LOG),
                        askCallLog,
                        appDetails,
                    )
                } else {
                    null
                },
                if (context.declares(Manifest.permission.READ_SMS)) {
                    Permission(
                        R.string.permissions_sms,
                        stringResource(R.string.permissions_sms_uses),
                        context.hasPermission(Manifest.permission.READ_SMS),
                        askSms,
                        appDetails,
                    )
                } else {
                    null
                },
                Permission(
                    R.string.permissions_contacts,
                    stringResource(R.string.permissions_contacts_uses),
                    context.hasPermission(Manifest.permission.READ_CONTACTS),
                    askContacts,
                    appDetails,
                ),
                Permission(
                    R.string.permissions_phone,
                    stringResource(R.string.permissions_phone_uses),
                    context.hasPermission(Manifest.permission.CALL_PHONE),
                    askCalling,
                    appDetails,
                ),
                if (VoipCalls.asked(context)) {
                    Permission(
                        R.string.permissions_kept_calls,
                        stringResource(R.string.permissions_kept_calls_uses),
                        VoipCalls.recording(context),
                        turnOn = {
                            VoipCalls.record(context)
                            changed()
                        },
                        turnOff = {
                            VoipCalls.stop(context)
                            changed()
                        },
                    )
                } else {
                    null
                },
                // Before Android 12, Bluetooth is an install-time permission without a switch.
                if (sdk >= Build.VERSION_CODES.S) {
                    Permission(
                        R.string.permissions_bluetooth,
                        stringResource(R.string.permissions_bluetooth_uses),
                        context.hasPermission(Manifest.permission.BLUETOOTH_CONNECT),
                        askBluetooth,
                        appDetails,
                    )
                } else {
                    null
                },
                // Before Android 13 there's no dialog, only the launcher's notification page.
                Permission(
                    R.string.permissions_notifications,
                    stringResource(R.string.permissions_notifications_uses),
                    notifications.areNotificationsEnabled(),
                    turnOn = {
                        @SuppressLint("InlinedApi")
                        val ask = sdk >= Build.VERSION_CODES.TIRAMISU && !context.hasPermission(Manifest.permission.POST_NOTIFICATIONS)
                        if (ask) askNotifications() else runCatching { context.startActivity(notificationSettings) }
                    },
                    turnOff = { runCatching { context.startActivity(notificationSettings) } },
                ),
                if (sdk >= Build.VERSION_CODES.CINNAMON_BUN) {
                    Permission(
                        R.string.settings_local_network,
                        stringResource(R.string.settings_local_network_subtitle),
                        !LocalNetwork.missing(context),
                        askLocalNetwork,
                        appDetails,
                    )
                } else {
                    null
                },
                Permission(
                    R.string.permissions_notification_access,
                    stringResource(R.string.permissions_notification_access_uses),
                    runtime.widgets.media.granted,
                    runtime.widgets.media::openAccessSettings,
                    runtime.widgets.media::openAccessSettings,
                ),
            )
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (runtimeBatch.isNotEmpty()) {
                ActionsRow(
                    Modifier.card(onClick = { askAllRuntime.launch(runtimeBatch.toTypedArray()) }),
                    actions = { BracketAction(stringResource(R.string.linux_gpu_turn_on), Palette.accent) { askAllRuntime.launch(runtimeBatch.toTypedArray()) } },
                ) {
                    Column {
                        BasicText(stringResource(R.string.permissions_grant_all), style = Mono.copy(fontSize = TextSize.Item))
                        BasicText(stringResource(R.string.permissions_grant_all_uses), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                    }
                }
            }
            if (runtime.bootstrap.wanted) PhoneFoldersRow(runtime.phoneFolders)
            BasicText(stringResource(R.string.permissions_note), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
            for (row in rows) PermissionRow(row)
        }
    }
}

@Composable
private fun PermissionRow(row: Permission) {
    SwitchRow(stringResource(row.title), stringResource(if (row.granted) R.string.permissions_on else R.string.permissions_off, row.uses), row.granted, row.turnOn, row.turnOff)
}

@Composable
internal fun SwitchRow(
    title: String,
    status: String,
    on: Boolean,
    turnOn: () -> Unit,
    turnOff: () -> Unit,
) {
    val toggle = if (on) turnOff else turnOn
    Row(
        Modifier.card(onClick = toggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(title, style = Mono.copy(fontSize = TextSize.Item))
            BasicText(status, style = Mono.copy(color = if (on) Palette.green else Palette.muted, fontSize = TextSize.Small))
        }
        Spacer(Modifier.width(12.dp))
        AndroidToggle(checked = on, onClick = toggle)
    }
}

@Composable
internal fun AndroidToggle(
    checked: Boolean,
    onClick: () -> Unit,
) {
    val track = if (checked) Palette.accent else Palette.surface
    val border = if (checked) Palette.accent else Palette.border
    val thumb = if (checked) Palette.background else Palette.muted
    Box(
        Modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(CircleShape)
            .background(track)
            .border(1.5.dp, border, CircleShape)
            .clickable(onClick = onClick)
            .padding(4.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(thumb),
        )
    }
}
