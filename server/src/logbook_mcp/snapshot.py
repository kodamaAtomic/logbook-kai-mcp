"""航海日誌改プラグインのスナップショットを取得する。"""

import json
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

SNAPSHOT_URL = "http://127.0.0.1:8791/snapshot"
MISSION_CHECK_URL = "http://127.0.0.1:8791/mission-check"
# プロキシ設定（環境変数・Windows のシステム設定）を無視して直接つなぐ。航海日誌改自身のプロキシを経由させないため
_DIRECT = urllib.request.build_opener(urllib.request.ProxyHandler({}))
UNAVAILABLE_MESSAGE = "航海日誌改が起動していないか、プラグインが読み込まれていません"
STALE_NOTE = "前回終了時のデータです。ゲームを開くと最新になります"
BUSY_MESSAGE = "航海日誌改がデータを更新中です。少し待ってから再試行してください"
OUTDATED_MESSAGE = "航海日誌改のプラグインが古く、この機能に対応していません。plugins フォルダの logbook-mcp-plugin.jar を更新してください"


class SnapshotUnavailable(Exception):
    pass


def fetch_snapshot(url: str = SNAPSHOT_URL, timeout: float = 5.0) -> dict:
    try:
        with _DIRECT.open(url, timeout=timeout) as res:
            return json.loads(res.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        # 503 はプラグインがデータの書き換え中で取り直しに失敗したとき
        message = {503: BUSY_MESSAGE, 404: OUTDATED_MESSAGE}.get(e.code, UNAVAILABLE_MESSAGE)
        raise SnapshotUnavailable(message) from e
    except (OSError, ValueError) as e:  # URLError/HTTPError は OSError、JSONDecodeError は ValueError
        raise SnapshotUnavailable(UNAVAILABLE_MESSAGE) from e


def fetch_mission_check(ships: list[int] | None = None, url: str = MISSION_CHECK_URL) -> dict:
    """遠征の条件と、ships を指定したときはその編成の判定結果をプラグインから取得する。"""
    if ships is not None:
        url += "?" + urllib.parse.urlencode({"ships": ",".join(str(int(s)) for s in ships)}, safe=",")
    return fetch_snapshot(url)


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
