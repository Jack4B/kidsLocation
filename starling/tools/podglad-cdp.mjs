const l = await (await fetch("http://127.0.0.1:9333/json")).json();
const ws = new WebSocket(l.find((x) => x.type === "page").webSocketDebuggerUrl);
await new Promise((r) => (ws.onopen = r));
let n = 0; const wait = new Map();
ws.onmessage = (m) => { const d = JSON.parse(m.data); if (d.id) wait.get(d.id)?.(d); else if (/exception|consoleAPI|Log/.test(d.method)) console.log("LOG", JSON.stringify(d.params).slice(0, 400)); };
const send = (method, params = {}) => new Promise((r) => { wait.set(++n, r); ws.send(JSON.stringify({ id: n, method, params })); });
await send("Runtime.enable"); await send("Log.enable");
const r = await send("Runtime.evaluate", { expression: process.argv[2], awaitPromise: true, returnByValue: true });
console.log("CDP", JSON.stringify(r.result).slice(0, 600)); await new Promise((r) => setTimeout(r, +process.argv[3] || 0)); process.exit(0);
