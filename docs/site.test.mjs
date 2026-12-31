// node docs/site.test.mjs: adb.js against a simulated car, what grants.js makes of its answers, and the links and words of the pages.
import assert from "node:assert/strict";
import { constants, createPublicKey, publicDecrypt, randomBytes } from "node:crypto";
import { existsSync, readFileSync, readdirSync } from "node:fs";
import { Adb, forgetKey, isLost, loadKey, publicKey } from "./adb.js";
import { PACKAGE, forCar, granted, isGiven } from "./grants.js";

const kept = new Map();
const store = { getItem: (k) => kept.get(k) ?? null, setItem: (k, v) => kept.set(k, v), removeItem: (k) => kept.delete(k) };
const key = await loadKey(store);
assert.deepEqual(await loadKey(store), key, "the key is kept");
const saved = kept.get("cardeck.adbkey");
kept.set("cardeck.adbkey", '{"n":1,"e":"AQAB"}');
assert.notEqual((await loadKey(store)).n, key.n, "a broken key is made again");
forgetKey(store);
assert.equal(kept.size, 0);
kept.set("cardeck.adbkey", saved);

const b64 = (n) => Buffer.from(n.toString(16).padStart(512, "0"), "hex").toString("base64url");
const pub = createPublicKey({ key: { kty: "RSA", n: b64(key.n), e: "AQAB" }, format: "jwk" });
const isSigned = (token, signature) => {
  const info = publicDecrypt({ key: pub, padding: constants.RSA_PKCS1_PADDING }, signature);
  return info.subarray(-20).equals(Buffer.from(token)) && info.length === 35;
};

// Android's form of the key, read back as Android does.
const form = Buffer.from(publicKey(key));
assert.equal(form.length, 524);
assert.equal(form.readUInt32LE(0), 64);
const big = (b) => BigInt("0x" + Buffer.from(b).reverse().toString("hex"));
assert.equal(big(form.subarray(8, 264)), key.n);
assert.equal((BigInt(form.readUInt32LE(4)) * key.n) % (1n << 32n), (1n << 32n) - 1n, "n0inv");
assert.equal(big(form.subarray(264, 520)), (1n << 4096n) % key.n);
assert.equal(form.readUInt32LE(520), 65537);

/** The other end of the cable. [trusts]: whether it knows the key already; [silent]: nobody answers its question;
 * [room]: bytes that fit; [says]: the answer to a command. */
class FakeCar {
  opened = false; toHost = []; waiting = []; files = {}; asked = false; ran = []; zeros = 0;
  constructor({ trusts = true, max = 4096, refuse = false, silent = false, room = Infinity, says = null, claim = null } = {}) {
    Object.assign(this, { trusts, max, refuse, silent, room, says, claim });
  }
  configuration = { interfaces: [{ interfaceNumber: 3, alternate: { alternateSetting: 0 }, alternates: [{
    alternateSetting: 0, interfaceClass: 0xff, interfaceSubclass: 0x42, interfaceProtocol: 1,
    endpoints: [{ direction: "in", endpointNumber: 1, packetSize: 512 }, { direction: "out", endpointNumber: 2, packetSize: 512 }],
  }] }] };
  async open() { this.opened = true; }
  async close() { this.opened = false; this.waiting.splice(0).forEach((r) => r()); }
  async claimInterface(n) { assert.equal(n, 3); if (this.claim) throw this.claim; }
  async transferIn(_, length) {
    while (this.opened && !this.toHost.length) await new Promise((r) => this.waiting.push(r));
    if (!this.opened) throw new DOMException("The transfer was cancelled.", "AbortError");
    const next = this.toHost[0];
    const part = next.subarray(0, length);
    if (part.length === next.length) this.toHost.shift(); else this.toHost[0] = next.subarray(length);
    return { status: "ok", data: new DataView(Uint8Array.from(part).buffer) };
  }
  async transferOut(_, bytes) {
    const b = Buffer.from(bytes);
    if (this.head) {
      assert.equal(b.length, this.head.readUInt32LE(12));
      assert.equal(b.reduce((a, x) => a + x, 0), this.head.readUInt32LE(16), "checksum");
      const head = this.head; this.head = null;
      this.needsZero = b.length % 512 === 0;
      this.message(head, b);
    } else if (b.length === 0) {
      assert(this.needsZero); this.needsZero = false; this.zeros++;
    } else {
      assert(!this.needsZero, "a full transfer must be ended");
      assert.equal(b.length, 24);
      assert.equal((b.readUInt32LE(0) ^ b.readUInt32LE(20)) >>> 0, 0xffffffff);
      if (b.readUInt32LE(12)) this.head = b; else this.message(b, Buffer.alloc(0));
    }
    return { status: "ok" };
  }
  send(name, arg0, arg1, data = Buffer.alloc(0)) {
    const head = Buffer.alloc(24);
    head.write(name); head.writeUInt32LE(arg0, 4); head.writeUInt32LE(arg1, 8); head.writeUInt32LE(data.length, 12);
    head.writeUInt32LE((head.readUInt32LE(0) ^ 0xffffffff) >>> 0, 20);
    this.toHost.push(head); if (data.length) this.toHost.push(data);
    this.waiting.splice(0).forEach((r) => r());
  }
  message(head, data) {
    const name = head.toString("latin1", 0, 4), arg0 = head.readUInt32LE(4), arg1 = head.readUInt32LE(8);
    const token = () => this.send("AUTH", 1, 0, (this.token = randomBytes(20)));
    if (name === "CNXN") {
      // Rubbish of an earlier page first: it must be passed over.
      this.toHost.push(Buffer.from("rubbish")); this.send("WRTE", 9, 9, Buffer.from("old"));
      token();
    } else if (name === "AUTH" && arg0 === 2) {
      assert(isSigned(this.token, data), "signature");
      if (this.trusts) this.send("CNXN", 0x01000001, this.max, Buffer.from("device::")); else token();
    } else if (name === "AUTH" && arg0 === 3) {
      assert.match(data.toString(), /^[A-Za-z0-9+/=]{700} CarDeck-setup\0$/);
      if (!this.silent) this.send("CNXN", 0x01000001, this.max, Buffer.from("device::"));
    } else if (name === "OPEN") {
      const service = data.toString().replace(/\0$/, "");
      if (this.refuse) return this.send("CLSE", 0, arg0);
      this.send("OKAY", 77, arg0);
      this.sync = service === "sync:" ? Buffer.alloc(0) : null;
      if (this.sync) return;
      this.ran.push(service);
      // In two pieces; the second waits for its OKAY as a car does.
      this.rest = Buffer.from(this.says ? "\n" : "á\n"); this.host = arg0;
      this.send("WRTE", 77, arg0, Buffer.from(this.says ? this.says(service.slice(5)) || "\n" : `${service} says `));
    } else if (name === "OKAY") {
      assert.deepEqual([arg0, arg1], [this.host, 77]);
      if (this.rest) { this.send("WRTE", 77, arg0, this.rest); this.rest = null; } else if (!this.sync) this.send("CLSE", 77, arg0);
    } else if (name === "WRTE") {
      this.host = arg0; assert(data.length <= this.max);
      this.send("OKAY", 77, arg0);
      this.sync = Buffer.concat([this.sync, data]);
      this.files_();
    } else if (name === "CLSE" && this.sync) { this.send("CLSE", 77, arg0); this.sync = null; }
  }
  files_() {
    while (this.sync.length >= 8) {
      const id = this.sync.toString("latin1", 0, 4), n = this.sync.readUInt32LE(4);
      if (id === "DONE") {
        this.sync = this.sync.subarray(8);
        const bad = this.path.startsWith("/system");
        const why = Buffer.from("read-only");
        const answer = Buffer.alloc(8); answer.write(bad ? "FAIL" : "OKAY"); answer.writeUInt32LE(bad ? why.length : 0, 4);
        this.send("WRTE", 77, this.host, bad ? Buffer.concat([answer, why]) : answer);
        continue;
      }
      if (id === "QUIT") { this.sync = this.sync.subarray(8); continue; }
      if (this.sync.length < 8 + n) return;
      if (id === "DATA" && this.files[this.path].length + n > this.room) {
        // It says why, and closes with the sender still writing.
        const why = Buffer.from("write failed: No space left on device");
        const answer = Buffer.alloc(8); answer.write("FAIL"); answer.writeUInt32LE(why.length, 4);
        this.send("WRTE", 77, this.host, Buffer.concat([answer, why]));
        this.send("CLSE", 77, this.host);
        this.sync = Buffer.alloc(0);
        return;
      }
      const body = this.sync.subarray(8, 8 + n); this.sync = this.sync.subarray(8 + n);
      if (id === "SEND") { this.path = body.toString(); this.files[this.path] = Buffer.alloc(0); }
      else { assert.equal(id, "DATA"); this.files[this.path] = Buffer.concat([this.files[this.path], body]); }
    }
  }
}

for (const max of [4096, 1024 * 1024]) {
  const car = new FakeCar({ max });
  const adb = await Adb.connect(car, key, () => assert.fail("a known key must not ask"));
  // Two at once wait for each other.
  assert.deepEqual(await Promise.all([adb.shell("one"), adb.shell("two")]), ["exec:one says á", "exec:two says á"]);
  const apk = randomBytes(300_001);
  const seen = [];
  await adb.push("/data/local/tmp/cd.apk", new Blob([apk]), 0o644, (p) => seen.push(p));
  assert(car.files["/data/local/tmp/cd.apk,33188"].equals(apk));
  assert.equal(seen.at(-1), 1);
  assert(car.zeros > 0);
  await assert.rejects(adb.push("/system/x", new Blob(["x"]), 0o644), /read-only/);
  assert.equal(await adb.shell("after"), "exec:after says á", "it still works after a refused copy");
  await assert.rejects(adb.shell("pm install x"), /drop/);
}

let asked = 0;
await Adb.connect(new FakeCar({ trusts: false }), key, () => asked++);
assert.equal(asked, 1);
await assert.rejects((await Adb.connect(new FakeCar({ refuse: true }), key)).shell("no"), /refused/);
const held = new FakeCar({ claim: new DOMException("Unable to claim interface.", "NetworkError") });
await assert.rejects(Adb.connect(held, key), /claim/);
assert(!held.opened, "a device that could not be claimed is let go");
assert(isLost(new DOMException("gone", "NetworkError")) && isLost(new Error("USB read: stall")));
assert(!isLost(new Error("write failed: No space left on device")) && !isLost(new Error("device 'x' not found")));
console.log("adb.js: all passed");

const dump = `Packages:
  Package [com.carlosrpg.cardeck] (abc):
    versionName=0.2.0
    install permissions:
      android.permission.DUMP: granted=true
      android.permission.WRITE_SECURE_SETTINGS: granted=false
    User 0: ceDataInode=1 installed=true
      runtime permissions:
        android.permission.ACCESS_FINE_LOCATION: granted=true, flags=[ ]
    User 10: ceDataInode=2 installed=true
      runtime permissions:
        android.permission.ACCESS_FINE_LOCATION: granted=false
        android.permission.ACCESS_COARSE_LOCATION: granted=true`;
assert(granted(dump, "android.permission.DUMP", "10"));
assert(!granted(dump, "android.permission.WRITE_SECURE_SETTINGS", "10"));
assert(granted(dump, "android.permission.ACCESS_COARSE_LOCATION", "10"));
assert(!granted(dump, "android.permission.ACCESS_FINE_LOCATION", "10"), "given only to another user");
assert(granted(dump, "android.permission.ACCESS_FINE_LOCATION", "0"));

const answers = async (command) => {
  if (command.startsWith("dumpsys")) return dump;
  if (command.startsWith("appops")) return "SYSTEM_ALERT_WINDOW: allow; time=+1s ago";
  return `a.b/.C:${PACKAGE}/${PACKAGE}.notifications.DeckNotificationListener`;
};
// Every command on the page can be sent and checked, in both languages the same ones.
const commandsOf = (page) => [...readFileSync(new URL(page, import.meta.url), "utf8")
  .matchAll(/<li class="grant"[^]*?<\/li>/g)].flatMap(([li]) => [...li.matchAll(/<code>([^<]+)<\/code>/g)].map((m) => m[1]));
const commands = commandsOf("index.html");
assert.deepEqual(commandsOf("pt/index.html"), commands);
assert(commands.length >= 9);
for (const command of commands) {
  const sent = forCar(command, "12");
  assert(!/adb|install|\b10\b/.test(sent) && /\b12\b/.test(sent), sent);
  assert.equal(typeof await isGiven(sent, "12", answers), "boolean");
}
assert(await isGiven(forCar(commands.find((c) => c.includes("allow_listener")), "10"), "10", answers));
assert(await isGiven(forCar(commands.find((c) => c.includes("ALERT_WINDOW")), "10"), "10", answers));
console.log("grants.js and the pages: all passed");

// Every link and picture is there, and both languages have the same parts in the same order.
const pages = Object.fromEntries(["index.html", "guide.html", "pt/index.html", "pt/guide.html"]
  .map((name) => [name, readFileSync(new URL(name, import.meta.url), "utf8")]));
const idsOf = (html) => [...html.matchAll(/ id="([^"]+)"/g)].map((m) => m[1]);
for (const [name, html] of Object.entries(pages)) {
  assert.equal(new Set(idsOf(html)).size, idsOf(html).length, `${name}: an id twice`);
  for (const [, to] of html.matchAll(/ (?:href|src|srcset)="([^"]+)"/g)) {
    if (/^https:/.test(to)) continue;
    const url = new URL(to, new URL(name, import.meta.url));
    const id = url.hash.slice(1);
    url.hash = "";
    if (url.pathname.endsWith("/")) url.pathname += "index.html";
    assert(existsSync(url), `${name}: ${to} is not there`);
    if (id) assert(idsOf(readFileSync(url, "utf8")).includes(id), `${name}: ${to} leads nowhere`);
  }
}
for (const name of ["index.html", "guide.html"]) {
  const shape = (html) => [...html.matchAll(/<(section|details|h[1-4]|li|dt|tr|img|pre)\b(?: id="([^"]+)")?/g)].map((m) => `${m[1]} ${m[2] ?? ""}`);
  assert.deepEqual(shape(pages[`pt/${name}`]), shape(pages[name]), `${name}: the languages differ`);
}

// What the guide shows in bold is written in the app, in that language, word for word.
const words = (folder) => {
  const values = new URL(`../app/src/main/res/${folder}/`, import.meta.url);
  return readdirSync(values).filter((file) => file.startsWith("strings")).map((file) => readFileSync(new URL(file, values), "utf8")).join("").replaceAll("\\'", "'");
};
for (const [name, folder] of [["guide.html", "values"], ["pt/guide.html", "values-pt-rBR"]]) {
  const app = new Set([...words(folder).matchAll(/>([^<>]+)<\/(?:string|item)>/g)].map((m) => m[1].replace(/: %1\$s$/, "")));
  const unknown = [...pages[name].matchAll(/<b>([^<]+)<\/b>/g)].map((m) => m[1]).filter((w) => !app.has(w));
  assert.deepEqual(unknown, [], `${name}: not the app's words`);
}
console.log("links, languages and names: all passed");

// ---- The panel itself, on a stand-in for the page.
const parts = new Map();
const part = () => ({ dataset: {}, textContent: "", hidden: false, on: {}, append() {}, querySelectorAll: () => [],
  addEventListener(name, run) { this.on[name] = run; }, click() { assert(!this.disabled && !this.hidden, "cannot be clicked"); this.on.click(); } });
const $ = (id) => parts.get(id) ?? parts.set(id, part()).get(id);
globalThis.document = { documentElement: { lang: "en" }, getElementById: $, querySelectorAll: () => [], createElement: part };
globalThis.localStorage = store;
let car;
Object.defineProperty(globalThis, "navigator", { value: { usb: { requestDevice: async () => car } }, configurable: true });
const published = {};
const publish = async (version, bytes) => Object.assign(published, { version, bytes, size: bytes.length,
  sha256: Buffer.from(await crypto.subtle.digest("SHA-256", bytes)).toString("hex") });
globalThis.fetch = async (url) => {
  if (published.offline) throw new TypeError("no network");
  if (url.pathname.endsWith("version.json")) return new Response(JSON.stringify({ ...published, bytes: undefined }));
  if (url.pathname.endsWith("car-setup.sh")) return new Response("script");
  // Only the newest file is on the site.
  return url.searchParams.get("v") === published.version ? new Response(published.bytes) : new Response("", { status: 404 });
};
const until = async (what, why) => {
  for (let i = 0; i < 400; i++) { if (what()) return; await new Promise((r) => setTimeout(r, 5)); }
  assert.fail(`${why}: "${$("status").textContent}"`);
};
const status = (pattern) => until(() => pattern.test($("status").textContent), String(pattern));
const idle = () => until(() => !$("forget").disabled, "still busy");

await publish("0.2.0", randomBytes(20_000));
await import("./setup.js");
await until(() => /0\.2\.0/.test($("version").textContent), "the published version");
assert.match($("version").textContent, /^Connect first/);
assert($("publish").disabled);

// Nobody answers the car's question: Cancel ends the wait, and a second try works.
car = new FakeCar({ trusts: false, silent: true });
$("connect").click();
await status(/Look at the car/);
assert.equal($("disconnect").textContent, "Cancel");
$("disconnect").click();
await status(/cancelled/);
await idle();
assert(!car.opened && !$("connect").hidden && $("disconnect").hidden);

// A disk that fills up is told as that, with the connection still there.
let there = "";
const says = (command) => command === "am get-current-user" ? "10"
  : command.startsWith("sh ") ? ((there = published.version), "CD_RESULT:ok")
  : command.startsWith("pm list") && there ? `package:${PACKAGE}` : command.startsWith("dumpsys package") ? `versionName=${there}` : "";
car = new FakeCar({ says, room: 10_000 });
$("connect").click();
await status(/Install CarDeck above/);
await idle();
$("publish").click();
await status(/no room/);
await idle();
assert(car.opened && $("connect").hidden);
assert(car.ran.at(-1).includes("rm -f"), "nothing is left behind");

// A version published while the page was open.
car.room = Infinity;
await publish("0.2.1", randomBytes(30_000));
$("publish").click();
await status(/All set/);
await idle();
assert(car.files["/data/local/tmp/cd.apk,33188"].equals(published.bytes));
assert.match($("version").textContent, /On the car: 0\.2\.1 · published: 0\.2\.1/);
published.offline = true;
$("publish").click();
await status(/could not be downloaded/);
await idle();

// The cable is pulled.
const pulled = car;
$("disconnect").click();
await idle();
assert(!pulled.opened);
car = new FakeCar({ says });
$("connect").click();
await status(/All set/);
await idle();
published.offline = false;
car.transferOut = async () => { throw new DOMException("The device was disconnected.", "NotFoundError"); };
$("publish").click();
await status(/connection was lost/);
await idle();
$("forget").click();
await status(/Key forgotten/);
assert(!kept.has("cardeck.adbkey"));
console.log("setup.js: all passed");
