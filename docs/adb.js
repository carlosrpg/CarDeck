// A small ADB client over WebUSB: what the setup page needs and no more. Written for this page, so that no script of others is loaded.
// One request at a time: open a stream, read it to its end. site.test.mjs runs it against a simulated car.
const [CNXN, AUTH, OPEN, OKAY, WRTE, CLSE] = ["CNXN", "AUTH", "OPEN", "OKAY", "WRTE", "CLSE"].map((s) => u32(text(s)));
const VERSION = 0x01000001;
const MAX_IN = 256 * 1024;
const FILTER = { classCode: 0xff, subclassCode: 0x42, protocolCode: 1 };

function text(s) { return new TextEncoder().encode(s); }
function u32(bytes, at = 0) { return new DataView(bytes.buffer, bytes.byteOffset).getUint32(at, true); }
function le32(...values) {
  const out = new DataView(new ArrayBuffer(values.length * 4));
  values.forEach((v, i) => out.setUint32(i * 4, v >>> 0, true));
  return new Uint8Array(out.buffer);
}
function join(...parts) {
  const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0));
  let at = 0;
  for (const p of parts) { out.set(p, at); at += p.length; }
  return out;
}

// ---- The key of this browser: the car asks once whether to trust it.
const toBig = (bytes) => BigInt("0x" + [...bytes].map((b) => b.toString(16).padStart(2, "0")).join(""));
const fromBig = (n) => Uint8Array.from(n.toString(16).padStart(512, "0").match(/../g), (h) => parseInt(h, 16));
const fromB64Url = (s) => Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0));
const toB64 = (bytes) => btoa(String.fromCharCode(...bytes));

function modPow(base, exponent, modulus) {
  let result = 1n;
  for (base %= modulus; exponent > 0n; exponent >>= 1n) {
    if (exponent & 1n) result = (result * base) % modulus;
    base = (base * base) % modulus;
  }
  return result;
}

// ADB signs the 20 bytes themselves as if they were a SHA-1, which the browser's own signing cannot do.
export function sign(token, { n, d }) {
  const digestInfo = Uint8Array.of(0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14);
  const tail = join(digestInfo, token);
  const block = join(Uint8Array.of(0, 1), new Uint8Array(253 - tail.length).fill(0xff), Uint8Array.of(0), tail);
  return fromBig(modPow(toBig(block), d, n));
}

// The public key in Android's own form: words, -1/n mod 2^32, n, 2^4096 mod n, exponent; all with the low bytes first.
export function publicKey({ n, e }) {
  const word = 1n << 32n;
  let inverse = 1n;
  for (let i = 0; i < 5; i++) inverse = (inverse * (2n - (n % word) * inverse % word + word)) % word;
  return join(le32(64, Number(word - inverse)), fromBig(n).reverse(), fromBig((1n << 4096n) % n).reverse(), le32(Number(e)));
}

const KEY = "cardeck.adbkey";
export const forgetKey = (store = globalThis.localStorage) => store.removeItem(KEY);

export async function loadKey(store = globalThis.localStorage) {
  let jwk = null;
  try { jwk = JSON.parse(store.getItem(KEY)); } catch { /* a new one, then */ }
  if (![jwk?.n, jwk?.e, jwk?.d].every((part) => typeof part === "string" && /^[\w-]+$/.test(part))) {
    const usage = { name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: Uint8Array.of(1, 0, 1), hash: "SHA-1" };
    const pair = await crypto.subtle.generateKey(usage, true, ["sign", "verify"]);
    const { n, e, d } = await crypto.subtle.exportKey("jwk", pair.privateKey);
    jwk = { n, e, d };
    // Without a place to keep it the car only asks again next time.
    try { store.setItem(KEY, JSON.stringify(jwk)); } catch { /* private window */ }
  }
  return Object.fromEntries(["n", "e", "d"].map((name) => [name, toBig(fromB64Url(jwk[name]))]));
}

// ---- The connection.
/** The cable or the device went away: what the browser throws, or a transfer that failed. The car's own refusals are not this. */
export const isLost = (e) => e instanceof DOMException || /^USB (read|write): /.test(e?.message);
export const supported = () => !!globalThis.navigator?.usb;
export const pickDevice = () => navigator.usb.requestDevice({ filters: [FILTER] }).catch((e) => {
  if (e.name === "NotFoundError") return null; // nothing chosen
  throw e;
});

export class Adb {
  #device; #in; #out; #interface; #max = 4096; #next = 1; #queue = Promise.resolve();

  /** [onAsk]: the car is asking its user whether to trust this browser. */
  static async connect(device, key, onAsk = () => {}) {
    const adb = new Adb();
    try {
      await adb.#claim(device);
      await adb.#handshake(key, onAsk);
    } catch (e) {
      await device.close().catch(() => {});
      throw e;
    }
    return adb;
  }

  async #claim(device) {
    this.#device = device;
    await device.open();
    if (!device.configuration) await device.selectConfiguration(1);
    for (const face of device.configuration.interfaces) {
      const way = face.alternates.find((a) =>
        a.interfaceClass === FILTER.classCode && a.interfaceSubclass === FILTER.subclassCode && a.interfaceProtocol === FILTER.protocolCode);
      if (!way) continue;
      await device.claimInterface(face.interfaceNumber);
      if (face.alternate.alternateSetting !== way.alternateSetting) {
        await device.selectAlternateInterface(face.interfaceNumber, way.alternateSetting);
      }
      this.#interface = face.interfaceNumber;
      this.#in = way.endpoints.find((e) => e.direction === "in");
      this.#out = way.endpoints.find((e) => e.direction === "out");
      return;
    }
    throw new Error("no ADB interface on this device");
  }

  async #handshake(key, onAsk) {
    await this.#send(CNXN, VERSION, MAX_IN, text("host::\0"));
    for (let tries = 0; ;) {
      const m = await this.#read();
      if (m.command === CNXN) {
        this.#max = Math.min(m.arg1, MAX_IN);
        return;
      }
      if (m.command !== AUTH || m.arg0 !== 1) continue; // left over from an earlier connection
      if (tries++ === 0) {
        await this.#send(AUTH, 2, 0, sign(m.data, key));
      } else {
        onAsk();
        await this.#send(AUTH, 3, 0, text(`${toB64(publicKey(key))} CarDeck-setup\0`));
      }
    }
  }

  async #send(command, arg0, arg1, data = new Uint8Array()) {
    const sum = data.reduce((a, b) => a + b, 0);
    await this.#write(le32(command, arg0, arg1, data.length, sum, ~command));
    if (!data.length) return;
    await this.#write(data);
    // USB ends a transfer with a packet that is not full.
    if (data.length % this.#out.packetSize === 0) await this.#write(new Uint8Array());
  }

  async #write(bytes) {
    const r = await this.#device.transferOut(this.#out.endpointNumber, bytes);
    if (r.status !== "ok") throw new Error(`USB write: ${r.status}`);
  }

  async #receive(length) {
    const r = await this.#device.transferIn(this.#in.endpointNumber, length);
    if (r.status !== "ok") throw new Error(`USB read: ${r.status}`);
    return new Uint8Array(r.data.buffer, r.data.byteOffset, r.data.byteLength);
  }

  async #read() {
    for (;;) {
      const head = await this.#receive(this.#in.packetSize);
      // Anything else is the end of a message to an earlier page.
      if (head.length !== 24 || ((u32(head) ^ u32(head, 20)) >>> 0) !== 0xffffffff) continue;
      const length = u32(head, 12);
      if (length > MAX_IN) throw new Error("the car sent too long a message");
      let data = new Uint8Array();
      while (data.length < length) data = join(data, await this.#receive(length - data.length));
      return { command: u32(head), arg0: u32(head, 4), arg1: u32(head, 8), data };
    }
  }

  /** One stream from its opening to its end; [talk] gets its write and read. Later calls wait for it. */
  #stream(service, talk) {
    const run = this.#queue.then(async () => {
      const local = this.#next++;
      let remote = 0;
      let open = true;
      let received = new Uint8Array();
      // Handles one message; true when it was the car's OKAY.
      const step = async () => {
        const m = await this.#read();
        if (m.arg1 !== local) return false; // of a stream that is over
        if (m.command === OKAY) { remote = m.arg0; return true; }
        if (m.command === CLSE) { open = false; await this.#send(CLSE, local, m.arg0); }
        if (m.command === WRTE) { received = join(received, m.data); await this.#send(OKAY, local, remote); }
        return false;
      };
      const write = async (bytes) => {
        for (let at = 0; at < bytes.length; at += this.#max) {
          // Of a copy that failed it says why before it closes: the bytes after its "FAIL" and a length.
          if (!open) throw new Error(new TextDecoder().decode(received.slice(8)) || "the car closed the connection");
          await this.#send(WRTE, local, remote, bytes.subarray(at, at + this.#max));
          while (open && !(await step())) { /* what it says meanwhile is kept */ }
        }
      };
      /** [length] bytes, or all until the end. */
      const read = async (length) => {
        while (open && (length === undefined || received.length < length)) await step();
        if (length !== undefined && received.length < length) throw new Error("the car closed the connection");
        const out = received.slice(0, length);
        received = received.slice(out.length);
        return out;
      };
      await this.#send(OPEN, local, 0, text(`${service}\0`));
      while (open && !(await step())) { /* waits for the answer */ }
      if (!remote) throw new Error(`the car refused "${service.slice(0, 60)}"`);
      const result = await talk(write, read);
      if (open) {
        await this.#send(CLSE, local, remote);
        while (open) if (await step()) break;
      }
      return result;
    });
    this.#queue = run.catch(() => {});
    return run;
  }

  /** What the command wrote, errors too. The car's adbd drops every line with the word "install";
   * capitals, as in REQUEST_INSTALL_PACKAGES, are taken to pass (not yet tried). */
  async shell(command) {
    if (/install/.test(command)) throw new Error("the car would drop this command");
    return new TextDecoder().decode(await this.#stream(`exec:${command}`, (_, read) => read())).trim();
  }

  async push(path, blob, mode, onProgress = () => {}) {
    await this.#stream("sync:", async (write, read) => {
      const to = text(`${path},${0o100000 | mode}`);
      await write(join(text("SEND"), le32(to.length), to));
      // With its eight bytes of head one piece is one message, and no more than the 64 KiB of the protocol.
      const size = Math.min(this.#max, 64 * 1024) - 8;
      for (let at = 0; at < blob.size; at += size) {
        const piece = new Uint8Array(await blob.slice(at, at + size).arrayBuffer());
        await write(join(text("DATA"), le32(piece.length), piece));
        onProgress(Math.min(1, (at + size) / blob.size));
      }
      await write(join(text("DONE"), le32(Date.now() / 1000)));
      const answer = await read(8);
      if (u32(answer) !== u32(text("OKAY"))) throw new Error(new TextDecoder().decode(await read(u32(answer, 4))) || "copy failed");
      await write(join(text("QUIT"), le32(0)));
    });
  }

  close() { return this.#device.close(); }
}
