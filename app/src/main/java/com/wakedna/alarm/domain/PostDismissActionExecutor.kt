package com.wakedna.alarm.domain

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.media.AudioManager
import android.net.Uri
import android.os.Process
import android.widget.Toast
import com.wakedna.alarm.data.model.GamePreset
import com.wakedna.alarm.data.model.PostDismissActionType
import com.wakedna.alarm.data.model.PostDismissConfig
import com.wakedna.alarm.util.AppPickerHelper
import com.wakedna.alarm.util.LaunchInstanceCandidate
import com.wakedna.alarm.util.ResolvedAppInstance
import com.wakedna.alarm.util.WakeDnaLogger
import kotlin.math.roundToInt

data class PostDismissOutcome(
    val executed: Boolean,
    val message: String,
    val launchPath: String = "none"
)

object PostDismissActionExecutor {

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    fun resolveCandidatePackages(config: PostDismissConfig): Pair<List<String>, String> {
        val preset = GamePreset.fromId(config.presetGameId)
        if (preset != null) {
            val ordered = buildList {
                if (config.targetAppPackage.isNotBlank()) add(config.targetAppPackage.trim())
                addAll(preset.candidatePackages)
            }.distinct()
            return ordered to preset.displayName
        }
        val pkg = config.targetAppPackage.trim()
        val label = config.targetAppName.ifBlank { pkg }
        return listOfNotNull(pkg.takeIf { it.isNotEmpty() }) to label
    }

    fun resolveBestInstance(context: Context, config: PostDismissConfig): Pair<ResolvedAppInstance?, String> {
        val (packages, fallbackLabel) = resolveCandidatePackages(config)
        val instances = AppPickerHelper.queryInstancesForPackages(context, packages)
        val primaryUser = Process.myUserHandle()
        val candidates = instances.map {
            LaunchInstanceCandidate(
                packageName = it.packageName,
                componentClass = it.componentName?.className,
                userSerial = it.userSerial,
                isPrimaryProfile = it.userHandle == null || it.userHandle == primaryUser,
                displayLabel = "${it.label} (${it.profileLabel})"
            )
        }
        val chosen = AppPickerHelper.selectBestInstance(
            candidates = candidates,
            preferredPackage = config.targetAppPackage.takeIf { it.isNotBlank() },
            preferredUserSerial = config.targetUserSerial,
            preferredComponentClass = config.targetComponentClass
        )
        val resolved = if (chosen != null) {
            instances.firstOrNull {
                it.packageName == chosen.packageName &&
                    it.userSerial == chosen.userSerial &&
                    it.componentName?.className == chosen.componentClass
            } ?: instances.firstOrNull { it.packageName == chosen.packageName }
        } else {
            null
        }
        WakeDnaLogger.i(
            "PostDismiss",
            "resolveBestInstance packages=$packages found=${instances.size} visibleProfiles=${AppPickerHelper.getVisibleProfileCount(context)} " +
                "preferredSerial=${config.targetUserSerial} -> chosen=${resolved?.packageName}/${resolved?.componentName?.className} " +
                "profile=${resolved?.profileLabel} serial=${resolved?.userSerial}"
        )
        return resolved to (resolved?.label ?: fallbackLabel)
    }

    /**
     * 在前台 Activity 已解锁屏幕的时机调用，遵循 Android 10+ 后台启动限制。
     * 注意：调用前须确保闹钟铃声与前台服务已经可靠停止，即便国产 ROM 弹出双开选择弹窗也不会卡死或残留响铃。
     */
    fun executeFromForeground(
        activity: Activity,
        config: PostDismissConfig,
        dormMuteActive: Boolean
    ): PostDismissOutcome {
        if (!config.enabled || !config.hasEffectiveAction) {
            WakeDnaLogger.i("PostDismiss", "skip execute: disabled or no effective action")
            return PostDismissOutcome(executed = false, message = "", launchPath = "disabled")
        }

        if (dormMuteActive) {
            val msg = "宿舍静音/应急模式已开启，已跳过停铃联动与媒体调音"
            WakeDnaLogger.i("PostDismiss", "skip execute: dormMuteActive=true")
            Toast.makeText(activity.applicationContext, msg, Toast.LENGTH_SHORT).show()
            return PostDismissOutcome(executed = false, message = msg, launchPath = "skipped_dorm_mute")
        }

        if (config.adjustMediaVolume) {
            val am = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = (max * (config.mediaVolumePercent.coerceIn(0, 100) / 100f)).roundToInt()
                .coerceIn(0, max)
            WakeDnaLogger.i(
                "PostDismiss",
                "adjusting STREAM_MUSIC -> $target/$max (${config.mediaVolumePercent}%)"
            )
            runCatching {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            }.onFailure { err ->
                WakeDnaLogger.w("PostDismiss", "failed to set STREAM_MUSIC volume", err)
            }
        }

        return when (config.actionType) {
            PostDismissActionType.NONE -> {
                WakeDnaLogger.i("PostDismiss", "media volume only completed")
                PostDismissOutcome(executed = true, message = "已调整媒体音量", launchPath = "volume_only")
            }

            PostDismissActionType.OPEN_URL -> {
                val url = normalizeUrl(config.targetUrl)
                if (url.isEmpty()) {
                    PostDismissOutcome(executed = false, message = "未设置有效的网页地址", launchPath = "invalid_url")
                } else {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching {
                        activity.startActivity(intent)
                        WakeDnaLogger.i("PostDismiss", "opened url=$url")
                        PostDismissOutcome(executed = true, message = "正在打开网页", launchPath = "open_url")
                    }.getOrElse { err ->
                        val msg = "无法打开网页，请检查链接或是否安装了浏览器"
                        WakeDnaLogger.w("PostDismiss", "open url failed url=$url", err)
                        Toast.makeText(activity.applicationContext, msg, Toast.LENGTH_LONG).show()
                        PostDismissOutcome(executed = false, message = msg, launchPath = "open_url_failed")
                    }
                }
            }

            PostDismissActionType.LAUNCH_APP -> launchTargetApp(activity, config)
        }
    }

    private fun launchTargetApp(
        activity: Activity,
        config: PostDismissConfig
    ): PostDismissOutcome {
        val (instance, displayName) = resolveBestInstance(activity, config)
        if (instance == null) {
            val msg = "未检测到已安装的「$displayName」，请先安装或在编辑页重选应用"
            WakeDnaLogger.w("PostDismiss", "launch failed: app not installed ($displayName)")
            Toast.makeText(activity.applicationContext, msg, Toast.LENGTH_LONG).show()
            return PostDismissOutcome(executed = false, message = msg, launchPath = "not_installed")
        }

        // 优先走 LauncherApps.startMainActivity(component, userHandle) 精确启动目标空间实例，
        // 在工作资料及开放多 profile 的 ROM 上可直接绕开“原应用/双开应用”系统选择器弹窗。
        val launcherApps = activity.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
        if (launcherApps != null && instance.componentName != null && instance.userHandle != null) {
            val launchedViaLauncherApps = runCatching {
                launcherApps.startMainActivity(
                    instance.componentName,
                    instance.userHandle,
                    null,
                    null
                )
                true
            }.onFailure { err ->
                WakeDnaLogger.w(
                    "PostDismiss",
                    "LauncherApps.startMainActivity failed for ${instance.componentName} serial=${instance.userSerial}, falling back to PackageManager launchIntent",
                    err
                )
            }.getOrDefault(false)

            if (launchedViaLauncherApps) {
                WakeDnaLogger.i(
                    "PostDismiss",
                    "launched via LauncherApps: pkg=${instance.packageName} comp=${instance.componentName.className} " +
                        "profile=${instance.profileLabel} serial=${instance.userSerial}"
                )
                return PostDismissOutcome(
                    executed = true,
                    message = "正在启动 $displayName（${instance.profileLabel}）",
                    launchPath = "launcher_apps_explicit_user"
                )
            }
        }

        // 兜底：走标准 getLaunchIntentForPackage（部分国产 ROM 双开拦截框架层可能会弹出分身选择框，
        // 此时闹钟已提前停止，不会卡死或继续响铃）
        val launchIntent = activity.packageManager.getLaunchIntentForPackage(instance.packageName)
        if (launchIntent == null) {
            val msg = "未找到「$displayName」(${instance.packageName}) 的启动入口"
            WakeDnaLogger.w("PostDismiss", "getLaunchIntentForPackage returned null for ${instance.packageName}")
            Toast.makeText(activity.applicationContext, msg, Toast.LENGTH_LONG).show()
            return PostDismissOutcome(executed = false, message = msg, launchPath = "no_launch_intent")
        }

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching {
            activity.startActivity(launchIntent)
            WakeDnaLogger.i(
                "PostDismiss",
                "launched via fallback startActivity: pkg=${instance.packageName} comp=${launchIntent.component?.className}"
            )
            PostDismissOutcome(
                executed = true,
                message = "正在启动 $displayName",
                launchPath = "pm_launch_intent_fallback"
            )
        }.getOrElse { err ->
            val msg = "启动「$displayName」失败，请检查系统自启动/关联启动或双开权限"
            WakeDnaLogger.e("PostDismiss", "fallback startActivity failed for ${instance.packageName}", err)
            Toast.makeText(activity.applicationContext, msg, Toast.LENGTH_LONG).show()
            PostDismissOutcome(executed = false, message = msg, launchPath = "start_activity_failed")
        }
    }
}
