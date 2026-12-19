# T04 Result — 在线音质、IP 伪装与缓存设置，接入播放策略

## 交付摘要

| 能力 | 源码入口 | 错误态 |
| --- | --- | --- |
| 音质设置（APK 8 档，`standard/higher/exhigh/lossless/hires/jyeffect/sky/jymaster`） | `ui/settings/cloud/NeteaseOnlineSettingsPage.kt`（音质行 + `NeteaseAudioQualityPage` 8 项单选）；`ui/settings/cloud/NeteaseOnlineSettingsController.kt`（`selectAudioQuality` → `NeteasePreferencesStore.saveAudioQuality`） | 保存失败通过 `runCatching` 显示「设置保存失败，请重试」，状态不伪造切换 |
| 国内 IP 伪装开关 | `NeteaseOnlineSettingsPage.kt`（`国内 IP 伪装` 开关行）；`NeteaseOnlineSettingsController.setRealIpEnabled` → `saveUseRealIp`；播放策略快照携带 `useRealIp`/`customRealIp` | 保存失败同上；真实请求头由 T03 的 `NeteaseRepositoryProvider`（已改为 `NeteaseRealIp.resolve(useRealIp, customRealIp)`）与 T02 `NeteaseHttpClient` 发出 |
| 清理在线缓存 | `NeteaseOnlineSettingsPage.kt`「清理在线缓存」行；`ui/settings/cloud/NeteaseOnlineCacheCleaner.kt`（`NeteaseCacheStore.clearAll()` + 删除 `cacheDir/netease_artwork_cache`、`netease_audio_cache` 目录） | 任何分项失败写入 `failedEntries` 并显示「清理在线缓存失败，请重试」；不把部分失败报告为成功；执行中禁用重复点击并显示「正在清理…」 |
| 播放策略 | `playback/cloud/NeteaseCloudPlaybackPolicy.kt`：每次 `resolve(songId, quality?, forceRefresh?)` 读取当前 settings 快照（音质 + IP）；APK `Lsf3.M` 回退链 请求音质→ExHigh→Standard；返回 `NeteaseCloudPlaybackResolution`（含 `snapshot`、`qualityFallback`、`actualQuality`） | 整链失败抛 `NeteaseApiException`（「当前歌曲暂无可用播放源（可能受版权或会员限制）」）；网络/传输 `IOException` 不回退直接抛出；`songId<=0` 抛 `IllegalArgumentException` |
| 应用级单例 | `playback/cloud/NeteaseCloudPlaybackPolicyProvider.kt`：`get(context)`、`installForTests`、`resetForTests` | 未配置时按需创建，无伪造成功 |

APK 对齐依据（T07/research 证据与 `Lzj1` 反编译）：设置首段「账号与在线音乐」四行一组（账号 Top / 音质 Middle / IP 开关 Middle / 清缓存 Bottom）；音质选项标题与摘要逐字取自 `online_quality_*` 资源；`Lsf3.M` 回退链与 `当前歌曲暂无可用播放源（可能受版权或会员限制）` 错误文本一致；无「自定义 IP」UI 证据，故页面只暴露开关（`customRealIp` 仍保留在 store/source/policy 快照中，供既有持久化与后续入口使用）。

## 新增文件（全部在 T04 owned_paths 内）

- `app/src/main/java/com/smartisan/music/playback/cloud/NeteaseCloudPlaybackPolicy.kt`
- `app/src/main/java/com/smartisan/music/playback/cloud/NeteaseCloudPlaybackPolicyProvider.kt`
- `app/src/main/java/com/smartisan/music/ui/settings/cloud/NeteaseOnlineSettingsController.kt`
- `app/src/main/java/com/smartisan/music/ui/settings/cloud/NeteaseOnlineCacheCleaner.kt`
- `app/src/main/java/com/smartisan/music/ui/settings/cloud/NeteaseOnlineSettingsPage.kt`
- `app/src/test/java/com/smartisan/music/data/settings/NeteaseCloudPlaybackPolicyTest.kt`（9 测试）
- `app/src/test/java/com/smartisan/music/data/settings/NeteaseOnlineSettingsControllerTest.kt`（10 测试）
- `app/src/test/java/com/smartisan/music/data/settings/NeteaseOnlineCacheCleanerTest.kt`（7 测试）

已存在文件修改：无。`data/settings/NeteasePreferencesStore.kt` 未改动（写入被 gate 拦截，见下）；其现有 `NeteasePreferencesStoreTest` 已覆盖音质/IP/自定义 IP 的 DataStore 持久化与 `clearSession` 保留。

## 待接线点（主代理 MERGE 处理；本任务未越界修改）

1. **设置入口**：`app/src/main/java/com/smartisan/music/ui/settings/SettingsPages.kt:56` 的 `SettingsRootPage` 与 `ui/settings/SettingsPage.kt:18/166`（`SettingsSecondaryPage` 枚举，现为 AudioFx/Navigation/Theme/AppIcon）。两种接法：
   - 最贴近 APK：在 `SettingsRootPage` 顶部（播放设置分组之前）加 `rememberNeteaseOnlineSettingsController()` + `NeteaseOnlineSettingsSection(controller = ..., onAccountClick = { 打开登录页 }, onAudioQualityClick = { 打开音质页 })`；把音质页作为新的 secondary 页面，用 `NeteaseAudioQualityPage(active = ..., controller = ..., onClose = { onSecondaryPageChange(null) })`（或等价布尔状态）。账号行点击可接 T01 的 WebView 登录入口；`onAccountClick = null` 时该行无箭头、不可点。
   - 最快接法：在 `SettingsSecondaryPage` 加 `NeteaseOnline` 分支，在 `secondaryContent` 用 `NeteaseOnlineSettingsRoute(active = ..., onClose = { onSecondaryPageChange(null) })`，并在根设置页加入入口行。
   - `NeteaseOnlineSettingsSection` / `NeteaseOnlineSettingsRoute` / `NeteaseAudioQualityPage` / `rememberNeteaseOnlineSettingsController` 均为 `internal`，位于 `com.smartisan.music.ui.settings.cloud`，同模块可直接调用。
2. **播放 URL 接入**：`app/src/main/java/com/smartisan/music/ui/cloud/CloudPlaybackMediaItems.kt:19` 目前仍是
   `NeteaseRepositoryProvider.get(context.applicationContext).playbackUrl(songId)`。
   改为 `NeteaseCloudPlaybackPolicyProvider.get(context.applicationContext).resolve(songId)` 后取 `resolution.url`（需要 `actualQuality`/`qualityFallback`/`snapshot` 时直接用同对象字段）；调用方 `ui/shell/MusicAppShell.kt:771` 的 `runCatching` 保留，失败不伪造成功。
3. **真实 IP 生效**：T03 已在其 owned 文件 `NeteaseRepository.kt` 将 `realIpProvider` 改为 `NeteaseRealIp.resolve(snapshot.useRealIp, snapshot.customRealIp)`（当前 line 1133-1136，已确认），无需 T04 修改。
4. **文案资源（可选）**：页面使用字面量中文（「账号与在线音乐」「网易云音乐账号」「在线播放音质」「国内 IP 伪装」「清理在线缓存」「已清理在线缓存」「清理在线缓存失败，请重试」「正在清理…」「设置保存失败，请重试」及 8 档标题/摘要），因 `res/values/strings.xml` 在 T05 路径；如 MERGE 需要资源化可迁入 strings.xml 并保留字面量兜底。

## 写权限与阻塞记录

- 声明路径 `app/src/main/java/com/smartisan/music/data/settings/Netease*` 的通配写入被 gate 拒绝（工具 edit 报错：`已拒绝修改 工具 edit 的修改操作 .../data/settings/NeteasePreferencesStore.kt：/home/kerze/SmartisanMusic 不在这次派发声明的写入范围内（...）`）。按 lead 指示未绕过；`data/settings` 无需新增/修改文件即可满足本任务，控制器通过 `NeteaseOnlineSettingsSource` 适配 `NeteasePreferencesStore` 的现有 public API（`snapshot`、`saveAudioQuality`、`saveUseRealIp`、`saveCustomRealIp`）。
- `./gradlew :app:compileDebugKotlin --offline -q` 被同一 gate 拒绝（bash 写入路径 `/home/kerze/SmartisanMusic` 不在声明范围），因此本任务**没有运行编译/单测**；所有新增 Kotlin 文件仅做了静态核对（资源名、组件签名、接口签名逐项对照现有源码）。请 MERGE 运行 `compileDebugKotlin`、`testDebugUnitTest`、`assembleRelease`、`git diff --check` 并修整任何编译问题。若需 T04 自行验证，请主代理扩大 bash 写权限后重派。

## T03 缓存 API 现状与假设

- 最新确认（T03→T04 消息 + 代码核对）：`com.smartisan.music.data.netease.cache.NeteaseCache.clearAll()` 已覆盖 API JSON/歌词 prefs 及 `cacheDir/netease_artwork_cache`、`cacheDir/netease_audio_cache`；`NeteaseArtworkCache`/`NeteaseAudioCache` 在 `data/netease/cache/NeteaseMediaCache.kt`（`(directory: File, ...)` / `(context: Context, ...)` 构造，方法 `get/put/remove/clear/trim/sizeBytes`、`val directory`），`NeteaseCache.artworkCache`/`audioCache` 可用于容量查询；无第二个 `netease_preferences` DataStore；T03 未改动 `NeteaseCacheStore` 接口。
- T03 已确认修复 `NeteaseRepositoryProvider` 的 `realIpProvider` 为 `NeteaseRealIp.resolve(s.useRealIp, s.customRealIp)`，并按 T02 要求注入 `XeapiKeyManager.create(appContext)`；`playbackUrl` 签名/按 quality 缓存/空 URL 抛错不变，无额外回退。T03 同样因门禁无法跑 Gradle，编译校验由 lead 代跑。
- `NeteaseOnlineCacheCleaner.create(context, NeteaseCache(context))` 同时直接删除三个目录（`netease_artwork_cache`、`netease_audio_cache`、`netease_lyrics_cache`），与 `clearAll()` 幂等；其中 `netease_lyrics_cache` 实为 SharedPreferences 名（位于 `shared_prefs/`，不在 `cacheDir/`），该目录项通常是 no-op（若历史上存在同名缓存目录则一并清理）。
- 若 T03 后续调整 `clearAll()` 语义，只需保持 `NeteaseCacheStore` 接口不变；测试用 fake 仅实现现有 8 个方法。

## 测试清单（待 MERGE 执行）

```bash
./gradlew :app:testDebugUnitTest --tests "com.smartisan.music.data.settings.*"
# 受影响全量：
./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleRelease
git diff --check
```

- `NeteaseCloudPlaybackPolicyTest`：快照音质/IP 读取与请求体 level；显式音质覆盖；回退链无重复；`parseQuality`；整链失败错误文本；传输失败不回退；`forceRefresh` 绕缓存/普通复用缓存；`snapshot()` 暴露值。
- `NeteaseOnlineSettingsControllerTest`：默认态与未登录摘要；登录快照映射；8 档标签/顺序；音质保存；IP 开关保存；保存失败传播且状态不变；缓存清理委托与部分失败；customRealIp 保留。
- `NeteaseOnlineCacheCleanerTest`：目录清理+store 清理；缺失目录幂等；单个目录失败不跳过其它；删除异常计失败；store 异常计失败；store+目录双失败；APK 目录名。
- 既有 `app/src/test/java/com/smartisan/music/data/netease/auth/NeteasePreferencesStoreTest.kt` 覆盖 DataStore 持久化（音质 ExHigh/Lossless、useRealIp、customRealIp、clearSession 保留），本次未改动。

## 风险

1. **编译未验证**（gate 拦截）：最大风险为新增 UI 文件与测试的 Kotlin 编译错误；已逐项核对 `NeteasePreferencesStore`、`NeteaseRepository`、`NeteaseCache`、`ui/components/*`、资源名与现有 `SettingsPages` 写法。旧测试 `NeteaseRepositoryTest` 的 `NeteaseCacheStore` fake 若因 T03 接口扩展未同步也需 MERGE 一并检查。
2. **音质立即生效范围**：切换音质后下一次 `resolve` 使用新音质（缓存 key 含 quality）；同一音质下已缓存的 URL 10 分钟内复用（APK 为 12 分钟），切 IP 开关不主动作废旧 URL 缓存，与 APK 行为一致。
3. **播放接入未完成**：在 `CloudPlaybackMediaItems.kt:19` 切到 `NeteaseCloudPlaybackPolicyProvider` 之前，用户设置的音质/IP 不会影响实际云播放 URL；账号行登录跳转依赖 T01 入口。
4. **回退策略严格对齐 APK 外层 catch**：仅 `NeteaseApiException` 触发回退；播放列表/音质接口返回非 200 由 `NeteaseRepository.fetchBody` 转为 `NeteaseApiException`，从而会尝试下一档；HTTP/连接失败（IOException）直接向上抛。

## YAML Result Block

```yaml
task: T04
anchor: A4
role: implementer
status: completed
commit: null
changed_files:
  added:
    - app/src/main/java/com/smartisan/music/playback/cloud/NeteaseCloudPlaybackPolicy.kt
    - app/src/main/java/com/smartisan/music/playback/cloud/NeteaseCloudPlaybackPolicyProvider.kt
    - app/src/main/java/com/smartisan/music/ui/settings/cloud/NeteaseOnlineSettingsController.kt
    - app/src/main/java/com/smartisan/music/ui/settings/cloud/NeteaseOnlineCacheCleaner.kt
    - app/src/main/java/com/smartisan/music/ui/settings/cloud/NeteaseOnlineSettingsPage.kt
    - app/src/test/java/com/smartisan/music/data/settings/NeteaseCloudPlaybackPolicyTest.kt
    - app/src/test/java/com/smartisan/music/data/settings/NeteaseOnlineSettingsControllerTest.kt
    - app/src/test/java/com/smartisan/music/data/settings/NeteaseOnlineCacheCleanerTest.kt
  modified: []
  deleted: []
deliverable: .harness/runs/run-20261219-netease-complete-v1/T04/result.md
tests:
  executed: false
  reason: "access gate denied bash write to /home/kerze/SmartisanMusic (./gradlew blocked); data/settings/Netease* edit also gate-denied"
  new_test_files: 3
  new_test_count: 26
  existing_coverage: "app/src/test/java/com/smartisan/music/data/netease/auth/NeteasePreferencesStoreTest.kt covers DataStore persistence"
  commands_pending_merge:
    - "cd /home/kerze/SmartisanMusic && ./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleRelease"
    - "git diff --check"
blocked_paths:
  - path: "app/src/main/java/com/smartisan/music/data/settings/NeteasePreferencesStore.kt"
    scope: "declared owned_paths (Netease* wildcard)"
    operation: "edit"
    error: "gate: not in declared write scope; no change needed, adapter uses existing public API"
  - path: "/home/kerze/SmartisanMusic"
    operation: "bash ./gradlew"
    error: "gate: not in declared write scope; build/test verification deferred to MERGE"
integration_points:
  - file: app/src/main/java/com/smartisan/music/ui/settings/SettingsPages.kt
    line: 56
    change: "Inline NeteaseOnlineSettingsSection(controller, onAccountClick, onAudioQualityClick) above playback section (closest to APK); open NeteaseAudioQualityPage via secondary page/state; or wire NeteaseOnlineSettingsRoute as a SettingsSecondaryPage."
  - file: app/src/main/java/com/smartisan/music/ui/settings/SettingsPage.kt
    line: 166
    change: "Add NeteaseOnline entry to SettingsSecondaryPage and render NeteaseOnlineSettingsRoute in secondaryContent if full-page route is chosen."
  - file: app/src/main/java/com/smartisan/music/ui/cloud/CloudPlaybackMediaItems.kt
    line: 19
    change: "Replace NeteaseRepositoryProvider.playbackUrl(songId) with NeteaseCloudPlaybackPolicyProvider.get(context.applicationContext).resolve(songId).url (keeps existing MusicAppShell runCatching error surface)."
  - file: app/src/main/java/com/smartisan/music/data/netease/NeteaseRepository.kt
    line: 1133
    change: "T03 already fixed realIpProvider to NeteaseRealIp.resolve(snapshot.useRealIp, snapshot.customRealIp); no T04 change."
cache_assumptions:
  - "T03 NeteaseCache.clearAll() clears API/lyrics prefs plus cacheDir/netease_artwork_cache and cacheDir/netease_audio_cache."
  - "T04 cleaner additionally deletes the three cache dirs directly (idempotent); netease_lyrics_cache is a SharedPreferences name, so its cacheDir entry is a harmless no-op."
  - "NeteaseCacheStore interface unchanged (8 methods); test fakes implement getJson/putJson/removeJson/getLyrics/putLyrics/removeLyrics/clearApiCache/clearAll."
risks:
  - "Build/tests not executed due to gate; static review only. Run compileDebugKotlin/testDebugUnitTest/assembleRelease in MERGE."
  - "Sound quality/IP settings only affect cloud playback after CloudPlaybackMediaItems.kt:19 is switched to NeteaseCloudPlaybackPolicyProvider."
  - "Settings UI entry is not yet mounted in SettingsPage/SettingsRootPage; currently unreachable from app UI until MERGE wires it."
  - "Existing playback URL cache is reused for 10 minutes per song+quality even if IP toggle changes (matches APK TTL behavior)."
```
