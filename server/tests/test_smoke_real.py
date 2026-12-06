"""実データでの確認。LOGBOOK_CONFIG_DIR に航海日誌改の config ディレクトリを渡したときだけ動く。"""

import os
from pathlib import Path

import pytest

from logbook_mcp import tools
from logbook_mcp.recipes import DATA_PATH, improvement_recipes, load_recipes
from logbook_mcp.snapshot import load_config_dir

CONFIG_DIR = os.environ.get("LOGBOOK_CONFIG_DIR")
pytestmark = pytest.mark.skipif(not CONFIG_DIR, reason="LOGBOOK_CONFIG_DIR が未設定")


def test_all_tools_on_real_data():
    snap = load_config_dir(Path(CONFIG_DIR))
    assert len(tools.list_ships(snap)) >= 1
    tools.list_equipment(snap, min_improvement=1)
    tools.fleet_summary(snap)
    tools.materials(snap)
    tools.air_bases(snap)
    tools.remodel_candidates(snap)
    if DATA_PATH.exists():
        assert improvement_recipes(snap, load_recipes(), "12.7cm")
