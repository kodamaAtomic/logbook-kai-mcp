"""改修レシピを手動で更新するコマンド（uv run update-recipes）。外部と通信するのはこのコマンドだけ。"""

import json
import os
import urllib.request
from pathlib import Path

from .recipes import DATA_PATH

MAX_BYTES = 20 * 1024 * 1024  # 実データは 1MB 未満。大きすぎる応答は読まない
RECIPES_URL = "https://raw.githubusercontent.com/ElectronicObserverEN/Data/master/Data/EquipmentUpgrades.json"


def main(url: str = RECIPES_URL, dest: Path = DATA_PATH) -> None:
    with urllib.request.urlopen(url, timeout=60) as res:
        body = res.read(MAX_BYTES + 1)
    if len(body) > MAX_BYTES:
        raise ValueError("改修レシピが大きすぎます")
    data = json.loads(body.decode("utf-8-sig"))
    if not isinstance(data, list):
        raise ValueError("改修レシピの形式が想定と違います（配列ではありません）")
    for r in data:
        # recipes.py が読む eq_id と improvement の型だけ確かめる
        if not (isinstance(r, dict) and type(r.get("eq_id")) is int and isinstance(r.get("improvement"), list)):
            raise ValueError("改修レシピの形式が想定と違います（eq_id か improvement が不正です）")
    dest = Path(dest)
    dest.parent.mkdir(parents=True, exist_ok=True)
    tmp = dest.with_suffix(".tmp")
    tmp.write_bytes(body)
    os.replace(tmp, dest)
    print(f"改修レシピを更新しました: {len(data)} 件 -> {dest}")
