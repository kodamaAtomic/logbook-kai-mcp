import threading
from http.server import BaseHTTPRequestHandler, HTTPServer

import pytest

from logbook_mcp import update_recipes
from logbook_mcp.recipes import RecipesMissing, improvement_recipes, load_recipes

from conftest import FIXTURES


@pytest.fixture
def recipes():
    return load_recipes(FIXTURES / "recipes_small.json")


def test_recipe_for_owned(snap, recipes):
    r = improvement_recipes(snap, recipes, "12.7cm")[0]
    assert r["owned_by_level"] == {"0": 1, "6": 1, "10": 1}
    rec = r["recipes"][0]
    assert rec["helpers"][0] == {"days": ["月", "水"], "ships": [{"name": "睦月", "owned": True}, {"name": "睦月改", "owned": True}]}
    assert rec["helpers"][1]["days"] == ["日"]
    assert rec["helpers"][1]["ships"][0]["owned"] is False
    assert rec["cost"] == {"fuel": 10, "ammo": 30, "steel": 60, "baux": 0}
    assert rec["★6-9"]["equips"] == [{"name": "12.7cm連装砲", "count": 1}]
    assert rec["★0-5"]["screws"] == 1
    assert rec["更新"] is None
    assert rec["converts_to"] is None


def test_recipe_by_id(snap, recipes):
    assert improvement_recipes(snap, recipes, 2) == improvement_recipes(snap, recipes, "12.7cm")


def test_no_recipe(snap, recipes):
    r = improvement_recipes(snap, recipes, "新型高温高圧缶")
    assert [x["id"] for x in r] == [87]
    assert r[0]["recipes"] == []


def test_missing_file(tmp_path):
    with pytest.raises(RecipesMissing):
        load_recipes(tmp_path / "none.json")


def serve(body: bytes):
    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            self.send_response(200)
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *args):
            pass

    server = HTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    return server, f"http://127.0.0.1:{server.server_port}/r.json"


def test_update_recipes_writes_atomically(tmp_path):
    dest = tmp_path / "r.json"
    server, url = serve(b'\xef\xbb\xbf[{"eq_id": 1, "improvement": []}]')  # BOM 付き
    try:
        update_recipes.main(url, dest)
    finally:
        server.shutdown()
    assert load_recipes(dest) == [{"eq_id": 1, "improvement": []}]

    server, url = serve(b"{}")
    try:
        with pytest.raises(ValueError):
            update_recipes.main(url, dest)
    finally:
        server.shutdown()
    assert load_recipes(dest) == [{"eq_id": 1, "improvement": []}]


@pytest.mark.parametrize("body", [
    b'[{"improvement": []}]',              # eq_id がない
    b'[{"eq_id": "2", "improvement": []}]',  # eq_id が数値でない
    b'[{"eq_id": 2, "improvement": {}}]',  # improvement が配列でない
    b'[1]',                                # 要素がオブジェクトでない
])
def test_update_recipes_rejects_malformed(tmp_path, body):
    dest = tmp_path / "r.json"
    server, url = serve(body)
    try:
        with pytest.raises(ValueError):
            update_recipes.main(url, dest)
    finally:
        server.shutdown()
    assert not dest.exists()


def test_update_recipes_rejects_oversized(tmp_path, monkeypatch):
    monkeypatch.setattr(update_recipes, "MAX_BYTES", 10)
    dest = tmp_path / "r.json"
    server, url = serve(b'[{"eq_id": 1, "improvement": []}]')
    try:
        with pytest.raises(ValueError):
            update_recipes.main(url, dest)
    finally:
        server.shutdown()
    assert not dest.exists()
