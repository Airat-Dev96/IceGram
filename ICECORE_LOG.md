# ICECORE — Intelligent Connectivity & Background Engine

## Baseline — 2026-12-01 (Asia/Yekaterinburg)

- Repository: Airat-Dev96/IceGram; work and push target exclusively `codex/stageb2`.
- Initial HEAD: `11be11330549a06d7c9caf48c55566335853790a`.
- Completed STAGE B2 release handoff preserved in checkpoint `1aee6c8f`; its implementation and local-history/ghost-mode protections remain intact.
- Original uncommitted `NIGHT_LOG_5.md` and `XRAY_LOG.md` are excluded from every commit. Baseline copies and hashes retained under ignored `build/icecore/baseline/`.
- Broken media submodule metadata is pre-existing; use `--ignore-submodules=all`, without modifying it.
- Attached plugins inspected from `/storage/emulated/0/Download/icegram`. No plugin DEX will be loaded. Forward-date/counter are independent implementations against Telegram fields, without copying unlicensed plugin code. LiteGram declares MIT; native integration must retain the upstream notice.
- Existing Xray is an in-app SOCKS transport, with isolated probe service, native Telegram checks, subscription parsing, bounded automation and Android VPN detection. Reuse it rather than adding a second VPNService.
- Device/ADB validation is not assumed. New CI dispatch budget: 6; used: 0.

## Implementation

Implementation and test results are appended at each completed stage. All new options default OFF and are stored separately from Telegram, existing IceGram and Xray settings.

### Engine, messaging and background — `100d2d2d`

- Event-driven foreground/background/idle/returning/low-memory/heavy-load states. Gate optional history/artwork preloading before enqueue; clear image caches only on Android memory pressure while not visible.
- Eight-request batches on the existing Telegram stage queue; FIFO lanes for outgoing text/media/forward requests per account/peer and a conservative encrypted-send lane. No sender protocol, replay or random_id changes. Already running tasks are not preempted.
- Native push/FCM, account token registration, notification channels and synchronization are preserved, not replaced. Device delivery remains a manual test.

### Connectivity and proxy intelligence — `6de39a3f`

- Observe all account connection states; keep a working global route if any active account is connected. Sustained failure delay 12 s, cooldown 60 s, maximum three recovery attempts until connection/settings reset; manual route choices cancel recovery.
- Reuse isolated Xray SOCKS probing with native Telegram handshakes, then user MTProto fallback, one bounded proxy round at a time (eight candidates, shared native-check budget). Store real availability, duration, check time and recent success/failure evidence; Unknown is not a successful result.
- ICECORE and the earlier Xray ladder have one switching owner, avoiding competing route automation. External VPN is never disabled; enabling in-app automatic Xray permits SOCKS over the existing system route rather than starting another VPNService.
- Direct subscription opt-in passes explicitly through IPC. Every HTTPS request and redirect uses the selected validated non-VPN Network.openConnection (network-bound DNS and sockets). No process-wide routing, TLS exceptions, unknown APIs, lockdown override or silent fallback. Snapshot distinguishes direct/system/not_updated and reports unavailable-or-lockdown failure.
- Preserve existing subscription URL validation, bounded download/parser/native config validation and replacement-on-success behavior.

### Integration hardening and native UI — 2026-12-01

- Fixed automatic-route cancellation: Xray state broadcasts are no longer mistaken for manual choices, activation checks its generation before applying, and a user action during asynchronous activation remains authoritative. Probe account is explicit; health results persist under SHA-256 identifiers without URLs/credentials.
- UI options no longer rearm connection recovery. Recovery timers respect remaining cooldown, stop after the attempt budget, and do not permanently suppress heavy-chat loading after a memory event.
- Native forwarding date uses original fwd_from.date and localized seconds without changing TL data/source navigation. Existing native forwards layout is reused with a separate ICECORE opt-in, real server counter and existing views/albums update path.
- LiteGram-inspired independent filters are attached to native settings/profile/message/menu/stories/emoji/reaction/editor/drawer code. No Python or binary DEX integration. MIT notice retained in assets/icecore/LiteGram-MIT.txt; other plugins are behavior references only.
- Default OFF retained for every option. Menu visibility keeps the caller-requested state for reversible filtering; hidden rows are not allocated. Native emoji/sticker lists are copied before filtering to avoid server/cache mutation.
- ICECORE/Interface category pages, isolated reset and visible-only two-second diagnostics implemented. Android generated localization now includes icecore.xml in both English and Russian.
- Existing archive/projection/ghost/history/ultra-economy/gifts/statistics/sponsor/cache regression scripts passed during the first local pass. Localization exposed a missing generated-catalog input; fixed at its build-plugin source and expanded the existing test rather than weakening it.
- CI dispatches so far: 0/6. No device claims.

### Native settings and diagnostics

- Main ICECORE page, six native interface categories and 72 independent default-OFF options, each with EN/RU title and explanation. Direct subscription update has a separate IP-disclosure confirmation. Reset only clears ICECORE preferences/health, never existing Telegram or IceGram settings/routes/history.
- Monitor is visible-only, 2-second refresh; RAM/PSS/Java/native heaps, cancellable cache summary, all-account native connection states, honest route labels, Xray opaque ID, hidden MTProto credentials, last observed connection time, native in-memory outgoing count, stage backlog and persistent proxy health/time results.
- Complete option list, architecture, limitations, plugin provenance and the unperformed Galaxy S25 Ultra checklist are in ICECORE_GUIDE.md. Existing panels may need reopening; no claim of automated screenshot/device coverage.

### Executable tests and release candidate

- New test-icecore.py compiles production ICECORE Java against deterministic Android/transport doubles: 374 passing assertions, plus all 72 options/EN/RU/consumer and safety/license/push boundaries. Covers actual dispatch priority/FIFO/exactly-once dequeue, token/GUID/account cancellation, persistence/reset, background states, current-working/Updating route retention, native Xray recovery, MTProto fallback/failure budget, cooldown, manual async override, multiple accounts, timeout/parallelism, proxy health/privacy, direct availability/OS-denied fixtures, original forward time/rebind and local card/sticker filters.
- Native request cancellation/GUID/account-cleanup now also cancel waiting ICECORE dispatches. All default-OFF sends still use the original stageQueue posting path. Connected+Updating is treated as a working transport; UI_HIDDEN alone is not memory pressure.
- Full local regression pass: deleted archive/projection, ghost, history, ultra-economy, gifts/details/native sheets, statistics, sponsor, cache, localization, check-source, APK-policy, Xray JVM and ICECORE. Structural checker: 7616 checks / 1776 XML. EN/RU locale checks: 546 keys / 85 feature sources. Xray: 42 Java + 185 automation assertions. APK-policy: 11 tests; image-cache policy: 20418 checks. Logs retained under ignored build/icecore/.
- CI workflow adds the new executable test without removing existing checks. Signing configuration/secrets/keys untouched. NIGHT_LOG_5.md and XRAY_LOG.md still byte-identical to their preserved baseline and excluded from commits.
- Android compilation, R8, packaged arm64 verification and release-artifact extraction are next. No on-device or live Telegram/VPN/FCM verification has been claimed. CI dispatch count before first release attempt: 0/6.

### CI attempt 1 — 46516642053

- Source SHA 88579c01f36f0d1297faf624b8e1e82f2906484b. Official native Xray/parser/config/license job passed; all existing release source/policy checks passed.
- New ICECORE test exposed a cold-cache fixture dependency mismatch before Android compilation: it downloaded org.json 20240303 but checked the already-pinned 20250517 digest. Local warm-cache execution had the expected 20250517 bytes. This is a test-harness defect, not Maven 429.
- Fixed root cause: use the repository-vendored, digest-verified json-20250517.jar exactly as the existing Xray JVM test does. No network download, hash weakening or assertion removal. Re-run local production-class tests before dispatch 2. CI used: 1/6.

### Route episode hardening during CI attempt 2

- Run 46517671132 (source f7583e8fb495e97e284566fa96aa0da71cc73d40) passed native Xray and release source/policy checks, including clean-cache ICECORE tests, and reached the Android build.
- Additional deterministic regression identified and fixed a race: a Connected event must invalidate an outstanding automatic activation even if another short disconnection occurs before its callback. Connection callbacks now let the observer cancel the generation before clearing busy.
- Cooldown now starts after a long probe/route-selection completes, not only when it began. An actually unsuccessful selected Xray profile/MTProto proxy is not repeatedly selected within the same recovery episode; exhausted tested Xray choices reach MTProto reserve. A working account still terminates the episode and preserves its route.
- Production-class JVM assertions increased to 378, all PASS; these are transport/Android doubles, not live Telegram tests. A new final-SHA build will be required after this commit. Dispatches already used: 2/6.
