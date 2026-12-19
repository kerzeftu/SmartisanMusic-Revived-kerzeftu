# T06 / A6 只读集成审计（findings）

- 审计时间：2026-12-19 18:47–18:57 CST（并行任务快照：18:53:22 CST）
- 仓库：`/home/kerze/SmartisanMusic`，基线 HEAD `12764b0`（上一提交 `50659ed`）
- APK：`/home/kerze/.dsh/attachments/v1/files/31/31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b/音乐..apk`
- APK 元数据：包名 `app.smartisanmusic.revived`，versionCode 6，versionName 0.4.0，compileSdk 37，minSdk 27，targetSdk 37；revision `74fc5da002056b05472de63d8db42153bd3bd890`
- APK 签名：本地未找到仓库的同签名发布配置；APK 证书 CN=`Mangi`，SHA-256=`7642b95e2ca8de291c0e49072b9da1d78febb21291861e322c640455c18613d1`（`apk/apksigner-certs.txt`）
- 范围：只读审计仓库与 APK；只写本目录 `T06/`。未改 `app/**`、`structure.md`、`subagent.md`、`state.json`。
- 限制：为避免写入 `T06/` 之外的构建产物，T06 **没有执行 Gradle/测试**。测试基线来自并行任务开始前已有的 `app/build/test-results/testDebugUnitTest`（18:26:39 CST）；下文测试失败判断是静态推演，不是本次实测。
- 路径约定：除特别注明外，仓库文件路径相对仓库根，T06 证据路径相对本目录。

## 0. 结论摘要

**无 Room 结构迁移。** APK 与仓库的 4 个 Room DB 版本、实体 identity hash、`playback_stats` v1→v2 migration 完全一致；网易云在 APK 中没有 Room 存储。网易云新增的是两个 DataStore 文件（`netease_preferences`、`netease_xeapi_keys`），无 schema 版本，必须保持精确的 store 名与 key 名，才可能无损继承 APK 数据。已有 DataStore/Room 不得改名、降级或重建。

**最高优先级的合并缺口不是数据迁移，而是所有权和编译接线：**

1. **资源无所有者**：`app/src/main/res/**` 不在任何任务 owned_paths；T04 在途代码已用 `R.string.app_name` 和 `R.drawable.tabbar_album_selector` 占位云音乐 tab。APK 有 `tab_cloud_music`、`tabbar_cloud_music*`、`morepage_cloud_music*` 等资源，合并前必须补入并去掉占位。
2. **既有导航测试无任务可改**：`app/src/test/java/com/smartisan/music/data/settings/NavigationSettingsTest.kt` 不在 T04 owned_paths。按当前 T04 在途改动静态推演，19 个测试中约 8 个会失败（见 §4），其中“缺省首个底栏项”的断言与 PRD 新默认底栏无法同时成立。合并前必须有人更新该测试。
3. **并行任务的 API 依赖没有 depends_on**：T03 依赖 T02 的 HTTP/加密/偏好类，T04 又依赖 T02/T03 的仓储与模型；四任务均以空 `depends_on` 并行派发。T04“UI Kotlin 编译”只在被依赖类已存在时成立，需防临时假数据/重复模型被当作最终实现。
4. **T03→T05 的媒体元数据契约是字符串**：`NeteaseMediaMapper` 必须写入 APK 已证实的 `com.smartisan.music.extra.NETEASE_SONG_ID`（或 `netease:<id>` mediaId）。否则 T05 的分享/歌词识别会退化为普通本地歌曲。
5. **未分配但 APK 确有实现的接线**：APK 的音频缓存接在 `playback/PlaybackService` 的 Media3 `SimpleCache` + `exoplayer_internal.db` 上；当前仓库无相应代码，且 `PlaybackService.kt` 不属于任何任务。
6. **升级验证受签名限制**：仓库无 release signing 配置；同包名不等于能覆盖安装原 APK。用受信任同签名包验证真实升级与 DataStore 继承，或改用数据文件级单测/恢复测试并记录限制。
7. **APK 行为仅有静态证据**：T06 无设备/模拟器可用；二维码登录、真实接口、Cookie 刷新、播放 URL 等运行态必须在合并验证中标记“未实测/需设备测试”，不得把静态对照写成实测通过。

## 1. 网络权限、请求依赖与接口证据

### 1.1 Manifest

| 项目 | APK | 仓库当前 | 合并要求 |
|---|---|---|---|
| `INTERNET` | 有（`AndroidManifest.xmltree.txt:14`） | 无 | T02 在 `app/src/main/AndroidManifest.xml` 添加 `<uses-permission android:name="android.permission.INTERNET" />` |
| `ACCESS_NETWORK_STATE` | 有（`:16`） | 被 `tools:node="remove"` 移除（`app/src/main/AndroidManifest.xml:7-9`；合并清单也无） | 删除 `tools:node="remove"`，保留权限；APK 的网络状态检查使用它 |
| `WAKE_LOCK` | 有（`:34`） | 未在主 manifest 声明，但 merged debug manifest 有 Media3 合并进来的 `WAKE_LOCK` | 无需手写；合并后必须复核 merged manifest 仍保留 |
| 明文/networkSecurityConfig | 无 `usesCleartextTraffic`，无 `networkSecurityConfig` | 无 | 保持默认（target≥28 默认禁明文）；确认所有图片/音频/接口 URL 用 HTTPS。若 APK 返回 `http://` CDN 地址，需有证据再处理，不得直接全局开启 cleartext |
| 组件 | 无网易云专用 Activity/Service/Provider | 无 | 无需新增组件；登录扫码页继续放在现有 Compose 单 Activity；APK 另有 WebView 登录页，PRD 验收以二维码/Cookie 为主，WebView 仅作为需记录的差异 |

验证：合并后 `grep` `app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml`，确认同时有 `INTERNET`、`ACCESS_NETWORK_STATE`、`WAKE_LOCK`，且无网安配置降级。

### 1.2 依赖

APK 证据（`META-INF/*.version` 与 dex 字符串）与仓库 `app/build.gradle.kts` / `gradle/libs.versions.toml` 对照：

| 能力 | APK 基线 | 仓库当前 | 审计意见 |
|---|---|---|---|
| HTTP | OkHttp 5.5.1 | 无 | T02 需要网络客户端；若按 APK 用 OkHttp，需在 `app/build.gradle.kts` 加依赖。T02 不拥有 `gradle/libs.versions.toml`，要么直接写坐标，要么申请扩权 |
| 加密 | BouncyCastle 1.86 | 无 | 仅在 APK 证据要求时引入；不能省略后伪造“登录成功” |
| 二维码 | ZXing 字符串（含 `qrcode.decoder.ErrorCorrectionLevel`） | 无 | 若 T04 用 ZXing 生成二维码，构建文件由 T02 拥有；T04 自己不能改 `app/build.gradle.kts`，需提前约定或手写矩阵 |
| DataStore | preferences 1.3.0 | 1.2.1 | 新代码须能在 1.2.1 编译；若用 1.3.0 专有 API 需升级 catalog（未分配） |
| Room | 2.8.5 | 2.8.4 | 无 schema 改动，无需升级 |
| 图片 | 无 Coil/Glide/Retrofit/Gson/kotlinx-serialization | 无 | T03/T04 不要自行引入未获准依赖；APK 使用自定义 Bitmap/OkHttp | 
| 单测 | — | JUnit 4 + org.json | T02 可为自己加 MockWebServer 等测试依赖；T03/T04/T05 不能改构建文件，需要的共享测试依赖必须提前让 T02 加或改用现有依赖 |

### 1.3 APK 已证实的网易云主机与接口（不可猜字段）

- 主机：`music.163.com`、`interface.music.163.com`、`interface3.music.163.com`；路径前缀 `/weapi/`、`/eapi/`、`/xeapi/`、`/api/`。
- 登录：`/weapi/login/qrcode/unikey`、`/weapi/login/qrcode/client/login`、`/weapi/login/token/refresh`、登录页 `https://music.163.com/login?codekey=` 与 `https://music.163.com/m/login`（`dex-strings.txt:70558-70559` 等）。
- 首页/推荐：`/api/v2/banner/get`、`/eapi/personalized/playlist`、`/weapi/personalized/newsong`、`/weapi/v1/radio/get`、`/eapi/v3/discovery/recommend/songs`、`/eapi/hotsearchlist/get`。
- 搜索/账号/歌单：`/eapi/cloudsearch/pc`、`/eapi/nuser/account/get`、`/eapi/user/playlist`、`/eapi/v6/playlist/detail`、`/eapi/playlist/manipulate/tracks`、`/weapi/v1/cloud/get`、`/eapi/song/like`、`/eapi/song/like/get`。
- 歌曲/歌词/播放：`/eapi/v3/song/detail`、`/eapi/song/lyric/v1`、`/eapi/song/enhance/player/url/v1`。
- 其他 APK 已存在但不在主验收链路：评论（`/eapi/v1/resource/comments/` 等）、歌手/专辑详情、动态、云盘；若 T03 未实现应记录为范围外/blocked，不能伪造。
- 风控/安全：`https://interface.music.163.com/api/gorilla/anti/crawler/security/key/get`。
- 关键 Cookie：`MUSIC_U=([^;]+)`、`__csrf=([^;]+)`；请求头含 `x-aeapi`；APK 有固定 UA 字符串 `NeteaseMusic/9.5.61.260802021928(9005061);Dalvik/2.1.0 (Linux; U; Android 12; HBN-AL00 Build/cd737a2.0)` 等。

## 2. DataStore 迁移清单

### 2.1 APK 的网易云 DataStore（新增，无版本迁移）

| Store 名（必须精确一致） | APK key | 仓库现状 |
|---|---|---|
| `netease_preferences` | `cookies`, `user_id`, `nickname`, `avatar_url`, `background_url`, `signature`, `vip_type`, `audio_quality`, `use_real_ip`, `custom_real_ip`, `local_song_matches_json` | 无 |
| `netease_xeapi_keys` | `version`, `public_key`, `sk` | 无 |

依据：`apk/dex-strings.txt` 中的 store 名（97989-97990）、键名（如 `custom_real_ip` 94017、`local_song_matches_json` 97561）及 APK 偏好 Snapshot 字段。T02 的 `NeteasePreferencesStore.kt` 必须使用这些 store 名与 key 名；这是与原 APK 数据文件兼容的唯一依据。Preferences DataStore 无 schema 版本，无法“自动迁移”，只能靠 names/keys 对齐和容错读取。

### 2.2 仓库既有 DataStore（禁止改名/破坏）

| Store 名 | 当前 key |
|---|---|
| `library_exclusions` | `hidden_media_ids`, `hidden_directory_keys` |
| `search_history` | `entries` |
| `artist_settings` | `artist_separators` |
| `library_display_settings` | `album_view_mode`, `artist_album_view_mode`, `added_time_sort_order` |
| `navigation_settings` | `ordered_routes_v2`, `bottom_count_v2`, `hidden_tabs`, `last_destination`, `last_presented_from_more` |
| `playback_settings` | `scratch_enabled`, `hide_player_axis_enabled`, `popcorn_sound_enabled`, `audio_fx_enabled`, `audio_fx_preset`, `audio_fx_custom_gain_db_points`, `lyrics_font_size`, `lyrics_line_spacing` |
| `playback_session_state` | `media_ids`, `queue_items`, `current_media_id`, `current_index`, `position_ms`, `repeat_mode`, `shuffle_mode_enabled` |

另有 SharedPreferences `theme_settings`（`theme_mode`），不是 DataStore。

- APK 缺少仓库已有的 `lyrics_font_size`、`lyrics_line_spacing`、`added_time_sort_order` 等 key；不得用 APK 版本覆盖/回退现有 store 实现。APK 对应版本更旧（versionName 0.4.0 但设置少于此分支工作树），恢复网易云时应只新增网易云 store。
- 同一 DataStore 文件全进程只能有一个实例。T02 创建 `netease_preferences` 后，T03/T04 只能通过 T02 的 Store 访问，不得各自 `preferencesDataStore("netease_preferences")`，否则运行时抛 “multiple DataStores active for the same file”。
- 登出/刷新语义：登出必须只清理登录态相关 key，不误删 `local_song_matches_json`、既有本地库设置或 play session；刷新失败不得把旧 cookie 写成已登录，见 PRD“网络请求失败不伪造成功状态”。
- 覆盖安装兼容性：APK 包名相同，但仓库无 release signing；debug APK 与原 APK 签名不同，不能直接 upgrade。真实升级路径需同签名包或外部数据恢复；迁移验证可用 DataStore Preferences 文件级/序列化单测替代，并在验收记录中注明。

### 2.3 DataStore 验证项

- [ ] 新装进入云音乐未登录；二维码成功后 `cookies` 写入并可冷启动恢复。
- [ ] `user_id`/`nickname`/头像/签名与各偏好字段与 APK key 一致，无第二套 key 名。
- [ ] token 刷新成功更新 cookie；刷新失败保留可重试状态且不伪造登录。
- [ ] 退出后 `cookies` 与用户信息清空，既有设置和 `netease_xeapi_keys` 行为按 APK 证据处理。
- [ ] 读取缺失/损坏文件不崩溃；不得以 clear/destructive 方式静默销毁数据。
- [ ] APK 升级用户（同签名）能沿用 `netease_preferences` 会话；若无法同签名实测，明确记为未验证限制。

## 3. Room 迁移清单

| DB | 仓库版本 | identity hash（APK 与仓库一致） | Migration |
|---|---|---|---|
| `favorite_songs.db` | 1 | `7272cb79280aa93f45356247135522a6` | 无 |
| `library_index.db` | 1 | `ea9aafa846e4d2d788265644e6a31350` | 无 |
| `playback_stats.db` | 2 | `16e98666c4ddbe16c92c828813df6bef` | `Migration1To2`: `ALTER TABLE playback_stats ADD COLUMN score INTEGER NOT NULL DEFAULT 0` |
| `user_playlists.db` | 1 | `640cb79978c9d259bec73e15ae65bdcf` | 无 |

- APK 的 room_master_table identity hash 字符串与仓库 KSP 生成结果完全同集合（`apk/dex-strings.txt:75492-75495`），APK 也包含上述 migration SQL（`:71709`）。
- APK 没有网易云 Room 数据库；T03 的缓存必须走文件缓存，不新增 Room DB、不改已有 Entity/DAO/DB version、不加 destructive fallback。现有 `Migration1To2` 保持注册。
- Media3 的 `exoplayer_internal.db` 是 SimpleCache 索引，不是 Room；恢复音频缓存时才涉及（见 §6 C6）。
- 合并验收：KSP 重新生成后比对 4 个 identity hash 与上表一致；构建产物 `app/build/generated/ksp/debug/...` 中无新增 Room DB impl。

## 4. 构建与测试清单

### 4.1 现有基线（并行任务开始前，非 T06 执行）

- `app/build/test-results/testDebugUnitTest`：40 suites / 192 tests / 0 failures / 0 errors / 0 skipped，时间戳 2026-12-19 18:26:39 CST。
- `NavigationSettingsTest` 19 tests；`app/build/outputs/apk/debug` 无 APK 产物。
- 工具链：`ANDROID_HOME=/home/kerze/LocStudio/.android-sdk`、`JAVA_HOME=/home/kerze/work/.chuimeng-tools/jdk21`、仓库根 Gradle wrapper。
- 命令（合并验证时执行；T06 未执行）：
  - `./gradlew :app:testDebugUnitTest`
  - `./gradlew :app:assembleDebug`
  - `git diff --check`
  - 校验提交身份 `kerzeftu <345727030+kerzeftu@users.noreply.github.com>`

### 4.2 当前 T04 在途改动对既有测试的静态影响（快照 18:53）

T04 的 `MusicDestination.kt` 新增 `CloudMusic`，`NavigationLayout.kt` 将默认顺序改为 `[CloudMusic, Songs, Playlist, Artist, Album, Genre, LovedSongs, Folder]`，默认底栏为 `[CloudMusic, Songs, More]`，并对非空 `hidden_tabs` 保留旧 `[Playlist, Songs]` 底栏。按这些改动推演，以下 8 个既有测试预计失败（**未运行**）：

- `defaultLayoutMatchesThreeItemCloudNeutralBottomBar`（`:23`）：期望底栏 `[Playlist, Songs, More]`，实际 `[CloudMusic, Songs, More]`；overflow 多出 `Playlist`。
- `swapAcrossBoundaryKeepsZoneSizes`（`:48`）：`Playlist` 已在 overflow，`swap(Playlist, Artist)` 后底栏首项仍是 `CloudMusic`。
- `swappingWithinZoneChangesOnlyOrder`（`:62`）：`Playlist`/`Songs` 不再同区；实际底栏 `[CloudMusic, Playlist, More]`。
- `moveNeverCrossesBottomOverflowBoundary`（`:115`）：`Artist` 从 overflow 起点后移，`move(Artist, -1)` 会改变布局。
- `accessibilityMoveReordersWithinEachZone`（`:126`）：同区排序断言依赖旧顺序，预计失败。
- `emptyPreferencesUseThreeItemDefault`（`:234`）：期望旧默认底栏 `[Playlist, Songs, More]`。
- `legacyVersionTwoLayoutKeepsPersistedOrderAndCount`（`:249`）：归一化会追加缺失的 `CloudMusic` 到 overflow，overflow 断言多一项。
- `missingRememberedDestinationUsesFirstBottomDestination`（`:312`）：期望首项 `Playlist`，实际 `CloudMusic`；该断言与 PRD 新默认底栏不可同时为真，必须改测试。

该测试文件属于 `app/src/test/java/com/smartisan/music/data/settings/`，**不在 T04 owned_paths**。合并前需由 T04 申请人更新测试，或在集成阶段更新并单独验收；测试文件更新不能由 T06 执行（只读审计）。

### 4.3 合并验证矩阵

| 范围 | 必须验证 |
|---|---|
| 网络/权限 | merged manifest 有 INTERNET + ACCESS_NETWORK_STATE + WAKE_LOCK；所有接口 URL 为 HTTPS |
| 认证 | QR unikey/轮询/成功/过期/取消；cookie 冷启动恢复；refresh 成功/失败；logout；网络错误不伪造成功 |
| 数据 | T03 模型解析覆盖推荐/搜索/歌单/歌曲详情/歌词/播放 URL；无证据字段不得猜；Repository 错误向上传递 |
| MediaItem | `netease:<id>` mediaId、`com.smartisan.music.extra.NETEASE_SONG_ID`（Long）及 APK 其它 `NETEASE_*` extra；复用现有 Media3 队列，不建第二播放器/索引 |
| 缓存 | 若实现：`netease_artwork_cache`/`netease_lyrics_cache` 有失效与回退；`netease_audio_cache` 是否真正接入 `PlaybackService`（当前无所有者） |
| 导航 | 新装默认底栏 CloudMusic/Songs/More；基线 7 路由旧布局、APK 8 路由布局、`hidden_tabs`、`bottom_count_v2=5` 均不崩溃且目的地不丢失 |
| 首页/UI | 未登录可见登录入口；搜索、登录状态、自我内容、最近内容、每日推荐层级；无占位文案/图标；加载/错误/空态 |
| 歌词/分享/排序 | 云歌曲分享生成 `https://music.163.com/song?id=<id>`；无链接文本回退保留；歌词字号/行距持久化；AddedTime 正逆序且不改播放队列 |
| 工程 | `:app:testDebugUnitTest` 全绿、`:app:assembleDebug` 成功、`git diff --check`、KSP hash、提交身份 |

## 5. APK 行为对照清单

| 领域 | APK 证据 | 目标/当前状态（截至快照） | 合并时检查 |
|---|---|---|---|
| 应用身份 | 包名 `app.smartisanmusic.revived`，versionName 0.4.0，versionCode 6，targetSdk 37，APK 签名 Mangi | 仓库 versionName 0.3.0，versionCode 6，targetSdk 36，无 release signing | 同包名；若要覆盖 APK 需同签名；数据继承验证见 §2.2 |
| 导航/底栏 | `MusicDestination` 含 `CloudMusic(cloud_music)`；APK 默认顺序 `[Playlist, CloudMusic, Artist, Album, Songs, Genre, LovedSongs, Folder]`；bottomCount 2..5；旧 `ordered_routes_v2` 无 cloud 且首项 playlist 时插入 `cloud_music`（index 1） | T04 在途：默认 `[CloudMusic, Songs, Playlist, ...]`，bottomCount 2..4，旧布局缺失 cloud 时追加到 overflow 末尾；非空 hidden_tabs 保留旧底栏 | PRD 要求新默认 CloudMusic/Songs/More；需明确旧布局迁移策略、bottomCount=5 是降为 4 还是支持 5、以及 hidden/empty 分支；补测试 |
| 云音乐资源 | `string/tab_cloud_music`=云音乐；`drawable/tabbar_cloud_music(_down/_selector)`、`morepage_cloud_music_pressed/_selector`；`cloud_entry_artists`=榜单歌手、`cloud_entry_mine`=我的、`cloud_entry_playlists`=歌单广场、`cloud_entry_radio`=私人漫游、`cloud_entry_recommend`=每日推荐 | 仓库 `res` 无任何 cloud/netease 文案或图标；T04 当前用 `app_name` 与 `tabbar_album_selector` 占位 | 必须在合并前恢复/新增资源并移除占位 |
| 登录 | `weapi/login/qrcode/unikey`、`qrcode/client/login`、`token/refresh`、登录页；`MUSIC_U`/`__csrf`；WebView/CookieManager 也有登录页 | T02 尚无应用源码（仅调研产物） | PRD 主验收：二维码登录、Cookie 持久化、刷新/退出；APK 的 WebView 替代路径若不做，记录为差异 |
| 首页/入口 | 网易云 tab + 登录状态（“未登录”，账号标题“网易云音乐账号”）、搜索、我的/每日推荐/歌单广场/私人漫游/榜单歌手等入口；接口 `/api/v2/banner/get`、`personalized/playlist`、`personalized/newsong`、`radio/get`、`v3/discovery/recommend/songs` | `ui/cloud` 目录尚未创建 | PRD 要求中性首页层级：搜索/登录状态/自我内容/最近/每日推荐；每日推荐不得是唯一首屏；最近播放/最近打开可达 |
| 数据/仓储 | 播放/搜索/歌单/详情/歌词/评论等接口与模型；APK 模型如 NeteaseUserProfile、NeteaseHomeFeed、NeteaseTrack、NeteasePlaylistDetail、NeteaseSearchResults、NeteasePlaybackUrlInfo 等 | `data/netease` 尚未创建；T03 仅在调研 | 每个主流程至少一条可执行路径；没有证据的字段/接口标 blocked，不能伪造成功 |
| 缓存 | 文件缓存目录 `cacheDir/netease_artwork_cache`（MD5 URL + `.img`，UA、126.net/163.com 限定）、`netease_audio_cache`（PlaybackService + Media3 SimpleCache + `exoplayer_internal.db`）、`netease_lyrics_cache` | 仓库无任何上述字符串/SimpleCache 调用 | T03 缓存类是否被真实调用；音频缓存接线缺口见 §6 C6；不要为缓存新建 Room DB |
| Media3/播放 | APK extras：`com.smartisan.music.extra.NETEASE_SONG_ID`、`...NETEASE_ALBUM_ID`、`...NETEASE_ARTIST_ID`、`...NETEASE_COVER_URL`、`...NETEASE_FEE`、`...NETEASE_REASON`；mediaId 前缀 `netease:`；播放 URL 接口 `/eapi/song/enhance/player/url/v1` | T05 现有 `PlaybackCloudMetadata.kt` 只解析 `NETEASE_SONG_ID`/mediaId/uri；T03 mapper 未创建 | T03 mapper 必须输出相同 extra/mediaId；T04/T05 不得建第二 Media3 队列或媒体索引；云歌曲播放 URL 必须经现有 PlaybackService |
| 歌词/分享 | APK 歌词接口 `/eapi/song/lyric/v1`；分享为网易云歌曲页链接 | T05 在途：`PlaybackScreenUtils.playbackShareLink()` 已调用 `resolvePlaybackShareLinkForSong(songId = playbackNeteaseSongId())` | 验证云歌曲元数据确实进入歌词/分享；文本分享回退仍保留；歌词获取与 UI 展示的接线需集成验收 |
| 本地排序/设置 | APK 无 `added_time_sort_order`、`lyrics_font_size`、`lyrics_line_spacing`；仓库已有实现 | T05 在途仅文案/排序辅助调整，未发现改 store key | 保留既有 key 与行为；AddedTime 不改播放队列 |
| 本地匹配/评论 | APK 有 `local_song_matches_json` 与评论/动态接口 | 未在 PRD 核心验收流程中 | 如果未实现，明确列为范围外/blocked，不伪造；登出不得清掉无关 key |

## 6. 跨任务冲突与所有权缺口

| ID | 级别 | 冲突/缺口 | 证据 | 合并处理建议 |
|---|---|---|---|---|
| C1 | 高 | 云音乐资源无所有者；T04 只能占位 | T04 在途 `MusicDestination.kt` 用 `R.string.app_name`、`tabbar_album_selector`；仓库 `res` 无 cloud 资源；APK 有 5 个 drawable + tab 文案 | 合并前扩权给 T04 或由集成者补 `res`，移除占位，按 APK/Smartisan 风格验收 |
| C2 | 高 | 既有 `NavigationSettingsTest` 无任务可改，静态 8 个测试将失败 | `app/src/test/java/com/smartisan/music/data/settings/NavigationSettingsTest.kt:23,48,62,115,126,234,249,312` | 明确由 T04 或集成阶段更新测试；全量跑 `:app:testDebugUnitTest` 作为硬门槛 |
| C3 | 高 | T02→T03→T04 的跨任务 API/构造器契约未锁定，且无 depends_on | `state.json` T02-T05 `depends_on: []`；T04 `MusicAppShell` 需要实例化仓储/Store；T03 需要 T02 client | 合并时先编 T02+T03，再编 T04；检查无假数据/重复模型；要求 T04 通过真实接口编译，不以占位 stub 过验收 |
| C4 | 高 | T03 mapper 与 T05 的 extra 契约 | `PlaybackCloudMetadata.kt:8` `NeteaseSongIdExtraKey`；APK `dex-strings.txt:93694-93699` | T03 写 `com.smartisan.music.extra.NETEASE_SONG_ID`（Long）；mediaId 用 `netease:<id>`；用测试断言两端一致 |
| C5 | 高 | 构建依赖所有权：T02 只拥有 `app/build.gradle.kts`，不拥有 catalog；T04/T05 需要的测试/二维码/图片依赖无写入权 | `gradle/libs.versions.toml` 未分配给任何任务；T04 QR 可能需要 ZXing；T03/T04/T05 单测可能需要额外测试库 | 现在就锁定依赖清单，由 T02 统一加；或各任务只用现有 JUnit/org.json/手写实现；禁止合并时临时由无权限代理写文件 |
| C6 | 高 | APK 音频缓存在 `PlaybackService` 中接线，但该文件无所有者；T03 只有 `data/netease/cache/` | APK `PlaybackService` 引用 `netease_audio_cache`、`exoplayer_internal.db`；仓库 grep 无 SimpleCache；`owned_paths` 无 `app/src/main/java/com/smartisan/music/playback/` | 在合并验收明确：若缓存是 T03 验收项，则指定集成者接线并保持单一 PlaybackService；否则在 T03 结果中标注缓存未接线/范围外 |
| C7 | 中 | 导航旧布局迁移策略不一致：APK 插入 `cloud_music` 到首位 playlist 后，T04 追加到 overflow 末尾；bottomCount 上限 4 vs APK 5 | APK 导航布局字节码 vs T04 在途 `NavigationLayout.kt:134-184` | 以 PRD“旧导航偏好不被破坏”为准写清策略并补测试；至少保证 7 路由、8 路由、bottomCount=5、hidden_tabs 四类升级数据不丢项 |
| C8 | 中 | 真实 APK 升级/DataStore 继承无法用 debug 包验证 | APK 签名 Mangi；仓库无 release signing 配置；`app/build.gradle.kts` 无 signingConfig | 验收记录注明限制；如要求真实升级，需要同签名构建或数据文件级恢复验证；不得仅以同包名声称已验证 |
| C9 | 中 | 多处创建同一 DataStore 会导致运行时崩溃 | DataStore 单文件单实例约束；T02/T03/T04 都可能需要读网易云偏好 | 只允许 T02 的 Store 创建 DataStore；T03/T04 通过其 API 读取/监听 |
| C10 | 中 | 云歌词/播放 URL 的 UI 接线无单一所有者 | T03 拥有接口/Repository，T04 拥有云页面，T05 拥有播放页；AR 阶段只做静态检查 | 合并时验证：云端歌词不是仅显示“暂无歌词”；播放 URL 实际进入 MediaItem 播放；失败时显示错误而非假成功 |
| C11 | 低 | release minify/proguard 无所有者；BouncyCastle/ZXing 若被 R8 裁剪可能 release 崩溃 | `app/build.gradle.kts` release `isMinifyEnabled=true`；`app/proguard-rules.pro` 未分配 | Debug 验收必查；若本轮要求 release，则由集成者补 keep 规则并构建验证；否则列为已知风险 |
| C12 | 低 | T05 改设置/文案可能影响既有 store 测试，测试目录不在 T05 owned_paths | T05 owned_paths 只含 `app/src/test/java/.../ui/playback/`、`.../ui/songs/`；`data/settings` 测试未分配 | 当前快照 T05 未改 store 源文件；合并时跑全量测试，若改 store 需同步更新测试 |
| C13 | 提示 | 在途任务写入使 T06 的基线/测试数字只代表 18:26 快照 | 18:53 `git status` 有 T04/T05 修改；T02/T03 尚无 app 源码 | 最终验收需以合并后最新工作树重跑，不得引用本报告旧基线当作最终通过 |

## 7. 并行任务快照（2026-12-19 18:53:22 CST）

- T04 在途修改：`ui/navigation/MusicDestination.kt`（CloudMusic + 占位资源）、`ui/navigation/NavigationLayout.kt`（新默认顺序/底栏、legacy hidden tabs 分支）。
- T05 在途修改：`ui/playback/PlaybackPanels.kt`、`PlaybackScreenUtils.kt`、`ui/songs/SongSort.kt`、`SongsPage.kt`、`ui/songs/SongSortTest.kt`。现有 `PlaybackCloudMetadata.kt`、`PlaybackCopy.kt` 及其测试为工作树未跟踪文件（上一轮遗留），归属 T05 范围。
- T02/T03：仅调研目录有产物，尚无 `data/netease/**` 应用源码，`result.md` 未出现。
- 未见 T06 之外的 app 修改；T06 只写本目录。

## 8. 证据索引与核验方法

- APK 解包证据：`apk/AndroidManifest.xmltree.txt`、`apk/badging.txt`、`apk/permissions.txt`、`apk/dex-strings.txt`、`apk/resources.txt`、`apk/apksigner-certs.txt`、`apk/META-INF/*.version`。
- 关键行（T06 相对）：Manifest 权限 `apk/AndroidManifest.xmltree.txt:14,16,34`；APK 签名 `apk/apksigner-certs.txt`；Room hash `apk/dex-strings.txt:75492-75495`；migration SQL `:71709`；DataStore 名称 `:97989-97990`；extra key `:93694-93699`；云资源 `apk/resources.txt` 中 `tab_cloud_music` 条目 8554-8556 与 drawable 条目 2377-2380、2725-2730。
- 仓库基线证据：`app/src/main/AndroidManifest.xml:5-17`、`app/build.gradle.kts:9-36,55-81`、`gradle/libs.versions.toml:2-16`、`app/src/main/java/com/smartisan/music/ui/navigation/{MusicDestination,NavigationLayout}.kt`、`app/src/test/java/com/smartisan/music/data/settings/NavigationSettingsTest.kt`、`app/build/test-results/testDebugUnitTest/`。
- 任务/PRD：`.harness/runs/run-20261219-netease-recovery-v1/state.json`、`brief.v1.md`、`/home/kerze/SmartisanMusic/.harness/prd/netease-recovery-and-neutral-home.md`、`subagent.md`、`structure.md`。
- 工具：`aapt2 dump badging/resources/permissions`、`apkanalyzer`/`dexdump`（类名与 disassembly）、`apksigner verify --print-certs`、`grep`/Python 解析、KSP 生成 hash 对比。
- 未做：Gradle 编译/单测、真机/模拟器、真实网易云网络请求、同签名覆盖安装验证。
