package com.wakedna.alarm.util

import android.content.Context
import android.content.Intent
import com.wakedna.alarm.data.model.GamePreset

data class InstalledAppInfo(
    val packageName: String,
    val label: String
)

object AppPickerHelper {

    fun queryLaunchableApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveList = runCatching {
            pm.queryIntentActivities(mainIntent, 0)
        }.getOrElse { emptyList() }

        return resolveList
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                InstalledAppInfo(packageName = pkg, label = label)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun isPresetInstalled(context: Context, preset: GamePreset): Boolean {
        val pm = context.packageManager
        return preset.candidatePackages.any { pkg ->
            pm.getLaunchIntentForPackage(pkg) != null
        }
    }
}
