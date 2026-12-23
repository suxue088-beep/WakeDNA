package com.wakedna.alarm.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import com.wakedna.alarm.data.model.GamePreset

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val componentClass: String? = null,
    val userSerial: Long? = null,
    val profileLabel: String = "主空间"
) {
    val uniqueKey: String
        get() = "$packageName|${componentClass.orEmpty()}|${userSerial ?: -1L}"
}

data class ResolvedAppInstance(
    val packageName: String,
    val componentName: ComponentName?,
    val label: String,
    val userHandle: UserHandle?,
    val userSerial: Long?,
    val profileLabel: String
)

/**
 * 纯数据结构，便于在 JVM 单元测试中验证多开/多渠道实例匹配逻辑。
 */
data class LaunchInstanceCandidate(
    val packageName: String,
    val componentClass: String?,
    val userSerial: Long?,
    val isPrimaryProfile: Boolean,
    val displayLabel: String
)

object AppPickerHelper {

    fun queryLaunchableApps(context: Context): List<InstalledAppInfo> {
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
        val primaryUser = Process.myUserHandle()

        val viaLauncherApps = if (launcherApps != null && userManager != null) {
            val profiles = runCatching { userManager.userProfiles }.getOrElse { listOf(primaryUser) }
            profiles.flatMapIndexed { idx, userHandle ->
                val serial = runCatching { userManager.getSerialNumberForUser(userHandle) }.getOrNull()
                val profileTag = if (userHandle == primaryUser) "主空间" else "分身/工作资料 #$idx"
                runCatching {
                    launcherApps.getActivityList(null, userHandle)
                }.getOrElse { emptyList() }.mapNotNull { info ->
                    val pkg = info.applicationInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName) return@mapNotNull null
                    val label = info.label?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                    InstalledAppInfo(
                        packageName = pkg,
                        label = label,
                        componentClass = info.componentName.className,
                        userSerial = serial,
                        profileLabel = profileTag
                    )
                }
            }
        } else {
            emptyList()
        }

        if (viaLauncherApps.isNotEmpty()) {
            return viaLauncherApps
                .distinctBy { it.uniqueKey }
                .sortedWith(compareBy<InstalledAppInfo> { it.label.lowercase() }.thenBy { it.profileLabel })
        }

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
                InstalledAppInfo(
                    packageName = pkg,
                    label = label,
                    componentClass = info.activityInfo?.name,
                    userSerial = null,
                    profileLabel = "主空间"
                )
            }
            .distinctBy { it.uniqueKey }
            .sortedBy { it.label.lowercase() }
    }

    /**
     * 查询指定包名集合在当前可见的所有 UserHandle（主空间 + 可见工作资料/分身）中的启动实例。
     */
    fun queryInstancesForPackages(
        context: Context,
        candidatePackages: List<String>
    ): List<ResolvedAppInstance> {
        val cleanPackages = candidatePackages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanPackages.isEmpty()) return emptyList()

        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
        val primaryUser = Process.myUserHandle()
        val results = mutableListOf<ResolvedAppInstance>()

        if (launcherApps != null && userManager != null) {
            val profiles = runCatching { userManager.userProfiles }.getOrElse { listOf(primaryUser) }
            profiles.forEachIndexed { idx, userHandle ->
                val serial = runCatching { userManager.getSerialNumberForUser(userHandle) }.getOrNull()
                val isPrimary = userHandle == primaryUser
                val profileTag = if (isPrimary) "主空间" else "分身/工作资料 #$idx"
                cleanPackages.forEach { pkg ->
                    val activities = runCatching {
                        launcherApps.getActivityList(pkg, userHandle)
                    }.getOrElse { emptyList() }
                    activities.forEach { actInfo ->
                        val label = actInfo.label?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                        results.add(
                            ResolvedAppInstance(
                                packageName = pkg,
                                componentName = actInfo.componentName,
                                label = label,
                                userHandle = userHandle,
                                userSerial = serial,
                                profileLabel = profileTag
                            )
                        )
                    }
                }
            }
        }

        // 若 LauncherApps 未查到，则使用 PackageManager 做主空间兜底
        if (results.isEmpty()) {
            val pm = context.packageManager
            val primarySerial = userManager?.let {
                runCatching { it.getSerialNumberForUser(primaryUser) }.getOrNull()
            }
            cleanPackages.forEach { pkg ->
                val launchIntent = pm.getLaunchIntentForPackage(pkg)
                if (launchIntent != null) {
                    val comp = launchIntent.component
                    val appLabel = runCatching {
                        val appInfo = pm.getApplicationInfo(pkg, 0)
                        pm.getApplicationLabel(appInfo).toString()
                    }.getOrDefault(pkg)
                    results.add(
                        ResolvedAppInstance(
                            packageName = pkg,
                            componentName = comp,
                            label = appLabel,
                            userHandle = primaryUser,
                            userSerial = primarySerial,
                            profileLabel = "主空间"
                        )
                    )
                }
            }
        }

        return results.distinctBy {
            "${it.packageName}|${it.componentName?.className.orEmpty()}|${it.userSerial ?: -1L}"
        }
    }

    fun selectBestInstance(
        candidates: List<LaunchInstanceCandidate>,
        preferredPackage: String?,
        preferredUserSerial: Long?,
        preferredComponentClass: String?
    ): LaunchInstanceCandidate? {
        if (candidates.isEmpty()) return null

        // 1. 精确匹配包名 + UserHandle 序列号 + Component（若提供）
        if (preferredUserSerial != null) {
            val exactWithComponent = candidates.firstOrNull {
                (preferredPackage.isNullOrBlank() || it.packageName == preferredPackage) &&
                    it.userSerial == preferredUserSerial &&
                    (preferredComponentClass.isNullOrBlank() || it.componentClass == preferredComponentClass)
            }
            if (exactWithComponent != null) return exactWithComponent

            val exactUser = candidates.firstOrNull {
                (preferredPackage.isNullOrBlank() || it.packageName == preferredPackage) &&
                    it.userSerial == preferredUserSerial
            }
            if (exactUser != null) return exactUser
        }

        // 2. 匹配指定包名的主空间实例
        if (!preferredPackage.isNullOrBlank()) {
            val samePkgPrimary = candidates.firstOrNull {
                it.packageName == preferredPackage && it.isPrimaryProfile
            }
            if (samePkgPrimary != null) return samePkgPrimary

            val samePkgAny = candidates.firstOrNull { it.packageName == preferredPackage }
            if (samePkgAny != null) return samePkgAny
        }

        // 3. 回退到主空间第一个可用实例，或列表首项
        return candidates.firstOrNull { it.isPrimaryProfile } ?: candidates.first()
    }

    fun isPresetInstalled(context: Context, preset: GamePreset): Boolean {
        return queryInstancesForPackages(context, preset.candidatePackages).isNotEmpty()
    }

    fun getVisibleProfileCount(context: Context): Int {
        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
        return runCatching { userManager?.userProfiles?.size ?: 1 }.getOrDefault(1)
    }
}
