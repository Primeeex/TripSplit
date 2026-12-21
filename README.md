# SettleWay

Native Android group bill-splitter and multi-currency travel expense app built with Kotlin, Jetpack Compose, Material 3, and Firebase.

Log shared costs across currencies, split bills unequally down to the exact cent, and view a simplified settle-up plan with shareable plain-text summaries.

**Package:** `me.preonic.tripsplit` · **Version:** `3.0` · **Min SDK:** 24 · **Target SDK:** 37

## Features

- **Multi-currency expenses:** Log costs in 16 popular travel currencies (`USD`, `EUR`, `GBP`, `JPY`, `CAD`, `AUD`, `CHF`, `MXN`, `THB`, `KRW`, `INR`, `BRL`, `SGD`, `NZD`, `SEK`, `IRT`) with live exchange rates from the keyless [Frankfurter API](https://www.frankfurter.app/), offline fallback rates (including Iranian Toman), and per-expense locked FX rates converted to the trip's base currency.
- **Flexible unequal splits:**
  - **Equal** — toggle which travelers joined each bill.
  - **Exact** — assign exact amounts per person with live remaining-balance validation.
  - **Percent** — allocate percentages totaling 100%.
  - **Shares** — weight costs by integer ratios (e.g., couple = 2x, solo = 1x).
  - Uses deterministic **largest-remainder rounding** so individual shares always sum to the exact total.
- **Clean settle-up summary:** Per-traveler net balance bars, greedy minimum-transfer debt simplification, one-tap payment recording (with multi-currency support), and shareable plain-text summaries via the Android share sheet.
- **Trip & group management:** Multiple trips with custom cover art, companion management with reference guards, search & category filters, and safe Google Sign-In/Sign-Out.
- **Adaptive Material 3 UI:** Warm editorial theme (light & dark), bundled Google Fonts (`Plus Jakarta Sans`, `Inter`, `JetBrains Mono`), edge-to-edge layout, and responsive `NavigationBar` / `NavigationRail` switching at `600dp`.

## Tech Stack

- **UI:** Kotlin, Jetpack Compose, Material 3, Navigation Compose
- **Architecture:** MVVM (`ViewModel`, `StateFlow`, `collectAsStateWithLifecycle`)
- **Backend & Auth:** Firebase Authentication (Google Sign-In via Jetpack Credential Manager) & Cloud Firestore (named database)
- **Networking:** OkHttp (live FX rates from `api.frankfurter.app`)
- **Testing:** JUnit 4, Robolectric, `@firebase/rules-unit-testing` (Firestore security rules)

## Project Structure

```text
app/src/main/java/me/preonic/tripsplit/
├── MainActivity.kt                  # Edge-to-edge entry, auth gate, adaptive nav shell
├── data/
│   ├── Models.kt                    # Firestore models, enums, CurrencyCatalog
│   ├── SettleWayEngine.kt           # FX conversion, unequal splits, balances, min-transfers
│   ├── SettleWayRepository.kt       # Authenticated Firestore CRUD & real-time snapshots
│   ├── FxRateService.kt             # Frankfurter API client with caching & offline fallback
│   └── FirestoreErrorHandler.kt     # Structured Firestore error logging
└── ui/
    ├── AuthScreen.kt                # Credential Manager Google Sign-In screen
    ├── SettleWayViewModel.kt        # State management & two-tier Flow error handling
    ├── components/CommonComponents.kt
    ├── screens/
    │   ├── LedgerScreen.kt          # Trip hero card, filters, date-grouped expense feed
    │   ├── ExpenseEditorSheet.kt    # Multi-currency & unequal split studio
    │   ├── SettleUpScreen.kt        # Balance bars, transfer plan, settlement history
    │   ├── GroupScreen.kt           # Travelers, FX preview, trip settings, account
    │   └── TripsSheet.kt            # Trip switcher & creation flow
    └── theme/                       # Material 3 colors, shapes, bundled typography
firestore.rules                      # Zero-trust per-user Firestore security rules
firestore.test.js                    # Local emulator security rules test suite
firebase-blueprint.json              # Firestore schema documentation
```

## Getting Started

### Prerequisites

- Android Studio (with JDK 21)
- A Firebase project with **Cloud Firestore** (named database) and **Authentication → Google** enabled

### Local Setup

1. **Clone the repository:**
   ```bash
   git clone <your-repo-url>
   cd settleway
   ```

2. **Configure Firebase:**
   - Register an Android app in the Firebase Console with package name `me.preonic.tripsplit` and add your debug keystore SHA-1 / SHA-256 fingerprints.
   - Download `google-services.json` and place it at `app/google-services.json` (see `app/google-services.json.example`).
   - Copy `app/firebase_applet_config.xml.example` to `app/src/main/res/values/firebase_applet_config.xml` and set `firestore_database_id` to your Firestore database ID.
   - Deploy `firestore.rules` to that database:
     ```bash
     firebase deploy --only firestore:rules
     ```

3. **Environment variables (optional):**
   - Copy `.env.example` to `.env` if you add any Secrets Gradle Plugin properties later. No API key is required for core expense tracking or live FX rates.

4. **Build & run:**
   Open the project in Android Studio and run the `app` configuration, or build from the command line:
   ```bash
   ./gradlew :app:assembleDebug
   ```

> **Note:** Both `app/google-services.json` and `app/src/main/res/values/firebase_applet_config.xml` are listed in `.gitignore` so personal Firebase project configurations aren't accidentally committed.

## Running Tests

- **JVM unit tests** (split math, rounding, FX conversion, balance conservation, minimum transfers):
  ```bash
  ./gradlew :app:testDebugUnitTest
  ```
- **Firestore security rules tests** (requires Node.js, Firebase CLI, and `@firebase/rules-unit-testing`):
  ```bash
  firebase emulators:start --only firestore --project demo-no-project
  FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
  ```

## Automated GitHub Releases

Every push to `main` (excluding docs/templates) or manual run of the **Build & Release APK** workflow automatically runs unit tests, creates the next semantic `vX.Y.Z` tag (using [Conventional Commits](https://www.conventionalcommits.org/) — `feat:` bumps minor, `BREAKING CHANGE` bumps major, otherwise patch), builds the APK, and publishes a GitHub Release with the APK and its `.sha256` checksum.

To publish **signed release APKs** wired to your Firebase project, add these secrets under **Settings → Secrets and variables → Actions**:

| Secret | Description |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | Base64-encoded contents of your release `.jks` keystore (`alias: upload`) |
| `STORE_PASSWORD` | Release keystore store password |
| `KEY_PASSWORD` | Release keystore key password |
| `GOOGLE_SERVICES_JSON` | Full JSON contents of your `app/google-services.json` |
| `FIRESTORE_DATABASE_ID` | Your Firestore named database ID |

If the signing secrets aren't set yet, the workflow falls back to building a debug APK marked as a prerelease so pushes still verify and package cleanly.

## Contributing

Contributions are welcome! Please read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request.

## Security

To report a security vulnerability or review secret-handling practices, see [SECURITY.md](SECURITY.md).

## License

This project is licensed under the [MIT License](LICENSE).
