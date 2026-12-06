package main

import (
	"crypto/rand"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"log"
	"net/http"
	"os"
	"regexp"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/gorilla/websocket"
	"golang.org/x/time/rate"
)

const (
	defaultPort         = "8080"
	defaultPowBits      = 10
	maxFrameBytes       = 1048576
	defaultSessionBytes = 2147483648 // 2 GB per session on Oracle Always Free / VPS
	roomIdleTTL         = 15 * time.Minute
)

var validRoomRegex = regexp.MustCompile(`^[A-Z2-9]{8,24}$`)

var upgrader = websocket.Upgrader{
	CheckOrigin: func(r *http.Request) bool { return true },
}

type peerConn struct {
	ws           *websocket.Conn
	mu           sync.Mutex
	role         string
	pubKey       string
	punchAddress string
	bytesRelayed int64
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

type room struct {
	mu           sync.Mutex
	hostPubKey   string
	clientPubKey string
	host         *peerConn
	client       *peerConn
	lastActive   time.Time
}

type relayHub struct {
	mu           sync.Mutex
	rooms        map[string]*room
	powBits      int
	sessionLimit int64
}

func newRelayHub() *relayHub {
	bits := envInt("POW_DIFFICULTY_BITS", defaultPowBits)
	limit := envInt64("MAX_SESSION_BYTES", defaultSessionBytes)
	h := &relayHub{
		rooms:        make(map[string]*room),
		powBits:      bits,
		sessionLimit: limit,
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
		if boundRoom != nil {
			boundRoom.mu.Lock()
			if boundRoom.host == peer {
				boundRoom.host = nil
			}
			if boundRoom.client == peer {
				boundRoom.client = nil
			}
			boundRoom.lastActive = time.Now()
			boundRoom.mu.Unlock()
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
			peer.bytesRelayed += int64(len(data))
			if peer.bytesRelayed > h.sessionLimit {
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

		if kind != "create_room" && kind != "join_room" {
			continue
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

		rawRoom, _ := msg["roomId"].(string)
		roomID := strings.ToUpper(strings.TrimSpace(rawRoom))
		if !validRoomRegex.MatchString(roomID) {
			_ = peer.writeText(map[string]any{"type": "server_error", "code": "ROOM_NOT_FOUND"})
			continue
		}

		pubKey, _ := msg["peerPublicKeyBase64"].(string)
		punch, _ := msg["punchAddress"].(string)

		h.mu.Lock()
		rm := h.rooms[roomID]
		if rm == nil {
			rm = &room{lastActive: time.Now()}
			h.rooms[roomID] = rm
		}
		h.mu.Unlock()

		rm.mu.Lock()
		rm.lastActive = time.Now()
		if kind == "create_room" {
			if rm.hostPubKey != "" && rm.hostPubKey != pubKey && rm.host != nil {
				rm.mu.Unlock()
				_ = peer.writeText(map[string]any{"type": "server_error", "code": "ROOM_FULL"})
				return
			}
			rm.hostPubKey = pubKey
			peer.role = "host"
			peer.pubKey = pubKey
			peer.punchAddress = punch
			rm.host = peer
			boundRoom = rm
			boundRoomID = roomID
			cReady := rm.client != nil
			cPunch := ""
			if rm.client != nil {
				cPunch = rm.client.punchAddress
			}
			rm.mu.Unlock()
			_ = peer.writeText(map[string]any{
				"type":                "room_ready",
				"roomId":              boundRoomID,
				"peerJoined":          cReady,
				"peerPunchAddress":    cPunch,
				"peerPublicKeyBase64": rm.clientPubKey,
			})
			continue
		}

		if rm.host == nil {
			rm.mu.Unlock()
			_ = peer.writeText(map[string]any{"type": "server_error", "code": "ROOM_NOT_FOUND"})
			return
		}
		if rm.clientPubKey != "" && rm.clientPubKey != pubKey && rm.client != nil {
			rm.mu.Unlock()
			_ = peer.writeText(map[string]any{"type": "server_error", "code": "ROOM_FULL"})
			return
		}
		rm.clientPubKey = pubKey
		peer.role = "client"
		peer.pubKey = pubKey
		peer.punchAddress = punch
		rm.client = peer
		boundRoom = rm
		boundRoomID = roomID
		hostPeer := rm.host
		hostPunch := hostPeer.punchAddress
		hostPub := rm.hostPubKey
		rm.mu.Unlock()

		_ = hostPeer.writeText(map[string]any{
			"type":                "room_ready",
			"roomId":              boundRoomID,
			"peerJoined":          true,
			"peerPunchAddress":    punch,
			"peerPublicKeyBase64": pubKey,
		})
		_ = peer.writeText(map[string]any{
			"type":                "room_ready",
			"roomId":              boundRoomID,
			"peerJoined":          true,
			"peerPunchAddress":    hostPunch,
			"peerPublicKeyBase64": hostPub,
		})
	}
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
	hub := newRelayHub()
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
