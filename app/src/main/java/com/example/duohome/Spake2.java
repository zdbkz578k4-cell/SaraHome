package com.example.duohome;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * 5.6.0-car: the client's half of SPAKE2 over Ed25519, as Android's own pairing service speaks it (BoringSSL's
 * spake2.c): the six digits typed on the screen become a shared key without ever being sent. Used once, when the box
 * is linked («تطوير العلبة»), so plain BigInteger arithmetic is fast enough.
 */
final class Spake2 {
    private static final BigInteger P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19));
    /** The order of the base point. */
    private static final BigInteger L = BigInteger.ONE.shiftLeft(252)
            .add(new BigInteger("27742317777372353535851937790883648493"));
    private static final BigInteger D = BigInteger.valueOf(-121665).multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P);
    private static final BigInteger SQRT_M1 = BigInteger.valueOf(2).modPow(P.subtract(BigInteger.ONE).shiftRight(2), P);
    private static final Point BASE = Point.read(hex("5866666666666666666666666666666666666666666666666666666666666666"));
    /** The two fixed points of the protocol, made from the seeds «edwards25519 point generation seed (M)» and «(N)». */
    private static final Point M = Point.read(hex("5ada7e4bf6ddd9adb6626d32131c6b5c51a1e347a3478f53cfcf441b88eed12e"));
    private static final Point N = Point.read(hex("10e3df0ae37d8e7a99b5fe74b44672103dbddcbd06af680d71329a11693bc778"));

    private final byte[] myName, theirName, passwordHash, message;
    private final BigInteger secret, passwordScalar;

    Spake2(byte[] myName, byte[] theirName, byte[] password) throws Exception {
        this.myName = myName;
        this.theirName = theirName;
        byte[] random = new byte[64];
        new SecureRandom().nextBytes(random);
        secret = little(random).mod(L).shiftLeft(3);
        passwordHash = MessageDigest.getInstance("SHA-512").digest(password);
        // BoringSSL makes the scalar a multiple of eight by adding the group's order to it.
        BigInteger w = little(passwordHash).mod(L);
        for (int bit = 0; bit < 3; bit++) if (w.testBit(bit)) w = w.add(L.shiftLeft(bit));
        passwordScalar = w;
        message = BASE.times(secret).plus(M.times(w)).write();
    }

    /** What the other side needs to see: 32 bytes. */
    byte[] message() {
        return message;
    }

    /** The shared key (64 bytes), from the other side's message. A wrong code gives another key, not an error. */
    byte[] key(byte[] theirs) throws Exception {
        Point q = Point.read(theirs);
        if (q == null) throw new java.io.IOException("bad point");
        byte[] shared = q.plus(N.times(passwordScalar).negate()).times(secret).write();
        MessageDigest h = MessageDigest.getInstance("SHA-512");
        for (byte[] part : new byte[][]{myName, theirName, message, theirs, shared, passwordHash}) {
            h.update(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(part.length).array());
            h.update(part);
        }
        return h.digest();
    }

    private static BigInteger little(byte[] b) {
        byte[] r = new byte[b.length];
        for (int i = 0; i < b.length; i++) r[i] = b[b.length - 1 - i];
        return new BigInteger(1, r);
    }

    private static byte[] hex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return b;
    }

    /** A point of the curve −x² + y² = 1 + d·x²·y², in extended coordinates. */
    private static final class Point {
        final BigInteger x, y, z, t;

        Point(BigInteger x, BigInteger y, BigInteger z, BigInteger t) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.t = t;
        }

        Point plus(Point o) {
            BigInteger a = y.subtract(x).multiply(o.y.subtract(o.x)).mod(P);
            BigInteger b = y.add(x).multiply(o.y.add(o.x)).mod(P);
            BigInteger c = t.multiply(o.t).mod(P).multiply(D.shiftLeft(1)).mod(P);
            BigInteger d = z.multiply(o.z).shiftLeft(1).mod(P);
            BigInteger e = b.subtract(a), f = d.subtract(c), g = d.add(c), h = b.add(a);
            return new Point(e.multiply(f).mod(P), g.multiply(h).mod(P), f.multiply(g).mod(P), e.multiply(h).mod(P));
        }

        Point negate() {
            return new Point(P.subtract(x), y, z, P.subtract(t));
        }

        Point times(BigInteger k) {
            Point r = new Point(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO);
            for (int i = k.bitLength() - 1; i >= 0; i--) {
                r = r.plus(r);
                if (k.testBit(i)) r = r.plus(this);
            }
            return r;
        }

        byte[] write() {
            BigInteger zi = z.modInverse(P), ax = x.multiply(zi).mod(P), ay = y.multiply(zi).mod(P);
            if (ax.testBit(0)) ay = ay.setBit(255);
            byte[] out = new byte[32];
            for (int i = 0; i < 32; i++) out[i] = ay.shiftRight(8 * i).byteValue();
            return out;
        }

        /** The point written in 32 bytes, or null when they are not a point of the curve. */
        static Point read(byte[] b) {
            if (b.length != 32) return null;
            BigInteger v = little(b);
            boolean odd = v.testBit(255);
            BigInteger y = v.clearBit(255), yy = y.multiply(y).mod(P);
            BigInteger u = yy.subtract(BigInteger.ONE), w = D.multiply(yy).add(BigInteger.ONE);
            BigInteger xx = u.multiply(w.modInverse(P)).mod(P);
            BigInteger x = xx.modPow(P.add(BigInteger.valueOf(3)).shiftRight(3), P);
            if (!x.multiply(x).mod(P).equals(xx)) x = x.multiply(SQRT_M1).mod(P);
            if (!x.multiply(x).mod(P).equals(xx)) return null;
            if (x.testBit(0) != odd) x = P.subtract(x);
            return new Point(x, y, BigInteger.ONE, x.multiply(y).mod(P));
        }
    }
}
