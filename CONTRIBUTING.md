# Contributing to SettleWay

Thank you for helping improve SettleWay! Here are a few quick guidelines to keep contributions smooth and consistent.

## Development Workflow

1. Fork the repository and create a feature branch from `main` (e.g. `feat/csv-export` or `fix/jpy-rounding`).
2. Keep changes focused and modular—avoid unrelated refactors in the same pull request.
3. Follow existing Kotlin / Jetpack Compose / Material 3 conventions:
   - Use `MaterialTheme.colorScheme` tokens rather than hardcoded hex colors inside Composables.
   - Maintain a minimum `48dp` touch target and meaningful `contentDescription` on interactive controls.
   - Keep financial calculations exact using scaled integer minor units in `SettleWayEngine`.
   - Use `Result<T>` and `handleFirestoreError` for repository mutations.

## Never Commit Secrets or Local Configs

Do **not** commit:
- `app/google-services.json`
- `app/src/main/res/values/firebase_applet_config.xml`
- `.env` or `local.properties`
- Signing keystores (`*.jks`, `*.keystore`, `*.base64`)

If you change Firestore data structures or security rules, update `firebase-blueprint.json`, `firestore.rules`, and `firestore.test.js` together so documentation, enforcement, and tests stay in sync.

## Before Opening a Pull Request

Run unit tests and make sure the debug build compiles cleanly:

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

If you modified `firestore.rules`, also run the emulator tests:

```bash
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```

## Issues & Feature Requests

Use the templates under `.github/ISSUE_TEMPLATE/` so bugs include reproduction steps and feature requests describe the user flow clearly.
