import json
import threading
import urllib.request
from http.server import BaseHTTPRequestHandler, HTTPServer

import pytest

from logbook_mcp.snapshot import (
    BUSY_MESSAGE,
    OUTDATED_MESSAGE,
    STALE_NOTE,
    UNAVAILABLE_MESSAGE,
    SnapshotUnavailable,
    fetch_mission_check,
    fetch_snapshot,
    load_config_dir,
    stale_note,
)


def serve(body: bytes, status: int = 200):
    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            self.send_response(status)
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *args):
            pass

    server = HTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    return server, f"http://127.0.0.1:{server.server_port}/snapshot"


def test_fetch_unavailable():
    with pytest.raises(SnapshotUnavailable) as e:
        fetch_snapshot("http://127.0.0.1:1/snapshot", timeout=0.5)
    assert str(e.value) == UNAVAILABLE_MESSAGE


def test_fetch_ok(snap):
    server, url = serve(json.dumps(snap).encode())
    try:
        assert fetch_snapshot(url)["Basic"]["level"] == 120
    finally:
        server.shutdown()


def test_fetch_broken_json():
    server, url = serve(b"not json")
    try:
        with pytest.raises(SnapshotUnavailable):
            fetch_snapshot(url)
    finally:
        server.shutdown()


def test_stale_note(snap):
    assert stale_note(snap) == STALE_NOTE
    snap["lastPortAt"] = 1
    assert stale_note(snap) is None


def test_load_config_dir(tmp_path):
    (tmp_path / "logbook.bean.Basic.json").write_text('{"level":1}', encoding="utf-8")
    (tmp_path / "logbook.bean.AppCondition.json").write_text('{"material":{}, "route":[]}', encoding="utf-8")
    snap = load_config_dir(tmp_path)
    assert snap["Basic"]["level"] == 1
    assert snap["AppCondition"] == {"material": {}}
    assert snap["lastPortAt"] is None


def test_fetch_ignores_proxy_settings(snap, monkeypatch):
    # システムや環境変数のプロキシ（航海日誌改自身のプロキシなど）を経由せず直接つなぐ
    monkeypatch.setenv("HTTP_PROXY", "http://127.0.0.1:1")
    monkeypatch.setenv("http_proxy", "http://127.0.0.1:1")
    monkeypatch.delenv("NO_PROXY", raising=False)
    monkeypatch.delenv("no_proxy", raising=False)
    monkeypatch.setattr(urllib.request, "_opener", None)  # urlopen が前のテストで作った opener を使い回さないように
    server, url = serve(json.dumps(snap).encode())
    try:
        assert fetch_snapshot(url)["Basic"]["level"] == 120
    finally:
        server.shutdown()


def test_fetch_busy_has_its_own_message():
    server, url = serve(b"busy", status=503)
    try:
        with pytest.raises(SnapshotUnavailable) as e:
            fetch_snapshot(url)
    finally:
        server.shutdown()
    assert str(e.value) == BUSY_MESSAGE


def test_fetch_mission_check_query():
    paths = []

    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            paths.append(self.path)
            self.send_response(200)
            self.end_headers()
            self.wfile.write(b"{}")

        def log_message(self, *args):
            pass

    server = HTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    url = f"http://127.0.0.1:{server.server_port}/mission-check"
    try:
        fetch_mission_check(url=url)
        fetch_mission_check(ships=[1, 2], url=url)
    finally:
        server.shutdown()
    assert paths == ["/mission-check", "/mission-check?ships=1,2"]


def test_old_plugin_is_reported():
    server, url = serve(b"not found", status=404)
    try:
        with pytest.raises(SnapshotUnavailable) as e:
            fetch_snapshot(url)
    finally:
        server.shutdown()
    assert str(e.value) == OUTDATED_MESSAGE
