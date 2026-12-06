// node --test mcpb/server で実行する。中継（index.js）を子プロセスで起動し、偽の航海日誌（HTTP）とつなぐ。
const { test } = require("node:test");
const assert = require("node:assert");
const http = require("node:http");
const path = require("node:path");
const { spawn } = require("node:child_process");
const readline = require("node:readline");

const TOOLS = path.join(__dirname, "test-tools.json");

function startBridge(url) {
  const child = spawn(process.execPath, [path.join(__dirname, "index.js")], {
    env: { ...process.env, LOGBOOK_MCP_URL: url, LOGBOOK_MCP_TOOLS: TOOLS },
  });
  const lines = readline.createInterface({ input: child.stdout });
  const queue = [];
  const waiters = [];
  lines.on("line", (line) => {
    const msg = JSON.parse(line);
    const w = waiters.shift();
    if (w) w(msg);
    else queue.push(msg);
  });
  return {
    send(msg) {
      child.stdin.write((typeof msg === "string" ? msg : JSON.stringify(msg)) + "\n");
    },
    next() {
      return queue.length ? Promise.resolve(queue.shift()) : new Promise((r) => waiters.push(r));
    },
    close() {
      child.stdin.end();
      child.kill();
    },
  };
}

function fakeLogbook(handler) {
  return new Promise((resolve) => {
    const seen = [];
    const server = http.createServer((req, res) => {
      let body = "";
      req.on("data", (c) => (body += c));
      req.on("end", () => {
        seen.push({ headers: req.headers, body: JSON.parse(body) });
        handler(JSON.parse(body), res);
      });
    });
    server.listen(0, "127.0.0.1", () => resolve({ server, seen, url: `http://127.0.0.1:${server.address().port}/mcp` }));
  });
}

test("要求を航海日誌へ中継し、応答を返す", { timeout: 5000 }, async () => {
  const fake = await fakeLogbook((msg, res) => {
    if (msg.id === undefined) {
      res.writeHead(202);
      return res.end();
    }
    res.writeHead(200, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { echoed: msg.method } }));
  });
  const bridge = startBridge(fake.url);
  try {
    bridge.send({ jsonrpc: "2.0", method: "notifications/initialized" });
    bridge.send({ jsonrpc: "2.0", id: 7, method: "tools/call", params: { name: "get_materials" } });
    assert.deepStrictEqual(await bridge.next(), { jsonrpc: "2.0", id: 7, result: { echoed: "tools/call" } });
    assert.strictEqual(fake.seen[0].body.method, "notifications/initialized");
    assert.match(fake.seen[1].headers["content-type"], /^application\/json/);
  } finally {
    bridge.close();
    fake.server.close();
  }
});

test("航海日誌が動いていなくても、初期化とツール一覧には答える", { timeout: 5000 }, async () => {
  const bridge = startBridge("http://127.0.0.1:9/mcp");
  try {
    bridge.send({ jsonrpc: "2.0", id: 1, method: "initialize", params: { protocolVersion: "2025-03-26" } });
    const init = await bridge.next();
    assert.strictEqual(init.id, 1);
    assert.strictEqual(init.result.protocolVersion, "2025-03-26");
    assert.ok(init.result.capabilities.tools);
    bridge.send({ jsonrpc: "2.0", id: 2, method: "tools/list" });
    const list = await bridge.next();
    assert.deepStrictEqual(list.result.tools.map((t) => t.name), ["get_materials"]);
    bridge.send({ jsonrpc: "2.0", id: 3, method: "tools/call", params: { name: "get_materials" } });
    const call = await bridge.next();
    assert.strictEqual(call.result.isError, true);
    assert.match(call.result.content[0].text, /航海日誌に接続できません/);
    bridge.send({ jsonrpc: "2.0", id: 4, method: "ping" });
    assert.deepStrictEqual((await bridge.next()).result, {});
  } finally {
    bridge.close();
  }
});

test("壊れた行には parse error を返す", { timeout: 5000 }, async () => {
  const bridge = startBridge("http://127.0.0.1:9/mcp");
  try {
    bridge.send("not json");
    const r = await bridge.next();
    assert.strictEqual(r.error.code, -32700);
  } finally {
    bridge.close();
  }
});

test("航海日誌がエラーを返したときは、起動していないとは言わない", { timeout: 5000 }, async () => {
  const fake = await fakeLogbook((msg, res) => {
    res.writeHead(500);
    res.end("internal");
  });
  const bridge = startBridge(fake.url);
  try {
    bridge.send({ jsonrpc: "2.0", id: 1, method: "tools/call", params: { name: "get_materials" } });
    const call = await bridge.next();
    assert.strictEqual(call.id, 1);
    assert.strictEqual(call.result.isError, true);
    assert.doesNotMatch(call.result.content[0].text, /航海日誌に接続できません/);
    assert.match(call.result.content[0].text, /500/);
  } finally {
    bridge.close();
    fake.server.close();
  }
});

test("応答の途中で接続が切れても、止まらずに次の要求を処理する", { timeout: 5000 }, async () => {
  const fake = await fakeLogbook((msg, res) => {
    if (msg.id === 1) {
      res.writeHead(200, { "Content-Type": "application/json", "Content-Length": "100" });
      res.write("{");
      return setTimeout(() => res.socket.destroy(), 50);
    }
    res.writeHead(200, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: {} }));
  });
  const bridge = startBridge(fake.url);
  try {
    bridge.send({ jsonrpc: "2.0", id: 1, method: "tools/call", params: { name: "get_materials" } });
    bridge.send({ jsonrpc: "2.0", id: 2, method: "ping" });
    const first = await bridge.next();
    assert.strictEqual(first.id, 1);
    assert.strictEqual(first.result.isError, true);
    assert.deepStrictEqual(await bridge.next(), { jsonrpc: "2.0", id: 2, result: {} });
  } finally {
    bridge.close();
    fake.server.close();
  }
});
