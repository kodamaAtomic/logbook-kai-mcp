"""航海日誌改プラグインのスナップショットを取得する。"""

import json
import time
import urllib.error
import urllib.request
from pathlib import Path

SNAPSHOT_URL = "http://127.0.0.1:8791/snapshot"
UNAVAILABLE_MESSAGE = "航海日誌改が起動していないか、プラグインが読み込まれていません"
STALE_NOTE = "前回終了時のデータです。ゲームを開くと最新になります"


class SnapshotUnavailable(Exception):
    pass


def fetch_snapshot(url: str = SNAPSHOT_URL, timeout: float = 5.0) -> dict:
    try:
        with urllib.request.urlopen(url, timeout=timeout) as res:
            return json.loads(res.read().decode("utf-8"))
    except (OSError, ValueError) as e:  # URLError/HTTPError は OSError、JSONDecodeError は ValueError
        raise SnapshotUnavailable(UNAVAILABLE_MESSAGE) from e


def load_config_dir(path: Path) -> dict:
    """航海日誌改の config ディレクトリから /snapshot と同じ形を組み立てる（実データでの確認用）。"""
    snap: dict = {}
    for f in Path(path).glob("logbook.bean.*.json"):
        snap[f.name.removeprefix("logbook.bean.").removesuffix(".json")] = json.loads(f.read_text(encoding="utf-8"))
    if "AppCondition" in snap:
        snap["AppCondition"] = {"material": snap["AppCondition"].get("material")}
    snap["servedAt"] = int(time.time() * 1000)
    snap["lastPortAt"] = None
    return snap


def stale_note(snap: dict) -> str | None:
    return STALE_NOTE if snap.get("lastPortAt") is None else None
