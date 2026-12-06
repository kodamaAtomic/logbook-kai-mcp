"""MCP ツールの本体。どれもスナップショット dict を受け取る純関数。"""

from .masters import (
    Masters,
    build_masters,
    equip_label,
    equipment_type_id,
    match_type,
    norm,
    ship_name,
    slot_name,
)

SHIP_STATS = {"火力": "karyoku", "雷装": "raisou", "対空": "taiku", "装甲": "soukou",
              "回避": "kaihi", "対潜": "taisen", "索敵": "sakuteki", "運": "lucky"}
EQUIP_STATS = {"火力": "houg", "雷装": "raig", "爆装": "baku", "対空": "tyku", "装甲": "souk",
               "対潜": "tais", "索敵": "saku", "命中": "houm", "回避": "houk", "行動半径": "distance"}


def _remodel(mst: dict | None, m: Masters) -> dict | None:
    if not mst or not mst.get("afterlv") or not mst.get("aftershipid"):
        return None
    return {"lv": mst["afterlv"], "to": ship_name(m, mst["aftershipid"])}


def _equipped_slots(ship: dict) -> list[int]:
    return [i for i in (ship.get("slot") or []) if i and i > 0]


def _ex_slot(ship: dict) -> int | None:
    ex = ship.get("slotEx")
    return ex if ex and ex > 0 else None


def list_ships(snap, name=None, ship_type=None, min_level=None, locked_only=True, sally_area=None) -> list[dict]:
    m = build_masters(snap)
    types = match_type(ship_type, m.stype) if ship_type is not None else None
    result = []
    for s in m.ships.values():
        mst = m.ship_mst.get(s["shipId"])
        if locked_only and not s.get("locked"):
            continue
        if name and norm(name) not in norm(ship_name(m, s["shipId"])):
            continue
        if types is not None and (not mst or mst.get("stype") not in types):
            continue
        if min_level is not None and s["lv"] < min_level:
            continue
        if sally_area is not None and s.get("sallyArea") != sally_area:
            continue
        ex = _ex_slot(s)
        result.append({
            "id": s["id"],
            "name": ship_name(m, s["shipId"]),
            "type": m.stype.get(mst["stype"], {}).get("name") if mst else None,
            "lv": s["lv"],
            "exp": (s.get("exp") or [None])[0],
            "cond": s.get("cond"),
            "hp": f"{s.get('nowhp')}/{s.get('maxhp')}",
            "stats": {k: s.get(v) for k, v in SHIP_STATS.items()},
            "kyouka": s.get("kyouka"),
            "equipment": [lb for i in _equipped_slots(s) if (lb := equip_label(m, i))],
            "ex_slot": equip_label(m, ex) if ex else None,
            "sally_area": s.get("sallyArea"),
            "remodel": _remodel(mst, m),
        })
    result.sort(key=lambda x: (-x["lv"], x["id"]))
    return result


def _holders(m: Masters) -> dict[int, int]:
    """装備ID → 装備している艦ID。"""
    holders = {}
    for s in sorted(m.ships.values(), key=lambda x: x["id"]):
        for i in _equipped_slots(s) + ([_ex_slot(s)] if _ex_slot(s) else []):
            holders[i] = s["id"]
    return holders


def list_equipment(snap, name=None, type=None, min_improvement=0, unequipped_only=False) -> list[dict]:
    m = build_masters(snap)
    holders = _holders(m)
    types = match_type(type, m.equiptype) if type is not None else None
    groups: dict[int, dict] = {}
    for item in sorted(m.slotitems.values(), key=lambda x: x["id"]):
        mst_id = item["slotitemId"]
        mst = m.slot_mst.get(mst_id, {})
        if name and norm(name) not in norm(slot_name(m, mst_id)):
            continue
        if types is not None and equipment_type_id(mst) not in types:
            continue
        if (item.get("level") or 0) < min_improvement:
            continue
        holder = holders.get(item["id"])
        if unequipped_only and holder is not None:
            continue
        g = groups.setdefault(mst_id, {
            "id": mst_id,
            "name": slot_name(m, mst_id),
            "type": m.equiptype.get(equipment_type_id(mst), {}).get("name"),
            "stats": {k: mst[v] for k, v in EQUIP_STATS.items() if mst.get(v)},
            "total": 0,
            "by_level": {},
            "equipped_by": [],
            "_holder_ids": [],
        })
        g["total"] += 1
        lv = str(item.get("level") or 0)
        g["by_level"][lv] = g["by_level"].get(lv, 0) + 1
        if holder is not None and holder not in g["_holder_ids"]:
            g["_holder_ids"].append(holder)
    for g in groups.values():
        g["equipped_by"] = [ship_name(m, m.ships[h]["shipId"]) for h in sorted(g.pop("_holder_ids"))]
    return sorted(groups.values(), key=lambda g: g["name"])
