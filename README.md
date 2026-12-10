航海日誌 MCP 連携 (logbook-kai-mcp)
--

### 概要

**logbook-kai-mcp** は、[航海日誌 (logbook-kai)](https://github.com/sakura0689/logbook-kai) が受け取った「艦隊これくしょん ～艦これ～」の艦隊データを、Claude などの AI アシスタントが [MCP (Model Context Protocol)](https://modelcontextprotocol.io/) 経由で読めるようにするためのツールです。

艦隊運用の計画、装備改修の長期計画、イベント攻略の相談などを、手持ちの艦娘・装備・資源を踏まえて AI と行えます。

### logbook-kai-mcp について

logbook-kai-mcp は航海日誌に入れるプラグイン（`logbook-mcp-plugin.jar`）です。プラグイン自身が MCP サーバーとして働き、`http://127.0.0.1:8791/mcp` で AI アシスタントにデータを渡します。この URL はこのパソコンの中からしか使えません。

**「艦隊これくしょん ～艦これ～」サーバーに対する通信内容の改変、追加の通信等は一切行っていません。**

* 航海日誌がすでに受け取ったデータを読むだけです。ゲームの操作はできません。
* 通信の中継・書き換えは行いません（航海日誌のプロキシには手を加えません）。
* 待ち受けは `127.0.0.1`（このパソコン自身）だけです。航海日誌の中で外部へ通信することはありません。外部へ通信するのは、改修レシピを取得するコマンド（`update-recipes`）を手動で実行したときだけです。

ただし、AI が読んだツールの結果は、ほかの会話と同じように AI アシスタントの提供元のサーバーへ送られます。

「艦隊これくしょん ～艦これ～」の運営や航海日誌 (logbook-kai) の作者とは関係のない、非公式のツールです。

[MIT ライセンス](#ライセンス)の下で公開する、自由ソフトウェアです。

### 主な機能

AI から次のツールを使えます。すべて読み取り専用です。

* `get_fleet_summary` : 司令部Lv、艦隊の編成と遠征の帰還時刻、入渠ドック、資源をまとめて確認できます。
* `list_ships` : 艦娘の一覧（Lv、cond、ステータス、近代化改修値、装備、補強増設、札、改装Lv）。艦種・名前・Lv・札で絞り込めます。初期設定ではロックしている艦だけを返します。
* `list_equipment` : 所持装備を種類ごとに集計（改修値ごとの数、装備している艦）。種別・名前・改修値で絞り込めます。
* `get_materials` : 資源8種と所持アイテム（改装設計図、勲章、戦闘詳報など）。
* `get_quests` : 任務の一覧。名前、達成条件、種類、ゲームが示す進捗（50%以上・80%以上）、期限、報酬の資源。名前や番号を指定しないときは、受けている任務だけを返します。指定すると、受けていない任務も探します（ゲームの任務画面で表示されたことのあるものだけ）。
* `get_air_bases` : 基地航空隊の編成、行動半径、熟練度。
* `remodel_candidates` : 改装できるLvに達した艦娘と、必要な設計図などの所持状況。
* `get_improvement_recipes` : 装備の改修レシピ（曜日ごとの二番艦と所持状況、資材・ネジ・消費装備、更新先）。
* `list_expeditions` : 遠征の一覧（所要時間、消費、報酬、成功条件と大成功条件、月次遠征の達成状況）。
* `check_expedition` : 艦娘の編成が遠征の成功条件を満たすか、航海日誌の［遠征確認］と同じ処理で判定します。艦隊を組む前の案も判定できます。

一覧を返すツールは、一度に返す件数に上限があります（`list_ships` は 50 件、`list_equipment` は 100 件、`get_improvement_recipes` は 10 件、`list_expeditions` は 20 件）。全体の件数も返すので、AI は必要に応じて条件を絞るか上限を変えて読み直します。

### 動作環境

* 航海日誌 (logbook-kai) v25 以降（Java 21 版）
* MCP に対応した AI アシスタント（Claude デスクトップアプリで動作確認しています）

Windows と航海日誌 v25.0.10 で動作確認しています。

遠征のツール（`list_expeditions` と `check_expedition`）は、航海日誌の内部の処理を使っています。航海日誌の更新で使えなくなることがあり、そのときはその旨が AI に伝わります。

### 導入の流れ

#### 1. 航海日誌にプラグインを入れる

1. [Releases](https://github.com/kodamaAtomic/logbook-kai-mcp/releases/latest) から `logbook-mcp-plugin.jar` をダウンロードします（自分で作るときは後述の「ビルド方法」を見てください）。
2. 航海日誌を終了します。
3. `logbook-mcp-plugin.jar` を、航海日誌のフォルダにある `plugins` フォルダへコピーします。
4. 航海日誌を起動し、［その他］-［設定］-［プラグインを有効にする］にチェックが入っていることを確かめます（初期設定で入っています）。入っていなければ、チェックを入れて保存し、航海日誌を再起動します。

プラグインが動いているかは、航海日誌を起動した状態でブラウザから `http://127.0.0.1:8791/snapshot` を開くと確認できます（JSON が表示されれば動作しています）。

**ご注意ください**

* `plugins` フォルダに古い `logbook-kai-proxy-plugin.jar`（v16 系向けのプロキシプラグイン）が残っている場合は、別のフォルダへ移してから「プラグインを有効にする」にチェックを入れてください。プラグインを有効にすると、このプロキシプラグインが航海日誌本体のプロキシの代わりに使われます。
* `http://127.0.0.1:8791` は同じパソコンで動いているほかのプログラムからも読めます（艦娘・装備・資源などのデータで、提督名とコメントは含みません）。
* `plugins` フォルダには jar 以外のファイル（`readme.txt` など）を置かないでください。航海日誌が jar として読もうとして、起動時に警告が記録されます。

#### 2. AI アシスタントに登録する

MCP サーバーの URL は `http://127.0.0.1:8791/mcp` です（Streamable HTTP、認証なし）。航海日誌が起動している間だけ使えます。登録の方法は AI アシスタントごとに異なります。以下は各ツールの公式ドキュメントに基づく例です。設定の書き方は変わることがあるので、うまくいかないときは各ツールのドキュメントを確認してください。

**Claude デスクトップアプリ**

Claude デスクトップアプリでは、拡張機能 `logbook-kai-mcp.mcpb` を入れて使います。[Releases](https://github.com/kodamaAtomic/logbook-kai-mcp/releases/latest) からダウンロードしてください。`.mcpb` ファイルをダブルクリックし、［Install］を押します。または、設定の Extensions にある Advanced settings の［Install Extension…］からファイルを選びます。

航海日誌より先にデスクトップアプリを起動しても構いません。そのあいだにツールを使うと、航海日誌に接続できない旨が AI に伝わります。

**Claude Code**

```
claude mcp add --transport http logbook --scope user http://127.0.0.1:8791/mcp
```

**Codex CLI**

`~/.codex/config.toml` に追加します。

```toml
[mcp_servers.logbook]
url = "http://127.0.0.1:8791/mcp"
```

**Gemini CLI**

```
gemini mcp add --transport http -s user logbook http://127.0.0.1:8791/mcp
```

または `~/.gemini/settings.json` に追加します（`url` ではなく `httpUrl` を使います）。

```json
{
  "mcpServers": {
    "logbook": { "httpUrl": "http://127.0.0.1:8791/mcp" }
  }
}
```

**VS Code（GitHub Copilot）**

コマンドパレットで［MCP: Add Server］を実行し、HTTP を選んで `http://127.0.0.1:8791/mcp` を入力します。

**そのほかの AI アシスタント**

* Streamable HTTP に対応していれば、URL `http://127.0.0.1:8791/mcp` をリモート（HTTP）の MCP サーバーとして登録します。
* 標準入出力（stdio）のサーバーしか登録できない場合は、`.mcpb` ファイルを zip として展開し、`node <展開したフォルダ>/server/index.js` を起動コマンドとして登録します（Node.js 18 以降が必要です）。

#### 3. 改修レシピを取得する

`get_improvement_recipes` を使うには、改修レシピのデータが必要です。航海日誌のフォルダで次のコマンドを実行すると取得できます。

```
java -jar plugins/logbook-mcp-plugin.jar update-recipes
```

改修レシピには [Electronic Observer](https://github.com/ElectronicObserverEN/Data) が公開しているデータ（`EquipmentUpgrades.json`）を使わせていただいています。データは航海日誌のフォルダの `logbook-mcp` フォルダに保存されます。新しい装備が実装されたときなどに、同じコマンドで更新してください。航海日誌を起動したままでも実行できます。

### 使い方

航海日誌を起動してゲームを開いた状態で、AI に次のように話しかけます。

* 「改修値つきの装備一覧と資源を見せて」
* 「今週ネジ30本で何を改修するのがいい？」
* 「改装できる艦を、設計図が要るものと要らないものに分けて」
* 「札が付いていない対潜要員を Lv 順に」
* 「海峡警備行動（A2）を大成功させる編成を、手持ちの艦から考えて」

遠征の達成状況は、航海日誌を起動したあと、ゲームで遠征画面を開くと取得されます。任務はゲームで任務画面を開いたときの内容です。

航海日誌を起動した直後でゲームをまだ開いていないときは、前回終了時のデータが返ります（その旨が AI に伝わります）。

### ビルド方法

JDK 21 と bash（Windows では Git Bash など）が必要です。`LOGBOOK_HOME` に `logbook-kai.jar` のあるフォルダを指定します。

```
LOGBOOK_HOME=/path/to/logbook-kai bash plugin/build.sh
LOGBOOK_HOME=/path/to/logbook-kai bash mcpb/build.sh
```

`plugin/out/logbook-mcp-plugin.jar` と `mcpb/out/logbook-kai-mcp.mcpb` ができます。

#### テスト

```
LOGBOOK_HOME=/path/to/logbook-kai bash plugin/test.sh
node --test mcpb/server/index.test.js
```

`plugin/test.sh` は初回に JUnit を Maven Central から取得します。

### ライセンス

* [MIT License](LICENSE)

### 謝辞

* [航海日誌 (logbook-kai)](https://github.com/sakura0689/logbook-kai) : プラグインの組み込み先です。MIT ライセンスで公開されています。
* [Electronic Observer Data](https://github.com/ElectronicObserverEN/Data) : 改修レシピのデータ（`EquipmentUpgrades.json`）の取得元です。ライセンスは明示されていません。
