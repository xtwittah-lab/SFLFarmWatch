# Using your own pictures

The repository ships only simple, original placeholder icons (a tree, a diamond, a hexagon and a circle),
drawn by `tools/make_placeholders.py`. It contains **no Sunflower Land / Sunnyside artwork**, and you should not
commit game art to a public repo either (it is not licensed for redistribution).

For your own private build you can use any pictures you like:

1. Put your PNG files into `wear/src/main/res/drawable-nodpi/` using **the same file names**:

   | File | Shown when |
   |---|---|
   | `farm_wood_ready.png` / `farm_wood_waiting.png` | Wood ready / counting down |
   | `farm_gold_ready.png` / `farm_gold_waiting.png` | Gold |
   | `farm_iron_ready.png` / `farm_iron_waiting.png` | Iron |
   | `farm_crimstone_ready.png` / `farm_crimstone_waiting.png` | Crimstone |
   | `farm_ores_iron_{ready,empty}_crim_{ready,empty}.png` (4 files) | The combined **Iron+Crimstone icons** source: one tall picture, iron on top, crimstone below, for each of the 4 combinations |

2. Rules of thumb: PNG with transparency, roughly 100-300 px; for the combined pictures use the same width for
   both halves (the placeholders are 108 x 224 px). WebP must be converted to PNG first (any image editor).
   Scale pixel art with *nearest neighbour* so it stays sharp.
3. Rebuild (`./gradlew :wear:assembleDebug`) and reinstall the watch APK.
4. In Watch Face Studio, use the same picture as the editor sample of the icon layer, so the preview looks right.
   (The watch always draws the picture the app sends, not the editor sample.)

Do not push your private pictures to GitHub: keep them out of commits (or add the files to `.gitignore`).
