# Brief v1
目标：以用户 APK（revision 74fc5da）为基线恢复可编译网易云登录/云音乐，并落实既有导航、云音乐中性首页、歌词/分享、AddedTime 排序。
非目标：不照搬参考布局；不创建第二播放器/媒体索引；不猜测未被 APK/源码证实的接口。
硬约束：可编译源码（用户原话/clarify#1）；允许 INTERNET/请求依赖（用户原话/clarify#2）；本轮一次完成全部需求（用户原话/clarify#3）；提交身份 kerzeftu（用户原话）。
验收：登录/Cookie、推荐/搜索/歌单/歌词/播放主流程可运行；默认底栏云音乐/歌曲/更多；既有歌词/分享/排序通过；JVM 测试与 Debug 编译通过。
术语：APK 为只读行为基线；data/netease 负责网络；ui/cloud 负责页面。
技术上下文：单 :app Compose、Media3、Room/DataStore；根目录 Gradle 命令。
全局禁区：任务只写 owned_paths；不改 structure.md/subagent.md/state.json；结果写 Result Block。