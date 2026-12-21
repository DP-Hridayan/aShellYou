package com.genymobile.scrcpy.device;

import com.genymobile.scrcpy.control.ControlChannel;
import com.genymobile.scrcpy.control.ControlMessage;
import com.genymobile.scrcpy.control.ControlMessageReader;
import com.genymobile.scrcpy.util.Ln;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Wi-Fi ADB LAN UDP fast-lane server bridge handling low-latency touch injection and sliced/FEC
 * media transmission with NACK recovery and 100 ms delay-gradient pacing, cleanly isolated from ADB TCP.
 */
final class LanUdpBridge {

    private static final int STREAM_ID_VIDEO = 1;
    private static final int MAX_SLICE_BYTES = 1040;
    private static final int MAX_FEC_SLICES = 64;
    private static final int DUAL_PARITY_MIN = 4;
    private static final int PARITY_ALL = 0;
    private static final int PARITY_EVEN = 1;
    private static final int PARITY_ODD = 2;

    private static final byte KIND_SLICE = 1;
    private static final byte KIND_NACK = 2;
    private static final byte KIND_PLI = 3;
    private static final byte KIND_FEC = 4;
    private static final byte KIND_FEEDBACK = 6;
    private static final byte KIND_PING = 10;
    private static final byte KIND_PONG = 11;
    private static final byte KIND_INPUT = 12;

    private static final int SLICE_HEADER_BYTES = 22;
    private static final int FEC_HEADER_BYTES = 18;
    private static final int FLAG_KEY = 1;
    private static final int FLAG_PARITY_EVEN = 2;
    private static final int FLAG_PARITY_ODD = 4;

    private static final int RX_BUF_BYTES = 2048;
    private static final int MAX_PENDING_FRAMES = 4;
    private static final int CACHE_SIZE = 8;
    private static final long MAX_FRAME_AGE_MS = 280L;
    private static final long SYNC_COOLDOWN_MS = 600L;
    private static final int MIN_PACING_BPS = 320_000;
    private static final int MAX_PACING_BPS = 12_000_000;
    private static final int DEFAULT_PACING_BPS = 8_000_000;
    private static final long NS_PER_MS = 1_000_000L;
    private static final long MAX_PACER_HORIZON_NS = 20_000_000L;
    private static final long ENCODER_PUSH_COOLDOWN_MS = 250L;

    private static final class PendingFrame {
        final int epoch;
        final int seq;
        final boolean keyFrame;
        final byte[] bytes;
        final long queuedAtMs;

        PendingFrame(int epoch, int seq, boolean keyFrame, byte[] bytes, long queuedAtMs) {
            this.epoch = epoch;
            this.seq = seq;
            this.keyFrame = keyFrame;
            this.bytes = bytes;
            this.queuedAtMs = queuedAtMs;
        }
    }

    private final DatagramSocket socket;
    private final LanUdpAuth auth;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final Object txQueueLock = new Object();
    private final ArrayDeque<PendingFrame> txQueue = new ArrayDeque<>();
    private final Map<Long, List<byte[]>> sliceCache = new LinkedHashMap<Long, List<byte[]>>(CACHE_SIZE, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, List<byte[]>> eldest) {
            return size() > CACHE_SIZE;
        }
    };

    private volatile SocketAddress peerAddress;
    private volatile ControlChannel controlChannel;
    private int currentEpoch = 0;
    private int nextFrameSeq = 0;
    private int lastInputStreamId = 0;
    private int lastInputSeq = 0;
    private long lastSyncRequestMs = 0L;
    private boolean awaitingCleanIdr = false;

    private int pacingBps = DEFAULT_PACING_BPS;
    private int lastEncoderPushBps = DEFAULT_PACING_BPS;
    private long lastEncoderPushMs = 0L;
    private int cleanFeedbackStreak = 0;
    private long nextPaceDueNs = 0L;

    private Thread rxThread;
    private Thread txThread;

    LanUdpBridge(DatagramSocket socket, String tokenHex) {
        this.socket = socket;
        this.auth = new LanUdpAuth(tokenHex);
    }

    int getLocalPort() {
        return socket.getLocalPort();
    }

    void attachControlChannel(ControlChannel channel) {
        this.controlChannel = channel;
    }

    void start() {
        rxThread = new Thread(this::runRxLoop, "lan-udp-rx");
        txThread = new Thread(this::runTxLoop, "lan-udp-tx");
        rxThread.setDaemon(true);
        txThread.setDaemon(true);
        rxThread.start();
        txThread.start();
    }

    boolean isPeerReady() {
        return !closed.get() && peerAddress != null;
    }

    void advanceEpoch() {
        synchronized (txQueueLock) {
            currentEpoch++;
            nextFrameSeq = 0;
            awaitingCleanIdr = false;
            txQueue.clear();
            sliceCache.clear();
        }
    }

    void enqueueVideoFrame(boolean keyFrame, byte[] packetBytes) {
        if (closed.get() || peerAddress == null) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        synchronized (txQueueLock) {
            if (keyFrame) {
                txQueue.clear();
                awaitingCleanIdr = false;
            } else if (awaitingCleanIdr || txQueue.size() >= MAX_PENDING_FRAMES || isHeadStaleLocked(nowMs)) {
                txQueue.removeIf(frame -> !frame.keyFrame);
                awaitingCleanIdr = true;
                requestSyncFrameLocked(nowMs);
                return;
            }
            txQueue.addLast(new PendingFrame(currentEpoch, ++nextFrameSeq, keyFrame, packetBytes, nowMs));
            txQueueLock.notifyAll();
        }
    }

    private boolean isHeadStaleLocked(long nowMs) {
        PendingFrame head = txQueue.peekFirst();
        return head != null && !head.keyFrame && (nowMs - head.queuedAtMs) >= MAX_FRAME_AGE_MS;
    }

    private void requestSyncFrameLocked(long nowMs) {
        if (nowMs - lastSyncRequestMs < SYNC_COOLDOWN_MS) {
            return;
        }
        lastSyncRequestMs = nowMs;
        ControlChannel ch = controlChannel;
        if (ch != null) {
            ch.enqueueControlMessage(ControlMessage.createEmpty(ControlMessage.TYPE_REQUEST_SYNC_FRAME));
        }
    }

    void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        synchronized (txQueueLock) {
            txQueue.clear();
            txQueueLock.notifyAll();
        }
        socket.close();
    }

    private void runRxLoop() {
        byte[] buf = new byte[RX_BUF_BYTES];
        while (!closed.get() && !socket.isClosed()) {
            DatagramPacket pkt = new DatagramPacket(buf, buf.length);
            try {
                socket.receive(pkt);
            } catch (IOException e) {
                break;
            }
            byte[] plain = auth.open(pkt.getData(), pkt.getLength());
            if (plain == null || plain.length == 0) {
                continue;
            }
            peerAddress = pkt.getSocketAddress();
            handleIncomingPayload(plain, pkt.getSocketAddress());
        }
    }

    private void handleIncomingPayload(byte[] plain, SocketAddress sender) {
        byte kind = plain[0];
        if (kind == KIND_PING) {
            sendRawTo(new byte[]{KIND_PONG}, sender);
        } else if (kind == KIND_INPUT) {
            handleInputWindow(plain);
        } else if (kind == KIND_NACK) {
            handleNack(plain);
        } else if (kind == KIND_PLI) {
            ControlChannel ch = controlChannel;
            if (ch != null) {
                ch.enqueueControlMessage(ControlMessage.createEmpty(ControlMessage.TYPE_REQUEST_SYNC_FRAME));
            }
        } else if (kind == KIND_FEEDBACK) {
            handleFeedback(plain);
        }
    }

    private void handleInputWindow(byte[] plain) {
        ControlChannel ch = controlChannel;
        if (ch == null || plain.length < 10) {
            return;
        }
        ByteBuffer buf = ByteBuffer.wrap(plain, 1, plain.length - 1).order(ByteOrder.BIG_ENDIAN);
        int streamId = buf.getInt();
        buf.getInt(); // highest seq
        int count = buf.get() & 0xFF;
        if (streamId != lastInputStreamId) {
            lastInputStreamId = streamId;
            lastInputSeq = 0;
        }
        for (int i = 0; i < count; i++) {
            if (buf.remaining() < 6) {
                return;
            }
            int seq = buf.getInt();
            int len = buf.getShort() & 0xFFFF;
            if (len < 0 || buf.remaining() < len) {
                return;
            }
            byte[] batch = new byte[len];
            buf.get(batch);
            if (seq > lastInputSeq) {
                lastInputSeq = seq;
                enqueueParsedControlBatch(ch, batch);
            }
        }
    }

    private static void enqueueParsedControlBatch(ControlChannel ch, byte[] batch) {
        ByteArrayInputStream bais = new ByteArrayInputStream(batch);
        ControlMessageReader reader = new ControlMessageReader(bais);
        while (true) {
            try {
                ch.enqueueControlMessage(reader.read());
            } catch (EOFException eof) {
                return;
            } catch (IOException e) {
                Ln.w("Failed parsing LAN UDP control batch: " + e.getMessage());
                return;
            }
        }
    }

    private void handleNack(byte[] plain) {
        if (plain.length < 17) {
            return;
        }
        ByteBuffer buf = ByteBuffer.wrap(plain, 1, 16).order(ByteOrder.BIG_ENDIAN);
        int streamId = buf.getInt();
        int epoch = buf.getInt();
        int frameSeq = buf.getInt();
        int mask = buf.getInt();
        if (streamId != STREAM_ID_VIDEO) {
            return;
        }
        List<byte[]> cached;
        synchronized (txQueueLock) {
            cached = sliceCache.get(cacheKey(epoch, frameSeq));
        }
        if (cached == null) {
            return;
        }
        SocketAddress target = peerAddress;
        if (target == null) {
            return;
        }
        for (int i = 0; i < cached.size() && i < 32; i++) {
            if (mask == 0 || (mask & (1 << i)) != 0) {
                sendRawTo(cached.get(i), target);
            }
        }
    }

    private void handleFeedback(byte[] plain) {
        if (plain.length < 25) {
            return;
        }
        ByteBuffer buf = ByteBuffer.wrap(plain, 1, 24).order(ByteOrder.BIG_ENDIAN);
        buf.getInt(); // streamId
        buf.getInt(); // epoch
        int receivedBps = buf.getInt();
        int queueDelayMs = buf.getInt();
        int lossPerMille = buf.getInt();
        int expiredFrames = buf.getInt();

        boolean severe = lossPerMille >= 80 || expiredFrames > 0 || queueDelayMs >= 160;
        boolean mild = lossPerMille >= 25 || queueDelayMs >= 80;
        int nextBps = pacingBps;
        if (severe) {
            cleanFeedbackStreak = 0;
            nextBps = (int) ((nextBps * 78L) / 100L);
            if (receivedBps >= MIN_PACING_BPS) {
                nextBps = Math.min(nextBps, (int) ((receivedBps * 88L) / 100L));
            }
        } else if (mild) {
            cleanFeedbackStreak = 0;
            nextBps = (int) ((nextBps * 88L) / 100L);
        } else if (queueDelayMs < 45 && lossPerMille == 0) {
            if (++cleanFeedbackStreak >= 2) {
                cleanFeedbackStreak = 0;
                int step = Math.max(120_000, nextBps / 10);
                nextBps = nextBps + step;
            }
        }
        pacingBps = Math.max(MIN_PACING_BPS, Math.min(MAX_PACING_BPS, nextBps));
        long nowMs = System.currentTimeMillis();
        ControlChannel ch = controlChannel;
        if (ch != null && nowMs - lastEncoderPushMs >= ENCODER_PUSH_COOLDOWN_MS) {
            boolean shiftedSignificantly = Math.abs(pacingBps - lastEncoderPushBps) * 100 >= lastEncoderPushBps * 12;
            if (shiftedSignificantly) {
                lastEncoderPushMs = nowMs;
                lastEncoderPushBps = pacingBps;
                ch.enqueueControlMessage(ControlMessage.createSetVideoBitrate(pacingBps));
            }
        }
    }

    private void runTxLoop() {
        while (!closed.get()) {
            PendingFrame next = pollNextFrame();
            if (next == null) {
                break;
            }
            emitFrame(next);
        }
    }

    private PendingFrame pollNextFrame() {
        synchronized (txQueueLock) {
            while (!closed.get()) {
                long nowMs = System.currentTimeMillis();
                PendingFrame head = txQueue.pollFirst();
                if (head != null) {
                    if (!head.keyFrame && nowMs - head.queuedAtMs >= MAX_FRAME_AGE_MS) {
                        awaitingCleanIdr = true;
                        requestSyncFrameLocked(nowMs);
                        continue;
                    }
                    return head;
                }
                try {
                    txQueueLock.wait();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            }
            return null;
        }
    }

    private void emitFrame(PendingFrame frame) {
        SocketAddress target = peerAddress;
        if (target == null) {
            return;
        }
        List<byte[]> packets = sliceAndBuildFec(frame);
        int rateBps = pacingBps;
        for (byte[] packet : packets) {
            if (closed.get() || peerAddress == null) {
                return;
            }
            int sentLen = sendRawTo(packet, target);
            paceBytes(sentLen, rateBps);
        }
    }

    private List<byte[]> sliceAndBuildFec(PendingFrame frame) {
        byte[] raw = frame.bytes;
        int total = Math.max(1, (raw.length + MAX_SLICE_BYTES - 1) / MAX_SLICE_BYTES);
        int sentAtMs = (int) (System.currentTimeMillis() & 0xFFFF_FFFFL);
        List<byte[]> dataSlices = new ArrayList<>(total);
        for (int idx = 0; idx < total; idx++) {
            int start = idx * MAX_SLICE_BYTES;
            int end = Math.min(raw.length, start + MAX_SLICE_BYTES);
            byte[] slice = encodeSlice(frame.epoch, frame.keyFrame, frame.seq, idx, total, sentAtMs, raw, start, end);
            dataSlices.add(slice);
        }
        synchronized (txQueueLock) {
            sliceCache.put(cacheKey(frame.epoch, frame.seq), dataSlices);
        }
        if (total < 2 || total > MAX_FEC_SLICES) {
            return dataSlices;
        }
        List<byte[]> all = new ArrayList<>(dataSlices.size() + 2);
        all.addAll(dataSlices);
        if (total < DUAL_PARITY_MIN) {
            all.add(buildFecPacket(frame, total, raw, PARITY_ALL));
        } else {
            all.add(buildFecPacket(frame, total, raw, PARITY_EVEN));
            all.add(buildFecPacket(frame, total, raw, PARITY_ODD));
        }
        return all;
    }

    private static byte[] encodeSlice(
            int epoch, boolean keyFrame, int frameSeq, int fragIdx, int fragTotal, int sentAtMs,
            byte[] raw, int start, int end
    ) {
        int payloadLen = end - start;
        byte[] out = new byte[SLICE_HEADER_BYTES + payloadLen];
        ByteBuffer buf = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN);
        buf.put(KIND_SLICE);
        buf.putInt(STREAM_ID_VIDEO);
        buf.putInt(epoch);
        buf.put((byte) (keyFrame ? FLAG_KEY : 0));
        buf.putInt(frameSeq);
        buf.putShort((short) fragIdx);
        buf.putShort((short) fragTotal);
        buf.putInt(sentAtMs);
        buf.put(raw, start, payloadLen);
        return out;
    }

    private static byte[] buildFecPacket(PendingFrame frame, int total, byte[] raw, int group) {
        int sliceLen = Math.min(MAX_SLICE_BYTES, raw.length);
        byte[] parity = new byte[sliceLen];
        int lengthXor = 0;
        for (int i = 0; i < total; i++) {
            if (!matchesGroup(i, group)) {
                continue;
            }
            int start = i * MAX_SLICE_BYTES;
            int end = Math.min(raw.length, start + MAX_SLICE_BYTES);
            int len = end - start;
            lengthXor ^= len;
            for (int p = 0; p < len; p++) {
                parity[p] = (byte) (parity[p] ^ raw[start + p]);
            }
        }
        int groupFlag = group == PARITY_EVEN ? FLAG_PARITY_EVEN : (group == PARITY_ODD ? FLAG_PARITY_ODD : 0);
        int flags = (frame.keyFrame ? FLAG_KEY : 0) | groupFlag;
        byte[] out = new byte[FEC_HEADER_BYTES + parity.length];
        ByteBuffer buf = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN);
        buf.put(KIND_FEC);
        buf.putInt(STREAM_ID_VIDEO);
        buf.putInt(frame.epoch);
        buf.put((byte) flags);
        buf.putInt(frame.seq);
        buf.putShort((short) total);
        buf.putShort((short) lengthXor);
        buf.put(parity);
        return out;
    }

    private static boolean matchesGroup(int idx, int group) {
        if (group == PARITY_EVEN) return (idx & 1) == 0;
        if (group == PARITY_ODD) return (idx & 1) != 0;
        return true;
    }

    private int sendRawTo(byte[] plainPayload, SocketAddress target) {
        if (closed.get() || socket.isClosed()) {
            return 0;
        }
        byte[] sealed = auth.seal(plainPayload);
        try {
            socket.send(new DatagramPacket(sealed, sealed.length, target));
        } catch (IOException ignored) {
            // Socket shutdown or transient Wi-Fi drop handled by NACK/fallback
        }
        return sealed.length;
    }

    private void paceBytes(int packetBytes, int rateBps) {
        if (packetBytes <= 0) {
            return;
        }
        long serializeNs = ((long) packetBytes * 8_000_000_000L) / Math.max(MIN_PACING_BPS, rateBps);
        long nowNs = System.nanoTime();
        long baseNs = (nextPaceDueNs <= 0L || nowNs - nextPaceDueNs > MAX_PACER_HORIZON_NS) ? nowNs : nextPaceDueNs;
        nextPaceDueNs = Math.min(nowNs + MAX_PACER_HORIZON_NS, baseNs + serializeNs);
        long waitNs = nextPaceDueNs - nowNs;
        if (waitNs >= NS_PER_MS) {
            long ms = waitNs / NS_PER_MS;
            int ns = (int) (waitNs % NS_PER_MS);
            try {
                Thread.sleep(Math.min(25L, ms), ms >= 25L ? 0 : ns);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static long cacheKey(int epoch, int seq) {
        return ((long) epoch << 32) | (seq & 0xFFFF_FFFFL);
    }
}
