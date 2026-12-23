package com.example.duohome;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSocket;

/**
 * 5.6.0-car: a line to this box's own debugging service, on 127.0.0.1 only, that runs Android's shell commands
 * («تطوير العلبة»). Speaks Android's debug bridge protocol: over TLS on the wireless port, or with the signed question
 * on the port a computer's «adb tcpip 5555» opens. Used from one thread, one command at a time.
 */
final class AdbLink implements Closeable {
    /** The box does not know Sara Home's key: it must be paired (wireless), or allowed on the screen (cable). */
    static final class NotPaired extends IOException {
        NotPaired() {
            super("not paired");
        }
    }

    static final class Result {
        final int code;
        final String out;

        Result(int code, String out) {
            this.code = code;
            this.out = out;
        }

        boolean ok() {
            return code == 0;
        }
    }

    private static final int CNXN = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f, OKAY = 0x59414b4f,
            CLSE = 0x45534c43, WRTE = 0x45545257, STLS = 0x534c5453;
    private static final int VERSION = 0x01000001, MAX_DATA = 256 * 1024;
    /** What one command may answer with: the report's longest section is far shorter. */
    private static final int MAX_OUT = 4 * 1024 * 1024;

    private Socket socket;
    private DataInputStream in;
    private OutputStream out;
    private int lastId;
    final int port;

    // The last message read.
    private int cmd, arg0, arg1;
    private byte[] data;

    /**
     * @param ask on the cable's port: whether Android may ask on the screen to allow Sara Home (it then waits a minute)
     */
    AdbLink(AdbKey key, int port, boolean ask) throws Exception {
        this.port = port;
        socket = new Socket();
        try {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 3000);
            socket.setTcpNoDelay(true);
            socket.setSoTimeout(2500); // another program's port may never answer
            streams();
            send(CNXN, VERSION, MAX_DATA, "host::features=shell_v2,cmd".getBytes(StandardCharsets.UTF_8));
            read();
            socket.setSoTimeout(6000);
            boolean tls = cmd == STLS;
            if (tls) {
                send(STLS, 0x01000000, 0, new byte[0]);
                SSLSocket s = (SSLSocket) key.tls().getSocketFactory().createSocket(socket, "127.0.0.1", port, true);
                socket = s;
                s.startHandshake();
                streams();
                try {
                    read();
                } catch (java.net.SocketTimeoutException e) {
                    throw e;
                } catch (IOException refused) {
                    throw new NotPaired(); // TLS 1.3 tells of an unknown key at the first read after the handshake
                }
            }
            boolean signed = false;
            while (cmd == AUTH && arg0 == 1) {
                if (!signed) {
                    signed = true;
                    send(AUTH, 2, 0, key.sign(data));
                } else {
                    if (!ask) throw new NotPaired();
                    ask = false;
                    send(AUTH, 3, 0, key.publicKey());
                    socket.setSoTimeout(60000);
                }
                read();
            }
            if (cmd != CNXN) throw new IOException("unexpected answer");
        } catch (SSLException e) {
            close();
            throw new NotPaired();
        } catch (Exception e) {
            close();
            throw e;
        }
    }

    private void streams() throws IOException {
        in = new DataInputStream(new java.io.BufferedInputStream(socket.getInputStream(), 64 * 1024));
        out = socket.getOutputStream();
    }

    /** Runs a shell command and waits for it to end; {@code wait} is the longest silence allowed, in milliseconds. */
    Result run(String command, int wait) throws IOException {
        socket.setSoTimeout(wait);
        int id = ++lastId, peer = 0;
        send(OPEN, id, 0, ("shell,v2,raw:" + command + "\0").getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream packets = new ByteArrayOutputStream();
        while (true) {
            read();
            if (arg1 != id) continue; // the end of an earlier command
            if (cmd == OKAY) {
                peer = arg0;
            } else if (cmd == WRTE) {
                if (packets.size() < MAX_OUT) packets.write(data, 0, data.length);
                send(OKAY, id, arg0, new byte[0]);
            } else if (cmd == CLSE) {
                if (peer != 0) send(CLSE, id, arg0, new byte[0]);
                return unpack(packets.toByteArray());
            }
        }
    }

    /** The shell's packets: 1 its output, 2 its errors, 3 its exit code. */
    private static Result unpack(byte[] all) {
        ByteBuffer b = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        int code = -1;
        while (b.remaining() >= 5) {
            int kind = b.get(), n = Math.min(b.getInt(), b.remaining());
            if (n < 0) break;
            byte[] part = new byte[n];
            b.get(part);
            if (kind == 1 || kind == 2) text.write(part, 0, n);
            else if (kind == 3 && n > 0) code = part[0] & 0xFF;
        }
        return new Result(code, new String(text.toByteArray(), StandardCharsets.UTF_8));
    }

    private void send(int command, int a, int b, byte[] body) throws IOException {
        int sum = 0;
        for (byte x : body) sum += x & 0xFF;
        ByteBuffer m = ByteBuffer.allocate(24 + body.length).order(ByteOrder.LITTLE_ENDIAN);
        m.putInt(command).putInt(a).putInt(b).putInt(body.length).putInt(sum).putInt(~command).put(body);
        out.write(m.array());
        out.flush();
    }

    private void read() throws IOException {
        byte[] head = new byte[24];
        in.readFully(head);
        ByteBuffer b = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
        cmd = b.getInt();
        arg0 = b.getInt();
        arg1 = b.getInt();
        int n = b.getInt();
        b.getInt();
        if (b.getInt() != ~cmd || n < 0 || n > 1024 * 1024) throw new IOException("not the debug bridge");
        data = new byte[n];
        in.readFully(data);
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}
