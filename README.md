<h1 align="center">Cyclauncher</h1>

<p align="center">
  <img src="assets/logo.png" width="128" height="128" alt="Cyclauncher Logo">
</p>

<p align="center">
  <a href="https://f-droid.org/packages/dev.msbs.cyclauncher/">
    <img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png"
      alt="Get it on F-Droid"
      height="80">
  </a>
</p>

<p align="center">
  <a href="https://f-droid.org/packages/dev.msbs.cyclauncher/">
    <img src="https://img.shields.io/f-droid/v/dev.msbs.cyclauncher?style=for-the-badge&logo=f-droid&logoColor=white&label=F-Droid" alt="F-Droid Version">
  </a>
  <a href="https://github.com/msbluesnow/Cyclauncher/releases">
    <img src="https://img.shields.io/github/downloads/msbluesnow/Cyclauncher/total?style=for-the-badge&logo=github&color=blue&label=Downloads" alt="Total Downloads">
  </a>
  <a href="https://github.com/msbluesnow/Cyclauncher/actions/workflows/fdroid-check.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/msbluesnow/Cyclauncher/fdroid-check.yml?style=for-the-badge&label=F-Droid%20Check&logo=github" alt="F-Droid Status Check">
  </a>
</p>

Cyclauncher is **not just yet another bicycle**. Built entirely with **Jetpack Compose**, it is designed from the ground up for comfortable one-handed navigation and instant app access. Daily workflows are streamlined through an ergonomic side alphabet grid, an alternative rectangular alphabet wheel with inertia physics, chromatic icon color search, interactive tag folders, adaptive Hue Angle Shift theming, and an expandable widget hub.

> [!TIP]
> **Cyclauncher v1.4.0 (Build 32)** lets you reverse the Highlights swipe and improves widget handling on Android 17. [Download the signed APK](https://github.com/msbluesnow/Cyclauncher/releases/tag/v1.4.0) or [check the latest version on F-Droid](https://f-droid.org/packages/dev.msbs.cyclauncher/).

## A New Era

> **Surpassing convention. Adaptation on your terms.**

If you can build an entire launcher, why is it so hard to change a single gesture in one you already love?

[Read the manifesto](https://msbluesnow.github.io/Cyclauncher/manifesto/) · [Explore the vision](docs/vision/README.md) · [Join the discussion](https://github.com/msbluesnow/Cyclauncher/discussions/15)

## 📽️ Demo Showcases

<table style="width: 100%; border: none;">
  <tr>
    <td align="center" style="border: none; width: 50%;">
      <video src="https://github.com/user-attachments/assets/eb1c2cab-0e2c-4444-9a7b-c6cf18eff9d0" width="100%" autoplay loop muted playsinline></video>
    </td>
    <td align="center" style="border: none; width: 50%;">
      <video src="https://github.com/user-attachments/assets/7ec7a763-8798-4f3c-8036-e4a281db2db4" width="100%" autoplay loop muted playsinline></video>
    </td>
    </tr>
    <tr>
    <td align="center" style="border: none; width: 50%;">
      <video src="https://github.com/user-attachments/assets/fda8c464-03a9-400e-b248-c7d36b41fd9e" width="100%" autoplay loop muted playsinline></video>
    </td>
    <td align="center" style="border: none; width: 50%;">
      <video src="https://github.com/user-attachments/assets/3a7c2199-4ccf-4e0f-b1dd-0a03fec4fa31" width="100%" autoplay loop muted playsinline></video>
    </td>
  </tr>
</table> 


## ✨ Key Features

- **Ergonomic One-Handed Layout**: Complete interface mirroring for Left-Handed and Right-Handed use, placing all apps, controls, and search elements within natural thumb reach.
- **Multi-Modal App Search**: Rapid app navigation via an ergonomic **Side Alphabet Grid** for instant one-handed scrubbing, an alternative **Rectangular Alphabet Wheel** (with inertia physics), a **Chromatic Color Search Palette** to filter apps by primary icon color (Red, Amber, Green, Blue, Purple, Rainbow, Monochrome), or instant **Text Search**.
- **Tag Folder System & 2D Reordering**: Interactive tag folders with color accents, 2x2 live icon previews, proximity-aware popup menus, **2D drag-to-reorder** for both folder positions and apps within folders, and a sort dialog (by name / app count). Pin tag folders directly alongside favorite apps.
- **Contextual & Pinned App Shortcuts**: Long-press any app for contextual dynamic and manifest shortcuts with inline pinning, Android 15+ Private Space pinned shortcut support, and themed `CONFIRM_PIN_SHORTCUT` handling for PWAs and direct chats — fully integrated across **Favorites**, **Tags**, **Search**, and JSON backups with shaped parent-app mini-badges.
- **Highlights Screen & Widgets**: Choose the opening direction in **Settings → Main Screen → Reverse Highlights swipe**. Highlights shows daily installs and updates, untagged apps and your widgets. Search the widget picker, preview widgets and resize or reconfigure them on the panel.
- **Private Space & Work Profiles**: Native multi-profile support (Personal, Work, Private Space) with biometric lock/unlock toggles, private app installer shortcuts, and memory-isolated caching.
- **Character & Symbol Mapping**: Comprehensive custom mapping engine to bind any symbol, emoji (🤗, 🎮...), or international alphabet letter (Cyrillic, Arabic, German/Nordic, Romance) to specific search index buckets (`A`–`Z`, `#`) with instant presets.
- **Multi-Language Support**: Complete localization for 7 languages (English, Spanish, German, Russian, Chinese Simplified, Hindi, and Japanese) with Android 13+ native per-app language selector integration (`LocaleUtils`).
- **Interactive Gesture Tutorial**: Guided onboarding overlay teaching launcher gestures (search, notifications, favorites & history management, Highlights navigation) with animated visualizers — 7 steps.
- **Dynamic Favorites & History Badges**: Organize top apps with intuitive drag-and-drop reordering, and track newly installed or updated apps via subtle visual update badges in history.
- **AI-Assisted App Tagging**: Fast batch categorization of applications with an external AI tagging workflow (Export → Process via External Prompt → Import) and full JSON backup options.
- **Deep Theme Customization & Accessibility**: Adaptive **Hue Angle Shift** dynamic wallpaper theming, Echo Icon Theme accent palettes, reboot-safe icon pack persistence across Direct Boot unlocks, interactive custom Color Picker, compact App Action Menu layout option, primary text color modes (Black/White) with adaptive wallpaper drop-shadows, customizable shadow colors, opt-in adaptive background dim and capsule contrast sliders (black behind white text, white behind black text) for Search, Highlights and Settings, and an accessibility toggle to disable all animations including modals and cursor blinking.
- **Ultra-Lightweight & R8 Optimized**: Compiled with R8 minification, resource shrinking, and bundled Baseline Profiles via `androidx.profileinstaller` for instant cold starts and an APK size of only **~2.4MB** (~90% size reduction from 23MB).

## 🤝 Contributing & Help Wanted

Cyclauncher is an open-source project and warmly welcomes all forms of contributions — from code and performance optimizations to visual branding, translations, and media creation!

### 📌 Active Help Wanted Tasks
- 🎨 **[Design]: New Launcher Logo & F-Droid Store Banner** ([#3](https://github.com/msbluesnow/Cyclauncher/issues/3)) — Seeking an adaptive Android app icon (Vector/SVG) and an official 1024x500 F-Droid feature graphic.
- 🎬 **[Media]: Comprehensive Video Showcase (Long-Term Collaboration)** ([#4](https://github.com/msbluesnow/Cyclauncher/issues/4)) — Looking for a creator to record high-quality feature walkthroughs of recent builds, with ongoing collaboration for future major releases.
- 🌐 **Translations & Localization** — Help translate Cyclauncher into your native language by contributing a `values-<lang_code>/strings.xml` via Pull Request.
- 🐛 **Bug Reports & Quality Assurance** — Check out open [Good First Issues](https://github.com/msbluesnow/Cyclauncher/labels/good%20first%20issue) and [Help Wanted](https://github.com/msbluesnow/Cyclauncher/labels/help%20wanted) tickets.

Check out our [CONTRIBUTING.md](CONTRIBUTING.md) for architecture details, code standards, and PR workflows. All contributors are credited here and in the in-app **Contributors** dialog!

### 👥 Contributors
 
Thank you to everyone who has contributed to Cyclauncher!

* [@alanpoulain](https://github.com/alanpoulain):
  * PR [#6](https://github.com/msbluesnow/Cyclauncher/pull/6) — Adaptive background dimming and capsule contrast controls.
  * PR [#7](https://github.com/msbluesnow/Cyclauncher/pull/7) — Main screen visibility controls for popular tags and history areas with adaptive full-height layout redistribution.
  * PR [#8](https://github.com/msbluesnow/Cyclauncher/pull/8) — Resize and move support for the side search widget.

<a href="https://github.com/msbluesnow/Cyclauncher/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=msbluesnow/Cyclauncher" alt="Contributors" />
</a>

## 💬 Community & Support

- **Discord**: Join the community for feedback and updates: [![Discord](https://img.shields.io/badge/Discord-Join%20Community-7289DA?style=for-the-badge&logo=discord)](https://discord.gg/Zw4EBe92Qn)
- **Tribute**: Support the development of this project: [![Support on Tribute](https://img.shields.io/badge/Support-Tribute-orange?style=for-the-badge)](https://web.tribute.tg/e/1dW)

## 🛠 Tech Stack

- **Language**: [Kotlin 2.4.20](https://kotlinlang.org/)
- **UI Framework**: [Jetpack Compose](https://developer.android.com/jetpack/compose) (Material 3 & Compose BOM)
- **Build System**: Gradle 9.6.1 + Android Gradle Plugin 9.3.3 (Compile SDK 37, Target SDK 36, Min SDK 24)
- **Architecture**: MVVM with Kotlin Coroutines & `StateFlow`
- **Optimization**: R8 code & resource shrinking (~2.4MB APK) with bundled Baseline Profiles (`androidx.profileinstaller`)
- **Image Loading**: [Coil 3](https://coil-kt.github.io/coil/) with custom asynchronous `AppIconFetcher` & `IconEpochManager`
- **Graphics**: High-performance custom animations rendered via the low-level Android Canvas API
- **Code Quality & Docs**: Strict Kotlin code style with comprehensive inline KDoc documentation

## 🚀 Getting Started

To build and run Cyclauncher locally:

1. **Clone the repository:**
   ```bash
   git clone https://github.com/msbluesnow/Cyclauncher.git
   cd Cyclauncher
   ```
2. **Open in IDE:**
   - Open the project in **Android Studio Meerkat / Ladybug (or newer)** or **VS Code**.
   - Install JDK 21 for the Gradle daemon and Android SDK 37.
3. **Build via CLI:**
   ```bash
   # Linux / macOS
   chmod +x gradlew
   ./gradlew assembleDebug

   # Windows
   .\gradlew.bat assembleDebug
   ```

## 🗺️ Roadmap

Check marks show completed milestones. The remaining ideas and the [project vision](docs/vision/README.md) have no assigned release or deadline.

<kbd>&nbsp;✓&nbsp;</kbd> <b>Letter-Based Scroll Wheel</b> — Interactive rectangular scroll wheel for high-performance app retrieval.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>Side Alphabet Search Mode</b> — Ergonomic alphabet index strip for swift one-handed scrubbing and app indexing.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>Custom Character & Symbol Search Indexing</b> — Customize first-character rules, emojis, and international alphabets mapped to search letters.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>Chromatic Color Search Palette</b> — Filter and retrieve applications based on dominant icon color categories (Red, Amber, Green, Blue, Purple, Rainbow, Monochrome) using direct HSV pixel-histogram analysis.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>Tag Folder System & Tag Pinning</b> — On-screen tag folders with multi-app previews, quick popups, and favorite pin support.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>Application Tag System</b> — Grouping apps with an AI-assisted tagging workflow and full JSON backup options.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>Adaptive Text & Theme Accents</b> — Selectable accent palettes, a custom Main Color (Black/White) switcher, dynamic shadow inversion, and animation controls.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>Performance Tuning</b> — Asynchronous Coil icon prefetching with safe path filters, and cached default launcher checks to eliminate main thread IPC jank.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>Interactive Gesture Tutorial</b> — Guided onboarding overlay (7 steps) teaching launcher gestures with animated visualizers.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>Highlights Screen & Widget Integration</b> — Home panel with daily app install/update overview, full widget support (add, resize, reconfigure, remove) with a custom picker.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>2D Tag Folder Reordering</b> — Drag-to-reorder tag folders and apps within folders; sort dialog by name or app count with zero-latency drag architecture.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>Multi-Language Localization</b> — Native translation support for English, Spanish, German, Russian, Chinese (Simplified), Hindi, and Japanese.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>R8 Code Shrinking & Baseline Profiles</b> — Sub-2.5MB APK size and instant AOT cold starts.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>v1.0.0 Stable Release Milestone</b> — Hardened memory stability, concurrency, full backup/restore, and ergonomic one-handed workflows.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>v1.1.0 Dual Search Widgets &amp; Visual Polish</b> — Dual side-search widgets with drag split, swap, resize, and move controls, updated branding, and unified popup contrast.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>v1.2.0 Stability, Direct Boot &amp; ART Performance</b> — Hardened Direct Boot, multi-profile &amp; widget lifecycles, dynamic wallpaper accent persistence, valid ART Baseline Profiles, and backup/icon-cache reliability.<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>v1.3.0 App Shortcuts, Compact Menu, Contributors &amp; Holiday Edition</b> — Contextual &amp; pinned app shortcuts (including Android 15+ Private Space and <code>CONFIRM_PIN_SHORTCUT</code>), compact app action menu option, reorganized Settings &amp; in-app Contributors dialog, Direct Boot icon pack persistence, and the temporary seasonal Melting Snowflakes mini-game (through Jan 14).<br>
<kbd>&nbsp;✓&nbsp;</kbd> <b>v1.4.0 Highlights Swipe &amp; Android 17 Widgets</b> — Reversible Highlights swipe, display-aware widgets, more reliable restores and profile updates, and less work when loading icons and drawing the alphabet wheel.<br>
<kbd>&nbsp;&nbsp;&nbsp;</kbd> <i>Tag Map</i> — Interactive tag map showing connections between applications and implementing quick tag-based navigation.<br>
<kbd>&nbsp;&nbsp;&nbsp;</kbd> <i>3D Hex Search Grid</i> — Immersive 3D application navigation styled as a rotatable hexagonal prism.<br>



## ⚠️ Known Issues

### Custom ROM Gesture Interception (crDroid / LineageOS / Quickstep)
* **Symptom:** When switching between Cyclauncher (or any third-party launcher) and the built-in system launcher (e.g., Trebuchet on crDroid / LineageOS), the SystemUI gesture navigation bar may occasionally fail to trigger the "Home" animation or open Recents Overview when opening a non-default launcher directly.
* **Root Cause:** This is a system-level behavior in custom ROMs (crDroid / LineageOS) where the bundled SystemUI/Quickstep provider is compiled into `/system/priv-app/`. When a non-default launcher with `CATEGORY_HOME` in its manifest is opened, Quickstep suppresses the Home swipe animation to prevent feedback loops between launcher activities.
* **Workaround / Resolution:** Cyclauncher mitigates this behavior by capturing the Home intent inside `onNewIntent()` and immediately finishing the activity when launched while not set as default. If gestures become unresponsive on custom ROMs, simply re-select your preferred launcher in **Settings → Default Apps → Home app**.

## 📜 License

This project is licensed under the **GNU GPLv3** - see the [LICENSE](LICENSE) file for details.

---
*Developed with ❤️ using Jetpack Compose.*
