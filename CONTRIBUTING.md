# Contributing to Cyclauncher

Thank you for your interest in contributing to **Cyclauncher**! We welcome bug fixes, performance optimizations, feature additions, and documentation improvements.

This guide provides an overview of the project setup, architectural conventions, and the workflow for submitting pull requests.

> [!NOTE]
> **v1.3.0 Latest Release**: Cyclauncher is now at **v1.3.0 / Build 31**. Contributions focusing on **bug fixes, crash resolutions, stability, performance polish, accessibility, and translations** remain actively encouraged and prioritized.

---

## 🛠️ Prerequisites & Setup

1. **JDK 17 or higher** (JDK 17/21 or Android Studio JBR).
2. **Android Studio (Meerkat/Ladybug or newer)** or **VS Code**.
3. **Android SDK 36** with Build Tools installed (minimum SDK: 24 / Android 7.0).

### Build & Run locally

```bash
# Clone the repository
git clone https://github.com/msbluesnow/Cyclauncher.git
cd Cyclauncher

# Linux / macOS
chmod +x gradlew
./gradlew assembleDebug

# Windows (Command Prompt / PowerShell)
.\gradlew.bat assembleDebug
```

> **Tip:** Testing on a **physical device** is strongly encouraged. Launcher features like system gesture navigation (swipe-up to home), recent app transitions, and direct boot handling can behave differently on emulators.

---

## 📂 Project Architecture

Cyclauncher is built using **Kotlin 2.4.20**, **Jetpack Compose** (Material 3), and **MVVM architecture** with Kotlin Coroutines and `StateFlow`.

```
app/src/main/java/dev/msbs/cyclauncher/
├── MainActivity.kt                # Activity entry point, pager states, BackHandler logic, edge-to-edge
├── PinShortcutActivity.kt         # Themed CONFIRM_PIN_SHORTCUT pin confirmation flow
├── LauncherViewModel.kt           # Core ViewModel handling StateFlows, app filtering, theme state
├── CyclauncherApp.kt              # Application class with Coil 3 ImageLoader setup & memory management
│
├── coil/                          # Custom Coil 3 asynchronous app & shortcut icon fetchers
│   ├── AppIconFetcher.kt
│   └── ShortcutIconFetcher.kt
│
├── data/                          # Data layer & persistence
│   └── AppActionsManager.kt       # Favorites, history, tags, shortcuts, custom labels & character maps
│
├── icons/                         # Third-party icon pack parsing, shaping & reboot-safe state policy
│   ├── IconPackManager.kt
│   ├── IconPackStatePolicy.kt
│   └── IconShape.kt
│
├── model/                         # Core data models
│   ├── AppInfo.kt                 # Application metadata (packageName, activityName, label, searchChar)
│   ├── FavoriteItem.kt            # Polymorphic favorite entries (App, Shortcut, TagFolder)
│   ├── ShortcutModels.kt          # Collision-proof ShortcutKey, records & JSON codec
│   └── Tag.kt                     # Custom tag model (id, name, color)
│
├── shortcuts/                     # Contextual & pinned app shortcut OS reconciliation
│   └── ShortcutHelper.kt
│
├── seasonal/                      # Isolated temporary holiday mini-game & shimmering snowflake UI
│   ├── SeasonalSnowflakeIcon.kt
│   ├── SeasonalWinterPrefs.kt
│   ├── WinterFlameGameEngine.kt
│   └── WinterFlameGameOverlay.kt
│
├── widget/                        # Android widget host & lifecycle
│   └── LauncherAppWidgetHost.kt   # AppWidgetHost subclass with error handling and lifecycle binding
│
├── ui/                            # User Interface
│   ├── components/
│   │   ├── AppActionMenu.kt             # Context menu (Standard & Compact layouts, shortcuts, uninstall)
│   │   ├── AppUiComponents.kt           # Shared UI elements (AppIconPainter, AppListItemWithIcon)
│   │   ├── ContributorsDialog.kt        # In-app contributors showcase modal
│   │   ├── CustomWidgetPickerSheet.kt   # Bottom sheet widget picker with search, accordions, and live previews
│   │   ├── KeepAndroidOpenBanner.kt     # Keep Android Open information banner & FreeDroidWarn integration
│   │   ├── RectangularAlphabetWheel.kt  # Custom Canvas-rendered wheel with deceleration physics
│   │   ├── SideAlphabetSearchLayout.kt  # Side index strip for rapid thumb-scrubbing app retrieval
│   │   ├── TagComponents.kt             # Components for tag folders, chips, and selection dialogs
│   │   └── TutorialOverlay.kt           # Interactive onboarding tutorial overlay demonstrating gestures
│   ├── screens/
│   │   ├── MainMenuScreen.kt            # Main screen (Favorites drag & drop, History with adaptive shadows)
│   │   ├── HighlightScreen.kt           # Highlights panel: daily installs/updates overview and widget section
│   │   ├── SearchScreen.kt              # Letter-filtered app list view
│   │   ├── TextSearchInterface.kt       # Keyboard search interface
│   │   ├── SettingsScreen.kt            # Accent colors, animation controls, hand orientation, default launcher
│   │   ├── CharacterMappingScreen.kt    # Custom character, emoji, and foreign alphabet mapping rules
│   │   └── AutoTagsScreen.kt            # AI-assisted tagging import/export workflow
│   └── theme/
│       ├── AccentColor.kt               # Echo Icon Theme palette, dynamic Material You & custom color engine
│       ├── PopupTheme.kt                # Proximity-aware popup menus, dialog styling & adaptive shadows
│       └── PrimaryTextColor.kt          # White/Black text modes with adaptive drop-shadow calculation
│
└── utils/                         # Utilities
    └── StorageUtils.kt            # Direct Boot & safe device-protected storage context helper
```

---

## 💡 Development Guidelines

### Code Style & Standards
- Write clean, idiomatic **Kotlin**.
- Use **Jetpack Compose** for all UI components — avoid XML layouts.
- Follow **MVVM**: UI state belongs in `LauncherViewModel.kt`, persistent data logic in `AppActionsManager.kt`.
- Document public classes and non-trivial functions using **KDoc** comments.

### Key Performance & Architectural Principles
1. **Asynchronous Icon Fetching:** Never load bitmaps directly inside ViewModels or synchronous lists. App icons are fetched on demand by Coil via `AppIconFetcher.kt`, keeping RAM overhead low.
2. **Polymorphic Favorites Architecture:** Both applications and tag folders can be pinned and reordered in favorites via the `FavoriteItem` sealed hierarchy.
3. **Character & Alphabet Mapping Engine:** Custom symbol, foreign alphabet, and emoji categorization must route through `AppActionsManager` mapping utilities to preserve search index consistency.
4. **Gesture & SystemUI Compatibility:** Do not re-introduce `windowIsTranslucent` or `FLAG_LAYOUT_NO_LIMITS`. Always preserve standard `taskAffinity` and use `enableEdgeToEdge()` to maintain gesture navigation and Recents overview support.
5. **Direct Boot Safe Context:** Use `getSafeStorageContext()` when accessing SharedPreferences to prevent crashes before device unlock.
6. **F-Droid Compatibility:** Keep dependencies 100% open source. Never embed closed binaries, trackers, or non-FOSS dependencies. Keep `dependenciesInfo.includeInApk = false`.
7. **R8 Minification & Baseline Profiles:** Release APKs use R8 code and resource shrinking alongside `androidx.profileinstaller` Baseline Profiles, yielding an ultra-compact ~2.4MB APK footprint and accelerated cold starts.
8. **Single-Pass Text Measurements:** Dynamic text resizing (`AutoResizingText`) utilizes single-pass `rememberTextMeasurer` calculations to eliminate measurement flickers and layout thrashing.
9. **Multi-Language Architecture:** Native per-app locale switching (`LocaleUtils`) supports 7 languages (English, Spanish, German, Russian, Chinese, Hindi, Japanese) integrated with Android 13+ `LocaleManager`.


## 🐛 Reporting Issues

When filing a bug report in our [GitHub Issues](https://github.com/msbluesnow/Cyclauncher/issues), please ensure you provide the following to help us resolve it quickly:
1. **App Version**: Always specify the exact version name or build code of the application you are running (e.g. `v1.3.0` or `31`). You can find this in the Settings screen or build config.
2. **Detailed Reproducing Steps**: Provide a step-by-step description of what triggers the issue.
3. **Screen Recording (Highly Recommended)**: We highly prefer that you attach a screen recording/video showing the full process of reproducing the issue from start to finish. Visual context is incredibly helpful for tracing touch coordinates, gestures, and layout states.

---

## 🔄 How to Submit Changes

### 1. Align First: Discord `#development` & Genuine Motivation
Cyclauncher was created with a clear aesthetic and architectural vision: pure, lightweight, borderless minimalism where the wallpaper remains a first-class citizen.

* **Genuine Motivation:** We welcome contributors whose primary motivation is genuinely refining and polishing the user experience, rather than rushing code changes.
* **Discuss Before Coding:** For any UI modifications, new features, or architectural adjustments, **please open a discussion in our Discord server in the `#development` channel first** ([Join Discord](https://discord.gg/Zw4EBe92Qn)).
* Co-designing ideas in Discord saves you time and ensures proposed changes align with the launcher's core design principles. We are setting up dedicated developer roles and GitHub webhook integrations on the server to make collaboration smooth and organized!

### 2. Testing Standards: Physical Device vs. Emulator
Because Cyclauncher is a home-screen application that directly overlays the user's wallpaper and relies on edge gestures, **testing on a physical Android device is crucial for the vast majority of contributions**.

* **Physical Device Testing is Mandatory For:**
  * Any UI/UX, layout, typography, or styling changes (text readability, contrast over light/dark wallpapers, margins, and animations can only be judged properly on real hardware).
  * Touch physics, alphabet wheel dragging, edge-swipe navigation, and system bar insets.
  * Core architecture, lifecycle transitions, Coil image loading, or memory-sensitive changes.

* **Emulator Testing is Permitted ONLY IF:**
  * The changes are strictly minor, isolated, and do not touch core architecture or visual design (e.g. string localizations, data parser bugfixes, or standalone non-UI utility helpers).
  * The changes are completely invariant to device hardware specs, screen aspect ratios, display panels, or DPI scaling.

> **Rule of thumb:** If your PR changes anything the user sees or touches on screen, it **must** be verified on a real device before submitting.

### 3. Create a Feature Branch
```bash
git checkout -b feat/your-feature-name
# or
git checkout -b fix/your-bug-description
```

### 4. Commit Messages
Use conventional commit prefixes:
- `feat:` for new features
- `fix:` for bug fixes
- `perf:` for performance improvements
- `refactor:` for code restructures
- `docs:` for documentation updates

### 5. Submit a Pull Request
- Push your branch to your fork and submit a PR against `master`.
- Fill in the pull request template completely and check all verification boxes.
- Attach screenshots or screen recordings for any visual/UI changes (mandatory for UI).

### 6. Non-Code Contributions (Design, Media & Translations)
   We deeply appreciate contributions beyond code:
   - **🎨 Design & Artwork**: Mockups and asset proposals can be shared in design issues (e.g. [#3](https://github.com/msbluesnow/Cyclauncher/issues/3)). Approved vector graphics and icons are merged via PR into `app/src/main/res/` and `assets/`.
   - **🎬 Media & Showcases**: Video previews, tutorials, and walkthrough clips can be shared in media issues (e.g. [#4](https://github.com/msbluesnow/Cyclauncher/issues/4)).
   - **🌐 Translations**: Create a new resource directory `app/src/main/res/values-<lang_code>/strings.xml` copying keys from `app/src/main/res/values/strings.xml`, translate the values, and submit a PR with prefix `docs(i18n): add <language> translation`.

   All contributors are credited in the project repository and in the in-app **Contributors** dialog!

### 7. Recognition of Contributors
We warmly thank all community members who dedicate time to improving Cyclauncher:
- [@alanpoulain](https://github.com/alanpoulain):
  - PR [#6](https://github.com/msbluesnow/Cyclauncher/pull/6) — Adaptive background dimming and capsule contrast controls foundation.
  - PR [#7](https://github.com/msbluesnow/Cyclauncher/pull/7) — Main screen visibility controls for popular tags and history areas with adaptive full-height layout redistribution.
  - PR [#8](https://github.com/msbluesnow/Cyclauncher/pull/8) — Resize and move support for the side search widget.

---

## 🤝 Community & Support

- **Discord**: Join `#development` for technical discussions and help: [Join Discord](https://discord.gg/Zw4EBe92Qn)
- **Issues**: Report bugs or request features via [GitHub Issues](https://github.com/msbluesnow/Cyclauncher/issues).

---

## 📜 License

By contributing, you agree that your contributions will be licensed under the [GNU General Public License v3.0](LICENSE).
