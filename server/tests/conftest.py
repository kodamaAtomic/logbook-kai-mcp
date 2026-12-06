import json
from pathlib import Path

import pytest

FIXTURES = Path(__file__).parent / "fixtures"


@pytest.fixture
def snap():
    return json.loads((FIXTURES / "snapshot_small.json").read_text(encoding="utf-8"))
