// The setup panel: installs CarDeck on the head unit and gives it the permissions of the list on the page, over a USB cable.
import { Adb, forgetKey, isLost, loadKey, pickDevice, supported } from "./adb.js";
import { PACKAGE, forCar, isGiven } from "./grants.js";

const T = document.documentElement.lang.startsWith("pt") ? {
  noUsb: "Este navegador não fala com aparelhos USB. Abra esta página no Chrome ou no Edge, em um computador ou celular Android.",
  start: "Conecte o cabo e escolha a central.", none: "Nenhum aparelho escolhido.", opening: "Conectando…",
  ask: "Olhe a tela do carro: aceite a depuração USB e marque para sempre permitir.",
  busy: "Outro programa está usando a porta USB. No computador, rode adb kill-server e tente de novo.",
  cant: (m) => `Não foi possível conectar: ${m}`, lost: "A conexão caiu. Confira o cabo e conecte de novo.",
  cancel: "Cancelar", disconnect: "Desconectar", cancelled: "Conexão cancelada.", connectFirst: "Conecte primeiro",
  full: "Não há espaço no carro. Libere espaço e tente de novo.", forgotten: "Chave esquecida. Na próxima conexão o carro pergunta de novo.",
  onCar: (v) => `No carro: ${v}`, notOnCar: "Ainda não está no carro", latest: (v) => `publicada: ${v}`, noLatest: "nenhuma versão publicada aqui ainda",
  downloading: "Baixando a versão publicada…", damaged: "O arquivo baixado não é o publicado. Tente de novo em alguns minutos.",
  noDownload: "Não foi possível baixar o arquivo.", sending: (p) => `Copiando para o carro: ${p}%`, putting: "Instalando no carro…",
  installed: "Instalado.", copied: "O carro recusou a instalação pelo cabo. O arquivo CarDeck.apk foi copiado para a pasta Download do carro: abra-o com um gerenciador de arquivos. Se não estiver lá, instale por um pen drive.",
  failed: "Não deu certo. Os detalhes estão no registro abaixo.",
  missing: (n) => n === 1 ? "Falta 1 permissão." : `Faltam ${n} permissões.`, all: "Tudo pronto. O CarDeck já pode ser usado no carro.",
  first: "Instale o CarDeck acima; depois as permissões podem ser dadas.", given: "Concedida", give: "Conceder", working: "Aguarde…",
} : {
  noUsb: "This browser cannot talk to USB devices. Open this page in Chrome or Edge, on a computer or an Android phone.",
  start: "Plug the cable in and pick the head unit.", none: "No device was picked.", opening: "Connecting…",
  ask: "Look at the car's screen: allow USB debugging, and tick to always allow it.",
  busy: "Another program is using the USB port. On the computer run adb kill-server and try again.",
  cant: (m) => `Could not connect: ${m}`, lost: "The connection was lost. Check the cable and connect again.",
  cancel: "Cancel", disconnect: "Disconnect", cancelled: "Connection cancelled.", connectFirst: "Connect first",
  full: "The car has no room left. Free some space and try again.", forgotten: "Key forgotten. The car asks again at the next connection.",
  onCar: (v) => `On the car: ${v}`, notOnCar: "Not on the car yet", latest: (v) => `published: ${v}`, noLatest: "no version published here yet",
  downloading: "Downloading the published version…", damaged: "The download is not the file that was published. Try again in a few minutes.",
  noDownload: "The file could not be downloaded.", sending: (p) => `Copying to the car: ${p}%`, putting: "Installing on the car…",
  installed: "Installed.", copied: "The car refused the install over the cable. The file CarDeck.apk was copied to the car's Download folder: open it with a file manager. If it is not there, install from a USB stick.",
  failed: "That did not work. The log below has the details.",
  missing: (n) => n === 1 ? "1 permission is missing." : `${n} permissions are missing.`, all: "All set. CarDeck is ready in the car.",
  first: "Install CarDeck above; after that the permissions can be given.", given: "Given", give: "Give", working: "Wait…",
};

const $ = (id) => document.getElementById(id);
const LATEST = new URL("latest/", import.meta.url);
const rows = [...document.querySelectorAll("#grants .grant")].map((row) => {
  const button = document.createElement("button");
  button.className = "btn small";
  button.textContent = T.give;
  button.addEventListener("click", () => work(() => give([entry])));
  row.append(button);
  const entry = { row, button, commands: [...row.querySelectorAll("code")].map((c) => c.textContent), given: null };
  return entry;
});
let adb = null;
/** The device being connected to: the car may wait for ever for an answer to its question. */
let connecting = null;
let user = "10";
let onCar = null;
let latest = null;
let busy = false;

function say(text, tone = "") {
  $("status").textContent = text;
  $("status").dataset.tone = tone;
}

function log(line) {
  $("log").hidden = false;
  $("log").textContent += `${line}\n`;
  $("log").scrollTop = $("log").scrollHeight;
}

async function sh(command) {
  return adb.shell(command);
}

function draw() {
  $("connect").hidden = !!adb || !!connecting;
  $("disconnect").hidden = !adb && !connecting;
  $("disconnect").textContent = connecting ? T.cancel : T.disconnect;
  $("connect").disabled = !supported() || busy;
  $("disconnect").disabled = busy && !connecting;
  $("forget").disabled = busy;
  $("publish").disabled = !adb || busy || !latest;
  $("choose").disabled = !adb || busy;
  $("version").textContent = [!adb ? T.connectFirst : onCar ? T.onCar(onCar) : T.notOnCar, latest ? T.latest(latest.version) : T.noLatest].join(" · ");
  for (const { row, button, given } of rows) {
    row.dataset.state = given === null ? "unknown" : given ? "ok" : "missing";
    button.textContent = given ? T.given : T.give;
    button.disabled = !adb || busy || given !== false;
  }
  $("all").disabled = !adb || busy || !rows.some((r) => r.given === false);
}

const isFull = (answer) => /no space left|insufficient_storage|not enough space/i.test(answer);

/** One thing at a time; whatever goes wrong is told. */
async function work(what) {
  if (busy) return;
  busy = true;
  draw();
  try {
    await what();
  } catch (e) {
    log(`! ${e.message ?? e}`);
    if (isLost(e)) {
      await disconnect();
      say(T.lost, "error");
    } else {
      say(isFull(e.message) ? T.full : T.failed, "error");
    }
  } finally {
    busy = false;
    draw();
  }
}

async function connect() {
  let device;
  try {
    device = await pickDevice();
    if (!device) return say(T.none);
    say(T.opening);
    const key = await loadKey();
    connecting = device;
    draw();
    const made = await Adb.connect(device, key, () => connecting && say(T.ask, "warn"));
    if (!connecting) {
      await made.close().catch(() => {});
      return say(T.cancelled);
    }
    adb = made;
    connecting = null;
    draw();
  } catch (e) {
    if (device && !connecting) return say(T.cancelled);
    connecting = null;
    log(`! ${e.message ?? e}`);
    return say(/claim|in use|access denied|open/i.test(String(e.message)) ? T.busy : T.cant(e.message), "error");
  }
  user = /^\d+$/.exec(await sh("am get-current-user"))?.[0] ?? "10";
  $("device").textContent = `${await sh("getprop ro.product.model")} · Android ${await sh("getprop ro.build.version.release")}`;
  await look();
}

/** Closing the device ends the wait for the car. */
function cancel() {
  const device = connecting;
  connecting = null;
  device.close().catch(() => {});
}

async function disconnect() {
  await adb?.close().catch(() => {});
  adb = null;
  onCar = null;
  rows.forEach((r) => (r.given = null));
  $("device").textContent = "";
}

/** The car refused one command: that permission stays missing, and the others go on. A lost connection ends the work. */
const dropped = (e) => {
  if (isLost(e)) throw e;
  log(`! ${e.message ?? e}`);
  return false;
};

async function look() {
  const there = (await sh(`pm list packages --user ${user} ${PACKAGE}`)).split("\n").some((l) => l.trim() === `package:${PACKAGE}`);
  onCar = there ? /versionName=(\S+)/.exec(await sh(`dumpsys package ${PACKAGE}`))?.[1] ?? "?" : null;
  for (const r of rows) {
    r.given = there ? true : null;
    if (there) for (const c of r.commands) r.given &&= await isGiven(forCar(c, user), user, sh).catch(dropped);
  }
  const missing = rows.filter((r) => r.given === false).length;
  if (!there) say(T.first, "warn");
  else say(missing ? T.missing(missing) : T.all, missing ? "warn" : "ok");
}

async function give(entries) {
  say(T.working);
  for (const { commands } of entries) {
    for (const command of commands) {
      const line = forCar(command, user);
      log(`$ ${line}`);
      const answer = await sh(line).catch(dropped);
      if (answer) log(answer);
    }
  }
  // It switches its own accessibility service on when it is opened.
  await open();
  await look();
}

const open = () => sh(`am start --user ${user} -n ${PACKAGE}/.shell.BackdropActivity`).then(log);

async function put(apk) {
  const script = await fetch(new URL("car-setup.sh", import.meta.url)).then((r) => (r.ok ? r.blob() : Promise.reject(new Error("car-setup.sh"))));
  let result;
  let answer;
  try {
    await adb.push("/data/local/tmp/cd.apk", apk, 0o644, (p) => say(T.sending(Math.round(p * 100))));
    await adb.push("/data/local/tmp/cd_r.sh", script, 0o755);
    say(T.putting);
    answer = await sh("sh /data/local/tmp/cd_r.sh");
    log(answer);
    result = /CD_RESULT:(\w+)/.exec(answer)?.[1];
  } finally {
    // The script does it too; this is for a copy that ended before it ran.
    await sh("rm -f /data/local/tmp/cd.apk /data/local/tmp/cd_r.sh").catch(() => {});
  }
  if (result === "ok") {
    log(T.installed);
    await open();
    await look();
  } else {
    await look();
    if (isFull(answer)) say(T.full, "error");
    else say(result === "copied" ? T.copied : T.failed, result === "copied" ? "warn" : "error");
  }
}

const published = () => fetch(new URL(`version.json?t=${Date.now()}`, LATEST)).then((r) => (r.ok ? r.json() : null)).catch(() => null);

async function putLatest() {
  say(T.downloading);
  // The page may have been open since before the last release, and only the newest file is kept.
  latest = await published() ?? latest;
  draw();
  const answer = await fetch(new URL(`CarDeck.apk?v=${latest.version}`, LATEST)).catch(() => null);
  if (!answer?.ok) return say(T.noDownload, "error");
  const bytes = await answer.arrayBuffer();
  const hash = [...new Uint8Array(await crypto.subtle.digest("SHA-256", bytes))].map((b) => b.toString(16).padStart(2, "0")).join("");
  if (hash !== latest.sha256) return say(T.damaged, "error");
  await put(new Blob([bytes]));
}

$("connect").addEventListener("click", () => work(connect));
$("disconnect").addEventListener("click", () => connecting ? cancel() : work(async () => { await disconnect(); say(T.start); }));
$("forget").addEventListener("click", () => work(async () => { forgetKey(); say(T.forgotten); }));
$("publish").addEventListener("click", () => work(putLatest));
$("choose").addEventListener("click", () => $("file").click());
$("file").addEventListener("change", ({ target }) => {
  const [file] = target.files;
  target.value = "";
  if (file) work(() => put(file));
});
$("all").addEventListener("click", () => work(() => give(rows.filter((r) => r.given === false))));

say(supported() ? T.start : T.noUsb, supported() ? "" : "error");
draw();
published().then((found) => {
  latest = found;
  draw();
});
