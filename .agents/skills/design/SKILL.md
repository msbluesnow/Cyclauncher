---
name: design
description: Apply Cyclauncher design conventions to Compose screens, controls, dialogs, gestures and wallpaper contrast. Use for changes that affect what users see or touch.
---

Start with [Design Guidelines](../../../CONTRIBUTING.md#design-guidelines). Compare the nearest existing control in the same surface.

- Keep the shared wallpaper scrim single. Apply opacity to fills so text and icons retain contrast. Use the existing capsule helpers and popup theme for their respective surfaces.
- Respect hand side, system insets, Back and launcher gestures. Keep actions reachable and preserve accessibility semantics and the user's animation, shadow, marquee and haptic choices.
- Check translated labels, enlarged text, selected and disabled states. Walk through the physical-device checklist in the design guide. Identify unverified states and attach evidence for a UI pull request.
