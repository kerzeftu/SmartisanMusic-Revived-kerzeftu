# MERGE 报告：cloud-neutral-v1

## 1. Run 概览
- 目标：落实默认导航、歌词显示偏好/分享回退、本地 AddedTime 排序；核实云音乐能力边界。
- 规模：small；4 个任务；4 次派发；无重试。
- 结论：A1/A4/A5 完成；A2/A3 因当前 main 不含网易云连接而阻塞；本地 JVM 全量单测通过。

## 2. 任务表
| 任务 | 状态 | 产出 |
|---|---|---|
| T01 | succeeded | `.harness/runs/run-20261219-cloud-neutral-v1/T01/result.md` |
| T02 | succeeded | `.harness/runs/run-20261219-cloud-neutral-v1/T02/result.md` |
| T03 | succeeded | `.harness/runs/run-20261219-cloud-neutral-v1/T03/result.md` |
| T04 | blocked | `.harness/runs/run-20261219-cloud-neutral-v1/T04/findings.md` |

## 3. 锚点覆盖矩阵
- A1 done/T01；A2 blocked/T04；A3 blocked/T04；A4 done/T02；A5 done/T03；A6 done/T01,T02,T03,T04。

## 4. 预算
- 使用 4/8 dispatches；无 `budget_extensions`。

## 5. 合并后变更
- 默认底栏新用户为 Playlist、Songs、More；保留旧 v2 导航兼容。
- 歌词字号 Small/Standard/Large、行距 Compact/Standard/Relaxed 均持久化并可在歌词页调整。
- 分享保持文件优先；无可分享 URI 时回退 `text/plain`（歌名、歌手、专辑、可用链接）。
- 本地歌曲 AddedTime 支持正序/倒序并持久化，不改变播放队列。

## 6. 失败与开放问题
- 当前源码无 CloudMusic/NetEase 包、目的地、账号状态、网络权限或 HTTP 客户端，A2/A3 未伪造实现。
- T03 方向标签仍为页面硬编码中文，后续可在本地化任务中处理。

## 7. 越界检查
- 未发现任务越过 owned_paths；改动集中在导航、播放设置/播放页、歌曲排序及其测试。

## 8. 全局验收
- `git diff --check`：通过。
- `JAVA_HOME=/home/kerze/work/.chuimeng-tools/jdk21 ANDROID_HOME=/home/kerze/LocStudio/.android-sdk ./gradlew :app:testDebugUnitTest`：BUILD SUCCESSFUL。
- T01/T02/T03 聚焦测试与各自结果文件中的全量测试证据已核对。

## 9. 建议下一步
- 若要继续 A2/A3：先明确授权真实网易云网络接入（Manifest、客户端、认证和数据模型）；或另立纯本地最近内容任务，不将其描述为云音乐。
