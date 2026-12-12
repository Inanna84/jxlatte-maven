package com.traneptora.jxlatte;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.traneptora.jxlatte.color.ColorFlags;
import com.traneptora.jxlatte.color.TransferFunction;
import com.traneptora.jxlatte.util.ImageBuffer;

class JXLImageApiIT
{

    private static JXLImage art;

    @BeforeAll
    static void decodeArt()
        throws IOException
    {
        try (InputStream in = JXLImageApiIT.class.getResourceAsStream("/samples/art.jxl")) {
            assertNotNull(in);
            try (JXLDecoder decoder = new JXLDecoder(in)) {
                art = decoder.decode();
            }
        }
    }

    @Test
    void basicMetadataAndBuffers()
    {
        assertEquals(128, art.getWidth());
        assertEquals(128, art.getHeight());
        assertEquals(3, art.getColorChannelCount());
        assertFalse(art.isHDR());
        assertNotNull(art.getHeader());
        assertNotNull(art.getCIEPrimaries());
        assertNotNull(art.getCIEWhitePoint());

        ImageBuffer[] copied = art.getBuffer(true);
        ImageBuffer[] shared = art.getBuffer(false);
        assertNotSame(copied[0], shared[0]);
        assertSame(art.getBuffer(false)[0], shared[0]);
    }

    @Test
    void transformAndTransferKeepSize()
    {
        JXLImage same = art.transform(art.getPrimaries(), art.getWhitePoint(),
            art.getTransfer(), JXLOptions.PEAK_DETECT_OFF);
        assertSame(art, same); // no-op when transfer matches after primaries match path

        JXLImage linear = art.transfer(ColorFlags.TF_LINEAR, JXLOptions.PEAK_DETECT_OFF);
        assertEquals(ColorFlags.TF_LINEAR, linear.getTransfer());
        assertEquals(art.getWidth(), linear.getWidth());
        assertEquals(art.getHeight(), linear.getHeight());

        JXLImage srgb = linear.transfer(ColorFlags.TF_SRGB, JXLOptions.PEAK_DETECT_OFF);
        assertEquals(ColorFlags.TF_SRGB, srgb.getTransfer());

        JXLImage tone = art.toneMap(ColorFlags.PRI_BT2100, ColorFlags.WP_D65);
        assertEquals(art.getWidth(), tone.getWidth());
        assertTrue(tone.getColorChannelCount() >= 1);
    }

    /** lenna.jxl is XYB, so it is decoded to linear light and transfer() starts from an already linear image. */
    @Test
    void transferDoesNotModifyLinearImage()
        throws IOException
    {
        JXLImage lenna = decode("lenna.jxl");
        assertEquals(ColorFlags.TF_LINEAR, lenna.getTransfer());
        ImageBuffer[] before = lenna.getBuffer(true);

        JXLImage srgb = lenna.transfer(ColorFlags.TF_SRGB, JXLOptions.PEAK_DETECT_OFF);

        assertNotSame(lenna, srgb);
        assertEquals(ColorFlags.TF_SRGB, srgb.getTransfer());
        assertEquals(ColorFlags.TF_LINEAR, lenna.getTransfer(), "transfer of the source image");
        assertSamePixels(before, lenna.getBuffer(false), "source image");
    }

    /**
     * linear16-lossless.jxl is a lossless 16-bit image tagged with a linear transfer function, so transfer() gets
     * integer samples that it must normalize by 2^16 - 1.
     */
    @Test
    void transferNormalizesLinearIntegerSamples()
        throws IOException
    {
        JXLImage linear = decode("linear16-lossless.jxl");
        assertEquals(ColorFlags.TF_LINEAR, linear.getTransfer());
        assertTrue(linear.getBuffer(false)[0].isInt(), "integer samples");
        int[][][] samples = new int[3][][];
        for (int c = 0; c < 3; c++)
            samples[c] = linear.getBuffer(true)[c].getIntBuffer();

        JXLImage srgb = linear.transfer(ColorFlags.TF_SRGB, JXLOptions.PEAK_DETECT_OFF);

        ImageBuffer[] buffers = srgb.getBuffer(false);
        for (int c = 0; c < 3; c++) {
            float[][] actual = buffers[c].getFloatBuffer();
            for (int y = 0; y < linear.getHeight(); y++) {
                for (int x = 0; x < linear.getWidth(); x++) {
                    double expected = TransferFunction.TF_SRGB.fromLinear(samples[c][y][x] / 65535D);
                    assertEquals(expected, actual[y][x], 1e-5, "sample (" + x + ", " + y + ") of channel " + c);
                }
            }
        }
    }

    /**
     * The frames of animation-icos4d.jxl blend onto the previous canvas. Changing a returned frame, directly or
     * through transfer(), must not change the frames decoded after it.
     */
    @Test
    void changingAnimationFrameDoesNotAffectFollowingFrames()
        throws IOException
    {
        final int frames = 6;
        ImageBuffer[][] expected = decodeFrames("animation-icos4d.jxl", frames, false);
        ImageBuffer[][] actual = decodeFrames("animation-icos4d.jxl", frames, true);
        for (int f = 0; f < frames; f++)
            assertSamePixels(expected[f], actual[f], "frame " + f);
    }

    /** Decodes the first frames; with tamper, overwrites each returned frame after copying it. */
    private static ImageBuffer[][] decodeFrames(String sampleName, int frames, boolean tamper)
        throws IOException
    {
        ImageBuffer[][] result = new ImageBuffer[frames][];
        try (InputStream in = JXLImageApiIT.class.getResourceAsStream("/samples/" + sampleName)) {
            assertNotNull(in);
            try (JXLDecoder decoder = new JXLDecoder(in)) {
                for (int f = 0; f < frames; f++) {
                    JXLImage frame = decoder.decode();
                    assertNotNull(frame, "frame " + f);
                    result[f] = frame.getBuffer(true);
                    if (tamper) {
                        frame.transfer(ColorFlags.TF_SRGB, JXLOptions.PEAK_DETECT_OFF);
                        for (ImageBuffer buffer : frame.getBuffer(false)) {
                            if (buffer.isInt()) {
                                for (int[] row : buffer.getIntBuffer())
                                    Arrays.fill(row, 0);
                            } else {
                                for (float[] row : buffer.getFloatBuffer())
                                    Arrays.fill(row, 0.5f);
                            }
                        }
                    }
                }
            }
        }
        return result;
    }

    private static void assertSamePixels(ImageBuffer[] expected, ImageBuffer[] actual, String what)
    {
        assertEquals(expected.length, actual.length, what + ": buffer count");
        for (int c = 0; c < expected.length; c++) {
            assertEquals(expected[c].getType(), actual[c].getType(), what + ": buffer type of channel " + c);
            assertTrue(Arrays.deepEquals(expected[c].getBackingBuffer(), actual[c].getBackingBuffer()),
                what + ": pixels of channel " + c);
        }
    }

    private static JXLImage decode(String sampleName)
        throws IOException
    {
        try (InputStream in = JXLImageApiIT.class.getResourceAsStream("/samples/" + sampleName)) {
            assertNotNull(in, "missing classpath resource /samples/" + sampleName);
            try (JXLDecoder decoder = new JXLDecoder(in)) {
                return decoder.decode();
            }
        }
    }

    @Test
    void hdrSampleTagged()
        throws IOException
    {
        try (InputStream in = JXLImageApiIT.class.getResourceAsStream("/samples/sollevante-hdr.jxl")) {
            assertNotNull(in);
            try (JXLDecoder decoder = new JXLDecoder(in)) {
                JXLImage hdr = decoder.decode();
                assertTrue(hdr.isHDR());
                assertEquals(ColorFlags.TF_PQ, hdr.getTaggedTransfer());
            }
        }
    }
}
