// A stand-in for the phone, used by the tests. The apps have the real one.
import { randomBytes } from "node:crypto";
import { createServer } from "node:net";
import { b64, bytes, commitment, directionKeys, newKey, pairingCode, Wire } from "../lib/secure.mjs";

export async function fakePhone({ tools = [], onCall = () => ({ ok: true }), approve = () => true, name = "Test phone" } = {}) {
  const phone = { pairing: true, computers: new Map(), codes: [], names: [], open: new Set(), saved: new Set(), later: false };
  /** Like the apps, a call with a key that was saved before isn't saved twice. */
  const run = async (params) => {
    if (phone.saved.has(params.key)) return { ok: true, already_saved: true };
    const result = await onCall(params);
    if (params.key && result.ok) phone.saved.add(params.key);
    return result;
  };
  const server = createServer(async (socket) => {
    const wire = new Wire(socket);
    phone.open.add(wire);
    socket.on("close", () => phone.open.delete(wire));
    try {
      const first = await wire.receive(2000);
      const key = newKey();
      const phoneKey = key.getPublicKey();
      if (first.mode === "pair") {
        if (!phone.pairing) return wire.send({ error: "not_pairing" });
        const computerKey = bytes(first.key, 65);
        const nonce = randomBytes(32);
        wire.send({ v: 1, key: b64(phoneKey), commit: b64(commitment(phoneKey, computerKey, nonce)) });
        const computerNonce = bytes((await wire.receive(2000)).nonce, 32);
        wire.send({ nonce: b64(nonce) });
        const [fromComputer, toComputer] = directionKeys(key.computeSecret(computerKey), wire.transcript(), "fudai pair");
        wire.secure(toComputer, fromComputer);
        phone.codes.push(pairingCode(computerKey, phoneKey, computerNonce, nonce));
        phone.names.push(first.name);
        if (!(await approve())) return wire.send({ error: "declined" });
        const id = randomBytes(8).toString("hex");
        const secret = randomBytes(32);
        phone.computers.set(id, secret);
        return wire.send({ paired: { id, secret: b64(secret), phone: name } });
      }
      const secret = phone.computers.get(first.id);
      if (!secret) return wire.send({ error: "unknown_computer" });
      wire.send({ v: 1, key: b64(phoneKey), nonce: b64(randomBytes(32)) });
      const input = Buffer.concat([key.computeSecret(bytes(first.key, 65)), secret]);
      const [fromComputer, toComputer] = directionKeys(input, wire.transcript(), "fudai session");
      wire.secure(toComputer, fromComputer);
      for (;;) {
        const { id, method, params } = await wire.receive();
        const result = method === "hello" ? { app: "0", platform: "test", phone: name, tools, tailscale: phone.tailscale, later: phone.later } : method === "call" ? await run(params) : {};
        wire.send({ id, result });
      }
    } catch { wire.close(); }
  });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  phone.address = `127.0.0.1:${server.address().port}`;
  phone.drop = () => { for (const wire of phone.open) wire.close(); };
  phone.close = () => { phone.drop(); server.close(); };
  /** Locked, and opened again. */
  phone.lock = () => new Promise((resolve) => { server.close(resolve); phone.drop(); });
  phone.unlock = () => new Promise((resolve) => server.listen(Number(phone.address.split(":")[1]), "127.0.0.1", resolve));
  return phone;
}
