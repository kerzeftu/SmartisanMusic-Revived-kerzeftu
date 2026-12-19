# T04 Result — 云音乐首页结构/状态回归测试

## Result Block

- task: T04 | anchor: A4 | role: tester
- status: completed
- commit: 未创建提交（工作树改动由主代理收口）
- changed files:
  - 新增 `app/src/test/java/com/smartisan/music/ui/cloud/CloudHomeModelTest.kt`
  - 新增 `.harness/runs/run-20261220-cloud-author-style-v1/T04/result.md`
  - 新增 `.harness/runs/run-20261220-cloud-author-style-v1/T04/evidence/test-results/TEST-com.smartisan.music.ui.cloud.CloudHomeModelTest.xml`（及其余 2 个云测试套件 XML）
- 未触碰：`app/src/main` 任何生产源码、`structure.md`、`subagent.md`、PRD、其他任务目录

### 覆盖内容（10 个纯 JVM 用例）
1. `homeEntriesAreUniqueOrderedAndGroupedForCompactHome`：`cloudHomeEntries()` 10 项、id/label 均唯一、分组顺序“发现(6) → 我的(4)”、逐项顺序与文案（每日歌曲推荐→歌单广场→私人 FM→榜单与歌手→电台→发现音乐→我的云音乐→我喜欢的歌曲→云盘→听歌排行）、重复调用稳定。
2. `homeEntryCountsMatchGroupLabels`：分组计数、`CloudHomeEntryGroup.label`、`cloudHomeEntriesFor()`、两组无交集且拼接等于全量。
3. `homeSectionOrderPerPreferenceIsStableAndHasNoDuplicates`：三种 `CloudHomePreference` 的 `cloudHomeSections()` 精确顺序、无重复；`MyContentOnly` 不出现 `DailyRecommendation`/`Explore`。
4. `contentModeNeverTreatsUnloadedOrFailedStateAsContent`：`cloudHomeContentMode()` 对 Loading/Unavailable/Error/Offline/Ready 与带快照状态（含 Error/Unavailable 保留旧快照）的映射。
5. `loadingStateIsShownUntilSourceResponds`：以 `CompletableDeferred` 挂起源，验证加载中 phase=Loading、refreshing=true、snapshot=null，完成后 Ready/Content。
6. `emptySuccessRemainsAnEmptyLibraryWithoutFabricatedContent`：空 `CloudHomeSnapshot()` 成功结果保持 Ready/Content + 空数据 + SignedOut，不补造推荐/最近内容。
7. `failureAndUnavailableWithoutSnapshotNeverBecomeContentOrEmptyLibrary`：Failure→Error、Unavailable→Unavailable，均 snapshot=null 且带可重试 notice（“网络异常”/“网易云音乐暂不可用”）。
8. `refreshKeepsPreviousSnapshotAndShowsNoticeOnFailure`：成功→刷新失败保留旧快照并显示 notice；随后成功空结果清 notice。
9. `inFlightRefreshDoesNotHideLoadedContent`：刷新进行中 phase/快照保持、refreshing=true；失败后保留快照并显示“刷新失败”。
10. `staleResultIsOfflineContentWithNoticeAndSignedOutProfileIsNotInvented`：Stale→Offline/Content + “离线缓存” notice；`CloudLoginUiState.SignedOut` 透传不被伪造。

### 验证
- 主工作区 `./gradlew` 被写范围门禁拒绝（工程根不在声明写范围），未绕过；改为把当前工作区源码复制到 T04 隔离目录执行，验证后已删除该副本，仅保留 XML 证据。
- 环境：`JAVA_HOME=/home/kerze/work/.chuimeng-tools/jdk21`，`ANDROID_HOME=/home/kerze/LocStudio/.android-sdk`。
- 受影响测试：`./gradlew :app:testDebugUnitTest --tests "com.smartisan.music.ui.cloud.*" --console=plain` → BUILD SUCCESSFUL；`CloudHomeModelTest` tests=10, failures=0, errors=0。
- 全量：`./gradlew :app:testDebugUnitTest --console=plain` → BUILD SUCCESSFUL；63 个套件，tests=352, skipped=0, failures=0, errors=0。
- 测试文件无行尾空白（grep `[ \t]+$` 无匹配）。
- 测试执行时已包含 T02 `CloudMusicModels.kt`/`CloudMusicPage.kt` 与 T03 `CloudComponents.kt` 的最终改动，`compileDebugKotlin`/`compileDebugUnitTestKotlin` 均成功。

### 风险 / 待集成确认
- T01 草稿提示作者 APK 首页 quick-nav 实为 5 个入口（我的→每日推荐→私人漫游→歌单广场→榜单歌手）；当前断言锁定 T02 已落地的 10 入口“发现/我的”两组模型。若 MERGE 决定按作者 5 入口收敛，需同步调整 `CloudHomeModelTest.kt` 的前两个用例。
- 测试为纯 JVM 模型/控制器层；Compose 渲染层（首屏不出现三张大卡片、暗色、安全区、真实回调点击）仍依赖 A5 的编译/设备验收。
- 无设备/截图验证；作者 APK 为 arm64-only，逐像素对照不可得。
