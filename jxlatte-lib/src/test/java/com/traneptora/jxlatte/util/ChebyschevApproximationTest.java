package com.traneptora.jxlatte.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ChebyschevApproximationTest
{

    @Test
    void approximatesQuadratic()
    {
        ChebyschevApproximation approx = new ChebyschevApproximation(0f, 1f, 8, x -> x * x);
        for (float x = 0f; x <= 1f; x += 0.125f) {
            assertEquals(x * x, approx.applyAsFloat(x), 1e-3f);
        }
    }

    @Test
    void approximatesSineOnInterval()
    {
        ChebyschevApproximation approx = new ChebyschevApproximation(0f, (float)Math.PI, 16,
            x -> (float)Math.sin(x));
        for (int i = 0; i <= 8; i++) {
            float x = (float)(Math.PI * i / 8.0);
            assertEquals(Math.sin(x), approx.applyAsFloat(x), 1e-3);
        }
    }
}
