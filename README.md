# Don't Trust the Screenshot: Android project (Chapter Four build)

An offline-first verifier for transfer confirmations and credit alerts. Research prototype; it cannot confirm
that money has arrived and it never says a payment is safe.

## Layout
- `engine/`  Pure Kotlin rule and template engine (no Android code). Has the unit tests.
  - `VerifierEngine.kt`  the four families of checks and the decision rule (Chapter Three, Section 3.6)
  - `Normaliser.kt`, `DateTimeParser.kt`  tolerant reading of amounts, names, dates and look-alike characters
  - `RuleParser.kt`, `RuleSet.kt`  reads the plain-text rule files
- `app/`  The Android application (Kotlin, Jetpack Compose, ML Kit text recognition bundled in the app)
  - `MainActivity.kt`  receives shared pictures and text
  - `MlKitOcr.kt`  the only class that touches ML Kit (replaceable)
  - `VerifyViewModel.kt`  runs recognition, then the engine, and times both
  - `Screens.kt`, `Wording.kt`  the screens and the wording of the three results (Table 3.7)
  - `src/main/assets/rules/providers.rules`  the rule file (PalmPay and Moniepoint on, draft rules; OPay and Kuda off until their rules are written)
  - `src/debug/assets/rules/demo.rules`  invented "ExamplePay" provider, debug builds only

## Rules
Rules live in `*.rules` files, not in the code. A provider is used only when `enabled = true`.
Write rules from the development partition only, never from the locked test partition.
Every rule file carries a version and a date that the application shows with each result.

## Privacy
- No INTERNET permission (removed explicitly in the manifest, so libraries cannot add it back).
- Share-in only: no storage, contacts or message permissions.
- Nothing is saved. The picture and text stay in memory, and nothing is written to any log.

## Decision parameters
`Parameters` in `engine/.../Models.kt` holds the confidence cutoff, soft-failure limit, minimum number of
checks and similar settings. The values are starting points to be fixed on the development partition and then frozen.
