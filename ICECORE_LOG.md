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
