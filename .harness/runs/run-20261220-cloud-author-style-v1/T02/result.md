# T02 Result — CloudHomeScreen 紧凑入口与内容分区

## Result Block

- task: T02 | anchor: A2 | role: implementer
- status: implemented；构建/设备验证被派发写范围门禁阻断（如实记录）
- commit: 未创建提交
- changed files:
  - `app/src/main/java/com/smartisan/music/ui/cloud/CloudMusicPage.kt` (+148/-37)
  - `app/src/main/java/com/smartisan/music/ui/cloud/CloudMusicModels.kt` (+72)
- 未触碰：`structure.md`、`subagent.md`、PRD、`CloudComponents.kt`、测试目录、其他任务目录

### 改动
1. `CloudMusicModels.kt`
   - 新增 `CloudHomeEntryGroup`（发现/我的）、`CloudHomeEntryId`、`CloudHomeEntry` 与稳定的 `cloudHomeEntries()` / `cloudHomeEntriesFor()`：10 个入口按“发现(6) + 我的(4)”分组，每个入口映射一个既有回调，无重复、无新增数据源。
   - 新增 `CloudHomeContentMode` 与 `cloudHomeContentMode(state)`，严格保持原 `when` 的状态优先级：无快照时 Loading/Unavailable/Error 分别独立显示，有快照即 Content，其余 Empty。
2. `CloudMusicPage.kt` 的 `CloudHomeScreen`
   - 删除 `CloudEntryGrid` 大卡片网格与静态关键词首屏行；改为 `CloudEntryGroup` 分组紧凑入口行（调用 T03 的 `CloudEntryGroup`/`CloudEntryItem`，行高、分组背景、箭头、按压态由组件统一实现），并加“发现/我的”分组小标题。
   - 既有 10 个真实回调逐一保留：`onOpenDaily`、`onOpenPlaylistSquare`、`onOpenFm`、`onOpenChartsArtists`、`onOpenRadio`、`onOpenDiscover`、`onOpenMyMusic`、`onOpenLikes`、`onOpenCloudDrive`、`onOpenPlayRank`；`onSearch`、`onLogin`、`onRefresh`、`onPreferenceChange`、`onTrackPlay`、`onOpenTrackActions`、`onOpenKeyword`、`onOpenCollection` 及子页栈/底栏未改。
   - 内容分区仍由 `cloudHomeSections(preference)` 驱动，保留 `CloudHomePreferenceSelector`；推荐歌单改为横向 `LazyRow`（240dp `CloudCollectionRow`），探索关键词继续使用 `CloudKeywordChip`。
   - 空状态补齐未登录提示：最近播放/每日推荐/歌单与专辑/推荐内容在 `profile == null` 时分别显示“登录后同步最近播放/登录后查看每日推荐/登录后同步我的歌单/登录后查看推荐”，动作复用既有 `onLogin`；已登录时保留原空文案。加载、刷新、Unavailable、Error、Offline 缓存提示与原状态机一致。
   - 分区文案按作者语义调整：`每日歌曲推荐`、`推荐歌单`；入口副标题采用作者证据文案（如“根据你的音乐口味生成 · 每日 6:00 更新”“不间断个性化漫游”）。
   - 移除不再使用的 `stringResource` 导入。

### 验证
- `git diff --check`：通过（exit 0）。
- 编译：`./gradlew :app:compileDebugKotlin --console=plain` 被写范围门禁拒绝，未执行：
  `[access: 越界写入] 已拒绝修改 工具 bash 的修改操作 ... /home/kerze/SmartisanMusic 不在这次派发声明的写入范围内 ...`
  因此**编译尚未确认**，需由 A5 集成阶段执行 Gradle 构建/测试。
- 静态核对：T03 已在 `CloudComponents.kt` 落地 `CloudEntryItem(label, subtitle, onClick, iconRes = null)`、`CloudEntryGroup(entries, modifier)`、`CloudEntryRow(...)`，与 T02 调用签名一致（CloudComponents.kt:676-853）。
- T04 的 `CloudHomeModelTest.kt` 已按同一模型（10 入口、分组、顺序、ContentMode）编写，T02 实现与其断言一致；测试未由 T02 运行（测试目录属 T04/禁区）。

### 风险 / 待集成确认
- 未运行编译、单测、设备截图；首屏视觉、暗色和安全区需 A5 在模拟器/设备验收。
- T03 已完成写入并回执：`CloudEntryGroup`/`CloudEntryItem` 签名未变，T02 调用静态兼容；T03 侧 Gradle 同样被权限门禁拒绝。
- T01 作者 APK 草稿（2026-12-20 04:05，尚未定稿）指出：作者首页 quick-nav 实为 5 个“图标+单行标签”入口，顺序为 我的→每日推荐→私人漫游→歌单广场→榜单歌手，且无副标题资源；另有私人 FM/心动模式成对紧凑卡与每日推荐单卡。当前 T02 的 10 入口/两组紧凑行模型遵循 T04 已写测试与 PRD A2 措辞（“紧凑行/分组”）；若 MERGE 决定按作者 5 入口收敛，需同步调整 `cloudHomeEntries()`、T04 断言及图标资源（`net_icon_*` 当前仓库缺失，且不在 T02 写范围）。本任务未擅自改动 T04 已对齐的模型。
- 10 个 60dp 分组入口在首屏占据较高高度，内容分区需滚动查看；符合“紧凑行/分组、无三个大卡片”的 A2 方向，但如首屏需露出更多内容，可在 A5 评审时压缩入口分组（例如将“我的”组下移）。
- `CloudHomeEntryGroupHeader` 为 T02 私有轻组件（12sp `text_tertiary`）；若 A3 统一样式后有更合适的组件，可在 A5 集成时替换。
- 未新增依赖、未新增状态源、未伪造数据；所有新文案仅用于既有真实回调入口与既有空状态说明。
