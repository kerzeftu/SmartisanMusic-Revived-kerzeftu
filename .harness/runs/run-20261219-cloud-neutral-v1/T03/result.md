# T03 Result Block

```yaml
task_id: T03
status: succeeded
deliverables:
  - app/src/main/java/com/smartisan/music/ui/songs/SongSort.kt
  - app/src/main/java/com/smartisan/music/ui/songs/SongsPage.kt
  - app/src/main/java/com/smartisan/music/data/settings/LibraryDisplaySettingsStore.kt
  - app/src/test/java/com/smartisan/music/ui/songs/SongSortTest.kt
  - .harness/runs/run-20261219-cloud-neutral-v1/T03/result.md
summary: AddedTime 排序支持倒序/正序切换并持久化到既有 library_display_settings（新 key added_time_sort_order，缺省/非法值回落倒序）；SongsPage 在添加时间排序下显示方向切换控件，未改队列与其它排序模式；补充 6 个聚焦单测。
changed_paths:
  - app/src/main/java/com/smartisan/music/ui/songs/SongSort.kt
  - app/src/main/java/com/smartisan/music/ui/songs/SongsPage.kt
  - app/src/main/java/com/smartisan/music/data/settings/LibraryDisplaySettingsStore.kt
  - app/src/test/java/com/smartisan/music/ui/songs/SongSortTest.kt
blocked_reason: ""
open_issues:
  - UI 方向标签（"添加时间：倒序（最新在前）" / "添加时间：正序（最早在前）"）为 SongsPage.kt 内硬编码中文，因字符串资源文件不在 T03 owned_paths 内，未新增/修改 res/values 字符串与英文本地化。
  - selectedSortIndex 仍为页面内 remember 状态（与改动前一致）；本次仅按要求持久化 AddedTime 方向，未持久化排序模式本身。
acceptance_check:
  - item: AddedTime 可选 ascending/descending，默认保持既有 descending
    passed: true
    evidence: app/src/main/java/com/smartisan/music/ui/songs/SongSort.kt#L11-L42
  - item: 排序偏好跨重组/重启可读取且不改播放队列
    passed: true
    evidence: app/src/main/java/com/smartisan/music/data/settings/LibraryDisplaySettingsStore.kt#L19-L78
  - item: 排序偏好跨重组/重启可读取且不改播放队列
    passed: true
    evidence: app/src/main/java/com/smartisan/music/ui/songs/SongsPage.kt#L63-L92
  - item: 排序单测覆盖两个方向并通过
    passed: true
    evidence: app/src/test/java/com/smartisan/music/ui/songs/SongSortTest.kt#L33-L98
```

## 改动说明

- `SongSort.kt`
  - 新增 public `enum class AddedTimeSortOrder { Descending, Ascending }` 与 `toggled()`。
  - 新增 `addedTimeOrderComparator(order, generationAdded, sortKey, mediaId)`，倒序/正序共用排序键与 `songSortKey`/`mediaId` 次序 tie-breaker。
  - `sortedForSongSort(sortIndex, addedTimeSortOrder = AddedTimeSortOrder.Descending)`：仅 index 3（AddedTime）按方向排序；默认参数保持既有倒序，0/1/2 排序分支未改。
- `LibraryDisplaySettingsStore.kt`
  - `LibraryDisplaySettings` 新增 `addedTimeSortOrder: AddedTimeSortOrder = Descending`。
  - `settings` 从既有 DataStore 读取 `added_time_sort_order`，未知/缺失值回落 `Descending`；新增 `setAddedTimeSortOrder` 以 `order.name` 写入同一偏好文件；未改既有 key。
- `SongsPage.kt`
  - 读取 `LibraryDisplaySettingsStore` 的 `addedTimeSortOrder`，纳入 `sortedSongs` 的 `remember` key 与滚动复位 `LaunchedEffect`。
  - 排序头下、仅当排序模式为 AddedTime 时渲染 `AddedTimeSortOrderControl`，点击切换并持久化方向；仅影响列表排序，未触碰 `replaceQueueAndPlay*` 或播放队列约定。
- `SongSortTest.kt`（新增）
  - 覆盖 Descending、Ascending、时间相同时 tie-breaker、切换、缺失/非法偏好回落、显示设置默认倒序。

## 测试与验证

- 环境：`JAVA_HOME=/home/kerze/work/.chuimeng-tools/jdk21`、`ANDROID_HOME=/home/kerze/LocStudio/.android-sdk`。
- 由于多个子任务并发使用同一 `app/build`，按 T01 经验使用 `/tmp/t03-build/init.gradle` 将 buildDirectory 重定向到 `/tmp/t03-build/<project>`（未写入仓库）。
- 聚焦测试：`./gradlew -I /tmp/t03-build/init.gradle --project-cache-dir /tmp/t03-build/.gradle :app:testDebugUnitTest --tests "com.smartisan.music.ui.songs.SongSortTest" --console=plain` → **BUILD SUCCESSFUL**；`:app:compileDebugKotlin` 通过。
- 全量 JVM 单测：`./gradlew -I /tmp/t03-build/init.gradle --project-cache-dir /tmp/t03-build/.gradle :app:testDebugUnitTest --console=plain` → **BUILD SUCCESSFUL**（26 tasks，testDebugUnitTest 通过）。
- `git diff --check` → 无输出（无空白错误）。

## 风险

- 方向切换依赖 DataStore Flow 异步回写，点击后 UI 在下一次 emit 更新；无本地乐观状态，但不会丢失写入。
- 无新增字符串资源（受 owned_paths 限制），英文界面下该控件文案仍为中文。
- 并发子任务仍在修改其他文件；本任务验证时全量单测与编译通过，但后续他人改动可能另行影响构建。

- **提交哈希**：无（未提交）
