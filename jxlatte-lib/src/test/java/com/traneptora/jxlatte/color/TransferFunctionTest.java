package com.traneptora.jxlatte.color;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

class TransferFunctionTest
{

    private static final TransferFunction PQ = TransferFunction.TF_PQ;

    /*
     * Reference values computed with the closed-form SMPTE ST 2084 formulas
     * (as in libjxl's scalar TF_PQ_Base with intensity target 10000).
     */
    private static final double[][] PQ_ENCODED_TO_LINEAR = {
        {0.1, 3.245655915e-05},
        {0.25, 5.154176010e-04},
        {0.5, 9.224570899e-03},
        {0.75, 9.833778556e-02},
        {0.9, 3.905644653e-01},
        {1.0, 1.0},
    };

    private static final double[][] PQ_LINEAR_TO_ENCODED = {
        {1e-9, 4.317824423e-04},
        {1e-4, 1.499457321e-01},
        {0.01, 5.080784215e-01},
        {0.1, 7.518270962e-01},
        {1.0, 1.0},
    };

    private static void assertRelative(double expected, double actual, String message)
    {
        assertEquals(expected, actual, Math.abs(expected) * 1e-8, message);
    }

    @Test
    void pqToLinearMatchesReference()
    {
        for (double[] p : PQ_ENCODED_TO_LINEAR)
            assertRelative(p[1], PQ.toLinear(p[0]), "toLinear(" + p[0] + ")");
    }

    @Test
    void pqFromLinearMatchesReference()
    {
        for (double[] p : PQ_LINEAR_TO_ENCODED)
            assertRelative(p[1], PQ.fromLinear(p[0]), "fromLinear(" + p[0] + ")");
    }

    @Test
    void pqZeroMapsToZero()
    {
        assertEquals(0D, PQ.fromLinear(0D));
        assertEquals(0D, PQ.toLinear(0D));
    }

    @Test
    void pqBelowBlackLevelIsZero()
    {
        // encoded values with e^(1/m2) <= c1 are clamped to 0 by the EOTF
        assertEquals(0D, PQ.toLinear(1e-7));
    }

    @Test
    void pqRoundTrip()
    {
        for (int i = 1; i <= 1000; i++) {
            double e = i / 1000D;
            double linear = PQ.toLinear(e);
            if (linear > 0D)
                assertEquals(e, PQ.fromLinear(linear), 1e-12, "e=" + e);
        }
        for (double linear : new double[] {1e-9, 1e-6, 1e-3, 0.18, 0.5, 1.0}) {
            assertRelative(linear, PQ.toLinear(PQ.fromLinear(linear)), "linear=" + linear);
        }
    }

    @Test
    void pqMirrorsNegativeInputs()
    {
        double[] inputs = {1e-9, 3e-9, 5e-9, 1e-8, 2e-8, 1e-6, 1e-3, 0.01, 0.1, 0.5, 1.0};
        for (double x : inputs) {
            double from = PQ.fromLinear(-x);
            assertFalse(Double.isNaN(from), "fromLinear(" + -x + ") is NaN");
            assertEquals(-PQ.fromLinear(x), from, "fromLinear(" + -x + ")");
            double to = PQ.toLinear(-x);
            assertFalse(Double.isNaN(to), "toLinear(" + -x + ") is NaN");
            assertEquals(-PQ.toLinear(x), to, "toLinear(" + -x + ")");
        }
        // negative values survive a round trip instead of being clamped
        assertRelative(-0.01, PQ.toLinear(PQ.fromLinear(-0.01)), "round trip -0.01");
    }

    @Test
    void pqFloatVariantsMirrorNegativeInputs()
    {
        float from = PQ.fromLinearF(-0.01f);
        assertEquals(-PQ.fromLinearF(0.01f), from);
        assertEquals(-PQ.toLinearF(0.5f), PQ.toLinearF(-0.5f));
    }
}
