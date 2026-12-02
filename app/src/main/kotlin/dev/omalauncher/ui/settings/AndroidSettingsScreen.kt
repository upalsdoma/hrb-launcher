package dev.omalauncher.ui.settings

import android.Manifest
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.R
import dev.omalauncher.storage.PhoneStorage
import dev.omalauncher.system.declares
import dev.omalauncher.ui.Glyph
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.SectionLabel
import dev.omalauncher.ui.Symbol
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.appDetails
import dev.omalauncher.ui.card

private class AndroidTarget(
    @StringRes val title: Int,
    @StringRes val subtitle: Int,
    val onClick: () -> Unit,
)

private fun openSystemAction(
    context: Context,
    unavailableText: String,
    vararg intents: Intent,
) {
    for (intent in intents) {
        val launched =
            runCatching {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
        if (launched) return
    }
    Toast.makeText(context, unavailableText, Toast.LENGTH_SHORT).show()
}

private fun pkgIntent(
    action: String,
    context: Context,
): Intent = Intent(action, Uri.fromParts("package", context.packageName, null))

@Composable
fun AndroidSettingsScreen(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val unavailable = stringResource(R.string.android_settings_unavailable)
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose {}
    }

    val roles = remember { context.getSystemService(RoleManager::class.java) }
    val homeAvailable = roles?.isRoleAvailable(RoleManager.ROLE_HOME) == true
    val isHome = homeAvailable && roles?.isRoleHeld(RoleManager.ROLE_HOME) == true
    val askHome =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            tick++
            if (roles?.isRoleHeld(RoleManager.ROLE_HOME) != true) {
                openSystemAction(context, unavailable, Intent(Settings.ACTION_HOME_SETTINGS))
            }
        }

    val open: (Array<out Intent>) -> Unit = { intents -> openSystemAction(context, unavailable, *intents) }

    OverlayPanel(stringResource(R.string.android_settings_title), onDismiss, contentWidth = ReadingWidth) {
        tick
        val power = context.getSystemService(PowerManager::class.java)
        val hasFiles = PhoneStorage.hasAllFilesAccess(context)
        val canWriteSettings = Settings.System.canWrite(context)
        val canInstallApks = context.packageManager.canRequestPackageInstalls()
        val batteryUnrestricted = power?.isIgnoringBatteryOptimizations(context.packageName) == true

        val accessSwitches =
            listOfNotNull(
                if (context.declares(Manifest.permission.MANAGE_EXTERNAL_STORAGE) || context.declares(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                    Triple(
                        R.string.permissions_all_files,
                        R.string.permissions_all_files_uses,
                        hasFiles to { open(arrayOf(PhoneStorage.allFilesIntent(context), appDetails(context))) },
                    )
                } else {
                    null
                },
                if (context.declares(Manifest.permission.WRITE_SETTINGS)) {
                    Triple(
                        R.string.permissions_write_settings,
                        R.string.permissions_write_settings_uses,
                        canWriteSettings to { open(arrayOf(pkgIntent(Settings.ACTION_MANAGE_WRITE_SETTINGS, context), appDetails(context))) },
                    )
                } else {
                    null
                },
                if (context.declares(Manifest.permission.REQUEST_INSTALL_PACKAGES)) {
                    Triple(
                        R.string.permissions_install_packages,
                        R.string.permissions_install_packages_uses,
                        canInstallApks to { open(arrayOf(pkgIntent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, context), appDetails(context))) },
                    )
                } else {
                    null
                },
                if (context.declares(Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)) {
                    Triple(
                        R.string.permissions_battery_unrestricted,
                        R.string.permissions_battery_unrestricted_uses,
                        batteryUnrestricted to {
                            val target =
                                if (batteryUnrestricted) {
                                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                } else {
                                    pkgIntent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, context)
                                }
                            open(arrayOf(target, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)))
                        },
                    )
                } else {
                    null
                },
                if (homeAvailable) {
                    Triple(
                        R.string.settings_home_app,
                        if (isHome) R.string.settings_home_app_on else R.string.settings_home_app_subtitle,
                        isHome to {
                            if (isHome) {
                                open(arrayOf(Intent(Settings.ACTION_HOME_SETTINGS)))
                            } else {
                                askHome.launch(roles!!.createRequestRoleIntent(RoleManager.ROLE_HOME))
                            }
                        },
                    )
                } else {
                    null
                },
            )

        val networkTargets =
            listOf(
                AndroidTarget(R.string.android_settings_wifi, R.string.android_settings_wifi_subtitle) {
                    open(arrayOf(Intent(Settings.Panel.ACTION_WIFI), Intent(Settings.ACTION_WIFI_SETTINGS)))
                },
                AndroidTarget(R.string.android_settings_mobile, R.string.android_settings_mobile_subtitle) {
                    open(arrayOf(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY), Intent(Settings.ACTION_WIRELESS_SETTINGS)))
                },
                AndroidTarget(R.string.android_settings_bluetooth, R.string.android_settings_bluetooth_subtitle) {
                    open(arrayOf(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
                },
            )

        val deviceTargets =
            listOf(
                AndroidTarget(R.string.android_settings_display, R.string.android_settings_display_subtitle) {
                    open(arrayOf(Intent(Settings.ACTION_DISPLAY_SETTINGS)))
                },
                AndroidTarget(R.string.android_settings_sound, R.string.android_settings_sound_subtitle) {
                    open(arrayOf(Intent(Settings.ACTION_SOUND_SETTINGS)))
                },
                AndroidTarget(R.string.android_settings_wallpaper, R.string.android_settings_wallpaper_subtitle) {
                    open(arrayOf(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER), Intent(Intent.ACTION_SET_WALLPAPER)))
                },
                AndroidTarget(R.string.android_settings_battery, R.string.android_settings_battery_subtitle) {
                    open(arrayOf(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)))
                },
            )

        val appsTargets =
            listOf(
                AndroidTarget(R.string.android_settings_storage, R.string.android_settings_storage_subtitle) {
                    open(arrayOf(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS), Intent(Settings.ACTION_MEMORY_CARD_SETTINGS)))
                },
                AndroidTarget(R.string.android_settings_apps, R.string.android_settings_apps_subtitle) {
                    open(arrayOf(Intent(Settings.ACTION_APPLICATION_SETTINGS)))
                },
                AndroidTarget(R.string.android_settings_app_info, R.string.android_settings_app_info_subtitle) {
                    open(arrayOf(appDetails(context)))
                },
                AndroidTarget(R.string.android_settings_notifications, R.string.android_settings_notifications_subtitle) {
                    open(arrayOf(Intent("android.settings.NOTIFICATION_SETTINGS"), Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)))
                },
            )

        val systemTargets =
            listOf(
                AndroidTarget(R.string.android_settings_location, R.string.android_settings_location_subtitle) {
                    open(arrayOf(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
                },
                AndroidTarget(R.string.android_settings_keyboard, R.string.android_settings_keyboard_subtitle) {
                    open(arrayOf(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)))
                },
                AndroidTarget(R.string.android_settings_developer, R.string.android_settings_developer_subtitle) {
                    open(arrayOf(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)))
                },
                AndroidTarget(R.string.android_settings_all, R.string.android_settings_all_subtitle) {
                    open(arrayOf(Intent(Settings.ACTION_SETTINGS)))
                },
            )

        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (accessSwitches.isNotEmpty()) {
                SectionLabel(stringResource(R.string.android_settings_section_access))
                for ((title, uses, stateAction) in accessSwitches) {
                    val (on, action) = stateAction
                    SwitchRow(
                        title = stringResource(title),
                        status = stringResource(if (on) R.string.permissions_on else R.string.permissions_off, stringResource(uses)),
                        on = on,
                        turnOn = action,
                        turnOff = action,
                    )
                }
            }
            AndroidSection(R.string.android_settings_section_network, networkTargets)
            AndroidSection(R.string.android_settings_section_device, deviceTargets)
            AndroidSection(R.string.android_settings_section_apps, appsTargets)
            AndroidSection(R.string.android_settings_section_system, systemTargets)
        }
    }
}

@Composable
private fun AndroidSection(
    @StringRes label: Int,
    targets: List<AndroidTarget>,
) {
    SectionLabel(stringResource(label))
    for (target in targets) {
        Row(
            Modifier.card(onClick = target.onClick),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                BasicText(stringResource(target.title), style = Mono.copy(fontSize = TextSize.Item))
                BasicText(stringResource(target.subtitle), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
            }
            Symbol(Glyph.ChevronRight, Palette.accent, fontSize = TextSize.Title)
        }
    }
}
