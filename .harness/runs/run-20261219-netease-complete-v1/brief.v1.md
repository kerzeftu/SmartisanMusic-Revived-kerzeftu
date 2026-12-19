# Brief v1
summarized_through: 用户第 1 条消息

目标：以作者 APK 0.4.0/revision 74fc5da 为基线补齐用户列出的全部网易云能力，并保持本地播放稳定。
非目标：不复制 APK 二进制/签名/混淆；不伪造接口成功；不重建第二播放器。
硬约束：全部功能必须落在可编译 Kotlin（PRD §3）；网络能力仅按 APK 证据恢复（代码事实：subagent.md:23-26）；提交身份 kerzeftu+noreply（用户原话/PRD §3）。
验收：compileDebugKotlin、testDebugUnitTest、assembleRelease、git diff --check 通过；每项能力有源码入口与错误态（PRD §7）。
术语：XEAPI=网易云设备密钥请求链；CloudSubpage=云音乐完整页面栈；在线缓存=封面/音频可清理缓存。
技术上下文：单 :app Kotlin/Compose/Media3/DataStore 工程；根目录执行 ./gradlew。
全局禁区：不得修改 structure.md/subagent.md、其他任务 owned_paths、.harness 状态；UI 不直接请求网络。
