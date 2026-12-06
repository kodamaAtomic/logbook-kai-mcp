from logbook_mcp.tools import air_bases, fleet_summary, list_equipment, list_ships, materials, remodel_candidates


def by_id(items):
    return {x["id"]: x for x in items}


def test_list_ships_default_locked_only(snap):
    assert [s["id"] for s in list_ships(snap)] == [102, 101]


def test_list_ships_fields(snap):
    s = by_id(list_ships(snap))[101]
    assert s["name"] == "睦月"
    assert s["type"] == "駆逐艦"
    assert s["equipment"] == ["12.7cm連装砲★10", "61cm四連装(酸素)魚雷★4"]
    assert s["ex_slot"] is None
    assert s["sally_area"] == 1
    assert s["remodel"] == {"lv": 20, "to": "睦月改"}
    assert s["stats"]["運"] == [12, 49]
    assert s["hp"] == "13/13"


def test_list_ships_filters(snap):
    assert [s["id"] for s in list_ships(snap, ship_type="軽巡")] == [102]
    assert [s["id"] for s in list_ships(snap, locked_only=False, name="睦月")] == [101, 103]
    assert [s["id"] for s in list_ships(snap, min_level=26)] == [102]
    assert [s["id"] for s in list_ships(snap, sally_area=1)] == [101]
    assert [s["id"] for s in list_ships(snap, locked_only=False, max_level=25)] == [101, 103]


def test_unknown_ids_do_not_crash(snap):
    s = by_id(list_ships(snap))[102]
    assert s["equipment"] == ["12.7cm連装砲"]
    assert s["ex_slot"] == "新型高温高圧缶"


def test_name_match_nfkc(snap):
    result = list_equipment(snap, name="１２．７ｃｍ")
    assert [e["id"] for e in result] == [2]


def test_list_equipment_aggregate(snap):
    e = by_id(list_equipment(snap))[2]
    assert e["total"] == 3
    assert e["by_level"] == {"0": 1, "6": 1, "10": 1}
    assert e["equipped_by"] == ["睦月", "長良"]
    assert e["type"] == "小口径主砲"


def test_list_equipment_filters(snap):
    assert by_id(list_equipment(snap, min_improvement=5))[2]["total"] == 2
    unequipped = by_id(list_equipment(snap, unequipped_only=True))
    assert unequipped[2]["total"] == 1
    assert unequipped[87]["total"] == 1
    assert [e["id"] for e in list_equipment(snap, type="機関部")] == [87]


def test_materials(snap):
    r = materials(snap)
    assert r["資源"]["改修資材"] == 8
    assert r["資源"]["ボーキサイト"] == 4000
    assert r["アイテム"] == {"改装設計図": 2}


def test_fleet_summary(snap):
    r = fleet_summary(snap)
    assert r["fleets"][1]["expedition"]["name"] == "海上護衛任務"
    assert r["fleets"][0]["expedition"] is None
    assert r["fleets"][0]["ships"][0]["name"] == "睦月"
    assert r["docks"][0]["ship"] == "睦月改"
    assert r["docks"][1]["ship"] is None
    assert r["ships"] == "3/300"
    assert r["equipment"] == "7/1500"
    assert r["level"] == 120


def test_air_bases(snap):
    b = air_bases(snap)[0]
    assert b["radius"] == 8
    assert b["action"] == "出撃"
    assert b["squadrons"][0]["plane"] == "九六式陸攻 熟練7"
    assert b["squadrons"][0]["count"] == "18/18"


def test_remodel_candidates(snap):
    r = by_id(remodel_candidates(snap))
    assert set(r) == {101, 102}
    assert r[102]["to"] == "長良改"
    assert r[102]["requires"] == {"改装設計図": {"need": 1, "have": 2}, "新型高温高圧缶": {"need": 1, "have": 2}}
    assert r[101]["requires"] == {}


def test_circled_number_is_treated_as_name(snap):
    # 「①」は isdigit() では数字扱いだが int() にできない。名前として扱って落ちないこと
    assert list_equipment(snap, type="①") == []
    assert list_ships(snap, ship_type="①") == []
