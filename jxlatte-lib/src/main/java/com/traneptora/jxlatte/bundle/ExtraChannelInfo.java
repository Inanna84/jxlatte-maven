package com.traneptora.jxlatte.bundle;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import com.traneptora.jxlatte.io.Bitreader;
import com.traneptora.jxlatte.io.InvalidBitstreamException;

public class ExtraChannelInfo
{
    public final int type;
    public final BitDepthHeader bitDepth;
    public final int dimShift;
    public final String name;
    public final boolean alphaAssociated;
    public final float red, green, blue, solidity;
    public final int cfaIndex;

    public ExtraChannelInfo(Bitreader reader)
        throws IOException
    {
        boolean d_alpha = reader.readBool();
        if (!d_alpha) {
            this.type = reader.readEnum();
            if (!ExtraChannelType.validate(this.type)) {
                throw new InvalidBitstreamException("Illegal extra channel type");
            }
            this.bitDepth = new BitDepthHeader(reader);
            this.dimShift = reader.readU32(0, 0, 3, 0, 4, 0, 1, 3);
            int nameLen = reader.readU32(0, 0, 0, 4, 16, 5, 48, 10);
            byte[] nameBuffer = new byte[nameLen];
            // because we have no byte-alignment guarantee we can't be more efficient
            for (int i = 0; i < nameLen; i++) {
                nameBuffer[i] = (byte)reader.readBits(8);
            }
            // by spec, this name buffer is always UTF-8
            this.name = new String(nameBuffer, StandardCharsets.UTF_8);
            // take advantage of lazy &&
            this.alphaAssociated = (this.type == ExtraChannelType.ALPHA) && reader.readBool();
        } else {
            this.type = ExtraChannelType.ALPHA;
            this.bitDepth = new BitDepthHeader();
            this.dimShift = 0;
            this.name = "";
            this.alphaAssociated = false;
        }

        if (this.type == ExtraChannelType.SPOT_COLOR) {
            this.red = reader.readF16();
            this.green = reader.readF16();
            this.blue = reader.readF16();
            this.solidity = reader.readF16();
        } else {
            this.red = 0;
            this.green = 0;
            this.blue = 0;
            this.solidity = 0;
        }

        if (this.type == ExtraChannelType.COLOR_FILTER_ARRAY) {
            this.cfaIndex = reader.readU32(1, 0, 0, 2, 3, 4, 19, 8);
        } else {
            this.cfaIndex = 1;
        }
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(this.type, this.bitDepth, this.dimShift, this.name, this.alphaAssociated, this.red,
            this.green, this.blue, this.solidity, this.cfaIndex);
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
        ExtraChannelInfo other = (ExtraChannelInfo)obj;
        return this.type == other.type && Objects.equals(this.bitDepth, other.bitDepth)
            && this.dimShift == other.dimShift
            && Objects.equals(this.name, other.name) && this.alphaAssociated == other.alphaAssociated
            && Float.floatToIntBits(this.red) == Float.floatToIntBits(other.red)
            && Float.floatToIntBits(this.green) == Float.floatToIntBits(other.green)
            && Float.floatToIntBits(this.blue) == Float.floatToIntBits(other.blue)
            && Float.floatToIntBits(this.solidity) == Float.floatToIntBits(other.solidity)
            && this.cfaIndex == other.cfaIndex;
    }

    @Override
    public String toString()
    {
        return "ExtraChannelInfo [type=" + this.type + ", bitDepth=" + this.bitDepth + ", dimShift=" + this.dimShift
            + ", name=" + this.name
            + ", alphaAssociated=" + this.alphaAssociated + ", red=" + this.red + ", green=" + this.green + ", blue="
            + this.blue
            + ", solidity=" + this.solidity + ", cfaIndex=" + this.cfaIndex + "]";
    }
}
