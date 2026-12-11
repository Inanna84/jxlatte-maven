package com.traneptora.jxlatte;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks the decoded sample values of images with float samples. The samples were made with the
 * libjxl 0.11.2 encoder API:
 * <ul>
 * <li>{@code float16-lossless.jxl}: 8x2, lossless, RGB with 16-bit floats (5 exponent bits). Pixel
 * {@code i} (row by row) is {@code R = VALUES[i]}, {@code G = -VALUES[i]},
 * {@code B = VALUES[(i + 1) % 16]}.</li>
 * <li>{@code float32-alpha-vardct.jxl}, {@code float32-alpha-vardct-gray.jxl}: 64x48, lossy (VarDCT)
 * RGB or grayscale with 8-bit integer samples, and a lossless alpha channel with 32-bit floats that
 * is {@code x / 63} in column {@code x}.</li>
 * </ul>
 */
class FloatSamplesIT
{

    /**
     * All exactly representable as 16-bit floats, including subnormals and the largest normal. There
     * are no subnormals of at least 2^-15: libjxl 0.11.2 encodes them wrongly (fixed in libjxl 0.12.0).
     */
    private static final float[] VALUES = {0f, 1f, 0.5f, 2f, -1f, 0.25f, 1000f, 65504f, -0f, 3f, -0.5f,
        1.5f, 0x1p-24f, 0x1p-14f, 511 * 0x1p-24f, -100f};

    private static JXLImage decode(String sampleName)
        throws IOException
    {
        String resource = "/samples/" + sampleName;
        try (InputStream in = FloatSamplesIT.class.getResourceAsStream(resource)) {
            assertNotNull(in, "missing classpath resource " + resource);
            try (JXLDecoder decoder = new JXLDecoder(in)) {
                JXLImage image = decoder.decode();
                assertNotNull(image);
                return image;
            }
        }
    }

    @Test
    void float16Lossless()
        throws IOException
    {
        JXLImage image = decode("float16-lossless.jxl");
        assertEquals(8, image.getWidth());
        assertEquals(2, image.getHeight());
        float[][][] rgb = new float[3][][];
        for (int c = 0; c < 3; c++)
            rgb[c] = image.getBuffer(false)[c].getFloatBuffer();
        for (int y = 0; y < 2; y++) {
            for (int x = 0; x < 8; x++) {
                int i = y * 8 + x;
                String at = " at (" + x + ", " + y + ")";
                assertEquals(VALUES[i], rgb[0][y][x], "R" + at);
                assertEquals(-VALUES[i], rgb[1][y][x], "G" + at);
                assertEquals(VALUES[(i + 1) % VALUES.length], rgb[2][y][x], "B" + at);
            }
        }
    }

    /**
     * In VarDCT frames the modular buffer holds only the extra channels, and the frame has three
     * color channels even if the image is grayscale.
     */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"float32-alpha-vardct.jxl", "float32-alpha-vardct-gray.jxl"})
    void float32AlphaInVarDCTFrame(String sampleName)
        throws IOException
    {
        JXLImage image = decode(sampleName);
        assertTrue(image.hasAlpha());
        float[][] alpha = image.getBuffer(false)[image.getColorChannelCount() + image.getAlphaIndex()]
            .getFloatBuffer();
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++)
                assertEquals(x / 63f, alpha[y][x], 1e-6f, "alpha at (" + x + ", " + y + ")");
        }
    }
}
