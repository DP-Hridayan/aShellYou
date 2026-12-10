# Cloudflare Worker Relay (Free Plan, No Credit Card)

Zero-knowledge WebSocket signaling & encrypted fallback relay for **aShell You Internet ADB**.

## Features & Free-Tier Fair-Use Guardrails
- **100% Zero-Knowledge:** Reads only session setup JSON (`sessionId`, peer Ed25519 pubkey, public NAT endpoint). Encrypted ADB payloads (`Frame.Binary`) are opaque blobs.
- **O(1) Sharded Session Lookup:** Each 12-character Session ID maps deterministically via `SESSION_HUB.idFromName(sessionId)` to an isolated SQLite-backed Durable Object (`SessionHubDurableObject`). Clients pass `?session=<ID>` for direct Durable Object WebSocket Hibernation with zero proxy hops across thousands of concurrent sessions.
- **2-Peer Key-Locked Sessions:** Once Host creates a session and Client joins, conflicting active hosts or extra strangers are rejected cleanly (`SESSION_FULL`) without interrupting the live session.
- **Anti-Flood PoW Challenge:** Lightweight SHA-256 Proof-of-Work gate (`12`-bit default), single-use challenges, 1-session-per-socket binding, strict control-frame rate limiting, and immediate closure of unregistered binary senders prevent bot connection floods.
- **Free Quota Protection:** Built-in `MAX_SESSION_BYTES` (25 MB default), `MAX_FRAME_BYTES` (1 MiB), per-DO socket cap, and `30s` unregistered DO idle sweep protect Cloudflare's free tier 100k requests/day limit.

## Free-Plan Edge WAF Rate Limiting (Recommended)
In-worker checks still count Worker invocations, so configure Cloudflare's free **Security -> WAF -> Rate limiting rules** to block floods at the edge before `fetch()` runs:
1. **Rule 1 (Free Plan rule slot):** Match `URI Path equals /ws` -> `Rate: 20 requests per 10 seconds` per IP -> Action: `Block` for `60 seconds` (covers WebSocket handshakes and `/health` / reconnect bursts without affecting normal sessions or `1.5s` health polling).
2. *(Optional Paid/Pro)* Cache `/connect` & `/.well-known/assetlinks.json` (`cache-control: max-age=300` is already set).

## Deploy
1. Make sure `ashellyou.com` DNS is active on Cloudflare (nameservers pointed to Cloudflare).
2. Install dependencies & log in (from `relay/cloudflare-worker/`):
   ```powershell
   npm install
   npx wrangler login
   ```
3. Deploy the Worker & Durable Object:
   ```powershell
   npx wrangler deploy
   ```
   `wrangler.toml` sets `workers_dev = false` and attaches `relay.ashellyou.com` as a managed Custom Domain (`custom_domain = true`), so Cloudflare automatically provisions the DNS record and TLS certificate without exposing a `*.workers.dev` URL.
4. Verify HTTPS health check before testing in the app:
   - Open `https://relay.ashellyou.com/health` in a browser — it should return `{"ok":true,"service":"ashellyou-relay",...}`.
5. **Enable WhatsApp / Social App-Link Auto-Open + `ashellyou.com` Website Fallback:**
   - Release signing (`in.hridayan.ashell`, SHA-256 `DC:42:17:20:3A:72:84:BD:15:9D:7B:86:3B:79:90:62:00:69:C7:92:9D:6F:5A:51:F5:9A:32:1E:77:F1:8D:4C`) is pre-configured in `src/worker.ts` (`DEFAULT_ASSET_LINKS`) (debug builds use per-machine signing and are omitted).
   - `wrangler.toml` routes `ashellyou.com/connect*` and `ashellyou.com/.well-known/assetlinks.json` directly through the Worker so App Links verification, invite link redirects, and rich social preview tags all work seamlessly from one deployment.
   - When aShell You release build is installed and App Links are verified, Android opens the app directly into the Session Preview BottomSheet. When aShell You is not installed, `https://ashellyou.com/connect` redirects users straight to `https://ashellyou.com`.
