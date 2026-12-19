# T01 / A1 只读 APK 分析：网易云音乐恢复与中性主页基线

- 任务：T01 / A1
- 输入 APK：`/home/kerze/.dsh/attachments/v1/files/31/31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b/音乐..apk`
- 仓库：`/home/kerze/SmartisanMusic`（分析时 HEAD `12764b0e1d0dcc7f1e582cbda8e1442b8691686c`，工作目录存在未提交变更）
- 输出：本目录 `findings.md`、`result.md`
- 写入边界：只写本目录；未修改 app、`structure.md`、`subagent.md`、`state.json`。

## 0. 结论摘要

1. APK 确为“已带网易云在线音乐功能”的后续版本：`versionName 0.4.0`、`versionCode 6`、`targetSdk 37`、`minSdk 27`、revision `74fc5da002056b05472de63d8db42153bd3bd890`，并声明 `INTERNET`/`ACCESS_NETWORK_STATE` 等网络权限。
2. APK 使用 R8 混淆，但原源码符号、接口路径、协议常量、DataStore 名称与键、导航目的地及设置/页面文案大量保留为字符串，足以确认在线音乐功能的数据层、认证方式和 UI 入口。
3. 与当前仓库相比，APK 至少新增：网易云网络层与三套协议（weapi/eapi/xeapi）、网易云偏好与密钥 DataStore、登录（扫码/网页/Cookie）、云音乐导航目的地 `cloud_music`、云音乐页面栈，以及“账号与在线音乐”等设置项与相关文案。当前仓库在 HEAD 上尚无 `data/netease`、`ui/cloud` 实现，也未声明 `INTERNET`。
4. 关键注意：PRD 中提到的 `com.smartisan.music.data.netease`、`com.smartisan.music.ui.cloud`、`CloudMusicPage`、`NeteaseRepository` 在 DEX 中不是类描述符（全 DEX 仅有 10 个真实 `Lcom/smartisan/music/...` 类描述符，业务类均被混淆），这些名字只作为方法签名/字符串保留。它们能证明原源码存在对应符号，但不能直接当作 APK 实际类路径使用。

## 1. 证据与复核方法

### 1.1 文件指纹

```text
APK sha256: 31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b
APK size:   8308699 bytes
classes.dex sha256: a2b9755ecbe9983d53637750e3a3d0b51c37f46aab31be709d2e233c25e4f405
classes.dex size:   8132312 bytes
classes.dex 内 class 数：8692；string 数：35990
```

复核命令：

```bash
sha256sum "/home/kerze/.dsh/attachments/v1/files/31/31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b/音乐..apk"
unzip -l "/home/kerze/.dsh/attachments/v1/files/31/31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b/音乐..apk" | head
unzip -p "/home/kerze/.dsh/attachments/v1/files/31/31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b/音乐..apk" classes.dex | strings | grep -F 'netease_preferences'
```

分析所用工具：本地临时 venv 内的 `androguard`（`/tmp/t01venv`），APK 解包目录 `/tmp/t01apk`；反编译结果保存在 `/tmp/t01_dec_*.txt`。这些是临时工作目录，不属于交付物。

### 1.2 混淆与符号定位方法

DEX 真实应用类只有少量未被完全混淆的类；业务类被重命名，但字符串常量仍保留原包名、符号名与文案。先用 `strings`/androguard 枚举字符串，再按字符串 xref 找到承载类，最后用 androguard 反编译该类。复核时可按下列字符串 grep：

```bash
unzip -p <APK> classes.dex | strings | grep -E 'NeteaseRepository|CloudMusicPage|NeteaseTrack|netease_preferences|/eapi/'
```

## 2. APK 元数据、清单与权限差异

| 项 | APK | 当前仓库 |
|---|---|---|
| applicationId | `app.smartisanmusic.revived` | `app.smartisanmusic.revived` |
| versionName / versionCode | `0.4.0` / `6` | `0.3.0`（`app/build.gradle.kts`） |
| minSdk / targetSdk | 27 / 37 | 27 / 36 |
| 构建 revision | `74fc5da002056b05472de63d8db42153bd3bd890`（APK 元数据） | HEAD `12764b0e1d0dcc7f1e582cbda8e1442b8691686c`；与 PRD 所写 `54040e77...` 不一致，待主代理核对 |
| 网络权限 | `INTERNET`、`ACCESS_NETWORK_STATE` 均在清单中 | 当前清单无 `INTERNET`，且用 `tools:node="remove"` 移除 `ACCESS_NETWORK_STATE` |
| 存储/媒体权限 | `READ_MEDIA_AUDIO`、`READ_EXTERNAL_STORAGE`、`WRITE_EXTERNAL_STORAGE` | 仅保留当前仓库清单已有项，未加入网络权限 |
| 其他权限 | `MODIFY_AUDIO_SETTINGS`、`FOREGROUND_SERVICE`、`WAKE_LOCK`、`FOREGROUND_SERVICE_MEDIA_PLAYBACK`、`VIBRATE`、`app.smartisanmusic.revived.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | 以仓库清单为准 |
| AGP | 9.5.1（APK 元数据） | 以仓库 Gradle 文件为准 |

APK 组件（清单）：`MainActivity`、`BluetoothValidationActivity`、`PlaybackService`、`MultiInstanceInvalidationService`、`ProfileInstallReceiver`、`InitializationProvider`。未见额外的网易云专用 Service 或 Activity；在线功能挂在现有主界面/设置/播放服务上。

## 3. 类与接口证据（混淆名 → 原语义）

> DEX 中真实描述符示例：`Lcom/smartisan/music/playback/PlaybackService;`、`Lcom/smartisan/music/MusicApp;` 等，共 10 个未被混淆的应用类。下列 `Lxx;` 均为混淆名。| 混淆类 | 原语义 | 关键证据字符串 |
|---|---|---|
| `Lsf3;` | 网易云数据仓库（NeteaseRepository） | `NeteaseRepository$getHomeFeed(...)`、`NeteaseRepository$...` lambda 签名、`getNeteaseRepository` 相关表述；47 个方法 |
| `Lxf3;` | 网易云曲目模型（NeteaseTrack） | `NeteaseTrack(id=...` toString |
| `Luc3;` | 网易云偏好快照（NeteasePreferencesSnapshot） | `NeteasePreferencesSnapshot(cookies=...` |
| `Lnc3;` | 网易云音乐回忆（NeteaseMusicMemory） | `NeteaseMusicMemory(firstListenDate=...` |
| `Ld06;` | XEAPI 公钥状态（XeapiPublicKeyState） | `XeapiPublicKeyState(version=...` |
| `Lc06;` | XEAPI 密钥 DataStore 访问器 | `getXeapiKeyDataStore`、`netease_xeapi_keys` |
| `Lfd3;` | 网易云偏好 DataStore 访问器 | `getNeteasePreferencesDataStore`、`netease_preferences` |
| `Lwo;` | 封面缓存 | `netease_artwork_cache`、缓存目录相关字符串 |
| `Lhe4;` | 播放地址解析辅助 | `Unable to resolve NetEase playback URL`、`netease_` |
| `Lbc3;` | 请求头拦截器 | 设置 UA/Referer/Cookie/X-Real-IP/ xeapi 头 |
| `Lyb3;` | 请求体加密拦截器 | weapi/eapi/xeapi 加密实现 |
| `Lbm;` | 合并工具类 + XEAPI 公钥获取 | `gorilla/anti/crawler/security/key/get` 等 |
| `Lmc3;` | 登录方式枚举 | `QrCode("扫码登录")`、`WebView("网页登录")`、`Cookie("Cookie 登录")` |
| `Lz63;` | 导航目的地枚举（MusicDestination） | `CloudMusic`、`cloud_music`、`tab_cloud_music` |
| `Lva3;` | 导航设置存储 | `navigation_settings`、`ordered_routes_v2` 等 |
| `Lla3;` | 导航默认值/布局构造辅助 | 默认排序列表、`cloud_music` 迁移逻辑 |

### 3.1 原源码符号（字符串证据）

```text
NeteaseRepository$getHomeFeed(...)
NeteaseRepository$getPlaylistDetail(...)
NeteaseRepository$...
CloudMusicPage$pushSubpage(...ui/cloud/CloudSubpage;)
CloudMusicPage$popSubpage(...)
cloud music page stack level 
cloud music title stack level 
```

`NeteaseRepository` 的方法签名仍以字符串出现（例如 `NeteaseRepository$getPlaylistDetail(...)`），因此可确认原仓库存在 `com.smartisan.music.data.netease` 下的仓库与 `CloudMusicPage`/`CloudSubpage`；但对应 APK 类已被混淆，不能通过原类名直接反射/继承。

## 4. 网易云接口与协议

### 4.1 协议类型与关键常量

- **weapi**（`/weapi/`、`/api/`）：浏览器 UA + `Referer: https://music.163.com`；Cookie 追加  
  `os=pc; osver=Microsoft-Windows-10-Professional-build-10512-64bit; appver=3.0.1.201552`。
- **eapi**（`/eapi/`）：主机 `interface.music.163.com`，UA  
  `NeteaseMusic/9.0.90 (Linux; U; Android <release>; zh_CN; <MODEL>)`，Cookie 追加  
  `os=android; appver=9.0.90; osver=<release>`（`/eapi/feedback/weblog` 用 `os=osx`）。
- **xeapi**（`/xeapi/`）：主机 `interface3.music.163.com`，UA  
  `NeteaseMusic/9.5.61.260802021928(9005061);Dalvik/2.1.0 (Linux; U; Android <release>; <MODEL>)`，且带：
  `X-Client-Enc-State: ENCRYPTED`、`x-aeapi: true`、`content-type: application/x-www-form-urlencoded;charset=utf-8`、`x-deviceid`、`x-os: android`、`x-osver`、`x-appver: 9.5.61`、`x-sdeviceid`、`x-buildver`、`x-music-u`（从 `MUSIC_U=` 提取）；Cookie 追加 `os=android` 与 `buildver=<时间戳>`。
- 非 `/eapi/`、非 `/xeapi/` 的请求若目标主机以 `163.com` 结尾且不在 `/login/qrcode/`，且本地开启动国内 IP 伪装，则加 `X-Real-IP` 与 `X-Forwarded-For`（取 `custom_real_ip` 或当前网络 IP 快照）。
- 非二维码登录路径会从偏好 `cookies` 中取 `__csrf` 加入 `csrf_token`（weapi 流程）。
- 连接超时证据：`connect timed out`；初始化参数：`appId`、`timeout` 等字符串存在。
- 主要请求编码/加密（反编译 `Lyb3`）：
  - weapi：JSON body + `csrf_token` + `e_r=0`；16 位随机字母数字 key；`params` 经 AES 双重加密（固定 key `0CoJUm6Qyw8W8jud`，再随机 key）；`encSecKey` 为反转随机 key 的 RSA 结果（e=`010001`，模数见下）；`params`/`encSecKey` 以表单提交。
  - eapi：路径 `/eapi/` 转 `/api/` 后计算；构造 header JSON：`osver`、`deviceId`、`os:android`、`appver:9.0.90`、`versioncode:140`、`mobilename`、`buildver`、`resolution:1920x1080`、`requestId:<millis>_<随机>`；计算 `md5("nobody"+apiPath+"use"+json+"md5forencrypt")`，将 `apiPath + "-36cd479b6b5-" + json + "-36cd479b6b5-" + md5hex` 用 AES key `e82ckenh8dichen8` 加密并转大写，字段 `params`。
  - xeapi：`eparams` 使用 AES key `rpaWUfe92PZ4WjM9` 加密并转大写；另有基于 `XeapiPublicKeyState(version, publicKey, sk)` 的 X25519 密钥交换与 AES-GCM 的 `B`/`S`/`R` 字段流程；公钥注册请求指向 `https://interface.music.163.com/api/gorilla/anti/crawler/security/key/get`。`Ld06` 即此公钥状态；`Lc06` 对应 DataStore `netease_xeapi_keys`。
  - weapi RSA 模数（十六进制）：
    `e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725152b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312ecbda92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7`。
  - 公钥请求 URL：`https://interface.music.163.com/api/gorilla/anti/crawler/security/key/get`。

### 4.2 接口清单（字符串直接可复核）

```text
/api/v2/banner/get
/eapi/album/sublist
/eapi/artist/head/info/get
/eapi/artist/sublist
/eapi/cloudsearch/pc
/eapi/feedback/weblog
/eapi/hotsearchlist/get
/eapi/nuser/account/get
/eapi/personalized/playlist
/eapi/playlist/
/eapi/playlist/create
/eapi/playlist/highquality/list
/eapi/playlist/manipulate/tracks
/eapi/playmode/intelligence/list
/eapi/song/enhance/player/url/v1
/eapi/song/like
/eapi/song/like/get
/eapi/song/lyric/v1
/eapi/toplist/detail
/eapi/user/playlist
/eapi/v1/artist/list
/eapi/v1/resource/comments/
/eapi/v3/discovery/recommend/songs
/eapi/v3/song/detail
/eapi/v6/playlist/detail
/weapi/album/new
/weapi/artist/albums/
/weapi/artist/follow/count/get
/weapi/artist/top/song
/weapi/login/qrcode/client/login
/weapi/login/qrcode/unikey
/weapi/login/token/refresh
/weapi/personalized/newsong
/weapi/resource/comment/floor/get
/weapi/song/creators
/weapi/song/play/about/block/page
/weapi/top/artists
/weapi/toplist/artist
/weapi/v1/album/
/weapi/v1/cloud/get
/weapi/v1/comment/
/weapi/v1/play/record
/weapi/v1/radio/get
/weapi/v2/resource/comments
/xeapi/resource/comments/add
/xeapi/resource/comments/delete
/xeapi/v1/resource/comments/reply
```

### 4.3 回调级接口线索（由字符串/方法常量提取）

- 首页/推荐：`/api/v2/banner/get`（`clientType=android`；返回 `banners`，字段 `pic`/`imageUrl`/`bannerId`/`typeTitle`/`targetId`/`targetType`/`url`）；`/eapi/personalized/playlist`（`limit`）；`/weapi/personalized/newsong`（`limit`、`areaId`）；`/eapi/v3/discovery/recommend/songs`（`data`、`dailySongs`，空时提示 `暂无推荐歌曲`）；`/eapi/playlist/highquality/list`（`cat=推荐`、`limit`、`lasttime`）；`/eapi/hotsearchlist/get`（`searchWord`、`score`、`content`、`iconUrl`）。
- 搜索：`/eapi/cloudsearch/pc`（`s`、`type`、`limit`、`offset`；返回 songs/playlists/albums/artists；计数 `playlistCount`、`albumCount`、`artistCount`、`songCount`）。
- 歌单：`/eapi/v6/playlist/detail`（`id`、`n`、`s`）；`/eapi/playlist/create`（`name`、`privacy`、`type=NORMAL`；返回 `playlist`、`id`）；`/eapi/playlist/` 加 `subscribe`/`unsubscribe` + `id`；`/eapi/playlist/manipulate/tracks`（`op` add/del、`pid`、`trackIds`、`imme`）；`/eapi/user/playlist`（`uid`、`limit`、`offset`、`includeTop`）。
- 歌手/专辑：`/eapi/artist/head/info/get`；`/weapi/artist/albums/`；`/weapi/artist/follow/count/get`；`/weapi/artist/top/song`；`/weapi/top/artists`；`/weapi/toplist/artist`；`/eapi/v1/artist/list`（`area`、`initial`）；`/weapi/v1/album/{id}`（`album`、`songs`、`description`）；`/weapi/album/new`（`area=ALL`、`limit`、`offset`）。
- 歌曲/播放：`/eapi/v3/song/detail`（`c` 数组；返回 `songs`、`privileges`）；`/eapi/song/enhance/player/url/v1`（`ids`、`level` exhigh/standard、`encodeType=flac`；返回 `data`、`url`、`freeTrialInfo`、`br`）；`/weapi/v1/play/record`（`uid`、`type`、`allData`、`weekData`）；`/eapi/song/lyric/v1`。
- 登录/账号：`/weapi/login/qrcode/unikey`（`type`、`unikey`）；`/weapi/login/qrcode/client/login`（`key`、`type`；二维码 URL 前缀 `https://music.163.com/login?codekey=`；错误文案 `未获取到登录凭据`）；`/weapi/login/token/refresh`；`/eapi/nuser/account/get`（错误 `登录凭据无效或已过期`、`Cookie 不能为空`）。
- 喜欢/云盘/行为：`/eapi/song/like/get`（`uid`、`ids`）；`/eapi/song/like`（`trackId`、`like`）；`/weapi/v1/cloud/get`；`/eapi/v1/cloud/get` 另见 `data/cloud` 线索；`/eapi/playmode/intelligence/list`（`songId`、`playlistId`、`type`、`fromPlayOne`、`startMusicId`、`count`）；`/weapi/v1/radio/get`。
- 评论：`/weapi/v1/comment/`（`threadId=R_SO_4_<资源ID>`、`commentId`，`like`/`unlike`）；`/weapi/v2/resource/comments`；`/eapi/v1/resource/comments/`；`/weapi/resource/comment/floor/get`（`parentCommentId`、`threadId`、`time`、`limit`）；`/xeapi/resource/comments/add` 与 `/xeapi/v1/resource/comments/reply`（`resourceType`、`content`、`threadId`、`commentId`、`expressionPicId`、`bubbleId`；空内容错误 `评论内容不能为空`）；`/xeapi/resource/comments/delete`（`threadId`、`commentId`）。
- 歌词：`/eapi/song/lyric/v1`。
- 歌词/歌曲相关“封禁/版权”路径：`/weapi/song/play/about/block/page`、`/weapi/song/creators`（需结合调用参数再确认）。

## 5. 网易云数据模型与存储键

### 5.1 模型（toString 字段）

- `NeteaseTrack`：`id: long`、`name: String`、`artists: List<NeteaseArtistBrief>`、`album: NeteaseAlbumBrief`、`durationMs: long`、`fee: int`、`maxBrLevel: String`、`publishTime: long`、`recommendReason: String`。高音质判定集合：`lossless`、`hires`、`jyeffect`、`sky`、`jymaster`。
- `NeteaseArtistBrief`：`id`、`name`、`picUrl`、`img1v1Url`、`avatar`。
- `NeteaseAlbumBrief`：`id`、`name`、封面等；`NeteaseAlbumDetail`：`album`、`songs`、`description`。
- `NeteasePlaylistSummary`：`id` 等；`NeteasePlaylistDetail`：`summary` 等。
- `NeteaseUserProfile`：`userId` 等；`NeteaseUserLibrary`：`profile` 等，包含 `cloudTracks`。
- `NeteaseComment`：`commentId` 等；`NeteaseCommentPage`：`totalCount` 等；`NeteaseFloorCommentPage`：`parentComment`、`comments`、`totalCount`、`hasMore`。
- `NeteaseHomeFeed`：`banners` 等；`NeteaseBanner`：`bannerId`、`pic`/`imageUrl`、`typeTitle`、`targetId`、`targetType`、`url`。
- `NeteaseSearchResults`：`songs` 等；`NeteaseHotSearchItem`：`searchWord`、`score`、`content`、`iconUrl`。
- `NeteasePlaybackUrlInfo`：`songId` 等；`NeteaseMusicMemory`：`firstListenDate`、`season`、`period`、`playCount`、`playCountText`；`NeteaseSongWiki`：`songId` 等；`NeteaseToplistTrackPreview`：`title` 等；`NeteaseCreatorRole`：`roleName` 等；`NeteaseHttpResponse`：`code` 等。
- 偏好快照 `NeteasePreferencesSnapshot`：`cookies: String`、`profile: NeteaseUserProfile?`、`audioQuality: 枚举`、`useRealIp: Boolean`、`customRealIp: String`、`localSongMatches: Map<String, Long>`。

### 5.2 DataStore / 缓存名与键

- 偏好 DataStore：`netease_preferences`；键：`cookies`、`profile`、`audio_quality`、`use_real_ip`、`custom_real_ip`、`local_song_matches_json`。
- 密钥 DataStore：`netease_xeapi_keys`（供 `XeapiPublicKeyState` 使用）。
- 封面缓存：`netease_artwork_cache`。
- 音频缓存：`netease_audio_cache`。
- 导航设置仍为 `navigation_settings`，键保持 `ordered_routes_v2`、`bottom_count_v2`、`hidden_tabs`、`last_destination`、`last_presented_from_more`。
- Deep link extras（字符串）：`com.smartisan.music.extra.NETEASE_SONG_ID`、`..._ALBUM_ID`、`..._ARTIST_ID`、`..._COVER_URL`、`..._FEE`、`..._REASON`；另有 `netease:`、`netease_` 前缀。

## 6. 页面、导航与设置差异

### 6.1 导航目的地

APK `Lz63;` 枚举顺序（枚举名、路由、string 资源 id 从反编译读取）：

```text
Playlist     playlist
CloudMusic   cloud_music    (label: tab_cloud_music → 云音乐)
Artist       artist
Album        album
Songs        songs
Genre        genre
LovedSongs   loved_songs
Folder       folder
More         more
```

- APK 有 8 个可移动目的地 + 固定 `More`；当前仓库 `MusicDestination` 只有 7 个可移动目的地，缺少 `CloudMusic`。
- APK 默认布局构造 `Lla3.a` 的种子为 `[Playlist, Folder]`，随后按枚举顺序补齐所有可移动目的地；`Lva3.b` 对旧/缺省 `ordered_routes_v2` 有把 `cloud_music` 插入到第二位的迁移逻辑（针对已有 `playlist` 开头的旧布局）。
- 默认底栏数量：反编译中可见 `5` 作为候选默认值与 `bottom_count_v2` 缺失时的回退，另有 `dx1.q(p5, 2, 5)` 的夹取（2..5）；APK 默认底栏的最终具体项需以运行/补丁验证，**本报告不把该细节当作已确认**。当前仓库默认 `DefaultBottomDestinationCount = 2`，底栏为 `[Playlist, Songs, More]`；APK 布局明显不同，需按 PRD 的 `[云音乐, 歌曲, 更多]` 目标单独设计。
- 当前仓库导航默认顺序为 `Playlist, Artist, Album, Songs, Genre, LovedSongs, Folder`；与 APK 的差异是 `CloudMusic` 插入到第二项。
- APK 页面栈字符串：`CloudMusicPage$pushSubpage(...ui/cloud/CloudSubpage;)`、`CloudMusicPage$popSubpage(...)`、`cloud music page stack level 0`、`cloud music title stack level 0`，说明云音乐页使用子页面栈与标题层级。当前仓库不存在这些类/页面。

### 6.2 在线功能相关 UI 文案（从 DEX 字符串核对）

- 入口/页面：`每日歌曲推荐`、`推荐歌单`、`歌单广场`、`私人 FM`、`私人漫游与电台`、`榜单与歌手`、`榜单歌手`、`我的云音乐`、`我的`、`心动模式`、`听歌排行`、`云盘`、`我喜欢的歌曲`、`精选歌单`、`精选新歌推荐`、`热门歌手`、`热门歌曲`、`最新与推荐评论`、`评论`、`评论区`、`回复详情`、`词曲制作`、`音乐百科`、`回忆坐标`、`云盘暂无歌曲`、`云盘加载失败`。
- 操作：`播放每日推荐`、`收藏歌单`、`收藏专辑`、`新建云音乐歌单`、`新建网易云音乐歌单`、`加到云歌单`、`搜索云音乐`、`搜索云音乐歌曲、歌手、专辑、歌单`、`匹配网易云曲目`、`手动匹配`、`更换匹配`、`已匹配`、`未自动匹配到云音乐曲目`、`正在同步个人云音乐库`、`正在同步我喜欢的歌曲`、`正在匹配云音乐曲目与评论`、`当前歌曲暂无可用播放源（可能受版权或会员限制）`、`心动模式需要先登录网易云账号`、`无法连接云音乐服务，请检查网络`、`登录凭据无效或已过期`、`Cookie 不能为空`。
- 登录：`登录网易云音乐`、`扫码登录`、`网页登录`、`Cookie 登录`、`请使用网易云音乐 App 扫码登录`、`扫码成功，请在手机上确认登录`、`二维码已过期，请点击下方刷新`、`刷新二维码`、`在网页中完成登录后将自动捕获凭据`、`粘贴包含 MUSIC_U 的完整 Cookie 字符串，或直接输入 MUSIC_U 的值：`、`验证并登录`、`未登录`、`尚未登录云音乐`、`已退出网易云音乐账号`。
- 设置：`网易云音乐账号`、`账号与在线音乐`、`验证并登录`、`退出登录`、`在线播放音质`、`标准`、`较高`、`极高`、`无损`、`Hi-Res`、`高清环绕声`、`沉浸环绕声`、`超清母带`、`国内 IP 伪装`、`清理在线缓存`、`已清理在线缓存`、`启动时恢复上次`?（以字符串为准）、`评论`、`音乐百科`、`回忆坐标`。
- 设置分区标题：APK 资源有 `settings_section_online`（账号与在线音乐）；当前仓库 `SettingsPages.kt` 仅有 playback/library/navigation/appearance 四类，未见在线分区。

### 6.3 音乐库/排序相关

- APK 字符串含 `sort_by_song_update_time`（`添加时间`）、`collect_music`（`我喜欢的歌曲`）等，说明歌曲排序/收藏入口有新增；当前仓库需在实现时对照。为避免过度推断，这些只作为 APK 存在证据，不代替具体页面行为验证。

## 7. 当前仓库对照（只读核对）

- `app/build.gradle.kts`：versionName `0.3.0`（APK `0.4.0`）；未见 APK 对应的网络库依赖。
- `app/src/main/AndroidManifest.xml`：未声明 `INTERNET`，并移除 `ACCESS_NETWORK_STATE`；与 APK 清单有明确差异。
- `app/src/main/java/com/smartisan/music/ui/navigation/`：
  - `MusicDestination.kt`：当前 enum 无 `CloudMusic`（APK 有，且位于 `Playlist` 之后）。
  - `NavigationSettingsStore.kt`：DataStore 名称/键与 APK 对齐，均为 `navigation_settings` 及 `ordered_routes_v2`/`bottom_count_v2`/`hidden_tabs`/`last_destination`/`last_presented_from_more`。
  - `NavigationLayout.kt`：默认顺序为 `Playlist, Artist, Album, Songs, Genre, LovedSongs, Folder`，默认底栏计数 `2`（`[Playlist, Songs, More]`）。APK 已在枚举中加入 `CloudMusic`，并有 `cloud_music` 插入旧布局的迁移分支。
- 当前仓库没有 `app/src/main/java/com/smartisan/music/data/netease/` 和 `app/src/main/java/com/smartisan/music/ui/cloud/` 实现（glob 核对）。
- 当前仓库 `SettingsPages.kt` 无 `账号与在线音乐`/在线音质/在线缓存/XEAPI 相关设置；APK 资源与字符串均存在。
- PRD 声称 APK 已确认 `com.smartisan.music.data.netease`、`com.smartisan.music.ui.cloud`、`CloudMusicPage`、`NeteaseRepository` 存在：应修正为“APK 字符串保留了这些原源码符号；DEX 实际类已被 R8 混淆”。该区别对实现路径（重写而非移植）有直接影响。

## 8. 不可确认 / 风险项

1. **UI 精确布局与交互**：R8 混淆的 Compose 字节码无法仅凭字符串 1:1 还原视觉层级、间距、动效、页面跳转参数；本报告只确认文案、模型、接口、数据键、导航枚举与页面栈存在。实现时以 PRD/设计稿为准，不应声称逐像素复刻 APK。
2. **接口契约**：端点、参数名和少量响应字段来自字符串与静态反编译；真实服务器校验、字段可选性、错误码、地区/版权差异未做在线验证，需要联调确认。
3. **XEAPI 完整流程**：已确认公钥状态类、密钥 DataStore、`/xeapi/` 头与 `eparams`/X25519/AES-GCM 相关代码；密钥注册后刷新、失败回退、设备指纹生成等细节仅部分可读，需实现时谨慎对齐或按 PRD 简化。
4. **默认导航底栏**：APK 反编译可见 `5` 与 2..5 夹取逻辑，但未能从纯静态代码确认最终默认底栏项；PRD 目标 `[云音乐, 歌曲, 更多]` 需作为产品目标单独验证。
5. **符号映射**：R8 会合并类/方法（例如 `Lbm` 同时承载工具与公钥获取）；`NeteaseRepository` 等原符号只作为字符串存在，不能假定存在同名 APK 类。部分接口（如 `k`、`u`、`q`、`F`、`z` 方法）仅通过字符串确认路径，未逐一绑定到调用语义。
6. **版本差异**：仓库 HEAD（`12764b0...`）与 PRD 提及的 `54040e77...` 不一致；本报告以当前只读工作区为准，需主代理确认基线。

## 9. 建议给后续实现的直接输入

- 数据层新增：`netease_preferences`（6 个键）、`netease_xeapi_keys`、封面缓存 `netease_artwork_cache`、音频缓存 `netease_audio_cache`。
- 必须支持的协议：weapi（登录/二维码/评论/榜单/歌手/专辑/推荐新歌等）、eapi（账号/搜索/歌单/歌曲 URL/歌词/推荐/评论等）、xeapi（评论新增/回复/删除）。
- 登录：扫码（unikey + client/login + `Set-Cookie` 捕获）、网页登录（WebView 捕获凭据）、Cookie 登录（`MUSIC_U`）。
- 页面/入口：云音乐作为可移动导航目的地（路由 `cloud_music`，文案 `云音乐`）；页面含每日推荐、歌单广场、私人漫游/电台、榜单/歌手、我的云音乐、心动模式、云盘、我喜欢的歌曲、评论/回复、音乐百科、回忆坐标等。
- 设置：新增“账号与在线音乐”分区（账号、登录、音质、国内 IP 伪装、清理在线缓存）。
- 排序/库：`添加时间` 等新排序入口。

