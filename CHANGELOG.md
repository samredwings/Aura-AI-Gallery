## 2026-12-31 — full repository re-audit and direct-main CI gates

- Reconciled the December 3–29 audit documents against current Android source, tests, the three GitHub Actions workflows and 45 tracked Markdown/HTML documents.
- Fixed Android Compose string-resource diff validation for direct pushes to main, comparing the pushed commit with the prior pushed SHA.
- Fixed the supply-chain workflow so direct pushes also generate a base SBOM/OSV scan and enforce dependency/license/vulnerability delta policy.
- Reconciled responsive navigation, Generation Intelligence keyframe indexing and NCNN runtime/model-delivery foundations in current documentation.
- Exact-head verification for these workflow changes runs separately; physical-device, live-provider, accessibility and signed-release acceptance remain open.

## 2026-12-16 — provider routing foundation

## 20 December 2026 — Cross-audit reliability fixes

- Preserved ONNX Runtime JNI class names through R8, disabled the Android telemetry initializer/process telemetry flag, and added minified APK DEX/manifest verification.
- Fixed native agent tool-result continuation across approval and rebuilt sessions safely after dismissal.
- Fixed Colab PiP rotation metadata and test fixtures, aligned video request limits, scoped the audio-mux contract and made AI Erase inpainting crop-based with lossless PNG output.
- Fixed legacy API 26–28 MediaStore write permissions, AI Erase review cleanup and operation-state persistence.
- Pinned native release toolchain packages, added Python media contract suites to release CI, moved R8 mapping files to private workflow artifacts, and expanded Java/native/PSS diagnostics.
- Added regression coverage. Physical-device, live-provider, outbound telemetry capture and signed-release acceptance remain open.

- Added a pure Android-domain AI provider routing policy with granular image/video capabilities, configured-state checks, local-first Auto routing, offline-only enforcement and per-job remote consent.
- Added focused JVM tests for local preference, remote consent, offline isolation, unsupported video capabilities and unconfigured providers.
- Extended the runtime architecture and roadmap to distinguish the routing foundation from the still-pending job lifecycle and editor integration.

## 2026-12-16

- Added an Android-first AI runtime architecture decision distinguishing LiteRT-LM chat, LiteRT vision inference, the existing NCNN runtime foundation, ONNX/LaMa editing and optional server-side LiteLLM routing.
- Documented the actual main-branch gap: NCNN is packaged and probed but has no registered models or user-facing inference session; LiteRT CompiledModel vision and an Aura-owned LiteLLM gateway are not yet implemented.
- Added staged implementation, privacy, model-license, remote-consent and Android device-acceptance gates.

# Changelog

## Angelic Gray UI Makeover & Adaptive Icon Pack (2026-12-12)

### Design System (`app/src/main/java/ai/sakana/aura/gallery/design/AuraDesignSystem.kt`)
- Replaced Royal Blue (`#4D7DFF`, `#356DFF`, `#91B0FF`) and flat black tokens with the **Ultra Instinct Angelic Gray** palette:
  - Foundations: `Void` (`#0B0D11`), `Surface1` (`#12151B`), `Surface2` (`#191D25`), `Surface3` (`#212630`)
  - Angelic Silver-Gray accents: `Safelight` (`#D6DEE9`), `AuraA` (`#C2CCDA`), `AuraB` (`#E5EAF2`), `InkOnAccent` (`#0D1117`)
  - Mixed high/low-opacity glass and veil layers: `GlassHigh`, `GlassMid`, `GlassLow`, `AngelicVeilHigh`, `AngelicVeilMid`, `AngelicVeilLow`, `Hairline`, `HairlineStrong`
  - Text contrast: `PaperFaint` (`#949DAC`) calibrated above 4.5:1 WCAG contrast on all dark surfaces.

### Adaptive App Icon Pack (`app/src/main/res/`)
- Replaced `drawable/ic_launcher_foreground.xml` with safe-zone-scaled `drawable/ic_launcher_foreground.png` (432×432).
- Added `drawable/ic_launcher_background.xml` (obsidian-navy radial gradient `#171D29` to `#0B0E14`) and `drawable/ic_launcher_monochrome.xml` for Android 13+ themed icons.
- Updated `mipmap-anydpi-v26/ic_launcher.xml` and `ic_launcher_round.xml`.
- Generated legacy launcher icons (`ic_launcher.png` and `ic_launcher_round.png`) for `mipmap-mdpi`, `mipmap-hdpi`, `mipmap-xhdpi`, `mipmap-xxhdpi`, and `mipmap-xxxhdpi`.
- Updated `values/colors.xml` (`launcher_background` `#0B0E14`) and `values/themes.xml` (`Theme.Material.NoActionBar`, dark `#0B0D11` window/navigation background).

### Living Aura Agent Orb (`presentation/FloatingAgentActions.kt`, `presentation/GalleryScreen.kt`)
- Styled the floating Agent entry point after `R.drawable.ic_launcher_foreground` inside a `62.dp` frosted obsidian-silver sphere.
- Added continuous levitation and breathing scale via `rememberInfiniteTransition`, plus free screen-wide dragging via `BoxWithConstraints` and `detectDragGestures`.
- Added **Ultra Instinct Mode** animation when `isThinking`, `isGeneratingResponse`, `isLoadingModel`, `isProcessingPendingActions`, or `isRetrying` is active (faster `Canvas` aura rotation, 4 swirling flame arcs, 5 orbiting light motes, and expanding shockwave ring).

### Navigation, Layout & Icon Containers
- **`GalleryScreen.kt` & `GalleryNavigationComponents.kt`:** Added missing **People**, **AI Sets**, and **Image Studio** entries to the `More` (`⋮`) `ModalBottomSheet` (all 10 destinations), fixed `AuraBottomBar` highlight state for `Destination.IMAGE_STUDIO`, and upgraded `SheetNavigationRow` with `40.dp` frosted icon containers and active pill states.
- **`values/strings.xml` & `values-ja/strings.xml`:** Added English and Japanese navigation string resources for `nav_people`, `nav_ai_sets`, and `nav_image_studio`.
- **`AuraExploreScreen.kt` & `GalleryCommonComponents.kt`:** Added `38.dp`–`44.dp` frosted icon boxes with hairline borders across Explore cards and `PageHeader` back buttons, rounded `MetricCard` (`18.dp`) and `InfoRule`/`ErrorRule` (`14.dp` with `IntrinsicSize.Min`), and improved small label legibility.
- **`MediaViewerScreen.kt` & `ImageStudioScreen.kt`:** Replaced remaining hardcoded colors with `AuraTokens`.

### Developer Audit & Smart Editor Drawer (Latest)
- **Bug & Navigation Audit (`GalleryScreen.kt`, `strings.xml`, `values-ja/strings.xml`):**
  - Wired `Destination.GENERATION`'s `ScreenErrorBoundary` `onRetry` callback to `viewModel::refresh` (previously an empty `{ }` lambda).
  - Added **Recently Deleted** (`nav_recently_deleted` / `nav_recently_deleted_subtitle`) to the `ModalBottomSheet` navigation drawer so users can reach Trash directly from the sheet.
  - Noted `FavouritesScreen.kt` (`FavouritesScreen`) is an unused composable (Favorites is handled via `LibraryFilter.FAVORITES` inside `LibraryScreen.kt`).
- **Smart Image Editor Redesign (`AuraEditorScreen.kt`):**
  - Adjusted preview/controls split from `0.58f/0.42f` to `0.65f/0.35f` for a larger live photo canvas.
  - Replaced `Color(0x99000000)` overlay badge with `AuraTokens.GlassHigh`.
  - Replaced tall `48.dp` mode buttons with a compact `34.dp` horizontal scrollable pill strip.
  - Replaced the 4 stacked `ToneSlider` rows in `EditorMode.ADJUST` with a single active `ToneSlider` + 1-tap `RESET` button, controlled by a horizontal sliding `EditorDrawerChip` bottom button drawer (`Brightness`, `Contrast`, `Saturation`, `Warmth`, `Presets`) with live value badges.
  - Hid `EditHistoryPanel` in `Adjust` mode unless `Presets` is toggled open.
- **Custom Animated Splash Screen (`MainActivity.kt`, `res/raw/aura_splash.mp4`, `res/drawable/aura_splash_still.png`, `res/values-v31/themes.xml`):**
  - Bundled a custom 5.4s animated Aura AI Gallery splash video (`R.raw.aura_splash`) and final-frame still fallback (`R.drawable.aura_splash_still`).
  - Implemented `AuraLaunchOverlay` using `TextureView` + `MediaPlayer` inside Compose `AnimatedVisibility` (tap-to-skip enabled, auto-fades cleanly into the Photos library on completion with zero extra Gradle dependencies).
