import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { after, before, test } from "node:test";
import { unstable_startWorker } from "wrangler";

let worker;
let httpBase;
let wsBase;

before(async () => {
  worker = await unstable_startWorker({
    config: "wrangler.toml",
    dev: {
      persist: false,
      server: { hostname: "127.0.0.1", port: 0 },
      inspector: false,
    },
  });
  const url = await worker.url;
  httpBase = url.toString().replace(/\/$/, "");
  wsBase = httpBase.replace(/^http/, "ws");
});

after(async () => {
  if (worker) {
    await worker.dispose();
  }
});

function solvePow(challenge, bits) {
  let nonce = 0;
  while (nonce < 5_000_000) {
    const candidate = String(nonce);
    const digest = createHash("sha256").update(`${challenge}:${candidate}`).digest();
    if (countLeadingZeros(digest) >= bits) return candidate;
    nonce++;
  }
  throw new Error("PoW limit exceeded");
}

function countLeadingZeros(buf) {
  let zeroes = 0;
  for (const byte of buf) {
    if (byte === 0) {
      zeroes += 8;
      continue;
    }
    let mask = 0x80;
    while (mask > 0 && (byte & mask) === 0) {
      zeroes++;
      mask >>= 1;
    }
    break;
  }
  return zeroes;
}

function openWs(path) {
  return new Promise((resolve, reject) => {
    const ws = new WebSocket(`${wsBase}${path}`);
    const queue = [];
    const waiters = [];
    let closedInfo = null;
    const closeWaiters = [];

    ws.addEventListener("open", () => {
      resolve({
        ws,
        nextMessage(timeoutMs = 5000) {
          if (queue.length > 0) return Promise.resolve(queue.shift());
          return new Promise((res, rej) => {
            const t = setTimeout(() => rej(new Error("Timed out waiting for WS message")), timeoutMs);
            waiters.push((val) => {
              clearTimeout(t);
              res(val);
            });
          });
        },
        waitClose(timeoutMs = 5000) {
          if (closedInfo) return Promise.resolve(closedInfo);
          return new Promise((res, rej) => {
            const t = setTimeout(() => rej(new Error("Timed out waiting for WS close")), timeoutMs);
            closeWaiters.push((info) => {
              clearTimeout(t);
              res(info);
            });
          });
        },
      });
    });

    ws.addEventListener("message", async (evt) => {
      const val =
        typeof evt.data === "string"
          ? JSON.parse(evt.data)
          : new Uint8Array(await evt.data.arrayBuffer());
      if (waiters.length > 0) {
        waiters.shift()(val);
      } else {
        queue.push(val);
      }
    });

    ws.addEventListener("close", (evt) => {
      closedInfo = { code: evt.code, reason: evt.reason };
      while (closeWaiters.length > 0) {
        closeWaiters.shift()(closedInfo);
      }
    });

    ws.addEventListener("error", (err) => {
      reject(err);
    });
  });
}

async function authenticateAndSend(client, msgBuilder) {
  client.ws.send(JSON.stringify(msgBuilder("", "")));
  const reply = await client.nextMessage();
  if (reply.type !== "pow_challenge") return reply;
  const nonce = solvePow(reply.challenge, reply.difficultyBits);
  client.ws.send(JSON.stringify(msgBuilder(reply.challenge, nonce)));
  return client.nextMessage();
}

test("rejects non-GET methods, invalid session hints, and serves /health", async () => {
  const postRes = await fetch(`${httpBase}/ws`, { method: "POST" });
  assert.equal(postRes.status, 405);

  await assert.rejects(() => openWs("/ws?session=BAD!"));

  const healthRes = await fetch(`${httpBase}/health`);
  assert.equal(healthRes.status, 200);
  const body = await healthRes.json();
  assert.equal(body.ok, true);
});

test("rejects binary frames before authentication cleanly", async () => {
  const peer = await openWs("/ws?session=ABCDEFGH2345");
  peer.ws.send(new Uint8Array([1, 2, 3, 4]));
  const msg = await peer.nextMessage();
  assert.equal(msg.type, "server_error");
  assert.equal(msg.code, "POLICY_REJECTED");
  const closed = await peer.waitClose();
  assert.equal(closed.code, 1008);
});

test("host create, legitimate host refresh, client join, binary relay, and session binding violation", async () => {
  const sessionId = "X7K9M2PQ4R8T";
  const host = await openWs(`/ws?session=${sessionId}`);
  const hostReady = await authenticateAndSend(host, (c, n) => ({
    type: "create_session",
    sessionId,
    peerPublicKeyBase64: "HOST_PUB_KEY_12345678901234567890",
    punchAddress: "203.0.113.10:50000",
    powChallenge: c,
    powNonce: n,
  }));
  assert.equal(hostReady.type, "session_ready");
  assert.equal(hostReady.peerJoined, false);

  // Legitimate Host refresh re-sending create_session on same socket for same sessionId + pubKey.
  host.ws.send(
    JSON.stringify({
      type: "create_session",
      sessionId,
      peerPublicKeyBase64: "HOST_PUB_KEY_12345678901234567890",
      punchAddress: "203.0.113.10:50001",
    })
  );
  const refreshed = await host.nextMessage();
  assert.equal(refreshed.type, "session_ready");

  const client = await openWs(`/ws?session=${sessionId}`);
  const clientReady = await authenticateAndSend(client, (c, n) => ({
    type: "join_session",
    sessionId,
    role: "client",
    peerPublicKeyBase64: "CLIENT_PUB_KEY_12345678901234567890",
    punchAddress: "198.51.100.20:51000",
    powChallenge: c,
    powNonce: n,
  }));
  assert.equal(clientReady.type, "session_ready");
  assert.equal(clientReady.peerJoined, true);
  assert.equal(clientReady.peerPunchAddress, "203.0.113.10:50001");

  const hostNotified = await host.nextMessage();
  assert.equal(hostNotified.type, "session_ready");
  assert.equal(hostNotified.peerJoined, true);

  // Valid binary relay succeeds.
  client.ws.send(new Uint8Array([9, 8, 7, 6]));
  const relayed = await host.nextMessage();
  assert.deepEqual(Array.from(relayed), [9, 8, 7, 6]);

  // Attempting to pivot the bound socket to another session must fail immediately.
  host.ws.send(
    JSON.stringify({
      type: "create_session",
      sessionId: "OTHER9998887",
      peerPublicKeyBase64: "HOST_PUB_KEY_12345678901234567890",
    })
  );
  const err = await host.nextMessage();
  assert.equal(err.type, "server_error");
  assert.equal(err.code, "POLICY_REJECTED");
  const hostClose = await host.waitClose();
  assert.equal(hostClose.code, 1008);
  await client.waitClose();
});

test("blocks repeated invalid PoW attempts, oversized JSON, and ping_health tight-loop floods", async () => {
  const powSpammer = await openWs("/ws?session=POWSPAM23456");
  let sawPowLimit = false;
  for (let i = 0; i < 6; i++) {
    powSpammer.ws.send(
      JSON.stringify({
        type: "create_session",
        sessionId: "POWSPAM23456",
        peerPublicKeyBase64: "SPAM_KEY",
        powChallenge: "wrong",
        powNonce: "0",
      })
    );
    const msg = await powSpammer.nextMessage();
    if (msg.type === "server_error") {
      assert.equal(msg.code, "RATE_LIMITED");
      sawPowLimit = true;
      break;
    }
    assert.equal(msg.type, "pow_challenge");
  }
  assert.equal(sawPowLimit, true);
  const powClosed = await powSpammer.waitClose();
  assert.equal(powClosed.code, 1008);

  const bigJsonSpammer = await openWs("/ws?session=BIGJSON23456");
  bigJsonSpammer.ws.send("x".repeat(20_000));
  const bigErr = await bigJsonSpammer.nextMessage();
  assert.equal(bigErr.type, "server_error");
  assert.equal(bigErr.code, "POLICY_REJECTED");
  const bigClosed = await bigJsonSpammer.waitClose();
  assert.equal(bigClosed.code, 1008);

  const pinger = await openWs("/ws");
  let sawRateLimit = false;
  for (let i = 0; i < 12; i++) {
    pinger.ws.send(JSON.stringify({ type: "ping_health", sentAtMs: Date.now() }));
    const msg = await pinger.nextMessage();
    if (msg.type === "server_error" && msg.code === "RATE_LIMITED") {
      sawRateLimit = true;
      break;
    }
  }
  assert.equal(sawRateLimit, true);
  const pingClosed = await pinger.waitClose();
  assert.equal(pingClosed.code, 1008);
});

test("enforces per-DO socket limit with HTTP 429", async () => {
  const sessionId = "CAPCHECK2345";
  const openPeers = [];
  try {
    for (let i = 0; i < 12; i++) {
      openPeers.push(await openWs(`/ws?session=${sessionId}`));
    }
    await assert.rejects(() => openWs(`/ws?session=${sessionId}`));
  } finally {
    for (const p of openPeers) p.ws.close();
  }
});

test("supports pre-session /ws fallback delegation and allows spaced 1.5s health polling", async () => {
  const healthWs = await openWs("/ws");
  for (let i = 0; i < 4; i++) {
    healthWs.ws.send(JSON.stringify({ type: "ping_health", sentAtMs: Date.now() }));
    const pong = await healthWs.nextMessage();
    assert.equal(pong.type, "ping_health");
    await new Promise((r) => setTimeout(r, 220));
  }
  healthWs.ws.close();

  const sessionId = "FALLBACK2345";
  const host = await openWs("/ws");
  const ready = await authenticateAndSend(host, (c, n) => ({
    type: "create_session",
    sessionId,
    peerPublicKeyBase64: "FALLBACK_HOST_KEY_1234567890",
    powChallenge: c,
    powNonce: n,
  }));
  assert.equal(ready.type, "session_ready");
  assert.equal(ready.sessionId, sessionId);
  host.ws.close();
});
