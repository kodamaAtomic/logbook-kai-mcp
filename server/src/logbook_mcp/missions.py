"""遠征の一覧と、プラグインの判定結果（航海日誌の［遠征確認］と同じ処理）の整形。"""

from .masters import build_masters, norm, ship_name

# api_get_member/mission の api_state
STATE_NAMES = {0: "未挑戦", 1: "未達成", 2: "達成"}
RESOURCE_NAMES = ["燃料", "弾薬", "鋼材", "ボーキサイト"]
BATTLE_TYPES = {1: "交戦型", 2: "交戦II型"}
MAX_SHIPS = 7


class InvalidArgument(Exception):
    pass


def _duration(minutes: int | None) -> str | None:
    if minutes is None:
        return None
    d, rest = divmod(minutes, 24 * 60)
    h, m = divmod(rest, 60)
    return "".join(f"{v}{unit}" for v, unit in ((d, "日"), (h, "時間"), (m, "分")) if v) or "0分"


def _lines(node: dict | None, depth: int = 0) -> list[str]:
    if not node:
        return []
    mark = "" if node.get("result") is None else ("○ " if node["result"] else "× ")
    lines = ["  " * depth + mark + node["text"]]
    for child in node.get("conditions") or []:
        lines += _lines(child, depth + 1)
    return lines


def find_missions(m, query: str | int) -> list[int]:
    """遠征 ID、表示番号（「A5」など）、名前の部分一致の順に探す。"""
    q = norm(str(query)).strip()
    if q.isdecimal():
        return [int(q)] if int(q) in m.mission else []
    by_no = [i for i, x in m.mission.items() if norm(x.get("dispNo") or "") == q]
    return sorted(by_no or (i for i, x in m.mission.items() if q in norm(x.get("name") or "")))


def expeditions(snap, check: dict, name: str | None = None) -> list[dict]:
    m = build_masters(snap)
    conds = {x["id"]: x for x in check.get("missions") or []}
    states = {int(k): v for k, v in ((snap.get("MissionState") or {}).get("states") or {}).items()}
    result = []
    for id_ in (find_missions(m, name) if name else sorted(m.mission)):
        x = m.mission[id_]
        c = conds.get(id_) or {}
        e = {
            "id": id_, "no": x.get("dispNo"), "name": x.get("name"), "area": x.get("mapareaId"),
            "time": _duration(x.get("time")),
            "monthly": x.get("resetType") == 1,
            "state": STATE_NAMES.get(states[id_]) if id_ in states else None,
            "consumption": {"燃料": f"{round((x.get('useFuel') or 0) * 100)}%", "弾薬": f"{round((x.get('useBull') or 0) * 100)}%"},
            "rewards": [{"name": m.useitem_mst.get(i, {}).get("name", f"アイテム{i}"), "count": n}
                        for i, n in (x.get(k) or [0, 0] for k in ("winItem1", "winItem2")) if i],
            "resources": {RESOURCE_NAMES[i]: lv for i, lv in enumerate(x.get("winMatLevel") or []) if lv and i < 4},
            "sample_fleet": [m.stype[t]["name"] for t in x.get("sampleFleet") or [] if t in m.stype],
            "conditions": _lines(c.get("condition")) or None,
            "great_success": _lines(c.get("greatSuccessCondition")) or None,
        }
        if battle := BATTLE_TYPES.get(x.get("damageType")):
            e["battle"] = battle
        result.append(e)
    return result


def fleet_ship_ids(snap, fleet: int) -> list[int]:
    deck = ((snap.get("DeckPortCollection") or {}).get("deckPortMap") or {}).get(str(fleet))
    if deck is None:
        raise InvalidArgument(f"第{fleet}艦隊はありません")
    return [i for i in deck.get("ship") or [] if i > 0]


def check_fleet(snap, check: dict, ship_ids: list[int], name: str | None) -> dict:
    m = build_masters(snap)
    result: dict = {
        "fleet": [{"id": i, "name": ship_name(m, m.ships[i]["shipId"]), "lv": m.ships[i]["lv"]} for i in ship_ids if i in m.ships],
        "unknown_ships": check.get("unknownShips") or [],
    }
    by_id = {x["id"]: x for x in check.get("missions") or []}
    if name:
        result["expeditions"] = [{
            "id": i, "no": m.mission[i].get("dispNo"), "name": m.mission[i].get("name"),
            "success": by_id.get(i, {}).get("success"),
            "great_success": by_id.get(i, {}).get("greatSuccess"),
            "conditions": _lines(by_id.get(i, {}).get("condition")) or None,
            "great_success_conditions": _lines(by_id.get(i, {}).get("greatSuccessCondition")) or None,
        } for i in find_missions(m, name)]
        return result
    passed = [x for x in check.get("missions") or [] if x.get("success")]
    result["passed"] = [{"id": x["id"], "no": m.mission.get(x["id"], {}).get("dispNo"),
                         "name": m.mission.get(x["id"], {}).get("name"), "great_success": x.get("greatSuccess")}
                        for x in sorted(passed, key=lambda x: x["id"])]
    result["failed_count"] = len(check.get("missions") or []) - len(passed)
    return result
