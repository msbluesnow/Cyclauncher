# Cyclauncher project vision

The manifesto [A New Era](MANIFESTO.md) describes the philosophy behind Cyclauncher’s development. The prototype below is one way to explore it. [Share the change you would make to your launcher](https://github.com/msbluesnow/Cyclauncher/discussions/15).

**Status: long-term proposal.** There is no target version, release date or scheduled migration. Classic and Canvas are working names. See the [project README](../../README.md) for what Cyclauncher does today.

## The question behind the prototype

Can someone change one gesture without losing the home screen they trust? Consider the [request to close Search with a downward swipe](https://github.com/msbluesnow/Cyclauncher/issues/12). That same swipe can mean “go home” or “scroll the app list,” depending on where it starts.

The proposal is to evolve the existing app. **Classic** preserves the familiar home screen. **Canvas** is an editor you choose to open on a copy. Someone who never opens it should keep their folders, favorites and gestures without making a migration decision.

## A possible prototype

Use a home screen with only a clock to expose what happens when the last visible control disappears. Try this sequence offline, without an account or a model.

| Try | What to verify |
| --- | --- |
| Open a copy in Canvas, change a folder, then discard the copy. | Classic still has the original folder, favorites and gestures. |
| Start again and bind a downward swipe in an empty area of Search to Home. | The same motion over the app list scrolls. Both hand preferences still work. |
| Hide the buttons until only the clock remains. | Preview lets the user try opening Search and Settings and returning to the editor before applying the layout. They can cancel if a route fails. |
| Apply a layout, then simulate a failure while loading it. | Recovery works independently of the broken layout. The user can launch an app and restore the last working state. |

## Building on the prototype

- **Local rules and history.** Try hiding a work folder on weekends. Check that the folder contents survive and that undoing the rule restores the previous behavior.
- **Portability.** Preview an import before applying it. Test a valid export on another phone, an older backup and a malformed file. A failed import should leave the working layout usable. Keep validation, history and recovery on the device.
- **Extensions to explore.** A folder that fans out under a thumb is a useful test of a public API. A script would need isolation and revocable permissions. A catalog could share that one interaction independently of the rest of the layout. Model assistance would be optional, with review and approval before use. Everyday operation must work without it.

Open questions include how to enter recovery if Home cannot render, how to resolve overlapping gesture areas, and which isolation model could support scripts. No scripting runtime has been chosen.

## Starting points in the current code

Check the implementation before turning a proposal into a task. [HighlightSwipe](../../app/src/main/java/dev/msbs/cyclauncher/model/HighlightSwipe.kt) and [MainMenuScreen](../../app/src/main/java/dev/msbs/cyclauncher/ui/screens/MainMenuScreen.kt) show how handedness and gesture direction interact. [BackupSettings](../../app/src/main/java/dev/msbs/cyclauncher/data/BackupSettings.kt) and [ImportPreviewLoader](../../app/src/main/java/dev/msbs/cyclauncher/data/ImportPreviewLoader.kt) cover portable settings and cancellable previews.

Follow the [contribution guide](../../CONTRIBUTING.md) for design and device testing. Link a concrete proposal to its issue or PR so readers can follow implementation separately from the manifesto.
