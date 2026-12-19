# T04 / A4 Result Block

## Status
PARTIAL — UI, navigation, shell entry and tests are written; MERGE-bound integration gaps remain (see below). No files outside owned paths were modified. Gradle compilation/tests were NOT executed in this environment (no Java runtime on PATH); verification is static review only.

## Changed files
- `app/src/main/java/com/smartisan/music/ui/cloud/CloudMusicModels.kt` (new) — UI state port, load-result contract, neutral home section order by `CloudHomePreference`.
- `app/src/main/java/com/smartisan/music/ui/cloud/CloudMusicController.kt` (new) — home/search/collection state machine, defensive recency sorting, stale/offline and unavailable handling, preference persistence. No fabricated data.
- `app/src/main/java/com/smartisan/music/ui/cloud/CloudHomePreferenceStore.kt` (new) — SharedPreferences-backed preference store (`cloud_home_ui` / `home_preference`), default Mixed.
- `app/src/main/java/com/smartisan/music/ui/cloud/CloudMusicUiSourceFactory.kt` (new) — integration seam returning `UnavailableCloudMusicUiSource` until the NetEase adapter is wired.
- `app/src/main/java/com/smartisan/music/ui/cloud/CloudQrCode.kt` (new) — pure-Kotlin QR encoder (byte mode, EC level M, versions 1–9) and Compose `CloudQrCode` renderer; used only for real `qrUrl` from the login state.
- `app/src/main/java/com/smartisan/music/ui/cloud/CloudComponents.kt` (new) — shared cloud UI components (title bar, buttons, notice/state cards, search entry, track/collection rows/cards, account row, preference selector).
- `app/src/main/java/com/smartisan/music/ui/cloud/CloudMusicPage.kt` (new) — CloudMusic destination root with internal stack: neutral home, cloud search, QR login, daily recommendation, playlist/album detail; own `BackHandler` and 128dp-safe-ish layouts; no local-search reuse.
- `app/src/main/java/com/smartisan/music/ui/navigation/MusicDestination.kt` (modified) — added `CloudMusic` destination (`route = "cloud_music"`), placeholder label/icon resources.
- `app/src/main/java/com/smartisan/music/ui/navigation/NavigationLayout.kt` (modified) — default pinned bottom entries `[CloudMusic, Songs]` (+ fixed More); hidden-tab migration retains legacy `[Playlist, Songs]` preference; destination order includes CloudMusic first.
- `app/src/main/java/com/smartisan/music/ui/shell/MusicAppShell.kt` (modified) — CloudMusic routed to `CloudMusicPage`, added to `DestinationsWithOwnedTitleBar` and from-More back handling, default `currentDestination` now CloudMusic.
- `app/src/test/java/com/smartisan/music/ui/cloud/CloudMusicControllerTest.kt` (new) — 5 JUnit tests: sorting + stale/offline mapping, unavailable not empty, search trim/idle, failure/collection no fabrication, preference persistence/section order.
- `.harness/runs/run-20261219-netease-recovery-v1/T04/result.md` (new) — this result.

## Behavior implemented
- Neutral "云音乐" home: title bar, prominent cloud search entry, account/login entry, home preference selector (只看我的内容 / 混合 / 推荐优先), sections ordered by preference: 最近播放, 每日推荐 (horizontal cards + 查看全部), 我的歌单与专辑, 探索 (keywords → search + recommended playlists). Empty/offline/error/unavailable states are explicit cards/notices with retry; cached snapshot is preserved on failures.
- Cloud search subpage with editable query, blank-query guard, loading/success/empty/error/unavailable states; playlists/albums open collection detail.
- QR login subpage: requests QR only on user action; renders `imagePng` if provided, otherwise QR from `QrReady.content`; loading/signed-out/signed-in/error/unavailable states; cancels login on dispose. Never fabricates a QR or network result.
- Daily recommendation and collection detail subpages with explicit empty/error states.
- `onTrackPlay` hook exists on `CloudMusicPage`/rows but is passed `null` by the shell (playback wiring is a MERGE gap).

## Interface assumptions (documented in `CloudMusicModels.kt` KDoc)
- `CloudMusicUiSource.loadHome/search/loadCollection` map network failure to `Failure`, offline cache to `Stale`, and missing repository to `Unavailable`; `loadHome` returns account + recency fields; `search` returns a real empty result only for genuine no-match.
- `requestLogin()/cancelLogin()` drive `NeteaseQrLoginController`; `loginState` comes from its StateFlow. T02 contract (`NeteaseQrLoginState`, `NeteaseProfile`, `NeteaseAuthRepository`) needs a thin adapter in `CloudMusicUiSourceFactory` at MERGE; only `qrUrl` / `content` is required (no PNG required).
- `CloudUserProfile.userId` is a String in the UI model; T02's NetEase profile id may need `.toString()` conversion in the adapter.

## MERGE integration gaps (must be done by lead / MERGE owner)
1. **Compile blocker**: `ui/shell/tabs/MusicTabContent.kt:138` has an exhaustive `when` over `MusicDestination` without a `CloudMusic` branch (missing branch/enum). Not modified per write boundary. `MusicAppShell.kt` now bypasses `MusicTabContent` for CloudMusic, but the compiler still requires exhaustiveness there.
2. **Resource placeholders**: `MusicDestination.CloudMusic` uses `R.string.app_name` ("音乐") as label and `R.drawable.tabbar_album_selector` / `morepage_album_selector` as icon placeholders. Replace with real cloud-music label ("云音乐") and selector icon once resources are added; no resource files were touched per boundary. `CloudMusicPage` uses literal title "云音乐" consistently.
3. **Old navigation tests**: `app/src/test/.../ui/navigation/NavigationSettingsTest.kt` expectations still encode the old default (Playlist/Songs/More). They were not modified (not owned); update them to the new default `[CloudMusic, Songs, More]` while keeping legacy hidden-tab migration expectations.
4. **Adapter wiring**: `createCloudMusicUiSource`/`rememberCloudMusicUiSource` currently returns `UnavailableCloudMusicUiSource`. Replace with a real adapter mapping T02's final API (`data.netease.auth.NeteaseAuthRepository`, `NeteaseQrLoginController` with `state: StateFlow<NeteaseQrLoginState>`, `NeteaseQrLoginState` Idle/Loading/WaitingScan(qrUrl,unikey)/WaitingConfirm(qrUrl,unikey)/Expired/Success(profile)/Error(message), `data.netease.model.NeteaseUserProfile`, `NeteasePreferencesSnapshot`; store `data.settings.NeteasePreferencesStore`) and the NetEase library repository to `CloudMusicUiSource` (map login states to `CloudLoginUiState`, profile ids to String, real home/search/collection data; `QrReady.content = qrUrl`; `requestLogin` starts controller / calls `requestQrKey`, `cancelLogin` cancels; `NeteaseAuthException` maps to Error/notice, IO errors to network error).
5. **Playback wiring**: pass `onTrackPlay` from `MusicAppShell` (enqueue/play via existing playback coordinator, mapping `CloudTrack` to `MediaItem`) and decide how cloud track action sheets work; currently rows are non-clickable (`null` handler).
6. **QR validation**: self-contained QR encoder is structurally reviewed but not device-validated or unit-tested against a reference decoder; verify with a real QR scan or supply `imagePng` in the adapter / replace with a vetted library.
7. **Verification**: run `./gradlew :app:compileDebugKotlin` and `:app:testDebugUnitTest --tests "*CloudMusicControllerTest" --tests "*NavigationSettingsTest"` after fixes. Watch `MusicAppShell` BackHandler interplay when CloudMusic is presented from More and `CloudMusicPage` owns a subpage (child BackHandler is expected to win; verify on device).

## Constraints observed
Did not modify `data/netease`, `playback`, `songs`, `structure.md`, `subagent.md`, `state.json`, resources, or `MusicTabContent.kt`. CloudMusic bottom tab and home do not fabricate network data; unavailability is shown explicitly.
