package com.traneptora.jxlatte.color;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ColorManagementTest
{

    private static final double EPS = 1e-5;

    @Test
    void transferFunctionsRoundTrip()
    {
        TransferFunction[] display = new TransferFunction[] {
            TransferFunction.TF_LINEAR,
            TransferFunction.TF_SRGB,
            TransferFunction.TF_BT709,
            TransferFunction.TF_DCI,
            new GammaTransferFunction(10_000_000) // gamma = 1.0
        };
        double[] samples = new double[] {0.0, 0.01, 0.18, 0.5, 0.75, 1.0};
        for (TransferFunction tf : display) {
            for (double x : samples) {
                double y = tf.fromLinear(x);
                double back = tf.toLinear(y);
                assertEquals(x, back, 2e-3, () -> tf + " @" + x);
                assertEquals((float)back, tf.toLinearF((float)y), 2e-3f);
            }
        }
        // PQ formulas are for a different domain; just exercise both directions
        double encoded = TransferFunction.TF_PQ.fromLinear(0.5);
        assertTrue(encoded > 0 && encoded < 1);
        assertTrue(TransferFunction.TF_PQ.toLinear(encoded) >= 0);
        assertTrue(TransferFunction.TF_PQ.fromLinearF(0.5f) > 0f);
    }

    @Test
    void srgbBranchesAndOps()
    {
        TransferFunction srgb = TransferFunction.TF_SRGB;
        // linear segment
        assertTrue(srgb.fromLinear(0.001) < 0.02);
        assertTrue(srgb.toLinear(0.02) < 0.003);
        // power segment
        assertTrue(srgb.fromLinear(0.5) > 0.5);
        assertEquals(0.5f, srgb.toLinearFloatOp().applyAsFloat(srgb.fromLinearF(0.5f)), 2e-3f);
    }

    @Test
    void hlgMatchesLibjxlReference()
    {
        TransferFunction hlg = TransferFunction.TF_HLG;
        // Reference values from libjxl TF_HLG_Base (lib/jxl/cms/transfer_functions.h), which rounds its
        // results to float, hence the relative tolerance.
        // {linear, EncodedFromDisplay(linear)}
        double[][] fromLinear = new double[][] {
            {0.0, 0.0},
            {1e-6, 0.0017320508},
            {0.001, 0.0547722541},
            {0.01, 0.1732050776},
            {1.0 / 12.0, 0.5},
            {0.1, 0.5440894961},
            {0.18, 0.6723581553},
            {0.25, 0.7385492921},
            {0.5, 0.8716434836},
            {0.75, 0.9470986128},
            {1.0, 1.0},
            {1.5, 1.0739530325},
            {4.0, 1.2511445284},
        };
        // {encoded, DisplayFromEncoded(encoded)}
        double[][] toLinear = new double[][] {
            {0.0, 0.0},
            {0.001, 3.333333e-7},
            {0.1, 0.0033333334},
            {0.25, 0.0208333340},
            {0.5, 0.0833333358},
            {0.6, 0.1279962510},
            {0.75, 0.2649625540},
            {0.9, 0.5818375945},
            {1.0, 1.0},
            {1.1, 1.7314666510},
            {1.5, 16.0127048492},
        };
        for (double[] ref : fromLinear) {
            double x = ref[0];
            double expected = ref[1];
            assertEquals(expected, hlg.fromLinear(x), 1e-7 * Math.max(1.0, expected), () -> "fromLinear @" + x);
            assertEquals((float)expected, hlg.fromLinearF((float)x), 1e-6f, () -> "fromLinearF @" + x);
            // mirrored for negative values
            assertEquals(-hlg.fromLinear(x), hlg.fromLinear(-x), 0.0);
        }
        for (double[] ref : toLinear) {
            double x = ref[0];
            double expected = ref[1];
            assertEquals(expected, hlg.toLinear(x), 1e-7 * Math.max(1.0, expected), () -> "toLinear @" + x);
            assertEquals((float)expected, hlg.toLinearF((float)x), 1e-6f * (float)Math.max(1.0, expected),
                () -> "toLinearF @" + x);
            // mirrored for negative values
            assertEquals(-hlg.toLinear(x), hlg.toLinear(-x), 0.0);
        }
        // continuity at the sqrt/log branch points
        assertEquals(hlg.fromLinear(1.0 / 12.0), hlg.fromLinear(Math.nextUp(1.0 / 12.0)), 1e-9);
        assertEquals(hlg.toLinear(0.5), hlg.toLinear(Math.nextUp(0.5)), 1e-9);
        // round trip, including negative and above-nominal values
        for (double x = -2.0; x <= 2.0; x += 0.03125) {
            assertEquals(x, hlg.toLinear(hlg.fromLinear(x)), 1e-12, "round trip @" + x);
        }
        assertEquals(0.5f, hlg.toLinearFloatOp().applyAsFloat(hlg.fromLinearFloatOp().applyAsFloat(0.5f)), 1e-6f);
    }

    @Test
    void getTransferFunctionSelectors()
    {
        assertEquals(TransferFunction.TF_LINEAR, ColorManagement.getTransferFunction(ColorFlags.TF_LINEAR));
        assertEquals(TransferFunction.TF_SRGB, ColorManagement.getTransferFunction(ColorFlags.TF_SRGB));
        assertEquals(TransferFunction.TF_PQ, ColorManagement.getTransferFunction(ColorFlags.TF_PQ));
        assertEquals(TransferFunction.TF_BT709, ColorManagement.getTransferFunction(ColorFlags.TF_BT709));
        assertEquals(TransferFunction.TF_DCI, ColorManagement.getTransferFunction(ColorFlags.TF_DCI));
        assertEquals(TransferFunction.TF_HLG, ColorManagement.getTransferFunction(ColorFlags.TF_HLG));
        assertThrows(IllegalArgumentException.class,
            () -> ColorManagement.getTransferFunction(ColorFlags.TF_UNKNOWN));
        TransferFunction gamma = ColorManagement.getTransferFunction(10_000_000);
        assertTrue(gamma instanceof GammaTransferFunction);
        assertEquals(0.5, gamma.toLinear(gamma.fromLinear(0.5)), 1e-4);
    }

    @Test
    void primariesWhitePointsAndConversion()
    {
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
