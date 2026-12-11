package com.antidoom.app.monitor

import android.app.AppOpsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.antidoom.app.notify.IntervalNotifier

/** Стан системних дозволів, необхідних для моніторингу реальних додатків. */
data class PermissionStatus(
    val usageAccess: Boolean,
    val overlay: Boolean,
    val notifications: Boolean,
) {
    /** Без цих двох дозволів моніторинг і переривання неможливі. */
    val requiredGranted: Boolean get() = usageAccess && overlay
    val allGranted: Boolean get() = requiredGranted && notifications
}

object PermissionChecks {

    fun status(context: Context) = PermissionStatus(
        usageAccess = hasUsageAccess(context),
        overlay = Settings.canDrawOverlays(context),
        notifications = IntervalNotifier.hasPermission(context),
    )

    /** Перевірка «Доступу до статистики використання» через AppOpsManager. */
    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkCallingOrSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    fun openUsageAccessSettings(context: Context) {
        val direct = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))
        val general = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        launch(context, direct, general)
    }

    fun openOverlaySettings(context: Context) {
        val direct = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
        val general = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        launch(context, direct, general)
    }

    fun openNotificationSettings(context: Context) {
        val direct = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        val general = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        launch(context, direct, general)
    }

    private fun launch(context: Context, vararg intents: Intent) {
        for (intent in intents) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: ActivityNotFoundException) {
                // пробуємо наступний варіант
            } catch (e: SecurityException) {
                // пробуємо наступний варіант
            }
        }
    }
}

