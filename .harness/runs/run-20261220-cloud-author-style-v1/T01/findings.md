# T01 Findings — 作者 APK 云音乐首页证据与当前首页对照

- 任务：T01｜锚点 A1｜researcher｜只读调研（写入仅限本目录）。
- 作者基线：APK 0.4.0 revision `74fc5da`（附件 `音乐..apk`）。
- 证据来源：`T06/apk/dexdump-d.txt`、`T06/apk/resources.txt`（前序解包，不重新改 APK）；资源原图位于 `T03/apk/res/`。
- 限制：APK 仅含 `lib/arm64-v8a`，本地未运行 APK、未取得运行截图；本报告是反汇编 + 资源表证据，不声称逐像素复刻。所有“推断”均在下文标注。当前源码读取时已包含 T02/T03 的在途改动（工作树快照）。
- 证据置信度：**确认** = 字节码/资源表直接可见；**推断** = 由命名、资源与调用关系合理推出，需真机/截图复核。

## 0. 结论摘要

1. **作者首页首屏结构确认**（`Lt90.b` 的 section tag 顺序）：`quick-nav` → `personal-pair-cards` → (loading / error 条件项) → `daily-recommend-card` → `section-playlists-shelf`。不是三个大卡片，也不是“入口分组列表 + 数据分区”的形态。
2. **作者 quick-nav = 5 个图标+标签入口，无副标题**：我的 → 每日推荐 → 私人漫游 → 歌单广场 → 榜单歌手（`Lxa0` clinit，`Ljz.d` 只读 drawable + label）。当前实现是 **10 个入口、2 个分组（发现 6 + 我的 4）、每项 60dp、带副标题、无图标**，与作者 quick-nav 不是同一结构；PRD §5 A2 又明确要求“保留发现/我的/播放模式等现有真实入口”，因此这是 **PRD 与作者原版的张力**，需 lead 在 A5 决策，不能同时宣称两者都完全对齐。
3. **按当前组件常量估算，首屏在数据分区出现前已占约 850dp（不含标题栏/底栏）**：4 + 32 + 60 + 2×约27 + 10×60 + 约42 + 7×8 ≈ 848dp（`list_item_min_height=60dp`、搜索 32dp、偏好 36dp、8dp 间距）。常见首屏高度下用户看不到任何真实内容分区。“没有三个大卡片”达标，但作者式“紧凑、首屏有内容”的目标仍未达成。
4. **资源缺口确认**：作者 5 个 `net_icon_*`（90×90 RGBA、nodpi）**不在当前 `app/src/main/res`**；当前没有任何任务写范围覆盖 `app/src/main/res`（T03 回执明确“未改资源目录”）。若要补齐图标，必须先由 lead 扩展写范围或指定 A5 所有者。`cloud_entry_*` 5 条文案已在 `strings.xml:215-219`，可直接复用。
5. **可低风险对齐的点**：推荐歌单区头补“精选 N 张”+“歌单广场”动作（复用真实 `onOpenPlaylistSquare`/`recommendedPlaylists.size`）；每日推荐区可补作者式紧凑摘要卡（“根据你的口味 · N 首 · 播放每日推荐”），同时保留 PRD 要求的直接内容；把搜索/账号行保持轻量并确保不挤掉首屏内容。

## 1. 作者云音乐页骨架（证据）

| 项 | 作者 APK 证据 | 置信度 |
|---|---|---|
| 底栏 | 单 `cloud_music` 入口；`tabbar_cloud_music*` / `morepage_cloud_music_*`（`T07/findings.md:90-99`） | 确认（前序） |
| 子页栈 | `Lw90.b` 注册 test tag `cloud music title stack level 0`、`cloud music page stack level 0`；页面背景 `color/page_background` | 确认 |
| 云页顶栏 | `Lo90.f` 引用 `standard_icon_back_selector`、`standard_icon_settings_selector`、`search_btn_selector`；字符串 `tab_cloud_music`（云音乐）、`back`、`tab_local_search`（搜索）、`online_account_title`（网易云音乐账号） | 确认（方法类名=顶栏由资源/字符串组合推断，高置信） |
| 首页包装器 | `Lw90.d`（dexdump 行 3749837–3750738）：`Calendar` 取“月/日”，构造首页内容 lambda `Lt90`，经 `Lvw1.a(...)` 挂载；`page_background` | 确认 |
| 首页内容顺序 | `Lt90.b`（dexdump 行 3375093 起）按顺序注册 tag：`quick-nav`、`personal-pair-cards`、`loading`、`error`、`daily-recommend-card`、`section-playlists-shelf`；loading/error 为条件项 | 确认 |
| 首页是否有独立搜索框/账号行 | 首页内容 lambda `Lt90.b` 无搜索框/账号行 tag；顶栏含搜索 action 与账号设置 action；未发现独立账号行证据 | 确认（未发现≠不存在；仅限已反汇编类） |

**与当前实现的骨架差异**：`CloudHomeScreen` 是 `Column { CloudTitleBar("云音乐") ; LazyColumn { 搜索框 → 账号行 → 入口 → 偏好 → 数据分区 } }`（`CloudMusicPage.kt:419-677`）。作者顶栏的搜索/账号是顶栏 action；当前搜索是 32dp 独立搜索框、账号是 60dp 独立行（PRD A2 要求“账号状态作为轻量行”，因此账号行本身不算违规，但增加了首屏高度）。

## 2. 首页结构对照与可执行清单

| 作者区块 | 作者证据（确认/推断） | 当前实现（读取时工作树） | 差距 / 可执行动作 |
|---|---|---|---|
| `quick-nav` | **确认**：`Ljz.d` 遍历 `Lxa0` 的 5 项，只取 `.c` drawable 与 `.d` stringId；顺序：我的(`net_icon_my_music`, `cloud_entry_mine`) → 每日推荐(`net_icon_recommend`, `cloud_entry_recommend`) → 私人漫游(`net_icon_radio`, `cloud_entry_radio`) → 歌单广场(`net_icon_collection`, `cloud_entry_playlists`) → 榜单歌手(`net_icon_artist`, `cloud_entry_artists`)。资源为 90×90 nodpi PNG；无副标题字符串 | `CloudMusicPage.kt:457-489`：`cloudHomeEntries()` 10 项分“发现(6)/我的(4)”；`CloudEntryRow` 60dp、标题 17sp + 副标题 13sp、无图标（`iconRes` 默认 null）；2 个分组小标题 | **P0 决策**：若保 PRD 10 入口，建议保留 10 个真实回调但改用作者式**图标格（5 列/两行）或 2 列紧凑图标格**、去副标题/组标题，把入口区从约 600dp 压到 ≤150dp；若按作者 5 入口，需 lead 修改 T04 的 10 项测试与 PRD A2 措辞后另派。两者不能混称“完全还原作者”。 |
| `personal-pair-cards` | **推断（中）**：`Lvn.d` 出现“私人 FM / 不间断个性化漫游”“心动模式 / 红心与相似惊喜交替”“漫游序列 / 换一批”；`Lvn` 为 R8 合并 lambda 类，不能逐条归因 | 无成对卡片；“私人 FM”“电台”为两个分组入口行；无“心动模式”入口 | **P2**：可选加“私人 FM”紧凑卡；**禁止**为复活“心动模式/换一批”新增无真实回调的入口或伪造数据。若保留现状，在报告披露 author 该区未复刻。 |
| `daily-recommend-card` | **确认**：`Lw90.i` 使用 `group_list_item_bg_single`、`list_content_item_single_shadow`、`divider_soft`、`noalbumcover_120`、`float_btn_play_selector`；文案“ 首 · ”、“ · ”、“根据你的口味 · ”、“播放每日推荐”；日期由 `Lw90.d` 的“月/日”提供 | `CloudMusicPage.kt:555-589`：`CloudSectionHeader("每日歌曲推荐", daily.dateLabel, "查看全部")` + 有数据时 `LazyRow` 的 `CloudTrackCard`；无“播放每日推荐”按钮/口味摘要 | **P1**：在分区头/首项加作者式紧凑摘要（“根据你的口味 · N 首 · 播放每日推荐”，`N = daily.tracks.size`，`onClick = onOpenDaily`）；保留 `LazyRow` 以满足 PRD“推荐内容直接进入分区列表/横滑内容”。不新造数据。 |
| `section-playlists-shelf` | **确认**：`Lw90.j` 使用 `group_list_item_bg_single`、`list_content_item_single_shadow`、`text_emphasis`、`surface_raised`、`arrow3`、`list_item_left_right_margin`；文案“推荐歌单”“精选 X 张”“歌单广场”，箭头；推断为分组标题 + 推荐歌单行/横滑 | `CloudMusicPage.kt:620-661`：`CloudSectionHeader("推荐歌单", "分类与推荐")`，无右侧动作；关键词 chips 后跟 240dp `CloudCollectionRow` 横滑 | **P1**：把副标题改为真实计数“精选 {recommendedPlaylists.size} 张”（仅在有数据时显示）；给 `CloudSectionHeader` 传 `actionLabel="歌单广场"` + `onAction=onOpenPlaylistSquare`；保留 `CloudKeywordChip` 与 `CloudCollectionRow`。 |
| 数据分区顺序 | **确认**：作者首页内容 tag 顺序为 quick-nav → pair cards → daily card → playlists shelf；**未发现**“最近播放”/“最近收藏”/“偏好选择器” tag | `CloudMusicModels.kt:112-131` 默认顺序取决于偏好；`Mixed`=最近播放→每日→收藏→探索，`RecommendedFirst`=每日→最近播放→收藏→探索；当前 UI 还在入口与内容之间放 `CloudHomePreferenceSelector`（`CloudMusicPage.kt:490`） | **P1**：A5 优先把首页默认/首屏顺序调成“每日 → 推荐歌单 → 最近播放/收藏”（保留偏好选择器与 `MyContentOnly` 语义）；作者无偏好选择器证据，但 PRD A2 要求保留“播放模式”类真实入口，因此保留并放在内容之后或更轻量，不动持久化语义。改默认偏好属行为变更，需 lead 确认并用测试锁定。 |
| 搜索入口 | **确认**：作者顶栏有 `search_btn_selector` + `tab_local_search`；首页内容 lambda 未发现独立搜索框 | `CloudTitleBar` 无搜索 action（`CloudComponents.kt:68-82`）；搜索为 32dp 独立框（`CloudComponents.kt:206-234`） | **P2**：PRD A2 只要求“搜索入口保留”；可作为顶栏 action 收敛，或保留独立搜索框并在报告说明。若移动，必须保留 `onSearch` 与可发现性。 |
| 账号行 | **确认**：作者顶栏有 `standard_icon_settings_selector` + `online_account_title`（“网易云音乐账号”）；首页未发现账号行 tag | `CloudAccountRow` 60dp 独立行（`CloudComponents.kt:870+`，`CloudMusicPage.kt:455`），点击 `onLogin` | **P2**：PRD A2 明确“账号状态作为轻量行”，可保留；建议降到 44–48dp 或与搜索合并为一行，减少首屏占用。登录状态/回调不变。 |
| 三张大选项卡片 | 作者首页无对应结构 | 旧 `CloudEntryGrid` 大卡片已移除；遗留 `CloudEntryGrid` 现委托 `CloudEntryGroup`（`CloudComponents.kt:861-867`），无首页调用 | **P0 保持**：回归时确认首屏不再出现 3 个并列大卡片；不要恢复旧网格。 |

### 首屏高度测算（当前实现）

- `CloudSearchEntry`：32dp（`CloudComponents.kt:211`）。
- `CloudAccountRow` 与每个 `CloudEntryRow`：`heightIn(min = list_item_min_height)` = 60dp（`CloudComponents.kt:763`、`:884`；`res/values/smartisan_tokens.xml:53`）。
- 10 个入口 = 600dp；2 个组标题各约 27dp（12sp 文本 + 8/2dp padding，`CloudMusicPage.kt:680-685`）；偏好选择器 36dp + 6dp spacer（`CloudComponents.kt:606-608`）。
- 进入第一个数据分区前还有 Spacer 4dp、7 个 8dp item 间距（`CloudMusicPage.kt:447-490`）。
- 合计约 **850dp**（不含标题栏、底栏、底部 padding）。典型手机首屏可用高度约 640–800dp（需 A5 真机实测），当前首屏几乎只能看到入口列表；这是“紧凑结构”验收的最大风险。

## 3. 作者资源对照（可执行）

### 3.1 缺失的 5 个首页入口图标

来源：`T06/apk/resources.txt:2402-2410`；原图：`.harness/runs/run-20261219-netease-recovery-v1/T03/apk/res/`。

| 作者资源名 | APK 文件 | 规格 | 当前仓库 | 建议目标（若获授权） |
|---|---|---|---|---|
| `net_icon_artist` | `dE.png` | 90×90 RGBA PNG，nodpi，2643 B | **缺失** | `app/src/main/res/drawable-nodpi/net_icon_artist.png` |
| `net_icon_collection` | `nV.png` | 90×90 RGBA PNG，nodpi，4740 B | **缺失** | `app/src/main/res/drawable-nodpi/net_icon_collection.png` |
| `net_icon_my_music` | `UO.png` | 90×90 RGBA PNG，nodpi，1749 B | **缺失** | `app/src/main/res/drawable-nodpi/net_icon_my_music.png` |
| `net_icon_radio` | `Zt.png` | 90×90 RGBA PNG，nodpi，2687 B | **缺失** | `app/src/main/res/drawable-nodpi/net_icon_radio.png` |
| `net_icon_recommend` | `jv.png` | 90×90 RGBA PNG，nodpi，1976 B | **缺失** | `app/src/main/res/drawable-nodpi/net_icon_recommend.png` |

- 上述 5 个资源对应作者 `quick-nav` 的 5 个入口，映射来自 `Lxa0` clinit（见 §2）。
- 当前 `CloudEntryItem.iconRes` 为可选参数，`CloudEntryRow` 可渲染 36dp 图标（`CloudComponents.kt:676-681`, `:779-789`）；当前所有入口均未传 `iconRes`。
- **不得误用**：`morepage_cloud_music_*` / `tabbar_cloud_music_*` 是底栏/更多页选择器，不是首页入口图标（当前仓库仅有 `tabbar_cloud*` 与 `morepage_cloud_selector`，没有 `net_icon_*`）。若无法新增 5 张 PNG，可保持 `iconRes = null`，不要用错误的现有资源冒充作者图标。
- 写范围：PRD 把“必要 drawable/strings”列在 A3，但 T03 实际写范围只有 `CloudComponents.kt` 且回执声明“未改资源目录”。**补图标需要 lead 先指定写范围**（A5 或新任务）；T01 未改 `app/src`。

### 3.2 其他作者引用资源（当前仓库已有，复用即可）

| 作者引用 | 作者用途（证据） | 当前仓库 |
|---|---|---|
| `group_list_item_bg_single` / `list_content_item_single_shadow` | 首页分组卡/行（`Lw90.i`、`Lw90.j`） | 有（`res/drawable/`、`res/drawable-xxhdpi/`；已用于 `CloudEntryRow`/`CloudAccountRow`） |
| `noalbumcover_120` | 每日推荐封面占位（`Lw90.i`） | 有（`res/drawable-nodpi`、`xxhdpi`） |
| `float_btn_play_selector` | “播放每日推荐”按钮（`Lw90.i`） | 有（`res/drawable/`） |
| `divider_soft` | 卡内分割线（`Lw90.i`） | 有（颜色/资源，`CloudDivider` 已用 `listview_dividerHeight`） |
| `arrow3` | “歌单广场”入口箭头（`Lw90.j`） | 有（`res/drawable-night-xxhdpi/arrow3.png`） |
| `search_btn_selector` / `search_field` | 顶栏搜索 action / 搜索框 | 均有 |
| `standard_icon_back_selector` / `standard_icon_settings_selector` | 顶栏返回/账号设置 | 均有 |
| `text_emphasis` / `text_tertiary` / `list_text_color_small` / `playing_red` | 标题、副标题、播放强调色 | 有（颜色/状态资源） |
| `list_item_left_right_margin` | 歌单区边距（12dp） | 有（`smartisan_tokens.xml:52`） |

### 3.3 文案对照

已存在于 `app/src/main/res/values/strings.xml`：
- `cloud_entry_mine` 我的 / `cloud_entry_recommend` 每日推荐 / `cloud_entry_radio` 私人漫游 / `cloud_entry_playlists` 歌单广场 / `cloud_entry_artists` 榜单歌手（:215-219）。
- `tab_cloud_music` 云音乐（:16）、`tab_local_search` 搜索（:64）、`online_account_title` 网易云音乐账号（:245）。

对照当前 `CloudMusicModels.kt:165-177` 的入口标签（硬编码）：
- 每日歌曲推荐 ← 作者页面标题“每日歌曲推荐”（quick-nav 标签为“每日推荐”）
- 歌单广场 ← 完全一致
- 私人 FM ← 作者 pair card/子页语义（quick-nav 标签为“私人漫游”；当前另有“电台”入口）
- 榜单与歌手 ← 作者页面标题（quick-nav 标签为“榜单歌手”）
- 我的云音乐 ← 作者页面标题（quick-nav 标签为“我的”）
- 其余：电台、发现音乐、我喜欢的歌曲、云盘、听歌排行 ← 来自作者子页语义，不是 quick-nav 5 项。

结论：当前标签是“子页标题”层的作者文案，PRD §2 也引用这些词；若 A5 改成 5 入口图标格，应改用 `cloud_entry_*` 的 quick-nav 文案（已有资源），不要混用两层标题造成同名不同物。

作者文案中当前仍缺失、且与本轮首页强化有关：
- “播放每日推荐”“根据你的口味”（每日卡）
- “精选 X 张”“歌单广场”（歌单区头；歌单广场已有资源/现有文案）
- “私人 FM / 心动模式 / 不间断个性化漫游 / 红心与相似惊喜交替 / 漫游序列 / 换一批”（pair cards 区，**推断**）
- 这些新文案当前未进入 `strings.xml`；T02 已把部分（如“不间断个性化漫游”）硬编码在 `CloudMusicModels.kt`。A3/A5 若增补资源需先获得写范围；不要求为了本地化强行外置，但不要在未验证来源时新增伪文案。

## 4. 验收/集成检查清单（按优先级）

**P0（必须，回归/范围）**
- [ ] 首屏不存在 3 个及以上并列大选项卡片；`CloudEntryGrid` 首页调用保持移除。
- [ ] 10 个（或 lead 最终决定的 5 个）入口各自的既有回调原样保留：`onOpenDaily/onOpenPlaylistSquare/onOpenFm/onOpenChartsArtists/onOpenRadio/onOpenDiscover/onOpenMyMusic/onOpenLikes/onOpenCloudDrive/onOpenPlayRank`（`CloudMusicPage.kt:471-483`）；搜索、登录、刷新、播放、子页栈、唯一底栏不变。
- [ ] 首屏高度问题：入口区不再独占首屏（见 §2 测算）；若保留 10 入口，优先改紧凑图标格/缩短行高/去副标题与组标题。请 A5 在设备上截图确认至少露出“每日推荐/推荐歌单”之一。
- [ ] 保持 loading/empty/error/未登录状态与刷新逻辑；不伪造数据。
- [ ] 作者图标/文案资源若补齐，先取得 `app/src/main/res` 写范围；否则如实记录“无 net_icon_*”限制，不声称像素级还原。

**P1（建议，增强作者风格）**
- [ ] 推荐歌单区头：副标题真实计数“精选 N 张”，右侧动作“歌单广场”调用现有 `onOpenPlaylistSquare`（`CloudMusicPage.kt:621` 与 `:490` 已有入口回调，可复用）。
- [ ] 每日推荐区：增加作者式紧凑摘要/播放入口（`onOpenDaily`），或明确在报告记录“保留横滑曲目作为 PRD 直接内容，未复刻作者单卡”。
- [ ] 默认分区顺序向作者靠拢：每日 → 推荐歌单 → 最近播放/收藏；保留偏好选择器与存储语义（涉及默认值/测试，需 lead 确认）。
- [ ] 若加 `net_icon_*`：按 §3.1 映射补 5 张 PNG，并在 `cloudHomeEntries()` 关联的 5 个入口传 `iconRes`；其余 5 个扩展入口不强行配作者图标。

**P2（可选，需权衡）**
- [ ] 搜索/账号 action 收敛到顶栏（作者证据：`Lo90.f`）或保留现状；PRD 允许保留搜索入口与轻量账号行。
- [ ] 私人 FM/心动模式成对卡（作者 `personal-pair-cards` 推断）：仅在有真实回调时实现；当前无“心动模式”独立回调证据，禁止新增伪入口。
- [ ] 作者 pair cards 的“漫游序列/换一批”文案不搬到首页，除非有真实行为。

## 5. 风险与待决问题

1. **5 vs 10 入口**：作者 quick-nav = 5 个 icon+label；PRD §5 A2 与 T04 测试（`CloudHomeModelTest.kt:82-89,127-138`）锁定 10 个、两组、带副标题。当前 T02 实现按 PRD 落地，但偏离作者原版。需 lead 在 A5 前明确“按 PRD 保留 10 个（但改紧凑样式）”还是“按作者收敛 5 个（同步改 PRD/测试）”；否则验收标准互相冲突。
2. **首屏高度**：当前 10×60dp 入口 + 组标题 + 搜索/账号/偏好，实测前约 850dp；这是比“是否出现大卡片”更可能被用户感知的问题。
3. **资源写范围**：`net_icon_*` 缺失且无任务拥有 `app/src/main/res`；A3 的 PRD 影响文件虽写“必要 res/drawable/strings.xml”，T03 实际未改。补资源需重新派发或 A5 写入，避免越权。
4. **测试/构建**：T02/T03 回执均称 Gradle 被写范围门禁拒绝，尚未编译/单测；T01 只读未运行构建。A5 必须运行 `:app:compileDebugKotlin`、`:app:testDebugUnitTest`、`:app:assembleRelease` 与 `git diff --check`，并验证暗色/安全区/小屏。
5. **证据边界**：`Lvn` 等 R8 合并类导致部分首页文案无法逐项归因；APK 仅 arm64-v8a，未运行、无截图。报告中应保持“信息架构/资源语言对照，不声称逐像素”。
6. **工作树快照**：本清单读取时 T02/T03 改动已在工作树；若 A5 后续继续改动，行号/差值需重新核对。

## 6. 复现命令/证据索引

- 资源表（net_icon_*）：`T06/apk/resources.txt:2400-2412`。
- 首页 tag 顺序：`dexdump-d.txt` 中 `Lt90.b`（行 3375093 起，至 3375366 `Lt92` 前）。
- `Lw90.d` 首页包装器：行 3749837–3750738；`Lw90.i` 每日卡：行 3754198 起；`Lw90.j` 歌单区：行 3755621 起；`Lo90.f` 顶栏：行 2293081 起。
- `Ljz.d` 入口栏：行 1789395 起；`Lxa0` 枚举及资源顺序见前序 `ui_evidence.txt` / 本报告 §2。
- 所有证据文件均在 `.harness/runs/run-20261219-netease-recovery-v1/` 与 `.harness/runs/run-20261219-netease-complete-v1/` 下；T01 未改动它们。
