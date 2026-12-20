---
trigger: always_on
description: Mandatory preservation rules for Mushaf Hafs & Warsh TTF fonts and Preview.html so verified fixes are never regressed.
---

# Mushaf Preservation & Non-Regression Rules

Whenever modifying `Preview.html` or any `hafs*.ttf` / `warsh*.ttf` font files in this workspace:

1. **Never regress previously verified fixes**:
   - **Dagger Alif (`U+0670` / `ٰ`)**:
     - Lives ONLY in `hafs_dag.ttf` / `warsh_dag.ttf` (including whole-word ligature `gly028` for `حۡمَٰنِ` in Basmala). Must remain `0` contours in `*_nd.ttf` and `*_do.ttf`.
     - Colored **orange (`tj-3`)** when its tajweed code is `2` and NOT followed by a madd letter (`ا`, `ى`, `و`, `ي`, `ٓ`), e.g. `ٱلرَّحۡمَٰنِ`, `ذَٰلِكَ`, `ٱلۡكِتَٰبُ`, `ٱلصَّلَوٰةَ`, `رَزَقۡنَٰهُمۡ`.
     - Remains **uncolored (black/white)** when its tajweed code is `.` (e.g. `عَلَىٰ`, `إِلَىٰ`, `مُوسَىٰ`).
     - Fatha (`َ`) on the same base letter (e.g. `ذَٰلِكَ`, `أُوْلَٰٓئِكَ`) must stay **black** (rendered in `*_do.ttf`, never colored by `*_dag.ttf`).
   - **Waqf Marks (`U+06D6`–`U+06DC`, e.g. `ص`)**:
     - Live ONLY in `hafs_waqf.ttf` / `warsh_waqf.ttf` and must remain **black** (or white in dark mode), never colored by Tajweed.
     - In Warsh (`warsh*.ttf`), `uni06D6` (`ص`) is shifted left and up so it sits cleanly to the upper-left of the maddah in `أَلَࣶمِّٓۖ`.
   - **Warsh `أَلَࣶمِّٓۖ` (`\u0651\u0653` -> `U+065A` `shadda_maddah_pua`)**:
     - `U+065A` (real Arabic `Mn` mark) renders as simple (non-composite) contours: shadda in `warsh_do.ttf`, raised maddah (`y=+560`) in `warsh_dag.ttf`, both in `warsh.ttf`, empty in `warsh_nd.ttf`.
     - `madd.high` (`\u08F6`) above `ل` lives in `warsh_dag.ttf` and inherits the base letter's madd tajweed code (`6` — dark red) when its own spec is `.`.
   - **Fathatan `uni0657` (`ٗ`) in `هُدٗى`**:
     - Lives in `hafs_do.ttf` / `warsh_do.ttf` (with clear gap between the two strokes) and is colored **gray (`tj-n`)**.
   - **Warsh Lam Tafkhim in `ٱلصَّلَوٰةَ`**:
     - Open Lam after Sad before `وٰ` is colored **dark blue (`tj-t`)**.
   - **Silent Letters (`s`, `l`, `n`)**:
     - Colored **gray** (`#94a3b8` light / `#9ca3af` dark), never green.
   - **Allah Middle Lam Tafkhim vs Tarqiq**:
     - Middle Lam of `الله` / `لله` is **dark blue (`tj-t`)** ONLY when preceded by Fatha, Damma, or start of line/ayah (`ذَهَبَ ٱللَّهُ`, `وَٱللَّهُ`, `ٱللَّهُ يَسۡتَهۡزِئُ`).
     - When preceded by **Kasra** or Ya (`بِسۡمِ ٱللَّهِ`, `مِن دُونِ ٱللَّهِ`, `مِن دُونِ اِ۬للَّهِ`, `بِٱللَّهِ`, `لِلَّهِ`), it MUST remain **black** (tarqiq).
   - **Iqlab Mim (`uni06E2` / `ۢ`) & Tanween (`ً`, `ٌ`, `ٍ`, `ٗ`, `ٞ`) & Diacritics**:
     - Standard diacritics and `uni06E2` live in `*_do.ttf`; `uni06E2` is always **green (`tj-b`)** and positioned after the base letter (`XCoordinate=880`).
     - `shadda` + `damma` + `iqlab` (`صُمُّۢ`) must all render cleanly.
     - First `م` in Idgham Shafawi (`tj-h`, e.g. `ءَاذَانِهِم مِّنَ`, `لَهُم مَّشَوۡاْ`) stays **black**, only the second `مّ` is **green**.
   - **Warsh `شَےۡء`, `اُ۟عۡبُدُواْ`, `بِالۡكٰ۪فِرِينَ`**:
     - `ے` in `شَےۡء` is **orange (`tj-3`)**.
     - Initial Alif in `اُ۟عۡبُدُواْ` (Warsh) is **black** (not gray).
     - Dagger Alif after `ك۪` (`بِالۡكٰ۪فِرِينَ`) is shifted slightly left (`dag-left`) between `ك` and `ف`.
   - **Ayah Number & Waqf Spacing**:
     - Keep `\u202F` before ayah numbers (`\u0660-\u0669`) so they stay close to their own ayah, and `\u2002` after waqf marks (`\u06D6-\u06DC`).
   - **General UI & Persistence**:
     - Clear Surah header frame, centered Basmala, Dark Mode (`dark-mode`), and `localStorage` persistence of page/mode/theme/zoom.

2. **Apply new fixes globally across all 604 pages**:
   - Fix rules at the font/renderer level (`renderLayerHtml`, `normalizeWarshText`, `*_nd`/`*_do`/`*_dag`/`*_waqf`) so they apply uniformly across the entire Mushaf, not just a single page.
   - Always bump `?v=N` on `@font-face` URLs after modifying any `.ttf` file and visually verify both the new fix AND the Basmala/Page 2 checklist in the browser before concluding.
