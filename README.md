航海日誌改 MCP 連携 (logbook-mcp)
--

### 概要

**logbook-mcp** は、[航海日誌 (logbook-kai)](https://github.com/sakura0689/logbook-kai) が受け取った「艦隊これくしょん ～艦これ～」の艦隊データを、Claude などの AI アシスタントが [MCP (Model Context Protocol)](https://modelcontextprotocol.io/) 経由で読めるようにするためのツールです。

艦隊運用の計画、装備改修の長期計画、イベント攻略の相談などを、手持ちの艦娘・装備・資源を踏まえて AI と行えます。

### logbook-mcp について

logbook-mcp は次の2つで構成されています。

* 航海日誌のプラグイン（Java）: 航海日誌が持っているデータを、このパソコンの中だけで読める形（`http://127.0.0.1:8791/snapshot`）で公開します。
* MCP サーバー（Python）: 上のデータを読み、AI 向けのツールとして提供します。

**「艦隊これくしょん ～艦これ～」サーバーに対する通信内容の改変、追加の通信等は一切行っていません。**

* 航海日誌がすでに受け取ったデータを読むだけです。ゲームの操作はできません。
* 通信の中継・書き換えは行いません（航海日誌のプロキシには手を加えません）。
* 待ち受けは `127.0.0.1`（このパソコン自身）だけです。外部へ通信するのは、改修レシピを手動で更新するコマンド（`update-recipes`）を実行したときだけです。

MIT ライセンスの下で公開する、自由ソフトウェアです。

### 主な機能

AI から次のツールを使えます。すべて読み取り専用です。

* `get_fleet_summary` : 司令部Lv、艦隊の編成と遠征の帰還時刻、入渠ドック、資源をまとめて確認できます。
* `list_ships` : 艦娘の一覧（Lv、cond、ステータス、近代化改修値、装備、補強増設、札、改装Lv）。艦種・名前・Lv・札で絞り込めます。
* `list_equipment` : 所持装備を種類ごとに集計（改修値ごとの数、装備している艦）。種別・名前・改修値で絞り込めます。
* `get_materials` : 資源8種と所持アイテム（改装設計図、勲章、戦闘詳報など）。
* `get_air_bases` : 基地航空隊の編成、行動半径、熟練度。
* `remodel_candidates` : 改装できるLvに達した艦娘と、必要な設計図などの所持状況。
* `get_improvement_recipes` : 装備の改修レシピ（曜日ごとの二番艦と所持状況、資材・ネジ・消費装備、更新先）。

### 動作環境

* 航海日誌 (logbook-kai) v25 以降（Java 21 版）
* Python 3.12 以降と [uv](https://docs.astral.sh/uv/)
* MCP に対応した AI アシスタント（Claude デスクトップアプリで動作確認しています）

Windows で動作確認しています。

### 導入方法

#### 1. プラグインを入れる

1. 航海日誌を終了します。
2. `logbook-mcp-plugin.jar` を航海日誌の `plugins` フォルダにコピーします（ビルド方法は後述）。
3. 航海日誌を起動し、［その他］-［設定］-［プラグインを有効にする］にチェックを入れて保存し、航海日誌を再起動します。

**ご注意ください**

`plugins` フォルダに古い `logbook-kai-proxy-plugin.jar`（v16 系向けのプロキシプラグイン）が残っている場合は、別のフォルダへ移してから「プラグインを有効にする」にしてください。プラグインを有効にすると、このプロキシプラグインが航海日誌本体のプロキシの代わりに使われます。

プラグインが動いているかは、航海日誌を起動した状態でブラウザから `http://127.0.0.1:8791/snapshot` を開くと確認できます（JSON が表示されれば動作しています）。

#### 2. MCP サーバーを登録する

このリポジトリを任意の場所に置き、Claude デスクトップアプリの設定ファイル（Windows では `%APPDATA%\Claude\claude_desktop_config.json`）の `mcpServers` に次を追加して、アプリを再起動します。

```json
{
  "mcpServers": {
    "logbook": {
      "command": "uv",
      "args": ["--directory", "C:\\path\\to\\logbook-kai-mcp\\server", "run", "logbook-mcp"]
    }
  }
}
```

#### 3. 改修レシピを取得する

```
cd server
uv run update-recipes
```

改修レシピは [Electronic Observer](https://github.com/ElectronicObserverEN/Data) が公開しているデータ（`EquipmentUpgrades.json`）を使わせていただいています。データは `server/data/` に保存され、このリポジトリには含まれません。新しい装備が実装されたときなどに、同じコマンドで更新してください。

### 使い方

航海日誌を起動してゲームを開いた状態で、AI に次のように話しかけます。

* 「改修値つきの装備一覧と資源を見せて」
* 「今週ネジ30本で何を改修するのがいい？」
* 「改装できる艦を、設計図が要るものと要らないものに分けて」
* 「札が付いていない対潜要員を Lv 順に」

航海日誌を起動した直後でゲームをまだ開いていないときは、前回終了時のデータが返ります（その旨が AI に伝わります）。

### ビルド方法

#### プラグイン

JDK 21 が必要です。`LOGBOOK_HOME` に `logbook-kai.jar` のあるフォルダを指定してビルドします。

```
LOGBOOK_HOME=/path/to/logbook-kai bash plugin/build.sh
```

`plugin/out/logbook-mcp-plugin.jar` ができます。

#### MCP サーバーのテスト

```
cd server
uv run pytest
```

### ライセンス

[MIT License](LICENSE)

航海日誌 (logbook-kai) は MIT ライセンスで公開されています。改修レシピのデータは Electronic Observer のプロジェクトによるものです。
