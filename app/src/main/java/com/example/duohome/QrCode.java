package com.example.duohome;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 4.16.1-tv: a QR code for «استقبال الملفات» (the phone's camera opens the TV's address). The app takes no libraries,
 * so this is the standard's own steps, written after Project Nayuki's reference generator (MIT): byte mode, error
 * correction level M, versions 1 to 10 (up to 213 bytes: an address is about 25), the mask with the lowest penalty.
 * Pure Java, so the tests check it on the JVM.
 */
final class QrCode {
    /** Level M's error-correction codewords per block and number of blocks, versions 1 to 10 (index 0 unused). */
    private static final int[] ECC_PER_BLOCK = {-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26};
    private static final int[] BLOCKS = {-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5};
    /** Level M in the format information. */
    private static final int FORMAT_M = 0;

    final int version;
    final int size;
    final int mask;
    private final boolean[][] modules; // [y][x], true = dark
    private final boolean[][] function;

    private QrCode(int version, int mask) {
        this.version = version;
        this.size = version * 4 + 17;
        this.mask = mask;
        modules = new boolean[size][size];
        function = new boolean[size][size];
    }

    boolean dark(int x, int y) {
        return x >= 0 && y >= 0 && x < size && y < size && modules[y][x];
    }

    /** The code for {@code text} (UTF-8), or null when it does not fit version 10. */
    static QrCode of(String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        int version = 1;
        for (; version <= 10; version++) {
            int countBits = version <= 9 ? 8 : 16;
            if (4 + countBits + data.length * 8 <= dataCodewords(version) * 8) break;
        }
        if (version > 10) return null;
        int capacity = dataCodewords(version) * 8;
        BitBuffer bb = new BitBuffer();
        bb.append(0x4, 4); // byte mode
        bb.append(data.length, version <= 9 ? 8 : 16);
        for (byte b : data) bb.append(b & 0xFF, 8);
        bb.append(0, Math.min(4, capacity - bb.size()));
        bb.append(0, (8 - bb.size() % 8) % 8);
        for (int pad = 0xEC; bb.size() < capacity; pad ^= 0xEC ^ 0x11) bb.append(pad, 8);
        byte[] codewords = new byte[bb.size() / 8];
        for (int i = 0; i < bb.size(); i++) codewords[i >>> 3] |= (byte) (bb.get(i) << (7 - (i & 7)));
        byte[] all = withEcc(codewords, version);

        QrCode best = null;
        int bestPenalty = Integer.MAX_VALUE;
        for (int m = 0; m < 8; m++) {
            QrCode q = new QrCode(version, m);
            q.drawFunctionPatterns();
            q.drawCodewords(all);
            q.applyMask(m);
            q.drawFormatBits(m);
            int p = q.penalty();
            if (p < bestPenalty) {
                bestPenalty = p;
                best = q;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- sizes

    static int rawDataModules(int ver) {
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

    // ---------------------------------------------------------------- error correction

    private static byte[] withEcc(byte[] data, int ver) {
        int numBlocks = BLOCKS[ver];
        int blockEccLen = ECC_PER_BLOCK[ver];
        int rawCodewords = rawDataModules(ver) / 8;
        int numShortBlocks = numBlocks - rawCodewords % numBlocks;
        int shortBlockLen = rawCodewords / numBlocks;
        byte[] divisor = rsDivisor(blockEccLen);
        List<byte[]> blocks = new ArrayList<>();
        for (int i = 0, k = 0; i < numBlocks; i++) {
            int datLen = shortBlockLen - blockEccLen + (i < numShortBlocks ? 0 : 1);
            byte[] dat = new byte[datLen];
            System.arraycopy(data, k, dat, 0, datLen);
            k += datLen;
            byte[] ecc = rsRemainder(dat, divisor);
            byte[] block = new byte[shortBlockLen + 1];
            System.arraycopy(dat, 0, block, 0, datLen);
            // a short block leaves one place empty before its ecc, skipped when interleaving
            System.arraycopy(ecc, 0, block, block.length - blockEccLen, blockEccLen);
            blocks.add(block);
        }
        byte[] result = new byte[rawCodewords];
        int n = 0;
        for (int i = 0; i < shortBlockLen + 1; i++) {
            for (int j = 0; j < blocks.size(); j++) {
                if (i != shortBlockLen - blockEccLen || j >= numShortBlocks) result[n++] = blocks.get(j)[i];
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
                result[j] = (byte) mul(result[j] & 0xFF, root);
                if (j + 1 < result.length) result[j] ^= result[j + 1];
            }
            root = mul(root, 0x02);
        }
        return result;
    }

    private static byte[] rsRemainder(byte[] data, byte[] divisor) {
        byte[] result = new byte[divisor.length];
        for (byte b : data) {
            int factor = (b ^ result[0]) & 0xFF;
            System.arraycopy(result, 1, result, 0, result.length - 1);
            result[result.length - 1] = 0;
            for (int i = 0; i < result.length; i++) result[i] ^= (byte) mul(divisor[i] & 0xFF, factor);
        }
        return result;
    }

    private static int mul(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }

    // ---------------------------------------------------------------- drawing

    private void set(int x, int y, boolean dark) {
        modules[y][x] = dark;
        function[y][x] = true;
    }

    private void drawFunctionPatterns() {
        for (int i = 0; i < size; i++) {
            set(6, i, i % 2 == 0);
            set(i, 6, i % 2 == 0);
        }
        finder(3, 3);
        finder(size - 4, 3);
        finder(3, size - 4);
        int[] align = alignmentPositions();
        int last = align.length - 1;
        for (int i = 0; i < align.length; i++) {
            for (int j = 0; j < align.length; j++) {
                if (!(i == 0 && j == 0 || i == 0 && j == last || i == last && j == 0)) alignment(align[i], align[j]);
            }
        }
        drawFormatBits(0); // reserves the places; drawn again with the chosen mask
        drawVersion();
    }

    private void finder(int x, int y) {
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                int dist = Math.max(Math.abs(dx), Math.abs(dy));
                int xx = x + dx, yy = y + dy;
                if (xx >= 0 && xx < size && yy >= 0 && yy < size) set(xx, yy, dist != 2 && dist != 4);
            }
        }
    }

    private void alignment(int x, int y) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) set(x + dx, y + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
        }
    }

    int[] alignmentPositions() {
        if (version == 1) return new int[0];
        int numAlign = version / 7 + 2;
        int step = (version * 4 + numAlign * 2 + 1) / (numAlign * 2 - 2) * 2;
        int[] result = new int[numAlign];
        result[0] = 6;
        for (int i = result.length - 1, pos = size - 7; i >= 1; i--, pos -= step) result[i] = pos;
        return result;
    }

    /** Pure: the 15 format bits for level M and {@code mask}. */
    static int formatBits(int mask) {
        int data = FORMAT_M << 3 | mask;
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        return (data << 10 | rem) ^ 0x5412;
    }

    private void drawFormatBits(int mask) {
        int bits = formatBits(mask);
        for (int i = 0; i <= 5; i++) set(8, i, bit(bits, i));
        set(8, 7, bit(bits, 6));
        set(8, 8, bit(bits, 7));
        set(7, 8, bit(bits, 8));
        for (int i = 9; i < 15; i++) set(14 - i, 8, bit(bits, i));
        for (int i = 0; i < 8; i++) set(size - 1 - i, 8, bit(bits, i));
        for (int i = 8; i < 15; i++) set(8, size - 15 + i, bit(bits, i));
        set(8, size - 8, true);
    }

    private void drawVersion() {
        if (version < 7) return;
        int rem = version;
        for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
        int bits = version << 12 | rem;
        for (int i = 0; i < 18; i++) {
            boolean b = bit(bits, i);
            int a = size - 11 + i % 3, c = i / 3;
            set(a, c, b);
            set(c, a, b);
        }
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
                        modules[y][x] = bit(data[i >>> 3], 7 - (i & 7));
                        i++;
                    }
                }
            }
        }
    }

    private void applyMask(int m) {
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                boolean invert;
                switch (m) {
                    case 0: invert = (x + y) % 2 == 0; break;
                    case 1: invert = y % 2 == 0; break;
                    case 2: invert = x % 3 == 0; break;
                    case 3: invert = (x + y) % 3 == 0; break;
                    case 4: invert = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: invert = x * y % 2 + x * y % 3 == 0; break;
                    case 6: invert = (x * y % 2 + x * y % 3) % 2 == 0; break;
                    default: invert = ((x + y) % 2 + x * y % 3) % 2 == 0; break;
                }
                if (!function[y][x] && invert) modules[y][x] = !modules[y][x];
            }
        }
    }

    /** The standard's penalty for runs, 2x2 blocks, finder-like rows and columns, and the dark share. */
    private int penalty() {
        int result = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (int a = 0; a < size; a++) {
                int run = 0;
                boolean last = false;
                StringBuilder line = new StringBuilder(size);
                for (int b = 0; b < size; b++) {
                    boolean d = pass == 0 ? modules[a][b] : modules[b][a];
                    line.append(d ? '1' : '0');
                    if (b > 0 && d == last) {
                        run++;
                        if (run == 5) result += 3;
                        else if (run > 5) result++;
                    } else {
                        run = 1;
                    }
                    last = d;
                }
                String s = line.toString();
                for (int k = s.indexOf("1011101"); k >= 0; k = s.indexOf("1011101", k + 1)) {
                    boolean before = k >= 4 && s.startsWith("0000", k - 4);
                    boolean after = k + 11 <= s.length() && s.startsWith("0000", k + 7);
                    if (before || after) result += 40;
                }
            }
        }
        int dark = 0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (modules[y][x]) dark++;
                if (x + 1 < size && y + 1 < size) {
                    boolean c = modules[y][x];
                    if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) result += 3;
                }
            }
        }
        int total = size * size;
        int k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1;
        result += Math.max(0, k) * 10;
        return result;
    }

    private static boolean bit(int x, int i) {
        return ((x >>> i) & 1) != 0;
    }

    private static final class BitBuffer {
        private final ArrayList<Boolean> bits = new ArrayList<>();

        void append(int val, int len) {
            for (int i = len - 1; i >= 0; i--) bits.add(((val >>> i) & 1) != 0);
        }

        int size() {
            return bits.size();
        }

        int get(int i) {
            return bits.get(i) ? 1 : 0;
        }
    }
}
