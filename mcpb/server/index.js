// Claude デスクトップアプリ用の中継。標準入出力の MCP を、航海日誌のプラグイン（127.0.0.1 の POST /mcp）へ渡す。
// 127.0.0.1 以外へは接続しない。npm のパッケージは使わない（Node の標準機能だけ）。
"use strict";
const fs = require("node:fs");
const http = require("node:http");
const path = require("node:path");
const readline = require("node:readline");

const URL_ = new URL(process.env.LOGBOOK_MCP_URL || "http://127.0.0.1:8791/mcp");
if (URL_.protocol !== "http:" || URL_.hostname !== "127.0.0.1") {
  throw new Error("LOGBOOK_MCP_URL は http://127.0.0.1 で始めてください");
}
const TOOLS_FILE = process.env.LOGBOOK_MCP_TOOLS || path.join(__dirname, "tools.json");
const VERSIONS = ["2025-06-18", "2025-03-26", "2024-11-05"];
const UNAVAILABLE =
  "航海日誌に接続できません。航海日誌が起動していて、plugins フォルダに logbook-mcp-plugin.jar が入っているか確認してください";

// 航海日誌には届いたが、正しい応答がなかったとき（プラグインの不具合など）
function failure(msg, reason) {
  if (!msg || typeof msg !== "object" || msg.id === undefined || msg.id === null) return null;
  const text = "航海日誌のプラグインから正しい応答がありませんでした（" + reason + "）。航海日誌のログ（logs フォルダ）を確認してください";
  if (msg.method === "tools/call") {
    return { jsonrpc: "2.0", id: msg.id, result: { content: [{ type: "text", text }], isError: true } };
  }
  return { jsonrpc: "2.0", id: msg.id, error: { code: -32603, message: text } };
}

function write(msg) {
  process.stdout.write(JSON.stringify(msg) + "\n");
}

function post(body) {
  return new Promise((resolve, reject) => {
    const req = http.request(
      URL_,
      { method: "POST", headers: { "Content-Type": "application/json", Accept: "application/json" }, timeout: 60000 },
      (res) => {
        const chunks = [];
        // 本文の途中で接続が切れたときも、止まらずにエラーとして返す
        res.on("error", reject);
        res.on("close", () => res.complete || reject(new Error("応答が途中で切れました")));
        res.on("data", (c) => chunks.push(c));
        res.on("end", () => resolve({ status: res.statusCode, body: Buffer.concat(chunks).toString("utf8") }));
      },
    );
    req.on("timeout", () => req.destroy(new Error("timeout")));
    req.on("error", reject);
    req.end(body);
  });
}

// 航海日誌が動いていないとき（デスクトップアプリを先に起動したときなど）の代わりの応答。
// ツール一覧は同梱の tools.json から返し、ツールの呼び出しには接続できない旨を返す。
function offline(msg) {
  if (msg.id === undefined || msg.id === null) return null;
  const ok = (result) => ({ jsonrpc: "2.0", id: msg.id, result });
  switch (msg.method) {
    case "initialize": {
      const v = msg.params && msg.params.protocolVersion;
      return ok({
        protocolVersion: VERSIONS.includes(v) ? v : VERSIONS[0],
        capabilities: { tools: { listChanged: false } },
        serverInfo: { name: "logbook-kai-mcp", version: "bridge" },
      });
    }
    case "ping":
      return ok({});
    case "tools/list":
      return ok(JSON.parse(fs.readFileSync(TOOLS_FILE, "utf8")));
    case "tools/call":
      return ok({ content: [{ type: "text", text: UNAVAILABLE }], isError: true });
    default:
      return { jsonrpc: "2.0", id: msg.id, error: { code: -32601, message: "Method not found" } };
  }
}

async function handle(line) {
  if (!line.trim()) return;
  let msg;
  try {
    msg = JSON.parse(line);
  } catch {
    return write({ jsonrpc: "2.0", id: null, error: { code: -32700, message: "Parse error" } });
  }
  try {
    const res = await post(line);
    if (res.status === 202) return;
    if (res.status === 200) return write(JSON.parse(res.body));
    throw new Error("HTTP " + res.status);
  } catch (e) {
    process.stderr.write("logbook-kai-mcp: " + e.message + "\n");
    // 接続を断られたときだけ、航海日誌が起動していないとみなす
    const r = e.code === "ECONNREFUSED" ? offline(msg) : failure(msg, e.message);
    if (r) write(r);
  }
}

// 1行ずつ順に処理する（応答の順序を保つ）
let chain = Promise.resolve();
readline.createInterface({ input: process.stdin }).on("line", (line) => {
  chain = chain.then(() => handle(line));
});
