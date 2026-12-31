// What a command of the permission list gives, and whether the car has it already. The commands are the ones written on the page.
export const PACKAGE = "com.carlosrpg.cardeck";

/** [dump]: `dumpsys package`. Some permissions are the same for all users of the car, others are listed under each of them. */
export function granted(dump, permission, user) {
  let of = null;
  for (const line of dump.split("\n")) {
    if (/^\s*install permissions:/.test(line)) of = null;
    const block = /^\s*User (\d+):/.exec(line);
    if (block) of = block[1];
    if ((of === null || of === String(user)) && line.includes(`${permission}: granted=true`)) return true;
  }
  return false;
}

/** The page writes user 10, the one of this car; [user] is the one in front now. */
export const forCar = (command, user) => command.trim().replace(/^adb shell /, "").replace(/\b10\b/, user);

/** [command] as [forCar] gives it. */
export async function isGiven(command, user, sh) {
  const words = command.split(/\s+/);
  if (words[0] === "pm") return granted(await sh(`dumpsys package ${PACKAGE}`), words.at(-1), user);
  if (words[0] === "appops") return (await sh(`appops get --user ${user} ${PACKAGE} ${words.at(-2)}`)).includes(`${words.at(-2)}: allow`);
  if (words[0] === "cmd") {
    const cls = words.at(-2).split("/")[1];
    const listeners = (await sh(`settings --user ${user} get secure enabled_notification_listeners`)).split(":");
    return listeners.some((l) => l === `${PACKAGE}/${cls}` || l === `${PACKAGE}/${PACKAGE}${cls}`);
  }
  throw new Error(`no check for ${command}`);
}
