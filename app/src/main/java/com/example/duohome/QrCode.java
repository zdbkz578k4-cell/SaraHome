package com.example.duohome;

/**
 * 4.8.6-car: a small QR encoder for «أين سيارتي؟» (a maps link the phone scans before the driver walks away).
 * Byte mode, error correction level M, versions 1 to 10 (up to 213 bytes: a link is about 50). Pure Java, no library.
 *
 * Follows the QR Code standard (ISO/IEC 18004) in the manner of Project Nayuki's reference encoder (MIT licence):
 * function patterns, Reed-Solomon over GF(256) with 0x11D, block interleaving, the eight masks and the penalty rules.
 */
final class QrCode {
    /** Error correction codewords per block and number of blocks, level M, versions 1..10 (index 0 unused). */
    private static final int[] ECC_PER_BLOCK = {-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26};
    private static final int[] BLOCKS = {-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5};
    private static final int FORMAT_M = 0; // level M's two format bits

    final int version;
    final int size;
    /** modules[y][x]: true is dark. */
    final boolean[][] modules;
    private final boolean[][] function;

    private QrCode(int version) {
        this.version = version;
        this.size = version * 4 + 17;
        modules = new boolean[size][size];
        function = new boolean[size][size];
    }

    /** The smallest code (version 1..10, level M) that holds {@code data}; null when it is too long. */
    static QrCode encode(byte[] data) {
        for (int v = 1; v <= 10; v++) {
            int capacityBits = dataCodewords(v) * 8;
            int needed = 4 + (v <= 9 ? 8 : 16) + data.length * 8;
            if (needed <= capacityBits) return build(v, data);
        }
        return null;
    }

    static QrCode encode(String text) {
        return encode(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static QrCode build(int v, byte[] data) {
        // The bit stream: byte mode, the count, the bytes, the terminator, then the pad bytes.
        int capacity = dataCodewords(v);
        BitBuffer bb = new BitBuffer();
        bb.append(0x4, 4);
        bb.append(data.length, v <= 9 ? 8 : 16);
        for (byte b : data) bb.append(b & 0xFF, 8);
        bb.append(0, Math.min(4, capacity * 8 - bb.length));
        bb.append(0, (8 - bb.length % 8) % 8);
        for (int pad = 0xEC; bb.length < capacity * 8; pad ^= 0xEC ^ 0x11) bb.append(pad, 8);
        byte[] codewords = new byte[capacity];
        for (int i = 0; i < bb.length; i++) {
            if (bb.get(i)) codewords[i >>> 3] |= (byte) (1 << (7 - (i & 7)));
        }

        QrCode q = new QrCode(v);
        q.drawFunctionPatterns();
        q.drawCodewords(q.addEccAndInterleave(codewords));
        // The mask with the lowest penalty.
        int best = 0;
        long bestPenalty = Long.MAX_VALUE;
        for (int m = 0; m < 8; m++) {
            q.applyMask(m);
            q.drawFormatBits(m);
            long p = q.penalty();
            if (p < bestPenalty) {
                best = m;
                bestPenalty = p;
            }
            q.applyMask(m); // undo (XOR)
        }
        q.applyMask(best);
        q.drawFormatBits(best);
        return q;
    }

    // ---------------------------------------------------------------- sizes

    private static int rawDataModules(int ver) {
        int result = (16 * ver + 128) * ver + 64;
        if (ver >= 2) {
            int numAlign = ver / 7 + 2;
            result -= (25 * numAlign - 10) * numAlign - 55;
            if (ver >= 7) result -= 36;
        }
        return result;
    }

    static int dataCodewords(int ver) {
        return rawDataModules(ver) / 8 - ECC_PER_BLOCK[ver] * BLOCKS[ver];
    }

    // ---------------------------------------------------------------- function patterns

    private void set(int x, int y, boolean dark) {
        modules[y][x] = dark;
        function[y][x] = true;
    }

    private void drawFunctionPatterns() {
        for (int i = 0; i < size; i++) {
            set(6, i, i % 2 == 0);
            set(i, 6, i % 2 == 0);
        }
        drawFinder(3, 3);
        drawFinder(size - 4, 3);
        drawFinder(3, size - 4);
        int[] pos = alignmentPositions();
        int n = pos.length;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if ((i == 0 && j == 0) || (i == 0 && j == n - 1) || (i == n - 1 && j == 0)) continue;
                drawAlignment(pos[i], pos[j]);
            }
        }
        drawFormatBits(0); // reserved now, written for real after the mask is chosen
        drawVersion();
    }

    private void drawFinder(int x, int y) {
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                int dist = Math.max(Math.abs(dx), Math.abs(dy));
                int xx = x + dx;
                int yy = y + dy;
                if (xx >= 0 && xx < size && yy >= 0 && yy < size) set(xx, yy, dist != 2 && dist != 4);
            }
        }
    }

    private void drawAlignment(int x, int y) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                set(x + dx, y + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
            }
        }
    }

    private int[] alignmentPositions() {
        if (version == 1) return new int[0];
        int numAlign = version / 7 + 2;
        int step = (version * 8 + numAlign * 3 + 5) / (numAlign * 4 - 4) * 2;
        int[] result = new int[numAlign];
        result[0] = 6;
        for (int i = result.length - 1, pos = size - 7; i >= 1; i--, pos -= step) result[i] = pos;
        return result;
    }

    private void drawFormatBits(int mask) {
        int data = FORMAT_M << 3 | mask;
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        int bits = (data << 10 | rem) ^ 0x5412;
        for (int i = 0; i <= 5; i++) set(8, i, bit(bits, i));
        set(8, 7, bit(bits, 6));
        set(8, 8, bit(bits, 7));
        set(7, 8, bit(bits, 8));
        for (int i = 9; i < 15; i++) set(14 - i, 8, bit(bits, i));
        for (int i = 0; i < 8; i++) set(size - 1 - i, 8, bit(bits, i));
        for (int i = 8; i < 15; i++) set(8, size - 15 + i, bit(bits, i));
        set(8, size - 8, true); // the dark module
    }

    private void drawVersion() {
        if (version < 7) return;
        int rem = version;
        for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
        long bits = (long) version << 12 | rem;
        for (int i = 0; i < 18; i++) {
            boolean b = ((bits >>> i) & 1) != 0;
            int a = size - 11 + i % 3;
            int c = i / 3;
            set(a, c, b);
            set(c, a, b);
        }
    }

    private static boolean bit(int x, int i) {
        return ((x >>> i) & 1) != 0;
    }

    // ---------------------------------------------------------------- codewords

    private byte[] addEccAndInterleave(byte[] data) {
        int numBlocks = BLOCKS[version];
        int eccLen = ECC_PER_BLOCK[version];
        int raw = rawDataModules(version) / 8;
        int numShort = numBlocks - raw % numBlocks;
        int shortLen = raw / numBlocks;
        byte[][] blocks = new byte[numBlocks][];
        byte[] divisor = rsDivisor(eccLen);
        for (int i = 0, k = 0; i < numBlocks; i++) {
            int datLen = shortLen - eccLen + (i < numShort ? 0 : 1);
            byte[] dat = java.util.Arrays.copyOfRange(data, k, k + datLen);
            k += datLen;
            byte[] ecc = rsRemainder(dat, divisor);
            byte[] block = new byte[shortLen + 1];
            System.arraycopy(dat, 0, block, 0, datLen);
            // A short block keeps a hole at datLen so every block lines up for the interleave.
            System.arraycopy(ecc, 0, block, shortLen + 1 - eccLen, eccLen);
            blocks[i] = block;
        }
        byte[] result = new byte[raw];
        int n = 0;
        for (int i = 0; i < blocks[0].length; i++) {
            for (int j = 0; j < numBlocks; j++) {
                if (i != shortLen - eccLen || j >= numShort) result[n++] = blocks[j][i];
            }
        }
        return result;
    }

    private static byte[] rsDivisor(int degree) {
        byte[] result = new byte[degree];
        result[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < result.length; j++) {
                result[j] = (byte) gfMul(result[j] & 0xFF, root);
                if (j + 1 < result.length) result[j] ^= result[j + 1];
            }
            root = gfMul(root, 0x02);
        }
        return result;
    }

    private static byte[] rsRemainder(byte[] data, byte[] divisor) {
        byte[] result = new byte[divisor.length];
        for (byte b : data) {
            int factor = (b ^ result[0]) & 0xFF;
            System.arraycopy(result, 1, result, 0, result.length - 1);
            result[result.length - 1] = 0;
            for (int i = 0; i < result.length; i++) result[i] ^= (byte) gfMul(divisor[i] & 0xFF, factor);
        }
        return result;
    }

    private static int gfMul(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z & 0xFF;
    }

    private void drawCodewords(byte[] data) {
        int i = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean upward = ((right + 1) & 2) == 0;
                    int y = upward ? size - 1 - vert : vert;
                    if (!function[y][x] && i < data.length * 8) {
                        modules[y][x] = ((data[i >>> 3] >>> (7 - (i & 7))) & 1) != 0;
                        i++;
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- masks

    private void applyMask(int mask) {
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                boolean invert;
                switch (mask) {
                    case 0: invert = (x + y) % 2 == 0; break;
                    case 1: invert = y % 2 == 0; break;
                    case 2: invert = x % 3 == 0; break;
                    case 3: invert = (x + y) % 3 == 0; break;
                    case 4: invert = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: invert = x * y % 2 + x * y % 3 == 0; break;
                    case 6: invert = (x * y % 2 + x * y % 3) % 2 == 0; break;
                    default: invert = ((x + y) % 2 + x * y % 3) % 2 == 0; break;
                }
                modules[y][x] ^= invert & !function[y][x];
            }
        }
    }

    /** The standard's penalty: runs of five or more, 2x2 blocks, finder-like patterns, and the dark/light balance. */
    private long penalty() {
        long result = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (int a = 0; a < size; a++) {
                boolean color = false;
                int run = 0;
                int bits = 0;
                for (int b = 0; b < size; b++) {
                    boolean m = pass == 0 ? modules[a][b] : modules[b][a];
                    if (b == 0 || m != color) {
                        color = m;
                        run = 1;
                    } else {
                        run++;
                        if (run == 5) result += 3;
                        else if (run > 5) result++;
                    }
                    bits = ((bits << 1) & 0x7FF) | (m ? 1 : 0);
                    if (b >= 10 && (bits == 0x05D || bits == 0x5D0)) result += 40; // 1:1:3:1:1 with 4 light
                }
            }
        }
        for (int y = 0; y < size - 1; y++) {
            for (int x = 0; x < size - 1; x++) {
                boolean c = modules[y][x];
                if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) result += 3;
            }
        }
        int dark = 0;
        for (boolean[] row : modules) for (boolean m : row) if (m) dark++;
        int total = size * size;
        int k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1;
        result += Math.max(0, k) * 10L;
        return result;
    }

    private static final class BitBuffer {
        private boolean[] bits = new boolean[64];
        int length;

        void append(int value, int count) {
            for (int i = count - 1; i >= 0; i--) {
                if (length == bits.length) bits = java.util.Arrays.copyOf(bits, bits.length * 2);
                bits[length++] = ((value >>> i) & 1) != 0;
            }
        }

        boolean get(int i) {
            return bits[i];
        }
    }

    /** The code as a black-on-white picture about sizePx wide, with the four-module quiet zone. */
    static android.graphics.Bitmap bitmap(String text, int sizePx) {
        QrCode q = encode(text);
        if (q == null) return null;
        int modules = q.size + 8;
        int scale = Math.max(1, sizePx / modules);
        int side = modules * scale;
        int[] px = new int[side * side];
        for (int y = 0; y < side; y++) {
            int my = y / scale - 4;
            for (int x = 0; x < side; x++) {
                int mx = x / scale - 4;
                boolean dark = mx >= 0 && my >= 0 && mx < q.size && my < q.size && q.modules[my][mx];
                px[y * side + x] = dark ? android.graphics.Color.BLACK : android.graphics.Color.WHITE;
            }
        }
        return android.graphics.Bitmap.createBitmap(px, side, side, android.graphics.Bitmap.Config.ARGB_8888);
    }
}
