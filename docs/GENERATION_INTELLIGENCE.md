# Aura Generation Intelligence

**Status (31 December 2026):** The user-facing workflow includes bounded PNG generator-metadata import with explicit trust, user-managed fictional-character groups, manually confirmed lineage/relationships and Smart Collections. Room v21 retains this feature alongside later gallery features. A bounded, user-triggered video keyframe scene-feature index is implemented (see the M6 addendum below). Automatic fictional-character recognition, changed-face matching and cross-video character continuity are not implemented.
**Scope:** Local organization of generated images and videos whose visible faces or appearance may change across variations.
**Product rule:** Keep personal-photo face recognition separate from fictional-character and generation-lineage matching.

## 1. Problem and product goal

Generated media does not behave like a conventional personal photo library. A fictional visual character may have a changed face, hairstyle, outfit, pose, camera angle, rendering style, or scene across generations. A face-identity model alone will split those images incorrectly, while broad scene similarity can mistake two unrelated characters in the same visual style for one character.

Aura should therefore organize generated media using several independent relationships:

- **Same character:** a candidate or user-confirmed relationship between fictional visual subjects; it is not a real-person identity claim.
- **Same generation job:** outputs associated with one known generation request.
- **Derived from:** an output with a known parent image or video.
- **Visually similar:** similar composition, pose, outfit, style, or scene; not identity proof.
- **Same scene:** related environment or background.
- **Continuation of:** successive images or shots that appear to belong to one capture/generation sequence.
- **Video frame of:** a sampled keyframe belongs to a parent video.

The two matching systems share the media catalogue and relationship storage, but do not share identity embeddings or identity decisions.

## 2. Separate intelligence pipelines

### 2.1 Personal Photo Recognition

This remains the existing M2 implementation:

- ML Kit face detection and SFace ONNX embeddings support repeated-person suggestions for real personal media.
- MobileNet V3 scene embeddings support broad visual similarity and scene suggestions.
- People groups and AI Sets remain user-reviewable and reversible.
- A face embedding or candidate cluster is not a verified real-world identity.

### 2.2 Generation Intelligence

This is a separate staged feature:

1. Read trusted Aura generation-job records or supported embedded metadata when available.
2. Record normalized generation provenance and parent/variation lineage.
3. Extract a dedicated, versioned visual descriptor for generated assets and selected video keyframes when a suitable model is selected and tested.
4. Suggest typed media relationships using multiple evidence sources.
5. Let users create fictional-character groups, confirm matches, split incorrect groups, and remove members.
6. Present the results as Smart Collections rather than storage-folder albums.

Do not use SFace person embeddings as the deciding signal for fictional-character continuity. Do not claim that general scene embeddings prove the same character. A face-changing character match requires a dedicated model evaluated on representative changed-face pairs and user correction controls.

## 3. Evidence priority and matching behavior

Use the strongest available evidence first:

1. **Aura-recorded lineage:** a known parent media item or job ID created by Aura.
2. **Supported embedded metadata:** parsed generator/model/seed/workflow fields with an explicit trust label.
3. **User-managed references:** user-selected reference images and confirmed character membership.
4. **Dedicated visual features:** a future versioned character/subject descriptor evaluated on face-changed variations.
5. **Supporting context:** pose, clothing, composition, camera angle, scene, timestamp and style.

Prompt similarity, seed similarity, a shared model, or similar style alone must not auto-confirm a character relationship. Seeds are provider-specific and can be absent or reused. Export/re-encoding can strip metadata. Embedded metadata is untrusted input until validated and must never be treated as cryptographic proof.

### Relationship evidence semantics

- `PROVENANCE` means the relationship is supported by a recorded parent/job/metadata relationship.
- `VISUAL_MODEL` means a named, versioned visual model produced the evidence.
- `HEURISTIC` means capture-time, perceptual-hash, scene or other deterministic context was used.
- `USER` means the user explicitly confirmed or created the relationship.

`confidenceScore` is a bounded raw score (0..1) for sorting/filtering. It is not a calibrated probability or a user-facing accuracy percentage. A `SUGGESTED` relationship must remain separate from `CONFIRMED` and `REJECTED` review states.

Symmetric relationship kinds should be normalized to a canonical endpoint order by the domain layer before persistence. Directional kinds such as `DERIVED_FROM`, `CONTINUATION_OF`, and `VIDEO_FRAME_OF` retain their direction.

## 4. Room v12 persistence foundation

Room v12 preserves every v11 table and adds five tables. Room v14 later adds one independent reference-link table. New relationships use `media_items.id` as the stable local row reference; source media remains in MediaStore and is not copied into a new storage hierarchy.

| Table | Purpose |
|---|---|
| `generation_provenance` | One normalized local provenance record per media item: origin kind, provider/model/job, optional parent, optional prompt/hash/seed, trust label and extraction time. |
| `media_relationships` | Typed evidence edges with evidence source, raw score, algorithm version, review state and timestamps. |
| `generation_characters` | User-named fictional-character profiles, separate from personal `person_clusters`. |
| `generation_character_members` | Explicit or confirmed membership linking media items to a fictional-character profile. |
| `generation_visual_features` | Model-versioned visual descriptors for an asset/subject/keyframe; these are not face-identity vectors. |
| `generation_character_references` (v14) | User-selected primary/supporting image links for a character; references must already be confirmed character members and must point to still images. The source media stays in place. |

Foreign-key deletion behavior is deliberate: deleting a media row removes dependent memberships, features and relationship edges; a provenance parent or character cover is set to null when that parent/cover media is deleted. The generation asset's own provenance row is removed with the asset. The user-facing app must still honor recoverable trash and must not delete files merely because an index row is removed.

Migration `MIGRATION_11_12` is additive. The v7 historical snapshot remains unchanged. The Generation Intelligence persistence was introduced in schema v12 and extended in v14 with user-selected character reference links; later Room migrations added unrelated app features. The current Room database is v21, exported at `app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/21.json`. The v12 and v14 exports remain historical migration snapshots.

### Data minimization

- Raw prompts are optional. Prefer a local hash when the prompt text is not needed for the feature.
- Do not log prompts, raw metadata payloads, image crops, video frames, embeddings, content URIs or private filenames.
- Keep metadata trust explicit: `UNVERIFIED`, `USER_CONFIRMED`, or `AURA_RECORDED`.
- Do not store arbitrary embedded JSON blobs as trusted instructions or executable workflow content.

## 5. Video strategy

The current M2 video analyzer samples at most three evenly spaced frames and averages scene vectors. That remains the lightweight scene-index baseline; it is not a character-continuity engine.

A future generation-video pipeline should:

- Analyze the parent video without creating user-visible fake gallery images for every frame.
- Use bounded, configurable keyframe sampling and scene-change detection.
- Store keyframe time offsets and model-versioned features under the parent media item.
- Link a keyframe with `VIDEO_FRAME_OF` and relate separate clips only through separate evidence edges.
- Apply file-size, duration, frame-count, decode-time, memory and thermal budgets.
- Skip unsupported/oversized media with a visible reason and no retry loop.

Do not extract every frame from long videos on a lower-memory phone.

## 6. Smart Collections experience

The target Albums experience becomes virtual, AI-managed collections rather than a folder browser:

- **People:** personal-photo repeated-person groups from M2.
- **Characters:** user-managed fictional-character groups from Generation Intelligence.
- **Generation Sets:** known job, parent image and variation families.
- **Similar Shots:** visually related compositions and variations.
- **Moments:** event/scene groupings, not necessarily continuation sequences.
- **Video Sequences:** parent videos, selected keyframes and related clips.

Use filters for images, videos and both. Offer grid, sequence, timeline and lineage views where appropriate. Smart collection membership is metadata; it does not move or duplicate original files. The UI should show suggestions separately from user-confirmed collections and make merge/split/remove operations reversible.

## 7. Privacy and sensitive media

- Keep generation metadata, visual descriptors and matching local by default.
- Never upload private images, videos, prompts, face features or generation descriptors for recognition.
- Do not use the feature to identify real people, search the internet for a person, or infer consent from visual content.
- Fictional character grouping must remain distinct from real-person face recognition.
- Provide controls to exclude assets, hide sensitive collections, clear descriptors/provenance indexes, and correct or remove groups.
- Deleting an index or collection must not imply deleting the original media file.
- Room/embedding locality is not by itself proof of encryption at rest. A separate audit must verify database, cache, thumbnail and backup encryption before the product claims full at-rest encryption.

## 8. Device and scheduling constraints

The project has a 6 GB Realme C71 / UNISOC T7250 planning target, but no Generation Intelligence model has been validated on that device. Do not infer compatibility from the existing Qwen or LaMa RAM floors.

- Start with metadata-only indexing and reuse existing scene features where semantically appropriate.
- Run one heavy visual-analysis task at a time.
- Use WorkManager batches with cancellation, resumability and source-fingerprint invalidation.
- Pause or throttle analysis during editing, chat inference or video playback.
- Decode bounded thumbnails/crops; never retain batches of full-resolution bitmaps.
- Measure peak memory, thermal behavior, battery and latency on physical target devices.
- Select a dedicated model only after benchmark and license/provenance review.

## 9. Current implementation status

**Implemented in this build:**

- Room v12 entities and DAO for provenance, typed media relationships, fictional-character profiles/memberships and versioned generation visual features; additive v11→v12 migration remains unchanged.
- A repository boundary validates user-created character names, IDs, allowed relationship/evidence states and bounded metadata; symmetric relation endpoints are canonicalized and directional lineage stays directional.
- PNG metadata reader supports `tEXt` and uncompressed `iTXt` chunks before `IDAT`. It recognizes Automatic1111's `parameters` field and ComfyUI's `prompt` graph field. Input, chunk count and metadata size are bounded. Other formats, JPEG EXIF, sidecars and arbitrary workflow formats are not supported.
- ComfyUI parsing extracts only allowlisted model, sampler-seed and text-node scalar fields. Automatic1111 parsing reads the basic `Model` and `Seed` fields. Optional prompt text is SHA-256 hashed in memory and discarded; raw prompt/workflow JSON is not persisted or logged.
- All imported generator metadata is `UNVERIFIED`. The user can explicitly confirm the extracted fields. Re-importing changed fields resets trust to `UNVERIFIED`; an unchanged confirmed record stays confirmed. Aura-recorded trust is not overwritten by an embedded metadata import.
- User-facing Characters tab supports create, rename, delete, add media and remove membership. Membership is explicit and stored separately from personal-photo People groups.
- User-selected character references are persisted separately from membership. Only a user-confirmed still-image member can be marked as a supporting or primary reference. A character has at most one primary reference; promoting another reference demotes the previous primary atomically. Removing a reference leaves membership and the original asset intact; removing membership deletes its reference link in the same transaction. This is a curated input for future descriptors, not an automatic character match.
- User-facing Lineage tab supports manual `DERIVED_FROM`, `CONTINUATION_OF`, `SAME_GENERATION_JOB`, `SAME_CHARACTER`, `VISUALLY_SIMILAR` and `SAME_SCENE` links. These are written as `USER` evidence and `CONFIRMED`, with directional or canonical endpoints handled by domain rules. The view can filter and review suggestions if present.
- Smart Collections entry points exist in Albums and Explore with category views for People, Characters, Generation Sets, Similar Shots, Moments, Video Sequences and the existing AI Sets route. These are metadata views; no media is copied or moved.
- Focused parser/PNG-reader unit tests and repository/database instrumentation tests are included. All 28 connected Android instrumentation tests passed on an API 35 Pixel 2 emulator. Live UI smoke checks confirmed Explore/Albums entry points, all three tabs, character creation/persistence and Lineage controls. A real 32×32 PNG with Automatic1111 `parameters` metadata was indexed in MediaStore, selected in Lineage and imported through the app; Aura displayed `Imported automatic1111 metadata · UNVERIFIED · raw prompt not stored`. Physical-device testing remains open.

**Not implemented yet:**

- JPEG/EXIF, WebP, sidecar, XMP or broad generator metadata adapters. The present metadata support is PNG only.
- Direct `AURA_JOB` provider job capture from an in-app image-generation job pipeline; the app does not yet contain a first-party generation-job API.
- A dedicated visual character/subject embedding model or inference adapter. User-selected primary/supporting references are available as curated inputs, but no descriptor vectors or automatic match results are generated yet.
- Automatic changed-face fictional-character matching, automatic relation proposals, or auto-merging. SFace and general scene vectors must not be used as fictional-character identity proof.
- Bounded video scene-change/keyframe extraction and automatic `VIDEO_FRAME_OF` relations.
- Full advanced collection layouts such as timeline/sequence/keyframe review, collection search, bulk corrections and exclusion/privacy settings.
- Labelled accuracy, false-merge/false-split, license, encryption-at-rest, physical-device performance, thermal and battery acceptance datasets.

The database is a foundation, not a claim that automatic character recognition is already available. User-selected references are manual anchors only; they do not create inferred membership or an identity match.

## 10. Future delivery stages and acceptance gates

1. **Provenance ingestion:** extend beyond the currently supported bounded PNG fields to other allowlisted formats only after malformed, missing, stripped and forged metadata tests; preserve the distinction between `AURA_RECORDED`, `USER_CONFIRMED` and `UNVERIFIED`.
2. **Generation lineage:** capture Aura job/parent relationships and display source history; never auto-confirm visual character identity from lineage alone.
3. **Character references:** user-selected primary/supporting reference links and reversible controls are implemented in Room v14; next add a dedicated, versioned descriptor model that consumes these references and remains gated by explicit review and correction.
4. **Visual relationship evaluation:** use a labelled set with changed faces, outfits, angles, art styles, unrelated look-alike characters and similar scenes; measure precision/recall and false merges separately.
5. **Video continuity:** bounded keyframe sampling, parent-video links, clip-to-clip relationships and resource budgets.
6. **Smart Collections completion:** extend the initial People, Characters, Generation Sets, Similar Shots, Moments and Video Sequences views with search, richer sequence/timeline review, bulk reversible corrections and exclusion/privacy settings.
7. **Hardening:** model licensing, data retention, local storage security, accessibility, migration and representative-device performance.

Do not promote automatic generation matching to production until the labelled evaluation, privacy review and physical-device budgets pass.

## Bounded video keyframe indexing (incremental M6 delivery)

The Smart Collections workflow now offers a user-triggered, on-device video keyframe index. A run is capped at 100 distinct videos. Each eligible video contributes up to six representative 224px frames; temporally adjacent, near-identical scene vectors are deduplicated. The resulting feature records are stored against the original video row under a dedicated versioned MobileNet scene-feature model identifier. They are not inserted into MediaStore and do not appear as additional gallery photos.

Re-indexing compares a fingerprint derived from the video's URI and MediaStore metadata. When that fingerprint changes, only the old keyframes for this feature model are replaced inside a Room transaction; other visual-feature models and any user-reviewed character/relationship records are left untouched. The index can be cancelled; already committed video records remain available.

**Identity limitation:** these are scene/composition embeddings from the existing MobileNet V3 Small model. They help describe sampled visual context and do not identify a fictional character, do not prove that two frames show the same subject, and do not tolerate changed faces as an identity model would. SFace/ML Kit personal-photo recognition remains separate. A dedicated fictional-character/subject representation, labelled false-merge/false-split evaluation, user correction loop and physical-device resource measurements are still required before automatic character matching can be enabled.

## User-selected character references (Room v14)

The Characters tab now lets a user mark an existing, confirmed group member as a supporting or primary reference. A reference is a database link to the original `media_items` row; Aura does not copy the file, create a MediaStore item, or add the image to personal People groups. Only still images are accepted. A video member can remain in a character collection but cannot be selected as an image reference.

Each character may have zero or one primary reference and any number of supporting references. Promoting a supporting reference demotes the previous primary in a single Room transaction. Removing a reference does not remove group membership or affect the original asset. Removing a character membership removes the associated reference link atomically; deleting a character cascades its reference links.

This feature stores no visual embedding and performs no similarity analysis. It prepares user-curated inputs for a future dedicated fictional-character descriptor. SFace/ML Kit personal-photo features and MobileNet scene features remain separate.
