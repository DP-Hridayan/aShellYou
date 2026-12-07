package main

import (
	"crypto/rand"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"log"
	"net"
	"net/http"
	"os"
	"regexp"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/gorilla/websocket"
	"golang.org/x/time/rate"
)

const (
	defaultPort         = "8080"
	defaultUdpPort      = "8081"
	defaultPowBits      = 10
	maxFrameBytes       = 1048576
	udpTokenBytes       = 8
	udpSocketBuffer     = 4 * 1024 * 1024
	maxUdpPacketBytes   = maxFrameBytes + udpTokenBytes
	defaultSessionBytes = 2147483648 // 2 GB per session on Oracle Always Free / VPS
	roomIdleTTL         = 15 * time.Minute
)

var validRoomRegex = regexp.MustCompile(`^[A-Z2-9]{8,24}$`)

var upgrader = websocket.Upgrader{
	CheckOrigin: func(r *http.Request) bool { return true },
}

type peerConn struct {
	ws            *websocket.Conn
	mu            sync.Mutex
	role          string
	wireStyle     string
	pubKey        string
	punchAddress  string
	altAddresses  []string
	udpToken      [udpTokenBytes]byte
	udpTokenHex   string
	hasUdpToken   bool
	bytesRelayed  atomic.Int64
}

func (p *peerConn) writeText(payload map[string]any) error {
	p.mu.Lock()
	defer p.mu.Unlock()
	return p.ws.WriteJSON(payload)
}

func (p *peerConn) writeBinary(data []byte) error {
	p.mu.Lock()
	defer p.mu.Unlock()
	return p.ws.WriteMessage(websocket.BinaryMessage, data)
}

type udpSlot struct {
	mu       sync.RWMutex
	room     *room
	peer     *peerConn
	role     string
	addr     *net.UDPAddr
}

type room struct {
	mu           sync.Mutex
	hostPubKey   string
	clientPubKey string
	host         *peerConn
	client       *peerConn
	hostUdp      *udpSlot
	clientUdp    *udpSlot
	lastActive   time.Time
}

type relayHub struct {
	mu            sync.Mutex
	rooms         map[string]*room
	udpMu         sync.RWMutex
	udpSlots      map[[udpTokenBytes]byte]*udpSlot
	powBits       int
	sessionLimit  int64
	udpPublicAddr string
}

func newRelayHub(udpPublicAddr string) *relayHub {
	bits := envInt("POW_DIFFICULTY_BITS", defaultPowBits)
	limit := envInt64("MAX_SESSION_BYTES", defaultSessionBytes)
	h := &relayHub{
		rooms:         make(map[string]*room),
		udpSlots:      make(map[[udpTokenBytes]byte]*udpSlot),
		powBits:       bits,
		sessionLimit:  limit,
		udpPublicAddr: udpPublicAddr,
	}
	go h.gcLoop()
	return h
}

func (h *relayHub) gcLoop() {
	ticker := time.NewTicker(time.Minute)
	for range ticker.C {
		h.mu.Lock()
		now := time.Now()
		for id, r := range h.rooms {
			r.mu.Lock()
			if now.Sub(r.lastActive) > roomIdleTTL && r.host == nil && r.client == nil {
				delete(h.rooms, id)
			}
			r.mu.Unlock()
		}
		h.mu.Unlock()
	}
}

func (h *relayHub) registerUdpSlot(rm *room, peer *peerConn, role string) string {
	h.unregisterUdpSlot(peer)
	var tok [udpTokenBytes]byte
	_, _ = rand.Read(tok[:])
	slot := &udpSlot{
		room: rm,
		peer: peer,
		role: role,
	}
	peer.udpToken = tok
	peer.udpTokenHex = hex.EncodeToString(tok[:])
	peer.hasUdpToken = true

	h.udpMu.Lock()
	h.udpSlots[tok] = slot
	h.udpMu.Unlock()

	if role == "host" {
		rm.hostUdp = slot
	} else {
		rm.clientUdp = slot
	}
	return peer.udpTokenHex
}

func (h *relayHub) unregisterUdpSlot(peer *peerConn) {
	if !peer.hasUdpToken {
		return
	}
	h.udpMu.Lock()
	delete(h.udpSlots, peer.udpToken)
	h.udpMu.Unlock()
	peer.hasUdpToken = false
	peer.udpTokenHex = ""
}

func (h *relayHub) startUdpLoop(conn *net.UDPConn) {
	buf := make([]byte, maxUdpPacketBytes+64)
	for {
		n, srcAddr, err := conn.ReadFromUDP(buf)
		if err != nil {
			return
		}
		if n < udpTokenBytes || n > maxUdpPacketBytes {
			continue
		}
		var tok [udpTokenBytes]byte
		copy(tok[:], buf[:udpTokenBytes])

		h.udpMu.RLock()
		senderSlot := h.udpSlots[tok]
		h.udpMu.RUnlock()
		if senderSlot == nil {
			continue
		}

		senderSlot.mu.Lock()
		if senderSlot.addr == nil || !senderSlot.addr.IP.Equal(srcAddr.IP) || senderSlot.addr.Port != srcAddr.Port {
			ipCopy := make(net.IP, len(srcAddr.IP))
			copy(ipCopy, srcAddr.IP)
			senderSlot.addr = &net.UDPAddr{IP: ipCopy, Port: srcAddr.Port, Zone: srcAddr.Zone}
		}
		senderSlot.mu.Unlock()

		payloadLen := n - udpTokenBytes
		if payloadLen == 0 {
			continue
		}
		if senderSlot.peer.bytesRelayed.Add(int64(payloadLen)) > h.sessionLimit {
			continue
		}

		rm := senderSlot.room
		rm.mu.Lock()
		rm.lastActive = time.Now()
		var targetSlot *udpSlot
		if senderSlot.role == "host" {
			targetSlot = rm.clientUdp
		} else {
			targetSlot = rm.hostUdp
		}
		rm.mu.Unlock()

		if targetSlot == nil {
			continue
		}
		targetSlot.mu.RLock()
		targetAddr := targetSlot.addr
		targetSlot.mu.RUnlock()
		if targetAddr != nil {
			_, _ = conn.WriteToUDP(buf[udpTokenBytes:n], targetAddr)
		}
	}
}

func (h *relayHub) handleWS(w http.ResponseWriter, r *http.Request) {
	conn, err := upgrader.Upgrade(w, r, nil)
	if err != nil {
		return
	}
	conn.SetReadLimit(maxFrameBytes + 4096)

	peer := &peerConn{ws: conn}
	var boundRoom *room
	var boundRoomID string
	challenge := randomChallenge()

	defer func() {
		h.unregisterUdpSlot(peer)
		if boundRoom != nil {
			var notifyPeer *peerConn
			cleanReason := "host_disconnected"
			boundRoom.mu.Lock()
			if boundRoom.host == peer {
				boundRoom.host = nil
				boundRoom.hostUdp = nil
				notifyPeer = boundRoom.client
			}
			if boundRoom.client == peer {
				boundRoom.client = nil
				boundRoom.clientUdp = nil
				notifyPeer = boundRoom.host
				cleanReason = "client_disconnected"
			}
			boundRoom.lastActive = time.Now()
			boundRoom.mu.Unlock()
			if notifyPeer != nil {
				_ = notifyPeer.writeText(map[string]any{"type": "peer_left", "reason": cleanReason})
			}
		}
		_ = conn.Close()
	}()

	for {
		msgType, data, err := conn.ReadMessage()
		if err != nil {
			return
		}
		if msgType == websocket.BinaryMessage {
			if boundRoom == nil || len(data) > maxFrameBytes {
				_ = peer.writeText(map[string]any{"type": "server_error", "code": "POLICY_REJECTED"})
				return
			}
			if peer.bytesRelayed.Add(int64(len(data))) > h.sessionLimit {
				_ = peer.writeText(map[string]any{
					"type":          "server_error",
					"code":          "QUOTA_EXCEEDED",
					"detail":        "Session relay quota reached",
					"retryAfterSec": 3600,
				})
				return
			}
			boundRoom.mu.Lock()
			boundRoom.lastActive = time.Now()
			target := boundRoom.client
			if peer.role == "client" {
				target = boundRoom.host
			}
			boundRoom.mu.Unlock()
			if target != nil {
				_ = target.writeBinary(data)
			}
			continue
		}

		var msg map[string]any
		if json.Unmarshal(data, &msg) != nil {
			continue
		}
		kind, _ := msg["type"].(string)
		if kind == "ping_health" {
			_ = peer.writeText(map[string]any{
				"type":            "ping_health",
				"sentAtMs":        msg["sentAtMs"],
				"protocolVersion": 1,
				"serverNotice":    "ashellyou-go-relay",
			})
			continue
		}
		if kind == "stop_session" && boundRoom != nil && peer.role == "host" {
			boundRoom.mu.Lock()
			target := boundRoom.client
			boundRoom.client = nil
			boundRoom.clientUdp = nil
			boundRoom.host = nil
			boundRoom.hostUdp = nil
			boundRoom.mu.Unlock()
			if target != nil {
				_ = target.writeText(map[string]any{"type": "peer_left", "reason": "host_stopped"})
			}
			return
		}

		isCreate := kind == "create_session" || kind == "create_room"
		isJoin := kind == "join_session" || kind == "join_room"
		if !isCreate && !isJoin {
			continue
		}
		style := "session"
		if kind == "create_room" || kind == "join_room" {
			style = "legacy"
		}
		gotChal, _ := msg["powChallenge"].(string)
		gotNonce, _ := msg["powNonce"].(string)
		if gotChal != challenge || !verifyPow(challenge, gotNonce, h.powBits) {
			challenge = randomChallenge()
			_ = peer.writeText(map[string]any{
				"type":           "pow_challenge",
				"challenge":      challenge,
				"difficultyBits": h.powBits,
			})
			continue
		}

		roomID := extractSessionID(msg)
		if !validRoomRegex.MatchString(roomID) {
			code := "SESSION_NOT_FOUND"
			if style == "legacy" {
				code = "ROOM_NOT_FOUND"
			}
			_ = peer.writeText(map[string]any{"type": "server_error", "code": code})
			continue
		}

		pubKey, _ := msg["peerPublicKeyBase64"].(string)
		punch, _ := msg["punchAddress"].(string)
		altPunches := extractAltAddresses(msg["alternatePunchAddresses"])

		h.mu.Lock()
		rm := h.rooms[roomID]
		if rm == nil {
			rm = &room{lastActive: time.Now()}
			h.rooms[roomID] = rm
		}
		h.mu.Unlock()

		rm.mu.Lock()
		rm.lastActive = time.Now()
		if isCreate {
			if rm.hostPubKey != "" && rm.hostPubKey != pubKey && rm.host != nil {
				rm.mu.Unlock()
				_ = peer.writeText(map[string]any{"type": "server_error", "code": fullCode(style)})
				return
			}
			var staleHost *peerConn
			if rm.host != nil && rm.host != peer {
				staleHost = rm.host
				h.unregisterUdpSlot(staleHost)
			}
			rm.hostPubKey = pubKey
			peer.role = "host"
			peer.wireStyle = style
			peer.pubKey = pubKey
			peer.punchAddress = punch
			peer.altAddresses = altPunches
			rm.host = peer
			hostToken := ""
			if h.udpPublicAddr != "" {
				hostToken = h.registerUdpSlot(rm, peer, "host")
			}
			boundRoom = rm
			boundRoomID = roomID
			cReady := rm.client != nil
			cPunch := ""
			var cAlt []string
			if rm.client != nil {
				cPunch = rm.client.punchAddress
				cAlt = rm.client.altAddresses
			}
			rm.mu.Unlock()
			if staleHost != nil {
				_ = staleHost.ws.Close()
			}
			_ = peer.writeText(h.buildReadyPayload(
				style,
				boundRoomID,
				cReady,
				cPunch,
				cAlt,
				rm.clientPubKey,
				hostToken,
			))
			continue
		}

		if rm.host == nil {
			rm.mu.Unlock()
			_ = peer.writeText(map[string]any{"type": "server_error", "code": notFoundCode(style)})
			return
		}
		if rm.clientPubKey != "" && rm.clientPubKey != pubKey && rm.client != nil {
			rm.mu.Unlock()
			_ = peer.writeText(map[string]any{"type": "server_error", "code": fullCode(style)})
			return
		}
		var staleClient *peerConn
		if rm.client != nil && rm.client != peer {
			staleClient = rm.client
			h.unregisterUdpSlot(staleClient)
		}
		rm.clientPubKey = pubKey
		peer.role = "client"
		peer.wireStyle = style
		peer.pubKey = pubKey
		peer.punchAddress = punch
		peer.altAddresses = altPunches
		rm.client = peer
		clientToken := ""
		if h.udpPublicAddr != "" {
			clientToken = h.registerUdpSlot(rm, peer, "client")
		}
		boundRoom = rm
		boundRoomID = roomID
		hostPeer := rm.host
		hostPunch := hostPeer.punchAddress
		hostAlt := hostPeer.altAddresses
		hostPub := rm.hostPubKey
		hostToken := hostPeer.udpTokenHex
		hostStyle := hostPeer.wireStyle
		rm.mu.Unlock()
		if staleClient != nil {
			_ = staleClient.ws.Close()
		}

		_ = hostPeer.writeText(h.buildReadyPayload(
			hostStyle,
			boundRoomID,
			true,
			punch,
			altPunches,
			pubKey,
			hostToken,
		))
		_ = peer.writeText(h.buildReadyPayload(
			style,
			boundRoomID,
			true,
			hostPunch,
			hostAlt,
			hostPub,
			clientToken,
		))
	}
}

func (h *relayHub) buildReadyPayload(
	style string,
	id string,
	peerJoined bool,
	peerPunch string,
	peerAlt []string,
	peerPubKey string,
	udpToken string,
) map[string]any {
	readyType := "session_ready"
	idField := "sessionId"
	if style == "legacy" {
		readyType = "room_ready"
		idField = "roomId"
	}
	payload := map[string]any{
		"type":                        readyType,
		idField:                       id,
		"peerJoined":                  peerJoined,
		"peerPunchAddress":            peerPunch,
		"peerAlternatePunchAddresses": peerAlt,
		"peerPublicKeyBase64":         peerPubKey,
		"maxFrameBytes":               maxFrameBytes,
	}
	if h.udpPublicAddr != "" && udpToken != "" {
		payload["udpRelayAddress"] = h.udpPublicAddr
		payload["udpRelayToken"] = udpToken
	}
	return payload
}

func extractSessionID(msg map[string]any) string {
	if raw, ok := msg["sessionId"].(string); ok && raw != "" {
		return strings.ToUpper(strings.TrimSpace(raw))
	}
	raw, _ := msg["roomId"].(string)
	return strings.ToUpper(strings.TrimSpace(raw))
}

func extractAltAddresses(raw any) []string {
	items, ok := raw.([]any)
	if !ok {
		return nil
	}
	out := make([]string, 0, len(items))
	for _, it := range items {
		if s, ok := it.(string); ok && len(s) > 0 && len(s) <= 128 {
			out = append(out, s)
			if len(out) >= 4 {
				break
			}
		}
	}
	return out
}

func fullCode(style string) string {
	if style == "legacy" {
		return "ROOM_FULL"
	}
	return "SESSION_FULL"
}

func notFoundCode(style string) string {
	if style == "legacy" {
		return "ROOM_NOT_FOUND"
	}
	return "SESSION_NOT_FOUND"
}

func randomChallenge() string {
	b := make([]byte, 16)
	_, _ = rand.Read(b)
	return hex.EncodeToString(b)
}

func verifyPow(challenge, nonce string, bits int) bool {
	if bits <= 0 {
		return true
	}
	if nonce == "" {
		return false
	}
	sum := sha256.Sum256([]byte(challenge + ":" + nonce))
	zeroes := 0
	for _, b := range sum {
		if b == 0 {
			zeroes += 8
			continue
		}
		for mask := byte(0x80); mask > 0 && (b&mask) == 0; mask >>= 1 {
			zeroes++
		}
		break
	}
	return zeroes >= bits
}

func envInt(key string, fallback int) int {
	v, err := strconv.Atoi(os.Getenv(key))
	if err != nil {
		return fallback
	}
	return v
}

func envInt64(key string, fallback int64) int64 {
	v, err := strconv.ParseInt(os.Getenv(key), 10, 64)
	if err != nil {
		return fallback
	}
	return v
}

func main() {
	udpPort := strings.TrimSpace(os.Getenv("UDP_PORT"))
	if udpPort == "" {
		udpPort = defaultUdpPort
	}
	udpPublicAddr := strings.TrimSpace(os.Getenv("UDP_PUBLIC_ADDR"))
	var udpConn *net.UDPConn
	if udpPort != "0" && udpPort != "-1" {
		addr, err := net.ResolveUDPAddr("udp", ":"+udpPort)
		if err != nil {
			log.Fatalf("Failed to resolve UDP port %s: %v", udpPort, err)
		}
		c, err := net.ListenUDP("udp", addr)
		if err != nil {
			log.Fatalf("Failed to bind UDP relay port %s: %v", udpPort, err)
		}
		_ = c.SetReadBuffer(udpSocketBuffer)
		_ = c.SetWriteBuffer(udpSocketBuffer)
		udpConn = c
		if udpPublicAddr == "" {
			udpPublicAddr = ":" + udpPort
		}
		log.Printf("aShell You UDP fast-forward relay listening on :%s (advertised as %s)", udpPort, udpPublicAddr)
	}

	hub := newRelayHub(udpPublicAddr)
	if udpConn != nil {
		go hub.startUdpLoop(udpConn)
	}

	ipLimiter := rate.NewLimiter(rate.Every(100*time.Millisecond), 30)

	mux := http.NewServeMux()
	mux.HandleFunc("/health", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(`{"ok":true,"service":"ashellyou-go-relay"}`))
	})
	mux.HandleFunc("/ws", func(w http.ResponseWriter, r *http.Request) {
		if !ipLimiter.Allow() {
			w.Header().Set("Retry-After", "5")
			http.Error(w, "rate limited", http.StatusTooManyRequests)
			return
		}
		hub.handleWS(w, r)
	})

	port := os.Getenv("PORT")
	if port == "" {
		port = defaultPort
	}
	log.Printf("aShell You Internet ADB Go relay listening on :%s", port)
	log.Fatal(http.ListenAndServe(":"+port, mux))
}
