# T02 APK auth/network 证据笔记（进行中）

基线 APK: `/home/kerze/.dsh/attachments/v1/files/31/31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b/音乐..apk`
- versionName 0.4.0 / versionCode 6 / revision `74fc5da002056b05472de63d8db42153bd3bd890`
- Manifest 权限: INTERNET、ACCESS_NETWORK_STATE、WAKE_LOCK（当前仓库无 INTERNET 且 `ACCESS_NETWORK_STATE` 被 `tools:node="remove"`）
- 反编译环境：JDK `/home/kerze/hmclce/.tools/jdk-17.0.13+11`；jadx 1.5.1 在 `/tmp/jadx`；输出 `/tmp/apk-src`（普通）、`/tmp/apk-src-bad`（`--show-bad-code`）、dex `/tmp/apkx/classes.dex`。

## 混淆类映射
- `p000.sf3` = NeteaseRepository（单类 2946 行）。构造器创建 OkHttp 客户端 `ec3`，挂 `bc3`（Cookie/头拦截器）和 `yb3`（请求体加密拦截器）。
- `p000.yb3` = 请求体加密拦截器：`/weapi/`或`/api/`→WEAPI；`/eapi/`→EAPI；`/linux/api/`→LINUXAPI；`/xeapi/`→XEAPI。
- `p000.xb3` enum: WEAPI(0), EAPI(1), LINUXAPI(2), XEAPI(3)。
- `p000.C0932x9` 静态 crypto 工具：
  - `m10337e(data, key)` = AES/CBC/PKCS5Padding，key UTF-8，IV `"0102030405060708"`，Base64 输出。
  - `m10338f(data, key)` = AES/ECB/PKCS5Padding，hex 小写输出。
  - `m10349r(JSONObject)` 解析 `/eapi/nuser/account/get`：`profile.userId` 或 `account.id` >0 才有效；nickname=profile.nickname 否则 account.userName 否则 `"云音乐用户"`；avatarUrl=profile.avatarUrl；backgroundUrl=profile.backgroundUrl；signature/vipType 同 profile；否则返回 null。
- `p000.fc3` 响应封装：`f6040a`=code（JSON `code` 或 HTTP status），`f6041b`=JSONObject，`f6042c`=headers（`m5741b("Set-Cookie")` → List<String>）。
- `p000.ec3` HTTP 封装（`m2706o(path, JSONObject, continuation)` → fc3）。
- `p000.uc3` = NeteasePreferencesSnapshot(cookies:String, profile:zf3?, audioQuality:rb3, useRealIp:Boolean, customRealIp:String, localSongMatches:Map<String,Long>)；`m9277a()` = cookies 非空且 profile.userId>0。
- `p000.zf3` profile 字段：`f27028a` userId:Long, `f27029b` nickname, `f27030c` avatarUrl, `f27031d` backgroundUrl, `f27032e` signature, `f27033f` vipType。
- `p000.fd3` = NeteasePreferencesStore：DataStore 名 `netease_preferences`；`m3466b(Context)` 取 DataStore；`m3465a(String json)` 解析 String→Long map（仅 >0）。
- 偏好 key（在 R8 合并类 `rx2` 中）：`cookies`, `user_id`, `nickname`, `avatar_url`, `background_url`, `signature`, `vip_type`, `audio_quality`, `use_real_ip`, `local_song_matches_json`。
- `p000.c06` = xeapiKeyDataStore，DataStore 名 `netease_xeapi_keys`。
- `p000.zb3` object，`current` 属性供 EAPI header `deviceId`，值来自 `zb3.f26963b.getValue()`。

## 加密协议（精确）
WEAPI：
1. body JSON 加 `csrf_token`（Cookie header 中 `__csrf=([^;]+)` 第一组，缺省 `""`）与 `e_r=false`。
2. 随机 16 位 key，字符表 `abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789`。
3. `params = C0932x9.m10337e(C0932x9.m10337e(json, "0CoJUm6Qyw8W8jud"), randomKey)`（两次 AES-CBC，各输出 Base64 字符串）。
4. `encSecKey`: 随机 key 反序字符串 → UTF-8 bytes → BigInteger → modPow(0x010001, RSA_MODULUS) → hex 左补 0 到 256。
   RSA_MODULUS = `e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725152b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312ecbda92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7`
5. 表单 fields: `params`, `encSecKey`，Content-Type `application/x-www-form-urlencoded`。

EAPI：
1. URL 去前缀后 `apiPath = path.replace("/eapi/", "/api/")`；JSON 加 `header`: `osver`=Build.VERSION.RELEASE ?: "14", `deviceId`, `os`="android", `appver`="9.0.90", `versioncode`="140", `mobilename`=Build.MODEL ?: "Android", `buildver`=毫秒时间戳字符串前10位, `resolution`="1920x1080", `requestId`=millis+"_"+random(1000..9999)；再加 `e_r=false`。
2. `md5 = md5("nobody"+apiPath+"use"+json+"md5forencrypt")` 小写 hex 左补 32。
3. `params = hexUpper(AES/ECB/PKCS5(apiPath+"-36cd479b6b5-"+json+"-36cd479b6b5-"+md5, "e82ckenh8dichen8"))`，表单 field `params`。

XEAPI：`eparams = hexUpper(AES/ECB/PKCS5(json, "rpaWUfe92PZ4WjM9"))`。LINUXAPI 为 X25519 安全密钥注册（`https://interface.music.163.com/api/gorilla/anti/crawler/security/key/get`，存 `netease_xeapi_keys`）。

## 二维码登录流程（sf3/kc3）
- `sf3.m8659K(cont)` unikey：POST `/weapi/login/qrcode/unikey` body `{"type":1}`；code==200 且 trim(unikey) 非空 → 返回 unikey；否则 `throw IllegalStateException("二维码获取失败 (" + code + ")")`；异常包成 Result.failure。
- `sf3.m8657I(unikey, cont)` 轮询：`qrUrl = "https://music.163.com/login?codekey=" + unikey`；POST `/weapi/login/qrcode/client/login` body `{"key": unikey, "type": 1}`。
  - code 800 → Expired(hd3)；801 → WaitingScan(md3)(qrUrl, unikey)；802 → WaitingConfirm(ld3)(qrUrl, unikey)；803 → 取 `Set-Cookie` header 列表，与旧 cookies 合并（`pz1.m7607t`），非空则 `m8654E(mergedCookies, cont)` 校验账号，成功 → Success(kd3)；
  - 默认 → Error(gd3)(message = body.optString("message") 非空则用之，否则 `"状态码 " + code`)。
- `kc3.mo12t`：状态 `LoadingKey`(jd3)、bitmap 置空 → m8659K；失败 → gd3(msg ?: "无法获取登录二维码")；成功 → 生成二维码 bitmap（s62 + v50.m9518g0）→ state WaitingScan(md3, qrUrl, unikey)；循环：delay 2200ms → m8657I(unikey)；kd3 → 读取快照并把 profile 回传 callback；hd3/md3/ld3/gd3 → 更新状态并继续/结束。
- `sf3.m8658J(cont)` 刷新：读快照；cookies 空 → `throw IllegalStateException("当前未登录")`；POST `/weapi/login/token/refresh` `{}` → 若有 Set-Cookie 则合并保存；POST `/eapi/nuser/account/get` `{}` → m10349r 解析；null → `throw IllegalStateException("会话已失效，请重新登录")`；保存 cookies+profile；调用 `m8665R(userId, cont)`；返回 profile。
- 状态类：`id3`=Idle, `jd3`=LoadingKey, `md3`(qrUrl, unikey)=WaitingScan, `ld3`(qrUrl, unikey)=WaitingConfirm, `hd3`=Expired, `kd3`=Success, `gd3`(message)=Error。
- 账号获取（显式 cookie）`m8654E(String cookie, cont)` — 待细读。

## 补充证据（T02 实现依据）
### `sf3.m8654E(String rawCookie, cont)`（显式 Cookie 登录）
- `m8647H(raw)` 归一化：trim；空→`""`；不含 `=`→`"MUSIC_U="+raw`；否则按 `;` 和 `\n` 拆分、trim，只保留含 `=` 的段，以 `"; "` 连接。
- 归一化为空 → `throw IllegalStateException("Cookie 不能为空")`。
- 先 `store.saveCookies(normalized)`（`rx2.m8417L`），再 POST `/eapi/nuser/account/get` `{}`；解析 `m10349r`；为 null → `throw IllegalStateException("登录凭据无效或已过期")`；有效 → `store.saveCookiesAndProfile(normalized, profile)`（`m8407B`），清内存缓存并 `m8665R(userId)`，返回 profile。异常统一包 Result.failure。
- 即：Cookie 在账号校验前已落盘；profile 为空时不算登录成功。

### 刷新 `m8658J` 顺序
1. 读快照；cookies 为空 → `throw IllegalStateException("当前未登录")`。
2. POST `/weapi/login/token/refresh` `{}`；若响应 `Set-Cookie` 非空 → `merge(oldCookies, headers)`，非空则 `saveCookies`。
3. POST `/eapi/nuser/account/get` `{}`；解析 profile；null → `throw IllegalStateException("会话已失效，请重新登录")`。
4. 读取当前快照 cookies，`saveCookiesAndProfile(snapshot.cookies, profile)`，调用 `m8665R(userId)`，返回 profile。

### 退出 `m8655F`
- 清内存缓存（`f19718g`、`f19716e` 置空、`f19722k/f19723l = null`）并清 WebView CookieManager/WebStorage（`dq0` case 2）。
- 偏好清除 key（`dq0` case 1 + `rx2` 常量）：`cookies`、`user_id`、`nickname`、`avatar_url`、`background_url`、`signature`、`vip_type`；保留 `audio_quality`、`use_real_ip`、`local_song_matches_json`。无网络退出请求。

### `bc3` 请求头与主机（认证拦截器）
- 读取偏好 cookies；EAPI/XEAPI 会改 host：`/eapi/`→`interface.music.163.com`；`/xeapi/`→`interface3.music.163.com`；其他→`music.163.com`。
- WEAPI（及 `/api/`）：
  - UA `Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36`；`Referer: https://music.163.com`。
  - Cookie：请求已有 Cookie + 偏好 cookies（若路径不含 `/login/qrcode/`）；过滤空串；若结果不以 `os=` 开头则末尾追加 `"; os=pc; osver=Microsoft-Windows-10-Professional-build-10512-64bit; appver=3.0.1.201552"`（空则直接该串）。
- EAPI：
  - UA `NeteaseMusic/9.0.90 (Linux; U; Android <osver>; zh_CN; <model>)`。
  - Cookie：偏好 cookies 按 `"; "`/`";"` 拆，剔除 trim 后以 `os=` 开头的段，去空，以 `"; "` 连接；末尾追加 `os=android; appver=9.0.90; osver=<osver>`（空则仅后缀）。
- XEAPI：
  - UA `NeteaseMusic/9.5.61.260802021928(9005061);Dalvik/2.1.0 (Linux; U; Android <osver>; <model>)`；headers `X-Client-Enc-State: ENCRYPTED`、`x-aeapi: true`、`content-type: application/x-www-form-urlencoded;charset=utf-8`、`x-deviceid`、`x-os: android`、`x-osver`、`x-appver: 9.5.61`、`x-sdeviceid`、`x-buildver`；若 cookies 含 `MUSIC_U=([^;]+)` 加 `x-music-u`。
  - Cookie：`os=android; osver=<osver>; appver=9.5.61; deviceId=<id>; sDeviceId=<id>; buildver=<10位秒级>` + 偏好 cookies。
- deviceId（`zb3`/`sj2` case 23）：`md5Hex(BUILD.BRAND + "_" + BUILD.MODEL + "_" + BUILD.BOARD)` 左补 32 位小写 hex。
- `buildver`：`nowMillis.toString().take(10)`（毫秒时间戳前 10 位，即秒级）。

### `ec3` HTTP 封装与 OkHttp 配置
- `sf3` 构造：`Content-Type: application/json; charset=utf-8`；connect/read/write 超时 = 15s/20s/15s；拦截器顺序 `bc3`（Cookie/头）→ `yb3`（请求体加密）；`OkHttpClient.Builder`。
- `as1` case 4（`ec3.m2706o`）：相对路径前加 `https://music.163.com`（若已以 http:// 或 https:// 开头则原样）；POST JSON；解析响应体 JSON；`fc3(code = body.optInt("code", httpStatus), body, headers)`；空响应体 → `throw IOException("Empty response body from " + path + " (HTTP " + httpStatus + ")")`。
- 无自动 Set-Cookie 持久化；由登录/刷新流程显式合并保存。

### `yb3` 请求加密选择
- `/eapi/` → EAPI；`/xeapi/` → XEAPI（`eparams = AES/ECB(json, "rpaWUfe92PZ4WjM9")` 大写 hex，表单 field `eparams`）；`/linux/api/` → LINUXAPI（X25519/BouncyCastle 密钥注册，暂不实现）；`/weapi/`、`/api/` → WEAPI；其他路径不改 body。
- 空 body 视为 `{}`；WEAPI 的 csrf 取 `bc3` 写入后的 `Cookie` 头中 `__csrf=([^;]+)`。
- EAPI `apiPath`：若路径含 `/eapi/`，从该位置截取后把 `/eapi/` 替换为 `/api/`（首个）；`params` 大写 hex 表单 field。

### 账号解析 `C0932x9.m10349r`
- userId = `profile.userId`（>0）否则 `account.id`（>0）否则返回 null。
- nickname = `profile.nickname`（非空）否则 `account.userName`（非空）否则 `"云音乐用户"`。
- avatarUrl = `profile.avatarUrl` 或 `""`；backgroundUrl = `profile.backgroundUrl` 或 `""`（二者经 `rz1.m8493k` 归一化）；signature = `profile.signature` 或 `""`；vipType = profile.optInt("vipType", 0)，profile 为 null 时取 account.optInt("vipType", 0)（jadx 显示如此）。
- profile 构造参数顺序（`zf3.<init>`）：(vipType, userId, nickname, avatarUrl, backgroundUrl, signature)。

### Cookie 合并 `pz1.m7607t(existing, setCookieList)`
- existing 按 `;` 拆、trim、仅含 `=` 的段；按第一个 `=` 拆 key/value（trim）；LinkedHashMap 保留顺序（同 key 覆盖原位）。
- 每条 Set-Cookie：按 `;` 拆、trim；首段需含 `=`；key/value 非空；若其余属性中有 `Max-Age=0` 则忽略本次写入（不覆盖也不删除旧值）；否则 put（覆盖）。
- 输出 `key=value` 以 `"; "` 连接。
- `m8647H` 归一化见上。

### 仓库现状补充
- `app/build.gradle.kts`：无 okhttp；testImplementation 仅 junit + org.json；compileSdk 37、minSdk 27、targetSdk 36、versionName 0.3.0、versionCode 6；`gradle/libs.versions.toml` 不可改（不在 owned_paths），依赖需在 app/build.gradle.kts 直接声明坐标。
- `AndroidManifest.xml`：无 INTERNET；`ACCESS_NETWORK_STATE` 以 `tools:node="remove"` 移除；需要恢复 INTERNET。
- 现有 settings store 模式：`playback_settings` 等 DataStore 委托 + `Flow<Settings>` map + `data class`；JVM 测试仅测纯函数/映射，不用 Robolectric。
- `state.json`：T02 deliverable 含 `NeteaseHttpClient.kt`、`NeteaseCrypto.kt`、`data/settings/NeteasePreferencesStore.kt`、`T02/result.md`；acceptance：可持久化 Cookie/登录状态并支持二维码轮询与退出；网络失败不伪造成功；受影响 JVM tests pass。T03 owns `data/netease/model/`、`cache/`、`NeteaseRepository.kt`、`NeteaseMediaMapper.kt`；T04 owns `ui/cloud/` 等。
- 已与 t03-netease-data / t04-cloud-ui 发消息对齐公开 API；T04 问及仅提供 qrUrl（不生成位图）已答，UI 自行渲染二维码；T04 会在 ui/cloud 写 adapter。
- 音频品质枚举值（APK `rb3`）：`standard, higher, exhigh, lossless, hires, jyeffect, sky, jymaster`，显示名 Standard/Higher/ExHigh/Lossless/HiRes/JyEffect/Sky/JyMaster。
