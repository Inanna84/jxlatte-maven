package com.traneptora.jxlatte.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class NpyWriterTest
{

    @Test
    void writesMagicVersionAndFloat64Payload()
        throws IOException
    {
        double[][][][] data = new double[1][2][3][2];
        data[0][0][0][0] = 1.0;
        data[0][0][0][1] = 0.5;
        data[0][1][2][1] = -2.25;

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        NpyWriter.writeArray(baos, data);
        byte[] bytes = baos.toByteArray();

        assertEquals((byte)0x93, bytes[0]);
        assertEquals('N', bytes[1]);
        assertEquals('U', bytes[2]);
        assertEquals('M', bytes[3]);
        assertEquals('P', bytes[4]);
        assertEquals('Y', bytes[5]);
        assertEquals(1, bytes[6]);
        assertEquals(0, bytes[7]);

        int headerLen = (bytes[8] & 0xff) | ((bytes[9] & 0xff) << 8);
        assertTrue(headerLen > 0);
        assertEquals(0, (10 + headerLen) % 64, "npy header must be 64-byte aligned");

        String header = new String(bytes, 10, headerLen, StandardCharsets.US_ASCII);
        assertTrue(header.contains("'descr': '<f8'"));
        assertTrue(header.contains("'fortran_order': False"));
        assertTrue(header.contains("'shape': (1, 2, 3, 2)"));
        assertEquals('\n', header.charAt(header.length() - 1));

        int dataOffset = 10 + headerLen;
        assertEquals(dataOffset + 1 * 2 * 3 * 2 * 8, bytes.length);

        ByteBuffer buf = ByteBuffer.wrap(bytes, dataOffset, bytes.length - dataOffset)
            .order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(1.0, buf.getDouble(), 0.0);
        assertEquals(0.5, buf.getDouble(), 0.0);
        // skip to last sample: remaining 10 doubles after the first two → index (1,2,1)
        buf.position(dataOffset + (1 * 3 * 2 + 2 * 2 + 1) * 8);
        assertEquals(-2.25, buf.getDouble(), 0.0);
    }

    @Test
    void writeArrayRoundTripsFlatLayout()
        throws IOException
    {
        double[][][][] data = new double[][][][] {
            {
                {{0.0, 1.0, 2.0}, {3.0, 4.0, 5.0}}
            }
        };
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        NpyWriter.writeArray(baos, data);
        byte[] bytes = baos.toByteArray();
        int headerLen = (bytes[8] & 0xff) | ((bytes[9] & 0xff) << 8);
        ByteBuffer buf = ByteBuffer.wrap(bytes, 10 + headerLen, 2 * 3 * 8)
            .order(ByteOrder.LITTLE_ENDIAN);
        double[] flat = new double[6];
        buf.asDoubleBuffer().get(flat);
        assertArrayEquals(new double[] {0.0, 1.0, 2.0, 3.0, 4.0, 5.0}, flat);
    }
}
