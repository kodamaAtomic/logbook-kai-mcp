import json

import pytest

from logbook_mcp.missions import InvalidArgument, check_fleet, expeditions, fleet_ship_ids

from conftest import FIXTURES


def load(name):
    return json.loads((FIXTURES / name).read_text(encoding="utf-8"))


def test_expedition_list(snap):
    [e] = expeditions(snap, load("mission_check_list.json"), "海上護衛")
    assert e["id"] == 5 and e["no"] == "05" and e["area"] == 1
    assert e["time"] == "1時間30分"
    assert e["monthly"] is False and e["state"] == "達成"
    assert e["consumption"] == {"燃料": "50%", "弾薬": "0%"}
    assert e["rewards"] == [{"name": "改装設計図", "count": 1}]
    assert e["resources"] == {"燃料": 1, "弾薬": 1}
    assert e["sample_fleet"] == ["軽巡洋艦", "駆逐艦", "駆逐艦"]
    assert e["conditions"] == ["次の条件を全て満たす", "  レベル3以上の任意の艦種を旗艦", "  駆逐艦"]
    assert e["great_success"] == ["艦隊キラキラ6以上"]


def test_expedition_by_disp_no_and_monthly(snap):
    [e] = expeditions(snap, load("mission_check_list.json"), "a5")
    assert e["name"] == "小笠原沖哨戒線"
    assert e["monthly"] is True and e["state"] == "未達成"
    assert e["battle"] == "交戦型"
    assert len(expeditions(snap, load("mission_check_list.json"))) == 2


def test_state_unknown_until_expedition_screen_opened(snap):
    del snap["MissionState"]
    assert all(e["state"] is None for e in expeditions(snap, load("mission_check_list.json")))


def test_check_fleet_detail(snap):
    r = check_fleet(snap, load("mission_check_fleet.json"), [102, 999], "海上護衛")
    assert r["fleet"] == [{"id": 102, "name": "長良", "lv": 30}]
    assert r["unknown_ships"] == [999]
    [m] = r["expeditions"]
    assert m["success"] is True and m["great_success"] is False
    assert m["conditions"] == ["○ 次の条件を全て満たす", "  ○ レベル3以上の任意の艦種を旗艦(現在の値:30)", "  ○ 駆逐艦"]
    assert m["great_success_conditions"] == ["× 艦隊キラキラ6以上(現在の値:0)"]


def test_check_fleet_summary(snap):
    r = check_fleet(snap, load("mission_check_fleet.json"), [102], None)
    assert r["passed"] == [{"id": 5, "no": "05", "name": "海上護衛任務", "great_success": False}]
    assert r["failed_count"] == 1


def test_fleet_ship_ids(snap):
    assert fleet_ship_ids(snap, 2) == [102]
    with pytest.raises(InvalidArgument):
        fleet_ship_ids(snap, 9)
