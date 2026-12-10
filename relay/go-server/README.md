# Self-Hosted Go Relay (Oracle Always Free / VPS)

High-throughput stateless WebSocket signaling + encrypted fallback relay built for Oracle Cloud Always Free (Ampere ARM64, 10 TB/month free egress) or any VPS with TLS termination (Caddy, Nginx, or Cloudflare Tunnel).

## Quick Start
```bash
docker build -t ashellyou-relay .
docker run -d --name ashellyou-relay --restart unless-stopped \
  -p 8080:8080 \
  -p 8081:8081/udp \
  -e UDP_PORT=8081 \
  -e MAX_SESSION_BYTES=2147483648 \
  -e MAX_ROOMS=10000 \
  -e POW_DIFFICULTY_BITS=12 \
  ashellyou-relay
```

Put behind Caddy for automatic HTTPS (`wss://relay.yourdomain.com/ws`):
```caddy
relay.yourdomain.com {
    reverse_proxy localhost:8080
}
```
