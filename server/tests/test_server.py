import asyncio
import json

from logbook_mcp import server
from logbook_mcp.server import mcp, run_tool
from logbook_mcp.snapshot import STALE_NOTE, UNAVAILABLE_MESSAGE, SnapshotUnavailable
from logbook_mcp.tools import materials

TOOL_NAMES = {"get_fleet_summary", "list_ships", "list_equipment", "get_materials",
              "get_air_bases", "remodel_candidates", "get_improvement_recipes"}


def test_tool_returns_message_when_unavailable():
    def down():
        raise SnapshotUnavailable(UNAVAILABLE_MESSAGE)

    assert run_tool(materials, fetch=down) == UNAVAILABLE_MESSAGE


def test_stale_note_added(snap):
    result = run_tool(materials, fetch=lambda: snap)
    assert result["note"] == STALE_NOTE
    assert result["data"]["資源"]["燃料"] == 1000
    snap["lastPortAt"] = 1
    assert "note" not in run_tool(materials, fetch=lambda: snap)


def test_tools_registered():
    tools = asyncio.run(mcp.list_tools())
    assert {t.name for t in tools} == TOOL_NAMES
    assert all(t.annotations and t.annotations.read_only_hint for t in tools)


def test_list_tools_are_limited(snap, monkeypatch):
    monkeypatch.setattr(server, "fetch_snapshot", lambda: snap)
    ships = json.loads(server.list_ships(limit=1))["data"]
    assert ships["total"] == 2
    assert [s["id"] for s in ships["items"]] == [102]
    equipment = json.loads(server.list_equipment(limit=2))["data"]
    assert equipment["total"] == 4
    assert len(equipment["items"]) == 2


def test_tool_result_is_compact_text_only(snap, monkeypatch):
    monkeypatch.setattr(server, "fetch_snapshot", lambda: snap)
    result = asyncio.run(mcp.call_tool("get_materials", {}))
    assert result.structured_content is None
    text = result.content[0].text
    assert "\n" not in text
    assert json.loads(text)["data"]["資源"]["燃料"] == 1000


def test_improvement_recipes_are_limited(snap, monkeypatch):
    from conftest import FIXTURES
    from logbook_mcp.recipes import load_recipes

    monkeypatch.setattr(server, "fetch_snapshot", lambda: snap)
    monkeypatch.setattr(server, "load_recipes", lambda: load_recipes(FIXTURES / "recipes_small.json"))
    data = json.loads(server.get_improvement_recipes("", limit=2))["data"]
    assert data["total"] == 4
    assert len(data["items"]) == 2


def test_negative_limit_returns_no_items(snap, monkeypatch):
    monkeypatch.setattr(server, "fetch_snapshot", lambda: snap)
    data = json.loads(server.list_ships(limit=-1))["data"]
    assert data == {"total": 2, "items": []}
