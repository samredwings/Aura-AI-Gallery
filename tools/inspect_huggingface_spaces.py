#!/usr/bin/env python3
"""Inspect live Hugging Face metadata and Gradio contracts for Aura's configured Spaces.

The check is diagnostic and non-blocking. It uses the standard library only, stores bounded
response snapshots as CI artifacts, and prints the exact Hub SHAs and endpoint schemas to logs.
"""
from __future__ import annotations

import argparse
import json
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Any

SPACES = (
    ("AST-1320/Qwen-2511-Plus-Flux.2-klein-BF16",
     "ast-1320-qwen-2511-plus-flux-2-klein-bf16.hf.space"),
    ("reeky/noct-q-uncensored-demo",
     "reeky-noct-q-uncensored-demo.hf.space"),
)
USER_AGENT = "Aura-AI-Gallery-Space-Contract-Inspector/1.0"
MAX_BODY = 8 * 1024 * 1024


def fetch(url: str) -> tuple[int | None, bytes | None, str | None]:
    request = urllib.request.Request(
        url,
        headers={"User-Agent": USER_AGENT, "Accept": "application/json, text/plain, */*"},
    )
    error_text = None
    for attempt in range(3):
        try:
            with urllib.request.urlopen(request, timeout=25) as response:
                body = response.read(MAX_BODY + 1)
                if len(body) > MAX_BODY:
                    return response.status, None, "response exceeded 8 MiB limit"
                return response.status, body, None
        except urllib.error.HTTPError as exc:
            try:
                body = exc.read(MAX_BODY + 1)
            except OSError:
                body = b""
            if exc.code not in (408, 429) and exc.code < 500:
                return exc.code, body, f"HTTP {exc.code}"
            error_text = f"HTTP {exc.code}"
        except (OSError, TimeoutError, urllib.error.URLError) as exc:
            error_text = f"{type(exc).__name__}: {exc}"
        if attempt < 2:
            time.sleep(2 ** attempt)
    return None, None, error_text or "request failed"


def json_body(body: bytes | None) -> Any | None:
    if body is None:
        return None
    try:
        return json.loads(body.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError):
        return None


def info_summary(info: dict[str, Any]) -> dict[str, Any]:
    result: dict[str, Any] = {"named_endpoints": []}
    endpoints = info.get("named_endpoints")
    if not isinstance(endpoints, dict):
        return result
    for name, definition in endpoints.items():
        if not isinstance(definition, dict):
            continue
        params = definition.get("parameters")
        returns = definition.get("returns")
        result["named_endpoints"].append({
            "name": name,
            "parameters": [
                {
                    "name": item.get("parameter_name"),
                    "component": item.get("component"),
                    "type": (item.get("type") or {}).get("type")
                    if isinstance(item.get("type"), dict) else item.get("type"),
                    "has_default": item.get("parameter_has_default", "parameter_default" in item),
                    "default": item.get("parameter_default"),
                }
                for item in (params if isinstance(params, list) else [])
                if isinstance(item, dict)
            ],
            "returns": [
                {
                    "component": item.get("component"),
                    "type": (item.get("type") or {}).get("type")
                    if isinstance(item.get("type"), dict) else item.get("type"),
                }
                for item in (returns if isinstance(returns, list) else [])
                if isinstance(item, dict)
            ],
        })
    return result


def config_summary(config: dict[str, Any]) -> dict[str, Any]:
    components: dict[int, dict[str, Any]] = {}
    for component in config.get("components", []):
        if isinstance(component, dict) and isinstance(component.get("id"), int):
            components[component["id"]] = component
    deps = []
    for dep in config.get("dependencies", []):
        if not isinstance(dep, dict):
            continue
        def describe(ids: Any) -> list[dict[str, Any]]:
            values = []
            for item_id in ids if isinstance(ids, list) else []:
                if not isinstance(item_id, int):
                    values.append({"id": item_id, "type": None, "label": None})
                    continue
                component = components.get(item_id, {})
                props = component.get("props") if isinstance(component.get("props"), dict) else {}
                values.append({"id": item_id, "type": component.get("type"), "label": props.get("label")})
            return values
        deps.append({
            "api_name": dep.get("api_name"),
            "inputs": describe(dep.get("inputs")),
            "outputs": describe(dep.get("outputs")),
        })
    return {
        "space_id": config.get("space_id"),
        "api_prefix": config.get("api_prefix"),
        "dependencies": deps,
    }


def inspect_space(space_id: str, host: str, output: Path) -> dict[str, Any]:
    name = re.sub(r"[^A-Za-z0-9_.-]+", "_", space_id)
    encoded = urllib.parse.quote(space_id, safe="/")
    urls = {
        "hub": f"https://huggingface.co/api/spaces/{encoded}?expand[]=sha&expand[]=runtime&expand[]=sdk&expand[]=subdomain",
        "agents": f"https://huggingface.co/spaces/{encoded}/raw/main/agents.md",
        "config": f"https://{host}/config",
        "info": f"https://{host}/gradio_api/info",
        "openapi": f"https://{host}/gradio_api/openapi.json",
    }
    result: dict[str, Any] = {"space_id": space_id, "host": host, "responses": {}}
    for key, url in urls.items():
        status, body, error = fetch(url)
        snapshot = output / f"{name}.{key}.txt"
        if body is not None:
            snapshot.write_bytes(body)
        result["responses"][key] = {
            "url": url,
            "http_status": status,
            "error": error,
            "snapshot_file": snapshot.name if body is not None else None,
        }
        parsed = json_body(body) if key in ("hub", "config", "info", "openapi") else None
        if key == "hub" and isinstance(parsed, dict):
            result["hub"] = {
                field: parsed.get(field)
                for field in ("id", "sha", "lastModified", "disabled", "private", "sdk", "subdomain")
            }
        elif key == "agents" and body is not None:
            result["agents_md"] = body.decode("utf-8", errors="replace")
        elif key == "config" and isinstance(parsed, dict):
            result["config"] = config_summary(parsed)
        elif key == "info" and isinstance(parsed, dict):
            result["api_info"] = info_summary(parsed)
        elif key == "openapi" and isinstance(parsed, dict):
            paths = parsed.get("paths")
            result["openapi"] = {
                "version": parsed.get("openapi"),
                "title": (parsed.get("info") or {}).get("title")
                if isinstance(parsed.get("info"), dict) else None,
                "paths": sorted(paths) if isinstance(paths, dict) else [],
            }
    return result


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    snapshots = [inspect_space(space_id, host, args.output) for space_id, host in SPACES]
    destination = args.output / "space-contract-snapshot.json"
    destination.write_text(json.dumps(snapshots, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print("AURA_HUGGINGFACE_SPACE_CONTRACT_SNAPSHOT")
    print(json.dumps(snapshots, indent=2, ensure_ascii=False))
    print(f"Snapshot written to {destination}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
