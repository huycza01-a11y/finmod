# Engineering Checkpoint — Zalo Liquid Glass Dock Symmetry, Chat Header/Call Buttons & Liquid Glass Chat Bubbles

- **Date:** `2026-12-11`
- **Branch:** `dev` (based on `main` at `bc9b70e`; `main` untouched)
- **Scope:** Fix three visual and rendering defects reported on Zalo's Liquid Glass UI across Light and Dark modes:
  1. Concentric equal-slot tab & selection-capsule symmetry on the 75%-compact Liquid Glass bottom navigation dock (`GlassTabIndicator`, `LiquidGlassDialog`, `LiquidGlassNav`).
  2. Chat screen header title/subtitle spacing, non-mutating header discovery & compound-drawable Audio/Video Call icon tinting, composer Gallery alignment clamp, and GPU blur + edge reflection (`ChatScreenGlass`, `LiquidGlassNav`, `AuroraGraphics`, `PrismOpticsRenderer`).
  3. Live translucent Liquid Glass chat message bubbles via canvas draw-time interception (`ZaloSharedAnchors`, `CustomChatTextColorPatch`, `ChatScreenGlassPatch`, `ChatTextColor`, `ChatBubbleGlass`, `ZaxorPrefs`, `ZaxorSettingsPage`).

---

## 1. Verified Root Causes (From Screenshots & Source Inspection)

1. **Unbalanced Bottom Navigation Dock (`GlassTabIndicator` & `LiquidGlassDialog`):**
   - `updateDockIcons()` centered the 4 minimalist dock icons inside equal-width slots (`184.5px` on the `768px` dock), whereas `GlassTabIndicator.step()`, `holdRelease()`, and `tabAt()` still anchored the floating `drop` capsule to Zalo's asymmetric `CustomMainTab` child width (`1.7x` wide on the selected tab, e.g., `228px` wide at `x = 148..376` with center `262px` vs icon center `223.5px`).
   - `GlassTabIndicator` and `LiquidGlassNav.id()` also called `getIdentifier(..., getPackageName())` without `"com.zing.zalo"` fallback on clone packages, and `scaleSelectedIcons()` + `updateDockIcons()` did not account for scaled visual extents or equal slot margins in `LiquidGlassDialog.FakeTabBar` (`SELECTED_WEIGHT = 1.7f`).
2. **Chat Header Text Clipping, Phantom Circle Over Call Area, Displaced Composer Gallery & Unblurred Halo (`ChatScreenGlass`, `AuroraGraphics`, `PrismOpticsRenderer`):**
   - `ChatScreenGlass` previously invoked `ZdsActionBar`'s lazy getter `headerButton(header, "getTrailingButton")` and `getLeadingButton()`. Calling `ZdsActionBar.getTrailingButton()` instantiated an unused empty `48dp` `Button` in the middle of the chat header, squeezing `actionbar_txtTitle` / `actionbar_txtSubTitle`, floating a phantom glass circle over the call controls, and producing `rawShift = -226px` that dragged the composer Gallery button into `"Tin nhắn"`.
   - Zalo's Audio/Video Call buttons (`com.zing.zalo.ui.chat.actionbar.ChatViewActionBarButton`) extend `TextView` with their icons stored in compound drawables (`getCompoundDrawablesRelative()[0]` / `getCompoundDrawables()[0]`) rather than an `ImageView`, so `SearchScreenGlass.tintButton` missed Light-Mode call icon tinting.
   - `AuroraGraphics.isGpuBlurOperational()` attached `RenderEffect.createBlurEffect(...)` directly to `HardwareRenderer`'s root node and used 4-argument `ImageReader.newInstance(...)` without `HardwareBuffer.USAGE_CPU_READ_OFTEN | USAGE_GPU_COLOR_OUTPUT` (`0x203L`), returning `false` on HyperOS/Android 15+ and caching unblurred rendering (`hwBlur = false`). Hard `clamp()` in `PrismOpticsRenderer` also caused vertical edge-streaking on bright top pixels.
3. **Opaque Canvas-Drawn Chat Bubbles (`ChatBubbleGlass` & `ChatTextColor`):**
   - Zalo's `ChatRow` renders message bubbles directly via an obfuscated `Drawable` subclass inside `(Canvas, I, I, I, I)V` (not standard `NinePatchDrawable` / `GradientDrawable` child backgrounds), and `Field.set` replacement cannot override an incompatible drawable field type cleanly.
   - Intercepting inside `ZaloChatBubbleDrawAnchor` -> `ChatTextColor.drawBubble(row, bubble, canvas)` allows live zero-allocation `ChatBubbleGlass.drawLiquidGlassBubble` rendering while preserving transparent stickers/bare emojis (`isTransparentFill(savedFill)`), custom per-side colors, and `Patch.ownerOf("app.zaxor.extension.zalo.appearance.ChatTextColor", "drawBubble") == Patch.CUSTOM_CHAT_TEXT_COLOR`.

---

## 2. Implemented Changes

- **Dock Alignment & Preview Dialog:**
  - [`GlassTabIndicator.java`](../extensions/zalo/src/main/java/app/zaxor/extension/zalo/navigation/GlassTabIndicator.java): Added `computeSlotWidth`, `computeSlotCenterX`, `resolveSelectedTabPosition`, and `resolveTabIndexAt`; unified `step()`, `updateDockIcons()`, `holdRelease()`, and `tabAt()` on equal slots inside concentric `5dp` (`padY`) dock margins, scale-aware icon centering, and `"com.zing.zalo"` resource fallback.
  - [`LiquidGlassDialog.java`](../extensions/zalo/src/main/java/app/zaxor/extension/zalo/navigation/LiquidGlassDialog.java): Updated `FakeTabBar` to equal `1f` layout weights, `5dp` horizontal padding, selected state tracking, and centered icon-only `FakeTab` scaling (`20dp -> 24dp`).
  - [`LiquidGlassNav.java`](../extensions/zalo/src/main/java/app/zaxor/extension/zalo/navigation/LiquidGlassNav.java): Enabled `setAdaptiveLens(true)` on header glass views and added `"com.zing.zalo"` fallback in `id()`.
- **Chat Header, Call Buttons, Composer & GPU Prism Blur:**
  - [`ChatScreenGlass.java`](../extensions/zalo/src/main/java/app/zaxor/extension/zalo/navigation/ChatScreenGlass.java): Replaced lazy `ZdsActionBar` getter calls with non-mutating resolvers (`findChatHeaderBackButton`, `findChatHeaderTitle`, `findChatHeaderSubtitle`, `collectChatHeaderActions`, `findHeaderRightButton`), widened `collectChatHeaderActions` scan to `>= 40%` header width, added idempotent `14dp` start + `4dp` end `applyHeaderTitleInset` / `restoreHeaderInsets`, added compound-drawable `tintChatIcon` + shadow-layer stripping in `styleHeaderForegrounds`, clamped composer right shift (`clampComposerRightShift`, `±12dp`), enabled `setAdaptiveLens(true)` on `GlassStrip` pieces, set header pill height to `42dp`, invalidated bubble rows during `refreshAll()`, and added `"com.zing.zalo"` fallback in `find()`.
  - [`AuroraGraphics.java`](../shared-ui/src/main/java/app/zaxor/aurora/AuroraGraphics.java): Rebuilt `isGpuBlurOperational()` using a parent `rootNode` drawing a child `RenderNode` with `setRenderEffect`, reflective 5-arg `ImageReader.newInstance(..., 0x203L)` with 4-arg fallback, and up to 8 `acquireLatestImage()` polls (`1ms` sleep) with safe transient-stop handling.
  - [`PrismOpticsRenderer.java`](../extensions/zalo/src/main/java/app/zaxor/extension/zalo/navigation/liquidglass/PrismOpticsRenderer.java): Added `mirrorUv` edge reflection, `uFallbackBlur` 9-tap Vogel-disk fallback blur when `hwBlurActive == 0f`, and `hwBlurActive` inside `OpticalFrame.fingerprint()`.
- **Liquid Glass Chat Bubbles:**
  - [`ZaloSharedAnchors.kt`](../patches/src/main/kotlin/app/zaxor/patches/zalo/ZaloSharedAnchors.kt), [`CustomChatTextColorPatch.kt`](../patches/src/main/kotlin/app/zaxor/patches/zalo/CustomChatTextColorPatch.kt), [`ChatScreenGlassPatch.kt`](../patches/src/main/kotlin/app/zaxor/patches/zalo/ChatScreenGlassPatch.kt): Extracted idempotent per-package `ZaloChatBubbleDrawAnchor.installOnce()` so both `Custom chat text color` and `Chat screen glass` share the `ChatRow` bubble draw hook without double-patching.
  - [`ChatTextColor.java`](../extensions/zalo/src/main/java/app/zaxor/extension/zalo/appearance/ChatTextColor.java) & [`ChatBubbleGlass.java`](../extensions/zalo/src/main/java/app/zaxor/extension/zalo/navigation/ChatBubbleGlass.java): Routed opaque chat bubbles to zero-allocation `ChatBubbleGlass.drawLiquidGlassBubble(...)` backed by a 24-slot thread-local `RenderScratch` + `CachedBubbleStyle` ring cache (vertical translucent fill gradient, diagonal specular sheen, top Fresnel caustic stroke, Cauchy cyan-violet rim dispersion, `GlassConfig` & Soft Blur aware), defaulting `CHAT_BUBBLE_GLASS` to `true` in [`ZaxorPrefs.java`](../extensions/zalo/src/main/java/app/zaxor/extension/zalo/settings/ZaxorPrefs.java) and [`ZaxorSettingsPage.java`](../extensions/zalo/src/main/java/app/zaxor/extension/zalo/settings/ZaxorSettingsPage.java).
- **Regression Tests Added:**
  - [`GlassConfigTest.java`](../extensions/zalo/src/test/java/app/zaxor/extension/zalo/navigation/GlassConfigTest.java) (`equalDockSlotsCenterTabsAndTrackWeightedOrSelectedTabs`)
  - [`ChatScreenGlassTest.java`](../extensions/zalo/src/test/java/app/zaxor/extension/zalo/navigation/ChatScreenGlassTest.java) (`composerRightShiftClampsAgainstPhantomHeaderOffsets`)
  - [`ChatViewActionBarButton.java`](../extensions/zalo/src/test/java/com/zing/zalo/ui/chat/actionbar/ChatViewActionBarButton.java) & [`ChatScreenGlassElevationRobolectricTest.java`](../extensions/zalo/src/test/java/app/zaxor/extension/zalo/navigation/ChatScreenGlassElevationRobolectricTest.java) (`chatHeaderResolversNeverInvokeLazyZdsActionBarGettersAndTintCompoundCallButtons`)
  - [`ChatBubbleGlassTest.java`](../extensions/zalo/src/test/java/app/zaxor/extension/zalo/navigation/ChatBubbleGlassTest.java) (`configuredBubbleFillScalesWithPresetSoftBlurAndCustomRgb`)
  - [`ZaloPrismGlassTest.java`](../extensions/zalo/src/test/java/app/zaxor/extension/zalo/navigation/liquidglass/ZaloPrismGlassTest.java) (`uFallbackBlur`, `mirrorUv(`, `hwBlurActive` fingerprint equality check)

---

## 3. Verification Matrix (Rule 17 Honest Statuses)

| Check | Status | Details |
| :--- | :---: | :--- |
| Full Gradle Suite (`./gradlew test :patches:buildAndroid :patches:checkAndroidApi :patches:generatePatchesList --no-daemon`) | `PASS` | `210` tasks (`165` executed, `45` cached), `BUILD SUCCESSFUL`; built `patches/build/libs/patches-1.98.0.mpp` (`11,395,170` B) |
| Unit, Sync, Bridge & SDK 35 Robolectric Tests | `PASS` | `757` tests total, `0` failed, `0` skipped (`GlassConfigTest`, `ChatScreenGlassTest`, `ChatScreenGlassElevationRobolectricTest`, `ChatBubbleGlassTest`, `ZaloPrismGlassTest`, `ChatTextColorTest`, `PatchTest`, `ZaloExtensionSyncTest`, `ExtensionBridgeVerificationTest`, `AuroraDesignSystemTest`) |
| AnimalSniffer API 26 (`:patches:checkAndroidApi`) | `PASS` | `0` undefined Android API < 26 references in D8-desugared bundle |
| Static, Security, Bytecode, Return-Hook & Provenance Gates | `PASS` | `portfolio_quality_gate --strict-warnings` (`805` prod files, `0` blockers, `0` warnings), `localization_quality_gate --strict` (`248` locales / `50,592` strings, `0` errors), `bytecode_safety_gate --strict` (`HIGH=0`), `verify_return_hooks_audit --strict` (`0` unguarded HIGH), `provenance_attribution_gate --strict` (`MODIFIED_BY=0`, `0` errors), `aurora_performance_gate` (`PASS`), `support_center_gate --strict`, `feature_gap_gate --strict`, `translation_review_gate`, `portfolio_compatibility_report`, `audit_overlays` (`modules=4`, `risky=0`), `node --check scripts/upstream_version_watch.mjs`, plus all 7 Python CI test suites |
| Live Patched Zalo APK Rendering on Physical Device (`com.zing.zalo`) | `REAL_DEVICE_TEST_REQUIRED` | `adb devices -l` returned 0 attached devices and no stock Zalo `APKM` is staged in this VM; visual verification of dock symmetry, Light/Dark chat header & call buttons, GPU blur, and translucent bubbles requires patching stock Zalo APK and installing on a physical device |
