# 子 agent 操作手册 v2

## 环境
- Kotlin/Compose 单模块 Android 工程，源码根包 `com.smartisan.music`（见 `app/build.gradle.kts:7-20`）。
- 工作目录为项目根；所有相对命令均从 `/home/kerze/SmartisanMusic` 执行。

## 命令表
- `./gradlew :app:testDebugUnitTest` — 项目根，运行 JVM 单测。
- `./gradlew :app:assembleDebug` — 项目根，编译 debug APK。
- `git diff --check` — 项目根，检查空白错误。

## 项目特有约定
- UI 状态由现有 `data/`、`playback/` 所有；不要创建第二播放器或媒体索引（`docs/ui-architecture.md:5-17`）。
- 新页面放最窄功能包，跨页视觉组件才放 `ui/components`（`docs/ui-architecture.md:65-70`）。
- 复用现有 Compose/Smartisan 组件和资源，不重做视觉基线。
- 提交身份必须为 `kerzeftu` / `345727030+kerzeftu@users.noreply.github.com`。

## 测试要求
- 先跑受影响的 JVM 测试，再跑 `:app:testDebugUnitTest`；失败需记录精确错误。
- 新增纯逻辑时补同包单测；UI 改动至少保证 Kotlin 编译。

## 禁区
- 只写任务 `owned_paths`；禁止修改 `structure.md`、`subagent.md`、`.harness/runs/` 与其他任务路径。
- 网易云网络能力仅可按用户提供 APK 与任务证据恢复；禁止猜测接口字段或伪造成功状态（`structure.md`）。
- APK 只读基线：`/home/kerze/.dsh/attachments/v1/files/31/31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b/音乐..apk`。
- 禁止改变 DataStore key、稳定媒体 ID、队列恢复协议，除非任务明确要求。

## 常见坑
- `MusicDestination.More` 始终是底栏最后项（`ui/navigation/NavigationLayout.kt:19-23`）。
- AddedTime 已有倒序实现，不能假设已有正序切换（`ui/songs/SongSort.kt:46-57`）。
- 分享已有文件 URI 桥接，扩展时保留 MIME 与 chooser（`ui/playback/PlaybackScreenUtils.kt`）。

## 子 agent 纪律
- 先读取本手册与任务输入，再用 `edit` 定点改已有文件；新文件可用 `write`。
- 不反问用户、不转派、不改 PRD；遇到缺失依赖写入 Result Block 并标记 blocked。
- 完成后只回传 Result Block：改动、测试、风险、提交哈希（若有）。

last_verified_at: 2026-12-19
verified_at_run: run-20261219-netease-recovery-v1
变更历史：2026-12-19：v2，加入 APK 逆向基线与允许恢复网易云网络能力的约束。
