# T04 审计发现：云音乐/网易云连接与最近内容数据源

- 任务：`state.json` T04（锚点 A2/A3，researcher）
- 审计时间：2026-12-19 18:18–18:25（Asia/Shanghai）
- 审计对象：`/home/kerze/SmartisanMusic` 当前 checkout 的 `app/src/{main,test,androidTest}`、`app/build.gradle.kts`、`gradle/libs.versions.toml`、`app/src/main/AndroidManifest.xml`、`README.md`、`README_EN.md`、`docs/`、`.harness/prd/cloud-music-neutral-home.md`
- 写入边界：只读源码；只写 `.harness/runs/run-20261219-cloud-neutral-v1/T04/`；未提交

## 0. 结论摘要

| 锚点 | 现在能否实现 | 结论 |
|---|---|---|
| A2 云音乐中性首页 | **不能（blocked）** | 工程中不存在任何网易云/云音乐连接、账号/连接状态、云内容页面入口、搜索后端或每日推荐数据；接入真实网易云需要新增网络能力，已被本次非目标禁止。 |
| A3 最近内容统一模型 | **不能按 PRD 范围实现（blocked）** | 仅有本地数据碎片：播放统计表写入 `updatedAt` 但读取路径丢弃；歌单只有内容修改时间；专辑无持久化；打开详情事件不落盘；没有云内容模型。可在用户另行授权"纯本地降级范围"后实现本地子集。 |

**不得**用假连接、空推荐页或云端样式页面替代云音乐能力（`brief.v1.md:4`、`subagent.md:24`、`structure.md:38`）。

## 1. 检索范围与方法

1. `grep -rn -E 'CloudMusic|NetEase|Netease|netease|网易云|云音乐' app/src` → **0 命中**（源码无实现）。
2. `grep -rn -i -E 'cloudmusic|netease|cloud|网易|云音乐' app/src tools docs README.md README_EN.md gradle build.gradle.kts settings.gradle.kts` → 生产代码/配置/资源 **0 命中**；仅 `NavigationSettingsTest.kt:23` 的测试方法名含 `CloudNeutral`（T01 并行改动，非功能实现），其余只在 PRD/结构文档中出现。
3. 中文关键词 `最近|添加时间|登录|账号|网络|离线|连接|云端|在线`（`app/src/main/java`、`app/src/main/res/values`、Manifest）→ 仅 `music_strings.xml:7`（添加时间）与 `strings.xml:103`（最近添加）；无登录/账号/网络/连接类文案与代码。
4. 网络/账号关键词（`INTERNET|ConnectivityManager|NetworkCapabilities|Retrofit|OkHttp|HttpURLConnection|Socket|WebView|login|account|auth|token|cookie`）→ 无真实网络实现；`account` 仅命中装饰资源 `R.drawable.account_background`（如 `ui/playlist/PlaylistRootPage.kt:68`、`ui/more/SmartisanMoreRootPage.kt:114`、`ui/settings/SettingsPages.kt:318`、`ui/search/GlobalSearchScreen.kt:313` 等），`token` 仅命中歌词解析局部变量（`playback/LyricsTextParser.kt`），均非账号状态。
5. `recommend|daily|推荐`（`app/src`、tests、README、docs）→ 仅资源名复用，见 §2。
6. 测试：`grep -rn -i 'cloud' app/src/test app/src/androidTest` → 仅 `NavigationSettingsTest.kt:23`；`grep -rn 'PlaybackStats' app/src/test app/src/androidTest` → **0 命中**。
7. 目录核对：`ls app/src/main/java/com/smartisan/music/ui` = `album artist artwork components folder genre library loved more navigation playback playlist search settings shell songs theme`；`ls app/src/main/java/com/smartisan/music/data` = `favorite genre library playback playlist search settings`。无 `cloud`/`netease` 包，无专辑/最近内容数据包。

> 说明：审计期间 T01 正在修改 `ui/navigation/NavigationLayout.kt`、`NavigationSettingsTest.kt`，T03 正在修改 `ui/songs/SongSort.kt`、`SongsPage.kt`、`data/settings/LibraryDisplaySettingsStore.kt`。上述云能力结论只依赖未被这些任务修改的文件；引用这些文件的个别行号注明为审计时行号。T04 未改任何 `app/` 文件。

## 2. 云音乐 / 网易云实现与入口：无

- 目的地枚举 `ui/navigation/MusicDestination.kt:14-62` 只有 7 个内容目的地 + `More`：`Playlist`（文案"播放列表"，`res/values/strings.xml:12`）、`Artist`、`Album`、`Songs`、`Genre`、`LovedSongs`、`Folder`、`More`。没有云音乐/网易云 route，也没有对应的 label/icon。
- 主壳 `ui/shell/MusicAppShell.kt:196` 默认目的地是 `MusicDestination.Playlist`（本地播放列表），`MusicTabContent.kt:155-165` 对应 `PlaylistPage`（Room 本地歌单）；`More` 页为本地设置/资料库入口。没有云音乐页面 composable。
- `ui/`、`data/` 包清单（§1.7）中无云音乐/网易云页面、仓库、缓存、API 或数据库。
- 无云端文案：`res/values/strings.xml` 对 `cloud|netease|online|login|account|recommend` 零命中；`tab_play_list` 只是"播放列表"。
- "每日推荐"仅剩旧视觉资源名复用，不是推荐功能：
  - `res/values/smartisan_tokens.xml:3` 定义 `daily_recommend_cover_width = 50.0dp`；
  - `ui/shell/playback/PlaybackBar.kt:123` 把该 dimen 用作底部播放条封面尺寸；
  - `ui/search/GlobalSearchScreen.kt:721` 使用 `R.drawable.home_recommend_title_noline_bg` 作为标题背景。
- 文档已确认缺失，且 PRD 的"已有网易云能力"假设不成立：`structure.md:38`（"当前 main 未发现网易云/NetEase/云音乐实现"）、`structure.md:45`；`brief.v1.md:4`；PRD 自身在 `.harness/prd/cloud-music-neutral-home.md:14,129` 标记为"待核实"。
- 结论：A2 的"网易云搜索入口 / 账号连接状态 / 继续播放 / 每日推荐 / 最近歌单专辑"五类区块均无数据源与既有实现可复用。

## 3. 网络能力、连接状态与账号状态：无

- `app/src/main/AndroidManifest.xml:5-18` 的权限块包含：`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_MEDIA_PLAYBACK`、`MODIFY_AUDIO_SETTINGS`、`VIBRATE`、`READ_MEDIA_AUDIO`、`READ_EXTERNAL_STORAGE`（`maxSdkVersion=32`）、`WRITE_EXTERNAL_STORAGE`（`maxSdkVersion=28`）；其中 `ACCESS_NETWORK_STATE` 被 `tools:node="remove"` 显式移除（`AndroidManifest.xml:7-9`）。**没有 `INTERNET` 权限**。
- README 明确声明：`README.md:59`（"应用的最终 Manifest 不包含 `INTERNET` 权限，运行时不依赖网络……"）、`README_EN.md:59`、`README_EN.md:22`（无内置内容目录、账号体系或媒体分发服务）。
- 依赖无网络客户端：`app/build.gradle.kts:54-88` 只含 Compose、Media3、DataStore、Room、AndroidX 等；`gradle/libs.versions.toml:1-49` 无 okhttp/retrofit/ktor 等条目。
- 启动链路无账号/网络回调：`MainActivity.kt:90-112` 的 `consumeLaunchIntent` 只处理"打开播放页"与外部音频 `ACTION_VIEW`；`AndroidManifest.xml:42-51` 只声明音频 MIME 的 VIEW intent-filter；无登录/授权 deeplink。
- 设置与持久化无账号/连接状态源：`data/settings/` 只有 `ArtistSettingsStore`、`LibraryDisplaySettingsStore`、`NavigationSettingsStore`、`PlaybackSettingsStore`、`ThemeSettingsStore`，没有账号/网络/云连接 DataStore。
- 因此"顶部账号/连接状态、离线提示、刷新"（PRD A2）既无状态可展示，也无刷新动作可调用。

## 4. 播放统计、歌单、专辑与最近内容数据：本地碎片存在，无统一模型

| 数据面 | 现状 | 证据（路径:行） |
|---|---|---|
| 播放统计表 | Room 表 `playback_stats(mediaId, playCount, score, updatedAt)` 有 `updatedAt`；但所有读取查询只 SELECT `mediaId, playCount, score`，`PlaybackStatsRecord` 也只有 `playCount/score`，`updatedAt` 读不出来。 | `data/playback/PlaybackStatsDatabase.kt:16-22`（实体）、`33-37`（读 SQL）、`45-63`（写 SQL）；`data/playback/PlaybackStatsRepository.kt:6-9`（记录类型）、`113-119`（映射） |
| `updatedAt` 语义 | 在 `incrementPlayCount` 和 `setScore` 两个路径都会写，是"计数/评分最后写入时间"的混合语义，不是独立的 `lastPlayedAt`。 | `data/playback/PlaybackStatsDatabase.kt:45-63`；`PlaybackStatsRepository.kt:37-60, 63-89` |
| 写入时机 | 播放计数只在"累计播放达到阈值"后自增（阈值 30s 或时长一半，下限 1s），不是"开始播放"即写；若以 `updatedAt` 当最近播放时间，会漏掉未达阈值的播放。 | `playback/PlaybackPlayCountTracker.kt:113-121, 134-146` |
| MediaItem 附加数据 | 注入 `playCount`、`rating`、`dateAdded`、`generationAdded`、`albumId` 等，**没有** `lastPlayedAt` / `lastOpenedAt`。 | `playback/LocalAudioLibrary.kt:503-524` |
| 歌曲排序维度 | `sortedForSongSort` 0–3：Name / Score / PlayCount / AddedTime；`SongSortDisplayMode` 含 `Name, Score, PlayCount, AddedTime`。没有"最近播放"或"最近打开"排序。（`SongSort.kt` 正被 T03 修改，行号为审计时值。） | `ui/songs/SongSort.kt:39-87, 90-95`（审计时） |
| 用户歌单 | Room `user_playlists(playlistId, name, createdAt, updatedAt)` + `user_playlist_entries(mediaId, sortOrder, addedAt)`。`updatedAt` 只在重命名、增删、重排等内容修改时 touch；没有 `lastOpenedAt`；列表按 `createdAt ASC` 排序，不是按最近打开。 | `data/playlist/PlaylistDatabase.kt:20-26, 44-49, 72-81`；`data/playlist/PlaylistRepository.kt:114-118, 145-157, 215-219, 239-244` |
| 专辑 | 专辑摘要完全在内存中由 `MediaItem` 的 `MediaMetadata`/`ALBUM_ID` extra 分组生成（`AlbumModels.kt`），`data/` 下没有专辑表或 last-opened 持久化。 | `ui/album/AlbumModels.kt:15-25, 27-76`；§1.7 的 `data/` 清单 |
| 搜索历史 | DataStore `search_history` 只存去重后的最近 10 条**查询词**，不是内容最近使用记录。 | `data/search/SearchHistoryStore.kt:14-18, 24-36, 54-65` |
| 播放会话 | DataStore `playback_session_state` 存队列、当前项/索引、位置、循环/随机；只能支撑"继续当前队列/上次播放位置"，不是"最近听过/最近打开"列表。 | `playback/PlaybackSessionStateStore.kt:25-35, 44-60, 64-75` |
| 打开详情事件 | 打开歌单只把 `target` 设为 `PlaylistTarget`（UI 瞬态），打开专辑只设置 `selectedAlbumId`/`selectedAlbumTitle`（shell 瞬态）；没有持久化写入点。 | `ui/playlist/PlaylistPage.kt:120, 308-316`；`ui/shell/MusicAppShell.kt:848-851` |
| "最近"文案/UI | 资源中只有收藏排序用 `sort_by_saved_time`（"最近添加"，`strings.xml:103`）和歌曲排序 `sort_by_song_update_time`（"添加时间"，`music_strings.xml:7`）；没有"最近听过/最近打开"文案或页面。 | `res/values/strings.xml:103`；`res/values/music_strings.xml:4-7` |

## 5. 相关测试现状

- **无**云/网易云/网络测试；`app/src/test` 与 `app/src/androidTest` 对 `cloud` 仅命中 `NavigationSettingsTest.kt:23`（T01 新测试名），对 `PlaybackStats` **0 命中**。
- 与 A2/A3 可复用基础相关的现有测试：
  - `data/settings/NavigationSettingsTest.kt`：导航布局/持久化（T01 并行修改中，属于 A1，不覆盖云内容）；
  - `data/playlist/PlaylistModelsTest.kt:11-34, 48-82`：歌单命名、条目删除压缩与重排辅助函数；不覆盖 repository 时间戳或排序；
  - `ui/search/SearchHistoryStoreTest.kt:12-46`：查询历史去重/编解码；
  - `playback/PlaybackSessionStateCoordinatorTest.kt:19-83`：队列/当前项恢复与旧格式兼容；
  - `playback/LocalAudioLibraryTest.kt`：资料库索引/元数据（未覆盖 `lastPlayedAt`，因为不存在）。
- 缺少 `PlaybackStatsRepository` / `PlaylistRepository` 的持久化与排序测试，A3 若实施必须新增单测与 Room 迁移验证。

## 6. A2/A3 可实施性判断

### A2（不可实现，blocked）
- 缺失项：NetEase 数据层、账号/连接状态、云搜索、推荐（含每日推荐）、黑胶/封面缓存、云内容稳定 ID 与页面入口，以及最基础的网络权限与 HTTP 依赖。
- 补齐这些属于"新增网易云网络能力"，与本次 `brief.v1.md:4` 非目标、`subagent.md:24` 禁区冲突；PRD clarify#1（`.harness/prd/cloud-music-neutral-home.md:34`）也明确"使用项目现有的网易云音乐连接能力，不是纯本地 mock"。
- 因此本 run 内只能记录阻塞、不能实现 A2；任何"看起来像云音乐"的页面都会伪造能力。

### A3（按 PRD 不可实现，blocked；本地子集可在重新授权后实现）
- 按 PRD A3（PRD §5 A3，`:62-72`）要求统一"最近使用"模型，至少含内容类型、稳定 ID、标题、封面、最近打开/播放时间与来源，并处理"推荐内容由网易云接口顺序决定"。当前：
  - 无云内容模型与云推荐数据；
  - `updatedAt` 未暴露且语义混合（§4）；
  - 歌单/专辑无 `lastOpenedAt` 持久化，打开事件只在 UI 瞬态；
  - 若"开始播放即写入"需要新增播放开始钩子，而现有计数是达阈值才写。
- 可行的降级子集：把 `updatedAt` 语义拆分或新增 `lastPlayedAt` 列（Room 迁移）、记录本地歌单/专辑详情成功打开事件、提供统一的本地 recent repository/view-model 与排序测试。该子集**不涉及**云数据、网络权限或假推荐，但属于范围调整，需 lead/用户确认后才应立实现任务（本任务明确要求不新增代码）。

## 7. 下一步（不超过 3 步）

1. **范围决策（lead/用户）**：确认 A2/A3 按当前证据记为阻塞并保持本轮非目标；若希望本轮有可见「中性首页/最近使用」体验，明确批准"纯本地降级"范围（例如本地最近播放/最近打开，云首页位以明确标识的本地/探索入口呈现，不冒充网易云），或决定另开专门任务评估 NetEase 接入。
2. **若批准本地降级 A3**：另立实现任务（写范围须包含 `data/playback/`、`data/playlist/` 与新 recent 存储包/测试）：
   - 在 `PlaybackStatsDatabase` 增加/区分 `lastPlayedAt`（含 Room 迁移），并在读取 DAO 与 `PlaybackStatsRecord` 暴露；
   - 新增本地最近打开记录（内容类型、稳定 ID、标题、封面、来源、`lastOpenedAt`），在歌单详情成功打开（`PlaylistPage.kt:308-316`）与专辑详情打开（`MusicAppShell.kt:848-851`）以及开始播放时写入；
   - 统一读取/排序（播放时间倒序、打开时间倒序）与空态，补排序/迁移/不因滑动写入的单测。
3. **若用户确认需要真实网易云**：先立独立设计/实施任务，设计会话/登录态、API client、缓存与离线态、错误状态，以及 Manifest 增加 `INTERNET`、移除 `ACCESS_NETWORK_STATE` 的 `tools:node="remove"` 和依赖变更；明确账号/版权/接口范围后再让 A2 消费。该步是新增网络能力，需用户明确授权，不在本 run 执行。

---
审计未运行 Gradle 构建/测试（本任务为只读调研，未改源码）。上述结论均来自当前 checkout 的文件内容与 2026-12-19 审计时的 grep 结果。
