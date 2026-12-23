package com.wakedna.alarm.util

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

enum class PermissionKind {
    EXACT_ALARM,
    FULL_SCREEN_INTENT,
    IGNORE_BATTERY_OPTIMIZATION,
    WRITE_SETTINGS,
    RECORD_AUDIO,
    POST_NOTIFICATIONS
}

data class PermissionCheckItem(
    val kind: PermissionKind,
    val title: String,
    val description: String,
    val requiredForCore: Boolean,
    val isGranted: Boolean,
    val statusNote: String
)

data class OemKeepAliveGuide(
    val brand: String,
    val steps: String
)

object PermissionHelper {

    fun checkAll(context: Context): List<PermissionCheckItem> {
        return listOf(
            checkExactAlarm(context),
            checkFullScreenIntent(context),
            checkBatteryOptimization(context),
            checkNotifications(context),
            checkWriteSettings(context),
            checkRecordAudio(context)
        )
    }

    fun checkExactAlarm(context: Context): PermissionCheckItem {
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.canScheduleExactAlarms()
        } else {
            true
        }
        return PermissionCheckItem(
            kind = PermissionKind.EXACT_ALARM,
            title = "精确闹钟权限",
            description = "保证闹钟准点触发，不因省电策略被延迟",
            requiredForCore = true,
            isGranted = granted,
            statusNote = if (granted) "已开启" else "建议开启"
        )
    }

    fun checkFullScreenIntent(context: Context): PermissionCheckItem {
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.canUseFullScreenIntent()
        } else {
            true
        }
        return PermissionCheckItem(
            kind = PermissionKind.FULL_SCREEN_INTENT,
            title = "全屏通知与锁屏唤醒",
            description = "锁屏时直接全屏弹出超大字备注与停铃任务界面",
            requiredForCore = true,
            isGranted = granted,
            statusNote = if (granted) "已开启" else "Android 14+ 需手动允许"
        )
    }

    fun checkBatteryOptimization(context: Context): PermissionCheckItem {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val granted = pm.isIgnoringBatteryOptimizations(context.packageName)
        return PermissionCheckItem(
            kind = PermissionKind.IGNORE_BATTERY_OPTIMIZATION,
            title = "忽略电池优化",
            description = "防止夜间休眠被系统查杀导致闹钟失灵",
            requiredForCore = true,
            isGranted = granted,
            statusNote = if (granted) "已加入白名单" else "未加入白名单"
        )
    }

    fun checkNotifications(context: Context): PermissionCheckItem {
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
        return PermissionCheckItem(
            kind = PermissionKind.POST_NOTIFICATIONS,
            title = "通知权限",
            description = "用于前台响铃保活与锁屏全屏通知展示",
            requiredForCore = true,
            isGranted = granted,
            statusNote = if (granted) "已开启" else "未开启"
        )
    }

    fun checkWriteSettings(context: Context): PermissionCheckItem {
        val granted = Settings.System.canWrite(context)
        return PermissionCheckItem(
            kind = PermissionKind.WRITE_SETTINGS,
            title = "修改系统设置（全局亮度）",
            description = "可选：响铃时拉满全局系统亮度，停铃后自动恢复",
            requiredForCore = false,
            isGranted = granted,
            statusNote = if (granted) "已授权" else "按需开启"
        )
    }

    fun checkRecordAudio(context: Context): PermissionCheckItem {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        return PermissionCheckItem(
            kind = PermissionKind.RECORD_AUDIO,
            title = "麦克风录音权限",
            description = "可选：支持在 App 内直接录制专属语音闹铃",
            requiredForCore = false,
            isGranted = granted,
            statusNote = if (granted) "已授权" else "按需开启"
        )
    }

    fun buildSettingsIntent(context: Context, kind: PermissionKind): Intent {
        val pkgUri = Uri.parse("package:${context.packageName}")
        return when (kind) {
            PermissionKind.EXACT_ALARM -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkgUri)
                } else {
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                }
            }

            PermissionKind.FULL_SCREEN_INTENT -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkgUri)
                } else {
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    }
                }
            }

            PermissionKind.IGNORE_BATTERY_OPTIMIZATION -> {
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri)
            }

            PermissionKind.WRITE_SETTINGS -> {
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkgUri)
            }

            PermissionKind.POST_NOTIFICATIONS -> {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            }

            PermissionKind.RECORD_AUDIO -> {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
            }
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun openPermissionSettings(context: Context, kind: PermissionKind) {
        val intent = buildSettingsIntent(context, kind)
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            val fallback = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(fallback) }
        }
    }

    val oemGuides: List<OemKeepAliveGuide> = listOf(
        OemKeepAliveGuide(
            brand = "小米 / Redmi（MIUI / HyperOS）",
            steps = "设置 → 应用设置 → 应用管理 → 炸醒 WakeDNA → 开启「自启动」；省电策略选「无限制」；权限管理中允许「锁屏显示」与「后台弹出界面」。"
        ),
        OemKeepAliveGuide(
            brand = "vivo / iQOO（OriginOS）",
            steps = "i管家 → 应用管理 → 权限管理 → 自启动 → 允许炸醒；设置 → 电池 → 后台耗电管理 → 设为「允许后台高耗电」，并在多任务卡片下滑锁定。"
        ),
        OemKeepAliveGuide(
            brand = "OPPO / 一加 / 真我（ColorOS）",
            steps = "设置 → 应用 → 应用管理 → 炸醒 WakeDNA → 耗电管理 → 开启「允许完全后台行为」与「允许应用自启动」；允许「悬浮窗/锁屏显示」。"
        ),
        OemKeepAliveGuide(
            brand = "华为 / 荣耀（HarmonyOS / MagicOS）",
            steps = "设置 → 应用和服务 → 应用启动管理 → 找到炸醒 WakeDNA → 关闭「自动管理」，手动全部打开「允许自启动 / 允许关联启动 / 允许后台活动」。"
        )
    )
}
