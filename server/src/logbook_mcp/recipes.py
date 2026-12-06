"""改修レシピ（Electronic Observer の EquipmentUpgrades.json）と手持ちの突き合わせ。"""

import json
from pathlib import Path

from .masters import build_masters, match_type, ship_name, slot_name

DATA_PATH = Path(__file__).resolve().parents[2] / "data" / "EquipmentUpgrades.json"
RECIPES_MISSING = "改修レシピがありません。uv run update-recipes を実行してください"
# days は .NET の System.DayOfWeek（0=日曜）。根拠:
# https://github.com/ElectronicObserverEN/ElectronicObserver/blob/main/ElectronicObserver.Core/Types/Serialization/EquipmentUpgrade/EquipmentUpgradeHelpersModel.cs
DAY_NAMES = ["日", "月", "火", "水", "木", "金", "土"]
PHASES = {"p1": "★0-5", "p2": "★6-9", "conv": "更新"}


class RecipesMissing(Exception):
    pass


def load_recipes(path: Path = DATA_PATH) -> list:
    try:
        return json.loads(Path(path).read_text(encoding="utf-8-sig"))
    except FileNotFoundError as e:
        raise RecipesMissing(RECIPES_MISSING) from e


def _phase(m, cost: dict | None) -> dict | None:
    if not cost:
        return None
    return {
        **{k: cost.get(k) for k in ("devmats", "devmats_sli", "screws", "screws_sli")},
        "equips": [{"name": slot_name(m, e["id"]), "count": e["eq_count"]} for e in cost.get("equips") or []],
        "consumable": [{"name": m.useitem_mst.get(c["id"], {}).get("name", f"アイテム{c['id']}"), "count": c.get("eq_count")}
                       for c in cost.get("consumable") or []],
    }


def improvement_recipes(snap, recipes: list, equipment: str | int) -> list[dict]:
    m = build_masters(snap)
    owned_ship_ids = {s["shipId"] for s in m.ships.values()}
    by_eq = {r["eq_id"]: r for r in recipes}
    ids = match_type(equipment, m.slot_mst)
    result = []
    for eq_id in sorted(ids):
        owned: dict[str, int] = {}
        for item in m.slotitems.values():
            if item["slotitemId"] == eq_id:
                lv = str(item.get("level") or 0)
                owned[lv] = owned.get(lv, 0) + 1
        recs = []
        for imp in (by_eq.get(eq_id) or {}).get("improvement") or []:
            costs = imp.get("costs") or {}
            convert = imp.get("convert")
            recs.append({
                "helpers": [{"days": [DAY_NAMES[d] for d in h.get("days") or []],
                             "ships": [{"name": ship_name(m, sid), "owned": sid in owned_ship_ids} for sid in h.get("ship_ids") or []]}
                            for h in imp.get("helpers") or []],
                "cost": {k: costs.get(k) for k in ("fuel", "ammo", "steel", "baux")},
                **{label: _phase(m, costs.get(key)) for key, label in PHASES.items()},
                "converts_to": slot_name(m, convert["id_after"]) if convert else None,
            })
        result.append({"id": eq_id, "name": slot_name(m, eq_id), "owned_by_level": owned, "recipes": recs})
    return result
