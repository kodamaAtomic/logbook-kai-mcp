"""航海日誌改のデータを読み取り専用で公開する MCP サーバー（stdio）。"""

import json

from mcp.server.mcpserver import MCPServer
from mcp.types import ToolAnnotations

from . import missions, tools
from .recipes import RecipesMissing, improvement_recipes, load_recipes
from .snapshot import SnapshotUnavailable, fetch_mission_check, fetch_snapshot, stale_note

mcp = MCPServer(
    "logbook",
    instructions="航海日誌改が受け取った艦これの艦隊データを読み取り専用で返す。艦隊運用・改修計画・イベント攻略の相談に使う。",
)
READ_ONLY = ToolAnnotations(read_only_hint=True, open_world_hint=False)


def tool(fn):
    # 構造化出力を切り、詰めた JSON テキストだけを返す（二重化とインデントで Claude の文脈を浪費しないため）
    return mcp.tool(annotations=READ_ONLY, structured_output=False)(fn)


def as_text(result: dict | str) -> str:
    return result if isinstance(result, str) else json.dumps(result, ensure_ascii=False, separators=(",", ":"))


def run_tool(fn, *args, fetch=None, **kw) -> dict | str:
    try:
        snap = (fetch or fetch_snapshot)()
        result = {"data": fn(snap, *args, **kw)}
    except (SnapshotUnavailable, RecipesMissing, missions.InvalidArgument) as e:
        return str(e)
    if note := stale_note(snap):
        result["note"] = note
    return result


def _limited(fn, limit: int):
    """一覧が Claude の文脈に収まるよう件数を絞る（艦娘700隻で約280KBになるため）。"""
    def wrapped(snap, **kw):
        items = fn(snap, **kw)
        return {"total": len(items), "items": items[:max(limit, 0)]}
    return wrapped


@tool
def get_fleet_summary() -> str:
    """司令部Lv、艦娘・装備の保有数、第1〜4艦隊の編成と遠征状況（帰還時刻）、入渠ドック、資源をまとめて返す。最初に全体を把握するときに使う。"""
    return as_text(run_tool(tools.fleet_summary))


@tool
def list_ships(name: str | None = None, ship_type: str | None = None, min_level: int | None = None,
               max_level: int | None = None, locked_only: bool = True, sally_area: int | None = None, limit: int = 50) -> str:
    """艦娘の一覧。名前・艦種（「駆逐艦」「軽巡」など部分一致）・Lv の範囲（min_level〜max_level）・札（出撃海域番号）で絞り込める。
    各艦の Lv、cond、HP、ステータス[現在,最大]、近代化改修値、装備（★改修値・熟練度）、補強増設、札、改装（必要Lvと改装先）を返す。
    ステータスの現在値は装備込み。locked_only=True（既定）ではロックしている艦だけを返す。
    Lv の高い順に最大 limit 件を返し、total に該当数を入れる。total が limit より多いときは結果が欠けているので、
    艦種や Lv の範囲で絞り込むか limit を増やす（低 Lv の艦を探すときは max_level を使う）。"""
    return as_text(run_tool(_limited(tools.list_ships, limit), name=name, ship_type=ship_type,
                            min_level=min_level, max_level=max_level, locked_only=locked_only,
                            sally_area=sally_area))


@tool
def list_equipment(name: str | None = None, type: str | None = None, min_improvement: int = 0,
                   unequipped_only: bool = False, limit: int = 100) -> str:
    """所持装備を種類ごとに集計した一覧。名前・装備種別（「小口径主砲」「艦上戦闘機」など部分一致）・最低改修値・未装備のみで絞り込める。
    総数、改修値ごとの数、主要ステータス、装備している艦を返す。名前順に最大 limit 件を返し、total に該当数を入れる。
    total が limit より多いときは結果が欠けているので、種別や名前で絞り込むか limit を増やす。"""
    return as_text(run_tool(_limited(tools.list_equipment, limit), name=name, type=type,
                            min_improvement=min_improvement, unequipped_only=unequipped_only))


@tool
def get_materials() -> str:
    """資源8種（燃料・弾薬・鋼材・ボーキサイト・高速建造材・高速修復材・開発資材・改修資材）と、所持アイテム（改装設計図・勲章・戦闘詳報など）の数を返す。"""
    return as_text(run_tool(tools.materials))


@tool
def get_air_bases() -> str:
    """基地航空隊の一覧。海域ごとの各航空隊の行動、行動半径、中隊ごとの装備（★改修値・熟練度）・機数・cond を返す。"""
    return as_text(run_tool(tools.air_bases))


@tool
def remodel_candidates() -> str:
    """改装できるLvに達している艦娘の一覧。改装先と、必要な改装設計図・カタパルト・戦闘詳報などの必要数と所持数を返す。"""
    return as_text(run_tool(tools.remodel_candidates))


@tool
def get_improvement_recipes(equipment: str, limit: int = 10) -> str:
    """装備の改修レシピ（明石の改修工廠）。装備名の部分一致かマスタIDで指定する。
    曜日ごとの二番艦（所持しているか）、★0-5／★6-9／更新それぞれの資材・ネジ・消費装備、更新先、手持ちの改修値ごとの数を返す。
    データは Electronic Observer のもので、手元のファイルが古い場合がある。二番艦が空のレシピはデータ元に記載がない。
    装備 ID 順に最大 limit 件を返し、total に該当数を入れる。total が多いときは装備名をより詳しく指定する。"""
    return as_text(run_tool(_limited(lambda snap: improvement_recipes(snap, load_recipes(), equipment), limit)))


@tool
def list_expeditions(name: str | None = None, limit: int = 20) -> str:
    """遠征の一覧と成功条件。遠征 ID・表示番号（「A5」など）・名前の部分一致で絞り込める。
    所要時間、燃料・弾薬の消費、報酬アイテム、獲得資源の目安（画面の表示段階）、サンプル編成、
    成功条件と大成功条件（航海日誌の［遠征確認］と同じ定義）、月次遠征かどうか、達成状況を返す。
    state（達成・未達成・未挑戦）は、ゲームで遠征画面を開いたときに取得される。null は航海日誌の起動後にまだ開いていないことを表す。
    ID 順に最大 limit 件を返し、total に該当数を入れる。編成を考えるときは、条件を満たす艦を list_ships で探し、check_expedition で確かめる。"""
    return as_text(run_tool(_limited(lambda snap: missions.expeditions(snap, fetch_mission_check(), name), limit)))


@tool
def check_expedition(ship_ids: list[int] | None = None, fleet: int | None = None, expedition: str | None = None) -> str:
    """艦娘の編成が遠征の成功条件を満たすか、航海日誌の［遠征確認］と同じ処理で判定する。
    ship_ids に list_ships の id を旗艦から順に指定する（艦隊を組む前の案も判定できる）か、fleet に艦隊番号（2〜4）を指定する。
    expedition（遠征 ID・表示番号・名前の部分一致）を指定すると、その遠征の条件ごとの判定（○／×）と現在の値を返す。
    省くと、成功条件を満たす遠征の一覧を返す。判定は航海日誌の定義によるもので、対潜値などは少なめに見積もっている。"""
    def fn(snap):
        if ship_ids:
            ids = ship_ids
        elif fleet is not None:
            ids = missions.fleet_ship_ids(snap, fleet)
        else:
            raise missions.InvalidArgument("ship_ids か fleet を指定してください")
        if len(ids) > missions.MAX_SHIPS:
            raise missions.InvalidArgument(f"1艦隊は最大{missions.MAX_SHIPS}隻です")
        return missions.check_fleet(snap, fetch_mission_check(ships=ids), ids, expedition)

    return as_text(run_tool(fn))


def main() -> None:
    mcp.run()
