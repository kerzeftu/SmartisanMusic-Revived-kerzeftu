# T07 APK 证据审计与逐项验收清单

- Run：`run-20261219-netease-complete-v1`；任务：T07（A7，researcher，只读）
- 审计基线：`HEAD 74d73db884acf77154ef5275218ed9d824fc235b`
- 审计时间：2026-12-19 22:37–22:45 CST（并行任务快照：基线 22:37；22:41 起在途任务已改 `strings.xml`、新增 `ui/cloud/login/` 等，见 §8）
- 证据来源：`.harness/runs/run-20261219-netease-recovery-v1/T03/dex_strings.txt`（102757 行，classes.dex 全部字符串）、`T03/dex_dump.txt`、`T03/model_dump/`、`T03/p_*.txt`、`T06/findings.md`、`T02/apk-auth-evidence.md`，以及上一轮对作者 APK 抓取的 manifest/资源/指纹；T07 内生成 `apk_strings.json`、`apk_strings_cn.txt`、`strings_diff.md`。
- 限制：本次会话无法直接打开附件 APK 原文件（权限/软链限制），端点、类名、JSON 字段均来自上述已抽取证据及 APK 资源 diff；未运行 Gradle/安装/联网，未写 `app/src/main`。编译、单测、release 结果由 T01–T06 与主代理 MERGE 复核。

## 0. APK 身份与基线指纹

| 项 | 值 |
|---|---|
| APK | `音乐..apk`（sha256 `31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b`，8,308,699 bytes） |
| 包名 / 版本 | `app.smartisanmusic.revived`；0.4.0 / versionCode 6；minSdk 27、targetSdk 37（旧报告 T06 口径 compileSdk 37） |
| revision | `74fc5da002056b05472de63d8db42153bd3bd890` |
| classes.dex | sha256 `a2b9755e…`，8,132,312 bytes，8692 类 / 35990 字符串 |
| 关键依赖（APK 证据） | AGP 9.5.1、OkHttp 5.5.1、BouncyCastle 1.86、DataStore 1.3.0、Media3 SimpleCache、ZXing |
| 仓库基线（旧快照 18:26，非本轮） | 40 suites / 192 tests 通过；release APK 7,033,028 bytes，sha256 `c4185c6f2728d5234b3b5b0762d7eb7e9b1272466fbbf736d59aa9802763bead`（本轮 MERGE 必须重测） |
| 仓库包名/版本（基线） | `applicationId app.smartisanmusic.kerzeftu`（上一轮有意修改）；versionName 0.3.0 / versionCode 6。是否升 0.4.0 无任务明确要求，列为待决事项（见 §7） |

## 1. 基线覆盖结论（HEAD 74d73db）

| 锚点 | 基线已有 | 相对 APK 的主要缺口 |
|---|---|---|
| A1 WebView 登录 | QR 登录、Cookie 登录、`login/token/refresh`、`/eapi/nuser/account/get` 校验、Cookie 归一化；共享 `NeteaseAuthRepository`/`NeteaseSessionStore` | 无 WebView 登录页与 Cookie 捕获；无 WebView CookieManager 清理；无网页登录入口 |
| A2 XEAPI | `NeteaseCrypto.xeapiEncrypt` 仅实现 `eparams = hexUpper(AES/ECB(json,"rpaWUfe92PZ4WjM9"))`；LINUXAPI 抛 `UnsupportedOperationException` | 无 `netease_xeapi_keys` 公钥状态、无 gorilla 注册、无 X25519/AES-GCM 握手、无密钥刷新/失败回退；设备指纹/头不完整 |
| A3 数据与缓存 | 27 个端点（banner/搜索/详情/歌单/歌词/音质 URL/云盘/听歌记录/二维码/刷新等）；`NeteaseCache` 用 SharedPreferences（`netease_api_cache_v1`、`netease_lyrics_cache`） | 缺 20 个端点（歌单创建/订阅/取消/增删歌、喜欢、评论/回复/删除/楼层/点赞、FM、电台、云盘分页/错误语义、听歌排行、回忆坐标、音乐百科、新歌、歌手关注数、榜单歌手、v1 artist/list）；无封面文件缓存、音频缓存接线、TTL/容量清理；`userLibrary` 多个子请求 `runCatching{}.getOrDefault(emptyList())` 吞错 |
| A4 设置与播放策略 | 有基础设置 UI/存储；播放 URL 支持 level 参数；X-Real-IP 已实现 | 无在线设置分区（音质、IP 伪装、清缓存、账号状态）；无 `custom_real_ip`/`use_real_ip` 设置接线；X-Real-IP 额外加在 `/eapi/`、`/xeapi/` 上，与 APK 不一致（`NeteaseHttpClient.kt:124-130`）；无缓存回退与可解释错误 |
| A5 CloudSubpage | 仅有 Home/Search/Login/Daily/Collection（`CloudMusicPage.kt:37,72`），无子页栈 | 缺推荐流、歌单广场、榜单/歌手、FM/漫游、电台、我的云音乐、云盘、喜欢、听歌排行、音乐百科、回忆坐标、评论详情等全部页面与入口；缺 APK 文案与 5 个云资源 drawable |
| A6 播放/歌词/封面/评论集成 | 本地播放稳定；云曲可单曲 `replaceQueueAndPlay`（`MusicAppShell.kt:773`） | 无云列表批量入队、云封面文件缓存、云歌词与分享、喜欢/评论操作入口、评论/百科/回忆坐标卡片；音频缓存未接 PlaybackService |
| A7 验收 | — | 本轮尚未完成 compile/test/release/SHA256/manifest/R8/提交身份核验 |

## 2. 逐项验收清单（APK 证据 → 必须可验证的结果）

### A1 WebView 登录与会话闭环

APK 证据：登录枚举 `QrCode("扫码登录")`、`WebView("网页登录")`、`Cookie("Cookie 登录")`；WebView 字符串 `android.webkit.WebView`、`WebViewClient`、`setWebViewClient`、`android.webkit.CookieManager`、登录 URL `https://music.163.com/m/login`；文案「在网页中完成登录后将自动捕获凭据」「粘贴包含 MUSIC_U 的完整 Cookie 字符串，或直接输入 MUSIC_U 的值：」「验证并登录」「未登录」「尚未登录云音乐」「已退出网易云音乐账号」。

验收点：
- [ ] 登录页有「网页登录」入口，可打开 `https://music.163.com/m/login`（或等价网易登录页），WebView 能显示并返回。
- [ ] 从 WebView CookieManager 捕获 `music.163.com`/`.163.com` 的 Cookie，归一化后交同一 `NeteaseAuthRepository`（QR/Cookie 共用），不建立第二套会话存储。
- [ ] Cookie 归一化与 APK 一致：trim；空→失败；不含 `=`→加前缀 `MUSIC_U=`；含 `=`→按 `;` 和换行拆分、trim、仅保留含 `=` 的段、用 `"; "` 连接；归一化为空报「Cookie 不能为空」。
- [ ] 登录后经 `/eapi/nuser/account/get` 校验，profile 为空（userId≤0）不得判定登录成功；错误提示「登录凭据无效或已过期」；未知/失效会话不伪造 profile。
- [ ] 退出登录清理会话并调 `CookieManager.removeAllCookies`/WebStorage 清理；仅清 `cookies`、`user_id`、`nickname`、`avatar_url`、`background_url`、`signature`、`vip_type`，保留 `audio_quality`、`use_real_ip`、`custom_real_ip`、`local_song_matches_json` 等设置。
- [ ] 会话失效可恢复：`/weapi/login/token/refresh` 合并 Set-Cookie 并重新校验；校验失败提示「会话已失效，请重新登录」。
- [ ] 失败态：WebView 不可用/初始化失败、网络失败、用户取消、Cookie 捕获为空均有可见错误且不落登录态。
- [ ] 归一化/校验/退出逻辑有 JVM 单测（不依赖 Robolectric 时拆纯函数）。

### A2 XEAPI 完整密钥注册与请求链

APK 证据：DataStore `netease_xeapi_keys`（字段 `version`、`public_key`、`sk`；类 `XeapiPublicKeyState(version, publicKey, sk)`）；注册 URL `https://interface.music.163.com/api/gorilla/anti/crawler/security/key/get`；DEX 字符串 `AES/GCM/NoPadding`、`X25519 agreement failed`、`KeyAgreement.X25519`、`X25519withSHA256HKDF`；XEAPI 头 `X-Client-Enc-State: ENCRYPTED`、`x-aeapi: true`、`x-deviceid`、`x-os: android`、`x-osver`、`x-appver: 9.5.61`、`x-sdeviceid`、`x-buildver`、`x-music-u`；UA `NeteaseMusic/9.5.61.260802021928(9005061);Dalvik/2.1.0 (Linux; U; Android <osver>; <model>)`；Cookie `os=android; osver=<osver>; appver=9.5.61; deviceId=<id>; sDeviceId=<id>; buildver=<10 位秒级>; <用户 cookies>`；body `eparams=hexUpper(AES/ECB(json,"rpaWUfe92PZ4WjM9"))`，并存在基于 `B`/`S`/`R` 的 X25519+AES-GCM 密钥交换流程。设备 ID=`md5Hex(BRAND+"_"+MODEL+"_"+BOARD)` 左补 32 位小写；buildver=毫秒时间戳字符串前 10 位；XEAPI host `interface3.music.163.com`，EAPI host `interface.music.163.com`。

验收点：
- [ ] 公钥状态持久化于 `netease_xeapi_keys`，含版本/公钥/私钥（`sk`），重启后可读；损坏可重新注册。
- [ ] gorilla key 注册请求按证据 URL/字段实现；注册失败、网络失败、返回异常均不伪装成功，有可观测错误/状态并回退到可用路径。
- [ ] X25519/AES-GCM 握手与 `B`/`S`/`R` 字段有明确实现与单测；若混淆代码无法完整还原协议，实现须在代码与报告中标注假设/降级，不得返回伪造成功。
- [ ] XEAPI 请求携带上述头、Cookie、设备指纹与 `eparams`；响应解析为真实 JSON，业务 code≠200 时报错而不是成功。
- [ ] 密钥过期/被拒时可刷新并重试一次；仍失败则暴露错误。
- [ ] 评论写操作（`/xeapi/resource/comments/add`、`/xeapi/resource/comments/delete`、`/xeapi/v1/resource/comments/reply`）可经 XEAPI 发出。
- [ ] 加密/回退单测通过；不新增第二套 HTTP 栈/会话存储。

### A3 云音乐数据与缓存完整化

APK 证据：`NeteaseRepository` 47 个方法；模型字段 `NeteaseComment(commentId=…, …)`、`NeteaseCommentPage(totalCount=…)`、`NeteaseFloorCommentPage(parentComment=…)`、`NeteaseMusicMemory(firstListenDate=, season=, period=, playCount=, playCountText=)`、`NeteaseSongWiki(songId, style, albumName, language, publishDate, bpm, entertainment, awards:list, awardTotal:int, creatorsSummary, creatorRoles:list, musicMemory)`；JSON 键/资源 `songCreatorsRoleVos`、`creatorMetaVOS`、`artistName`、`roleName`、`song-wiki-card`、`memory-coordinate-card`、`SONG_PLAY_ABOUT_SONG_BASIC`、`SONG_PLAY_ABOUT_MUSIC_MEMORY`、`resourceType`、`FIRST_LISTEN`、`TOTAL_PLAY`、`songAward`、`songTag`、`awards`；缓存目录 `cacheDir/netease_artwork_cache`（MD5(URL)+`.img`，仅 126.net/163.com URL）、`cacheDir/netease_audio_cache`（Media3 SimpleCache，`exoplayer_internal.db`）、`netease_lyrics_cache`；DataStore 名 `netease_preferences` 键 `cookies`、`user_id`、`nickname`、`avatar_url`、`background_url`、`signature`、`vip_type`、`audio_quality`、`use_real_ip`、`custom_real_ip`、`local_song_matches_json`。

验收点（逐项须有 Repository 方法 + 模型 + 真实请求 + 错误态）：
- [ ] 歌单：创建（`/eapi/playlist/create`，name/privacy/type）；订阅/取消（`/eapi/playlist/`+subscribe/unsubscribe，带 id）；增删歌曲（`/eapi/playlist/manipulate/tracks`，op add/del、pid、trackIds、imme）。
- [ ] 喜欢：`/eapi/song/like`（trackId/like）与 `/eapi/song/like/get`（uid/ids），结果与用户状态一致。
- [ ] 评论：列表 `/weapi/v2/resource/comments` 与 `/eapi/v1/resource/comments/`；楼层 `/weapi/resource/comment/floor/get`（parentCommentId/threadId/time/limit）；点赞/取消 `/weapi/v1/comment/`（threadId=R_SO_4_<id>、commentId、like/unlike）；发评论/回复 `/xeapi/resource/comments/add`、`/xeapi/v1/resource/comments/reply`；删除 `/xeapi/resource/comments/delete`；空内容报「评论内容不能为空」。
- [ ] 私人 FM/漫游：`/eapi/playmode/intelligence/list`（songId/playlistId/type/fromPlayOne/startMusicId/count），未登录报「心动模式需要先登录网易云账号」；电台 `/weapi/v1/radio/get`。
- [ ] 云盘：`/weapi/v1/cloud/get` 分页；空态/失败态（「云盘暂无歌曲」「云盘加载失败」）不伪造空成功。
- [ ] 听歌排行：`/weapi/v1/play/record`（uid/type/allData/weekData）；回忆坐标：`/weapi/song/play/about/block/page`（参数若证据不足须标注并与真实响应核对）；音乐百科：`/weapi/song/creators`（`songCreatorsRoleVos` 等）。
- [ ] 新增端点：`/eapi/v1/artist/list`、`/weapi/personalized/newsong`、`/weapi/artist/follow/count/get`、`/weapi/toplist/artist`。
- [ ] 所有错误可解释（网络/版权/登录失效/业务 code），不吞错；`userLibrary` 等既有方法不再静默丢弃子请求失败。
- [ ] 封面缓存落文件目录（MD5+`.img`、UA、仅 126.net/163.com 域），有 TTL/容量上限与清理；音频缓存接入 Media3 SimpleCache 并有容量/清理策略；歌词缓存有清理；离线回退可命中缓存。
- [ ] 单测覆盖模型映射、错误映射、缓存淘汰/清理；不用 Robolectric。

### A4 在线设置与播放策略

APK 证据：文案「网易云音乐账号」「账号与在线音乐」「退出登录」「在线播放音质」「标准/较高/极高/无损/Hi-Res/高清环绕声/沉浸环绕声/超清母带」「国内 IP 伪装」「清理在线缓存」「已清理在线缓存」；音质枚举值 `standard, higher, exhigh, lossless, hires, jyeffect, sky, jymaster`（显示名 Standard/Higher/ExHigh/Lossless/HiRes/JyEffect/Sky/JyMaster）；设置项持久化键 `audio_quality`、`use_real_ip`、`custom_real_ip`；国内 IP 伪装仅对非 `/eapi/`、非 `/xeapi/`、主机以 `163.com` 结尾、非 `/login/qrcode/` 的请求加 `X-Real-IP`、`X-Forwarded-For`（取 `custom_real_ip` 或当前网络 IP 快照）。

验收点：
- [ ] 设置页有「账号与在线音乐」分区（`settings_section_online`），显示账号登录/未登录状态、登录/退出入口。
- [ ] 8 档音质可选并持久化，显示名与 APK 一致；播放 URL 请求读取当前 `audio_quality` 快照，变更后下一次请求生效。
- [ ] 国内 IP 伪装开关 + 自定义 IP 持久化；仅在 APK 证据允许的请求上附加 `X-Real-IP`/`X-Forwarded-For`；修正基线对 `/eapi/`、`/xeapi/` 也附加的偏差（`NeteaseHttpClient.kt:124-130`）。
- [ ] 「清理在线缓存」入口可点，清理封面/音频/歌词/API 缓存后提示「已清理在线缓存」，不误删会话与设置。
- [ ] 播放策略：音质、版权/网络失败返回可解释错误并支持缓存回退；不伪造可播 URL。
- [ ] 设置持久化、IP 头作用范围、缓存清理均有单测。

### A5 CloudSubpage 完整页面栈

APK 证据：`CloudMusicPage$pushSubpage(...ui/cloud/CloudSubpage;)`、`CloudMusicPage$popSubpage(...)`、`cloud music page stack level `、`cloud music title stack level `；文案「每日歌曲推荐」「推荐歌单」「歌单广场」「私人 FM」「私人漫游与电台」「榜单与歌手」「榜单歌手」「我的云音乐」「我的」「心动模式」「听歌排行」「云盘」「我喜欢的歌曲」「精选歌单」「精选新歌推荐」「热门歌手」「热门歌曲」「最新与推荐评论」「评论」「评论区」「回复详情」「词曲制作」「音乐百科」「回忆坐标」「播放每日推荐」「收藏歌单」「收藏专辑」「新建云音乐歌单」「加 到云歌单」「搜索云音乐」「匹配网易云曲目」「手动匹配」「更换匹配」「已匹配」「未自动匹配到云音乐曲目」「正在同步个人云音乐库」「正在同步我喜欢的歌曲」「正在匹配云音乐曲目与评论」「当前歌曲暂无可用播放源（可能受版权或会员限制）」「无法连接云音乐服务，请检查网络」；云资源 `tabbar_cloud_music`、`tabbar_cloud_music_down`、`tabbar_cloud_music_selector`、`morepage_cloud_music_pressed`、`morepage_cloud_music_selector`；单云音乐底栏目的地 `cloud_music`（label 云音乐）。

验收点：
- [ ] 单一 `CloudMusicPage` 目的地内维护 `CloudSubpage` 栈（push/pop），每页有标题与返回；系统返回先弹子页再退出。
- [ ] 下列入口均可进入且不是空壳：推荐（每日推荐）、歌单广场、榜单/歌手、私人 FM/漫游、电台、我的云音乐、云盘、喜欢歌曲、听歌排行、音乐百科、回忆坐标、评论详情/回复详情。
- [ ] 关键文案与 APK 对应（缺失的应用字符串见 §5）；云 drawable 补齐或能力等价。
- [ ] 收藏/评论/喜欢/播放等动作在后端有真实 Repository 调用，失败有错误态。
- [ ] 底栏保持单云音乐入口；与既有 8 个可移动导航及 legacy `ordered_routes` 迁移兼容。

### A6 播放、歌词、封面、评论 UI 集成

APK 证据：媒体 ID 前缀 `netease:`；深链 extras `com.smartisan.music.extra.NETEASE_SONG_ID`、`..._ALBUM_ID`、`..._ARTIST_ID`、`..._COVER_URL`、`..._FEE`、`..._REASON`；播放页/卡片文案「评论」「音乐百科」「回忆坐标」「词曲制作」「音乐百科」「回忆坐标」；`PlaybackService` 承载 Media3 SimpleCache 音频缓存。

验收点：
- [ ] 云歌单/列表可批量入队当前唯一播放器队列；单曲播放不覆盖未预期队列（与本地播放行为一致/有测试）。
- [ ] 云曲封面经封面缓存加载，离线可回退；无第二套图片缓存/播放器/会话状态。
- [ ] 云歌词显示、复制/分享（分享入口可用）、喜欢/收藏/评论操作接入现有 UI，错误可见。
- [ ] 播放页评论/音乐百科/回忆坐标入口调用真实数据，不显示空壳。
- [ ] 深链 extras 与 `netease:` mediaId 可被解析（如属本轮范围）；本地播放、歌词、分享既有测试不回退。
- [ ] 若本轮实现音频缓存，必须接入既有 `PlaybackService`（SimpleCache + 容量/清理），不得新增第二个播放器；当前 `PlaybackService.kt` 无任务所有者，MERGE 需指定集成者并验收。

### A7 证据核对与集成验收

- [ ] `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleRelease` 全部通过；报告贴出实际结果。
- [ ] `git diff --check` 通过；最终 diff 仅含任务 owned_paths 与 T07 交付。
- [ ] release 开启 R8 + resource shrink；记录 APK 大小与基线 7,033,028 bytes 的差异及新 SHA256。
- [ ] 合并后 manifest 含 `INTERNET`、`ACCESS_NETWORK_STATE`、`WAKE_LOCK`（Media3 合并）；权限与 APK 差异有说明。
- [ ] 提交 author/committer 均为 `kerzeftu` + noreply 邮箱（`git log -1 --format='%an <%ae> | %cn <%ce>'` 留痕）。
- [ ] 核对结构文档未被改、`.harness` 状态与各任务目录可追溯。
- [ ] 真机/联网不可验证项在报告披露（见 §6）。

## 3. 端点覆盖矩阵（HEAD 74d73db，47 条 APK 端点字面量）

说明：APK 端点含前缀式路径（表中标「前缀」）；基线 27 条已覆盖（含 `/weapi/artist/albums/$artistId`、`/weapi/v1/album/$albumId`），20 条缺失。

| 端点 | 基线 | 缺口/归属 |
|---|---|---|
| `/api/v2/banner/get` | 有 | — |
| `/eapi/album/sublist` | 有 | — |
| `/eapi/artist/head/info/get` | 有 | — |
| `/eapi/artist/sublist` | 有 | — |
| `/eapi/cloudsearch/pc` | 有 | — |
| `/eapi/feedback/weblog` | 有 | — |
| `/eapi/hotsearchlist/get` | 有 | — |
| `/eapi/nuser/account/get` | 有 | — |
| `/eapi/personalized/playlist` | 有 | — |
| `/eapi/playlist/`（前缀：subscribe/unsubscribe） | 无 | A3 |
| `/eapi/playlist/create` | 无 | A3 |
| `/eapi/playlist/highquality/list` | 有 | — |
| `/eapi/playlist/manipulate/tracks` | 无 | A3 |
| `/eapi/playmode/intelligence/list` | 无 | A3 |
| `/eapi/song/enhance/player/url/v1` | 有 | A4 读音质快照 |
| `/eapi/song/like` | 无 | A3 |
| `/eapi/song/like/get` | 无 | A3 |
| `/eapi/song/lyric/v1` | 有 | — |
| `/eapi/toplist/detail` | 有 | — |
| `/eapi/user/playlist` | 有 | — |
| `/eapi/v1/artist/list` | 无 | A3 |
| `/eapi/v1/resource/comments/`（前缀） | 无 | A3 |
| `/eapi/v3/discovery/recommend/songs` | 有 | — |
| `/eapi/v3/song/detail` | 有 | — |
| `/eapi/v6/playlist/detail` | 有 | — |
| `/weapi/album/new` | 有 | — |
| `/weapi/artist/albums/`（前缀） | 有 | — |
| `/weapi/artist/follow/count/get` | 无 | A3 |
| `/weapi/artist/top/song` | 有 | — |
| `/weapi/login/qrcode/client/login` | 有 | — |
| `/weapi/login/qrcode/unikey` | 有 | — |
| `/weapi/login/token/refresh` | 有 | — |
| `/weapi/personalized/newsong` | 无 | A3 |
| `/weapi/resource/comment/floor/get` | 无 | A3 |
| `/weapi/song/creators` | 无 | A3 |
| `/weapi/song/play/about/block/page` | 无 | A3（参数证据弱） |
| `/weapi/top/artists` | 有 | — |
| `/weapi/toplist/artist` | 无 | A3 |
| `/weapi/v1/album/`（前缀） | 有 | — |
| `/weapi/v1/cloud/get` | 有 | A3 错误语义 |
| `/weapi/v1/comment/`（前缀：like/unlike） | 无 | A3 |
| `/weapi/v1/play/record` | 有 | A3 排行入口 |
| `/weapi/v1/radio/get` | 无 | A3 |
| `/weapi/v2/resource/comments` | 无 | A3 |
| `/xeapi/resource/comments/add` | 无 | A2/A3 |
| `/xeapi/resource/comments/delete` | 无 | A2/A3 |
| `/xeapi/v1/resource/comments/reply` | 无 | A2/A3 |

（另有弱线索 `/eapi/v1/cloud/get`，以 `/weapi/v1/cloud/get` 为准；若实现云盘时用到需单独核对。）

关键协议要点：
- WEAPI：UA Chrome/124、`Referer: https://music.163.com`、Cookie 追加 `os=pc; osver=…; appver=3.0.1.201552`、csrf 取 `__csrf`、`e_r=false`；UA/Cookie 细节见 T02 证据。
- EAPI：`interface.music.163.com`；UA `NeteaseMusic/9.0.90 (Linux; U; Android <osver>; zh_CN; <model>)`；Cookie `os=android; appver=9.0.90; osver=<osver>`；`params` 大写 hex AES/ECB（key `e82ckenh8dichen8`）；header JSON（osver/deviceId/os/appver/versioncode/mobilename/buildver/resolution/requestId）。`/eapi/feedback/weblog` 用 os=osx。
- XEAPI 见 A2；`eparams` 小写？证据为 hexUpper（大写）；请求体为表单。
- 响应：`code = body.optInt("code", httpStatus)`；空响应体抛 `IOException("Empty response body from <path> (HTTP <code>)")`；Set-Cookie 需显式合并（无自动持久化）。
- 登录错误文案与状态：见 A1。
- 音质枚举：`standard, higher, exhigh, lossless, hires, jyeffect, sky, jymaster`。
- 隐私/真实 IP：见 A4。

## 4. 模型与元数据证据

- `NeteaseComment`、`NeteaseCommentPage`、`NeteaseFloorCommentPage`、`NeteaseMusicMemory`、`NeteaseSongWiki` 字段见 A3；`NeteaseTrack` 含 id/name/artists/album/durationMs/fee/maxBrLevel/publishTime/recommendReason；高品质集合 `lossless, hires, jyeffect, sky, jymaster`。
- `NeteasePreferencesSnapshot(cookies, profile, audioQuality, useRealIp, customRealIp, localSongMatches)`；登录判定需 cookies 非空且 profile.userId>0。
- `NeteaseUserProfile(userId, nickname, avatarUrl, backgroundUrl, signature, vipType)`；账号解析顺序见 A1。
- 深链与 mediaId：见 A6。
- 既有本地数据（不得改 Room/DataStore 身份）：`favorite_songs.db`（identity `7272cb79…`）、`library_index.db`（`ea9aaf…`）、`user_playlists`（`640cb7…`）、`playback_stats` 迁移；DataStore 名 `library_exclusions`、`search_history`、`artist_settings`、`library_display_settings`、`navigation_settings`、`playback_settings`、`playback_session_state`；APK 既有偏好存储名也被复用。

## 5. 设置键、缓存、文案与资源缺口

- APK DataStore/缓存：`netease_preferences`（11 个键）、`netease_xeapi_keys`（3 键）；文件缓存 `netease_artwork_cache`、`netease_audio_cache`、`netease_lyrics_cache`；`exoplayer_internal.db` 为 Media3 SimpleCache 索引，不是 Room。
- 基线偏差：`NeteaseCache.kt:106-107` 用 SharedPreferences `netease_api_cache_v1`/`netease_lyrics_cache`；需按 PRD 实现文件缓存/TTL/容量清理，不能改 Room 身份。
- 导航：APK 8 个可移动项 `Playlist, CloudMusic, Artist, Album, Songs, Genre, LovedSongs, Folder` + 固定 `More`；默认布局 `[Playlist, CloudMusic, Artist, Album, Songs, Genre, LovedSongs, Folder]`，候选底栏 5 项（旧版默认与迁移证据）；在途 T04 已可能改默认，需回归 `NavigationSettingsTest`。
- 缺失应用字符串（相对 HEAD `res/values/strings.xml`）：`cloud_entry_artists`、`cloud_entry_mine`、`cloud_entry_playlists`、`cloud_entry_radio`、`cloud_entry_recommend`、`online_account_title`、`online_account_not_logged_in`、`online_audio_quality`、`online_clear_cache`、`online_cache_cleared`、`online_real_ip_spoof`、8 对音质 label/summary、`settings_section_online`、`playback_comments_title`、`playback_song_wiki_title`、`playback_memory_coordinate_title`、`add_to_netease_playlist`、`comment_sort_hot/latest/recommend`。T05/T04 在途已补部分（22:41 起 `strings.xml` 已修改，MERGE 复核最终集合）。
- 资源：APK 云 drawable 5 个（见 A5），基线仅旧 4+2 个；T05 拥有 `res/drawable/`。
- `strings_diff.md` 仅比较 `res/values/strings.xml`，其中大量 `abc_*`、`media3_*`、`error_message_*`、`quickbar_*`、`section_*` 为库/兼容文案，不是功能缺口；应用侧缺口以上表为准。
- 权限：APK 声明 `INTERNET, ACCESS_NETWORK_STATE, WAKE_LOCK, READ_MEDIA_AUDIO, READ/WRITE_EXTERNAL_STORAGE, MODIFY_AUDIO_SETTINGS, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, VIBRATE, DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`；基线已声明 `INTERNET`/`ACCESS_NETWORK_STATE` 等，`WAKE_LOCK` 经 Media3 合并。合并后以 `aapt dump permissions`/merged manifest 核对。
- 构建配置（当前）：`:app` versionName 0.3.0/versionCode 6，compileSdk 37、minSdk 27、targetSdk 36、release minify+shrink、无 signing config；旧 T02 证据指出 `app/build.gradle.kts` 无 OkHttp/BouncyCastle，且不在 T01–T06 owned_paths 中——MERGE 需确认依赖如何引入（若已由 T02 改动需核对 write scope）。
- 兼容约束：既有 `NeteaseCrypto`/`NeteaseHttpClient` 公开 API 需保持或同步更新调用方；QR、WebView、Cookie 三登录共用 `NeteaseAuthRepository`/`NeteaseSessionStore`；不新增第二播放器/会话/缓存。

## 6. 不可验证项与风险（必须披露）

1. 真机扫码、WebView 实际 Cookie 捕获、网易风控/验证码、真实接口返回/版权/地区限制无法在本机离线验证。
2. XEAPI 公钥注册与 X25519/AES-GCM 的 `B`/`S`/`R` 字段构造仅部分可读（R8 混淆）；协议细节需标注为证据推断，失败必须可观测/回退，禁止假成功。
3. 音乐百科/回忆坐标接口参数与部分响应字段（`songTag`、`awards` 等）证据弱；需真实响应核对。
4. 封面/音频文件缓存实际下载、Media3 SimpleCache 接线、清理/容量策略在真机上的行为未验证；当前无任务 owner 负责 `PlaybackService.kt` 接线。
5. release APK 大小/SHA256、R8 与资源 shrink、manifest 合并、安装/升级/签名（APK 签名与仓库 debug 不同；包名 `kerzeftu` vs `revived` 影响覆盖安装与数据继承）无法静态确认。
6. 视觉/交互逐像素一致、通知/媒体会话/分享目标等系统集成未验证。
7. 当前工作树有并行改动（`strings.xml`、`ui/cloud/login/`、`ui/components/cloud/`、`CloudSubpageModels.kt` 等），本报告基线结论以 HEAD 为准，MERGE 必须复核最终 diff。

## 7. 待主代理决定/跟踪

- 是否将 release `versionName` 升到 0.4.0（基线仍 0.3.0）；包名保持 `app.smartisanmusic.kerzeftu` 是否作为可接受差异记录（覆盖安装与作者版数据不互通）。
- 谁负责 `PlaybackService.kt` 的 Media3 SimpleCache 音频缓存接线（无任务 owned_paths 覆盖），以及 `app/build.gradle.kts` 新依赖引入的写入权限。
- 最终合并后由主代理执行 §A7 命令，并把真实结果与旧快照基线对比写入报告；旧快照测试/包体数据不得直接当作本轮结果。
- Cookie 登录 APK 先落盘 cookies 再校验、校验失败不算登录；实现若选择“先校验后落盘”需在报告中注明为安全性差异，并确保失败不留登录态。

## 8. 各实现任务复核提示（逐项验收映射）

- T01：核对 WebView 入口、捕获与清理、归一化/错误文案、共享仓库、单测。
- T02：核对 XEAPI 头/设备指纹/公钥持久化/注册/握手/回退、host 与 LINUXAPI 错误、IP 头作用范围、单测。
- T03：核对 §3 缺失 20 端点、模型字段、缓存目录/TTL/清理/离线回退、错误语义与单测。
- T04：核对 8 档音质设置与文案、IP 开关/自定义 IP、清缓存入口、账号分区、播放 URL 快照、旧导航测试。
- T05：核对 CloudSubpage 栈、所有入口、缺失文案/资源、单云底栏与 legacy 迁移。
- T06：核对批量入队/单曲、封面缓存加载、歌词/分享/喜欢/评论入口、深链 mediaId、既有本地播放测试、音频缓存接线。
- MERGE：重跑 §A7 全部检查；核对并发写入范围与最终 diff；披露 §6 不可验证项。
