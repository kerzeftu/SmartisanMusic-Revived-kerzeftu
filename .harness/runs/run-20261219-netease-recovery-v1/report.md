# Run report: run-20261219-netease-recovery-v1

## 1. 概览
目标：以用户 APK 为行为基线恢复可编译网易云能力，并完成云音乐中性首页、歌词设置/分享、本地 AddedTime 排序。6 个任务；DISPATCH → MERGE；最终结论：源码与测试可编译通过，认证链路为 partial（未真机/真实服务器验证）。

## 2. 任务表
| Task | 状态 | 产出 |
|---|---|---|
| T01 | done | `T01/findings.md`, `T01/result.md` |
| T02 | partial | auth/network 源码、`T02/result.md` |
| T03 | done | netease model/repository/cache、`T03/result.md` |
| T04 | done | ui/cloud/navigation、`T04/result.md` |
| T05 | done | playback/songs integration、`T05/result.md` |
| T06 | done | `T06/findings.md`, `T06/result.md` |

## 3. 锚点覆盖
A1 done；A2 partial；A3 done；A4 done；A5 done；A6 done。A2 partial 原因：真实网易云服务器、二维码扫码、Cookie refresh 未在设备上验证。

## 4. 派发与预算
同批派发 6/8，未重试，无预算扩展。

## 5. 合并后变更
新增 `data/netease`（协议、认证、模型、缓存、Repository、Media3 映射）、`ui/cloud`、云歌词/分享接线及相关测试；导航默认 CloudMusic/Songs/More；Manifest/OkHttp 依赖已接入；AddedTime 正逆序与歌词字号/行距持久化保留。

## 6. 失败与开放问题
- APK R8 混淆使部分调用语义只能由字符串/协议证据推断。
- 云音乐 UI 的标签/图标原先复用现有资源占位（自查后已恢复，见第 10 节）。
- 未做真机播放、二维码扫码、真实网络错误码和版权验证。

## 7. 越界
未发现任务越界业务文件；MERGE 由主代理补接 `MusicTabContent` 的 CloudMusic 穷举分支、Compose imports 与导航测试期望。

## 8. 验收
`:app:compileDebugKotlin` BUILD SUCCESSFUL；`:app:testDebugUnitTest` BUILD SUCCESSFUL（259 tests）。`git diff --check` 通过。此前 focused NetEase/cloud/playback/sort tests 也通过。

## 10. 主代理自查与补接（2026-12-19 22:22，commit 74d73db）

自查发现并补齐：
- 云曲播放未接线：`MusicAppShell.kt` 的 `CloudMusicPage` 未传 `onTrackPlay`，`playbackUrl(songId)` 全项目无调用。已新增 `ui/cloud/CloudPlaybackMediaItems.kt`（`resolveCloudPlaybackMediaItem` / `buildCloudPlaybackMediaItem`，mediaId 用 `NeteaseMediaMapper.mediaId(songId)`，extras 带 songId 与封面 URL），`CloudMusicPage` 行/每日推荐卡片均可点击，经 `LocalPlaybackBrowser.replaceQueueAndPlay(listOf(item))` 播放（单曲队列）；`PlaybackSessionMediaItems.canResolveDirectSessionPlaybackItem()` 现已认可带 songId 且已解析 http(s) URL 的云曲 MediaItem，使其能通过 PlaybackService 出队。
- `NeteaseCloudMusicUiSource.loadHome()` 登录后调用 `repository.userLibrary()`，`recentCollections` 由创建歌单 + 收藏歌单 + 收藏专辑去重后取 12 条填充；adapter 改为进程级单例 `getInstance`，避免每次重组新建 scope/QR controller。
- 云音乐 tab：`MusicDestination.CloudMusic` 使用新增 `tab_cloud_music` 字符串与 `tabbar_cloud_selector`/`morepage_cloud_selector`（白/红/禁用三态 vector）。

验证：`:app:compileDebugKotlin`、`:app:testDebugUnitTest`（259 tests）BUILD SUCCESSFUL；`:app:assembleDebug` BUILD SUCCESSFUL，APK 已覆盖桌面路径，sha256 `1bc1162168da91f340786dc6ddcbf5d52e08353b454f566e945066b43a875625`；`git diff --check` 通过。提交 `74d73db` 作者/提交者为 `kerzeftu <345727030+kerzeftu@users.noreply.github.com>`。

残留限制：云曲为单曲队列播放（无列表连续播放/队列恢复），远程封面 URL 不加载，探索关键词仍硬编码，二维码 Error 状态在 cancel 后未清除。

## 11. 下一步
建议真机安装 debug APK，验证二维码登录、推荐/搜索、云歌播放、歌词与分享；随后补齐云曲多曲队列/队列恢复与远程封面加载，并在真实 API 失败场景下完善错误提示。
