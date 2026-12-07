package com.genymobile.scrcpy.device;

import com.genymobile.scrcpy.control.ControlChannel;
import com.genymobile.scrcpy.util.IO;
import com.genymobile.scrcpy.util.Ln;
import com.genymobile.scrcpy.util.StringUtils;

import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;

import java.io.Closeable;
import java.io.FileDescriptor;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

public final class DesktopConnection implements Closeable {

    private static final int DEVICE_NAME_FIELD_LENGTH = 64;

    private static final String SOCKET_NAME_PREFIX = "scrcpy";
    private static final String DIRECT_ANNOUNCEMENT_PREFIX = "ASHELLYOU_DIRECT=";
    private static final int DIRECT_TOKEN_BYTES = 16;
    private static final int DIRECT_AUTH_TIMEOUT_MS = 2500;
    private static final int DIRECT_ACCEPT_BACKLOG = 8;
    private static final int DIRECT_VIDEO_SEND_BUFFER_BYTES = 256 * 1024;
    private static final int DIRECT_CONTROL_RECV_BUFFER_BYTES = 64 * 1024;
    private static final int IPTOS_LOWDELAY = 0x10;

    private final LocalSocket videoSocket;
    private final LocalSocket audioSocket;
    private final LocalSocket controlSocket;

    private final Socket directVideoSocket;
    private final Socket directAudioSocket;
    private final Socket directControlSocket;

    private final FileDescriptor videoFd;
    private final FileDescriptor audioFd;
    private final OutputStream videoOutputStream;
    private final OutputStream audioOutputStream;
    private final ControlChannel controlChannel;

    private DesktopConnection(LocalSocket videoSocket, LocalSocket audioSocket, LocalSocket controlSocket) throws IOException {
        this.videoSocket = videoSocket;
        this.audioSocket = audioSocket;
        this.controlSocket = controlSocket;
        this.directVideoSocket = null;
        this.directAudioSocket = null;
        this.directControlSocket = null;

        videoFd = videoSocket != null ? videoSocket.getFileDescriptor() : null;
        audioFd = audioSocket != null ? audioSocket.getFileDescriptor() : null;
        videoOutputStream = null;
        audioOutputStream = null;
        controlChannel = controlSocket != null ? new ControlChannel(controlSocket) : null;
    }

    private DesktopConnection(Socket directVideoSocket, Socket directAudioSocket, Socket directControlSocket) throws IOException {
        this.videoSocket = null;
        this.audioSocket = null;
        this.controlSocket = null;
        this.directVideoSocket = directVideoSocket;
        this.directAudioSocket = directAudioSocket;
        this.directControlSocket = directControlSocket;

        videoFd = null;
        audioFd = null;
        videoOutputStream = directVideoSocket != null ? directVideoSocket.getOutputStream() : null;
        audioOutputStream = directAudioSocket != null ? directAudioSocket.getOutputStream() : null;
        controlChannel = directControlSocket != null
                ? new ControlChannel(directControlSocket.getInputStream(), directControlSocket.getOutputStream())
                : null;
    }

    private static LocalSocket connect(String abstractName) throws IOException {
        LocalSocket localSocket = new LocalSocket();
        localSocket.connect(new LocalSocketAddress(abstractName));
        return localSocket;
    }

    private static String getSocketName(int scid) {
        if (scid == -1) {
            // If no SCID is set, use "scrcpy" to simplify using scrcpy-server alone
            return SOCKET_NAME_PREFIX;
        }

        return SOCKET_NAME_PREFIX + String.format("_%08x", scid);
    }

    public static DesktopConnection open(int scid, boolean tunnelForward, boolean video, boolean audio, boolean control, boolean sendDummyByte)
            throws IOException {
        return open(scid, tunnelForward, false, video, audio, control, sendDummyByte);
    }

    public static DesktopConnection open(
            int scid,
            boolean tunnelForward,
            boolean directTcp,
            boolean video,
            boolean audio,
            boolean control,
            boolean sendDummyByte
    ) throws IOException {
        return open(scid, tunnelForward, directTcp, false, video, audio, control, sendDummyByte);
    }

    public static DesktopConnection open(
            int scid,
            boolean tunnelForward,
            boolean directTcp,
            boolean directTcpBindAll,
            boolean video,
            boolean audio,
            boolean control,
            boolean sendDummyByte
    ) throws IOException {
        if (directTcp && tunnelForward) {
            return openDirectTcp(video, audio, control, sendDummyByte, directTcpBindAll);
        }
        String socketName = getSocketName(scid);

        LocalSocket videoSocket = null;
        LocalSocket audioSocket = null;
        LocalSocket controlSocket = null;
        try {
            if (tunnelForward) {
                try (LocalServerSocket localServerSocket = new LocalServerSocket(socketName)) {
                    if (video) {
                        videoSocket = localServerSocket.accept();
                        if (sendDummyByte) {
                            // send one byte so the client may read() to detect a connection error
                            videoSocket.getOutputStream().write(0);
                            sendDummyByte = false;
                        }
                    }
                    if (audio) {
                        audioSocket = localServerSocket.accept();
                        if (sendDummyByte) {
                            // send one byte so the client may read() to detect a connection error
                            audioSocket.getOutputStream().write(0);
                            sendDummyByte = false;
                        }
                    }
                    if (control) {
                        controlSocket = localServerSocket.accept();
                        if (sendDummyByte) {
                            // send one byte so the client may read() to detect a connection error
                            controlSocket.getOutputStream().write(0);
                            sendDummyByte = false;
                        }
                    }
                }
            } else {
                if (video) {
                    videoSocket = connect(socketName);
                }
                if (audio) {
                    audioSocket = connect(socketName);
                }
                if (control) {
                    controlSocket = connect(socketName);
                }
            }
        } catch (IOException | RuntimeException e) {
            closeQuietly(videoSocket);
            closeQuietly(audioSocket);
            closeQuietly(controlSocket);
            throw e;
        }

        return new DesktopConnection(videoSocket, audioSocket, controlSocket);
    }

    private static DesktopConnection openDirectTcp(
            boolean video,
            boolean audio,
            boolean control,
            boolean sendDummyByte,
            boolean bindAll
    ) throws IOException {
        byte[] rawToken = new byte[DIRECT_TOKEN_BYTES];
        new SecureRandom().nextBytes(rawToken);
        String tokenHex = toHex(rawToken);
        byte[] expectedToken = tokenHex.getBytes(StandardCharsets.US_ASCII);

        Socket videoSock = null;
        Socket audioSock = null;
        Socket controlSock = null;
        InetAddress bindAddress = bindAll ? null : InetAddress.getByName("127.0.0.1");
        try (ServerSocket server = new ServerSocket(0, DIRECT_ACCEPT_BACKLOG, bindAddress)) {
            Ln.rawConsoleLine(DIRECT_ANNOUNCEMENT_PREFIX + server.getLocalPort() + ":" + tokenHex);
            if (video) {
                videoSock = acceptAuthenticated(server, expectedToken, true);
                if (sendDummyByte) {
                    videoSock.getOutputStream().write(0);
                    sendDummyByte = false;
                }
            }
            if (audio) {
                audioSock = acceptAuthenticated(server, expectedToken, true);
                if (sendDummyByte) {
                    audioSock.getOutputStream().write(0);
                    sendDummyByte = false;
                }
            }
            if (control) {
                controlSock = acceptAuthenticated(server, expectedToken, false);
                if (sendDummyByte) {
                    controlSock.getOutputStream().write(0);
                }
            }
            return new DesktopConnection(videoSock, audioSock, controlSock);
        } catch (IOException | RuntimeException e) {
            closeQuietly(videoSock);
            closeQuietly(audioSock);
            closeQuietly(controlSock);
            throw e;
        }
    }

    private static Socket acceptAuthenticated(ServerSocket server, byte[] expectedToken, boolean isMedia) throws IOException {
        while (true) {
            Socket sock = server.accept();
            try {
                sock.setTcpNoDelay(true);
                try {
                    sock.setTrafficClass(IPTOS_LOWDELAY);
                } catch (IOException ignored) {
                    // Best-effort QoS hint; unsupported on some interfaces.
                }
                try {
                    if (isMedia) {
                        sock.setSendBufferSize(DIRECT_VIDEO_SEND_BUFFER_BYTES);
                    } else {
                        sock.setReceiveBufferSize(DIRECT_CONTROL_RECV_BUFFER_BYTES);
                    }
                } catch (IOException ignored) {
                    // Buffer sizing hint only.
                }
                sock.setSoTimeout(DIRECT_AUTH_TIMEOUT_MS);
                byte[] candidate = new byte[expectedToken.length];
                InputStream in = sock.getInputStream();
                int offset = 0;
                while (offset < candidate.length) {
                    int n = in.read(candidate, offset, candidate.length - offset);
                    if (n < 0) {
                        throw new IOException("EOF before direct token");
                    }
                    offset += n;
                }
                if (MessageDigest.isEqual(expectedToken, candidate)) {
                    sock.setSoTimeout(0);
                    return sock;
                }
                closeQuietly(sock);
            } catch (IOException e) {
                closeQuietly(sock);
            }
        }
    }

    private static String toHex(byte[] bytes) {
        char[] hex = "0123456789abcdef".toCharArray();
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xff;
            out[i * 2] = hex[v >>> 4];
            out[i * 2 + 1] = hex[v & 0x0f];
        }
        return new String(out);
    }

    private LocalSocket getFirstLocalSocket() {
        if (videoSocket != null) {
            return videoSocket;
        }
        if (audioSocket != null) {
            return audioSocket;
        }
        return controlSocket;
    }

    private OutputStream getFirstDirectOutputStream() {
        if (videoOutputStream != null) {
            return videoOutputStream;
        }
        if (audioOutputStream != null) {
            return audioOutputStream;
        }
        if (directControlSocket != null) {
            try {
                return directControlSocket.getOutputStream();
            } catch (IOException e) {
                return null;
            }
        }
        return null;
    }

    public void shutdown() throws IOException {
        if (videoSocket != null) {
            videoSocket.shutdownInput();
            videoSocket.shutdownOutput();
        }
        if (audioSocket != null) {
            audioSocket.shutdownInput();
            audioSocket.shutdownOutput();
        }
        if (controlSocket != null) {
            controlSocket.shutdownInput();
            controlSocket.shutdownOutput();
        }
        if (directVideoSocket != null) {
            directVideoSocket.shutdownInput();
            directVideoSocket.shutdownOutput();
        }
        if (directAudioSocket != null) {
            directAudioSocket.shutdownInput();
            directAudioSocket.shutdownOutput();
        }
        if (directControlSocket != null) {
            directControlSocket.shutdownInput();
            directControlSocket.shutdownOutput();
        }
    }

    public void close() throws IOException {
        closeQuietly(videoSocket);
        closeQuietly(audioSocket);
        closeQuietly(controlSocket);
        closeQuietly(directVideoSocket);
        closeQuietly(directAudioSocket);
        closeQuietly(directControlSocket);
    }

    private static void closeQuietly(Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
    }

    public void sendDeviceMeta(String deviceName) throws IOException {
        byte[] buffer = new byte[DEVICE_NAME_FIELD_LENGTH];

        byte[] deviceNameBytes = deviceName.getBytes(StandardCharsets.UTF_8);
        int len = StringUtils.getUtf8TruncationIndex(deviceNameBytes, DEVICE_NAME_FIELD_LENGTH - 1);
        System.arraycopy(deviceNameBytes, 0, buffer, 0, len);
        // byte[] are always 0-initialized in java, no need to set '\0' explicitly

        OutputStream directOut = getFirstDirectOutputStream();
        if (directOut != null) {
            directOut.write(buffer, 0, buffer.length);
            directOut.flush();
            return;
        }
        FileDescriptor fd = getFirstLocalSocket().getFileDescriptor();
        IO.writeFully(fd, buffer, 0, buffer.length);
    }

    public FileDescriptor getVideoFd() {
        return videoFd;
    }

    public FileDescriptor getAudioFd() {
        return audioFd;
    }

    public OutputStream getVideoOutputStream() {
        return videoOutputStream;
    }

    public OutputStream getAudioOutputStream() {
        return audioOutputStream;
    }

    public ControlChannel getControlChannel() {
        return controlChannel;
    }
}
