package com.traneptora.jxlatte.bundle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import org.junit.jupiter.api.Test;

import com.traneptora.jxlatte.frame.FrameFlags;
import com.traneptora.jxlatte.io.Bitreader;

class BlendingInfoTest
{

    private static Bitreader bits(int... bytes)
    {
        byte[] data = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            data[i] = (byte)bytes[i];
        }
        return new Bitreader(new ByteArrayInputStream(data));
    }

    /*
     * Bits, LSB first:
     *   mode:   selector 0b11, then u(2) = 0b01 -> 3 + 1 = Mul
     *   clamp:  1
     *   source: u(2) = 0b01 -> 1
     * = 0b0_01_1_01_11 = 0x37
     */
    private static final int MUL_CLAMP_SOURCE_1 = 0b0011_0111;

    @Test
    void mulReadsClampWithoutExtraChannels()
        throws IOException
    {
        try (Bitreader reader = bits(MUL_CLAMP_SOURCE_1)) {
            BlendingInfo info = new BlendingInfo(reader, false, true);
            assertEquals(FrameFlags.BLEND_MULT, info.mode);
            assertTrue(info.clamp, "clamp");
            assertEquals(1, info.source, "source");
            assertEquals(0, info.alphaChannel, "alphaChannel");
        }
    }

    @Test
    void mulReadsClampWithExtraChannels()
        throws IOException
    {
        try (Bitreader reader = bits(MUL_CLAMP_SOURCE_1)) {
            BlendingInfo info = new BlendingInfo(reader, true, true);
            assertEquals(FrameFlags.BLEND_MULT, info.mode);
            assertTrue(info.clamp, "clamp");
            assertEquals(1, info.source, "source");
        }
    }

    @Test
    void addReadsNoClampWithoutExtraChannels()
        throws IOException
    {
        // mode: selector 0b01 -> Add; source: u(2) = 0b10 -> 2
        try (Bitreader reader = bits(0b0000_1001)) {
            BlendingInfo info = new BlendingInfo(reader, false, true);
            assertEquals(FrameFlags.BLEND_ADD, info.mode);
            assertFalse(info.clamp, "clamp");
            assertEquals(2, info.source, "source");
        }
    }
}
