# T03 Result — CloudComponents.kt Smartisan 视觉回归与紧凑入口组件

状态：完成（编译/测试受权限门禁阻断，见「验证」）

## 改动摘要（仅 app/src/main/java/com/smartisan/music/ui/cloud/CloudComponents.kt）
- 新增 `CloudDivider`：复用 `listview_dividerHeight` + `listview_divider_color`，支持 `startInset`（列表文字对齐）。
- 标题栏/文本/按钮/搜索/状态/加载/占位组件统一到锤子资源：
  - `CloudSectionHeader`：16sp Medium 标题 + 13sp 副标题，18dp/6dp 间距，`PlatformTextStyle(includeFontPadding = true)`。
  - `CloudTextButton`：4dp 圆角 + `red_btn_text_color_selector` 按压态。
  - `CloudFillButton`：`btn_red_bg_selector`（enabled/pressed 状态）+ 红色状态字，最小高 38dp。
  - `CloudSearchEntry`：`search_field` 9-patch 32dp + `search_bar_left_icon`。
  - `CloudNoticeBar` / `CloudStateCard`：`surface_raised_soft` + 4dp 圆角 + `setting_item_summary_text_color`。
  - `CloudArtworkPlaceholder`：默认 48dp + `noalbumcover_120` + 2dp 圆角。
- 列表行统一选择器与分割线：
  - `CloudTrackRow`：`listview_selector` 按压底、60dp 行高、序号 `song_index_text_color`、标题/副标题走 `setting_item_text_color`/`list_text_color_small`、`btn_more_selector` 更多按钮（保留 `onTrackMore`/`index` 回调与 `showDivider` 可选分割线）。
  - `CloudCollectionRow`：`listview_selector`、48dp 封面、16sp 标题、13sp 副标题、尾部 `selector_list_content_item_arrow`；新增私有 `cloudCollectionSecondaryLine` 避免 kind 文案重复。
  - `CloudTrackCard`：4dp 圆角 + `listview_selector`。
  - `CloudKeywordChip`：`search_badge_grey(_p)` 30dp 芯片，`settings_item_tips_text_size` 13.5sp。
  - `CloudHomePreferenceSelector`：`selector_small_btn_filter_left/middle/right` 分段按钮（activated=选中）+ `filter_button_text_color` + `selectableGroup`/`selectable` 语义保持。
- 紧凑入口：新增 `CloudEntryRowPosition`（Single/Top/Middle/Bottom 对应 `group_list_item_bg_*` + `list_content_item_*_shadow`）、`CloudEntryRow`（60dp 组列表行，可选 36dp 图标、标题 17sp/副标题 13sp、状态色、尾部箭头）与 `CloudEntryGroup(entries, modifier)`。
  - `CloudEntryItem` 保留 `label/subtitle/onClick` 并在末尾追加可选 `@DrawableRes iconRes: Int? = null`（源码兼容）。
  - `CloudEntryGrid(entries, modifier, columns)` 保留签名，改为委托 `CloudEntryGroup`，首页不再渲染大卡片。
- `CloudAccountRow`：`group_list_item_bg_single` + `list_content_item_single_shadow` 分组行、60dp、36dp 头像、状态色、尾部箭头；`CloudAccountAvatar` 保持 36dp 圆形。
- 保留所有既有 public/internal 函数签名与回调（`CloudTitleBar`、`CloudSearchEntry`、`CloudStateCard`、`CloudCollectionRow`、`CloudTrackRow`、`CloudKeywordChip`、`CloudHomePreferenceSelector`、`CloudAccountRow` 等），未新增依赖、未改资源目录、未改状态/播放/会话逻辑。

## 协作
- 已核对 T02 在 CloudMusicPage.kt 的调用：`CloudEntryGroup(entries = ...)` 与 `CloudEntryItem(label, subtitle, onClick)` 与当前签名兼容；T02 已移除首页 `CloudEntryGrid` 调用。
- 已通知 t02-home-layout：CloudComponents.kt 写入完成，签名未变，可编译核对。

## 验证
- `git diff --check`：通过（输出 DIFF_CHECK_OK；CloudComponents.kt 为 625 insertions / 172 deletions）。
- 资源静态核对：所引用的 dimen/drawable/color/color-state 资源均存在于 `app/src/main/res`（含 night tokens `list_text_color_small`/`listview_divider_color`/`setting_item_*`/`song_index_text_color`）。
- 编译尝试：`./gradlew :app:compileDebugKotlin --console=plain` 被工具权限门禁拒绝：`[access: 越界写入] ... /home/kerze/SmartisanMusic 不在这次派发声明的写入范围内（...CloudComponents.kt、.../T03）`，未绕过门禁；因此 Gradle 编译与单测未由本任务执行，需主代理/合并阶段在放宽权限后运行 `./gradlew :app:testDebugUnitTest`、`./gradlew :app:assembleDebug`。
- T02 反馈（m00340）：T02 在其写范围下编译同样被门禁拒绝（根目录不在 T02 声明写范围），已在 T02/result.md 记录，需 A5 执行构建验证；T02 已静态核对 CloudComponents.kt 最终签名兼容。

## 风险与限制
- 未做设备/模拟器逐像素对照（作者 APK arm64-only，PRD 已说明）。
- 触觉/焦点状态基于现有 `collectSmartisanPressedAsState` / `collectIsFocusedAsState` 与颜色状态列表；未新增无障碍语义之外的行为。
- `CloudEntryGrid` 的 `columns` 仅保留源码兼容，@Suppress("UNUSED_PARAMETER")；后续若无调用方可清理。
- 分割线 `CloudTrackRow` 的 inset：有 index 时为 58dp，否则 `common_padding_left + listview_item_image_width`（60dp），可按需在合并阶段微调。
