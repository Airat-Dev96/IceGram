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
| Hide story views | AyuGram | `icegram/icegram_hide_story_views`, same legacy fallback | `GhostModeController.setStoryViewsHidden`, story receipt generation tokens | Privacy / Ghost controls |
| Ghost aggregate | IceGram | legacy `ayugram_ghost_mode` plus four independent values | `GhostModeController.setEnabled`; does not touch history/silent send | Privacy |
| Ghost exceptions | IceGram | `ghost_excluded_dialogs_<clientUserId>`; secret chats excluded | original per-account exception checks | Privacy |
| Local message history (Ayu-inspired, not separate Ayu storage) | IceGram | `ayugram_message_history`; bounded native database; encrypted/ephemeral messages excluded | `MessagesStorage`, `MessageHistoryStore`, existing clear/prune handlers | Privacy / Local history |
| History exceptions | IceGram | `history_excluded_dialogs_<clientUserId>` | account storage clears excluded chat versions | Privacy |
| Deleted snapshots / in-chat projection | IceGram | `deleted_message_marking`, `deleted_message_projection`; projection depends on marking | native archive/projection hooks | Privacy |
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

## Implementation, validation and delivery

Pending staged implementation. Each completed stage receives a separate commit on `codex/stageb2`. CI budget: at most 6 dispatches, arm64 release only. Physical-device checks (live accounts/push/Xray endpoints/themes) will be distinguished from automated tests. No other branches are pushed; no force-push.
