"""改修レシピを手動で更新するコマンド（uv run update-recipes）。外部と通信するのはこのコマンドだけ。"""

import json
import os
import urllib.request
from pathlib import Path

from .recipes import DATA_PATH

RECIPES_URL = "https://raw.githubusercontent.com/ElectronicObserverEN/Data/master/Data/EquipmentUpgrades.json"


def main(url: str = RECIPES_URL, dest: Path = DATA_PATH) -> None:
    with urllib.request.urlopen(url, timeout=60) as res:
        body = res.read()
    data = json.loads(body.decode("utf-8-sig"))
    if not isinstance(data, list):
        raise ValueError("改修レシピの形式が想定と違います（配列ではありません）")
    dest = Path(dest)
    dest.parent.mkdir(parents=True, exist_ok=True)
    tmp = dest.with_suffix(".tmp")
    tmp.write_bytes(body)
    os.replace(tmp, dest)
    print(f"改修レシピを更新しました: {len(data)} 件 -> {dest}")
