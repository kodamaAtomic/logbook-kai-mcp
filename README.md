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

[MIT ライセンス](#ライセンス)の下で公開する、自由ソフトウェアです。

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

* 航海日誌のプラグイン: 航海日誌 (logbook-kai) v25 以降（Java 21 版）
* MCP サーバー: Python 3.12 以降と [uv](https://docs.astral.sh/uv/)、MCP に対応した AI アシスタント（Claude デスクトップアプリで動作確認しています）

Windows で動作確認しています。

### 導入の流れ

このリポジトリが用意しているのは次の2つです。

* `plugin/` : 航海日誌に入れるプラグイン（`logbook-mcp-plugin.jar`）
* `server/` : AI アシスタントから使う MCP サーバー

航海日誌へのプラグインの組み込みは、下の「1.」の手順で行ってください。AI アシスタントへの MCP サーバーの登録は、使っている AI アシスタントや環境によって方法が異なるため、各自の環境に合わせて行ってください（「2.」に参考例を載せています）。

#### 1. 航海日誌にプラグインを入れる

1. `logbook-mcp-plugin.jar` を用意します（後述の「ビルド方法」で作れます）。
2. 航海日誌を終了します。
3. `logbook-mcp-plugin.jar` を、航海日誌のフォルダにある `plugins` フォルダへコピーします。
4. 航海日誌を起動し、［その他］-［設定］-［プラグインを有効にする］にチェックを入れて保存し、航海日誌を再起動します。

プラグインが動いているかは、航海日誌を起動した状態でブラウザから `http://127.0.0.1:8791/snapshot` を開くと確認できます（JSON が表示されれば動作しています）。

**ご注意ください**

* `plugins` フォルダに古い `logbook-kai-proxy-plugin.jar`（v16 系向けのプロキシプラグイン）が残っている場合は、別のフォルダへ移してから「プラグインを有効にする」にしてください。プラグインを有効にすると、このプロキシプラグインが航海日誌本体のプロキシの代わりに使われます。
* `plugins` フォルダには jar 以外のファイル（`readme.txt` など）を置かないでください。航海日誌が jar として読もうとして、起動時に警告が記録されます。

#### 2. AI アシスタントに MCP サーバーを登録する（各自の環境で）

MCP サーバーは、`server/` フォルダで次のコマンドを実行すると、stdio で通信する MCP サーバーとして起動します。この起動コマンドを、お使いの AI アシスタントに「ローカル MCP サーバー」として登録してください。

```
uv --directory <このリポジトリのフォルダ>/server run logbook-mcp
```

参考として、Claude デスクトップアプリの場合は、設定ファイル（Windows では `%APPDATA%\Claude\claude_desktop_config.json`）の `mcpServers` に次のように追加し、アプリを完全に終了してから起動し直します。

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

* URL を入力して追加する「コネクタ」ではありません。`http://127.0.0.1:8791` はプラグインがデータを渡すための窓口で、MCP サーバーではありません。
* パソコンに `uv` が複数ある場合は、`command` に `uv` の絶対パスを書くと確実です。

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

logbook-kai-mcp は [MIT License](LICENSE) で公開しています（Copyright (c) 2026 kodamaAtomic）。

* 対象は、このリポジトリに含まれるプログラム（`plugin/` と `server/`）と文書です。
* 商用・非商用を問わず、利用・改変・再配布ができます。再配布するときは、著作権表示と [LICENSE](LICENSE) の許諾表示を含めてください。
* 無保証です。このソフトウェアの利用によって生じた損害について、作者は責任を負いません。
* `uv run update-recipes` で取得する改修レシピのデータ（`server/data/`）は、このリポジトリに含まれず、このライセンスの対象外です。

### 関連プロジェクト

* [航海日誌 (logbook-kai)](https://github.com/sakura0689/logbook-kai) : このプラグインが組み込まれる本体です。MIT ライセンスで公開されています。
* [Electronic Observer Data](https://github.com/ElectronicObserverEN/Data) : 改修レシピのデータ（`EquipmentUpgrades.json`）の取得元です。リポジトリにライセンスが明示されていないため、logbook-kai-mcp はこのデータを同梱・再配布せず、各自が `update-recipes` で取得する形にしています。
