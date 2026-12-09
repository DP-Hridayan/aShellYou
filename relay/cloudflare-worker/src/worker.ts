import { DurableObject } from "cloudflare:workers";

export interface Env {
  SESSION_HUB: DurableObjectNamespace<SessionHubDurableObject>;
  POW_DIFFICULTY_BITS: string;
  MAX_SESSION_BYTES: string;
  MAX_FRAME_BYTES: string;
  SESSION_TTL_MS?: string;
  ROOM_TTL_MS?: string;
  SERVER_NOTICE: string;
  ASSET_LINKS_JSON?: string;
}

type WireStyle = "session" | "legacy";

interface ControlGuardState {
  powChallenge: string;
  powVerified: boolean;
  powFailures: number;
  powChallengesIssued: number;
  unregisteredControlCount: number;
  controlWindowStartMs: number;
  controlCountInWindow: number;
  lastPingAtMs: number;
  rapidPingBurst: number;
}

interface PeerAttachment extends ControlGuardState {
  role: "host" | "client" | "unregistered";
  boundSessionId: string;
  pubKey: string;
  punchAddress: string;
  alternatePunchAddresses: string[];
  bytesRelayed: number;
  wireStyle: WireStyle;
}

const VALID_SESSION_ID = /^[A-Z2-9]{8,24}$/;
const DEFAULT_POW_BITS = "12";
const MAX_CONTROL_FRAME_CHARS = 16_384;
const MAX_CHALLENGE_LEN = 128;
const MAX_NONCE_LEN = 128;
const MAX_PUBKEY_LEN = 256;
const MAX_PUNCH_ADDR_LEN = 128;
const MAX_POW_FAILURES = 3;
const MAX_POW_CHALLENGES = 4;
const UNREGISTERED_MAX_CONTROL_MSGS = 16;
const CONTROL_WINDOW_MS = 10_000;
const CONTROL_MAX_PER_WINDOW = 30;
const PING_MIN_INTERVAL_MS = 200;
const PING_BURST_ALLOWANCE = 4;
const UNREGISTERED_IDLE_TTL_MS = 30_000;
const MAX_DO_SOCKETS = 12;
const WEBSITE_FALLBACK_URL = "https://ashellyou.com";
const CONNECT_OG_BANNER_URL =
  "https://raw.githubusercontent.com/DP-Hridayan/aShellYou/master/assets/github_social_banner.jpg";
const CONNECT_OG_TITLE = "Join Internet ADB Session · aShell You";
const CONNECT_OG_DESCRIPTION =
  "Tap to open this encrypted Internet ADB invite in aShell You, or get the app at ashellyou.com.";

const DEFAULT_ASSET_LINKS = [
  {
    relation: ["delegate_permission/common.handle_all_urls"],
    target: {
      namespace: "android_app",
      package_name: "in.hridayan.ashell",
      sha256_cert_fingerprints: [
        "DC:42:17:20:3A:72:84:BD:15:9D:7B:86:3B:79:90:62:00:69:C7:92:9D:6F:5A:51:F5:9A:32:1E:77:F1:8D:4C",
      ],
    },
  },
];

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    if (request.method !== "GET" && request.method !== "HEAD") {
      return new Response("Method Not Allowed", { status: 405, headers: { Allow: "GET, HEAD" } });
    }

    const url = new URL(request.url);

    if (url.pathname === "/health") {
      return Response.json({
        ok: true,
        service: "ashellyou-relay",
        protocolVersion: 2,
        freePlanNotice: env.SERVER_NOTICE,
      });
    }

    if (url.pathname === "/.well-known/assetlinks.json") {
      const body = env.ASSET_LINKS_JSON?.trim() || JSON.stringify(DEFAULT_ASSET_LINKS, null, 2);
      return new Response(body, {
        status: 200,
        headers: {
          "content-type": "application/json; charset=utf-8",
          "cache-control": "public, max-age=300",
        },
      });
    }

    if (url.pathname === "/connect" || url.pathname === "/connect/") {
      return new Response(renderConnectLandingHtml(), {
        status: 200,
        headers: {
          "content-type": "text/html; charset=utf-8",
          "cache-control": "public, max-age=300",
        },
      });
    }

    if (url.pathname !== "/ws") {
      return new Response("Not Found", { status: 404 });
    }

    if (request.method !== "GET" || request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
      return new Response("Expected WebSocket upgrade", { status: 426 });
    }

    // Reject malformed ?session=/room= values at the edge before instantiating any Durable Object.
    const rawHint = url.searchParams.get("session") ?? url.searchParams.get("room");
    const sessionHint = (rawHint ?? "").toUpperCase();
    if (rawHint !== null && rawHint.length > 0 && !VALID_SESSION_ID.test(sessionHint)) {
      return new Response("Invalid session id", { status: 400 });
    }

    // O(1) distributed hash lookup directly into the session's isolated Durable Object so
    // WebSocket Hibernation stays intact even across thousands of concurrent sessions.
    if (sessionHint && VALID_SESSION_ID.test(sessionHint)) {
      const id = env.SESSION_HUB.idFromName(sessionHint);
      return env.SESSION_HUB.get(id).fetch(request);
    }

    // Plain /ws without a session hint serves health pings (and fallback delegation if needed).
    const pair = new WebSocketPair();
    const [clientSocket, serverSocket] = Object.values(pair);
    return handlePreSessionSocket(clientSocket, serverSocket, env);
  },
};

function handlePreSessionSocket(client: WebSocket, server: WebSocket, env: Env): Response {
  server.accept();
  let delegatedSession: WebSocket | null = null;
  const difficultyBits = Number.parseInt(env.POW_DIFFICULTY_BITS || DEFAULT_POW_BITS, 10);
  const guardState: ControlGuardState = createInitialControlGuardState(crypto.randomUUID(), false);

  server.addEventListener("message", async (evt) => {
    if (delegatedSession) {
      delegatedSession.send(evt.data);
      return;
    }
    if (typeof evt.data !== "string") {
      sendJson(server, { type: "server_error", code: "POLICY_REJECTED", detail: "Register session first" });
      closeSafe(server, 1008, "Unregistered binary frame");
      return;
    }
    const parsed = parseControlJson(evt.data);
    if (!parsed.ok && "detail" in parsed) {
      if (parsed.oversized || !recordControlAttempt(guardState, false, false)) {
        sendJson(server, { type: "server_error", code: "POLICY_REJECTED", detail: parsed.detail });
        closeSafe(server, 1008, parsed.detail);
        return;
      }
      sendJson(server, { type: "server_error", code: "POLICY_REJECTED", detail: parsed.detail });
      return;
    }
    const msg = parsed.msg;
    const isPing = msg.type === "ping_health";
    if (!recordControlAttempt(guardState, false, isPing)) {
      sendJson(server, {
        type: "server_error",
        code: "RATE_LIMITED",
        detail: "Control rate limit exceeded",
        retryAfterSec: 5,
      });
      closeSafe(server, 1008, "RATE_LIMITED");
      return;
    }

    if (isPing) {
      sendJson(server, {
        type: "ping_health",
        sentAtMs: msg.sentAtMs ?? Date.now(),
        protocolVersion: 1,
        serverNotice: env.SERVER_NOTICE ?? "ashellyou-cf-relay",
      });
      return;
    }

    const isCreate = msg.type === "create_session" || msg.type === "create_room";
    const isJoin = msg.type === "join_session" || msg.type === "join_room";
    if (!isCreate && !isJoin) return;

    const powOutcome = await evaluatePow(guardState, msg, difficultyBits);
    if (powOutcome.status === "too_many_attempts") {
      sendJson(server, {
        type: "server_error",
        code: "RATE_LIMITED",
        detail: "Too many Proof-of-Work failures",
        retryAfterSec: 15,
      });
      closeSafe(server, 1008, "Too many PoW attempts");
      return;
    }
    if (powOutcome.status === "challenge") {
      sendJson(server, { type: "pow_challenge", challenge: powOutcome.challenge, difficultyBits });
      return;
    }

    const sessionId = extractSessionId(msg);
    if (!VALID_SESSION_ID.test(sessionId)) {
      const code = msg.type === "create_room" || msg.type === "join_room" ? "ROOM_NOT_FOUND" : "SESSION_NOT_FOUND";
      sendJson(server, { type: "server_error", code, detail: "Invalid session id" });
      return;
    }
    if (!validateSessionFields(msg)) {
      sendJson(server, { type: "server_error", code: "POLICY_REJECTED", detail: "Invalid session field size" });
      closeSafe(server, 1008, "Field too large");
      return;
    }

    const id = env.SESSION_HUB.idFromName(sessionId);
    const res = await env.SESSION_HUB.get(id).fetch("https://do.internal/ws?powPreverified=1", {
      headers: { Upgrade: "websocket" },
    });
    if (!res.webSocket) {
      const code = res.status === 429 ? "RATE_LIMITED" : "POLICY_REJECTED";
      sendJson(server, {
        type: "server_error",
        code,
        detail: res.status === 429 ? "Session busy" : "Session upgrade failed",
        retryAfterSec: res.status === 429 ? 5 : 0,
      });
      closeSafe(server, 1008, "Session upgrade failed");
      return;
    }
    const upstream = res.webSocket;
    upstream.accept();
    upstream.addEventListener("message", (upEvt) => server.send(upEvt.data));
    upstream.addEventListener("close", (cEvt) => closeSafe(server, cEvt.code, cEvt.reason));
    server.addEventListener("close", (cEvt) => closeSafe(upstream, cEvt.code, cEvt.reason));
    delegatedSession = upstream;
    upstream.send(evt.data);
  });

  return new Response(null, { status: 101, webSocket: client });
}

export class SessionHubDurableObject extends DurableObject<Env> {
  async fetch(request: Request): Promise<Response> {
    if (request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
      return new Response("Upgrade required", { status: 426 });
    }
    const activeSockets = this.ctx.getWebSockets().filter((s) => s.readyState === WebSocket.OPEN).length;
    if (activeSockets >= MAX_DO_SOCKETS) {
      return new Response("Too many connections", {
        status: 429,
        headers: { "Retry-After": "5" },
      });
    }
    const url = new URL(request.url);
    const powPreverified = url.searchParams.get("powPreverified") === "1";

    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    const meta: PeerAttachment = {
      ...createInitialControlGuardState(powPreverified ? "" : crypto.randomUUID(), powPreverified),
      role: "unregistered",
      boundSessionId: "",
      pubKey: "",
      punchAddress: "",
      alternatePunchAddresses: [],
      bytesRelayed: 0,
      wireStyle: "session",
    };
    this.ctx.acceptWebSocket(server);
    server.serializeAttachment(meta);
    if ((await this.ctx.storage.getAlarm()) === null) {
      await this.ctx.storage.setAlarm(Date.now() + UNREGISTERED_IDLE_TTL_MS);
    }
    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(ws: WebSocket, message: string | ArrayBuffer): Promise<void> {
    const rawMeta = ws.deserializeAttachment() as Partial<PeerAttachment> | null;
    const meta: PeerAttachment = {
      ...createInitialControlGuardState(rawMeta?.powChallenge ?? crypto.randomUUID(), rawMeta?.powVerified ?? false),
      role: rawMeta?.role ?? "unregistered",
      boundSessionId: rawMeta?.boundSessionId ?? "",
      pubKey: rawMeta?.pubKey ?? "",
      punchAddress: rawMeta?.punchAddress ?? "",
      alternatePunchAddresses: rawMeta?.alternatePunchAddresses ?? [],
      bytesRelayed: rawMeta?.bytesRelayed ?? 0,
      wireStyle: rawMeta?.wireStyle ?? "session",
      powFailures: rawMeta?.powFailures ?? 0,
      powChallengesIssued: rawMeta?.powChallengesIssued ?? 0,
      unregisteredControlCount: rawMeta?.unregisteredControlCount ?? 0,
      controlWindowStartMs: rawMeta?.controlWindowStartMs ?? 0,
      controlCountInWindow: rawMeta?.controlCountInWindow ?? 0,
      lastPingAtMs: rawMeta?.lastPingAtMs ?? 0,
      rapidPingBurst: rawMeta?.rapidPingBurst ?? 0,
    };

    if (typeof message === "string") {
      await this.handleControl(ws, meta, message);
      return;
    }

    if (meta.role === "unregistered" || !meta.powVerified) {
      sendJson(ws, { type: "server_error", code: "POLICY_REJECTED", detail: "Authenticate session first" });
      closeSafe(ws, 1008, "Unregistered binary frame");
      return;
    }

    const maxFrame = Number.parseInt(this.env.MAX_FRAME_BYTES || "1048576", 10);
    const maxQuota = Number.parseInt(this.env.MAX_SESSION_BYTES || "26214400", 10);
    if (message.byteLength > maxFrame) {
      sendJson(ws, { type: "server_error", code: "POLICY_REJECTED", detail: "Frame too large" });
      return;
    }
    meta.bytesRelayed += message.byteLength;
    ws.serializeAttachment(meta);
    if (meta.bytesRelayed > maxQuota) {
      sendJson(ws, {
        type: "server_error",
        code: "QUOTA_EXCEEDED",
        detail: "Free tier session quota reached; switch to P2P or self-host relay",
        retryAfterSec: 3600,
      });
      closeSafe(ws, 1008, "QUOTA_EXCEEDED");
      return;
    }

    const targetRole = meta.role === "host" ? "client" : "host";
    for (const socket of this.ctx.getWebSockets()) {
      if (socket === ws) continue;
      const peerMeta = socket.deserializeAttachment() as PeerAttachment | null;
      if (peerMeta?.role === targetRole) {
        socket.send(message);
      }
    }
  }

  async webSocketClose(ws: WebSocket, code: number, reason: string): Promise<void> {
    await this.handlePeerDisconnect(ws, code === 1000);
    closeSafe(ws, code, reason);
  }

  async webSocketError(ws: WebSocket): Promise<void> {
    await this.handlePeerDisconnect(ws, false);
    closeSafe(ws, 1011, "Socket error");
  }

  private async handlePeerDisconnect(ws: WebSocket, cleanClose: boolean): Promise<void> {
    const meta = ws.deserializeAttachment() as PeerAttachment | null;
    if (!meta) return;
    const prevRole = meta.role;
    meta.role = "unregistered";
    meta.boundSessionId = "";
    ws.serializeAttachment(meta);

    if (prevRole === "client") {
      for (const socket of this.ctx.getWebSockets()) {
        if (socket === ws) continue;
        const peerMeta = socket.deserializeAttachment() as PeerAttachment | null;
        if (peerMeta?.role === "host") {
          try {
            sendJson(socket, { type: "peer_left" });
          } catch {
          }
        }
      }
    } else if (prevRole === "host" && !this.hasActivePeer("host", ws)) {
      const reason = cleanClose ? "host_stopped" : "host_disconnected";
      for (const socket of this.ctx.getWebSockets()) {
        if (socket === ws) continue;
        const peerMeta = socket.deserializeAttachment() as PeerAttachment | null;
        if (peerMeta?.role === "client") {
          try {
            sendJson(socket, { type: "peer_left", reason });
          } catch {
          }
          closeSafe(socket, 1000, cleanClose ? "Host stopped session" : "Host disconnected");
        }
      }
      await this.ctx.storage.delete("hostPubKey");
    }
  }

  private async handleControl(ws: WebSocket, meta: PeerAttachment, raw: string): Promise<void> {
    const parsed = parseControlJson(raw);
    if (!parsed.ok && "detail" in parsed) {
      const allowed = !parsed.oversized && recordControlAttempt(meta, meta.role !== "unregistered", false);
      ws.serializeAttachment(meta);
      if (!allowed) {
        sendJson(ws, { type: "server_error", code: "POLICY_REJECTED", detail: parsed.detail });
        closeSafe(ws, 1008, parsed.detail);
      }
      return;
    }
    const msg = parsed.msg;
    const isPing = msg.type === "ping_health";
    if (!recordControlAttempt(meta, meta.role !== "unregistered", isPing)) {
      ws.serializeAttachment(meta);
      sendJson(ws, {
        type: "server_error",
        code: "RATE_LIMITED",
        detail: "Control rate limit exceeded",
        retryAfterSec: 5,
      });
      closeSafe(ws, 1008, "RATE_LIMITED");
      return;
    }
    ws.serializeAttachment(meta);

    if (isPing) {
      sendJson(ws, {
        type: "ping_health",
        sentAtMs: msg.sentAtMs ?? Date.now(),
        protocolVersion: 1,
        serverNotice: this.env.SERVER_NOTICE ?? "ashellyou-cf-relay",
      });
      return;
    }

    if (msg.type === "stop_session") {
      await this.handleStopSession(ws, meta);
      return;
    }

    const isCreate = msg.type === "create_session" || msg.type === "create_room";
    const isJoin = msg.type === "join_session" || msg.type === "join_room";
    if (!isCreate && !isJoin) return;

    const style: WireStyle = msg.type === "create_room" || msg.type === "join_room" ? "legacy" : "session";
    meta.wireStyle = style;

    const bits = Number.parseInt(this.env.POW_DIFFICULTY_BITS || DEFAULT_POW_BITS, 10);
    const powOutcome = await evaluatePow(meta, msg, bits);
    ws.serializeAttachment(meta);
    if (powOutcome.status === "too_many_attempts") {
      sendJson(ws, {
        type: "server_error",
        code: "RATE_LIMITED",
        detail: "Too many Proof-of-Work failures",
        retryAfterSec: 15,
      });
      closeSafe(ws, 1008, "Too many PoW attempts");
      return;
    }
    if (powOutcome.status === "challenge") {
      sendJson(ws, { type: "pow_challenge", challenge: powOutcome.challenge, difficultyBits: bits });
      return;
    }

    if (!validateSessionFields(msg)) {
      sendError(ws, style, "POLICY_REJECTED", "POLICY_REJECTED", "Invalid session field size");
      closeSafe(ws, 1008, "Field too large");
      return;
    }

    const pubKey = String(msg.peerPublicKeyBase64 ?? "");
    const sessionId = extractSessionId(msg);
    if (meta.role !== "unregistered") {
      const validHostRefresh =
        isCreate &&
        meta.role === "host" &&
        sessionId === meta.boundSessionId &&
        pubKey === meta.pubKey;
      if (!validHostRefresh) {
        sendError(ws, style, "POLICY_REJECTED", "POLICY_REJECTED", "Session already bound on socket");
        closeSafe(ws, 1008, "Session binding violation");
        return;
      }
    }

    const punchAddress = String(msg.punchAddress ?? "");
    const alternatePunchAddresses = extractAlternatePunchAddresses(msg.alternatePunchAddresses);
    const ttlMs = Number.parseInt(this.env.SESSION_TTL_MS || this.env.ROOM_TTL_MS || "900000", 10);

    if (isCreate) {
      await this.handleCreateSession(
        ws,
        meta,
        style,
        sessionId,
        pubKey,
        punchAddress,
        alternatePunchAddresses,
        ttlMs
      );
      return;
    }

    await this.handleJoinSession(
      ws,
      meta,
      style,
      sessionId,
      pubKey,
      punchAddress,
      alternatePunchAddresses,
      ttlMs
    );
  }

  private async handleStopSession(ws: WebSocket, meta: PeerAttachment): Promise<void> {
    if (meta.role !== "host") return;
    meta.role = "unregistered";
    meta.boundSessionId = "";
    ws.serializeAttachment(meta);
    for (const socket of this.ctx.getWebSockets()) {
      if (socket === ws) continue;
      const peerMeta = socket.deserializeAttachment() as PeerAttachment | null;
      if (peerMeta?.role === "client") {
        try {
          sendJson(socket, { type: "peer_left", reason: "host_stopped" });
        } catch {
        }
        closeSafe(socket, 1000, "Host stopped session");
      }
    }
    await this.ctx.storage.delete("hostPubKey");
    closeSafe(ws, 1000, "Host stopped session");
  }

  private async handleCreateSession(
    ws: WebSocket,
    meta: PeerAttachment,
    style: WireStyle,
    sessionId: string,
    pubKey: string,
    punchAddress: string,
    alternatePunchAddresses: string[],
    ttlMs: number
  ): Promise<void> {
    if (!VALID_SESSION_ID.test(sessionId)) {
      sendError(ws, style, "SESSION_NOT_FOUND", "ROOM_NOT_FOUND", "Invalid session id");
      return;
    }
    const existingHost = await this.ctx.storage.get<string>("hostPubKey");
    if (existingHost && existingHost !== pubKey && this.hasActivePeer("host", ws)) {
      sendError(ws, style, "SESSION_FULL", "ROOM_FULL", "Host slot occupied");
      return;
    }
    for (const oldHost of this.ctx.getWebSockets()) {
      if (oldHost === ws) continue;
      const oldMeta = oldHost.deserializeAttachment() as PeerAttachment | null;
      if (oldMeta?.role === "host") {
        oldMeta.role = "unregistered";
        oldHost.serializeAttachment(oldMeta);
        closeSafe(oldHost, 1000, "Host refreshed");
      }
    }
    await this.ctx.storage.put("hostPubKey", pubKey);
    meta.role = "host";
    meta.boundSessionId = sessionId;
    meta.pubKey = pubKey;
    meta.punchAddress = punchAddress;
    meta.alternatePunchAddresses = alternatePunchAddresses;
    meta.wireStyle = style;
    ws.serializeAttachment(meta);
    await this.ctx.storage.setAlarm(Date.now() + ttlMs);

    const clientAttachment = this.findAttachmentByRole("client");
    sendReady(
      ws,
      style,
      sessionId,
      clientAttachment !== null,
      clientAttachment?.punchAddress ?? "",
      clientAttachment?.pubKey ?? "",
      clientAttachment?.alternatePunchAddresses ?? []
    );
  }

  private async handleJoinSession(
    ws: WebSocket,
    meta: PeerAttachment,
    style: WireStyle,
    sessionId: string,
    pubKey: string,
    punchAddress: string,
    alternatePunchAddresses: string[],
    ttlMs: number
  ): Promise<void> {
    const hostEntry = this.findSocketAndAttachmentByRole("host");
    if (!hostEntry) {
      sendError(ws, style, "SESSION_NOT_FOUND", "ROOM_NOT_FOUND", "Host offline");
      return;
    }
    const existingClient = this.findAttachmentByRole("client");
    if (existingClient && existingClient.pubKey && existingClient.pubKey !== pubKey) {
      sendError(ws, style, "SESSION_FULL", "ROOM_FULL", "Session locked to active peer");
      return;
    }
    for (const oldClient of this.ctx.getWebSockets()) {
      if (oldClient === ws) continue;
      const oldMeta = oldClient.deserializeAttachment() as PeerAttachment | null;
      if (oldMeta?.role === "client") {
        oldMeta.role = "unregistered";
        oldClient.serializeAttachment(oldMeta);
        closeSafe(oldClient, 1000, "Replaced by reconnect");
      }
    }
    meta.role = "client";
    meta.boundSessionId = sessionId;
    meta.pubKey = pubKey;
    meta.punchAddress = punchAddress;
    meta.alternatePunchAddresses = alternatePunchAddresses;
    meta.wireStyle = style;
    ws.serializeAttachment(meta);
    await this.ctx.storage.setAlarm(Date.now() + ttlMs);

    sendReady(
      hostEntry.socket,
      hostEntry.meta.wireStyle,
      sessionId,
      true,
      punchAddress,
      pubKey,
      alternatePunchAddresses
    );
    sendReady(
      ws,
      style,
      sessionId,
      true,
      hostEntry.meta.punchAddress,
      hostEntry.meta.pubKey,
      hostEntry.meta.alternatePunchAddresses ?? []
    );
  }

  async alarm(): Promise<void> {
    for (const ws of this.ctx.getWebSockets()) {
      closeSafe(ws, 1000, "Session TTL expired");
    }
    await this.ctx.storage.deleteAll();
  }

  private hasActivePeer(role: "host" | "client", exclude?: WebSocket): boolean {
    return this.findSocketByRole(role, exclude) !== null;
  }

  private findSocketByRole(role: "host" | "client", exclude?: WebSocket): WebSocket | null {
    for (const s of this.ctx.getWebSockets()) {
      if (s === exclude || s.readyState !== WebSocket.OPEN) continue;
      const a = s.deserializeAttachment() as PeerAttachment | null;
      if (a?.role === role) return s;
    }
    return null;
  }

  private findAttachmentByRole(role: "host" | "client"): PeerAttachment | null {
    const s = this.findSocketByRole(role);
    return (s?.deserializeAttachment() as PeerAttachment | null) ?? null;
  }

  private findSocketAndAttachmentByRole(
    role: "host" | "client"
  ): { socket: WebSocket; meta: PeerAttachment } | null {
    const s = this.findSocketByRole(role);
    const meta = (s?.deserializeAttachment() as PeerAttachment | null) ?? null;
    return s && meta ? { socket: s, meta } : null;
  }
}

function createInitialControlGuardState(powChallenge: string, powVerified: boolean): ControlGuardState {
  return {
    powChallenge,
    powVerified,
    powFailures: 0,
    powChallengesIssued: 0,
    unregisteredControlCount: 0,
    controlWindowStartMs: 0,
    controlCountInWindow: 0,
    lastPingAtMs: 0,
    rapidPingBurst: 0,
  };
}

function parseControlJson(
  raw: string
): { ok: true; msg: Record<string, unknown> } | { ok: false; detail: string; oversized: boolean } {
  if (raw.length > MAX_CONTROL_FRAME_CHARS) {
    return { ok: false, detail: "Control message too large", oversized: true };
  }
  try {
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
      return { ok: false, detail: "Malformed JSON object", oversized: false };
    }
    return { ok: true, msg: parsed as Record<string, unknown> };
  } catch {
    return { ok: false, detail: "Malformed JSON", oversized: false };
  }
}

function recordControlAttempt(
  state: ControlGuardState,
  isRegistered: boolean,
  isPing: boolean,
  nowMs: number = Date.now()
): boolean {
  if (!isRegistered && !isPing) {
    state.unregisteredControlCount++;
    if (state.unregisteredControlCount > UNREGISTERED_MAX_CONTROL_MSGS) return false;
  }
  if (state.controlWindowStartMs === 0 || nowMs - state.controlWindowStartMs >= CONTROL_WINDOW_MS) {
    state.controlWindowStartMs = nowMs;
    state.controlCountInWindow = 1;
  } else {
    state.controlCountInWindow++;
    if (state.controlCountInWindow > CONTROL_MAX_PER_WINDOW) return false;
  }
  if (isPing) {
    if (state.lastPingAtMs > 0 && nowMs - state.lastPingAtMs < PING_MIN_INTERVAL_MS) {
      state.rapidPingBurst++;
      if (state.rapidPingBurst > PING_BURST_ALLOWANCE) return false;
    } else {
      state.rapidPingBurst = 0;
    }
    state.lastPingAtMs = nowMs;
  }
  return true;
}

function validateSessionFields(msg: Record<string, unknown>): boolean {
  const pubKey = typeof msg.peerPublicKeyBase64 === "string" ? msg.peerPublicKeyBase64 : "";
  const punch = typeof msg.punchAddress === "string" ? msg.punchAddress : "";
  return pubKey.length <= MAX_PUBKEY_LEN && punch.length <= MAX_PUNCH_ADDR_LEN;
}

async function evaluatePow(
  state: ControlGuardState,
  msg: Record<string, unknown>,
  bits: number
): Promise<{ status: "verified" } | { status: "challenge"; challenge: string } | { status: "too_many_attempts" }> {
  if (state.powVerified) return { status: "verified" };
  const challenge = typeof msg.powChallenge === "string" ? msg.powChallenge : "";
  const nonce = typeof msg.powNonce === "string" ? msg.powNonce : "";
  const badShape = challenge.length > MAX_CHALLENGE_LEN || nonce.length > MAX_NONCE_LEN;
  if (!badShape && state.powChallenge && challenge === state.powChallenge && nonce.length > 0) {
    if (await verifyPow(challenge, nonce, bits)) {
      state.powVerified = true;
      state.powChallenge = "";
      return { status: "verified" };
    }
  }
  if (badShape || challenge.length > 0 || nonce.length > 0) {
    state.powFailures++;
  }
  state.powChallengesIssued++;
  if (state.powFailures >= MAX_POW_FAILURES || state.powChallengesIssued > MAX_POW_CHALLENGES) {
    return { status: "too_many_attempts" };
  }
  state.powChallenge = crypto.randomUUID();
  return { status: "challenge", challenge: state.powChallenge };
}

function extractSessionId(msg: Record<string, unknown>): string {
  return String(msg.sessionId ?? msg.roomId ?? "").toUpperCase();
}

function sendError(
  ws: WebSocket,
  style: WireStyle,
  sessionCode: string,
  legacyCode: string,
  detail: string
): void {
  sendJson(ws, {
    type: "server_error",
    code: style === "legacy" ? legacyCode : sessionCode,
    detail,
  });
}

function extractAlternatePunchAddresses(raw: unknown): string[] {
  if (!Array.isArray(raw)) return [];
  return raw.filter((v): v is string => typeof v === "string" && v.length > 0 && v.length <= 128).slice(0, 4);
}

function sendReady(
  ws: WebSocket,
  style: WireStyle,
  sessionId: string,
  peerJoined: boolean,
  peerPunchAddress: string,
  peerPublicKeyBase64: string,
  peerAlternatePunchAddresses: string[]
): void {
  if (style === "legacy") {
    sendJson(ws, {
      type: "room_ready",
      roomId: sessionId,
      peerJoined,
      peerPunchAddress,
      peerPublicKeyBase64,
      peerAlternatePunchAddresses,
    });
    return;
  }
  sendJson(ws, {
    type: "session_ready",
    sessionId,
    peerJoined,
    peerPunchAddress,
    peerPublicKeyBase64,
    peerAlternatePunchAddresses,
  });
}

function renderConnectLandingHtml(): string {
  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>${CONNECT_OG_TITLE}</title>
  <meta name="description" content="${CONNECT_OG_DESCRIPTION}" />
  <meta property="og:type" content="website" />
  <meta property="og:site_name" content="aShell You" />
  <meta property="og:url" content="${WEBSITE_FALLBACK_URL}/connect" />
  <meta property="og:title" content="${CONNECT_OG_TITLE}" />
  <meta property="og:description" content="${CONNECT_OG_DESCRIPTION}" />
  <meta property="og:image" content="${CONNECT_OG_BANNER_URL}" />
  <meta property="og:image:secure_url" content="${CONNECT_OG_BANNER_URL}" />
  <meta property="og:image:type" content="image/jpeg" />
  <meta property="og:image:width" content="1280" />
  <meta property="og:image:height" content="640" />
  <meta property="og:image:alt" content="aShell You social banner" />
  <meta name="twitter:card" content="summary_large_image" />
  <meta name="twitter:title" content="${CONNECT_OG_TITLE}" />
  <meta name="twitter:description" content="${CONNECT_OG_DESCRIPTION}" />
  <meta name="twitter:image" content="${CONNECT_OG_BANNER_URL}" />
  <meta name="twitter:image:alt" content="aShell You social banner" />
  <style>
    :root { color-scheme: dark light; font-family: system-ui, -apple-system, sans-serif; }
    body { margin: 0; min-height: 100vh; display: grid; place-items: center; padding: 24px; background: #0f1115; color: #f4f6fa; }
    .card { max-width: 420px; width: 100%; background: #181c24; border: 1px solid #2b313e; border-radius: 20px; padding: 28px; text-align: center; }
    h1 { margin: 0 0 10px; font-size: 1.25rem; }
    p { margin: 0 0 20px; color: #aeb6c7; font-size: 0.95rem; line-height: 1.5; }
    .btn { display: block; width: 100%; box-sizing: border-box; padding: 13px 16px; border-radius: 12px; font-weight: 600; text-decoration: none; margin-top: 10px; }
    .primary { background: #6ea8fe; color: #081224; }
    .secondary { background: #262c38; color: #f4f6fa; }
  </style>
</head>
<body>
  <main class="card">
    <h1>aShell You Internet ADB</h1>
    <p id="status">Opening session in aShell You…</p>
    <a id="openBtn" class="btn primary" href="${WEBSITE_FALLBACK_URL}">Open in aShell You</a>
    <a class="btn secondary" href="${WEBSITE_FALLBACK_URL}">Visit ashellyou.com</a>
  </main>
  <script>
    (function () {
      var hash = window.location.hash || "";
      var fallback = "${WEBSITE_FALLBACK_URL}";
      var encodedFallback = encodeURIComponent(fallback);
      var intentUrl = "intent://connect" + hash + "#Intent;scheme=ashellyou;package=in.hridayan.ashell;S.browser_fallback_url=" + encodedFallback + ";end";
      var openBtn = document.getElementById("openBtn");
      var isAndroid = /Android/i.test(navigator.userAgent || "");
      if (isAndroid && hash.length > 1) {
        openBtn.href = intentUrl;
        window.location.replace(intentUrl);
        setTimeout(function () {
          if (!document.hidden) {
            window.location.replace(fallback);
          }
        }, 1800);
      } else {
        document.getElementById("status").textContent = "Get aShell You to connect to remote ADB sessions.";
        window.location.replace(fallback);
      }
    })();
  </script>
</body>
</html>`;
}

async function verifyPow(challenge: string, nonce: string, bits: number): Promise<boolean> {
  if (!nonce || bits <= 0) return bits <= 0;
  const data = new TextEncoder().encode(`${challenge}:${nonce}`);
  const hash = new Uint8Array(await crypto.subtle.digest("SHA-256", data));
  let zeroes = 0;
  for (const byte of hash) {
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
  return zeroes >= bits;
}

function sendJson(ws: WebSocket, payload: Record<string, unknown>): void {
  ws.send(JSON.stringify(payload));
}

function closeSafe(ws: WebSocket, code?: number, reason?: string): void {
  const validCode =
    typeof code === "number" &&
    code >= 1000 &&
    code <= 4999 &&
    code !== 1004 &&
    code !== 1005 &&
    code !== 1006 &&
    code !== 1015;
  try {
    if (validCode) {
      ws.close(code, reason ?? "");
    } else {
      ws.close();
    }
  } catch {
  }
}
