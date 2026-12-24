# AGENTS.md — `frontend`

Guidance for AI agents working in the **`frontend`** app (Flutter 3.x scaffold). Not part of the Gradle build. See the root [AGENTS.md](../AGENTS.md) for monorepo-wide context.

## Stack & Status

- **Flutter / Dart:** SDK `>=3.3.4 <4.0.0`, Material 3 (`uses-material-design: true`).
- **Dependencies:** `flutter`, `cupertino_icons: ^1.0.6`. Dev: `flutter_test`, `flutter_lints: ^3.0.0` (configured via `analysis_options.yaml`).
- **Status:** initial scaffold — `lib/main.dart` only renders `AutomationApp` → `AutomationHome` with an `AppBar` (no backend API integration, routing, or state management yet).
- **Platforms present:** `android/`, `ios/`, `linux/`, `macos/`, `web/`, `windows/`.

## Key Files

- `pubspec.yaml` — package metadata (`name: frontend`, `publish_to: 'none'`, `version: 1.0.0+1`) and dependencies.
- `analysis_options.yaml` — activates `package:flutter_lints/flutter.yaml`.
- `lib/main.dart` — app entrypoint (`AutomationApp`, `AutomationHome`; still contains commented-out default counter template).
- `test/widget_test.dart` — widget test file.

## Commands

Run from `frontend/`:

```bash
flutter pub get
flutter analyze
flutter test
flutter run
flutter build web
```

## Gotchas

1. **Not built by Gradle** and commented out in root `docker-compose.yml` (along with the `nginx` proxy).
2. **`test/widget_test.dart`** has its entire default counter `testWidgets(...)` block commented out (so `main()` is currently empty). Add real widget tests targeting `AutomationApp` when implementing UI features.
3. **Avoid editing generated platform boilerplate** (`android/`, `ios/`, `linux/`, `macos/`, `web/`, `windows/`) unless the task specifically requires platform configuration.
