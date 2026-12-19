# 项目结构地图

## 1. 一句话定位
单 `:app` 的 Jetpack Compose 音乐播放器；Media3 负责播放，Room/DataStore 负责资料与设置，网易云能力位于 data/netease 与 ui/cloud。

## 2. 入口与启动方式
- `MainActivity.kt`：权限、窗口、外部音频与 Compose 宿主。
- `MusicAppShell.kt`：主壳、目的地、页面栈、播放条与覆盖层。
- 构建：项目根执行 `./gradlew :app:testDebugUnitTest`。

## 3. 目录 / 文件 → 职责
| 路径 | 职责 |
|---|---|
| `app/src/main/java/com/smartisan/music/data/` | Room、DataStore、资料库、收藏、歌单、设置 |
| `app/src/main/java/com/smartisan/music/data/netease/` | 网易云网络、认证、Cookie、XEAPI、模型、仓储与缓存 |
| `app/src/main/java/com/smartisan/music/ui/cloud/` | 云音乐目的地、登录、推荐、搜索与详情（待恢复） |
| `app/src/main/java/com/smartisan/music/playback/` | Media3 服务、队列、歌词解析、播放状态 |
| `app/src/main/java/com/smartisan/music/ui/navigation/` | 目的地与可编辑导航布局 |
| `app/src/main/java/com/smartisan/music/ui/shell/` | 主壳、底栏、标题栈、播放条 |
| `app/src/main/java/com/smartisan/music/ui/songs/` | 本地歌曲列表、排序与分组 |
| `app/src/main/java/com/smartisan/music/ui/playback/` | 播放页、歌词、分享、队列与播放设置 |
| `app/src/main/java/com/smartisan/music/ui/playlist/` | 本地歌单页面与歌单操作 |
| `app/src/main/java/com/smartisan/music/ui/settings/` | 设置页与设置子页 |
| `app/src/test/` | JVM 单元测试 |

## 4. 依赖方向
- `ui/shell → ui/navigation, ui/*, data/settings, playback`（禁止 data/playback 依赖 ui）。
- `ui/* → data/playback`（页面只订阅状态并发事件）。
- `data/* →` 平台/Room/DataStore；`data/netease →` 网络/加密/HTTP（禁止 UI 直接请求）。
- `playback → Media3, data`（禁止页面创建第二播放器）。

## 5. 关键不变量
- 只有一个 Media3 播放器、一个本地媒体索引和一个导航持久化源。
- `MusicDestination.More` 始终是底栏最后一项。
- DataStore key、稳定媒体 ID、队列顺序和恢复协议不可因 UI 改动破坏。
- 分享优先文件 URI；不可用时才回退纯文本。
- 新提交身份：`kerzeftu <345727030+kerzeftu@users.noreply.github.com>`。

## 6. 已知的坑
- 公开 main 缺少网易云实现，但用户 APK 已证实存在完整 data/netease 与 ui/cloud；以 APK revision `74fc5da...` 为恢复基线。
- `SongSort` 已有 AddedTime，但只有固定倒序。
- 播放页已有歌词渲染与 ACTION_SEND 文件分享，需要扩展而非重建。
- 导航布局兼容旧 DataStore，已有用户布局不可被静默重置。

## 7. 本次改动落点
- 历史 A1–A6：见对应 run 快照与报告；本地图保留其模块边界。
- 本轮 A1：作者 APK 资源/文案/首页结构只读证据，写入 `.harness/runs/run-20261220-cloud-author-style-v1/T01/`。
- 本轮 A2：`ui/cloud/CloudMusicPage.kt`、必要的 `CloudMusicModels.kt`，只重排首页入口与内容顺序。
- 本轮 A3：`ui/cloud/CloudComponents.kt`，复用 Smartisan 视觉组件与 drawable，不引入新 UI 依赖。
- 本轮 A4：`app/src/test/java/com/smartisan/music/ui/cloud/`，补首页状态/交互回归测试。
- 本轮 A5：只读集成验收与截图报告，写入 `.harness/runs/run-20261220-cloud-author-style-v1/T05/`。

last_verified_at: 2026-12-20
verified_at_run: run-20261220-cloud-author-style-v1

变更历史：
- 2026-12-19 / run-20261219-cloud-neutral-v1：首次建立地图，记录本地导航/播放/排序落点。
- 2026-12-19 / run-20261219-netease-recovery-v1：根据作者 APK 证据补充 data/netease、ui/cloud 与网络依赖边界。
- 2026-12-20 / run-20261220-cloud-author-style-v1：回归作者版云音乐首页结构，限定为首页 UI 小改。
