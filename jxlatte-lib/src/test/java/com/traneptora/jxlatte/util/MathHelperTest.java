package com.traneptora.jxlatte.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MathHelperTest
{

    private static final float EPS = 1e-5f;

    @Test
    void unpackSignedAndRound()
    {
        assertEquals(0, MathHelper.unpackSigned(0));
        assertEquals(1, MathHelper.unpackSigned(2));
        assertEquals(-1, MathHelper.unpackSigned(1));
        assertEquals(3, MathHelper.round(2.6f));
        assertEquals(2, MathHelper.round(2.4f));
    }

    @Test
    void erfAndSignedPow()
    {
        assertEquals(0f, MathHelper.erf(0f), EPS);
        assertTrue(MathHelper.erf(1f) > 0.8f);
        assertEquals(-MathHelper.erf(0.5f), MathHelper.erf(-0.5f), EPS);
        // tiny z uses the Abramowitz branch
        assertTrue(Math.abs(MathHelper.erf(1e-5f)) < 1e-4f);

        assertEquals(8.0, MathHelper.signedPow(2.0, 3.0), 1e-9);
        assertEquals(-8.0, MathHelper.signedPow(-2.0, 3.0), 1e-9);
        assertEquals(-8f, MathHelper.signedPow(-2f, 3f), EPS);
    }

    @Test
    void logsDivMinMaxClamp()
    {
        assertEquals(0, MathHelper.ceilLog1p(0));
        assertEquals(3, MathHelper.ceilLog2(8));
        assertEquals(3, MathHelper.ceilDiv(7, 3));
        assertEquals(3, MathHelper.floorLog1p(7));
        assertEquals(3, MathHelper.floorLog1p(8)); // power of two path

        assertEquals(-2, MathHelper.min(3, -2, 5));
        assertEquals(5, MathHelper.max(3, -2, 5));
        assertEquals(5f, MathHelper.max(3f, -2f, 5f), EPS);

        assertEquals(5, MathHelper.clamp(5, 0, 10));
        assertEquals(0, MathHelper.clamp(-1, 10, 0));
        assertEquals(10, MathHelper.clamp(99, 0, 10, 5));
        assertEquals(2L, MathHelper.clamp(2L, 5L, 0L));
        assertEquals(3L, MathHelper.clamp(3L, 1L, 5L, 9L));
        assertEquals(0.5f, MathHelper.clamp(0.5f, 1f, 0f), EPS);
        assertEquals(0.25f, MathHelper.clampAsc(0.1f, 0.25f, 0.75f), EPS);
    }

    @Test
    void matrixOpsAndIdentity()
    {
        float[][] id = MathHelper.matrixIdentity(3);
        float[] v = new float[] {1f, 2f, 3f, 4f};
        float[] r = MathHelper.matrixMutliply(id, v);
        assertArrayEquals(new float[] {1f, 2f, 3f, 4f}, r, EPS);

        float[][] m = new float[][] {
            {2f, 0f, 0f},
            {0f, 3f, 0f},
            {0f, 0f, 4f}};
        float[] col = new float[] {1f, 1f, 1f};
        MathHelper.matrixMutliply3InPlace(m, col);
        assertArrayEquals(new float[] {2f, 3f, 4f}, col, EPS);

        float[][] inv = MathHelper.invertMatrix3x3(m);
        float[][] back = MathHelper.matrixMultiply(m, inv);
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                assertEquals(i == j ? 1f : 0f, back[i][j], 1e-4f);
            }
        }
        assertNull(MathHelper.invertMatrix3x3(new float[][] {
            {1f, 2f, 3f},
            {2f, 4f, 6f},
            {3f, 6f, 9f}}));
        assertNull(MathHelper.invertMatrix3x3(null));
        assertThrows(IllegalArgumentException.class, () -> MathHelper.invertMatrix3x3(new float[][] {{1f}}));
    }

    @Test
    void floatFromF16AndMirror()
    {
        assertEquals(1f, MathHelper.floatFromF16(0x3c00), EPS); // 1.0 in f16
        assertEquals(-2f, MathHelper.floatFromF16(0xc000), EPS); // -2.0
        assertTrue(Float.isNaN(MathHelper.floatFromF16(0x7c00))); // inf/nan encoding → NaN here
        assertEquals(0f, MathHelper.floatFromF16(0), EPS);

        assertEquals(0, MathHelper.mirrorCoordinate(-1, 4));
        assertEquals(2, MathHelper.mirrorCoordinate(5, 4));
        assertEquals(2, MathHelper.mirrorCoordinate(2, 4));
        assertEquals(3, MathHelper.mirrorCoordinate(4, 4));
    }

    @Test
    void floatFromBitsFloat32()
    {
        assertEquals(1.5f, MathHelper.floatFromBits(Float.floatToRawIntBits(1.5f), 32, 8));
        assertEquals(-0f, MathHelper.floatFromBits(0x80000000, 32, 8));
        assertEquals(Float.MIN_VALUE, MathHelper.floatFromBits(0x00000001, 32, 8));
    }

    @Test
    void floatFromBitsFloat16()
    {
        assertEquals(1f, MathHelper.floatFromBits(0x3c00, 16, 5));
        assertEquals(-2f, MathHelper.floatFromBits(0xc000, 16, 5));
        assertEquals(0.333251953125f, MathHelper.floatFromBits(0x3555, 16, 5));
        assertEquals(65504f, MathHelper.floatFromBits(0x7bff, 16, 5)); // largest normal
        assertEquals(0x1p-14f, MathHelper.floatFromBits(0x0400, 16, 5)); // smallest normal
        assertEquals(1023 * 0x1p-24f, MathHelper.floatFromBits(0x03ff, 16, 5)); // largest subnormal
        assertEquals(0x1p-24f, MathHelper.floatFromBits(0x0001, 16, 5)); // smallest subnormal
        assertEquals(-0x1p-24f, MathHelper.floatFromBits(0x8001, 16, 5));
        assertEquals(0f, MathHelper.floatFromBits(0x0000, 16, 5));
        assertEquals(-0f, MathHelper.floatFromBits(0x8000, 16, 5));
    }

    @Test
    void floatFromBitsOtherFormats()
    {
        // bfloat16: the upper half of a float32
        assertEquals(1f, MathHelper.floatFromBits(0x3f80, 16, 8));
        assertEquals(-5f, MathHelper.floatFromBits(0xc0a0, 16, 8));
        assertEquals(Float.intBitsToFloat(0x00010000), MathHelper.floatFromBits(0x0001, 16, 8)); // subnormal
        // 24 bits with 8 exponent bits: the upper 24 bits of a float32
        assertEquals(1.5f, MathHelper.floatFromBits(0x3fc000, 24, 8));
        // 24 bits with 7 exponent bits (bias 63)
        assertEquals(1f, MathHelper.floatFromBits(0x3f << 16, 24, 7));
        assertEquals(0x1p-62f, MathHelper.floatFromBits(0x010000, 24, 7)); // smallest normal
    }

    @Test
    void dctRoundTripSmallBlock()
    {
        int n = 4;
        float[][] src = new float[n][n];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                src[y][x] = (x + 1) * 0.25f + y * 0.1f;
            }
        }
        float[][] coeff = new float[n][n];
        float[][] recon = new float[n][n];
        float[][] s0 = new float[n][n];
        float[][] s1 = new float[n][n];
        Dimension size = new Dimension(n, n);
        Point zero = new Point();
        MathHelper.forwardDCT2D(src, coeff, zero, zero, size, s0, s1);
        MathHelper.inverseDCT2D(coeff, recon, zero, zero, size, s0, s1, false);
        for (int y = 0; y < n; y++) {
            assertArrayEquals(src[y], recon[y], 1e-4f);
        }
    }

    @Test
    void deepCopyOf()
    {
        assertNull(MathHelper.deepCopyOf(null));
        float[][][] src = new float[][][] {{{1f, 2f}}, null, {{3f}}};
        float[][][] copy = MathHelper.deepCopyOf(src);
        assertEquals(1f, copy[0][0][0], EPS);
        copy[0][0][0] = 9f;
        assertEquals(1f, src[0][0][0], EPS);
        assertNull(copy[1]);
    }
}
