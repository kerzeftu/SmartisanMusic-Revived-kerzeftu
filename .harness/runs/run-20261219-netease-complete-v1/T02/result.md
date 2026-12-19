# T02 Result — XEAPI 公钥注册 / X25519+AES-GCM / 失败回退

状态：**完成（实现与测试已落盘；协议完整确认，非 partial；Gradle 未在本子代理内执行）**

## APK 证据与协议（0.4.0 / revision 74fc5da）

证据文件：`.harness/runs/run-20261219-netease-recovery-v1/T03/dex_dump.txt`
- `p000.yb3` XEAPI 分支：约 4015145–4015500 行
- `p000.xz5` 密钥/响应解密：约 3975234–3975450 行
- `p000.bm.u` 公钥注册请求：约 437331 行起
- `p000.bm.Y` 注册结果合并：约 433440 行起

恢复出的真实协议：
1. 请求体 `body`：JSON 展开为 `key=value&...`（每项 URL 编码，UTF-8），整体 Base64，放入内层 JSON `{"body":"<base64字段>","queryString":"e_r=true"}`；用固定 16 字节 AES 密钥 `ab1d5a430f6bb04a3f01e81ddd72bd916d5ce591248ac128714806d7f8fb1b84` 做 AES-ECB(PKCS5) 加密。
2. `B`：随机 16B `encKey`、16B `xorKey`、12B GCM IV；内层密文按字节与 `xorKey[i & 0x0f]` 异或，Base64 成字节串，按 `(xorKey[0] & 0x0f) % length` 左旋，前置 `xorKey`，用 `encKey` 做 AES-ECB 后 Base64。
3. `S`：与已注册服务器 raw 32B 公钥做临时 X25519，`sharedSecret = X25519(ephemeralPriv, serverPub)`；HKDF-SHA256（salt = 32 个 0x00，IKM = sharedSecret，info = `clientPublicKey || 0x01`）取前 16 字节为 GCM key；明文 `Base64(encKey)|android|<sk>`，AES-GCM(128-bit tag，IV)；`Base64(clientPublicKey || iv || ciphertext)`。
4. `R`：`Base64(AES-ECB(fixedKey, version + "|"))`。
5. 表单字段顺序 `B`、`S`、`R`。
6. 公钥注册：`POST https://interface.music.163.com/api/gorilla/anti/crawler/security/key/get`
   - UA `NeteaseMusic/9.5.61.260802021928(9005061);Dalvik/2.1.0 (Linux; U; Android 12; HBN-AL00 Build/cd737a2.0)`
   - 表单顺序：`appVersion,currentKeyVersion,deviceId,nonce,os,requestType,signature,t1,t2,timestamp,uid`
   - `appVersion=9.5.61`、`os=android`、`requestType=active`、`t1/t2/uid` 空；`timestamp` 毫秒；`nonce` 16 位随机数字（每位 `0..9`，`nextInt(0,10)`）
   - `signature = Base64(HMAC-SHA256(SIGNING_KEY, timestamp + nonce))`，`SIGNING_KEY = mUHCwVNWJbunMqAHf5MImuirT6plvs6VSFW62MGHstFQxhBGdEoIhLItH3djc4+FB/OKty3+lL2rGeoFBpVe5g==`
   - `deviceId` 非空时带 `Cookie: deviceId=<deviceId>`
   - 响应 `code == 200` 且 `data.encryptedData` 非空；Base64 解码后固定 key AES-ECB 解密，若明文以 GZIP magic `1f 8b` 开头则 gunzip，再解析 `version/publicKey/sk`。
7. 注册结果合并（`bm.Y`）：`publicKey` 为空回退旧值；`sk` 缺失/为 null/空回退旧值；`version` 始终取响应值；`publicKey` 或 `sk` 仍为空则不保存、不可用。成功时缓存并写 DataStore（keys: `version`、`public_key`、`sk`）。
8. 失败回退：key 获取失败/不完整/异常时不发 B/S/R，回退旧的固定 key `eparams`（`NeteaseCrypto.xeapiEncrypt(jsonBody)`，大写 AES-ECB hex）；失败原因保留在 `XeapiKeyManager.lastError` 与 `NeteaseHttpClient.lastXeapiKeyFailure`。

## 源码交付

### 新增 `app/src/main/java/com/smartisan/music/data/netease/crypto/`
- `X25519.kt`：RFC 7748 X25519（纯 Kotlin/BigInteger Montgomery ladder，u 高位屏蔽、标准 clamp；不引入 BouncyCastle，兼容 minSdk 27）。API：`generateKeyPair(random)`、`publicKey(private)`、`sharedSecret(private, public)`、`KeyPair`。
- `XeapiModels.kt`：`XeapiKeyState(version, publicKey, sk)`、`XeapiKeyRegistration(version, publicKey, sk: String?)`、`XeapiEncryptedRequest(B, S, R)` + `toFormMap()`。
- `XeapiCrypto.kt`：`encodeFields`、`buildInnerPayload`、`encrypt`、`encryptWithEphemeral`、`hkdf`、`hmacSha256`、`decryptKeyResponse`、`aesEcbEncrypt/Decrypt`、`aesGcmEncrypt/Decrypt`、`hexToBytes`、`hex`；常量 `AES_KEY_HEX`、`PLATFORM`、`QUERY_STRING`。
- `XeapiKeyStore.kt`：`XeapiKeyStore` 接口 + `DataStoreXeapiKeyStore(context)`，DataStore 名 `netease_xeapi_keys`。
- `XeapiKeyManager.kt`：
  - `fun interface XeapiKeyRegistrar { suspend fun register(deviceId, currentKeyVersion): XeapiKeyRegistration? }`
  - `DefaultXeapiKeyRegistrar`（`okHttpClient`、`clock`、`random`、`keyUrl`、`userAgent` 可注入），错误：`Key fetch HTTP <code>`、`Key fetch code <code>`、`Missing encryptedData`
  - `XeapiKeyManager`（Mutex 并发保护、缓存优先、合并/持久化、`@Volatile lastError`、日志 `Security key registration unavailable`），`companion create(context, deviceIdProvider, clock, random, okHttpClient)` 默认用 `NeteaseHttpClient.defaultDeviceId()`/`defaultOkHttpClient()`。

### 修改
- `app/src/main/java/com/smartisan/music/data/netease/NeteaseCrypto.kt`：保留旧 `xeapiEncrypt(jsonBody)`；新增 `xeapiEncrypt(jsonBody, key: XeapiKeyState, random: SecureRandom = SecureRandom()): XeapiEncryptedRequest` 委托 `XeapiCrypto.encrypt`。
- `app/src/main/java/com/smartisan/music/data/netease/NeteaseHttpClient.kt`：构造末尾新增 `xeapiKeyManager: XeapiKeyManager? = null`；新增公开只读 `@Volatile var lastXeapiKeyFailure: Throwable?`。XEAPI 分支：key 可用 → `B/S/R` 表单并清空 failure；不可用 → 记录 failure 并回退 `eparams`（保持 APK 现有失败回退语义及旧 XEAPI 测试兼容）。

## 测试（新增 `app/src/test/java/com/smartisan/music/data/netease/crypto/`）
- `X25519Test.kt`：RFC 7748 密钥协商向量、scalarMult 向量、peer u 高位屏蔽。
- `XeapiCryptoTest.kt`：字段编码/内层 payload、固定临时密钥下 B/S/R 全链反向验证、随机性（B/S 变化、R 固定）、响应解密（明文与 gzip）、缺失 sk 为 null。
- `XeapiKeyManagerTest.kt`：缓存命中不注册、部分响应合并、完整响应替换、不完整注册返回 null 且记录 failure、异常可观测；MockWebServer 验证注册 URL/方法/UA/Cookie/字段顺序/nonce 格式/HMAC 签名/错误分支/空 deviceId 不带 Cookie。
- `NeteaseHttpClientXeapiTest.kt`：真实服务端私钥解密 B/S/R 验证客户端提交；注册失败回退 `eparams` 且 `lastXeapiKeyFailure` 可观测；无 manager 时保持旧 `eparams` 且 failure 为 null。

## 接线
- T03 已在 `app/src/main/java/com/smartisan/music/data/netease/NeteaseRepository.kt` 的 `NeteaseRepositoryProvider.get()` 注入 `xeapiKeyManager = XeapiKeyManager.create(appContext)`（已核对当前 diff）。
- 第二个构造点 `app/src/main/java/com/smartisan/music/ui/cloud/NeteaseCloudMusicUiSource.kt:191` 属 UI 任务范围，若该 client 会请求 `/xeapi/` 路径需同样注入；已通知 T03/lead（T03 result 记录同项风险）。

## 验证
- `git diff --check`（本任务触及的已跟踪文件）：通过，无输出。
- 静态自查：imports/签名/调用点/测试逻辑核对；未新增依赖。
- **未执行**：`./gradlew compileDebugKotlin testDebugUnitTest assembleRelease`。原因：本子代理 bash 被写范围门禁拦截（对根目录/构建目录写入返回 `[access: 越界写入] ... /home/kerze/SmartisanMusic 不在这次派发声明的写入范围内` 或 bash 授权请求无法送达用户），未绕过。已请主代理代跑并回传编译错误以便修正。

## Open Issues / 风险
1. **Gradle 编译/单测待主代理运行**：如报错需回传 T02 修正（当前未发现明显编译问题）。
2. **UI 第二 client 未注入**：`NeteaseCloudMusicUiSource.kt:191`（T05/lead 协调）。
3. **服务端拒绝 B/S/R 时不自动重试 eparams**：本次回退语义按 APK `yb3` —— key 获取/合并失败时回退；若 XEAPI 请求本身被服务端拒绝，仍按响应返回错误（不伪造成功）。
4. `XeapiCrypto` 中保留少量通用 AES 辅助函数（`aesCbcEncrypt` 等）供测试/后续复用，无行为影响。

## YAML Result Block
```yaml
task: T02
anchor: A2
role: implementer
status: completed
partial: false
summary: "按 APK 字节码恢复 XEAPI 公钥注册与 B/S/R 请求加密（X25519+HKDF+AES-GCM、XOR/AES-ECB、R 版本），新增 DataStore key 缓存与注册合并，NeteaseHttpClient 在 key 获取失败时回退旧 eparams 并暴露失败状态；补齐单测。"
deliverables:
  - app/src/main/java/com/smartisan/music/data/netease/crypto/X25519.kt
  - app/src/main/java/com/smartisan/music/data/netease/crypto/XeapiCrypto.kt
  - app/src/main/java/com/smartisan/music/data/netease/crypto/XeapiModels.kt
  - app/src/main/java/com/smartisan/music/data/netease/crypto/XeapiKeyStore.kt
  - app/src/main/java/com/smartisan/music/data/netease/crypto/XeapiKeyManager.kt
  - app/src/main/java/com/smartisan/music/data/netease/NeteaseCrypto.kt
  - app/src/main/java/com/smartisan/music/data/netease/NeteaseHttpClient.kt
  - app/src/test/java/com/smartisan/music/data/netease/crypto/X25519Test.kt
  - app/src/test/java/com/smartisan/music/data/netease/crypto/XeapiCryptoTest.kt
  - app/src/test/java/com/smartisan/music/data/netease/crypto/XeapiKeyManagerTest.kt
  - app/src/test/java/com/smartisan/music/data/netease/crypto/NeteaseHttpClientXeapiTest.kt
  - .harness/runs/run-20261219-netease-complete-v1/T02/result.md
verification:
  compileDebugKotlin: not_run_by_subagent
  testDebugUnitTest: not_run_by_subagent
  assembleRelease: not_run_by_subagent
  git_diff_check: passed_on_task_files
  static_review: passed
  reason: "subagent bash write-scope gate rejects repo-root/Gradle writes; lead will run Gradle"
evidence:
  - .harness/runs/run-20261219-netease-recovery-v1/T03/dex_dump.txt (yb3 4015145-4015500, xz5 3975234-3975450, bm.u ~437331, bm.Y ~433440)
  - app/src/main/java/com/smartisan/music/data/netease/NeteaseHttpClient.kt:116-139 (XEAPI B/S/R + eparams fallback + lastXeapiKeyFailure)
  - app/src/main/java/com/smartisan/music/data/netease/crypto/XeapiKeyManager.kt:36-96 (registration request/response), 149-197 (merge/persist)
open_issues:
  - "Gradle compile/unit tests pending (blocked by subagent bash write-scope gate); lead to run"
  - "NeteaseCloudMusicUiSource.kt:191 second NeteaseHttpClient needs XeapiKeyManager injection (UI-owned)"
  - "No automatic eparams retry if server rejects B/S/R (matches APK fallback only on key-unavailable)"
```
