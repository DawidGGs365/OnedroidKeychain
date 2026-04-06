# Contributing

Thanks for your interest in contributing to Onedroid Keychain.

---

## Getting started

1. Fork the repository and clone your fork.
2. Open the project in Android Studio Meerkat (2024.3) or newer.
3. Run on a device or emulator with API 28+.

No special environment variables or API keys are required. The project builds with a standard Android SDK installation.

---

## Code style

- **Kotlin** for all source files. No Java.
- **Jetpack Compose** for all UI. No XML layouts (except `autofill_item.xml` which is required by the autofill API).
- **Coroutines + Flow** for async work. No RxJava, no callbacks except where an Android API requires them.
- Format with the default IntelliJ/Android Studio Kotlin formatter (4-space indentation).
- All code and comments in **English**. UI strings go in `res/values/strings.xml` and translated copies.

---

## Project conventions

### Dependencies

Add dependencies to `gradle/libs.versions.toml`. Do not hardcode versions in `build.gradle.kts`:

```toml
# libs.versions.toml
[versions]
someLib = "1.2.3"

[libraries]
some-lib = { group = "com.example", name = "some-lib", version.ref = "someLib" }
```

```kotlin
// app/build.gradle.kts
implementation(libs.some.lib)
```

### Strings

All user-visible text must go through string resources. Do not hardcode strings in Compose code.

### Security-sensitive changes

Changes to `CryptoManager`, `InstallIdManager`, `VaultDatabase`, or any of the `passkeys/` classes must include a description of the security implications in the PR description. If you are unsure, open an issue first.

---

## Adding a translation

1. Create `app/src/main/res/values-<lang>/strings.xml` (e.g. `values-ko` for Korean).
2. Copy the contents of `res/values/strings.xml`.
3. Translate all string values. Do not translate string names (keys) or format specifiers (`%1$s`, `%1$d`).
4. Open a PR with only the new strings file — no other changes.

Currently supported locales: `de`, `es`, `fr`, `it`, `ja`, `pl`, `pt`, `ru`, `uk`, `zh-rCN`.

---

## Submitting a pull request

- One logical change per PR.
- Reference the relevant issue if one exists.
- The PR description should explain *what* changed and *why*, not just *how*.
- PRs that add UI features should include a short description of the user-facing change.

---

## Reporting a security issue

Do **not** open a public GitHub issue for security vulnerabilities. Send a description of the issue directly to the maintainer via email or a private GitHub message. Include steps to reproduce and the potential impact.
