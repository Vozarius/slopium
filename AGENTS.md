# Project instructions

## Slopium handoff

- Start with [docs/HANDOFF.ru.md](docs/HANDOFF.ru.md) for the architecture, measured results, open risks and reproduction commands. Recheck the code and `git status --short` before editing: the handoff is a dated audit, not a substitute for the current tree. Preserve existing user changes.
- This repository is a **client-side Minecraft 1.21.1 / NeoForge 21.1.242 / Sodium 0.8.13 mod**.
- Do not alter the user's Minecraft profiles, installed mods, configuration or worlds. Run game tests only in isolated, checked `run/smoke-*` profiles. Do not remove prior test worlds, logs or other artifacts just to obtain a clean run. `prepareSmokeMods` copies files but does not remove stale JARs, so verify the actual contents before using a profile.
- Do not change server simulation, networking or chunk loading. Client-tick throttling exists and has client-side compatibility and visual consequences; do not describe it as a purely visual change.
- Terrain NV is an experimental **source port**, not an Nvidium JAR dependency. Its automatic Sodium fallback includes Veil/Sable and other unsupported modes; `/slopium status` reports the active path. Do not remove Create/Flywheel, particles or block-entity features just because terrain is ported. Do not add parallel checks for identical visibility work without evidence.
- Follow the notices for Nvidium, FrameGen and AMD FidelityFX: see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), [licenses/FrameGen-NOTICE.md](licenses/FrameGen-NOTICE.md), and [native/README.md](native/README.md). Preserve source, license and attribution obligations when modifying or distributing code.
- Do not infer in-game correctness or an FPS gain from compilation, unit tests, counters or generated FPS. Use controlled scene-specific A/B tests and separate real FPS, presented FPS, GPU time and input latency. Current A/B numbers are historical; 60 FPS in the user's factory and 400 FPS outside it remain unverified.
- On Windows use Java 21, PowerShell 7, CMake, Visual Studio C++ tools and the pinned FidelityFX files. `gradlew.bat test --rerun --offline` executes tests only if Gradle and the native SDK are already cached. `gradlew clean` deletes `build/fsr-sdk` and test evidence; avoid it unless necessary and ensure dependencies can be restored. Details: [native/README.md](native/README.md).
- Before trusting the analyzer or GPU fallback, read the open code-path risks in the handoff and test the actual backend and settings of each trial. Existing smoke tests and screenshots do not prove every frame or modded material is correct.

## Release and settings checks

- Preserve frame generation, including Simple, FSR, the parallel presenter and their settings. Check the page and actual compatibility gates before every release. Explain an unavailable mode in the UI. Benchmark real FPS with generation off.
- Bump the mod version for every beta. Verify both JAR names, NeoForge metadata and the version displayed by Sodium in Russian and English against the same version source.
- Every user-facing feature must be configurable in Slopium's settings. Keep controls tied to functioning code, with clear dependencies and no redundant profiles, obsolete switches or conflicting options. Keep only features with demonstrated utility. Retain performance changes only after controlled measurements and visual checks.
