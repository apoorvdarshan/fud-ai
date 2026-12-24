// Writes shared/computer-link/examples.json. Run it only when the messages themselves change.
import { writeFileSync } from "node:fs";
import { b64, commitment, directionKeys, newKey, pairingCode, seal, sha256 } from "../lib/secure.mjs";

const fixed = (label) => sha256("fudai example", label);
const computer = newKey(fixed("computer key"));
const phone = newKey(fixed("phone key"));
const computerKey = computer.getPublicKey();
const phoneKey = phone.getPublicKey();
const shared = computer.computeSecret(phoneKey);
const [computerNonce, phoneNonce, secret] = ["computer nonce", "phone nonce", "secret"].map(fixed);
const commit = commitment(phoneKey, computerKey, phoneNonce);

const pairPlain = [
  { v: 1, mode: "pair", key: b64(computerKey), name: "Zoë’s MacBook" },
  { v: 1, key: b64(phoneKey), commit: b64(commit) },
  { nonce: b64(computerNonce) },
  { nonce: b64(phoneNonce) },
].map((message) => JSON.stringify(message));
const sessionPlain = [
  { v: 1, mode: "session", id: "example", key: b64(computerKey), nonce: b64(computerNonce) },
  { v: 1, key: b64(phoneKey), nonce: b64(phoneNonce) },
].map((message) => JSON.stringify(message));
const pairKeys = directionKeys(shared, sha256(...pairPlain), "fudai pair");
const sessionKeys = directionKeys(Buffer.concat([shared, secret]), sha256(...sessionPlain), "fudai session");

writeFileSync(new URL("../../../../shared/computer-link/examples.json", import.meta.url), `${JSON.stringify({
  computerPrivateKey: b64(computer.getPrivateKey()), phonePrivateKey: b64(phone.getPrivateKey()),
  computerKey: b64(computerKey), phoneKey: b64(phoneKey),
  pair: {
    computerNonce: b64(computerNonce), phoneNonce: b64(phoneNonce), commit: b64(commit),
    code: pairingCode(computerKey, phoneKey, computerNonce, phoneNonce),
    plain: pairPlain, toPhone: b64(pairKeys[0]), toComputer: b64(pairKeys[1]),
  },
  session: {
    secret: b64(secret), plain: sessionPlain, toPhone: b64(sessionKeys[0]), toComputer: b64(sessionKeys[1]),
    sealed: ['{"id":1,"method":"hello"}', '{"id":2,"method":"ping"}'].map((plain, counter) => ({
      counter, plain, sealed: b64(seal(sessionKeys[0], BigInt(counter), Buffer.from(plain))),
    })),
  },
}, null, 2)}\n`);
