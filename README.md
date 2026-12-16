# KaiAutoFade

Android app for Midas M32 live-sound workflows: RTA/GEQ/PEQ, feedback assistance, timed fade/show automation, and offline music playback.

## Start here when continuing development

1. Read [docs/PROJECT_CONTEXT.md](docs/PROJECT_CONTEXT.md) before changing code.
2. Treat the current `main` branch as the source of truth.
3. Preserve all existing working behavior. Make additive, narrowly scoped changes; do not remove, replace, simplify, or redesign existing features unless the user explicitly approves.
4. Build the APK with the existing GitHub Actions workflow. Do not change applicationId/package name or signing-key continuity.
5. Separate CI build success from real M32/device validation. Record both independently.

## Project notes

The project history, feature inventory, safety constraints, current baseline, known validation gaps, and handoff checklist are maintained in [docs/PROJECT_CONTEXT.md](docs/PROJECT_CONTEXT.md).

## Current baseline

- Default branch: `main`
- Latest recorded commit: `53634e771748ca686a52d43c389a5aab1861ac51`
- Latest referenced Actions run: [#46678661974](https://github.com/wichan5989/KaiAutoFade/actions/runs/46678661974) — build job succeeded.
- Android namespace/applicationId: `com.kaisoundgood.autofade`
- Version name in Gradle: `1.3.1`
