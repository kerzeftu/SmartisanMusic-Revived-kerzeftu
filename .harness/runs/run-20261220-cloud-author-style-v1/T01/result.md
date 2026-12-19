# T01 Result — 作者 APK 云音乐首页证据对照（researcher）

- 任务：T01｜锚点 A1｜角色 researcher｜只读调研
- 状态：completed（未修改业务源码；仅写本任务目录）
- 交付物：
  - `.harness/runs/run-20261220-cloud-author-style-v1/T01/findings.md`（主报告）
  - `.harness/runs/run-20261220-cloud-author-style-v1/T01/result.md`（本文件）
- 输入：PRD、前序 T07 findings、`CloudMusicPage.kt:420-612`、`CloudComponents.kt:1-220`、作者 APK（arm64-v8a，未运行）；另核对 T06 反汇编/资源表与 T03 解包原图。
- 校验：Gradle 未运行（只读任务；且 T02/T03 回执已记录写范围门禁阻止构建）；`git diff --check` 未运行。工作树含 T02/T03 在途改动。

## 关键结论

1. 作者首页首屏顺序（`Lt90.b` test tag，确认）：`quick-nav` → `personal-pair-cards` → loading/error（条件） → `daily-recommend-card` → `section-playlists-shelf`。不是三个大卡片。
2. 作者 quick-nav（`Ljz.d` + `Lxa0` clinit，确认）：5 个 icon+label，无副标题，顺序 我的 → 每日推荐 → 私人漫游 → 歌单广场 → 榜单歌手。当前 T02 实现是 10 个入口、2 组（发现 6 + 我的 4）、60dp/项、带副标题、无图标。PRD §5 A2 与 T04 测试锁定 10 入口，与作者原版存在不可同时满足的差异，需 lead 在 A5 决策。
3. 首屏高度：当前内容分区前约 848dp（4 + 32 搜索 + 60 账号 + 2×约 27 组标题 + 10×60 入口 + 约 42 偏好 + 7×8 间距；不含标题栏/底栏），常见首屏几乎看不到每日推荐/推荐歌单；建议保留真实回调前提下改为作者式紧凑图标格（5 列或 2 列、去副标题/组标题），入口区压到 ≤150dp。
4. 资源缺口：作者 5 个 `net_icon_*`（artist/collection/my_music/radio/recommend，90×90 nodpi PNG）当前仓库均无；当前任务写范围都不含 `app/src/main/res`，补图标需 lead 扩写范围或指定 A5 所有者。`cloud_entry_*` 5 条 quick-nav 文案已在 `strings.xml:215-219`。
5. 可低风险对齐项：歌单区头“精选 N 张”+“歌单广场”动作（复用 `onOpenPlaylistSquare`、真实计数）；每日区补作者式摘要/“播放每日推荐”（`onOpenDaily`）同时保留 PRD 要求的横滑曲目内容；默认分区顺序向“每日 → 推荐歌单 → 最近播放/收藏”靠拢（改默认需 lead 确认）；搜索/账号可保持现状或收敛顶栏 action。
6. 风险：首屏高度、5 vs 10 入口验收口径冲突、res 写范围缺失、未编译/未单测/未真机截图；APK 仅 arm64-v8a，无法在本机运行，也无逐像素证据；R8 合并 lambda 使 pair-cards 文案无法逐项归因。

## 建议 lead 动作

- A5 前裁定入口数量与样式（建议保留 10 入口但改图标紧凑格并同步测试/文案；若按作者 5 入口则先改 PRD A2 与 T04 测试）。
- 为 `net_icon_*` 指定写范围（A5 或独立资源任务），否则交付中如实披露无图标限制。
- A5 必须执行构建、单测、apk 构建、diff check 与暗色/安全区/真机首屏截图。

## Result Block

```text
task: T01 | anchor: A1 | role: researcher | status: completed
deliverables:
  - .harness/runs/run-20261220-cloud-author-style-v1/T01/findings.md
  - .harness/runs/run-20261220-cloud-author-style-v1/T01/result.md
scope:
  modified: only .harness/runs/run-20261220-cloud-author-style-v1/T01/*
  forbidden_touched: none (app/src, PRD, structure.md, subagent.md, other tasks unchanged)
evidence:
  - APK author home section order: quick-nav -> personal-pair-cards -> loading/error -> daily-recommend-card -> section-playlists-shelf (Lt90.b, confirmed)
  - author quick-nav: 5 icon+label entries, order mine/daily-recommend/radio/playlists/artists (Ljz.d + Lxa0 clinit, confirmed)
  - current T02 home: 10 entries in 2 groups (discover 6 + mine 4), 60dp rows with subtitles, no icons
  - first content section starts ~848dp from top (component constants, excluding title/bottom bars)
  - missing author assets: net_icon_artist/collection/my_music/radio/recommend (90x90 RGBA nodpi PNG) absent from current app res
  - no res/drawable/strings write scope assigned to current tasks; cloud_entry_* strings already exist
constraints:
  - APK is arm64-v8a only; not executed, no runtime screenshots or pixel-perfect claims
  - Gradle/tests/diff-check not run (read-only scope)
open_decisions:
  - 10-entry PRD/T04 behavior vs author 5-entry quick-nav structure
  - owner/write scope for adding 5 net_icon_* drawables
  - default cloud home section order (kept as-is pending lead decision)
```
