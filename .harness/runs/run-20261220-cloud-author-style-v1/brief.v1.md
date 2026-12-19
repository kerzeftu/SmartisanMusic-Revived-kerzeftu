# Brief v1
目标：以作者 APK 0.4.0 的云音乐页为基线，回归锤子风格并小改首页；首屏不使用三个大选项卡片。
非目标：不重做网易云协议/播放器/会话/缓存，不新增底栏目的地，不伪造数据。
硬约束：复用 SmartisanTitleBar、颜色、分割线、selector 与现有回调（用户原话；PRD §3；CloudMusicPage.kt:191-214）；单一云音乐底栏与内部子页栈不变（PRD §3；CloudMusicPage.kt:39-80）。
验收：入口改为紧凑行/分组；真实状态与播放/登录/刷新不回归；暗色/安全区正常；测试、构建、diff check 通过。
术语：作者版=APK revision 74fc5da；首屏=CloudHomeScreen 初始 viewport。
技术上下文：单模块 Kotlin/Jetpack Compose；项目根运行 Gradle；只改 owned_paths。
全局禁区：不得修改 structure.md、subagent.md、PRD、其他任务路径；不得引入新 UI 依赖或第二播放器/状态源。