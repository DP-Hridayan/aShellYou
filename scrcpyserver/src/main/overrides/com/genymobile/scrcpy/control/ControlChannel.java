package com.genymobile.scrcpy.control;

import android.net.LocalSocket;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

public final class ControlChannel {

    private final ControlMessageReader reader;
    private final DeviceMessageWriter writer;
    private final BlockingQueue<Object> multiplexedInbox;

    public ControlChannel(LocalSocket controlSocket) throws IOException {
        this(controlSocket.getInputStream(), controlSocket.getOutputStream(), false);
    }

    public ControlChannel(InputStream inputStream, OutputStream outputStream) {
        this(inputStream, outputStream, false);
    }

    public ControlChannel(InputStream inputStream, OutputStream outputStream, boolean enableAsyncInbox) {
        reader = new ControlMessageReader(inputStream);
        writer = new DeviceMessageWriter(outputStream);
        if (enableAsyncInbox) {
            multiplexedInbox = new LinkedBlockingQueue<>();
            Thread tcpReader = new Thread(this::pumpTcpMessages, "ctrl-tcp-rx");
            tcpReader.setDaemon(true);
            tcpReader.start();
        } else {
            multiplexedInbox = null;
        }
    }

    /** Enqueues a decoded control message or internal rate/sync command from LAN UDP bridge. */
    public void enqueueControlMessage(ControlMessage msg) {
        if (multiplexedInbox != null && msg != null) {
            multiplexedInbox.offer(msg);
        }
    }

    private void pumpTcpMessages() {
        try {
            while (true) {
                multiplexedInbox.offer(reader.read());
            }
        } catch (IOException e) {
            multiplexedInbox.offer(e);
        }
    }

    public ControlMessage recv() throws IOException {
        if (multiplexedInbox == null) {
            return reader.read();
        }
        try {
            Object item = multiplexedInbox.take();
            if (item instanceof IOException) {
                throw (IOException) item;
            }
            return (ControlMessage) item;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Control channel interrupted", e);
        }
    }

    public void send(DeviceMessage msg) throws IOException {
        writer.write(msg);
    }
}
