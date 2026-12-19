summarized_through: 用户第 3 条消息

目标：把主壳默认底栏收敛为“云音乐入口/歌曲/更多”的三项语义；为播放歌词提供可持久化字号与显示偏好；分享不可发送文件时回退歌名+歌手+链接/文本；本地歌曲支持添加时间正/倒序；保持 Smartisan 视觉与现有播放链路。
非目标：不照搬参考截图；不重做 Media3/资料库/账号版权；不凭空新增网易云网络连接（代码事实：当前 main 未发现 NetEase/云音乐实现）。
硬约束：用户原话要求三项底栏、偏自我探索、歌词设置、分享回退、添加时间排序、适度发散；PRD A1/A4/A5/A6；架构约束见 `docs/ui-architecture.md:5-17`。
验收：受影响单测通过；导航旧布局可兼容；歌词设置持久化且至少三档；分享有文件与纯文本两条路径；AddedTime 正/倒序可切换且不改队列。
术语：MusicDestination、NavigationLayout、AddedTime、PlaybackLyrics。
技术上下文：Kotlin/Compose、DataStore、Media3；命令 `./gradlew :app:testDebugUnitTest`。
全局禁区：只写 owned_paths；禁止改 `structure.md`、`subagent.md`、`.harness/runs/`；不得创建第二播放器/媒体索引。
