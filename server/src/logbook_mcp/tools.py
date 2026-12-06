"""MCP ツールの本体。どれもスナップショット dict を受け取る純関数。"""

from datetime import datetime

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


def list_ships(snap, name=None, ship_type=None, min_level=None, max_level=None, locked_only=True,
               sally_area=None) -> list[dict]:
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
        if max_level is not None and s["lv"] > max_level:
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


MATERIAL_NAMES = {1: "燃料", 2: "弾薬", 3: "鋼材", 4: "ボーキサイト",
                  5: "高速建造材", 6: "高速修復材", 7: "開発資材", 8: "改修資材"}
AIR_BASE_ACTIONS = {0: "待機", 1: "出撃", 2: "防空", 3: "退避", 4: "休息"}
# ShipUpgrade の項目 → (表示名, 所持数の出どころ)。航海日誌改の ShortageShipItem と同じ対応
UPGRADE_ITEMS = {
    "drawingCount": ("改装設計図", "useitem", 58),
    "catapultCount": ("試製甲板カタパルト", "useitem", 65),
    "reportCount": ("戦闘詳報", "useitem", 78),
    "aviationMatCount": ("新型航空兵装資材", "useitem", 77),
    "armsMatCount": ("新型兵装資材", "useitem", 94),
    "techCount": ("海外艦最新技術", "useitem", 100),
    "boilerCount": ("新型高温高圧缶", "slotitem", 87),
}


def fmt_time(ms: int) -> str:
    return datetime.fromtimestamp(ms / 1000).strftime("%Y-%m-%dT%H:%M")


def _useitems(snap) -> dict[int, int]:
    items = (snap.get("UseitemCollection") or {}).get("useitemMap") or {}
    return {int(k): v.get("count", 0) for k, v in items.items()}


def _resources(snap) -> dict[str, int]:
    mat = (snap.get("AppCondition") or {}).get("material") or {}
    return {MATERIAL_NAMES.get(int(k), f"資源{k}"): v["value"] for k, v in sorted(mat.items(), key=lambda kv: int(kv[0]))}


def materials(snap) -> dict:
    m = build_masters(snap)
    items = {
        m.useitem_mst.get(id_, {}).get("name", f"アイテム{id_}"): count
        for id_, count in sorted(_useitems(snap).items()) if count > 0
    }
    return {"資源": _resources(snap), "アイテム": items}


def fleet_summary(snap) -> dict:
    m = build_masters(snap)
    basic = snap.get("Basic") or {}
    fleets = []
    decks = (snap.get("DeckPortCollection") or {}).get("deckPortMap") or {}
    for d in sorted(decks.values(), key=lambda x: x["id"]):
        ships = [m.ships[i] for i in d.get("ship") or [] if i in m.ships]
        mission = d.get("mission") or [0, 0, 0, 0]
        fleets.append({
            "id": d["id"],
            "name": d.get("name"),
            "ships": [{"name": ship_name(m, s["shipId"]), "lv": s["lv"], "cond": s.get("cond"),
                       "hp": f"{s.get('nowhp')}/{s.get('maxhp')}"} for s in ships],
            "expedition": {"name": m.mission.get(mission[1], {}).get("name", f"遠征{mission[1]}"),
                           "returns_at": fmt_time(mission[2])} if mission[0] and mission[1] else None,
        })
    docks = []
    ndocks = (snap.get("NdockCollection") or {}).get("ndockMap") or {}
    for n in sorted(ndocks.values(), key=lambda x: x["id"]):
        if n.get("state", 0) < 0:  # 未開放
            continue
        ship = m.ships.get(n.get("shipId") or 0)
        docks.append({"id": n["id"], "ship": ship_name(m, ship["shipId"]), "completes_at": fmt_time(n["completeTime"])}
                     if ship else {"id": n["id"], "ship": None})
    return {
        "level": basic.get("level"),
        "ships": f"{len(m.ships)}/{basic.get('maxChara')}",
        "equipment": f"{len(m.slotitems)}/{basic.get('maxSlotitem')}",
        "fleets": fleets,
        "docks": docks,
        "資源": _resources(snap),
    }


def air_bases(snap) -> list[dict]:
    m = build_masters(snap)
    result = []
    for b in (snap.get("Mapinfo") or {}).get("airBase") or []:
        dist = b.get("distance") or {}
        result.append({
            "area": b.get("areaId"),
            "name": b.get("name"),
            "action": AIR_BASE_ACTIONS.get(b.get("actionKind"), str(b.get("actionKind"))),
            "radius": (dist.get("base") or 0) + (dist.get("bonus") or 0),
            "squadrons": [{"plane": equip_label(m, p.get("slotid") or 0),
                           "count": f"{p.get('count')}/{p.get('maxCount')}",
                           "cond": p.get("cond")} for p in b.get("planeInfo") or []],
        })
    return result


def remodel_candidates(snap) -> list[dict]:
    m = build_masters(snap)
    useitems = _useitems(snap)
    upgrades = (snap.get("ShipUpgradeCollection") or {}).get("shipUpgradeMap") or {}
    result = []
    for s in sorted(m.ships.values(), key=lambda x: (-x["lv"], x["id"])):
        remodel = _remodel(m.ship_mst.get(s["shipId"]), m)
        if not remodel or s["lv"] < remodel["lv"]:
            continue
        up = upgrades.get(str(s["shipId"])) or {}
        requires = {}
        for key, (label, source, id_) in UPGRADE_ITEMS.items():
            if up.get(key):
                have = useitems.get(id_, 0) if source == "useitem" else sum(
                    1 for i in m.slotitems.values() if i["slotitemId"] == id_)
                requires[label] = {"need": up[key], "have": have}
        result.append({"id": s["id"], "name": ship_name(m, s["shipId"]), "lv": s["lv"],
                       "to": remodel["to"], "requires": requires})
    return result
