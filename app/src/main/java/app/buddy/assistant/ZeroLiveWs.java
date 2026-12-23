package app.buddy.assistant;

import android.util.Base64;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Lightweight, zero-dependency RFC 6455 TLS WebSocket client for Gemini Live API.
 */
final class ZeroLiveWs {
    interface Listener {
        void onOpen();
        void onMessage(String text);
        void onClosed(int code, String reason);
        void onError(Throwable t);
    }

    private final URI uri;
    private final Listener listener;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final Object sendLock = new Object();
    private final SecureRandom rng = new SecureRandom();
    private SSLSocket socket;
    private OutputStream out;
    private Thread reader;

    ZeroLiveWs(String url, Listener listener) {
        this.uri = URI.create(url);
        this.listener = listener;
    }

    void connect() {
        Thread t = new Thread(() -> {
            try {
                String host = uri.getHost();
                int port = uri.getPort();
                boolean tls = "wss".equalsIgnoreCase(uri.getScheme());
                if (port <= 0) port = tls ? 443 : 80;
                String path = uri.getRawPath();
                if (path == null || path.isEmpty()) path = "/";
                if (uri.getRawQuery() != null && !uri.getRawQuery().isEmpty()) {
                    path = path + "?" + uri.getRawQuery();
                }

                socket = (SSLSocket) SSLSocketFactory.getDefault().createSocket(host, port);
                socket.setTcpNoDelay(true);
                socket.setSoTimeout(0);
                socket.startHandshake();

                out = socket.getOutputStream();
                InputStream in = new BufferedInputStream(socket.getInputStream(), 16384);

                byte[] keyBytes = new byte[16];
                rng.nextBytes(keyBytes);
                String wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP);

                String req = "GET " + path + " HTTP/1.1\r\n"
                        + "Host: " + host + "\r\n"
                        + "Upgrade: websocket\r\n"
                        + "Connection: Upgrade\r\n"
                        + "Sec-WebSocket-Key: " + wsKey + "\r\n"
                        + "Sec-WebSocket-Version: 13\r\n"
                        + "User-Agent: Zero-Android/1.0\r\n\r\n";
                out.write(req.getBytes(StandardCharsets.US_ASCII));
                out.flush();

                String statusLine = readLine(in);
                if (statusLine == null || !statusLine.contains("101")) {
                    throw new IOException("WebSocket handshake failed: " + statusLine);
                }
                while (true) {
                    String h = readLine(in);
                    if (h == null || h.isEmpty()) break;
                }

                if (!closed.get()) listener.onOpen();
                readLoop(in);
            } catch (Throwable e) {
                if (!closed.get()) {
                    closed.set(true);
                    listener.onError(e);
                }
                closeSocket();
            }
        }, "zero-live-ws");
        reader = t;
        t.start();
    }

    boolean isOpen() {
        return !closed.get() && socket != null && socket.isConnected() && !socket.isClosed();
    }

    void sendText(String text) {
        if (closed.get() || text == null) return;
        byte[] payload = text.getBytes(StandardCharsets.UTF_8);
        sendFrame(0x1, payload);
    }

    void close(int code, String reason) {
        if (!closed.compareAndSet(false, true)) return;
        try {
            byte[] r = reason == null ? new byte[0] : reason.getBytes(StandardCharsets.UTF_8);
            byte[] payload = new byte[2 + r.length];
            payload[0] = (byte) ((code >> 8) & 0xFF);
            payload[1] = (byte) (code & 0xFF);
            System.arraycopy(r, 0, payload, 2, r.length);
            sendFrameRaw(0x8, payload);
        } catch (Throwable ignored) {
        }
        closeSocket();
        listener.onClosed(code, reason == null ? "" : reason);
    }

    private void closeSocket() {
        try {
            if (socket != null) socket.close();
        } catch (Throwable ignored) {
        }
    }

    private void sendFrame(int opcode, byte[] payload) {
        if (closed.get()) return;
        try {
            sendFrameRaw(opcode, payload);
        } catch (java.io.InterruptedIOException e) {
            // Do not kill the entire Live session on a thread interrupt while writing a frame
            android.util.Log.w("ZeroLiveWs", "Frame send interrupted; keeping socket open", e);
        } catch (Throwable e) {
            if (!closed.get()) {
                closed.set(true);
                listener.onError(e);
            }
            closeSocket();
        }
    }

    private void sendFrameRaw(int opcode, byte[] payload) throws IOException {
        synchronized (sendLock) {
            if (out == null) throw new IOException("Socket not ready");
            int len = payload.length;
            ByteArrayOutputStream buf = new ByteArrayOutputStream(len + 14);
            buf.write(0x80 | (opcode & 0x0F));
            if (len < 126) {
                buf.write(0x80 | len);
            } else if (len < 65536) {
                buf.write(0x80 | 126);
                buf.write((len >> 8) & 0xFF);
                buf.write(len & 0xFF);
            } else {
                buf.write(0x80 | 127);
                long l = len;
                for (int i = 7; i >= 0; i--) buf.write((int) ((l >> (8 * i)) & 0xFF));
            }
            byte[] mask = new byte[4];
            rng.nextBytes(mask);
            buf.write(mask);
            for (int i = 0; i < len; i++) {
                buf.write(payload[i] ^ mask[i & 3]);
            }
            out.write(buf.toByteArray());
            out.flush();
        }
    }

    private void readLoop(InputStream in) throws IOException {
        ByteArrayOutputStream frag = new ByteArrayOutputStream();
        int fragOp = 0;
        while (!closed.get()) {
            int b1 = in.read();
            if (b1 < 0) break;
            int b2 = in.read();
            if (b2 < 0) break;

            boolean fin = (b1 & 0x80) != 0;
            int opcode = b1 & 0x0F;
            boolean masked = (b2 & 0x80) != 0;
            long len = b2 & 0x7F;
            if (len == 126) {
                len = ((long) readByte(in) << 8) | readByte(in);
            } else if (len == 127) {
                len = 0;
                for (int i = 0; i < 8; i++) len = (len << 8) | readByte(in);
            }
            byte[] mask = null;
            if (masked) {
                mask = new byte[4];
                readFully(in, mask);
            }
            byte[] payload = new byte[(int) len];
            readFully(in, payload);
            if (masked) {
                for (int i = 0; i < payload.length; i++) payload[i] ^= mask[i & 3];
            }

            if (opcode == 0x8) { // Close
                int code = 1000;
                String reason = "";
                if (payload.length >= 2) {
                    code = ((payload[0] & 0xFF) << 8) | (payload[1] & 0xFF);
                    if (payload.length > 2) {
                        reason = new String(payload, 2, payload.length - 2, StandardCharsets.UTF_8);
                    }
                }
                if (closed.compareAndSet(false, true)) {
                    closeSocket();
                    listener.onClosed(code, reason);
                }
                return;
            } else if (opcode == 0x9) { // Ping -> Pong
                sendFrame(0xA, payload);
            } else if (opcode == 0xA) { // Pong
                // ignore
            } else if (opcode == 0x0) { // Continuation
                frag.write(payload);
                if (fin) {
                    if (fragOp == 0x1 || fragOp == 0x2) {
                        listener.onMessage(new String(frag.toByteArray(), StandardCharsets.UTF_8));
                    }
                    frag.reset();
                    fragOp = 0;
                }
            } else if (opcode == 0x1 || opcode == 0x2) {
                if (fin) {
                    listener.onMessage(new String(payload, StandardCharsets.UTF_8));
                } else {
                    fragOp = opcode;
                    frag.reset();
                    frag.write(payload);
                }
            }
        }
        if (closed.compareAndSet(false, true)) {
            closeSocket();
            listener.onClosed(1000, "EOF");
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        while (true) {
            int c = in.read();
            if (c < 0) return bos.size() == 0 ? null : bos.toString("US-ASCII");
            if (c == '\r') continue;
            if (c == '\n') return bos.toString("US-ASCII");
            bos.write(c);
        }
    }

    private static int readByte(InputStream in) throws IOException {
        int b = in.read();
        if (b < 0) throw new IOException("Unexpected EOF");
        return b;
    }

    private static void readFully(InputStream in, byte[] dst) throws IOException {
        int off = 0;
        while (off < dst.length) {
            int n = in.read(dst, off, dst.length - off);
            if (n < 0) throw new IOException("Unexpected EOF");
            off += n;
        }
    }
}
