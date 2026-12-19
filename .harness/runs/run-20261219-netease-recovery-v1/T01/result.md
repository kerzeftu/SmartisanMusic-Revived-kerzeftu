## Result Block

- **Task**: T01 / A1 — 只读分析用户 APK，对照当前仓库，产出 findings.md 与 result.md
- **Status**: done
- **Owned path**: `.harness/runs/run-20261219-netease-recovery-v1/T01/`
- **Outputs**:
  - `.harness/runs/run-20261219-netease-recovery-v1/T01/findings.md`
  - `.harness/runs/run-20261219-netease-recovery-v1/T01/result.md`

### 核心结论

1. APK 版本为 `app.smartisanmusic.revived` `0.4.0`（versionCode 6），`minSdk 27`、`targetSdk 37`，revision `74fc5da002056b05472de63d8db42153bd3bd890`；清单新增 `INTERNET`、`ACCESS_NETWORK_STATE` 等权限。
2. APK 使用 R8 混淆，但保留原源码符号、接口路径、协议常量、DataStore 名称/键、导航枚举与页面文案；已静态确认网易云在线音乐的数据层、三套协议、登录方式、云音乐导航与设置项。
3. 与当前仓库差异：当前仓库无 `data/netease`、`ui/cloud` 实现，无 `INTERNET` 权限，`MusicDestination` 缺少 `CloudMusic`，设置无“账号与在线音乐”分区；APK 具备。
4. PRD 所述 `com.smartisan.music.data.netease`、`ui.cloud`、`CloudMusicPage`、`NeteaseRepository` 在 DEX 中仅为字符串/符号证据，不是实际类描述符（业务类均被混淆，全 DEX 仅 10 个真实应用类描述符）。

### 可复核证据

- APK：`/home/kerze/.dsh/attachments/v1/files/31/31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b/音乐..apk`
- APK sha256：`31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b`
- classes.dex sha256：`a2b9755ecbe9983d53637750e3a3d0b51c37f46aab31be709d2e233c25e4f405`
- 仓库 HEAD：`12764b0e1d0dcc7f1e582cbda8e1442b8691686c`（工作区存在未提交变更；与 PRD 所写 `54040e77...` 不一致，需主代理确认基线）。
- 主要接口（全部在 DEX 字符串中出现）：
  - weapi：`/weapi/login/qrcode/unikey`、`/weapi/login/qrcode/client/login`、`/weapi/login/token/refresh`、`/weapi/v1/comment/`、`/weapi/v2/resource/comments`、`/weapi/v1/album/`、`/weapi/artist/albums/`、`/weapi/v1/play/record` 等。
  - eapi：`/eapi/cloudsearch/pc`、`/eapi/nuser/account/get`、`/eapi/v6/playlist/detail`、`/eapi/playlist/create`、`/eapi/playlist/manipulate/tracks`、`/eapi/v3/song/detail`、`/eapi/song/enhance/player/url/v1`、`/eapi/song/lyric/v1`、`/eapi/user/playlist`、`/eapi/v3/discovery/recommend/songs` 等。
  - xeapi：`/xeapi/resource/comments/add`、`/xeapi/v1/resource/comments/reply`、`/xeapi/resource/comments/delete`。
- 数据存储：`netease_preferences`（`cookies`、`profile`、`audio_quality`、`use_real_ip`、`custom_real_ip`、`local_song_matches_json`）、`netease_xeapi_keys`、`netease_artwork_cache`、`netease_audio_cache`、`navigation_settings`。
- 协议证据：weapi RSA/AES 双重加密（固定 key `0CoJUm6Qyw8W8jud`、`encSecKey`）；eapi `params` 加密 key `e82ckenh8dichen8`、`appver 9.0.90`、路径 `/eapi/`→`/api/`；xeapi `eparams` key `rpaWUfe92PZ4WjM9`、`x-appver 9.5.61`、`X-Client-Enc-State: ENCRYPTED`。
- 登录枚举：`QrCode`（扫码登录）、`WebView`（网页登录）、`Cookie`（Cookie 登录）。
- 导航：APK `MusicDestination` 含 `CloudMusic`（路由 `cloud_music`，文案 `云音乐`），顺序为 `Playlist, CloudMusic, Artist, Album, Songs, Genre, LovedSongs, Folder, More`；当前仓库缺 `CloudMusic`。
- 设置/页面：APK 有 `settings_section_online`（账号与在线音乐）、在线音质（标准/较高/极高/无损/Hi-Res/高清环绕声/沉浸环绕声/超清母带）、国内 IP 伪装、清理在线缓存；云音乐页面含每日推荐、歌单广场、私人漫游、榜单歌手、我的云音乐、心动模式、云盘、我喜欢的歌曲、评论、音乐百科、回忆坐标。
- 当前仓库：`MusicDestination` 无 `CloudMusic`；`NavigationLayout` 默认 `[Playlist, Songs, More]`（bottomCount=2）；`SettingsPages.kt` 无在线分区；无 `INTERNET`；无 `data/netease` / `ui/cloud`。

### 不可确认 / 风险

- R8 混淆导致 Compose UI 的精确布局、动效、交互细节无法从 APK 静态还原。
- 接口的服务器校验、错误码、版权/地区差异未做在线验证。
- XEAPI 公钥注册后的刷新/失败回退与设备指纹细节仅部分可读。
- APK 默认底栏具体项（反编译可见 `5` 与 `2..5` 夹取）未从静态代码完全确认；PRD 目标 `[云音乐, 歌曲, 更多]` 应作为产品目标单独验证。
- `NeteaseRepository`、`CloudMusicPage` 等仅为源符号字符串；部分接口方法（`k`、`u`、`q`、`F`、`z`）只确认路径，未逐一绑定调用语义。

### 验证说明

- 仅写 owned path；未修改 `app`、`structure.md`、`subagent.md`、`state.json`。
- 未反问、未转派。
