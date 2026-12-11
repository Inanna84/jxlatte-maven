package com.traneptora.jxlatte.color;

import java.io.Serializable;
import java.util.Objects;

public class CIEPrimaries
    implements Serializable
{

    private static final long serialVersionUID = 0x6762b5289c3e8a58L;

    public final CIEXY red;
    public final CIEXY green;
    public final CIEXY blue;

    public CIEPrimaries(CIEXY red, CIEXY green, CIEXY blue)
    {
        this.red = red;
        this.green = green;
        this.blue = blue;
    }

    public boolean matches(CIEPrimaries primaries)
    {
        return this.red.matches(primaries.red) && this.green.matches(primaries.green)
            && this.blue.matches(primaries.blue);
    }

    public static boolean matches(CIEPrimaries a, CIEPrimaries b)
    {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return a.matches(b);
    }

    @Override
    public String toString()
    {
        return String.format("CIEPrimaries [red=%s, green=%s, blue=%s]", this.red, this.green, this.blue);
    }

    @Override
    public boolean equals(Object another)
    {
        if (another == null || !another.getClass().equals(this.getClass())) {
            return false;
        }
        CIEPrimaries other = (CIEPrimaries)another;
        return Objects.equals(this.red, other.red) && Objects.equals(this.green, other.green) &&
            Objects.equals(this.blue, other.blue);
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(this.red, this.green, this.blue);
    }
}
