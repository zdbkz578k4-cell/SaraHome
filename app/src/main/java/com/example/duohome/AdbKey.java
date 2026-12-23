package com.example.duohome;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.math.BigInteger;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedKeyManager;
import javax.net.ssl.X509TrustManager;

/**
 * 5.6.0-car: Sara Home's own key for the box's debugging service («تطوير العلبة»): made on the box the first time,
 * kept in the app's private files (never in a backup), and deleted when the link is cancelled.
 */
final class AdbKey {
    private static final String NAME = "SaraHome@box";

    private final PrivateKey key;
    private final X509Certificate cert;

    private AdbKey(PrivateKey key, X509Certificate cert) {
        this.key = key;
        this.cert = cert;
    }

    /** The key kept in {@code file}, made now when there is none. */
    static AdbKey load(File file) throws Exception {
        if (file.length() > 0) {
            try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
                byte[] k = new byte[in.readInt()];
                in.readFully(k);
                byte[] c = new byte[in.readInt()];
                in.readFully(c);
                return new AdbKey(KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(k)), certificate(c));
            } catch (Exception broken) {
                // a file cut short: a new key (the box is linked again)
            }
        }
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        KeyPair pair = g.generateKeyPair();
        byte[] c = selfSigned(pair);
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(file))) {
            byte[] k = pair.getPrivate().getEncoded();
            out.writeInt(k.length);
            out.write(k);
            out.writeInt(c.length);
            out.write(c);
        }
        return new AdbKey(pair.getPrivate(), certificate(c));
    }

    private static X509Certificate certificate(byte[] der) throws Exception {
        return (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(der));
    }

    /** The public key as Android's debugging service keeps it: its own layout, in Base64, then the name. */
    byte[] publicKey() {
        RSAPublicKey pub = (RSAPublicKey) cert.getPublicKey();
        BigInteger n = pub.getModulus(), word = BigInteger.ONE.shiftLeft(32);
        ByteBuffer b = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(64);
        b.putInt(word.subtract(n.mod(word).modInverse(word)).intValue());
        b.put(little(n));
        b.put(little(BigInteger.ONE.shiftLeft(4096).mod(n)));
        b.putInt(pub.getPublicExponent().intValue());
        return (Base64.getEncoder().encodeToString(b.array()) + " " + NAME + "\0").getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] little(BigInteger v) {
        byte[] out = new byte[256];
        for (int i = 0; i < 256; i++) out[i] = v.shiftRight(8 * i).byteValue();
        return out;
    }

    /** The answer to the service's 20-byte question (the link over the cable's port, without TLS). */
    byte[] sign(byte[] token) throws Exception {
        byte[] prefix = {0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};
        Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        c.init(Cipher.ENCRYPT_MODE, key);
        c.update(prefix);
        return c.doFinal(token);
    }

    /**
     * TLS 1.3 showing this key's certificate. Conscrypt comes with the app: pairing needs a value from inside the
     * TLS session that Android 13 keeps to itself.
     * The other side's certificate is not checked, as in Google's own adb: it is always this same box (127.0.0.1), it
     * signs its own certificate, and pairing proves it by the six digits.
     */
    SSLContext tls() throws Exception {
        SSLContext c = SSLContext.getInstance("TLSv1.3", org.conscrypt.Conscrypt.newProvider());
        c.init(new KeyManager[]{new Mine()}, new TrustManager[]{new Any()}, null);
        return c;
    }

    private final class Mine extends X509ExtendedKeyManager {
        @Override public String chooseClientAlias(String[] types, Principal[] issuers, Socket s) { return "box"; }
        @Override public String chooseEngineClientAlias(String[] types, Principal[] issuers, SSLEngine e) { return "box"; }
        @Override public String chooseServerAlias(String type, Principal[] issuers, Socket s) { return null; }
        @Override public String[] getClientAliases(String type, Principal[] issuers) { return new String[]{"box"}; }
        @Override public String[] getServerAliases(String type, Principal[] issuers) { return null; }
        @Override public X509Certificate[] getCertificateChain(String alias) { return new X509Certificate[]{cert}; }
        @Override public PrivateKey getPrivateKey(String alias) { return key; }
    }

    private static final class Any implements X509TrustManager {
        @Override public void checkClientTrusted(X509Certificate[] chain, String type) { }
        @Override public void checkServerTrusted(X509Certificate[] chain, String type) { }
        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
    }

    // ---------------------------------------------------------------- the certificate (Android has no API to write one)

    private static byte[] selfSigned(KeyPair pair) throws Exception {
        byte[] algorithm = der(0x30, der(0x06, new byte[]{0x2a, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xf7, 0x0d, 0x01, 0x01, 0x0b}),
                der(0x05));
        byte[] name = der(0x30, der(0x31, der(0x30, der(0x06, new byte[]{0x55, 0x04, 0x03}),
                der(0x0c, "SaraHome".getBytes(StandardCharsets.US_ASCII)))));
        byte[] valid = der(0x30, der(0x17, "200101000000Z".getBytes(StandardCharsets.US_ASCII)),
                der(0x17, "491231235959Z".getBytes(StandardCharsets.US_ASCII)));
        byte[] body = der(0x30, der(0xa0, der(0x02, new byte[]{2})), der(0x02, new byte[]{1}), algorithm, name, valid, name,
                pair.getPublic().getEncoded());
        Signature s = Signature.getInstance("SHA256withRSA");
        s.initSign(pair.getPrivate());
        s.update(body);
        return der(0x30, body, algorithm, der(0x03, new byte[]{0}, s.sign()));
    }

    /** One DER element: its tag, its length and its parts. */
    private static byte[] der(int tag, byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) n += p.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        if (n < 128) {
            out.write(n);
        } else if (n < 256) {
            out.write(0x81);
            out.write(n);
        } else {
            out.write(0x82);
            out.write(n >> 8);
            out.write(n);
        }
        for (byte[] p : parts) out.write(p, 0, p.length);
        return out.toByteArray();
    }
}
