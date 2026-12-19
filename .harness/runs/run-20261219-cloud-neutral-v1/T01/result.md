# T01 Result Block — 默认底栏三项与持久化兼容

**Status:** done（未提交，等待根代理合并）

## Changed files
- `app/src/main/java/com/smartisan/music/ui/navigation/NavigationLayout.kt`
  - `DefaultDestinationOrder` 调整为 `Playlist, Songs, Artist, Album, Genre, LovedSongs, Folder`。
  - `DefaultBottomDestinationCount` 从 4 改为 2；`MinBottomDestinationCount=2`、`MaxBottomDestinationCount=4` 不变，因此默认 `bottomDestinations = [Playlist, Songs, More]`（3 项）。
  - `normalizedNavigationLayout` / `navigationLayoutFromHiddenTabs` 逻辑未改：仍先保留 `ordered_routes_v2` 的既有顺序，再补齐缺省项；`bottom_count_v2` 仍按既有顺序读取并夹在 2..4。
- `app/src/test/java/com/smartisan/music/data/settings/NavigationSettingsTest.kt`
  - 更新默认布局、跨区/区内 swap、demote、move、hidden_tabs 迁移、temporary pin 等用例以匹配新默认顺序与 2 个内容入口。
  - 新增 `emptyPreferencesUseThreeItemDefault`（新安装无偏好 → Playlist/Songs/More）。
  - 新增 `legacyVersionTwoLayoutKeepsPersistedOrderAndCount`（旧 `ordered_routes_v2` 旧顺序 + `bottom_count_v2=4` 原样保留）。
- `app/src/main/java/com/smartisan/music/data/settings/NavigationSettingsStore.kt`：核对后无需改动；`Preferences.toNavigationSettings()` 已能读旧 v2 键并归一化，旧 `hidden_tabs` 也仍走迁移路径。DataStore key 未改变。

## Tests
- 受影响定向测试（通过，19 tests / 0 failures）：
  `./gradlew :app:testDebugUnitTest --tests "com.smartisan.music.data.settings.NavigationSettingsTest"`
  → `TEST-com.smartisan.music.data.settings.NavigationSettingsTest.xml`: tests=19 failures=0 errors=0 skipped=0
- 全量 JVM 单测（通过，192 tests / 0 failures，含并行任务 T02/T03 的测试）：
  `./gradlew :app:testDebugUnitTest` → BUILD SUCCESSFUL
- `git diff --check`：通过，无输出。
- 环境说明：本会话非登录 shell 未注入 JDK/SDK，因此使用 `JAVA_HOME=/home/kerze/work/.chuimeng-tools/jdk21`、`ANDROID_HOME=/home/kerze/LocStudio/.android-sdk`；因多个子代理同时在同一 `app/build` 上跑 Gradle 造成 `mergeDebugResources` 竞争，改用 `/tmp/t01-init.gradle` 将 `buildDirectory` 重定向到 `/tmp/t01-build` 并配合 `--project-cache-dir /tmp/t01-gradle-cache` 运行。编译的源码仍是工作区当前源码，首次一次失败是 T03 当时的 `LibraryDisplaySettingsStore.kt` 可见性错误（已由 T03 修复后重跑全绿），与 T01 无关。

## Risks / Notes
- 既有已持久化 v2 布局（含旧默认 4 个内容入口 + More）不会自动改成新三项默认，这是有意保留用户布局兼容；只有新安装/无 `ordered_routes_v2` 且未隐藏任何默认项的用户得到 Playlist/Songs/More。
- 旧 `hidden_tabs` 迁移以新默认顺序（Playlist、Songs）为基准；隐藏非默认项（如 Album）不再减少底栏内容入口数，底栏保持最低 2 个内容入口 + More。
- 未新增任何 NetEase/云音乐逻辑；任务明确只改默认入口语义。
- 未提交 commit（按要求由根代理合并）。T01 仅改上述 2 个代码/测试文件及本结果文件，未触碰禁区路径。
