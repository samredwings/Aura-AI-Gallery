"""Lifecycle management for the temporary Uvicorn and Cloudflare Colab processes."""
from __future__ import annotations

import queue
import re
import subprocess
import threading
import time
import urllib.request
from dataclasses import dataclass
from typing import Callable, Any

import uvicorn


@dataclass
class AuraBridgeRuntime:
    """Handle for a running bridge session; shutdown is safe to call more than once."""

    _shutdown: Callable[..., None]

    def shutdown(self, require_model_stopped: bool = False) -> None:
        self._shutdown(require_model_stopped=require_model_stopped)


def start_bridge(app: Any, bridge_token: str, model_state: dict, load_pipeline: Callable[[], Any]) -> AuraBridgeRuntime:
    """Start the local API, warm the model asynchronously, then publish a quick tunnel URL."""
    api_server = None
    api_thread = None
    model_thread = None
    tunnel = None
    tunnel_reader = None
    tunnel_lines = None

    def warm_model():
        model_state['status'] = 'loading'
        try:
            load_pipeline()
            model_state['status'] = 'ready'
        except Exception:
            model_state['status'] = 'error'
            model_state['error'] = 'Model warm-up failed. Inspect the private Colab runtime logs for details.'

    def run_api():
        api_server.run()

    def stop_child_process(process, timeout=5):
        if process is None:
            return
        try:
            if process.poll() is None:
                process.terminate()
        except ProcessLookupError:
            pass
        try:
            process.wait(timeout=timeout)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(timeout=timeout)

    def shutdown_runtime(require_model_stopped=False):
        nonlocal api_server, api_thread, model_thread, tunnel, tunnel_reader, tunnel_lines

        if tunnel is not None:
            stop_child_process(tunnel)

        if tunnel_reader is not None and tunnel_reader.is_alive():
            tunnel_reader.join(timeout=5)

        if tunnel is not None and tunnel.stdout is not None:
            try:
                tunnel.stdout.close()
            except Exception:
                pass

        if tunnel_reader is not None and tunnel_reader.is_alive():
            tunnel_reader.join(timeout=1)

        if api_server is not None:
            api_server.should_exit = True
        if api_thread is not None and api_thread.is_alive():
            api_thread.join(timeout=10)
            if api_thread.is_alive():
                api_server.force_exit = True
                api_thread.join(timeout=5)
            if api_thread.is_alive():
                raise RuntimeError('The previous Aura API server did not stop; do not start a duplicate.')

        if model_thread is not None and model_thread.is_alive():
            model_thread.join(timeout=1)
            if require_model_stopped and model_thread.is_alive():
                raise RuntimeError('The previous Aura model warm-up is still active; do not start a duplicate model load.')

        api_server = None
        api_thread = None
        tunnel = None
        tunnel_reader = None
        tunnel_lines = None

    api_server = uvicorn.Server(
        uvicorn.Config(app, host='127.0.0.1', port=7860, log_level='warning')
    )
    api_thread = threading.Thread(target=run_api, daemon=True, name='aura-api')
    api_thread.start()

    health_request = urllib.request.Request(
        'http://127.0.0.1:7860/health',
        headers={'Authorization': 'Bearer ' + bridge_token},
    )

    api_deadline = time.monotonic() + 30
    api_ready = False
    last_api_error = None

    while time.monotonic() < api_deadline:
        if not api_thread.is_alive():
            shutdown_runtime()
            raise RuntimeError('Aura API thread exited before becoming ready')
        try:
            with urllib.request.urlopen(health_request, timeout=2) as response:
                if response.status == 200:
                    api_ready = True
                    break
        except Exception as error:
            last_api_error = type(error).__name__

    if not api_ready:
        shutdown_runtime()
        raise RuntimeError('Aura API did not become ready within 30 seconds: ' + str(last_api_error))

    model_thread = threading.Thread(target=warm_model, daemon=True, name='aura-model-warmup')
    model_thread.start()

    # Drain bounded tunnel output on a dedicated reader; readline() never blocks the deadline loop.
    tunnel_lines = queue.Queue(maxsize=200)
    try:
        tunnel = subprocess.Popen(
            ['/usr/local/bin/cloudflared', 'tunnel', '--url', 'http://127.0.0.1:7860', '--no-autoupdate'],
            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, bufsize=1,
        )
    except Exception:
        shutdown_runtime()
        raise RuntimeError('Cloudflare tunnel could not be started.') from None

    def collect_tunnel_output():
        for output_line in iter(tunnel.stdout.readline, ''):
            try:
                tunnel_lines.put_nowait(output_line[:2048])
            except queue.Full:
                try:
                    tunnel_lines.get_nowait()
                except queue.Empty:
                    pass
                try:
                    tunnel_lines.put_nowait(output_line[:2048])
                except queue.Full:
                    pass
        try:
            tunnel_lines.put_nowait(None)
        except queue.Full:
            pass

    tunnel_reader = threading.Thread(target=collect_tunnel_output, daemon=True, name='aura-tunnel-log')
    tunnel_reader.start()

    public_url = None
    tunnel_deadline = time.monotonic() + 60
    try:
        while time.monotonic() < tunnel_deadline:
            if tunnel.poll() is not None:
                raise RuntimeError('Cloudflare tunnel exited before publishing a URL; inspect the preceding tunnel output.')
            try:
                line = tunnel_lines.get(timeout=min(0.5, max(0.01, tunnel_deadline - time.monotonic())))
            except queue.Empty:
                continue
            if line is None:
                break
            match = re.search(r'https://[a-z0-9-]+\.trycloudflare\.com', line)
            if match:
                public_url = match.group(0)
                break
        if not public_url:
            raise RuntimeError('Cloudflare tunnel did not publish a URL within 60 seconds.')
    except Exception:
        shutdown_runtime()
        raise

    print('AURA_COLAB_URL=' + public_url)
    print('AURA_COLAB_TOKEN=' + bridge_token)
    print('AURA_API_STATUS=ready')
    print('AURA_MODEL_STATUS=' + model_state['status'])
    print('Model warm-up continues in the background; /health reports model_status and model_error.')
    print('Keep this cell running. Stop the Colab runtime to revoke the tunnel and token.')
    return AuraBridgeRuntime(_shutdown=shutdown_runtime)
