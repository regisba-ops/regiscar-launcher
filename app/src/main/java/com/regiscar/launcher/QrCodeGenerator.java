package com.regiscar.launcher;

import android.graphics.Bitmap;
import android.graphics.Color;

import java.nio.charset.StandardCharsets;

/**
 * Pure Java ISO/IEC 18004 QR Code encoder (Byte mode, ECC Level M, Versions 1..14).
 * Generates crisp, 100% offline scannable QR Codes for local URLs, Brazilian PIX EMV BR Codes
 * (typically 115-150 bytes -> Version 8), and pre-filled GitHub Issue URLs up to 362 bytes.
 */
public class QrCodeGenerator {
    // Version 1..14 parameters for ECC Level M:
    // {totalCodewords, ecPerBlock, g1Blocks, g1DataLen, g2Blocks, g2DataLen}
    private static final int[][] VER_M = new int[][]{
            {0, 0, 0, 0, 0, 0},             // dummy 0
            {26, 10, 1, 16, 0, 0},          // V1  (21x21): 16 data cw (14 bytes)
            {44, 16, 1, 28, 0, 0},          // V2  (25x25): 28 data cw (26 bytes)
            {70, 26, 1, 44, 0, 0},          // V3  (29x29): 44 data cw (42 bytes)
            {100, 18, 2, 32, 0, 0},         // V4  (33x33): 64 data cw (62 bytes)
            {134, 24, 2, 43, 0, 0},         // V5  (37x37): 86 data cw (84 bytes)
            {172, 16, 4, 27, 0, 0},         // V6  (41x41): 108 data cw (106 bytes)
            {196, 18, 4, 31, 0, 0},         // V7  (45x45): 124 data cw (122 bytes)
            {242, 22, 2, 38, 2, 39},        // V8  (49x49): 154 data cw (152 bytes)
            {292, 22, 3, 36, 2, 37},        // V9  (53x53): 182 data cw (180 bytes)
            {346, 26, 4, 43, 1, 44},        // V10 (57x57): 216 data cw (213 bytes, 16-bit len)
            {404, 30, 1, 50, 4, 51},        // V11 (61x61): 254 data cw (251 bytes)
            {466, 22, 6, 36, 2, 37},        // V12 (65x65): 290 data cw (287 bytes)
            {532, 22, 8, 37, 1, 38},        // V13 (69x69): 334 data cw (331 bytes)
            {581, 24, 4, 40, 5, 41}         // V14 (73x73): 365 data cw (362 bytes)
    };

    // ISO/IEC 18004 alignment pattern center coordinates for Versions 1..14
    private static final int[][] ALIGN_POS = new int[][]{
            {},
            {},
            {6, 18},
            {6, 22},
            {6, 26},
            {6, 30},
            {6, 34},
            {6, 22, 38},
            {6, 24, 42},
            {6, 26, 46},
            {6, 28, 50},
            {6, 30, 54},
            {6, 32, 58},
            {6, 34, 62},
            {6, 26, 46, 66}
    };

    // Precomputed 15-bit BCH(15,5) format strings for ECC Level M (00) + mask 0..7, XORed with 0x5412
    private static final int[] FORMAT_M = new int[]{
            0x5412, 0x5125, 0x5E7C, 0x5B4B, 0x45F9, 0x40CE, 0x4F97, 0x4AA0
    };

    public static Bitmap generateQrBitmap(String text, int sizePx) {
        boolean[][] mat = encode(text);
        int n = mat.length;
        int quiet = 4;
        int totalModules = n + quiet * 2;
        int scale = Math.max(2, sizePx / totalModules);
        int imgSize = totalModules * scale;

        int[] pixels = new int[imgSize * imgSize];
        for (int i = 0; i < pixels.length; i++) pixels[i] = Color.WHITE;

        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                if (mat[y][x]) {
                    int px0 = (x + quiet) * scale;
                    int py0 = (y + quiet) * scale;
                    for (int dy = 0; dy < scale; dy++) {
                        int rowOff = (py0 + dy) * imgSize + px0;
                        for (int dx = 0; dx < scale; dx++) {
                            pixels[rowOff + dx] = Color.BLACK;
                        }
                    }
                }
            }
        }
        Bitmap bmp = Bitmap.createBitmap(imgSize, imgSize, Bitmap.Config.ARGB_8888);
        bmp.setPixels(pixels, 0, imgSize, 0, 0, imgSize, imgSize);
        return bmp;
    }

    public static boolean[][] encode(String text) {
        if (text == null) text = "";
        byte[] raw = text.getBytes(StandardCharsets.UTF_8);
        int ver = -1;
        for (int v = 1; v < VER_M.length; v++) {
            int dataCap = VER_M[v][2] * VER_M[v][3] + VER_M[v][4] * VER_M[v][5];
            int headerBytes = (v <= 9) ? 2 : 3; // 4-bit mode + (8 or 16)-bit length + 4-bit terminator
            if (raw.length + headerBytes <= dataCap) {
                ver = v;
                break;
            }
        }
        if (ver < 0) {
            ver = VER_M.length - 1;
            int maxBytes = VER_M[ver][2] * VER_M[ver][3] + VER_M[ver][4] * VER_M[ver][5] - 3;
            byte[] cut = new byte[maxBytes];
            System.arraycopy(raw, 0, cut, 0, maxBytes);
            raw = cut;
        }

        int totalCw = VER_M[ver][0];
        int ecPerBlock = VER_M[ver][1];
        int g1Blocks = VER_M[ver][2];
        int g1DataLen = VER_M[ver][3];
        int g2Blocks = VER_M[ver][4];
        int g2DataLen = VER_M[ver][5];
        int numBlocks = g1Blocks + g2Blocks;
        int dataCw = g1Blocks * g1DataLen + g2Blocks * g2DataLen;

        // 1. Build bit stream: Mode 0100 (Byte), 8-bit (V1-9) or 16-bit (V10+) length, payload, terminator, pad
        byte[] data = new byte[dataCw];
        int bitPos = 0;
        bitPos = putBits(data, bitPos, 0x4, 4);
        bitPos = putBits(data, bitPos, raw.length, (ver <= 9) ? 8 : 16);
        for (byte b : raw) {
            bitPos = putBits(data, bitPos, b & 0xFF, 8);
        }
        int remBits = dataCw * 8 - bitPos;
        bitPos = putBits(data, bitPos, 0, Math.min(4, remBits));
        if ((bitPos & 7) != 0) bitPos += 8 - (bitPos & 7);
        int bytePos = bitPos / 8;
        int padIdx = 0;
        while (bytePos < dataCw) {
            data[bytePos++] = (byte) ((padIdx++ % 2 == 0) ? 0xEC : 0x11);
        }

        // 2. Split into Group 1 & Group 2 blocks & compute Reed-Solomon EC
        byte[][] dataBlocks = new byte[numBlocks][];
        byte[][] ecBlocks = new byte[numBlocks][ecPerBlock];
        byte[] rsDiv = rsComputeDivisor(ecPerBlock);
        int offset = 0;
        for (int b = 0; b < numBlocks; b++) {
            int len = (b < g1Blocks) ? g1DataLen : g2DataLen;
            dataBlocks[b] = new byte[len];
            System.arraycopy(data, offset, dataBlocks[b], 0, len);
            offset += len;
            ecBlocks[b] = rsComputeRemainder(dataBlocks[b], rsDiv);
        }

        // 3. Interleave data codewords across blocks, then EC codewords
        byte[] finalCw = new byte[totalCw];
        int outIdx = 0;
        int maxDataLen = Math.max(g1DataLen, g2DataLen);
        for (int i = 0; i < maxDataLen; i++) {
            for (int b = 0; b < numBlocks; b++) {
                if (i < dataBlocks[b].length) {
                    finalCw[outIdx++] = dataBlocks[b][i];
                }
            }
        }
        for (int i = 0; i < ecPerBlock; i++) {
            for (int b = 0; b < numBlocks; b++) {
                finalCw[outIdx++] = ecBlocks[b][i];
            }
        }

        // 4. Construct module matrix & draw function patterns
        int size = ver * 4 + 17;
        boolean[][] modules = new boolean[size][size];
        boolean[][] isFunc = new boolean[size][size];

        drawFinder(modules, isFunc, 0, 0);
        drawFinder(modules, isFunc, size - 7, 0);
        drawFinder(modules, isFunc, 0, size - 7);

        // Timing patterns
        for (int i = 8; i < size - 8; i++) {
            boolean dark = (i % 2 == 0);
            modules[6][i] = dark; isFunc[6][i] = true;
            modules[i][6] = dark; isFunc[i][6] = true;
        }

        // Alignment patterns (skipping the 3 finder corners)
        int[] aligns = ALIGN_POS[ver];
        for (int i = 0; i < aligns.length; i++) {
            for (int j = 0; j < aligns.length; j++) {
                boolean topLeft = (i == 0 && j == 0);
                boolean topRight = (i == 0 && j == aligns.length - 1);
                boolean botLeft = (i == aligns.length - 1 && j == 0);
                if (topLeft || topRight || botLeft) continue;
                drawAlignment(modules, isFunc, aligns[j], aligns[i]);
            }
        }

        // Dark module
        modules[size - 8][8] = true;
        isFunc[size - 8][8] = true;

        // Reserve format info areas
        reserveFormatInfo(isFunc, size);

        // Version information (mandatory for Version >= 7)
        if (ver >= 7) {
            writeVersionBits(modules, isFunc, size, ver);
        }

        // 5. Place data + EC bits in zigzag upward/downward 2-column strips
        int bitIdx = 0;
        int totalBits = totalCw * 8;
        boolean upward = true;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int step = 0; step < size; step++) {
                int y = upward ? (size - 1 - step) : step;
                for (int dx = 0; dx < 2; dx++) {
                    int x = right - dx;
                    if (!isFunc[y][x]) {
                        boolean dark = false;
                        if (bitIdx < totalBits) {
                            dark = (((finalCw[bitIdx >> 3] >> (7 - (bitIdx & 7))) & 1) != 0);
                            bitIdx++;
                        }
                        modules[y][x] = dark;
                    }
                }
            }
            upward = !upward;
        }

        // 6. Pick best mask (0..7) by lowest penalty score & write format bits
        int bestMask = 0;
        int bestPenalty = Integer.MAX_VALUE;
        for (int m = 0; m < 8; m++) {
            applyMask(modules, isFunc, m);
            writeFormatBits(modules, size, FORMAT_M[m]);
            int pen = calcPenalty(modules, size);
            if (pen < bestPenalty) {
                bestPenalty = pen;
                bestMask = m;
            }
            applyMask(modules, isFunc, m); // unapply
        }
        applyMask(modules, isFunc, bestMask);
        writeFormatBits(modules, size, FORMAT_M[bestMask]);
        return modules;
    }

    private static void writeVersionBits(boolean[][] m, boolean[][] f, int size, int ver) {
        // Compute 18-bit BCH(18, 6) version info with generator polynomial 0x1F25
        int rem = ver;
        for (int i = 0; i < 12; i++) {
            rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
        }
        int bits = (ver << 12) | rem;
        for (int i = 0; i < 18; i++) {
            boolean dark = ((bits >> i) & 1) != 0;
            int a = size - 11 + (i % 3);
            int b = i / 3;
            m[b][a] = dark;
            f[b][a] = true;
            m[a][b] = dark;
            f[a][b] = true;
        }
    }

    private static int putBits(byte[] buf, int bitPos, int val, int count) {
        for (int i = count - 1; i >= 0; i--) {
            if (((val >> i) & 1) != 0) {
                buf[bitPos >> 3] |= (byte) (1 << (7 - (bitPos & 7)));
            }
            bitPos++;
        }
        return bitPos;
    }

    private static void drawFinder(boolean[][] m, boolean[][] f, int x0, int y0) {
        int size = m.length;
        for (int dy = -1; dy <= 7; dy++) {
            for (int dx = -1; dx <= 7; dx++) {
                int x = x0 + dx, y = y0 + dy;
                if (x < 0 || y < 0 || x >= size || y >= size) continue;
                int dist = Math.max(Math.abs(dx - 3), Math.abs(dy - 3));
                boolean dark = (dist != 2 && dist != 4);
                m[y][x] = dark;
                f[y][x] = true;
            }
        }
    }

    private static void drawAlignment(boolean[][] m, boolean[][] f, int cx, int cy) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int dist = Math.max(Math.abs(dx), Math.abs(dy));
                m[cy + dy][cx + dx] = (dist != 1);
                f[cy + dy][cx + dx] = true;
            }
        }
    }

    private static void reserveFormatInfo(boolean[][] f, int size) {
        for (int i = 0; i <= 8; i++) {
            if (i != 6) {
                f[8][i] = true;
                f[i][8] = true;
            }
        }
        for (int i = 0; i < 8; i++) {
            f[8][size - 1 - i] = true;
        }
        for (int i = 0; i < 7; i++) {
            f[size - 1 - i][8] = true;
        }
    }

    private static void writeFormatBits(boolean[][] m, int size, int bits) {
        // First copy around top-left finder
        for (int i = 0; i <= 5; i++) m[8][i] = ((bits >> (14 - i)) & 1) != 0;
        m[8][7] = ((bits >> 8) & 1) != 0;
        m[8][8] = ((bits >> 7) & 1) != 0;
        m[7][8] = ((bits >> 6) & 1) != 0;
        for (int i = 9; i < 15; i++) m[14 - i][8] = ((bits >> (14 - i)) & 1) != 0;

        // Second copy along bottom-left and top-right
        for (int i = 0; i < 7; i++) m[size - 1 - i][8] = ((bits >> (14 - i)) & 1) != 0;
        for (int i = 7; i < 15; i++) m[8][size - 15 + i] = ((bits >> (14 - i)) & 1) != 0;
    }

    private static void applyMask(boolean[][] m, boolean[][] f, int mask) {
        int size = m.length;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (f[y][x]) continue;
                boolean invert;
                switch (mask) {
                    case 0: invert = ((x + y) % 2) == 0; break;
                    case 1: invert = (y % 2) == 0; break;
                    case 2: invert = (x % 3) == 0; break;
                    case 3: invert = ((x + y) % 3) == 0; break;
                    case 4: invert = ((y / 2 + x / 3) % 2) == 0; break;
                    case 5: invert = ((x * y) % 2 + (x * y) % 3) == 0; break;
                    case 6: invert = ((((x * y) % 2 + (x * y) % 3) % 2)) == 0; break;
                    default: invert = ((((x + y) % 2 + (x * y) % 3) % 2)) == 0; break;
                }
                if (invert) m[y][x] = !m[y][x];
            }
        }
    }

    private static int calcPenalty(boolean[][] m, int size) {
        int pen = 0;
        for (int y = 0; y < size; y++) {
            int run = 1;
            for (int x = 1; x < size; x++) {
                if (m[y][x] == m[y][x - 1]) run++;
                else { if (run >= 5) pen += run - 2; run = 1; }
            }
            if (run >= 5) pen += run - 2;
        }
        for (int x = 0; x < size; x++) {
            int run = 1;
            for (int y = 1; y < size; y++) {
                if (m[y][x] == m[y - 1][x]) run++;
                else { if (run >= 5) pen += run - 2; run = 1; }
            }
            if (run >= 5) pen += run - 2;
        }
        for (int y = 0; y < size - 1; y++) {
            for (int x = 0; x < size - 1; x++) {
                boolean c = m[y][x];
                if (c == m[y][x + 1] && c == m[y + 1][x] && c == m[y + 1][x + 1]) pen += 3;
            }
        }
        return pen;
    }

    // ---- Reed-Solomon GF(256) with primitive polynomial 0x11D ----
    private static byte[] rsComputeDivisor(int degree) {
        byte[] result = new byte[degree];
        result[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < result.length; j++) {
                result[j] = (byte) rsMultiply(result[j] & 0xFF, root);
                if (j + 1 < result.length) {
                    result[j] ^= result[j + 1];
                }
            }
            root = rsMultiply(root, 0x02);
        }
        return result;
    }

    private static byte[] rsComputeRemainder(byte[] data, byte[] divisor) {
        byte[] result = new byte[divisor.length];
        for (byte b : data) {
            int factor = (b ^ result[0]) & 0xFF;
            System.arraycopy(result, 1, result, 0, result.length - 1);
            result[result.length - 1] = 0;
            for (int i = 0; i < result.length; i++) {
                result[i] ^= (byte) rsMultiply(divisor[i] & 0xFF, factor);
            }
        }
        return result;
    }

    private static int rsMultiply(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }
}
