"""スナップショットのマスタを引くための索引と名前の扱い。"""

import unicodedata
from dataclasses import dataclass


def norm(s: str) -> str:
    return unicodedata.normalize("NFKC", s).lower()


def _int_keys(d: dict | None) -> dict[int, dict]:
    return {int(k): v for k, v in (d or {}).items()}


@dataclass
class Masters:
    ship_mst: dict[int, dict]
    stype: dict[int, dict]
    slot_mst: dict[int, dict]
    equiptype: dict[int, dict]
    useitem_mst: dict[int, dict]
    mission: dict[int, dict]
    slotitems: dict[int, dict]
    ships: dict[int, dict]


def build_masters(snap: dict) -> Masters:
    def bean(name: str, key: str) -> dict[int, dict]:
        return _int_keys((snap.get(name) or {}).get(key))

    return Masters(
        ship_mst=bean("ShipMstCollection", "shipMap"),
        stype=bean("StypeCollection", "stypeMap"),
        slot_mst=bean("SlotitemMstCollection", "slotitemMap"),
        equiptype=bean("SlotitemEquiptypeCollection", "equiptypeMap"),
        useitem_mst=bean("UseitemMstCollection", "useitemMap"),
        mission=bean("MissionCollection", "missionMap"),
        slotitems=bean("SlotItemCollection", "slotitemMap"),
        ships=bean("ShipCollection", "shipMap"),
    )


def _name(table: dict[int, dict], id_: int) -> str:
    return table[id_]["name"] if id_ in table else f"不明({id_})"


def ship_name(m: Masters, ship_mst_id: int) -> str:
    return _name(m.ship_mst, ship_mst_id)


def slot_name(m: Masters, slot_mst_id: int) -> str:
    return _name(m.slot_mst, slot_mst_id)


def equip_label(m: Masters, slotitem_id: int) -> str | None:
    item = m.slotitems.get(slotitem_id)
    if item is None:
        return None
    label = slot_name(m, item["slotitemId"])
    if item.get("level"):
        label += f"★{item['level']}"
    if item.get("alv") is not None:
        label += f" 熟練{item['alv']}"
    return label


def match_type(value: str | int, table: dict[int, dict]) -> set[int]:
    if isinstance(value, int) or str(value).isdecimal():
        return {int(value)}
    key = norm(value)
    return {id_ for id_, row in table.items() if key in norm(row.get("name", ""))}


def equipment_type_id(slot_mst: dict) -> int | None:
    t = slot_mst.get("type") or []
    return t[2] if len(t) > 2 else None
