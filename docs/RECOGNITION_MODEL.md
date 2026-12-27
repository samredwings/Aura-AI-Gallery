# On-device scene and face recognition models

Aura maintains two separate local recognition pipelines. Scene vectors describe visual content and can suggest related photos/video frames. Face embeddings are biometric features used to suggest repeated-person groups. Neither output is a confirmed label or identity until the user reviews and saves a group.

## 1. Scene embedding model

| Property | Value |
|---|---|
| Model | MediaPipe Image Embedder — MobileNet V3 Small float32 |
| Runtime | MediaPipe Tasks Vision 1.1.1 |
| Model version in persisted features | mediapipe-mobilenet-v3-small-float32-1 |
| Asset | mobilenet_v3_small.tflite |
| Source | https://storage.googleapis.com/mediapipe-models/image_embedder/mobilenet_v3_small/float32/1/mobilenet_v3_small.tflite |
| SHA-256 | bbbb4c51a55a53905af1daec995ca1aae355046f8839bb8c9f5ce9271394bc40 |

The Gradle build downloads the model when it is absent or fails its pinned hash check. The verified model is copied into app assets; the binary is not committed to Git.

Photos are analyzed locally. Videos are sampled at at most three evenly spaced timestamps; available frame vectors are averaged and L2-normalized before persistence. Initial analysis skips videos above 500 MB or ten minutes and reports them separately from inference failures. The bounded sample count avoids extracting a frame every second from long clips. Scene embeddings are stored separately from face detections and face-identity embeddings. The current scene-similarity clusterer uses a configured similarity threshold of 0.90; this is an implementation default, not a measured accuracy guarantee.

MobileNet V3 is a broad visual feature extractor. Similarity can reflect shared visual content without proving the same room, outfit, event, camera setup or recurring scene. Generated clusters are suggestions. A labelled-library precision/recall evaluation remains required before describing this as validated scene recognition.

## 2. Face detection and identity embedding model

Aura's face-feature extractor uses the OpenCV Zoo SFace quantized ONNX model.

| Property | Value |
|---|---|
| Model | face_recognition_sface_2021dec_int8.onnx |
| Runtime | ONNX Runtime Android 1.32.0 |
| Local asset | sface_2021dec_int8.onnx |
| Approximate model size | 9.9 MB |
| Model version stored with embeddings | opencv-sface-2021dec-int8-v1 |
| SHA-256 | 2b0e941e6f16cc048c20aee0c8e31f569118f65d702914540f7bfdc14048d78a |
| Model repository | https://github.com/opencv/opencv_zoo/tree/main/models/face_recognition_sface |
| Exact quantized asset | https://huggingface.co/opencv/opencv_zoo/blob/main/models/face_recognition_sface/face_recognition_sface_2021dec_int8.onnx |

The build downloads the exact quantized file and verifies its SHA-256 before copying it to the app assets. The model binary is not committed to the repository.

### Inference contract

- ML Kit Face Detection supplies face boxes and available landmarks. Detection alone does not identify a person.
- Faces smaller than 48 pixels on either bounding-box edge are not embedded.
- Five facial landmarks are similarity-aligned to the SFace 112×112 reference template.
- Aligned pixels are passed as RGB NCHW float values in the 0..255 range, matching OpenCV's SFace preprocessing.
- ONNX output is L2-normalized before it is persisted.
- Face embeddings are stored in a dedicated Room table linked to the detected-face row. Removing a face removes its dependent embedding.
- The SFace model version participates in the analysis fingerprint so outdated face-analysis records can be refreshed after model changes.
- Image pixels, face crops and embeddings are processed locally and are not uploaded to a cloud recognition endpoint. The app removes ONNX Runtime's telemetry initializer from the merged manifest and sets `ORT_DISABLE_TELEMETRY=1` before ONNX Runtime is initialized. A device network-capture check remains part of release verification.

### Repeated-person suggestions

FaceIdentityClusterer groups compatible embeddings using deterministic random-hyperplane LSH candidate discovery followed by cosine-similarity checks. The current configured cosine threshold is 0.45. Clusters are separated by model version and vector dimension, and a suggested cluster cannot contain two face observations from the same media item. Groups need observations across at least two media items to be suggested.

The People screen presents suggested repeated-person groups separately from saved People. The user can save a suggestion, then rename, merge, split or remove saved groups. The threshold is an engineering default and has not been calibrated against a labelled, diverse library. Do not treat a suggested group or embedding as a verified identity.

## 3. Room persistence

The personal-recognition tables below were introduced by schema v13 and remain separate from Generation Intelligence. The current Room database is version 21; v13 and v14 are historical migration snapshots:

- scene_embeddings — scene model version, source fingerprint, vector bytes and dimensions.
- detected_faces — media URI, frame timestamp, face index, normalized bounds and face angles.
- face_embeddings — detected-face row ID, face model version, vector bytes and dimensions.
- person_clusters — saved user-managed People group identity and summary fields.
- ai_sets and ai_set_memberships — user-managed visual/scene groups and their media members.
- recognition_progress — resumable/progress state for library analysis.

The authoritative current schema is app/schemas/ai.sakana.aura.gallery.data.local.AuraGalleryDatabase/21.json. Historical exports v7 and v11–v14 are retained for migration tests. Room v12 adds `generation_provenance`, `media_relationships`, `generation_characters`, `generation_character_members` and `generation_visual_features`; Room v14 adds the separate `generation_character_references` table for user-selected primary/supporting image references; see [Generation Intelligence](GENERATION_INTELLIGENCE.md).


## 4. Generation Intelligence is a separate pipeline

Room v12 adds the persistence foundation for AI-generated image/video continuity, but the existing MobileNet V3 scene vectors and SFace face embeddings do not implement fictional-character matching. See [Generation Intelligence](GENERATION_INTELLIGENCE.md) for the architecture and exact implementation status.

The separation is intentional:

- SFace remains for user-reviewed repeated-person suggestions in personal photos. Do not use it as the deciding model for fictional characters whose generated faces may change.
- MobileNet V3 remains a broad scene/visual feature extractor. It can suggest related visual content, but does not prove the same character or generation family.
- Generation provenance and typed media relationships are stored separately from personal face identity. The v12 schema introduced metadata, evidence relationships, user-managed fictional character profiles and a versioned visual-feature slot.
- No dedicated character embedding model, generation metadata parser, automatic character matcher or keyframe-continuity engine is shipped by the v12 foundation.

A future character matcher must be evaluated on labelled face-changed variations, different outfits/angles/styles, unrelated look-alike characters and similar-but-unrelated scenes. Scores are not probabilities until calibrated. Keep suggestions separate from user-confirmed memberships and make corrections reversible.

## 5. Licensing and provenance notes

The OpenCV Zoo SFace model directory contains an Apache License 2.0 notice and states that files in the directory are licensed under Apache 2.0. Aura records the upstream notice and attribution in the bundled model-license assets. This directory notice does not by itself resolve every question about the underlying training data or every downstream redistribution scenario.

OpenCV Zoo issue #313 asks about training-data provenance and commercial redistribution for the non-quantized SFace checkpoint. At the last project review on 19 November 2026, that question had not been resolved in the reviewed materials. Confirm the current upstream position and obtain appropriate rights-holder clarification before commercial distribution or redistribution of model weights. This note is not a legal determination.

The model project's reported evaluation accuracy (0.9932 in its README) is an upstream benchmark, not an Aura result and not accuracy measured on the user's library. Aura has not published validated face-identification precision/recall. Do not reuse the model benchmark as a product claim.

## 6. Source and compliance links

- OpenCV Zoo SFace model README and directory license: https://github.com/opencv/opencv_zoo/tree/main/models/face_recognition_sface
- Exact quantized model and checksum: https://huggingface.co/opencv/opencv_zoo/blob/main/models/face_recognition_sface/face_recognition_sface_2021dec_int8.onnx
- OpenCV SFace alignment and preprocessing: https://github.com/opencv/opencv/blob/4.x/modules/objdetect/src/face_recognize.cpp
- ONNX Runtime Android package and MIT license: https://central.sonatype.com/artifact/com.microsoft.onnxruntime/onnxruntime-android
- Open model provenance question: https://github.com/opencv/opencv_zoo/issues/313
