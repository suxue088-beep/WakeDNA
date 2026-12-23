package com.wakedna.alarm.domain

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.widget.Toast
import com.wakedna.alarm.data.model.GamePreset
import com.wakedna.alarm.data.model.PostDismissActionType
import com.wakedna.alarm.data.model.PostDismissConfig
import kotlin.math.roundToInt

data class PostDismissOutcome(
    val executed: Boolean,
    val message: String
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

    fun resolveLaunchPackage(context: Context, config: PostDismissConfig): Pair<String?, String> {
        val preset = GamePreset.fromId(config.presetGameId)
        if (preset != null) {
            val pm = context.packageManager
            val installedPkg = preset.candidatePackages.firstOrNull { pkg ->
                pm.getLaunchIntentForPackage(pkg) != null
            }
            return installedPkg to preset.displayName
        }
        val pkg = config.targetAppPackage.trim()
        val label = config.targetAppName.ifBlank { pkg }
        return pkg.takeIf { it.isNotEmpty() } to label
    }

    /**
     * 在前台 Activity 已解锁屏幕的时机调用，遵循 Android 10+ 后台启动限制。
     */
    fun executeFromForeground(
        activity: Activity,
        config: PostDismissConfig,
        dormMuteActive: Boolean
    ): PostDismissOutcome {
        if (!config.enabled || !config.hasEffectiveAction) {
            return PostDismissOutcome(executed = false, message = "")
        }

        if (dormMuteActive) {
            val msg = "宿舍静音/应急模式已开启，已跳过停铃联动与媒体调音"
            Toast.makeText(activity.applicationContext, msg, Toast.LENGTH_SHORT).show()
            return PostDismissOutcome(executed = false, message = msg)
        }

        if (config.adjustMediaVolume) {
            val am = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = (max * (config.mediaVolumePercent.coerceIn(0, 100) / 100f)).roundToInt()
                .coerceIn(0, max)
            runCatching {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            }
        }

        return when (config.actionType) {
            PostDismissActionType.NONE -> {
                PostDismissOutcome(executed = true, message = "已调整媒体音量")
            }

            PostDismissActionType.OPEN_URL -> {
                val url = normalizeUrl(config.targetUrl)
                if (url.isEmpty()) {
                    PostDismissOutcome(executed = false, message = "未设置有效的网页地址")
                } else {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching {
                        activity.startActivity(intent)
                        PostDismissOutcome(executed = true, message = "正在打开网页")
                    }.getOrElse {
                        val msg = "无法打开网页，请检查链接或是否安装了浏览器"
                        Toast.makeText(activity.applicationContext, msg, Toast.LENGTH_LONG).show()
                        PostDismissOutcome(executed = false, message = msg)
                    }
                }
            }

            PostDismissActionType.LAUNCH_APP -> {
                val (pkg, displayName) = resolveLaunchPackage(activity, config)
                if (pkg == null) {
                    val msg = "未检测到已安装的「$displayName」，请先安装或修改包名"
                    Toast.makeText(activity.applicationContext, msg, Toast.LENGTH_LONG).show()
                    return PostDismissOutcome(executed = false, message = msg)
                }
                val launchIntent = activity.packageManager.getLaunchIntentForPackage(pkg)
                if (launchIntent == null) {
                    val msg = "未找到「$displayName」($pkg)，请确认应用已安装"
                    Toast.makeText(activity.applicationContext, msg, Toast.LENGTH_LONG).show()
                    return PostDismissOutcome(executed = false, message = msg)
                }
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching {
                    activity.startActivity(launchIntent)
                    PostDismissOutcome(executed = true, message = "正在启动 $displayName")
                }.getOrElse {
                    val msg = "启动「$displayName」失败，请检查系统自启动/关联启动权限"
                    Toast.makeText(activity.applicationContext, msg, Toast.LENGTH_LONG).show()
                    PostDismissOutcome(executed = false, message = msg)
                }
            }
        }
    }
}
