# Contributing to Cyclauncher

Thank you for your interest in contributing to **Cyclauncher**! We welcome bug fixes, performance optimizations, feature additions, and documentation improvements.

This guide covers project setup, architecture and pull requests. For changes to screens, menus, gestures or settings, start with the [Design Guidelines](#design-guidelines).
Maintainers can follow the [release guide](RELEASE.md). The [agent instructions](AGENTS.md) cover local integration and project skills.

> [!NOTE]
> **Cyclauncher v1.4.0 (Build 32)** adds a reversible Highlights swipe and improves Android 17 widget support, backup validation and profile handling. Contributions focusing on **bug fixes, crash resolutions, stability, performance polish, accessibility, and translations** remain actively encouraged and prioritized.

---

## 🛠️ Prerequisites & Setup

1. **JDK 21** for the Gradle daemon (see `gradle/gradle-daemon-jvm.properties`).
2. **Android Studio (Meerkat/Ladybug or newer)** or **VS Code**.
3. **Android SDK 37** with Build Tools installed (minimum SDK: 24 / Android 7.0).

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
│   │   ├── AppUiComponents.kt           # Shared controls, headers, popup positioning, menus and modals
│   │   ├── ScreenScrim.kt               # Optional black or white layer over the wallpaper
│   │   ├── ContributorsDialog.kt        # In-app contributors showcase modal
│   │   ├── CustomWidgetPickerSheet.kt   # Bottom sheet widget picker with search, accordions, and live previews
│   │   ├── KeepAndroidOpenBanner.kt     # Keep Android Open banner and information dialog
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
│       ├── AccentColor.kt               # Echo presets, adaptive wallpaper hue shift and custom colors
│       ├── PopupTheme.kt                # Menu and dialog backgrounds, content, borders and dividers
│       └── PrimaryTextColor.kt          # Text, shadows, capsule fills and borders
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

---

## Design Guidelines

Cyclauncher's **AR design** keeps the user's wallpaper as the backdrop across Home, Search, Highlights and Settings. Keep the screen transparent, group related controls in subtle rounded surfaces (capsules), and open actions close to the user's thumb. Let users decide how much of the wallpaper to reveal.

### How transparency works

In **Settings → Background & Capsules**, select a layer to adjust its slider. Tap the selected layer again to switch between black and white. [LauncherViewModel](app/src/main/java/dev/msbs/cyclauncher/LauncherViewModel.kt) tracks these choices independently. Background and Capsules default to black behind white text and white behind black text. Once the user chooses a layer color, changing the text color preserves that choice.

| Layer | Default | What the slider controls |
| --- | --- | --- |
| Background | 0% | Opacity of a single `ScreenScrimLayer` behind the launcher pages. At 0% the wallpaper is unobstructed by the scrim. At 100% the scrim covers it. |
| Capsules | 0% | Contrast boost. At 0% each component keeps its base fill. At 100% outer fills reach 81% opacity and nested fills reach 100%. |
| Pop-up | Dark, 81% | Background opacity of menus and dialogs. The default lets 19% of the backdrop through. Text and icons keep their own opacity. |

Apply opacity to the **fill**. Fading the entire container also fades its children. [MainActivity](app/src/main/java/dev/msbs/cyclauncher/MainActivity.kt) draws the shared scrim once and provides the theme through `LauncherCompositionLocals`. Keep page backgrounds transparent to avoid double dimming. For launcher pages, system bar icon contrast follows wallpaper brightness below 45% background opacity and the chosen scrim color from 45% upward.

Use [`capsuleColor` and `capsuleBorderColor`](app/src/main/java/dev/msbs/cyclauncher/ui/theme/PrimaryTextColor.kt) for cards and controls. Fill opacity increases linearly from its base to its limit. The border uses the opposite color. Its opacity is `baseBorderAlpha × (1 + 1.5 × boost)`, capped at 50%, with boost ranging from 0 to 1. These examples show each fill before compositing.

| Settings component | 0% boost | 50% boost | 100% boost |
| --- | ---: | ---: | ---: |
| Outer card · `capsuleColor(0.05f)` | 5% | 43% | 81% |
| Selector · `capsuleColor(0.08f, isNested = true)` | 8% | 54% | 100% |

### Color and readability

- **On the wallpaper**, use `primaryTextColor.color` for labels. Pass the user's shadow toggle and color override to `getShadow` and use `ShadowedIcon` for matching icons. Keep shadows off when disabled.
- **For emphasis**, use the current [`AccentColor`](app/src/main/java/dev/msbs/cyclauncher/ui/theme/AccentColor.kt) for headings, selections and primary actions. It can come from an Echo preset, a custom color or the wallpaper. The adaptive hue shift produces brighter accents on dark wallpapers and deeper shades on light ones. Use the resolved color from the ViewModel. On filled accent buttons, use the separate `buttonTextColor` preference.
- **Inside menus and dialogs**, use [`LocalPopupTheme`](app/src/main/java/dev/msbs/cyclauncher/ui/theme/PopupTheme.kt). Both `backgroundColor` and `solidBackgroundColor` read `LocalPopupAlpha`. Pair the black or white fill with the theme's `contentColor`, `secondaryContentColor`, `borderColor` and `dividerColor`. Keep tonal elevation at zero to preserve the chosen color.

### Settings, windows and one-handed use

- **Extend the closest existing control.** In [SettingsScreen](app/src/main/java/dev/msbs/cyclauncher/ui/screens/SettingsScreen.kt), **Main Screen → Reverse Highlights swipe** fits in the existing dropdown. Its arrow shows the resulting direction. Bold accent text and a checkmark indicate selection, and checkbox semantics expose the state to screen readers.
- **Match the surrounding layout.** In Settings, corner radii are 16 dp for the outer card, 8 dp for compact selectors and 14 dp for the Main Screen dropdown. Use the same 1 dp themed borders as neighboring controls. For sliders, preview changes during the drag and save on release.
- **Reuse [shared components](app/src/main/java/dev/msbs/cyclauncher/ui/components/AppUiComponents.kt).** Use `ScreenTopBar` for headers and `TouchMarqueeText` for long single-line labels. Anchor action menus with `rememberClampedPopupOffset` to keep them on screen. Follow `BaseLauncherConfirmDialog` for confirmations. `AppDropdownMenu` and `AppModalDialog` open and close instantly when animations are disabled.
- **Preserve thumb reach.** Respect `HandSide` and system bar insets. The [Highlights swipe](app/src/main/java/dev/msbs/cyclauncher/model/HighlightSwipe.kt) starts near the center of Home and defaults toward the selected hand. Reversing it changes only that gesture. Keep the edges available for system Back and preserve Search scrolling, alphabet navigation and widget interaction.

### Visual review on a physical device

- [ ] Check light, dark and busy wallpapers. Vary each slider independently at 0%, 50% and 100%. Verify that changing one layer leaves the others' settings intact.
- [ ] Try both text colors and popup themes, shadows on and off, and preset, custom and wallpaper accents. Check selected and unselected states with a low-contrast accent.
- [ ] Try both hands, a long translated label and larger text. Disable animations, marquee and haptics. Check menu placement, dismissal and system Back. Attach screenshots or a recording of the affected states to the PR.

---

## 🐛 Reporting Issues

When filing a bug report in our [GitHub Issues](https://github.com/msbluesnow/Cyclauncher/issues), please ensure you provide the following to help us resolve it quickly:
1. **App Version**: Always specify the exact version name or build code of the application you are running (e.g. `v1.4.0` or `32`). You can find this in the Settings screen or build config.
2. **Detailed Reproducing Steps**: Provide a step-by-step description of what triggers the issue.
3. **Screen Recording (Highly Recommended)**: We highly prefer that you attach a screen recording/video showing the full process of reproducing the issue from start to finish. Visual context is incredibly helpful for tracing touch coordinates, gestures, and layout states.

---

## 🔄 How to Submit Changes

### 1. Align First: Discord `#development` & Genuine Motivation
Cyclauncher starts with a lightweight, borderless home screen that leaves the wallpaper visible. The [manifesto](docs/vision/MANIFESTO.md) explains why users should be able to change that starting point or keep it as it is.

For customization proposals, read the [project vision](docs/vision/README.md). Describe one concrete user action, what happens for people who keep their current setup, and how someone can undo the change. For example, a swipe to close Search should still allow scrolling over the app list. Treat prototype ideas as proposals until the behavior ships.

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
