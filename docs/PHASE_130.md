# Phase 130 — signed release candidate validation

Date: 2026-11-30.
Validated source commit: e58e5e35a4986ba793db68da1b2069324c293285, branch engine/native-studio-v3.
Version: 3.0.0 (versionCode 3), application ID com.vexo.studio, minSdk 24, targetSdk 35.

## Verified CI evidence
- Android CI #334: https://github.com/jhaa2k/Vexo-Audio-Visualization/actions/runs/46358835547 — success; unit tests, debug lint, debug APK, instrumentation APK.
- Device smoke #61: https://github.com/jhaa2k/Vexo-Audio-Visualization/actions/runs/46358828925 — API 30 and 35 jobs succeeded. Instrumentation suite covers catalog rendering, shaders, MP4 export, archive roundtrip, project recovery, activity navigation and playback. Capability-dependent tests may be skipped on unsupported encoders; passing smoke tests are not proof of every resolution/FPS combination.
- Release packaging #106: https://github.com/jhaa2k/Vexo-Audio-Visualization/actions/runs/46358828901 — success; signed APK/AAB, release lint, package signature verification, SHA-256 checksums. APK signature scheme v2 verified; AAB jarsigner verification succeeded.
- Previous device smoke #59 failed on three MP4 tests using unsupported file URI destinations. Phase 129 changed tests to writable content URIs without weakening the production export policy. Subsequent emulator runs succeeded.

## Candidate artifacts
- Signed candidate ZIP: https://github.com/jhaa2k/Vexo-Audio-Visualization/actions/runs/46358828901/artifacts/15349272426
- Debug APK ZIP: https://github.com/jhaa2k/Vexo-Audio-Visualization/actions/runs/46358835547/artifacts/15349991356
Artifacts are access-controlled and expire according to GitHub retention. No public release, tag, Play upload, or version change was performed.

## Release decision
All 130 planned development phases have been addressed. This is a signed **release candidate**, not a claim of production readiness or exact Avee parity. See RELEASE_READINESS.md for the remaining physical-device, visual comparison and distribution gates.

Still required: representative physical Android devices including low RAM and API 24–28; 1080p/2K/4K and 50/60 FPS capability-specific exports and long-running audio synchronization; lifecycle and revoked SAF permissions; original Avee reference-render comparison; memory/battery/FPS benchmarks; privacy and asset licensing review. A smoke test on an emulator cannot certify these items.

Keep the existing signing identity and application ID. Do not replace the production key. R8 remains disabled pending separate release regression testing.
