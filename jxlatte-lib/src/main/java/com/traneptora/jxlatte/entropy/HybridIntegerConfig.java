package com.traneptora.jxlatte.entropy;

import java.io.IOException;
import java.util.Objects;

import com.traneptora.jxlatte.io.Bitreader;
import com.traneptora.jxlatte.io.InvalidBitstreamException;
import com.traneptora.jxlatte.util.MathHelper;

public class HybridIntegerConfig
{
    public final int splitExponent;
    public final int msbInToken;
    public final int lsbInToken;

    public HybridIntegerConfig(int splitExponent, int msbInToken, int lsbInToken)
    {
        this.splitExponent = splitExponent;
        this.msbInToken = msbInToken;
        this.lsbInToken = lsbInToken;
    }

    public HybridIntegerConfig(Bitreader reader, int logAlphabetSize)
        throws IOException
    {
        this.splitExponent = reader.readBits(MathHelper.ceilLog1p(logAlphabetSize));
        if (this.splitExponent == logAlphabetSize) {
            this.msbInToken = this.lsbInToken = 0;
            return;
        }
        this.msbInToken = reader.readBits(MathHelper.ceilLog1p(this.splitExponent));
        if (this.msbInToken > this.splitExponent) {
            throw new InvalidBitstreamException("msbInToken is too large");
        }
        this.lsbInToken = reader.readBits(MathHelper.ceilLog1p(this.splitExponent - this.msbInToken));
        if (this.msbInToken + this.lsbInToken > this.splitExponent) {
            throw new InvalidBitstreamException("msbInToken + lsbInToken is too large");
        }
    }

    @Override
    public String toString()
    {
        return this.splitExponent + "-" + this.msbInToken + "-" + this.lsbInToken;
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(this.splitExponent, this.msbInToken, this.lsbInToken);
    }

    @Override
    public boolean equals(Object obj)
    {
        if (this == obj) {
            return true;
        }
        if ((obj == null) || (this.getClass() != obj.getClass())) {
            return false;
        }
        HybridIntegerConfig other = (HybridIntegerConfig)obj;
        return this.splitExponent == other.splitExponent && this.msbInToken == other.msbInToken
            && this.lsbInToken == other.lsbInToken;
    }
}
