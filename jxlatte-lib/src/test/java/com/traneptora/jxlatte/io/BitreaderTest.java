package com.traneptora.jxlatte.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;

import org.junit.jupiter.api.Test;

class BitreaderTest
{

    private static Bitreader bits(int... bytes)
    {
        byte[] data = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            data[i] = (byte)bytes[i];
        }
        return new Bitreader(new ByteArrayInputStream(data));
    }

    @Test
    void readBitsBoolAndU32()
        throws IOException
    {
        // 0b1011_0101
        try (Bitreader r = bits(0b1011_0101)) {
            assertEquals(1, r.readBits(1));
            assertEquals(0, r.readBits(1));
            assertEquals(0b01, r.readBits(2));
            assertTrue(r.readBool()); // next bit 1
            assertEquals(0, r.readBits(0));
        }

        // choice=0 (bits 00) + c0=5, u0=0 → 5
        try (Bitreader r = bits(0b0000_0000)) {
            assertEquals(5, r.readU32(5, 0, 0, 0, 0, 0, 0, 0));
        }
    }

    @Test
    void readU64Variants()
        throws IOException
    {
        try (Bitreader r = bits(0b0000_0000)) {
            assertEquals(0L, r.readU64()); // index 0
        }
        // index=1 (01), then 4 bits = 0010 → 1+2=3
        try (Bitreader r = bits(0b0000_1001)) {
            assertEquals(3L, r.readU64());
        }
    }

    @Test
    void readU8F16EnumAndPad()
        throws IOException
    {
        // U8: bit0=0 → 0
        try (Bitreader r = bits(0x00)) {
            assertEquals(0, r.readU8());
        }
        // U8: bit0=1, n=0 (000) → 1
        try (Bitreader r = bits(0b0000_0001)) {
            assertEquals(1, r.readU8());
        }

        // f16 1.0 = 0x3c00 little-endian bits into stream: low byte first
        try (Bitreader r = bits(0x00, 0x3c)) {
            assertEquals(1f, r.readF16(), 1e-5f);
        }

        // enum constant 0 via U32 first choice
        try (Bitreader r = bits(0x00)) {
            assertEquals(0, r.readEnum());
        }

        try (Bitreader r = bits(0x00)) {
            r.readBits(3);
            r.zeroPadToByte(); // remaining 5 zero bits
            assertTrue(r.isAligned());
        }
    }

    @Test
    void showBitsSkipAndEof()
        throws IOException
    {
        try (Bitreader r = bits(0b1111_0000)) {
            assertEquals(0b0000, r.showBits(4));
            assertEquals(0b0000, r.readBits(4));
            assertEquals(0b1111, r.readBits(4));
            assertTrue(r.atEnd());
        }

        try (Bitreader r = bits(0xff, 0xff)) {
            assertEquals(8, r.skipBits(8));
            assertFalse(r.atEnd());
        }

        try (Bitreader r = bits()) {
            assertThrows(EOFException.class, () -> r.readBits(1));
        }
        assertThrows(IllegalArgumentException.class, () -> bits(0).readBits(33));
    }

    @Test
    void iccVarint()
        throws IOException
    {
        try (Bitreader r = bits(0x05)) {
            assertEquals(5, r.readICCVarint());
        }
        // continuation then stop: 0x80 | 1, then 0x02 → (1) | (2<<7) = 257
        try (Bitreader r = bits(0x81, 0x02)) {
            assertEquals(257, r.readICCVarint());
        }
    }
}
