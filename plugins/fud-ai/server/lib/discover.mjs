// Finds phones: on the local network, where Fud AI announces itself (Bonjour, also called mDNS), and
// in the person's Tailscale network.
import { execFile } from "node:child_process";
import { createSocket } from "node:dgram";
import { networkInterfaces } from "node:os";

/** The port Fud AI listens on, unless something else on the phone has it. */
export const DEFAULT_PORT = 47820;

const GROUP = "224.0.0.251";
const PORT = 5353;
const SERVICE = "_fudai._tcp.local";
const A = 1, PTR = 12, SRV = 33;

export function encodeQuery(name, type) {
  const header = Buffer.alloc(12);
  header.writeUInt16BE(1, 4);
  const labels = name.split(".").map((label) => {
    const text = Buffer.from(label);
    return Buffer.concat([Buffer.from([text.length]), text]);
  });
  const tail = Buffer.from([0, 0, type, 0, 1]);
  return Buffer.concat([header, ...labels, tail]);
}

function readName(packet, offset) {
  const labels = [];
  let end = null;
  for (let hops = 0; hops < 64; hops += 1) {
    const length = packet[offset];
    if (length === undefined) throw new RangeError("name");
    if (length === 0) return { name: labels.join("."), end: end ?? offset + 1 };
    if ((length & 0xc0) === 0xc0) {
      end ??= offset + 2;
      offset = packet.readUInt16BE(offset) & 0x3fff;
      continue;
    }
    labels.push(packet.toString("utf8", offset + 1, offset + 1 + length));
    offset += 1 + length;
  }
  throw new RangeError("name");
}

/** PTR, SRV and A records in a packet. Anything unreadable gives an empty list. */
export function readAnswers(packet) {
  try {
    const answers = [];
    let offset = 12;
    for (let i = packet.readUInt16BE(4); i > 0; i -= 1) offset = readName(packet, offset).end + 4;
    const count = packet.readUInt16BE(6) + packet.readUInt16BE(8) + packet.readUInt16BE(10);
    for (let i = 0; i < count; i += 1) {
      const { name, end } = readName(packet, offset);
      const type = packet.readUInt16BE(end);
      const ttl = packet.readUInt32BE(end + 4);
      const length = packet.readUInt16BE(end + 8);
      const data = end + 10;
      if (type === PTR) answers.push({ type, name, ttl, target: readName(packet, data).name });
      if (type === SRV) answers.push({ type, name, ttl, port: packet.readUInt16BE(data + 4), target: readName(packet, data + 6).name });
      if (type === A && length === 4) answers.push({ type, name, ttl, address: [...packet.subarray(data, data + 4)].join(".") });
      offset = data + length;
    }
    return answers;
  } catch {
    return [];
  }
}

const localAddresses = () => Object.values(networkInterfaces()).flat()
  .filter((entry) => entry.family === "IPv4" && !entry.internal).map((entry) => entry.address);

/**
 * True when macOS keeps this program off the local network. It does that until the person allows
 * the app the program runs in, and then every packet fails at once.
 */
export function isBlocked() {
  if (process.platform !== "darwin") return Promise.resolve(false);
  return new Promise((resolve) => {
    const socket = createSocket("udp4");
    const finish = (blocked) => { socket.close(); resolve(blocked); };
    socket.once("error", () => finish(false));
    socket.send(encodeQuery(SERVICE, PTR), PORT, GROUP, (error) => finish(localAddresses().length > 0 && error?.code === "EHOSTUNREACH"));
  });
}

/** Resolves with [{ host, port }] once phones answered, or empty after `timeout`. */
export async function findPhones(timeout = 4000) {
  const names = new Set();
  const services = new Map();
  const hosts = new Map();
  const sockets = [];
  const same = (value) => value.toLowerCase();

  const found = () => {
    const phones = [];
    for (const name of names) {
      const service = services.get(name);
      for (const host of (service && hosts.get(service.target)) ?? []) phones.push({ host, port: service.port });
    }
    return phones;
  };
  const ask = () => {
    const missing = [encodeQuery(SERVICE, PTR)];
    for (const name of names) {
      const service = services.get(name);
      if (!service) missing.push(encodeQuery(name, SRV));
      else if (!hosts.has(service.target)) missing.push(encodeQuery(service.target, A));
    }
    for (const socket of sockets) for (const query of missing) socket.send(query, PORT, GROUP, () => {});
  };

  return new Promise((resolve) => {
    let settle = null;
    const finish = () => {
      clearInterval(repeat);
      clearTimeout(limit);
      clearTimeout(settle);
      for (const socket of sockets) { try { socket.close(); } catch { /* already closed */ } }
      resolve(found());
    };
    const repeat = setInterval(ask, 700);
    const limit = setTimeout(finish, timeout);

    for (const address of localAddresses()) {
      const socket = createSocket({ type: "udp4", reuseAddr: true });
      socket.on("error", () => { try { socket.close(); } catch { /* already closed */ } });
      socket.on("message", (packet) => {
        for (const answer of readAnswers(packet)) {
          const name = same(answer.name);
          if (answer.type === PTR && name === SERVICE) answer.ttl ? names.add(same(answer.target)) : names.delete(same(answer.target));
          if (answer.type === SRV) services.set(name, { port: answer.port, target: same(answer.target) });
          if (answer.type === A) hosts.set(name, new Set([...(hosts.get(name) ?? []), answer.address]));
        }
        // A short wait after the first answer, so a second phone is found too.
        if (found().length && !settle) settle = setTimeout(finish, 500);
      });
      socket.bind(PORT, () => {
        try {
          socket.addMembership(GROUP, address);
          socket.setMulticastInterface(address);
          sockets.push(socket);
          socket.send(encodeQuery(SERVICE, PTR), PORT, GROUP, () => {});
        } catch { socket.close(); }
      });
    }
  });
}

/** Tailscale gives every device an address from 100.64.0.0/10. */
export const isTailscale = (host) => /^100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.\d+\.\d+$/.test(host);

// Windows would also run a program of that name from the current folder, so only its full path is used there.
const TAILSCALE = process.env.FUD_AI_TAILSCALE ? [process.env.FUD_AI_TAILSCALE]
  : process.platform === "win32" ? [`${process.env.ProgramFiles ?? "C:\\Program Files"}\\Tailscale\\tailscale.exe`]
  : ["tailscale", "/Applications/Tailscale.app/Contents/MacOS/Tailscale", "/opt/homebrew/bin/tailscale", "/usr/local/bin/tailscale"];

/** Phones that are on in the person's Tailscale network, when this computer is in one. Same shape as `findPhones`. */
export async function findTailscalePhones() {
  for (const program of TAILSCALE) {
    const status = await new Promise((resolve) => {
      const options = { timeout: 3000, maxBuffer: 32 * 1024 * 1024, windowsHide: true, env: { ...process.env, TAILSCALE_BE_CLI: "1" } };
      execFile(program, ["status", "--json"], options, (error, output) => resolve(error ? null : output));
    });
    if (status) return readTailscale(status);
  }
  return [];
}

export function readTailscale(status) {
  try {
    return Object.values(JSON.parse(status).Peer ?? {})
      .filter(({ Online, OS }) => Online && ["ios", "android"].includes(OS?.toLowerCase()))
      .flatMap(({ TailscaleIPs }) => (TailscaleIPs ?? []).filter(isTailscale).slice(0, 1))
      .map((host) => ({ host, port: DEFAULT_PORT }));
  } catch {
    return [];
  }
}
