package com.example.duohome;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.SSLSocket;

/**
 * 5.6.0-car: «إقران الجهاز باستخدام رمز إقران»: gives the box's wireless debugging Sara Home's key, proved by the six
 * digits Android shows. Written from Android's own code (packages/modules/adb/pairing_connection, pairing_auth).
 */
final class AdbPairing {
    /** The digits were not the ones on the screen. */
    static final class WrongCode extends IOException {
        WrongCode() {
            super("wrong pairing code");
        }
    }

    private static final int SPAKE2_MSG = 0, PEER_INFO = 1;
    private static final int PEER_SIZE = 8192;

    private AdbPairing() {
    }

    static void pair(AdbKey key, int port, String code) throws Exception {
        Socket raw = new Socket();
        try {
            raw.connect(new InetSocketAddress("127.0.0.1", port), 3000);
            raw.setSoTimeout(10000);
            raw.setTcpNoDelay(true);
            SSLSocket tls = (SSLSocket) key.tls().getSocketFactory().createSocket(raw, "127.0.0.1", port, true);
            tls.startHandshake();
            DataInputStream in = new DataInputStream(tls.getInputStream());
            DataOutputStream out = new DataOutputStream(tls.getOutputStream());

            // The code is tied to this very TLS session, so no one in between can pass it on.
            byte[] session = org.conscrypt.Conscrypt.exportKeyingMaterial(tls, "adb-label\0", null, 64);
            byte[] digits = code.getBytes(StandardCharsets.UTF_8);
            byte[] password = Arrays.copyOf(digits, digits.length + session.length);
            System.arraycopy(session, 0, password, digits.length, session.length);

            Spake2 spake = new Spake2("adb pair client\0".getBytes(StandardCharsets.UTF_8),
                    "adb pair server\0".getBytes(StandardCharsets.UTF_8), password);
            send(out, SPAKE2_MSG, spake.message());
            byte[] aes = hkdf(spake.key(receive(in, SPAKE2_MSG)));

            byte[] me = new byte[PEER_SIZE]; // the first byte 0: a public key follows
            byte[] pub = key.publicKey();
            System.arraycopy(pub, 0, me, 1, pub.length);
            send(out, PEER_INFO, gcm(Cipher.ENCRYPT_MODE, aes, me));
            byte[] theirs;
            try {
                theirs = receive(in, PEER_INFO);
            } catch (java.net.SocketTimeoutException e) {
                throw e;
            } catch (IOException closed) {
                throw new WrongCode(); // the box could not read ours with its key and hung up
            }
            try {
                gcm(Cipher.DECRYPT_MODE, aes, theirs);
            } catch (javax.crypto.AEADBadTagException e) {
                throw new WrongCode();
            }
        } finally {
            raw.close();
        }
    }

    private static void send(DataOutputStream out, int type, byte[] data) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(6 + data.length);
        b.put((byte) 1).put((byte) type).putInt(data.length).put(data);
        out.write(b.array());
        out.flush();
    }

    private static byte[] receive(DataInputStream in, int type) throws IOException {
        int version = in.readByte(), got = in.readByte(), size = in.readInt();
        if (version != 1 || got != type || size <= 0 || size > 2 * PEER_SIZE) throw new IOException("bad pairing message");
        byte[] b = new byte[size];
        in.readFully(b);
        return b;
    }

    private static byte[] hkdf(byte[] secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(new byte[32], "HmacSHA256"));
        byte[] prk = mac.doFinal(secret);
        mac.init(new SecretKeySpec(prk, "HmacSHA256"));
        mac.update("adb pairing_auth aes-128-gcm key".getBytes(StandardCharsets.UTF_8));
        mac.update((byte) 1);
        return Arrays.copyOf(mac.doFinal(), 16);
    }

    /** Each side sends one message, so both nonces are the counter's first value, 0. */
    private static byte[] gcm(int mode, byte[] key, byte[] data) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128,
                ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putLong(0).array()));
        return c.doFinal(data);
    }
}
