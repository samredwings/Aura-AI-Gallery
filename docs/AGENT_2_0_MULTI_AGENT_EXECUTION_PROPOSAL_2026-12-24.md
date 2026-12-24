# Aura Agent 2.0: corrected execution proposal

**Date:** 24 December 2026. **Status:** Release 1 implementation is committed and Android CI-verified on source checkpoint `a4e8d5d68541dbb7bf93e849dd3e0084bbc779e3` (Android run [#883](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51516905567)); supply-chain run [#173](https://github.com/samredwings/Aura-AI-Gallery/actions/runs/51516905243) passed. Physical-device and live-provider acceptance remain open. Replaces the earlier draft in full.

## 1. Goal

One user request becomes a short, reviewable plan over Aura's **existing** tools. One local Qwen model plans. Kotlin code validates, executes and reports. No sub-agent LLMs.

## 2. Today

- 15 allowlisted tools; model proposals need user approval; automatic tool calling is off.
- A deterministic router handles some commands without the model.
- Edit tools only **open** an editor. The user applies and saves.
- AI Erase: local LaMa, optional Colab. Tone editing: local.
- Video Studio: **remote only** (Colab), 10-minute limit.
- Image generation and image-to-video use Hugging Face (Fal via its router). They are not Agent tools.
- Media search is metadata only. The model cannot see pixels or frames.
- Pending actions, edit jobs and operation history persist in Room v21. Interrupted work is not replayed.
- Provider routing rules exist but are not wired in.

## 3. Release 1 scope

**In**

1. Fix `PARTIAL` job handling and `search_media` wording.
2. Typed per-tool arguments and results, keeping legacy parsing; model-facing media results expose opaque app-owned media_ref tokens only, never raw content URIs.
3. Static capability table in Kotlin: tool, local/remote, risk, approval, postcondition.
4. Multi-action plans using the existing pending-action flow, run in order. Stop at the first failure or editor handoff and report what did and did not happen.
5. Consent bound to the exact upload: provider, source digest, mask, operation, parameters, expiry. Any change voids it.
6. Plan card and per-step status in the Agent sheet.

**Out (separate proposals, each needs its own case)**

- Separate specialist LLMs, parallel agents, general task graph.
- Still-image restore/enhance, face segmentation, video object removal or face tracking.
- Storytelling/storyboard, semantic search.
- Provider manager UI, routing modes, new runtimes (NCNN, GGUF).
- Room v22. Add a step table only if item 4 cannot meet recovery tests on the current schema.

## 4. Pipeline

```text
request -> deterministic router, else Qwen
        -> validate tool, arguments, opaque media_ref and current media access
        -> show plan -> approve
        -> run step -> verify -> next step
        -> editor handoff: user applies; remote upload needs its own consent
        -> report actual state
```

Rules:

- Never report "edited" or "saved" when only an editor opened.
- Never expose raw content:// URIs or file paths to the model; resolve opaque media_ref tokens inside trusted Kotlin handlers after rechecking current access.
- Originals are never overwritten. The Agent never permanently deletes.
- No silent local-to-remote fallback.
- Unknown outcome of an upload or mutation: ask the user; do not retry.

## 5. Order of work

| Step | Work | Done when |
|---|---|---|
| 1 | Item 1 (patch supplied) | Unit tests and lint pass; test covers PARTIAL pruning |
| 2 | Items 2–3 | All 15 tools pass dispatcher → sanitizer → both response paths |
| 3 | Item 5 | Changed source, mask or parameters blocks upload |
| 4 | Items 4 and 6 | Search + open editor works as one plan; process death replays nothing |
| 5 | Device check | Memory, latency and permission flows recorded on a physical phone |

## 6. Release gates

- Green CI on the exact release commit.
- Zero unapproved uploads, original overwrites or Agent-initiated permanent deletes.
- Physical-device, live Colab/Hugging Face and signed-release checks, tracked in `ROADMAP.md`.

## 7. Contributor rules

Work on `main`. Freeze the contracts from step 2 before parallel work. One owner for shared files and Room changes.
