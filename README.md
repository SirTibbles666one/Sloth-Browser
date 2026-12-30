# Sloth Browser — the shell

The part of Sloth Browser that is ours.

The app itself is closed-source: a signed APK is the only thing ever published, in
[Sloth-Browser-releases](https://github.com/SirTibbles666one/Sloth-Browser-releases). What lives
here is the layer we build on top of it — the bar, the sheet, the settings page, the diagnostics,
the icons, and the tests that keep them honest — plus the scripts that turn them back into an
installable APK and the checks that refuse to ship when something is missing.

Nothing in this repository can be assembled into a runnable browser on its own. It is a patch
layer, and it says so.

## How the thing is built

The shipped APK is a repackaged build of the app's own release:

1. `src/main/java/com/sloth/browser/` is compiled against the Android SDK and the compile-only
   stubs in `stubs/`, producing one dex.
2. `src/patches/` holds the older patch classes that are still part of the shipped binary
   (the drawer's resting maths, the plate, the ui helpers).
3. Those dexes are merged into a **base APK** that is not in this repository — the app's own
   build, which we are not entitled to redistribute.
4. `tools/build_apk2.py` bumps the manifest, replaces the dexes, strips the old signature block
   and hands the result to `zipalign` and `apksigner`.
5. `audit/shell_refs.py` proves every name the shell reflects on actually exists in the app;
   `audit/ship_gate.py` proves the APK carries the shell and both gates pass — this is what makes
   a build shippable.

The signing key is not in this repository either. A build needs the app's keystore to install over
an existing copy; without it you can still compile and test, and you cannot produce an update.

## The shape of the shell

**Bar position** in Settings chooses where the browsing chrome sits. The default is **Bottom**.

In Bottom mode two bars share the work. The slim **identity bar** (`SlothIdentityBar`) sits under
the status inset and tells the truth about the page: host or title, a padlock only after the
engine has reported a scheme, reload or Stop, and a loading line. It is not a handle.

The **toolbar** (`SlothTopBar`) follows Firefox for Android 162's layout, in Sloth's own colours:
site security, the address, the tab count, and Menu. It sits at the bottom by default, or at the
top from Settings. Tapping the address opens full-screen search. The tab count opens the tabs
tray. Menu opens Back, Forward, Share, Reload, bookmarks, find, library, Settings and About Sloth.
A swipe up on the toolbar still opens the tools sheet.

In Top mode that same interactive pill moves under the status inset and also carries the
padlock, reload or Stop, and the loading line. There is no bottom pill, so the page runs down
to the navigation inset. The sheet still rises from the bottom when the tab count or Menu is
tapped. Neither mode has a top pull-down drawer.
The sheet rests at shut, the 64 dp strip of tabs, or the whole sheet fitted to what it holds.
A sideways flick across the field changes tab.

At rest the pill shows the site alone (`example.org`); tap in and the whole address is there
to edit, and long-pressing copies the whole address, never the short form. Clear appears while
you type. Page load progress and Stop live on the identity bar in Bottom mode, and on the top
pill in Top mode, from GeckoView's own progress delegate (`SlothLoad`). Forward stays in the sheet.

**The strip** (`SlothStrip`) is close, one square per open tab, and a new tab. Tap a square to go
there; hold it to close that tab.

**The drawer** (`SlothBoard`) is, in order: where you are (tap to copy the address) and a close;
your tabs as cards two across, each with its initial, title and close, with a New tab button and a
find field once there are more than six; eight labelled shortcuts (Back, Forward, Home, Bookmarks,
History, Downloads, Find, Settings); and the widgets - clock, calculator, notes, counters - folded
away until asked for, with Edit beside them. `SlothGrid` lays out the cards and shortcuts. Under it
all, a layered painted forest moves at different depths as the drawer comes out. The palette is
chosen in Settings.

Settings, diagnostics and the back stack are shell pages drawn over the app, because the app's own
settings UI is a different thing wearing the same name.

## Rules this code has already learned the hard way

Written down because each one cost a shipped build:

- **The surface gets an explicit height.** A wrapping `FrameLayout` measures a `MATCH_PARENT`
  backdrop against the whole window, and the forest lands on top of the page.
- **The page position is measured, never guessed.** Adding a hardcoded bar height on top of
  padding that already included the status bar put the page one status bar too low.
- **A view with no session is a black rectangle.** Diagnostics separates "covered", "empty 0×0"
  and "no session", because those look identical in a photograph.
- **Animations carry a generation.** A close bumps it, so frames belonging to the old state stop
  instead of undoing the close.
- **Reflection walks the class chain.** `getDeclaredField` misses inherited fields; writes must
  dispatch on the real type.
- **A reveal is frame-counted.** A `ViewPropertyAnimator` with alpha pre-set to zero never ran,
  and left the dashboard invisible.
- **Drawn controls, not glyphs.** A text glyph carries its own bearings; five of them never line
  up into a row.
- **A label is `maxLines(1)`, never `singleLine`.** A single-line TextView with an ellipsis drew no
  text at all in the render; the old shortcut row shipped with icons and no words because of it.
- **Send what was typed before letting go of focus.** The idle field shows a short form, and losing
  focus puts it back: clearing focus first would hand the browser the site instead of the address.
- **The full seat is measured when it is needed.** A height remembered from an earlier layout -
  or from while the strip had the list hidden - opened the drawer cut off halfway through it.
- **The strip has two thresholds.** One threshold meant a slow drag flipped between strip and
  dashboard every few pixels, which read as the drawer fighting the finger.
- **A drag translates the page, it does not relayout it.** Padding the page root on every move
  resized the engine surface on every move; translation is a compositor shift, and the real
  offset is committed once on release.
- **Moves are coalesced, never dropped.** The newest sample is applied once per loop turn: two
  moves for one frame must not become two layout passes, and must not become lag either.
- **A drag takes the travel it spent claiming the gesture**, or the sheet lags the thumb by the
  touch slop and then lurches.
- **Nothing is claimed in a release note without a test.** One build said the sheet cast a shadow
  when the patch adding the elevation had silently not applied.

## Tests

`tests/` is a Robolectric harness that renders the shell on the JVM in native graphics mode and
asserts behaviour rather than pixels: 286 tests at the last build, including the drag, the peek
hysteresis, the settings bindings, the diagnostics report, the back order and the drawn icons.

```sh
cd tests
JAVA_HOME=<jdk17> ANDROID_HOME=<sdk> gradle testDebugUnitTest
```

`ConceptRenderTest`-style rendering lives here too: a handful of the tests write PNGs of each state
to a scratch directory so a change can be looked at before it is installed.

## State

Last build: **1251**, `versionCode 1251`, signed and promoted; `/releases/latest` in the releases
repository serves it. Trunk is the app's own 1119 build.

Open, honestly:

- No on-device verification of the last several builds — the phone is the only renderer.
- The audit of 1223 found and fixed nine faults; `docs/AUDIT.md` lists them with what is still open.
- Bookmarks/History/Downloads depend on the app drawing into a lent panel; the count decides.
- `SlothShell` is still one large static class; the split is not done.
