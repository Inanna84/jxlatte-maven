package com.traneptora.jxlatte.color;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ColorManagementTest {

    private static final double EPS = 1e-5;

    @Test
    void transferFunctionsRoundTrip() {
        TransferFunction[] display = new TransferFunction[]{
                TransferFunction.TF_LINEAR,
                TransferFunction.TF_SRGB,
                TransferFunction.TF_BT709,
                TransferFunction.TF_DCI,
                new GammaTransferFunction(10_000_000) // gamma = 1.0
        };
        double[] samples = new double[]{0.0, 0.01, 0.18, 0.5, 0.75, 1.0};
        for (TransferFunction tf : display) {
            for (double x : samples) {
                double y = tf.fromLinear(x);
                double back = tf.toLinear(y);
                assertEquals(x, back, 2e-3, () -> tf + " @" + x);
                assertEquals((float) back, tf.toLinearF((float) y), 2e-3f);
            }
        }
        // PQ formulas are for a different domain; just exercise both directions
        double encoded = TransferFunction.TF_PQ.fromLinear(0.5);
        assertTrue(encoded > 0 && encoded < 1);
        assertTrue(TransferFunction.TF_PQ.toLinear(encoded) >= 0);
        assertTrue(TransferFunction.TF_PQ.fromLinearF(0.5f) > 0f);
    }

    @Test
    void srgbBranchesAndOps() {
        TransferFunction srgb = TransferFunction.TF_SRGB;
        // linear segment
        assertTrue(srgb.fromLinear(0.001) < 0.02);
        assertTrue(srgb.toLinear(0.02) < 0.003);
        // power segment
        assertTrue(srgb.fromLinear(0.5) > 0.5);
        assertEquals(0.5f, srgb.toLinearFloatOp().applyAsFloat(srgb.fromLinearF(0.5f)), 2e-3f);
    }

    @Test
    void getTransferFunctionSelectors() {
        assertEquals(TransferFunction.TF_LINEAR, ColorManagement.getTransferFunction(ColorFlags.TF_LINEAR));
        assertEquals(TransferFunction.TF_SRGB, ColorManagement.getTransferFunction(ColorFlags.TF_SRGB));
        assertEquals(TransferFunction.TF_PQ, ColorManagement.getTransferFunction(ColorFlags.TF_PQ));
        assertEquals(TransferFunction.TF_BT709, ColorManagement.getTransferFunction(ColorFlags.TF_BT709));
        assertEquals(TransferFunction.TF_DCI, ColorManagement.getTransferFunction(ColorFlags.TF_DCI));
        assertThrows(UnsupportedOperationException.class,
                () -> ColorManagement.getTransferFunction(ColorFlags.TF_HLG));
        assertThrows(IllegalArgumentException.class,
                () -> ColorManagement.getTransferFunction(ColorFlags.TF_UNKNOWN));
        TransferFunction gamma = ColorManagement.getTransferFunction(10_000_000);
        assertTrue(gamma instanceof GammaTransferFunction);
        assertEquals(0.5, gamma.toLinear(gamma.fromLinear(0.5)), 1e-4);
    }

    @Test
    void primariesWhitePointsAndConversion() {
        assertNotNull(ColorManagement.getPrimaries(ColorFlags.PRI_SRGB));
        assertNotNull(ColorManagement.getWhitePoint(ColorFlags.WP_D65));
        assertEquals(ColorFlags.PRI_SRGB,
                ColorManagement.getPrimaries(ColorManagement.PRI_SRGB));
        assertEquals(ColorFlags.WP_D65,
                ColorManagement.getWhitePoint(ColorManagement.WP_D65));

        float[][] id = ColorManagement.getConversionMatrix(
                ColorManagement.PRI_SRGB, ColorManagement.WP_D65,
                ColorManagement.PRI_SRGB, ColorManagement.WP_D65);
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                assertEquals(i == j ? 1.0 : 0.0, id[i][j], EPS);
            }
        }

        float[][] toD50 = ColorManagement.primariesToXYZD50(ColorManagement.PRI_SRGB, ColorManagement.WP_D65);
        assertNotNull(toD50);
        assertEquals(3, toD50.length);
    }
}
