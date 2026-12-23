# Aura AI Gallery — Screenshot Fixes Review & Validation

**Review snapshot:** 24 December 2026  
**Branch:** `main`  
**Reviewed source SHA:** `24dc6912d9daedb135c54aee88b14b88a159b572`  
**Target SDK:** 36 · **Room schema:** 21

> **Evidence boundary:** This review validates source structure and implementation risks. It does not claim the screenshot fixes are already implemented. Visual acceptance still requires device screenshots and interaction tests. Android verification for the reviewed SHA was in progress at the time of review.

## 1. Verdict

The original ten-screen guide captures the right user outcomes, but is not yet a complete engineering contract. Three root causes are visible in current source:

1. **Crop gesture restart:** `FreeformCropPreviewOverlay` keys `pointerInput` with the changing crop selection. Each selection update can cancel/restart the pointer handler during a drag. The overlay only hit-tests four corners; it has no whole-box movement or edge resizing.
2. **Gallery action-bar placement:** Share/Favorite/Delete already exist in `LibraryScreen`, but the row is placed after `DateGroupedMediaGrid`, which occupies a full-size box/grid. The grid can consume the remaining height and push the action row outside the viewport.
3. **Video scrub performance:** every playhead update launches a new `MediaMetadataRetriever` frame extraction. Rapid scrubbing can cause excessive decoding and allow stale results to overwrite newer frames.

The Settings proposal needs one critical safety correction: current source has one Agent section and a separate Colab GPU section inside the same Settings screen, plus inactive cloud-backup placeholders. There is no literal “Cloud Integration” heading in this source snapshot.

## 2. Screen-by-screen review

### Screenshot 1 — Image editor
**Verdict: valid; specify insets more carefully.**
- Reduce visual button size, not the interactive hit region (keep at least 48dp).
- Target SDK 36 means Android 15+ edge-to-edge behavior must be expected. Handle status bar, cutout, navigation bar, IME and gesture insets.
- Assign inset ownership once at the scaffold/screen boundary. Do not apply `safeDrawing` repeatedly in nested elements.
- Test compact phones, both navigation modes, keyboard-open layouts and large font scale.

**Acceptance:** no primary action is obscured; tool switching retains edit state; screenshot tests cover compact and tall layouts.

### Screenshot 2 — Navigation
**Verdict: valid; do not add Back to root destinations indiscriminately.**
- Toolbar Back belongs on child destinations, editors, viewers and full-screen sheets—not necessarily root Library/Explore screens.
- Back priority: dismiss dialog/sheet, exit selection mode where appropriate, return to previous destination, then apply explicit root behavior.
- Use the navigation back stack as truth; align toolbar Back, system Back and predictive Back.
- Preserve viewer index, selection, edits and pending jobs; warn before discarding unsaved work.

**Acceptance:** a route matrix tests entry path, expected Back target, retained state and unsaved-work policy.

### Screenshot 3 — Aura Agent
**Verdict: valid; use one Agent state with multiple presentation modes.**
- Current media-viewer entry sets `viewing = null` and navigates to Agent, closing the viewer instead of overlaying chat.
- Render the same Agent conversation as a bubble, floating/minimizable panel or expanded sheet over Library, Viewer and Editor.
- Keep the image viewport unchanged behind the overlay; preserve selected media context and message history.
- Give chat an independent scroll container and IME-aware composer. Overlay dragging must not move the gallery or timeline.

**Acceptance:** open/minimize/restore does not create a new conversation, reset history or change viewer state.

### Screenshots 4–7 — Video Studio
**Verdict: valid; build the editor shell before individual tool polish.**

Current `VideoEditorScreen` is one vertically scrolling Column. Preview is a still frame extracted at the playhead; playhead and trim range are sliders; tools are a horizontal scrolling row.

**Layout contract**
- Top bar: Back, clip name, and only real undo/redo/export states.
- Preview: bounded persistent viewport; tool browsing never scrolls it away.
- Timeline: cached filmstrip, playhead, timestamp, trim in/out handles. Do not imply multitrack editing unless supported.
- Tool drawer: bounded independent vertical scroll. On narrow phones, prefer a collapsible lower drawer/sheet over a side rail that steals preview width.
- Switching tools preserves clip, playhead, trim range and job state.

**Scrubbing performance**
- Build a cached thumbnail filmstrip with stable time buckets and source-signature cache keys.
- While dragging, show a nearby cached thumbnail or throttled preview; decode exact frame after drag completes.
- Use latest-request-wins IDs so old decodes cannot overwrite the newest playhead.
- Decode off main thread; cancel obsolete work, release retrievers, cap cache memory and evict predictably.

**Do not invent controls.** Current operations include text remove/replace, light fix, restore, enhance, upscale, speed ramp, audio replacement and PIP overlay. Expose only operations backed by the actual pipeline. Do not label Trim/Split/Captions/Color as working until implementation, validation and export paths exist.

**Preserve:** process → preview full result → discard or save as new copy. Keep the original unchanged and retain Agent edit-job integration.

**Acceptance:** rapid-scrub/latest-wins tests, cache/resource lifecycle tests, independent drawer/timeline gestures, rotation/resume, and review/discard/save-new-copy tests.

### Screenshot 8 — Settings
**Verdict: valid; map the exact cloud box before removal.**

Current source has one `AURA AGENT` group and a separate `GOOGLE COLAB GPU` group inside the same Settings screen. It also has a Backup group with local backup plus Google Drive, MEGA and TeraBox placeholders. This snapshot does not prove there are two Agent destinations in the navigation graph.

- Use one Agent destination with subsections: Models & Compute, Behavior & Memory, Skills & Tools, Diagnostics/Resources.
- Move Colab URL/token and connection status under Agent → Models & Compute. Preserve encrypted storage and provider health behavior.
- Remove inactive Drive/MEGA/TeraBox placeholder rows and Wi-Fi-only/Auto Backup placeholders if those are the screenshot’s “Cloud Integration” box.
- Preserve Local Backup.
- If the screenshot’s box is the Colab card, remove it as a separate card but move its controls under Agent. Do not delete the provider.
- Collapse logs into one diagnostics destination/expandable section; avoid a box per log.
- Preserve preference keys, credentials and deep links. Visual consolidation should not require a Room migration.

**Critical dependency:** Video operations read Colab configuration through the Agent view model. Deleting Colab settings or credentials can break video workflows.

**Acceptance:** one Agent settings entry; no inactive cloud placeholders; local backup and Colab-backed video tools still work; secrets and preferences remain intact.

### Screenshot 9 — Gallery multi-select
**Verdict: fix placement first; add only actions supported by the media model.**

Current `LibraryScreen` already renders Share, Favorite and Delete when selection is non-empty. The row follows `DateGroupedMediaGrid`, whose full-size grid can consume the available height and push the row off-screen.

- Move actions into a real bottom-bar slot or bottom-anchored overlay. Give the grid `weight(1f)` or bottom content padding so the last row scrolls above the bar.
- Show selected count, clear/exit, Select all in current filtered scope, Share, Favorite/Unfavorite, Trash and More.
- Add “Add to album” using existing custom-album membership entities. Add references to originals; do not copy files.
- Do not offer “Move” or “Copy” until physical file operations, URI grants, MediaStore ownership and failure recovery are implemented.
- Define what happens when search/filter changes. Hidden selections must not be omitted from the displayed count/action payload.
- Preserve system trash approval and Recently Deleted recovery. Clear selection at the correct operation boundary.

**Acceptance:** action bar appears on first long-press; test 1/2/50 mixed items, select-all scope, filters, last-row scroll, share cancellation, trash cancellation and restore.

### Screenshot 10 — Crop tool
**Verdict: confirmed root cause; repair the gesture state machine.**

Current freeform overlay only hit-tests four corners and has no whole-box move or edge handles. More seriously, `pointerInput(sourceWidth, sourceHeight, selection)` uses the changing selection as a key. Compose cancels/restarts the handler when the key changes; this is a likely direct cause of interrupted movement.

**Required interaction model**
- Use stable `pointerInput` keys (source identity/dimensions and interaction mode); observe live callbacks through updated-state holders.
- On pointer down, snapshot the initial rectangle and select one mode: MOVE, LEFT, RIGHT, TOP, BOTTOM or one of four corners.
- Use explicit handle/edge hit thresholds. Inside selection starts MOVE. Outside handles/selection starts no crop drag; never choose the nearest corner from anywhere on screen.
- Compute updates from the drag-start rectangle plus pointer delta. MOVE preserves size and clamps the whole rectangle; edge/corner modes update only intended edges.
- Enforce minimum extent and aspect lock. Use normalized oriented-source coordinates; keep EXIF/rotation mapping identical in preview and export.
- Make invisible hit regions generous. Separate crop-box movement from image pan/zoom to avoid gesture competition.

**Acceptance:** geometry and Compose pointer-injection tests for move, four edges, four corners, fast drag, cancel, boundaries, aspect lock and rotations 0/90/180/270. Assert exported pixels match preview.

## 3. Corrections to the original guide

| Original direction | Stronger/corrected direction |
|---|---|
| Add bulk actions | Anchor the existing bar first; then add album and selection-scope actions. |
| Move/Copy media | Add to album using references; defer physical move/copy until fully implemented. |
| Merge Agent settings pages | Confirm the route graph; current source is one Agent group plus separate Colab group in one screen. |
| Remove Cloud Integration | Hide inactive placeholders; move active Colab controls under Agent. |
| Build full video timeline/toolbox | Start with cached filmstrip, playhead and trim range; show only working operations. |
| Apply safeDrawing everywhere | Define inset ownership once; handle system bars, cutout, IME and gestures without double padding. |
| Set all permissions | Request by feature; handle partial access/revocation; use Photo Picker/SAF for one-off imports. |

## 4. Reconcile uploaded audit baselines

The uploaded Full Build Audit identifies commit `2d6e4cf` (3 Dec 2026) and Room schema 12. The Premium Upgrade Blueprint describes Room v14 and proposes custom albums as a v15 change.

Reviewed current main is later: `24dc6912d9daedb135c54aee88b14b88a159b572`, Room schema 21, with custom-album entities and memberships already present. The reports remain useful for intent and historical findings, but their schema steps, issue statuses and file assumptions must not be applied blindly.

**Source-of-truth rule:** current main source and CI decide implementation truth; uploaded audits supply historical context and product direction. Recheck every old finding before reopening it.

## 5. Platform requirements to make explicit

### Edge-to-edge
- Target SDK 36; Android 15+ is edge-to-edge by default. Handle system bars, cutouts and keyboard insets.
- Use Material 3 Scaffold inset support or one explicit Compose WindowInsets layer.
- Do not fix obscured controls with arbitrary nested bottom padding.

References: [Compose WindowInsets](https://developer.android.com/develop/ui/compose/system/insets) · [Android 15 edge-to-edge](https://developer.android.com/about/versions/15/behavior-changes-15#edge-to-edge).

### Media permissions
- Keep API 33 image/video permissions and API 34+ `READ_MEDIA_VISUAL_USER_SELECTED` for full-gallery indexing.
- Re-check permission and MediaStore visibility on resume; users can switch between full and partial access in Settings.
- Use Photo Picker/SAF for one-off Agent attachments, audio tracks, overlay clips and imports that do not need library indexing.
- Partial/denied access must not look like an empty library or block unrelated features.

Reference: [Android Selected Photos Access](https://developer.android.com/about/versions/14/changes/partial-photo-video-access).

### Foreground work and notifications
- `POST_NOTIFICATIONS` is runtime-controlled on Android 13+. Denial should not itself prevent a valid foreground service from starting, though notification visibility differs.
- Verify merged manifest, actual service declaration, `android:foregroundServiceType` and matching permissions. A manifest permission alone does not make background work compliant.
- For target API 35+, `dataSync` and `mediaProcessing` foreground services have a six-hour-per-24-hour limit per type and require timeout handling. Android 16 also applies job quotas to jobs started from an FGS.
- Do not add `FOREGROUND_SERVICE_MEDIA_PROCESSING` unless a real service uses that type. Select WorkManager, user-initiated data transfer or an FGS according to the task.

References: [FGS timeouts](https://developer.android.com/develop/background-work/services/fgs/timeout) · [Android 15/16 FGS changes](https://developer.android.com/develop/background-work/services/fgs/changes) · [FGS types](https://developer.android.com/develop/background-work/services/fgs/service-types).

## 6. Stronger verification matrix

| Area | Automated tests | Device acceptance |
|---|---|---|
| Crop | Geometry bounds/minimum/ratio/rotation; pointer tests for move, edges, corners, cancel | All-direction drag, no jumps, clamp; output matches preview |
| Gallery | Selection reducer, filtered scope, mixed types, album membership, trash policy | 1/2/50 selected; bar visible; last row scroll; cancel/restore |
| Video | Latest-wins decode, cache keys/eviction, cancellation/release, trim bounds | Rapid scrub, drawer scroll, rotation, resume, preview/discard/save |
| Settings | Route, preference, encrypted credential and provider state | Colab video still works; local backup retained; placeholders gone |
| Agent | Shared conversation state and media-context binding | Open from viewer/editor; minimize/restore; keyboard/rotation |
| Navigation/insets | Back-stack and screenshot tests | Android 13–16; gesture/3-button; cutout; IME; TalkBack |
| Permissions | API 28/32/33/34+; full/partial/denied/revoked | Grant/deny/reselect in Settings/resume; correct fallback |

**Performance guardrails:** decode/export off main thread; stale async results never overwrite current state; bounded thumbnail cache; chunk large platform operations where required; every background job exposes progress, cancellation and recoverable errors.

## 7. Revised delivery sequence

1. **Patch confirmed defects:** crop pointer stability and movement modes; gallery action-bar anchoring; navigation/inset audit. Add tests that fail before the patch.
2. **Build Video Studio foundation:** persistent preview, cached filmstrip/latest-wins decoding, independent tool drawer; preserve review/save-new-copy lifecycle.
3. **Consolidate Settings and Agent:** one Agent state; providers/compute under Agent; hide inactive placeholders without deleting Colab or local backup.
4. **Premium polish and scale:** design tokens, accessibility, motion, localization, large-library performance and screenshot regression.
5. **Release evidence:** build/test exact HEAD; verify CI SHA, device matrix, APK/AAB, signing and hashes.

## 8. Definition of done

- Every screenshot issue maps to source file/composable, owner, test ID and acceptance condition.
- Root-cause tests fail before the patch and pass after it; screenshots alone cannot close functional defects.
- Every visible action has a real operation; no placeholder timeline/tool behavior.
- Original media stays unchanged until explicit review and save as new copy/version.
- Settings consolidation preserves credentials, Room data, provider functionality and preferences.
- Permission state is re-derived from Android after resume/revocation; requesting is not granting.
- Build, lint, unit, Compose UI and relevant instrumentation tests pass on the exact intended commit.
- GitHub verification for that exact main SHA is green before release; an earlier green SHA does not validate current HEAD.
- Commit directly to existing `main`; do not create feature branches for these changes.
