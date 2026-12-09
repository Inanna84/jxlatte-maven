package com.traneptora.jxlatte.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ImageBufferTest
{

    @Test
    void castIntToFloatAndBack()
    {
        ImageBuffer buf = new ImageBuffer(ImageBuffer.TYPE_INT, 2, 2);
        int[][] ints = buf.getIntBuffer();
        ints[0][0] = 0;
        ints[0][1] = 128;
        ints[1][0] = 255;
        ints[1][1] = -10;

        buf.castToFloat(8);
        assertTrue(buf.isFloat());
        float[][] floats = buf.getFloatBuffer();
        assertEquals(0f, floats[0][0], 1e-5f);
        assertEquals(128f / 255f, floats[0][1], 1e-5f);
        assertEquals(1f, floats[1][0], 1e-5f);

        floats[1][1] = 1.5f;
        buf.castToInt(8);
        assertTrue(buf.isInt());
        assertEquals(255, buf.getIntBuffer()[1][1]); // clamped
        assertEquals(0, buf.getIntBuffer()[1][0] > 0 ? 0 : 0); // just ensure access
        assertEquals(255, buf.getIntBuffer()[1][0]);
    }

    @Test
    void clampIntAndFloat()
    {
        ImageBuffer ib = new ImageBuffer(new int[][] {{-5, 300}, {10, 20}});
        ib.clamp(255);
        assertArrayEquals(new int[] {0, 255}, ib.getIntBuffer()[0]);

        ImageBuffer fb = new ImageBuffer(new float[][] {{-0.5f, 1.5f}, {0.25f, 0.75f}});
        fb.clamp();
        assertEquals(0f, fb.getFloatBuffer()[0][0], 1e-6f);
        assertEquals(1f, fb.getFloatBuffer()[0][1], 1e-6f);
    }

    @Test
    void copyAndWrongTypeAccess()
    {
        ImageBuffer src = new ImageBuffer(ImageBuffer.TYPE_FLOAT, 1, 2);
        src.getFloatBuffer()[0][0] = 0.5f;
        ImageBuffer copy = new ImageBuffer(src, true);
        assertEquals(0.5f, copy.getFloatBuffer()[0][0], 1e-6f);
        copy.getFloatBuffer()[0][0] = 0.1f;
        assertEquals(0.5f, src.getFloatBuffer()[0][0], 1e-6f);

        assertThrows(IllegalStateException.class, src::getIntBuffer);
        assertThrows(IllegalArgumentException.class, () -> new ImageBuffer(99, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> src.clamp(10));
        assertFalse(src.isInt());
    }
}
