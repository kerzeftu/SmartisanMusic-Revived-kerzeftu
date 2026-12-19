# 云音乐首页作者版风格回归与小改 PRD

## 1. 目标与非目标

**目标**：以作者 APK 0.4.0（revision `74fc5da`）的云音乐页为视觉与信息架构基线，保留现有网易云真实数据、登录、播放和子页能力，只对首页做克制的 UI 回归与小改，使其重新符合锤子音乐的标题栏、留白、分组、图标和底栏语言。

**非目标**：不重新设计整套网易云产品；不新增底栏目的地；不删除现有真实数据能力；不伪造作者 APK 没有证据的接口；不改 Room/DataStore 身份、播放器或网络协议。

## 2. 现状与约束

- 当前入口为 `app/src/main/java/com/smartisan/music/ui/cloud/CloudMusicPage.kt:420-612` 的 `CloudHomeScreen`。
- 当前首页依次显示搜索框、账号行、五项 `CloudEntryGrid`、一排快捷 chips、偏好选择器和数据分区；用户明确反馈“首页内容也不要放三个大选项在那”，要求以作者版为基线而非另起炉灶。
- 当前云音乐组件集中在 `app/src/main/java/com/smartisan/music/ui/cloud/CloudComponents.kt`；子页在 `CloudSubpages.kt`；首页状态/偏好在 `CloudMusicModels.kt`、`CloudHomePreferenceStore.kt`、`CloudMusicController.kt`。
- 作者 APK 证据：单一 `cloud_music` 底栏入口；有 `CloudMusicPage` 子页栈；首页/设置使用作者版云音乐资源与文案；云音乐资源包括 `tabbar_cloud_music`、`tabbar_cloud_music_down`、`tabbar_cloud_music_selector`、`morepage_cloud_music_pressed`、`morepage_cloud_music_selector`（证据：`.harness/runs/run-20261219-netease-complete-v1/T07/findings.md:90-99`）。
- 作者 APK 证据中的首页/子页语义包括“每日歌曲推荐”“推荐歌单”“歌单广场”“私人 FM”“榜单与歌手”“我的云音乐”“云盘”“我喜欢的歌曲”“听歌排行”等（证据：`.harness/runs/run-20261219-netease-complete-v1/T07/findings.md:90-99`）。
- 当前构建使用 Jetpack Compose；必须复用现有 Smartisan 组件、颜色资源、标题栏、选择器和 `rememberSmartisanDrawablePainter`，不得引入新的 UI 依赖。
- 本轮视觉验收优先以作者 APK 资源/文案证据与用户提供的作者版截图为准；由于本地 x86 模拟器无法运行 arm64-only 作者 APK，无法声称完成逐像素截图对照。

## 3. 硬约束段

- **作者版作为基线，基于他小改**（来源：用户原话）。
- **首页不放三个大选项/大卡片作为主视觉**（来源：用户原话）。
- **UI 必须符合锤子风格**（来源：用户原话）。
- **保留真实云音乐能力，只调整视觉与信息层级**（来源：代码事实：`CloudMusicPage.kt:191-214` 已接入真实 source/controller 与播放回调）。
- **单一云音乐底栏入口，子页在云音乐内部栈中展开**（来源：代码事实：`CloudMusicPage.kt:39-80`；APK 证据：`T07/findings.md:90-99`）。
- **不新增第二播放器、第二会话或第二缓存**（来源：PRD/既有架构约束；代码事实：`T07/findings.md:101-111`）。

## 4. 已澄清

| 问题 | 结论 | 影响 | 来源 |
|---|---|---|---|
| 视觉基线 | 作者群发 APK 0.4.0，而不是当前中性首页 | 以作者版的信息顺序、资源和 Smartisan 组件为主 | clarify#1（用户本轮明确） |
| 首页入口密度 | 不使用三个并列大选项作为首屏主视觉 | 入口改为作者式紧凑行/分组/图标入口 | clarify#2（用户本轮明确） |
| 改动范围 | 先改云音乐首页视觉与信息架构，子页功能保持可达 | 降低回归风险，暂不重做所有子页 | clarify#3（用户本轮明确） |

## 5. 方案主体

### A1 作者版视觉基线复核

整理作者 APK 可确认的资源、标题、入口层级与当前 Compose 组件的对应关系，形成实现清单；不得以当前首页的中性卡片布局反推作者设计。

### A2 首页信息架构回归

将首屏改为作者式紧凑结构：标题栏与搜索入口保留；账号状态作为轻量行；把每日推荐、推荐歌单、私人 FM 等变为紧凑的入口行/分组入口，不再用三个并列大卡片占据首屏；推荐内容直接进入分区列表/横滑内容，而不是先经过大卡片导航。保留“发现/我的/播放模式”等现有真实入口，但降低首屏噪音。

### A3 Smartisan 视觉语言实现

复用现有 `SmartisanTitleBar`、颜色资源、字体层级、细分割线、选择器 drawable 与 `rememberSmartisanDrawablePainter`。统一圆角、边距、行高和触摸反馈，使首页更接近作者版的克制、规整、轻量层级；避免通用 Material 大卡片、过大的圆角和无来源的装饰。

### A4 数据与状态适配

首页重排不得改变 `CloudMusicController`、`CloudHomePreferenceStore`、登录状态、刷新/失败/空状态、播放回调和子页栈。为新的入口行/分区补齐明确的 loading、empty、error 和未登录提示；点击路径仍调用已有真实回调。

### A5 回归验证与视觉验收

在可运行的 Android 模拟器/设备上验证首屏、滚动、未登录、已登录数据、失败态、暗色模式、底栏和子页返回；执行 Compose/Kotlin 单测与 release 构建。记录当前截图与修复后截图，重点检查：首屏不再出现三张大选项、标题/搜索/账号层级、作者资源使用、锤子风格一致性。

## 6. 拆分锚点清单

| 锚点ID | 一句话目标 | 执行角色 | 预估影响文件 | 依赖锚点 |
|---|---|---|---|---|
| A1 | 固化作者 APK 资源与首页结构映射 | researcher | `.harness/runs/.../T01`、资源/现有 UI 只读 | — |
| A2 | 重排 `CloudHomeScreen` 的首页入口和内容顺序 | implementer | `CloudMusicPage.kt`、`CloudMusicModels.kt` | A1 |
| A3 | 复用 Smartisan 组件并调整云首页视觉细节 | implementer | `CloudComponents.kt`、必要的 `res/drawable`/`strings.xml` | A1、A2 |
| A4 | 更新首页状态/交互测试与回归快照说明 | tester | `app/src/test/java/com/smartisan/music/ui/cloud/*`、run report | A2、A3 |
| A5 | 集成构建、设备截图和差异审查 | integrator | `CloudMusicPage.kt`、报告、APK 产物 | A2、A3、A4 |

## 7. 全局验收标准

1. 首屏不再出现三个或更多并列的大型主选项卡片；入口采用作者式紧凑行/分组，首屏信息层级清晰。
2. 云音乐页保留唯一底栏入口；子页进入、系统返回、搜索、登录、刷新、播放和现有真实数据回调均不回归。
3. 首页使用现有 Smartisan 标题栏、颜色、字体、分割线、drawable selector 和触摸反馈；不新增 Material 视觉体系或 UI 依赖。
4. 未登录、加载中、空数据、网络失败、已登录推荐数据均有可读状态，且不伪造云端内容。
5. 暗色模式、底部播放条/底栏安全区和小屏滚动不出现遮挡或横向溢出。
6. `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleRelease` 成功；`git diff --check` 成功；新增/修改测试通过。
7. 交付报告记录作者 APK 对照依据、无法逐像素验证的限制，以及修复前后截图路径。

## 8. 风险与开放问题

- 作者 APK 为 arm64-only，本地 x86 模拟器无法直接安装；需要用户提供的作者版截图、APK 资源/DEX 证据和当前设备截图共同作为视觉依据。
- 作者 APK 的部分首页细节来自混淆后的 Compose/资源实现，无法保证逐像素复刻；本轮验收以信息架构、资源语言和 Smartisan 风格一致为主。
- 当前工作树有历史 `.harness` 未跟踪逆向产物；实现时必须只提交本轮受控源码与报告，避免把 APK 解包临时文件纳入提交。
- 如果用户希望连子页也逐页复刻，需要另开一轮范围，避免本轮首页小改失控。
