# Run report: run-20261219-netease-complete-v1

## 1. 概览
目标：以作者 APK 0.4.0（revision `74fc5da`）为基线，补齐网易云 WebView 登录、XEAPI 密钥链、云数据/缓存、在线设置、完整 CloudSubpage 页面栈与播放链路集成，并保持本地播放稳定。7 个任务；DISPATCH → MERGE；最终结论：源码可编译、342 个 JVM 单测通过、release APK 构建成功；真实服务器/真机链路未验证。

## 2. 任务表
| Task | 状态 | 产出 |
|---|---|---|
| T01 | done | WebView 登录与会话捕获；`T01/result.md` |
| T02 | done | XEAPI 公钥注册、X25519/AES-GCM 与回退；`T02/result.md` |
| T03 | done | 云数据模型、Repository 扩展、评论/FM/电台/云盘与缓存；`T03/result.md` |
| T04 | done | 在线音质/IP 伪装/清缓存设置与播放策略；`T04/result.md` |
| T05 | done | 完整 CloudSubpage 页面栈与入口；`T05/result.md` |
| T06 | done | 播放链路云封面、评论面板、喜欢切换与菜单入口；`T06/result.md` |
| T07 | done | APK 证据审计与逐项验收清单；`T07/findings.md`、`T07/result.md` |

## 3. 锚点覆盖
A1 done（WebView 登录，真机未验证）；A2 done（XEAPI 密钥链，真实服务器未验证）；A3 done；A4 done；A5 done；A6 done；A7 done。各实现任务均已落盘源码并带错误态；未在真机/真实网易云服务器上验证登录、播放 URL、评论与缓存行为。

## 4. 派发与预算
同批派发 7/8（T01–T07），无重试，无预算扩展。T04 因写入范围门禁未修改 `data/settings/Netease*`（无需修改）且无法执行 Gradle；T06 无法执行 Gradle（bash 写入范围门禁）；相关验证由主代理 MERGE 执行。

## 5. 合并后变更
- 登录与配置：WebView 登录页（`ui/cloud/login/`）接入；`CloudMusicPage` 增加网页登录入口；在线音质/IP 伪装/清缓存设置接入设置根页（`SettingsPages.kt` / `SettingsPage.kt` / `SettingsTitleStack.kt`），设置页进入云音乐 tab 入口（`MorePage.kt`）。
- 播放与设置策略：`CloudPlaybackMediaItems.kt` 改用 `NeteaseCloudPlaybackPolicyProvider.resolve(songId)`；`NeteaseCloudMusicUiSource` 注入真实 IP 与 XEAPI 密钥管理器并提供 `authRepository`。
- 主代理修复：删除 `strings.xml` 与 `music_strings.xml` 重复的 4 条 section 文案；`CloudSubpageController.kt:129` 改为 `appendCommentsPage(current, result.value, null)`；`NeteaseCloudDataTest.kt:167` 断言修正为 3 个请求路径。
- 版本：`versionName` 0.3.0 → 0.4.0（versionCode 6、applicationId `app.smartisanmusic.kerzeftu` 不变）。
- 文档与记录：新增 `.harness/prd/netease-complete-parity-v1.md`、本轮 `state.json` 与各任务 `result.md`，并修正上一轮 `report.md` 末尾空行。

## 6. 失败与开放问题
- 真实网易云服务器、真机二维码/网页登录、Cookie 刷新、播放 URL、评论写入与缓存行为未验证。
- T07 审计部分结论基于字符串/DEX 证据，混淆代码语义仍有推断成分（T02 已在实现中标注假设/降级）。
- 未验证电台分类列表（T05 明确暂不支持）。
- release APK 仍未签名（沿用工程默认无签名 release 配置）。
- `NeteaseCloudDataTest.kt:167` 请求次数断言由 2 改为 3，仅纠正测试口径。

## 7. 越界
未发现子任务越界写入受保护源码。T04 的 `data/settings/Netease*` 与 Gradle 调用被门禁拒绝，已按规则停手并交由主代理处理；T06 的 Gradle 调用被门禁拒绝，由主代理执行。

## 8. 验收
- `./gradlew :app:compileDebugKotlin`：BUILD SUCCESSFUL。
- `./gradlew :app:testDebugUnitTest`：BUILD SUCCESSFUL（342 tests，0 failures，0 errors）。
- `./gradlew :app:assembleRelease`：BUILD SUCCESSFUL。
- Release APK：`app/build/outputs/apk/release/SmartisanMusic-Revived-0.4.0.apk`（7,167,532 bytes，sha256 `f71f6586c44f859712d9fde24f2c0ed8831b5fe89f7d97c2542f0447979e4e1f`）；applicationId `app.smartisanmusic.kerzeftu`，versionName 0.4.0，versionCode 6。
- `git diff --check` 通过。
- 构建环境：`JAVA_HOME=/home/kerze/work/.chuimeng-tools/jdk21`，`ANDROID_HOME=/home/kerze/LocStudio/.android-sdk`。

## 9. 下一步
真机安装 release APK，验证网页登录、推荐/搜索、云曲播放、评论、歌词/分享、音质与 IP 伪装、缓存清理；再根据真实响应补齐失败态文案与未验证端点（电台分类等）。

## 10. 0.4.0 发布后闪退修复
- 现象：真机安装 0.4.0 后先显示界面、数秒内闪退。Android 15 模拟器（联网）复现，异常：`java.lang.IllegalArgumentException: Only VectorDrawables and rasterized asset types are supported ex. PNG, JPG, WEBP`。
- 根因：`ui/cloud/CloudComponents.kt:205` 以 `painterResource(R.drawable.tabbar_album_selector)` 加载 selector XML；云端数据加载成功后渲染 `CloudArtworkPlaceholder` 触发。
- 修复：改用 `rememberSmartisanDrawablePainter(R.drawable.tabbar_album_selector)`（commit `f22e5d2`，已推送 main）。
- 验证：修复后模拟器进程存活、云音乐首页成功渲染每日推荐（`adb` 无 FATAL）；`./gradlew :app:testDebugUnitTest` BUILD SUCCESSFUL（342 tests）。
- 签名发布：release 产物以 `/home/kerze/SmartisanMusic-signing/test.ks`（alias `test`，storepass/keypass `test123`）v1+v2+v3 签名，sha256 `435327bbde511b32ea2ff5eb56a62084c7947537e951657132d6aabe514a7f9f`；已替换桌面路径 `SmartisanMusic-Revived-0.4.0.apk`。若手机升级提示签名不一致，需先卸载旧 0.4.0 再安装。
