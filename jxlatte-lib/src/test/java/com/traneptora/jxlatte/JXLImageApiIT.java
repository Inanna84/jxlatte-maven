package com.traneptora.jxlatte;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.traneptora.jxlatte.color.ColorFlags;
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
