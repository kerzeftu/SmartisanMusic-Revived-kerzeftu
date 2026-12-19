# 网易云能力恢复与中性首页改造 PRD

## 1. 目标与非目标

目标：以用户提供的作者群发 APK `/home/kerze/.dsh/attachments/v1/files/31/31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b/音乐..apk` 为行为基线，恢复可编译的网易云登录/云音乐主流程到当前 SmartisanMusic 仓库，并完成此前确认的默认导航、云音乐中性入口、歌词设置/分享、本地歌曲排序与交互一致性改造。

非目标：不照搬参考软件布局；不重写 Media3 播放器或第二套本地媒体索引；不在没有证据时伪造接口/字段；不额外扩展无关防御性测试、社交体系或版权业务。

## 2. 现状与约束

- 当前仓库公开 main 为 commit `54040e778f0873219cf2769c588398b59490a5b2`，没有 `data/netease`、`ui/cloud`、网络权限或 HTTP 客户端。
- APK 构建元数据为 AGP `9.5.1`，`version-control-info.textproto` 记录源码 revision `74fc5da002056b05472de63d8db42153bd3bd890`，与公开 main 不同。
- APK 字节码已确认存在 `com.smartisan.music.data.netease`、`com.smartisan.music.ui.cloud`、`CloudMusicPage`、`NeteaseRepository`、二维码登录、Cookie、每日推荐、歌单、歌词、评论和播放 URL 相关符号。
- APK 中出现接口路径 `/weapi/login/qrcode/unikey`、`/weapi/login/qrcode/client/login`、`/weapi/login/token/refresh`、`/eapi/v3/discovery/recommend/songs`、`/eapi/v3/song/detail`、`/eapi/song/lyric/v1`、`/eapi/user/playlist` 等；具体请求加密、响应模型和错误处理必须以 APK 反编译证据为准。
- 用户已澄清：目标为可编译源码；允许新增网络权限/请求依赖；本轮一次完成云音乐恢复与之前全部需求（clarify#1–#3）。

## 3. 硬约束

- 使用 APK 作为行为基线：用户原话；APK 文件路径如上。
- 逆向结果必须同步到当前仓库并可编译：用户原话、clarify#1。
- 允许加入网络权限与必要请求依赖：用户原话、clarify#2。
- 本轮同时交付云音乐恢复与既有需求：用户原话、clarify#3。
- 默认底栏为云音乐、歌曲、更多：用户原话（此前 PRD）。
- 云音乐首页应中性、偏自我/自主探索，推荐卡片下展示最近内容：用户原话（此前 PRD）。
- 歌词支持字号及额外显示设置，分享无完整链接时回退歌名/歌手/链接文字：用户原话（此前 PRD）。
- 本地歌曲支持按添加时间正序/倒序：用户原话（此前 PRD）。
- 不创建第二播放器或第二媒体索引：代码事实 `docs/ui-architecture.md`。
- 后续提交身份固定为 `kerzeftu <345727030+kerzeftu@users.noreply.github.com>`：用户原话。

## 4. 已澄清

| 问题 | 结论 | 影响 |
|---|---|---|
| 逆向同步范围 | 尽量恢复可编译源码 | 必须建立可维护的 Netease data/ui 模块，而非只写报告（clarify#1） |
| 网络能力 | 允许新增 INTERNET、请求依赖、Cookie/登录持久化 | 可修改 Manifest、依赖与网络设置（clarify#2） |
| 验收目标 | 云音乐恢复与此前需求一次完成 | 需要跨模块并行实施并做集成验收（clarify#3） |

## 5. 方案主体

### A1 APK 逆向基线与差异地图

解包/反编译 APK，建立包名、类、接口、DataStore/Room 键、Manifest 权限、资源与页面行为清单；对照公开仓库生成可追踪差异，禁止直接把不可验证的反编译伪代码当成实现。

### A2 网易云网络与认证基础

恢复请求封装、加密/签名所需密钥流程、Cookie 持久化、二维码登录/轮询、登录状态刷新、退出登录及错误状态；将网络状态放入 data 层，UI 只消费状态。

### A3 云音乐数据模型与仓储

实现用户资料、推荐、搜索、歌单、歌曲详情、歌词、播放 URL、评论等 APK 已证实的模型/Repository；支持缓存与失效策略，复用现有 MediaItem/播放链路，不创建第二播放器。

### A4 云音乐页面与中性首页

新增 CloudMusic 目的地并将默认底栏设为云音乐、歌曲、更多；首页采用搜索/登录状态、自我内容、最近播放/最近打开、歌单/专辑，再到每日推荐的中性层级；登录、推荐、搜索和详情页面使用统一返回栈与加载/错误状态。

### A5 歌词、分享与本地可配置体验

保留既有歌词字号/行距、分享文件优先与文本回退、AddedTime 正逆序实现；将云歌曲歌词与分享链接接入同一状态源，并补齐可见文案/设置入口的一致性。

### A6 集成、迁移与验证

处理现有导航偏好迁移、登录 Cookie/DataStore 版本、网络权限与依赖许可；执行 JVM 测试、编译、关键流程测试及 APK 行为对照；所有提交使用 kerzeftu 身份。

## 6. 拆分锚点清单

| 锚点 | 目标 | 角色 | 预估影响 | 依赖 |
|---|---|---|---|---|
| A1 | APK 逆向清单与差异地图 | researcher | 工具产物、docs/.harness | 无 |
| A2 | 网络、加密、Cookie、二维码认证 | implementer | Manifest、Gradle、data/netease、settings | A1 |
| A3 | 网易云模型、Repository、缓存与 MediaItem 映射 | implementer | data/netease、playback、测试 | A1,A2 |
| A4 | CloudMusic 导航、页面和中性首页 | implementer | ui/cloud、ui/shell、navigation、测试 | A3 |
| A5 | 歌词/分享/排序与设置一致性 | implementer | playback、songs、settings、测试 | A3 |
| A6 | 集成迁移、构建与行为验收 | integrator | 全局相邻文件、报告 | A2–A5 |

## 7. 全局验收标准

- APK 逆向清单能定位 CloudMusic、NeteaseRepository、登录接口、数据键和主要页面；不以字符串命中替代关键实现证据。
- Debug 工程可编译；网络权限/依赖和数据迁移有明确测试或验证记录。
- 未登录时能进入云音乐并看到登录入口；二维码登录成功后 Cookie 可恢复，刷新/退出状态正确。
- 推荐、搜索、歌单/歌曲详情、歌词和播放 URL 至少各有一条可执行主流程；播放复用现有 Media3 链路。
- 新安装默认底栏为云音乐、歌曲、更多；旧导航偏好不被破坏。
- 云音乐首页中每日推荐不是唯一首屏内容；最近播放/最近打开和自主搜索入口可达。
- 歌词字号/行距可持久化；分享优先文件/链接，无链接时回退歌名、歌手和文本信息；AddedTime 支持正逆序且不改播放队列。
- 既有 JVM 测试通过，新增核心 Repository/解析/状态测试通过，`git diff --check` 通过。
- 变更提交作者与邮箱均为 `kerzeftu` / `345727030+kerzeftu@users.noreply.github.com`。

## 8. 风险与开放问题

- APK 为混淆/编译产物，部分加密实现、资源名称和协程边界可能无法一比一恢复；以可维护等价实现为准。
- 网易云接口可能随服务端变更、风控或登录方式失效；必须把接口版本和错误状态隔离，避免影响本地播放。
- 公开仓库与 APK revision 不同，需避免覆盖用户已有改动；A1 先建立差异地图再写代码。
- APK 行为是否允许直接复用其特定密钥/接口参数仍需在实现时记录来源；不新增与需求无关的逆向内容。
