# Security Policy

## Reporting a Vulnerability

If you discover a security issue in SettleWay—especially anything affecting authentication, Firestore security rules, or data isolation—please **do not** open a public issue with exploit details.

Instead, report it privately using GitHub Security Advisories (**Security → Report a vulnerability**) on this repository with:

1. A concise description of the issue and its potential impact.
2. Steps to reproduce (or a failing test case against `firestore.rules`).
3. Suggested remediation, if you have one.

## Self-Hosting & Configuration Safety

- Always supply your own Firebase project configuration (`app/google-services.json` and `app/src/main/res/values/firebase_applet_config.xml`) and keep them out of version control.
- Deploy `firestore.rules` before allowing real users to sign in; every collection is scoped to `request.auth.uid`.
- Keep signing keystores (`*.jks`, `*.keystore`) and passwords strictly in local environments or CI secrets.
- Google Sign-In uses Jetpack Credential Manager with `GetSignInWithGoogleOption`; never add anonymous or unauthenticated bypasses to production builds.
