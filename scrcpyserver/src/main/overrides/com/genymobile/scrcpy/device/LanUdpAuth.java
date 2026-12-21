package com.genymobile.scrcpy.device;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Authenticated & anti-replay LAN UDP framing (`[seq:8B][hmac8:8B][payload]`) matching client `LanUdpCipher`.
 */
final class LanUdpAuth {

    private static final int SEQ_BYTES = 8;
    private static final int TAG_BYTES = 8;
    static final int HEADER_BYTES = SEQ_BYTES + TAG_BYTES;
    private static final int WINDOW_BITS = 64;

    private final AtomicLong txSeq = new AtomicLong(0L);
    private final Object txLock = new Object();
    private final Object rxLock = new Object();
    private final Mac txMac;
    private final Mac rxMac;

    private long maxRxSeq = 0L;
    private long rxBitmap = 0L;

    LanUdpAuth(String tokenHex) {
        try {
            byte[] keyBytes = MessageDigest.getInstance("SHA-256")
                    .digest(tokenHex.getBytes(StandardCharsets.US_ASCII));
            SecretKeySpec spec = new SecretKeySpec(keyBytes, "HmacSHA256");
            txMac = Mac.getInstance("HmacSHA256");
            txMac.init(spec);
            rxMac = Mac.getInstance("HmacSHA256");
            rxMac.init(spec);
        } catch (GeneralSecurityException e) {
            throw new AssertionError("HMAC-SHA256 unavailable", e);
        }
    }

    byte[] seal(byte[] payload) {
        long seq = txSeq.incrementAndGet();
        byte[] out = new byte[HEADER_BYTES + payload.length];
        ByteBuffer buf = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN);
        buf.putLong(seq);

        byte[] fullTag;
        synchronized (txLock) {
            txMac.reset();
            txMac.update(out, 0, SEQ_BYTES);
            txMac.update(payload, 0, payload.length);
            fullTag = txMac.doFinal();
        }
        System.arraycopy(fullTag, 0, out, SEQ_BYTES, TAG_BYTES);
        System.arraycopy(payload, 0, out, HEADER_BYTES, payload.length);
        return out;
    }

    byte[] open(byte[] datagram, int length) {
        if (length < HEADER_BYTES || length > datagram.length) {
            return null;
        }
        long seq = ByteBuffer.wrap(datagram, 0, SEQ_BYTES).order(ByteOrder.BIG_ENDIAN).getLong();
        if (seq <= 0L) {
            return null;
        }
        byte[] recvTag = new byte[TAG_BYTES];
        System.arraycopy(datagram, SEQ_BYTES, recvTag, 0, TAG_BYTES);

        byte[] fullExpected;
        synchronized (rxLock) {
            if (!canAcceptLocked(seq)) {
                return null;
            }
            rxMac.reset();
            rxMac.update(datagram, 0, SEQ_BYTES);
            rxMac.update(datagram, HEADER_BYTES, length - HEADER_BYTES);
            fullExpected = rxMac.doFinal();
        }
        byte[] expectedTag = new byte[TAG_BYTES];
        System.arraycopy(fullExpected, 0, expectedTag, 0, TAG_BYTES);
        if (!MessageDigest.isEqual(recvTag, expectedTag)) {
            return null;
        }
        synchronized (rxLock) {
            if (!markAcceptedLocked(seq)) {
                return null;
            }
        }
        byte[] payload = new byte[length - HEADER_BYTES];
        System.arraycopy(datagram, HEADER_BYTES, payload, 0, payload.length);
        return payload;
    }

    private boolean canAcceptLocked(long seq) {
        if (seq <= 0L) {
            return false;
        }
        if (seq > maxRxSeq) {
            return true;
        }
        long diff = maxRxSeq - seq;
        return diff < WINDOW_BITS && (rxBitmap & (1L << (int) diff)) == 0L;
    }

    private boolean markAcceptedLocked(long seq) {
        if (!canAcceptLocked(seq)) {
            return false;
        }
        if (seq > maxRxSeq) {
            long shift = seq - maxRxSeq;
            rxBitmap = shift >= WINDOW_BITS ? 1L : ((rxBitmap << (int) shift) | 1L);
            maxRxSeq = seq;
        } else {
            int diff = (int) (maxRxSeq - seq);
            rxBitmap |= (1L << diff);
        }
        return true;
    }
}
