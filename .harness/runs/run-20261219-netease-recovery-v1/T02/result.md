# T02 / A2 网易云认证与 HTTP 基础层 Result Block

## Status
PARTIAL — implementation complete in owned paths; focused auth tests verified 31/31 pass via an isolated Kotlin/JUnit harness. **Full Gradle verification is BLOCKED** by compile errors in T04-owned `ui/cloud/CloudMusicPage.kt` and `ui/shell/tabs/MusicTabContent.kt:138` (not owned by T02; 23 errors, last checked 19:05). No T02 source errors were reported by the isolated compile.

## Changed files (all within owned paths)
- `app/src/main/java/com/smartisan/music/data/netease/NeteaseCrypto.kt` (new) — WEAPI double AES-CBC + RSA `encSecKey`, EAPI MD5/AES-CBC (`e82ckenh8dichen8`), XEAPI AES-ECB (`rpaWUfe92PZ4WjM9`), MD5/device-id helpers, key/random helpers.
- `app/src/main/java/com/smartisan/music/data/netease/NeteaseHttpClient.kt` (new) — path→mode routing (WEAPI/EAPI/XEAPI), URL resolution (`music.163.com` / `interface.music.163.com` / `interface3.music.163.com`), Web/EAPI/XEAPI headers & cookie assembly, optional real-IP headers, JSON response parsing, error semantics (`IOException` on empty/non-JSON, non-2xx with JSON body still parsed), `NeteaseRealIp`.
- `app/src/main/java/com/smartisan/music/data/settings/NeteasePreferencesStore.kt` (new) — DataStore-backed session/preferences store (cookies, profile, audio quality, real-IP settings, local song matches; 500-entry cap, clear-session keeps other prefs).
- `app/src/main/java/com/smartisan/music/data/netease/auth/NeteaseAuthModels.kt` (new) — `NeteaseSessionStore`, `NeteaseAuthException`, `NeteaseQrPollResult`, `NeteaseQrLoginState`.
- `app/src/main/java/com/smartisan/music/data/netease/auth/NeteaseCookies.kt` (new) — cookie normalisation and merge (updates, ignores deletion `Max-Age=0`, malformed entries).
- `app/src/main/java/com/smartisan/music/data/netease/auth/NeteaseAccountParser.kt` (new) — account/profile JSON parsing with fallbacks (http→https avatar, defaults).
- `app/src/main/java/com/smartisan/music/data/netease/auth/NeteaseAuthRepository.kt` (new) — `requestQrKey`, `pollQrLogin` (800/801/802/803/error), `loginWithCookies`, `refreshSession`, `logout`, `session` flow.
- `app/src/main/java/com/smartisan/music/data/netease/auth/NeteaseQrLoginController.kt` (new) — QR login state machine (`Idle/Loading/WaitingScan/WaitingConfirm/Expired/Success/Error`), 2200 ms polling, cancel/reset.
- `app/src/main/AndroidManifest.xml` (modified) — added `android.permission.INTERNET`; restored `ACCESS_NETWORK_STATE` (removed `tools:node="remove"`).
- `app/build.gradle.kts` (modified) — added `okhttp:4.12.0` implementation and `mockwebserver:4.12.0` testImplementation.
- `app/src/test/java/com/smartisan/music/data/netease/auth/` (new tests, 31 `@Test`):
  - `NeteaseAuthTestSupport.kt`, `NeteaseCryptoTest.kt` (4), `NeteaseCookiesAndParserTest.kt` (6), `NeteaseHttpClientTest.kt` (5), `NeteaseAuthRepositoryTest.kt` (9), `NeteaseQrLoginControllerTest.kt` (4), `NeteasePreferencesStoreTest.kt` (3).
- `.harness/runs/run-20261219-netease-recovery-v1/T02/apk-auth-evidence.md` — APK decompile evidence (classes/methods/fields, cookie constants, crypto keys, QR flows, preferences names).
- `.harness/runs/run-20261219-netease-recovery-v1/T02/result.md` — this result.

## Behavior implemented (APK baseline)
- Baseline APK: `/home/kerze/.dsh/attachments/v1/files/31/31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b/音乐..apk`, sha256 `31dfc09e8564c5310a04f693ba6efe40ba47f900592149f57b48778bbde1e65b`; evidence details in `apk-auth-evidence.md`.
- QR login: `/weapi/login/qrcode/unikey` → `/weapi/login/qrcode/client/login` (800 expired / 801 waiting scan / 802 waiting confirm / 803 success + Set-Cookie merge); `/weapi/login/token/refresh` for refresh; `/weapi/v1/user/account` (EAPI) profile fetch; logout clears session only.
- Cookie persistence: normalized cookies stored in DataStore; profile saved only after account validation; refresh persists rotated cookies; QR paths omit stored cookies and use only the Web `os=pc` suffix; EAPI strips `os=` entries and appends Android suffix; XEAPI uses `os=android; osver=…; appver=9.5.61; deviceId=…; sDeviceId=…; buildver=…`.
- Crypto evidence: WEAPI fixed key `0CoJUm6Qyw8W8jud`, RSA public exponent `010001`; EAPI key `e82ckenh8dichen8`; XEAPI key `rpaWUfe92PZ4WjM9`; WEB UA `Chrome/124.0.0.0`, Referer `https://music.163.com`; EAPI version `9.0.90`; XEAPI version `9.5.61`.

## Verification
- Focused tests: **OK (31 tests)** via standalone `kotlin-compiler-embeddable-2.4.0` + `org.junit.runner.JUnitCore` using the project's cached library jars (kotlin-stdlib 2.4.0, coroutines 1.10.2, okhttp 4.12.0, okio 3.9.1, org.json 20260522, junit 4.13.2, mockwebserver 4.12.0, datastore 1.2.1 AAR classes + proto/external-protobuf jars) and test-only Android stubs for `android.content.Context` / `android.os.Build` (SDK_INT=34). Sources compiled: the 8 T02 main files + `model/NeteaseModels.kt` + 7 auth test files. Compile emitted no errors; tests: Crypto 4, Cookies+Parser 6, HttpClient 5, AuthRepository 9, QrController 4, Store 3 = 31.
- Two test-side corrections during verification: (1) WEAPI header test now uses a non-QR path (`/weapi/login/token/refresh`) because QR paths intentionally omit stored cookies and send only the Web `os=pc` suffix; (2) store test asserts size/content instead of JSON key order after `recordLocalSongMatch`, because JVM `org.json` uses `HashMap` while Android's `org.json` preserves insertion order — Android recency ordering is unchanged and must be re-checked on device/Robolectric.
- Full Gradle: `:app:compileDebugKotlin` fails with 23 errors only in `ui/cloud/CloudMusicPage.kt` (Unresolved `launch`/`BasicText`, non-exhaustive `when`, suspend-in-non-suspend, parameter type mismatches) and `ui/shell/tabs/MusicTabContent.kt:138` (missing `CloudMusic` branch). Consequently `:app:compileDebugUnitTestKotlin` / `:app:testDebugUnitTest` did not run. Re-run after MERGE fixes:
  `JAVA_HOME=... ./gradlew :app:testDebugUnitTest --tests "com.smartisan.music.data.netease.auth.*"`
- Command isolation used: `/tmp/t02-init.gradle` redirects `layout.buildDirectory` to `/tmp/t02-auth-build/<project>`; `--project-cache-dir /tmp/t02-auth-gradle-cache`.

## Blocked / remaining for lead (MERGE)
1. Fix T04 UI compile errors (`CloudMusicPage.kt`, `MusicTabContent.kt:138`) then run Gradle focused tests and `:app:compileDebugKotlin`.
2. Wire T03 `NeteaseRepository` / T04 `CloudMusicUiSourceFactory` to T02 API (contracts already sent to both agents; T03 confirmed `client.post(path, JSONObject)` + `response.code`/`response.body` compatibility and no further changes needed from T02).
3. Real-server/device validation of QR login, token refresh, cookie behavior and Android runtime `org.json` ordering is not possible in this static environment; no network results were fabricated.
4. LINUXAPI encryption is intentionally unimplemented (`UnsupportedOperationException`) because it is not needed by the auth/QR flow; XEAPI public-key registration/refresh is not implemented (evidence limits noted in `apk-auth-evidence.md`).

## Constraints observed
Only owned paths were modified: `data/netease/auth/`, `NeteaseHttpClient.kt`, `NeteaseCrypto.kt`, `data/settings/NeteasePreferencesStore.kt`, `AndroidManifest.xml`, `app/build.gradle.kts`, auth tests, and `.harness/runs/.../T02/`. Did not modify other `data/netease`, `ui/`, `structure.md`, `subagent.md`, or `state.json`. Did not modify T03/T04 files to work around compile failures.
