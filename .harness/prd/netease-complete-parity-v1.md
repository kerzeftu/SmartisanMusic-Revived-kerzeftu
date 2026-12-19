# 网易云完整能力对齐 PRD v1

## 1. 目标与非目标

**目标**：以作者 APK `0.4.0 / revision 74fc5da002056b05472de63d8db42153bd3bd890` 为行为基线，补齐当前 SmartisanMusic 云音乐缺失能力，并保持本地音乐播放链路稳定。

**非目标**：不复制作者 APK 的签名、混淆产物或闭源二进制；不声称仅凭 APK 静态证据即可逐像素复刻；不引入与作者功能无关的推荐/社交系统。

## 2. 现状与约束

- 当前仓库已具备 `data/netease` 基础网络、认证、模型、缓存、Repository 与 `ui/cloud` 基础页面。
- 当前已知缺口：WebView 登录、完整 XEAPI 密钥交换、歌单变更/喜欢/评论、FM/电台/云盘等页面、云封面/音频缓存、在线设置、完整 CloudSubpage 栈。
- APK 证据文件：`/home/kerze/.dsh/attachments/v1/files/31/31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b/音乐..apk`。
- 所有生产提交使用 `kerzeftu <345727030+kerzeftu@users.noreply.github.com>`。
- 现有本地播放、歌词和分享链路不得回退；网络功能必须显式处理未登录、版权限制、网络失败与缓存回退。

## 3. 硬约束段

- 以作者 APK 行为对齐：用户原话（m02600）。
- 生产提交身份固定：用户此前要求（m00001）。
- 不修改作者 APK；实现必须落在可编译 Kotlin/Android 源码：代码事实与当前仓库结构。
- 需保留本地播放功能：现有 `PlaybackService`/`LocalPlaybackBrowser` 链路。
- 需可验证：至少 `:app:compileDebugKotlin`、`:app:testDebugUnitTest`、`:app:assembleRelease` 通过。
- Release APK 与基线比较；不得用 debug 包体积代表生产包体积。

## 4. 已澄清

| 问题 | 结论 | 影响 |
|---|---|---|
| 目标版本 | 作者 APK `0.4.0 / revision 74fc5da` | 以 APK 证据核对端点、页面、设置键 |
| 范围 | 用户列出的全部缺口一次完成 | 需要跨 auth/data/cache/settings/ui/playback 多模块实施 |
| 提交身份 | kerzeftu + noreply 邮箱 | 最终提交前核验 author/committer |
| 验收 | 编译、单测、release APK；真实扫码/网络无法在本地完全替代 | 未真机验证项必须明确标注 |

## 5. 方案主体

### A1 WebView 登录与会话闭环

新增网页登录入口、WebView Cookie 捕获、MUSIC_U/`__csrf` 归一化、登录成功后账号校验、退出与失效恢复；与 QR/Cookie 登录复用同一 `NeteaseAuthRepository` 和 `NeteaseSessionStore`。

### A2 XEAPI 完整密钥注册与请求链

按 APK 证据实现公钥状态持久化、gorilla key 注册、X25519/AES-GCM 密钥交换、请求头/设备指纹/密钥刷新与失败回退；确保评论等 XEAPI 端点可调用，禁止伪造成功。

### A3 云音乐数据与缓存完整化

补齐歌单创建/订阅/取消订阅/增删歌曲、喜欢歌曲、评论/回复/删除、私人 FM/漫游/电台、云盘、听歌排行、回忆坐标、音乐百科所需 Repository 方法和模型；增加封面缓存、音频缓存、TTL/容量清理与离线回退。

### A4 在线设置与播放策略

补齐在线播放音质、国内 IP 伪装、清理在线缓存、账号状态等 DataStore 设置；播放 URL 根据音质读取当前快照；网络/版权失败返回可解释错误并支持缓存回退。

### A5 CloudSubpage 完整页面栈

将当前简化 Home/Search/Login/Daily/Collection 扩展为与 APK 文案和入口对应的 CloudSubpage 栈：推荐、歌单广场、榜单/歌手、私人 FM/漫游、电台、我的云音乐、云盘、喜欢歌曲、听歌排行、音乐百科、回忆坐标、评论详情等；保持单一云音乐底栏目的地。

### A6 播放、歌词、封面、评论 UI 集成

将云曲列表批量入队、单曲播放、云封面加载、歌词与分享、收藏/喜欢/评论操作接入现有 UI；避免第二套播放器、第二套会话状态或重复网络缓存。

### A7 证据核对与集成验收

逐项对照 APK 端点、资源键、文案和页面入口；运行单测/编译/release 打包，检查包体积、manifest 权限、R8 shrink、APK SHA256，并记录无法真机验证的项目。

## 6. 拆分锚点清单

| 锚点 | 目标 | 执行角色 | 预估影响文件 | 依赖 |
|---|---|---|---|---|
| A1 | WebView 登录闭环 | auth implementer | auth、ui/login、Manifest/依赖 | — |
| A2 | XEAPI 密钥与请求链 | crypto/network implementer | data/netease/auth、crypto、http、DataStore | — |
| A3 | Repository、模型、缓存 | data implementer | data/netease/model、repository、cache、tests | A2 |
| A4 | 在线设置与播放策略 | settings/playback implementer | settings、playback、cloud、tests | A2/A3 |
| A5 | CloudSubpage 页面栈 | cloud UI implementer | ui/cloud、navigation、resources | A3 |
| A6 | 播放/歌词/封面/评论集成 | integration implementer | ui/cloud、playback、artwork、tests | A3/A4/A5 |
| A7 | 全量审计与验收 | audit/release verifier | tests、report、APK 产物 | A1-A6 |

## 7. 全局验收标准

1. 所列能力均有源码入口、错误态和测试或静态证据；不得以空壳按钮冒充完成。
2. QR、WebView、Cookie 三种登录共享同一会话存储，账号失效可恢复。
3. XEAPI key 注册和请求失败可观测、可回退，不伪造业务成功。
4. 歌单/喜欢/评论/FＭ/云盘/设置页面均能从 CloudSubpage 栈进入并返回。
5. 本地播放、歌词、分享既有测试不回退。
6. `:app:compileDebugKotlin`、`:app:testDebugUnitTest`、`:app:assembleRelease` 成功；`git diff --check` 通过。
7. Release APK 使用 R8/resource shrink；报告记录 APK 大小与基线差异。
8. 提交 author/committer 均为 kerzeftu 指定邮箱。

## 8. 风险与开放问题

- APK 为 R8 混淆版本，部分行为只能由字符串、端点和状态机推断；不能保证逐像素或所有隐藏分支一致。
- 网易云接口、版权、地区、登录风控和 XEAPI 公钥可能变化；必须保留错误提示与降级路径。
- 真机扫码、WebView Cookie 捕获、真实评论/播放 URL 仍需设备网络验证。
- 音频缓存可能涉及版权和存储空间，默认应有容量/清理策略，不能无限缓存。
- 任务规模跨越 7 个锚点、预计超过 12 文件和 4 模块，需按确认后的拆分配置执行。
