task_id: T01
status: succeeded
deliverables:
  - /home/kerze/SmartisanMusic/app/src/main/java/com/smartisan/music/ui/cloud/login/WebViewLogin.kt
  - /home/kerze/SmartisanMusic/app/src/main/java/com/smartisan/music/ui/cloud/login/WebViewLoginController.kt
  - /home/kerze/SmartisanMusic/app/src/main/java/com/smartisan/music/ui/cloud/login/NeteaseWebViewLoginScreen.kt
  - /home/kerze/SmartisanMusic/.harness/runs/run-20261219-netease-complete-v1/T01/staged-tests/app/src/test/java/com/smartisan/music/data/netease/auth/WebViewLoginTest.kt
  - /home/kerze/SmartisanMusic/.harness/runs/run-20261219-netease-complete-v1/T01/staged-tests/app/src/test/java/com/smartisan/music/data/netease/auth/WebViewLoginControllerTest.kt
  - /home/kerze/SmartisanMusic/.harness/runs/run-20261219-netease-complete-v1/T01/result.md
summary: 按 APK 证据实现 WebView 网页登录（https://music.163.com/m/login），用 WebViewClient 的 doUpdateVisitedHistory/onPageFinished 从 CookieManager 捕获含 MUSIC_U= 的 Cookie，交由既有 NeteaseAuthRepository.loginWithCookies 归一化、校验 /eapi/nuser/account/get 并写入共享 NeteaseSessionStore；仅账号校验成功才进入 Success，失败/WebView 不可用均显示错误态且不落登录态。提供 Compose 登录页 NeteaseWebViewLoginScreen（进入时清 Cache/History/WebStorage/Cookie 后加载登录页，退出销毁 WebView），以及 11 个 staged 单测。未执行 Gradle（会话无 JVM 且写范围不含工程根）。
changed_paths:
  - app/src/main/java/com/smartisan/music/ui/cloud/login/WebViewLogin.kt
  - app/src/main/java/com/smartisan/music/ui/cloud/login/WebViewLoginController.kt
  - app/src/main/java/com/smartisan/music/ui/cloud/login/NeteaseWebViewLoginScreen.kt
  - .harness/runs/run-20261219-netease-complete-v1/T01/staged-tests/app/src/test/java/com/smartisan/music/data/netease/auth/WebViewLoginTest.kt
  - .harness/runs/run-20261219-netease-complete-v1/T01/staged-tests/app/src/test/java/com/smartisan/music/data/netease/auth/WebViewLoginControllerTest.kt
  - .harness/runs/run-20261219-netease-complete-v1/T01/result.md
blocked_reason: ""
open_issues:
  - "未能执行 compileDebugKotlin/testDebugUnitTest/assembleRelease/git diff --check：子代理会话无 java/JAVA_HOME（外部 JVM 访问被访问边界拒绝），且工程根不在 T01 写范围、gradle 需从根目录运行。已做逐行 API 人工核对；MERGE 必须补跑四项命令。"
  - "访问边界（dsh-access-scope 的 `WebView*` 通配路径）实际拒绝了 data/netease/auth/WebView* 与 test/.../WebView* 的写入，因此两个数据层文件暂放在允许的 ui/cloud/login/ 下，但 package 已按目标声明为 com.smartisan.music.data.netease.auth；MERGE 只需 `git mv` 到 app/src/main/java/com/smartisan/music/data/netease/auth/WebViewLogin.kt 与 WebViewLoginController.kt（无需改包名/导入），或授权后由主代理移动。NeteaseWebViewLoginScreen.kt 属 UI 层，保留在 ui/cloud/login/。"
  - "staged 测试位于 T01/staged-tests/app/src/test/...，需由主代理复制到 app/src/test/java/com/smartisan/music/data/netease/auth/（写范围不允许直接写 test 目录）。"
  - "登录入口接线不在 T01 写范围：CloudMusicPage.kt（CloudLoginScreen，当前仅扫码登录）需由 T05/主代理加入「网页登录」入口并导航到 NeteaseWebViewLoginScreen；NeteaseCloudMusicUiSource.kt 的 auth 目前是 private，需要暴露（如 internal val auth）或提供回调把 NeteaseAuthRepository 传给屏幕（参数：auth, onBack, modifier, onSuccess）。"
  - "WebView 真机行为（网易登录页风控/验证码、Cookie 实际域、MUSIC_U 捕获时序）无法离线验证；未真机实测。"
  - "进入登录页会清除应用内 WebView 的 cache/history/WebStorage/Cookie（与 APK 证据一致）；当前工程仅此登录使用 WebView，若后续其他 WebView 功能复用需复核副作用。"
  - "捕获到非空 Cookie 但 web 页面仍在登录时，因无 MUSIC_U= 标记保持 Idle（不置错误、不落登录态）；校验失败（账号接口无 profile）显示「登录凭据无效或已过期」。用户返回即 onDispose reset 取消在途校验。"
acceptance_check:
  - item: "WebView 登录页加载 APK 证据 URL https://music.163.com/m/login，含 WebViewClient（doUpdateVisitedHistory + onPageFinished）捕获"
    passed: true
    evidence: app/src/main/java/com/smartisan/music/ui/cloud/login/NeteaseWebViewLoginScreen.kt#L142-L190 ; app/src/main/java/com/smartisan/music/ui/cloud/login/WebViewLogin.kt#L14-L41
  - item: "Cookie 捕获规则与 APK 一致：先取 https://music.163.com 源 Cookie，空时回退当前页面 URL；以 MUSIC_U= 作为会话标记；捕获锁存避免重复校验"
    passed: true
    evidence: app/src/main/java/com/smartisan/music/ui/cloud/login/WebViewLogin.kt#L26-L40 ; app/src/main/java/com/smartisan/music/ui/cloud/login/WebViewLoginController.kt#L30-L37
  - item: "接入统一会话存储：仅调用既有 NeteaseAuthRepository.loginWithCookies（内部 NeteaseCookies.normalizeInput + store.saveCookies + fetchAccount + saveCookiesAndProfile），无第二套存储"
    passed: true
    evidence: app/src/main/java/com/smartisan/music/ui/cloud/login/WebViewLoginController.kt#L39-L56 ; app/src/main/java/com/smartisan/music/data/netease/auth/NeteaseAuthRepository.kt#L61-L69
  - item: "未登录/失败态不伪造成功：仅 loginWithCookies 成功返回后才 Success；异常、空 profile、WebView 初始化失败均进入 Error；退出调用 auth.logout 清共享会话"
    passed: true
    evidence: app/src/main/java/com/smartisan/music/ui/cloud/login/WebViewLoginController.kt#L43-L95 ; app/src/main/java/com/smartisan/music/ui/cloud/login/NeteaseWebViewLoginScreen.kt#L76-L110
  - item: "进入时清理 WebView：clearCache/clearHistory/WebStorage.deleteAllData/CookieManager.removeAllCookies+flush 后 loadUrl；离开时 stopLoading+destroy"
    passed: true
    evidence: app/src/main/java/com/smartisan/music/ui/cloud/login/NeteaseWebViewLoginScreen.kt#L169-L176 ; app/src/main/java/com/smartisan/music/ui/cloud/login/NeteaseWebViewLoginScreen.kt#L132-L136
  - item: "UI 不直接请求网络（全部经 controller -> NeteaseAuthRepository）"
    passed: true
    evidence: app/src/main/java/com/smartisan/music/ui/cloud/login/NeteaseWebViewLoginScreen.kt#L37-L190
  - item: "staged 单测覆盖 Cookie 规则与控制流（11 个：5 + 6）"
    passed: true
    evidence: .harness/runs/run-20261219-netease-complete-v1/T01/staged-tests/app/src/test/java/com/smartisan/music/data/netease/auth/WebViewLoginTest.kt ; .harness/runs/run-20261219-netease-complete-v1/T01/staged-tests/app/src/test/java/com/smartisan/music/data/netease/auth/WebViewLoginControllerTest.kt
  - item: "compileDebugKotlin / testDebugUnitTest / assembleRelease / git diff --check"
    passed: false
    evidence: "未执行：子代理环境无 java/JAVA_HOME，且工程根不在 T01 写范围；仅做静态人工检查（无尾随空白/制表符）。须由 MERGE 在工程根补跑。"
