# Material TV Launcher — Design System (`design.md`)

Single source of truth for the UI across **Home**, **All apps**, **AI Assistant**, **Voice Assistant Overlay**, and **Screensaver**. Every screen is built with plain Android `View`s (no Compose, no Gradle) following **Material 3 Expressive** adapted for a 10-foot TV experience.

---

## 1. Canvas, Overscan & Screen Budget

- **Baseline viewport**: `960 × 540 dp` landscape TV canvas.
- **Overscan safe area**: `48 dp` left and right padding (`SIDE = 48` in `HomeActivity` and `TvControlActivity`; 5% horizontal safe margin). Top padding `32 dp`, bottom padding `24–28 dp`.
- **Single-screen fit**: Primary controls on a screen must fit within `540 dp` height without clipping or hiding buttons below the fold. Lists that can grow dynamically (Apps grid, OpenRouter model browser) scroll cleanly inside bounded containers with generous inner padding so focused scale animations never clip.
- **Target hardware budget**: Smooth at 60 fps on weak TVs (4 × Cortex-A73 @ 1.39 GHz, 2.4 GB RAM) with zero janky frames in `dumpsys gfxinfo`.

---

## 2. Dynamic Color System (`Palette.java`)

Colors come from `SchemeFidelity` (`material-color-utilities`) in dark mode, seeded from the focused app banner (`QuantizerCelebi` + `Score`), defaulting to `Palette.DEFAULT_SEED = 0xFF6750A4`. Any secondary Activity (`TvControlActivity`) or overlay (`MaterialVoiceSession`) inherits `HomeActivity.voicePalette()` (or the foreground app's seed).

### Color Role Pairing Rules

| Role | Intended Surface / Usage | Paired Ink |
|---|---|---|
| `surface` / `surfaceBright` | Page backdrop vertical-diagonal gradient (`TL_BR`: `surfaceBright → surface`) | `onSurface`, `onSurfaceVariant` |
| `container` | Floating dock (`0xB3` alpha), top-bar `ButtonGroup` strip (`0xE6`), cards (`0xCC` / `0xD9`), modal card (`100%`) | `onSurface`, `onSurfaceVariant` |
| `containerHigh` | Resting tiles, resting action pills, resting model rows, input field boxes, status pills | `onSurface`, `onSurfaceVariant` |
| `primary` | Selected nav/filter tab, primary CTA pill, active model row, progress active wave, focus shadow glow (`setOutlineSpotShadowColor`) | `onPrimary` |
| `primaryContainer` | Large decorative `CookieDrawable` background shape and `VoiceOrb` outer halo **only** | *(never pair `onSurface` text directly on `primaryContainer`)* |
| `inverseSurface` | **Any focused** button, nav tab, action pill, model row, or tile focus ring | `inverseOnSurface` |

### Hard Color Rules
1. **Never hard-code white or black for focus.** Always use `palette.inverseSurface` / `palette.inverseOnSurface`.
2. **Never use `primaryContainer` behind `onSurface` text.** In `SchemeFidelity`, `primaryContainer` can be bright; use `primary` + `onPrimary` for selected/active items, or `containerHigh` + `onSurface` with a `primary` stroke for positive callouts.
3. **Semantic accents**:
   - Positive / Online HDMI dot (`HomeActivity`): Material green tone 80 (`0xFF6DD58C`).
   - `FREE` model badge (`TvControlActivity`): adapts by row state — dark tonal green (`0xFF1D3E28` fill / `0xFF8BE2A3` ink) at rest, `0x1F146C2E` / `0xFF146C2E` on focused `inverseSurface`, `withAlpha(onPrimary, 0x22)` / `onPrimary` on active `primary`.
   - `PAID` model badge: `withAlpha(onSurfaceVariant, 0x22)` / `onSurfaceVariant` at rest, `withAlpha(inverseOnSurface, 0x16)` / `inverseOnSurface` when focused, `withAlpha(onPrimary, 0x22)` / `onPrimary` when active.
   - Error banner / inline validation: M3 dark error container (`0xFF5C1E1E` fill, `0x80FFB4AB` stroke, `0xFFFFDAD6` ink; inline modal error text `0xFFFFB4AB`).
4. **All color transitions cross-fade** using `Motion.FAST_EFFECTS` (150 ms) on focus/selection changes and `Motion.DEFAULT_EFFECTS` (200 ms) on palette retint.

---

## 3. Shape Scale (`Focus.java`, `CookieDrawable.java`)

Every corner radius comes from one shared scale in `Focus.java`:

| Token | Value | Where Used |
|---|---|---|
| `Focus.CARD` | `32 dp` | Controls card, Models card, Modal cards (Dock uses `40 dp` floating toolbar shell) |
| `Focus.MEDIA` | `20 dp` | 16:9 app tiles, Now Playing album art, model list rows, modal text inputs, inline banners |
| Focused media tighten | `× 0.62` (`20 dp → 12–14 dp`) | Tile cards (`20 × 0.62 = 12.4 dp`) and model rows (`20 → 14 dp`) tighten corners on focus |
| Focus ring | `3 dp` stroke, `6 dp` gap (`Focus.RING`, `Focus.STROKE`) | Concentric outer ring on app tiles (`cornerRadius = innerRadius + 6 dp`) |
| Pill | `999 dp` or `height / 2f` | Top-bar `ButtonGroup` (`30 dp` strip / `24 dp` tabs), Now Playing card (`height / 2f`), action pills, status pills, badges, `VoiceOrb` status pill |

- **Background & Loader Shapes (`CookieDrawable.java`)**: Use only Material 3 Expressive library shapes (`Cookie 4/6/7/9/12`, `Clover 4/8-leaf`, `Sunny`, `Soft burst`).
  - Backdrop `CookieDrawable`: `560 × 560 dp`, top-right (`0, -150 dp, -120 dp, 0`), `alpha = 0.45–0.55`, hardware-layered (`LAYER_TYPE_HARDWARE`).
  - `HomeActivity` morphs the backdrop shape per focused app and drifts at `3°/sec`.

---

## 4. Typography (`assets/fonts/GoogleSansFlex.ttf`)

- **Family**: `GoogleSansFlex.ttf`, always with **`'ROND' 0`** (never rounded terminals). Fallback: `sans-serif`.
- **Optical size (`opsz`)**: `48` for display sizes (`>= 34 sp`: Home focus title, Home clock, AI Assistant title, Screensaver clock); `24` for all UI text (`11–22 sp`).
- **Display Scale**:
  - Screensaver clock: `160 sp`, `wght 300`, `opsz 48`
  - Home focused app title: `64 sp`, `wght 820` (lands at `560` and settles to `740`–`820`), `opsz 48`, `'liga' 0, 'clig' 0, 'dlig' 0`
  - Home clock: `46 sp`, `wght 250–430` by time of day (swells `+320 → base` on minute change), `opsz 48`
  - Page title (`All apps`, `AI Assistant`): `34 sp`, `wght 760`, `opsz 48`, `includeFontPadding(false)`
- **UI Scale (`opsz 24`)**:
  - Overlay status / Modal title: `22 sp`, `wght 560–700`
  - Card section header: `18 sp`, `wght 700`
  - Primary row / Now Playing title: `15–16 sp`, `wght 650–760`
  - Navigation tabs / Action pills: `14–15 sp`, `wght 600–650`
  - Subtitles / Body copy / Hints: `14 sp`, `wght 450–500`
  - Secondary row text / Test banner: `12–13 sp`, `wght 450–500`
  - Overlines & micro-badges (`NOW PLAYING`, `ACTIVE MODEL`, `FREE`/`PAID`): `11–12 sp`, `wght 760`, `letterSpacing 0.08–0.20`

---

## 5. Motion & Lifecycle (`Motion.java`)

Only the four M3 Expressive fallback curves in `Motion.java` are allowed on interactive UI:

| Curve | Interpolator | Duration | Use For |
|---|---|---|---|
| `FAST_SPATIAL` | `PathInterpolator(0.42f, 1.67f, 0.21f, 0.90f)` | `350 ms` | Focus scale, corner tightening, small shape/dot pops |
| `DEFAULT_SPATIAL` | `PathInterpolator(0.38f, 1.21f, 0.22f, 1.00f)` | `500 ms` | Larger movements: title entrance, neighbor dock shift, modal entrance, `VoiceOrb` entrance, `CookieDrawable` morph |
| `FAST_EFFECTS` | `PathInterpolator(0.31f, 0.94f, 0.34f, 1.00f)` | `150 ms` | Focus fill/opacity fades, shadow Z transitions, status text changes |
| `DEFAULT_EFFECTS` | `PathInterpolator(0.34f, 0.80f, 0.34f, 1.00f)` | `200 ms` | Palette retint cross-fades, scrim fades |

- **Lifecycle rule**: Every animation loop and running `ValueAnimator` (`ButtonGroup.stopAnimations()`, `TvControlActivity.stopAnimations()`, `HomeActivity` drift/color animators) **must stop in `onPause()`** and resume only while the window is visible (`onResume()`). `VoiceOrb` and `WavyProgress` / `EqualizerBadge` invalidate via `postInvalidateOnAnimation()` only while `isShown()` and active.

---

## 6. Shared Components & TV Focus Patterns

1. **Top-bar Strip (`ButtonGroup.java`)**:
   - Used identically on `HomeActivity` (`Home`, `Apps`, `AI`, `Settings`) and `TvControlActivity` (`Recommended`, `Free`, `Paid`, `Custom`).
   - Geometry: `30 dp` outer radius, `5 dp` padding, `4 dp` gap between tabs, `24 dp` tab radius.
   - Selectable tabs show `primary`/`onPrimary`; non-selectable action tabs stay transparent at rest; focused tabs scale `1.05x` (`FAST_SPATIAL`) and fill with `inverseSurface`/`inverseOnSurface` (`FAST_EFFECTS`).
2. **Focus & Clipping Prevention**:
   - Every container holding scalable focusable children must set `setClipChildren(false)` and `setClipToPadding(false)`.
   - Scrollable lists (`modelList` in `TvControlActivity`) must maintain at least `10 dp` horizontal padding so `1.03x` focus scaling and `palette.primary` elevation shadows never clip against `ScrollView` bounds.
   - Updating selection inside a list (e.g. picking a model in `TvControlActivity`) must update row state in-place rather than rebuilding the list or resetting scroll, preserving D-pad focus.
3. **16:9 App & HDMI Tiles (`HomeActivity`)**:
   - Six dock tiles fill the canvas width dynamically (`tileDp` computed from `screenDp`, `SIDE`, `DOCK_PAD`, `SCROLL_PAD`, `GAP`, `RING`). Five-column grid on `All apps`.
   - Focus: `1.10x` scale, `14 dp` `translationZ` with `palette.primary` spot/ambient shadow, `3 dp` `inverseSurface` ring `6 dp` outside, neighbors shift `±8 dp`.
   - Status marks (`EqualizerBadge`, green HDMI dot) sit **under** the tile in a fixed `32 dp` caption row, never overlapping banner artwork.
4. **Action Pills & List Rows (`TvControlActivity`)**:
   - Action pills: full pill (`999 dp`), `1.04x` scale on focus, `6 dp` `translationZ` with `palette.primary` shadow, `inverseSurface`/`inverseOnSurface` on focus.
   - Model rows: `20 dp → 14 dp` corner tighten on focus, `1.03x` scale, `8 dp` `translationZ` with `palette.primary` shadow. Live OpenRouter catalogs paginate in slices of `40` with an inline `"Filter"` modal and `"Show more"` pill.
5. **Modals (Replacing System `AlertDialog`)**:
   - Never use unstyled `android.app.AlertDialog`. Render an in-window modal scrim (`withAlpha(palette.surface, 0xD9)`) over a `460 dp`-wide `Focus.CARD` (`32 dp`) `palette.container` card with `1 dp` outline, blocking background D-pad focus (`FOCUS_BLOCK_DESCENDANTS`) while open, supporting Back-key dismissal, returning focus to the triggering view, and setting `FLAG_SECURE` while secret key entry is open.
6. **Now Playing & Voice Overlay**:
   - Now Playing (`HomeActivity`): `380 dp` wide pill (`height / 2f`), `64 dp` `20 dp`-rounded art, `WavyProgress`, `52 dp` circular Play/Pause button (`1.12x` focus).
   - Assistant (`MaterialVoiceSession`): bottom gradient scrim (`palette.surface`), `128 dp` morphing `VoiceOrb`, full-pill status (`containerHigh`), `520 dp` max width, zero screen capture (`SHOW_WITH_ASSIST | SHOW_WITH_SCREENSHOT` disabled).
7. **Screensaver (`Screensaver`, `ShapeScene`)**:
   - Time-of-day sky keyframes (`SKY`) generating rounded `ShapeScene` shapes right of 40% width with a left `0.6f` readability scrim, `160 sp` clock shifting position every minute to prevent burn-in, and hourly `2400 ms` crossfades.

---

## 7. Pre-Merge UI Checklist

Before merging any UI change, verify:
- [ ] All colors come from `Palette` roles (no hard-coded white/black focus, no `onSurface` text on `primaryContainer`).
- [ ] Corner radii use `Focus.CARD` (`32 dp`), `Focus.MEDIA` (`20 dp`), or pill (`999 dp` / `height / 2f`).
- [ ] Motion uses `Motion.FAST_SPATIAL` / `DEFAULT_SPATIAL` / `FAST_EFFECTS` / `DEFAULT_EFFECTS`, and animations stop in `onPause()`.
- [ ] Typography uses `GoogleSansFlex.ttf` with `'ROND' 0` and `opsz` `24` (UI) or `48` (display).
- [ ] Screen fits `960 × 540 dp` with `48 dp` side overscan margins, full D-pad reachability, no clipped focus rings/scales, and no system `AlertDialog`s.
