# IceGram Unified Settings + ICECORE LAB

## Baseline — 2026-12-01

- Working branch: `codex/stageb2`; initial HEAD: `edcfea4fa8b6837b7ad62781872f8c2d17225870`.
- Existing uncommitted `NIGHT_LOG_5.md` and `XRAY_LOG.md` are excluded from every commit.
- Previous ICECORE, Xray, history, gift archive, smart media, plugin and Telegram implementations are preserved.
- `git status` requires `--ignore-submodules=all`: the existing media submodule gitfile is invalid in this checkout. No submodule files are changed.
- There are no AGENTS.md instructions in this repository.

## Original architecture and provenance audit

The original root exposes three parallel menus from both `SettingsActivity` and `ProfileActivity`. `MainPreferencesActivity` repeats that split. `IcegramFeaturesPreferencesActivity` mixes privacy, performance, network, UI presets, plugins and attribution on one long screen. `AyugramPreferencesActivity` contains exactly four controls; there is no independent AyuGram configuration/database subsystem in this tree.

| Existing function | Original UI | Storage / dependency | Actual handler and consumers | Destination |
|---|---|---|---|---|
| Hide online | AyuGram | `icegram/icegram_hide_online`, fallback `ayugram_ghost_mode` | `GhostModeController.setOnlineHidden`, refreshes activated accounts; native transport hooks | Privacy / Ghost controls |
| Hide typing | AyuGram | `icegram/icegram_hide_typing`, same legacy fallback | `GhostModeController.setTypingHidden`, cloud request suppression | Privacy / Ghost controls |
| Hide read receipts | AyuGram | `icegram/icegram_hide_read_receipts`, same legacy fallback | `GhostModeController.setReadReceiptsHidden`, generation tokens and queued receipt invalidation | Privacy / Ghost controls |
| Hide story views | AyuGram | `icegram/icegram_hide_story_views`, original default false (independent of legacy master fallback) | `GhostModeController.setStoryViewsHidden`, story receipt generation tokens | Privacy / Ghost controls |
| Ghost aggregate | IceGram | legacy `ayugram_ghost_mode` plus four independent values | `GhostModeController.setEnabled`; does not touch history/silent send | Privacy |
| Ghost exceptions | IceGram | `ghost_excluded_dialogs_<clientUserId>`; secret chats excluded | original per-account exception checks | Privacy |
| Local message history (Ayu-inspired, not separate Ayu storage) | IceGram | `ayugram_message_history`; bounded native database; encrypted/ephemeral messages excluded | `MessagesStorage`, `MessageHistoryStore`, existing clear/prune handlers | Privacy / Local history |
| History exceptions | IceGram | `history_excluded_dialogs_<clientUserId>` | account storage clears excluded chat versions | Privacy |
| Deleted snapshots / in-chat projection | IceGram | `icegram_deleted_message_marking`, `icegram_deleted_projection`; projection depends on marking | native archive/projection hooks | Privacy |
| Read on send / silent send | IceGram | `icegram_read_on_send`, `icegram_silent_send` | original native read-on-send and request privacy hooks | Privacy / Messages respectively |
| Hide sponsored messages | IceGram and ICECORE | separate `hide_channel_sponsored_messages` and `icecore/HIDE_SPONSORED`, different runtime coverage | original channel filtering versus `IcecoreUi.hideCard` | Interface; independent semantics retained |
| Hide phone / save message button | IceGram and exteraGram | original `exteraconfig` delegates | original profile/chat consumers | Interface / Profile; Messages / original chat controls; duplicate IceGram toggles removed |
| Performance / classic presets | IceGram | native `LiteMode`, original exteraGram delegates | original assignments and restart behavior | ICECORE / Memory; Interface |
| Compact bitmap cache / lazy widgets | IceGram | `compact_image_cache`, `lazy_widgets` (existing defaults true) | `ImageLoader`, lazy view hooks; restart required | ICECORE / Memory |
| Ultra economy | IceGram | transactional native snapshots and original options | `UltraEconomyController`; native settings restoration preserved | ICECORE / Background |
| Smart media / cache management | IceGram | account smart-media state; native Telegram cache index | `SmartMediaController`, `DownloadController`, `CacheControlActivity` | ICECORE / Memory and downloads |
| Forward date / forwards count | ICECORE Extensions | original `FORWARD_DATE`, `FORWARDS_COUNTER` | native MessageObject/ChatMessageCell rendering | Messages / Forwarding |
| Background / memory / send queue | ICECORE | original enum-name keys, all default false | `IcecoreEngine`, `IcecoreMessaging`, `IcecoreQueue` | ICECORE subpages |
| Connectivity / Xray / MTProto / proxy intelligence | ICECORE + IceGram | original stores, encrypted Xray secrets, native proxy state | original connectivity/Xray/auto-proxy controllers | ICECORE subpages; networking unchanged |
| Native UI filters | ICECORE Interface | original Paid/Profile/Chat/Stories/Menus/Additional enum keys | `IcecoreUi` and direct native hooks | Interface / Telegram elements |
| General / Appearance / Chats / navigation / swipe / inline | exteraGram | original delegates and account controllers | original switch handlers | Messages, Interface, Notifications, ICECORE downloads |
| Plugins / AI / integrations | exteraGram + IceGram | original plugin/AI/pill stores | original controllers and screens | Extensions |
| Sounds / grouping / notification exceptions | Telegram | account notifications prefs and server settings | original NotificationsSettingsActivity and controllers | Notifications / native subpages |
| Privacy / themes / data / accounts / sessions | Telegram | native global/account config and server state | original screens/controllers authoritative | native subpage links; never duplicate storage |
| Export/import/reset | exteraGram Other | validated `.extera` allowlist originally excludes IceGram/ICECORE | `PreferencesUtils`; old format/sections retained | Additional / compatible extended backup |

### Non-trivial relocation constraints

- Ghost changes must go through `GhostModeController`: pending receipts and presence require invalidation.
- History, exceptions and smart-media data are user scoped; never copy databases or migrate by account index.
- Ultra economy is transactional; never import its raw activation boolean without its restoration snapshot.
- Xray secrets, subscription URLs, health records, route identifiers and tokens must not enter generic backups/search.
- Telegram server-side settings stay on their original controllers/screens.
- Same-name stories/sponsored filters have different scope; preserve independent values and explain coverage.

### Inventory

`Tools/icegram/settings-audit.tsv` is the baseline table of declarations, defaults, UI/handler references and runtime consumers, generated by `audit-unified-settings.py`. It covers IceGram, every ICECORE option, all exteraGram delegates, Xray automation and native Telegram shared/account configuration. Original keys remain the compatibility contract. Navigation metadata never creates a replacement preference store.

## Implemented unified architecture

- `MainPreferencesActivity` is the canonical seven-category root. `IcegramFeaturesPreferencesActivity` remains a source-compatible alias, not a second menu. Both Telegram entry points now expose one IceGram row; Android application-preferences intents use that root.
- Privacy owns the original independent Ghost handlers, aggregate mode, exceptions, read-on-send, history and deleted snapshots. The old AyuGram activity is a compatibility subclass of canonical Ghost controls, with no separate store or top-level menu.
- Messages owns display, original chat-action/reaction/reply controls, translations, forwarding extensions and silent send. Interface owns appearance/navigation/themes, profile/archive options, gifts, classic preset and native Telegram filters. Notifications delegates server/account behavior to the original Telegram screen and keeps original vibration/delay handlers.
- Extensions reuses the real plugin engine, AI, information modules and feed. Additional retains existing import/export/reset, attribution, communities, licenses and statistics. No function is replaced by a placeholder switch.
- The original General screen is partitioned with stable item IDs and the same handlers; no copied implementations. Duplicate hide-phone and save-message switches are removed from the old IceGram page. exteraGram credits/community remain available but no longer duplicate category menus.
- The existing SettingsRegistry now uses canonical page keys/factories for parameterized subpages, account/language invalidation, cold indexing without inflating hidden fragments, visible-item filtering, direct open/highlight and legacy AyuGram search keywords. It still supplies Telegram global settings search and preserves existing setting-link aliases.
- A reusable native Android settings cell uses wrapping text and existing Telegram theme/font tokens, avoiding clipped fixed-height descriptions. Original theme/AMOLED settings and native switch behavior remain authoritative.

## ICECORE LAB

Seven native subpages: Performance, Memory, Network, Message, Cache, UI Experiments and Feature Flags. Performance reports RAM, Java/Native Heap, PSS and background state; the existing cache/performance monitor is reused. Memory uses real decoded-resource release and original cache/media settings. Network reuses original Telegram/MTProto/Xray checks and monitoring. Message diagnostics inspect the actual native queue and perform read-only metadata validation on the selected account storage queue. Cache diagnostics report explicitly scoped ImageLoader lookups, with native retention/temp-file management rather than unsafe deletion.

Five independent default-OFF flags in the existing `icecore` store: bounded visible-only heap samples, bounded sanitized route-event journal, native dispatch counters, measured memory-cache hit/miss counters and compact diagnostic panels. Each exposes category, description, state, restart requirement (none) and individual restore-default. Samples are memory-only, bounded to 30 where applicable, and reset independently. No outgoing-message replay, content logging, protocol change, new service, wake lock or alarm.

## Migration and backups

Navigation migration intentionally performs **zero preference renames or destructive rewrites**. All original values/defaults and user-ID scoped exception keys remain in their original stores. No duplicated preference namespace is created.

The existing validated/encrypted `.extera` format gains allowlisted `icegram` and `icecore` sections while retaining every old section. It excludes secrets, account-bound exception lists, runtime route/health data, local databases and transactional ultra-economy activation/snapshots. Import invalidates Ghost receipt tokens across activated accounts and reloads cached settings. ICECORE-only reset affects only the existing `icecore` store (including lab flags); global settings reset first restores ultra-economy snapshots via the original controller.

## Tests and known limitations

The original regression tests are retained. UI-location assertions are updated to assert the stronger unified-navigation contract rather than the deliberately removed three-fork menu. Runtime privacy, history, sponsor, queue, direct-network, license and safety assertions are not removed or relaxed.

- Added disk-backed separate-JVM configuration tests for cold restart, upgrade/legacy fallbacks, explicit false preservation, hot cache reload, dependency preservation, user/account isolation, search normalization, safe backup schema and core-only reset.
- Expanded ICECORE production-Java tests for independent flags, bounded diagnostics, secret rejection and independent restore-default. Added import receipt-token invalidation checks to the existing Ghost test.
- Added canonical route/resource/handler/duplicate-key inventory checks and Kotlin compiler PSI syntax checks. CI also runs the new suite before the full Android release build.
- Added `unified_settings.xml` to the actual build-time localized catalog generator (not just Android resource XML). EN/RU key/placeholder parity is checked.
- JVM tests use Android/transport doubles and do not claim physical-device validation. No emulator/live Telegram accounts are available here; visual theme rendering, actual push/background delivery, real Xray endpoints and live plugin execution require device verification. Existing runtime integration and protocol boundaries are preserved and tested where executable.
- Generic backups intentionally do not copy local message databases, account-scoped exceptions, Xray secrets or transactional economy snapshots. Their on-device state is untouched by the upgrade.

## Stage records — 2026-12-01

- Audit stage: `c15d569c` — original storage, handlers and relocation inventory (449 declarations).
- Implementation stage: canonical seven-category navigation, compatible entry aliases, settings search, five implemented Lab flags, scoped reset and safe backup/import. Production changes cover preferences activities/components/registry, PreferencesUtils, IntentsController, IcegramConfig/GhostModeController, ICECORE config/diagnostics/connectivity/messaging, ImageLoader, MessagesStorage, Telegram SettingsActivity/ProfileActivity, EN/RU resources and the build-time locale catalog.
- Verification stage: all existing local suites passed, including 20,418 cache-policy checks, 851,672 deleted-projection checks, 412 ICECORE assertions, 70 Ghost policy checks, 132 unified-settings assertions and 37 Kotlin syntax checks. Source validation passed 7,557 structural checks, 1,778 XML files and 641 EN/RU catalog keys. These are not Android device tests.

Each completed stage is committed on `codex/stageb2`. CI budget: at most 6 dispatches; only the requested arm64 workflow. No other branches are pushed; no force-push. Build IDs, exact revision, APK size and SHA-256 will be recorded after the workflow confirms success.

### Android CI attempt 1 — 46596348991

Source `593d169b011ca5e55e9afe537929ea48d721ecda`; implementation commit `50bf14ed`, tests commit `593d169b`. Xray native/parser/license tests and every source/policy suite passed. Android resources and native dependencies built, then Kotlin typechecking found an unavailable search icon name and an ambiguous overloaded dismiss listener. The search now uses the existing `outline_header_search` asset; import cleanup explicitly selects the Runnable listener. Added regression assertions for drawable existence and listener overload selection. No APK was produced by this failed attempt. Dispatches used: 1/6.


### Android CI attempt 2 — 46599760487 / workflow build 51

**SUCCESS.** Both xray-core and release jobs completed successfully. Full arm64 Android Kotlin/Java compilation, native C/C++, Python/plugin packaging, R8, actual APK validation, v2 signing verification, official Xray byte equality, parser/native tests and license checks passed. Every original source/policy test and the new unified-settings suite passed in the clean runner. Dispatches used: **2/6**; no additional build was dispatched for this delivery note.

- Built source revision (final executable-code SHA): `67962fa21048aed389784ee9eddbc5a12092e7e7`.
- APK application ID: `org.icegram.messenger`; ABI: `arm64-v8a`; 25 native libraries; Python SDK 3.11; embedded LSPlant/exteraHook verified in CI.
- APK delivery: `/data/data/com.termux/files/home/storage/shared/Download/IceGram-UNIFIED-arm64-46599760487.apk`.
- Exact size: **96970232 bytes** (**92.48 MiB**).
- SHA-256: `ac3ed03346c160a7cd57b31d20bd33f8d273e324acd2256f2bd95d752b0608ee`.
- Signing-certificate SHA-256 (CI verified): `6f0ed3a23ae8df7a651ef0ca3147c530a4a629fce89de2cf8a34343c11fde930`.
- Downloaded APK hash and size equal the CI verification report; local ZIP CRC, manifest/resources/DEX presence, native ELF architecture, Python/plugin payload and absence of private build inputs were checked again. Final copy used exclusive creation, was fsynced and rehashed; existing APKs were not overwritten.
- Corresponding-source metadata in the artifact points to the exact built source revision above. The delivery-log commit made afterwards changes documentation only; it is not represented as the APK's built revision.

#### Final functional scope and honest limitations

Canonical root: ICECORE / Privacy / Messages / Interface / Notifications / Extensions / Additional. ICECORE LAB contains Performance / Memory / Network / Message / Cache / UI Experiments / Feature Flags. Each of the five new flags has a real consumer, category, description, current state, default restoration and restart metadata; all default OFF and take effect without process restart. Existing cache/widget defaults remain unchanged.

All four original AyuGram controls use their original IcegramConfig/GhostModeController handlers and keys. All original settings stores, legacy values and account-user exception suffixes are retained. There is no destructive migration. Removed duplicates are the parallel fork-category menus/entry rows and duplicate hide-phone/save-message switches; distinct sponsored-content filters retain their separate semantics.

No emulator or physical-device session/live Telegram accounts were available. This is a successfully built and package-verified APK, not a claim of device-tested privacy, background push, actual endpoint failover, live plugin execution or visual theme QA. Multi-account isolation, cold-process persistence and upgrade compatibility were verified with production Java and explicit Android/transport doubles. Account-bound exceptions/local history are deliberately excluded from portable backups rather than copied across identities.

#### Completed stage commits

- `c15d569c4a3c9a62aa4ef52148f49233a7e08551 docs(settings): audit original keys, handlers and unified relocation map [skip ci]`
- `50bf14edee25c5df9737840a54366966033505a8 feat(settings): unify IceGram navigation and implement ICECORE Lab [skip ci]`
- `593d169b011ca5e55e9afe537929ea48d721ecda test(settings): cover persistence migration search and isolated lab flags [skip ci]`
- `67962fa21048aed389784ee9eddbc5a12092e7e7 fix(settings): use native search asset and explicit import dismissal callback [skip ci]`

#### Changed files (relative to initial HEAD)

- `.github/workflows/icegram-build.yml`
- `ICECORE_LAB_LOG.md`
- `TMessagesProj/src/main/java/com/exteragram/messenger/backup/PreferencesUtils.java`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/AyugramPreferencesActivity.kt`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/BasePreferencesActivity.kt`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/ExteraGramPreferencesActivity.kt`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/GeneralPreferencesActivity.kt`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/IcecoreLabPreferencesActivity.kt`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/IcecoreMonitorActivity.kt`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/IcecorePreferencesActivity.kt`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/IcegramCategoryPreferencesActivity.kt`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/IcegramFeaturesPreferencesActivity.kt`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/IcegramPrivacyPreferencesActivity.kt`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/IcegramSettingsSearchActivity.kt`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/MainPreferencesActivity.kt`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/OtherPreferencesActivity.kt`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/components/UnifiedSettingsCell.java`
- `TMessagesProj/src/main/java/com/exteragram/messenger/preferences/utils/SettingsRegistry.java`
- `TMessagesProj/src/main/java/com/exteragram/messenger/utils/IntentsController.kt`
- `TMessagesProj/src/main/java/org/icegram/messenger/GhostModeController.java`
- `TMessagesProj/src/main/java/org/icegram/messenger/IcegramConfig.java`
- `TMessagesProj/src/main/java/org/icegram/messenger/SettingsSearchMatcher.java`
- `TMessagesProj/src/main/java/org/icegram/messenger/UnifiedSettingsBackup.java`
- `TMessagesProj/src/main/java/org/icegram/messenger/icecore/IcecoreConfig.java`
- `TMessagesProj/src/main/java/org/icegram/messenger/icecore/IcecoreConnectivity.java`
- `TMessagesProj/src/main/java/org/icegram/messenger/icecore/IcecoreLabConfig.java`
- `TMessagesProj/src/main/java/org/icegram/messenger/icecore/IcecoreLabDiagnostics.java`
- `TMessagesProj/src/main/java/org/icegram/messenger/icecore/IcecoreMessaging.java`
- `TMessagesProj/src/main/java/org/telegram/messenger/ImageLoader.java`
- `TMessagesProj/src/main/java/org/telegram/messenger/MessagesStorage.java`
- `TMessagesProj/src/main/java/org/telegram/ui/ProfileActivity.java`
- `TMessagesProj/src/main/java/org/telegram/ui/SettingsActivity.java`
- `TMessagesProj/src/main/res/values-ru/unified_settings.xml`
- `TMessagesProj/src/main/res/values/unified_settings.xml`
- `Tools/icegram/audit-unified-settings.py`
- `Tools/icegram/check-source.py`
- `Tools/icegram/settings-audit.tsv`
- `Tools/icegram/test-ghost.py`
- `Tools/icegram/test-icecore.py`
- `Tools/icegram/test-localization.py`
- `Tools/icegram/test-sponsor.py`
- `Tools/icegram/test-ultra-economy.py`
- `Tools/icegram/test-unified-settings.py`
- `Tools/icegram/tests/IcecoreJvmTest.java`
- `Tools/icegram/tests/KotlinSettingsSyntaxTest.java`
- `Tools/icegram/tests/UnifiedSettingsJvmTest.java`
- `buildSrc/src/main/kotlin/org/telegram/plugin/TelegramBuildAppPlugin.kt`
