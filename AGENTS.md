# WakeDNA（炸醒）项目工程记忆与核心不变量

本文件记录 WakeDNA（包名：`com.wakedna.alarm`）在设计与真机实测排查中沉淀下来的核心架构约束，后续迭代与排错务必遵守。

---

## 1. 核心产品原则
- **按闹钟独立开关、按需组合**：所有进阶能力（防调小音量、强制最亮屏、自定义背景、四级单词/2048 停铃任务、停铃后联动、关联应用声音解耦）均按闹钟独立开关，默认新建闹钟保持简洁友好。
- **宿舍静音 / 应急模式最高优先级**：一旦全局开启 `AppSettings.dormMuteMode`，无论单个闹钟如何配置，响铃时必须静音外放（仅温和震动），且停铃后必须跳过自动跳转与 `STREAM_MUSIC` 音量调高，绝不社死。

## 2. 响铃界面与任务栈不变量（来自实测 Bug 1）
- `AlarmRingingActivity` 必须使用 `launchMode="singleTask"` + 独立 `taskAffinity="com.wakedna.alarm.ringing"`，并保留 `showWhenLocked` / `turnScreenOn` / `showOnLockScreen`。
- **切出再切回不丢失响铃页**：
  - `AlarmRingingActivity` 在 `onPause()` / `onStop()` 中绝不可主动 `finish()`。
  - `MainActivity` 在 `onCreate`、`onNewIntent`、`onResume` 中必须检查 `RingingStateHolder.isRinging`；若正在响铃则零动画拉回 `AlarmRingingActivity`（并去重避免 `onCreate` + `onResume` 连续触发两次 `startActivity`）。
  - `HomeScreen` 顶部保留「闹钟正在响铃中 · 点此返回响铃界面」兜底条幅。
- **状态日志规范**：统一使用 `WakeDnaLogger`（Logcat Tag 固定为 `WakeDNA`，可用 `adb logcat -s WakeDNA` 过滤），覆盖响铃起停、音频起停原因、Activity 生命周期、切回拉起判定与联动启动路径；同时在设置/权限自检页（`PermissionCheckScreen`）底部保留「复制日志 / 导出分享」入口，方便无 ADB 测试机直接反馈日志。

## 3. 双开/分身应用启动与 Android 10+ 合规（来自实测 Bug 2）
- **前台解锁时机**：停铃后打开网页或启动 App 必须在 `AlarmRingingActivity` 前台且完成 `KeyguardManager.requestDismissKeyguard` 解锁后触发，避免 Android 10+ 后台启动限制拦截。
- **多开/分身与多渠道兼容**：
  - 使用 `UserManager.userProfiles` + `LauncherApps.getActivityList` 枚举多空间/多渠道实例，保存 `targetUserSerial` + `targetComponentClass`。
  - 启动时优先调用 `LauncherApps.startMainActivity(componentName, userHandle, null, null)` 直达目标实例；系统限制时平稳回退 `PackageManager.getLaunchIntentForPackage`。
  - Compose 列表（如已安装应用选择器）必须使用 `uniqueKey`（含包名 + 组件 + `userSerial`）作为 key，禁止仅用 `packageName` 防止双开导致重复 key 崩溃。
  - 无论系统是否弹出双开选择框或用户取消解锁，**闹钟铃声与前台服务必须在跳转前已可靠停止**，严禁因弹窗导致卡死或残留响铃。

## 4. 关联应用与普通闹钟声音解耦（来自实测优化 3）
- 音频决策集中由 `AlarmAudioPolicy` 维护：
  - `stopAlarmAudioBeforeLaunch`（默认 `true`）：跳转关联应用前通过 `RingingStateHolder.stopAudioImmediately` **同步**停止 `MediaPlayer`、释放 `AudioFocusRequest`、停止震动并还原闹钟音量，再调 `STREAM_MUSIC` 与启动目标应用，彻底避免闹铃余音与游戏开屏声混响。
  - `muteNormalRingtoneForLinkedApp`（默认 `false`）：关联应用独立音频模式，响铃时不播普通闹钟铃声（仅震动+亮屏），解锁后直接听游戏/应用声音唤醒。
- 当闹钟存在停铃任务或有效停铃联动时，通知栏不展示绕过前台页的“直接停止闹钟”按钮，确保用户点击通知进入 `AlarmRingingActivity` 走完完整流程。

## 5. 数据兼容与发版检查清单
- `AlarmModels.kt` 使用 Kotlinx Serialization JSON 持久化在 DataStore 中：新增字段**必须提供合理默认值**，并补充旧版 JSON 反序列化单元测试验证向后兼容。
- 每次发版前：
  1. 递增 `app/build.gradle.kts` 中的 `versionCode` 与 `versionName`；
  2. 运行 `./gradlew testDebugUnitTest lintDebug assembleDebug` 确保零错误、全单测通过；
  3. 推送 `main` 并打 `v*` tag 触发 `.github/workflows/build-apk.yml` 自动生成 GitHub Release APK。
