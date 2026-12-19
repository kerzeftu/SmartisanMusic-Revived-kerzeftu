# T05 只读审查报告（A5 差异审查）

- 任务：T05｜锚点 A5｜角色：reviewer
- 审查时间：2026-12-20 04:13（Asia/Shanghai）
- 仓库基线：HEAD `aa02087`（docs: record 0.4.0 startup crash fix and signed apk）
- 写入范围：仅本目录 `review.md`、`result.md`；未修改任何 `app/src`、PRD、`structure.md`、`subagent.md`
- 审查对象（当前工作树，哈希核对时间 04:13）：
  - `app/src/main/java/com/smartisan/music/ui/cloud/CloudMusicPage.kt`（1084 行）sha256 `5842a2609033f84a…`
  - `app/src/main/java/com/smartisan/music/ui/cloud/CloudComponents.kt`（986 行）sha256 `9b215fec9fc54e52…`
  - `app/src/main/java/com/smartisan/music/ui/cloud/CloudMusicModels.kt`（+72 行）sha256 `1c272fe441b85620…`
  - `app/src/test/java/com/smartisan/music/ui/cloud/CloudHomeModelTest.kt`（378 行，新增）sha256 `58e002b063401c1a…`
- 方法：盲审 `git diff` 与当前源码；核验资源/Smartisan 帮助函数/调用点；读取 PRD 验收标准与主树测试结果 XML。未读取 T02/T03/T04 的 `result.md` 作为依据。

## 结论

**有条件通过（A5 尚未完成）**。代码层满足“首屏不再使用三个大选项卡片、入口改紧凑行/分组、复用真实回调与 Smartisan 组件、单底栏与子页栈不变、状态不回归”的约束，单测全量通过；但 A5 的**发布构建与设备/截图验收尚未完成**，且首屏入口密度存在需要 lead 裁决的 UX 风险与一处未证实文案：

1. 首屏 10 个入口行（约 600dp）位于所有真实内容之前，首屏几乎只有导航行，与 PRD A2 “推荐内容直接进入分区列表/横滑内容”“降低首屏噪音”的意图存在偏离风险。
2. 无设备/模拟器截图与暗色/安全区/小屏/子页返回实测；`assembleRelease` 的新产物已在 04:13 生成（源码改动后），但 T05 无法查看构建日志/独立复跑。
3. `每日 6:00 更新` 文案未在当前可见 PRD 证据中出现，需按作者 APK 证据核实或删除。

## A5 与全局验收逐项

| 验收项 | 结论 | 证据与说明 |
|---|---|---|
| 1. 首屏不再出现 3+ 并列大选项卡片 | 字面通过，视觉层级待验证 | `CloudMusicPage.kt:457-490` 将旧 `CloudEntryGrid`（3 列卡片）与 chip 行替换为“发现”6 行 +“我的”4 行紧凑分组行（60dp/行，`CloudComponents.kt:751-853`）。`CloudEntryGrid` 仅保留为未使用的兼容包装（`CloudComponents.kt:859-867`）。首屏信息层级有 P1 风险，见 F1 |
| 2. 唯一底栏入口、子页栈、真实回调不回归 | 通过 | 本轮未改导航/底栏/子页文件；10 个入口 ID 一一映射到既有回调 `onOpenDaily/onOpenPlaylistSquare/onOpenFm/onOpenChartsArtists/onOpenRadio/onOpenDiscover/onOpenMyMusic/onOpenLikes/onOpenCloudDrive/onOpenPlayRank`（`CloudMusicPage.kt:471-489`，回调源 `:185-214`）；未改 `CloudMusicController`、`CloudHomePreferenceStore`、登录/播放/状态源；未新增依赖 |
| 3. 复用 Smartisan 标题栏/颜色/字体/分割线/selector/触摸反馈 | 通过 | `CloudTitleBar` 复用 `SmartisanTitleBar`（`CloudComponents.kt:67-82`）；分组行用 `group_list_item_bg_*` + `list_content_item_*_shadow` 与 `smartisanShadowBackground`；分割线用 `listview_divider_color/listview_dividerHeight`；按钮/输入/选择器全部用既有 selector + `cloudClickable` 按压态；未引入 Material 组件或新 UI 依赖 |
| 4. 未登录/加载/空/失败/已登录状态可读且不伪造内容 | 通过（静态 + 单测） | `cloudHomeContentMode`（`CloudMusicModels.kt:216-225`）保持原渲染优先级：无快照时 Loading/Unavailable/Error，有快照即 Content，否则 Empty；`CloudMusicPage.kt:493-527`；各分区补未登录提示并调用既有 `onLogin`（`:536/569/597/626`）；刷新失败保留旧快照逻辑由控制器负责且未改，10 项新单测覆盖。注：`Ready` 无快照由原先“不渲染”改为 Empty 卡片，属改善 |
| 5. 暗色模式、底栏/播放条安全区、小屏滚动不遮挡/不横向溢出 | 未验证（静态风险） | 颜色均为 `values-night` 可切换的 Smartisan token；`LazyColumn` 保留调用方 `bottomContentPadding`；偏好选择器 `softWrap=false` 无 overflow、行高 36dp，大字/窄屏存在裁剪风险（F6）；无设备实测 |
| 6. 构建、单测、diff check | 通过（lead 侧产物） | `git diff --check` 通过（exit 0）；主树 `:app:testDebugUnitTest` 全部 63 个测试类 / 352 项在 04:12 刷新且 0 失败（含 `CloudHomeModelTest` 10 项，隐含 debug Kotlin 编译通过）；`app/build/outputs/apk/release/SmartisanMusic-Revived-0.4.0.apk` 已于 04:13 重新生成（源码改动在 04:04–04:07 之后），表明 `assembleRelease` 成功。T05 环境无 JDK（`JAVA_HOME` 未设置，访问守卫阻止读取工作区外 JDK），无法独立复跑或查看构建日志 |
| 7. 报告含作者 APK 对照依据、逐像素限制、修复前后截图 | 未完成 | 本任务无设备/截图产物；需 lead 补齐后写入最终报告 |

## 问题清单

### P1（需 lead/用户裁决或 A5 收尾前处理）

- **F1 首屏入口密度与内容可见性（UX 风险）**
  - 现状：`CloudMusicPage.kt:457-490` 在搜索、账号行之后渲染 10 个 60dp 入口行（6+4）+ 2 个组头（`CloudMusicPage.kt:680-686`），之后才是偏好选择器与真实内容分区。按静态估算，入口部分约 850dp，典型 600–650dp 的首屏视口只显示搜索/账号/“发现”组大部分行与“我的”组开头，看不到最近播放/每日歌曲推荐/推荐歌单。
  - 冲突点：PRD `cloud-home-author-style-refinement.md:44` 要求“推荐内容直接进入分区列表/横滑内容，而不是先经过大卡片导航”“降低首屏噪音”；`:70` 要求“首屏信息层级清晰”。且入口“每日歌曲推荐”与下方同名分区重复，“发现音乐/歌单广场/推荐歌单”三处语义重叠。
  - 建议：按作者 APK 首页证据（T01）核对入口数量与位置；若按作者版确为 10 行，则记录理由；否则缩减入口（保留 5 个核心或改为更轻的 chip/分组）或把内容分区上移至入口之前。

- **F2 A5 视觉证据缺口（验收阻塞）**
  - 构建已观察到新产物：release APK 04:13 刷新（晚于源码 04:04–04:07 的最后修改），单测 04:12 全量通过；需在最终报告中记录 gradle 日志与 APK 哈希（T05 无法查看构建日志）。
  - PRD A5 要求设备/模拟器检查首屏、滚动、未登录/已登录、失败态、暗色、底栏、子页返回并记录修复前后截图；目前 T05 无这些产物。作者 APK 因 arm64-only 无法装在 x86 模拟器不影响运行本项目 debug APK 做截图。

### P2（建议处理或记录理由）

- **F3 未证实文案**：`CloudMusicModels.kt:167` 的“根据你的音乐口味生成 · 每日 6:00 更新”中“每日 6:00 更新”未出现在当前 PRD 引用证据（仅列标签）中。若不是作者 APK 原文字样，属于虚构服务承诺，应删除时间部分或改用证据中的文案。
- **F4 入口无图标**：PRD `:33` 的验收写法为“入口改为作者式紧凑行/分组/图标入口”；`CloudEntryRow` 已支持 `iconRes`（`CloudComponents.kt:779-790`），但 `CloudMusicPage.kt:466-489` 未传任何图标，全为箭头。需按作者首页确认是否应给入口配图标。
- **F5 硬编码中文与资源闲置**：`CloudMusicModels.kt:134-135/165-177`、`CloudHomeEntryGroupHeader`（`CloudMusicPage.kt:680-686`）及未登录提示均为硬编码中文；旧 `cloud_entry_recommend/playlists/radio/artists/mine` 字符串资源变为未使用。若产品仅中文可接受，但建议至少为入口标签落 strings.xml，避免 lint/翻译一致性隐患。
- **F6 偏好选择器小屏/大字体风险**：`CloudComponents.kt:595-664` 行高 36dp（<48dp 触控建议），3 段等宽、`softWrap=false` 且无 overflow；窄屏/大字体时“只看我的内容”可能被裁剪，影响全局验收 5。建议允许省略号或按字体缩放降级。

### P3（轻微/信息）

- **F7 分割线细节**：`CloudTrackRow` 的 `showDivider` 默认 true（`CloudComponents.kt:360`）且无调用点传 false，分区最后一行后仍画分割线；带序号时 inset 固定 58dp（`:441`），而文本起点约 94dp，分割线会压在封面区域下。建议按作者列表样式确认 inset 与“仅行间分割线”。
- **F8 测试覆盖边界**：新增测试均为纯逻辑（`CloudHomeModelTest.kt`，10 项），未覆盖入口→回调映射、首屏是否出现大卡片、暗色/安全区、Compose 语义；A4 要求的“交互测试”目前只有静态映射。若要补，可把 entry→回调映射抽成可测函数或增加 Compose 语义测试。
- **F9 死代码/冗余**：`CloudEntryGrid`、`CloudEntryTile`、`cloudHomeEntriesFor` 在生产代码无调用（仅兼容/测试）；`CloudHomeEntry.subtitle` 可空但全部有值；`CloudMusicModels.kt` 注释“no entry invents new data”与 F3 的 6:00 文案表述不一致，建议同步修正。
- **F10 行为变化（正向）**：无快照且 phase=Ready 时旧代码不渲染任何状态，新 `cloudHomeContentMode` 返回 Empty 并显示“暂无内容”卡片（`CloudMusicPage.kt:493-527`），已由单测锁定；记录为有意改善而非回归。

## 验证记录（可复核）

- `git diff --check`：`exit 0`（04:10，主树）。
- `git status --short`：本轮云首页改动仅 `CloudComponents.kt`、`CloudMusicModels.kt`、`CloudMusicPage.kt` 修改 + `CloudHomeModelTest.kt` 新增；`structure.md` 为进入本轮前已存在的修改，`.harness/` 为未跟踪历史产物，均非本轮云首页改动。
- 源码修改时间：Page 04:04:11、Models 04:04:53、Components 04:05:02、测试 04:07:22；主树测试结果 04:12 刷新，与当前文件一致。
- 单测：`app/build/test-results/testDebugUnitTest/*.xml` 共 63 个文件、352 项测试、0 failure / 0 error（04:12，lead 侧运行，本文直接读取 XML 汇总）；其中 `CloudHomeModelTest` 10 项、`CloudMusicControllerTest` 5 项、`CloudSubpageControllerTest` 7 项全部通过。T04 证据 XML 也显示相同 3 个类 22 项通过（04:10:34）。
- 发布构建：`app/build/outputs/apk/release/SmartisanMusic-Revived-0.4.0.apk` 从 00:09（旧）刷新为 04:13（晚于源码 04:04–04:07），表明 lead 侧 `assembleRelease` 成功；T05 未查看 gradle 日志，最终报告需贴日志与 APK 哈希。
- T05 独立构建：尝试在主树执行 Gradle 被访问守卫拒绝（越界写入 app/build）；在 T05 副本执行因 `JAVA_HOME is not set and no 'java' command could be found in your PATH` 失败；工作区外 JDK/配置读取被守卫拒绝。未绕过。

## A5 签收前需完成

1. 在最终报告中记录 `:app:compileDebugKotlin :app:testDebugUnitTest :app:assembleRelease` 的完整结果与新 release APK（04:13）哈希；若随后源码再有改动需重跑。
2. 设备/模拟器截图与暗色、安全区、小屏、子页返回回归检查（含首屏截图）。
3. 对 F1（入口数量/位置）与 F3（6:00 文案）做裁决；如改动文案/入口顺序需同步更新 `CloudHomeModelTest.kt`。
4. 将上述证据与作者 APK 对照依据、逐像素限制、修复前后截图路径写入最终报告。

## 交付

- 本报告：`.harness/runs/run-20261220-cloud-author-style-v1/T05/review.md`
- 结构化结论：`.harness/runs/run-20261220-cloud-author-style-v1/T05/result.md`
- 未提交（无 commit）；HEAD 仍为 `aa02087`。
