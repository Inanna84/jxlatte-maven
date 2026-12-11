package com.traneptora.jxlatte.frame.modular;

import java.io.IOException;
import java.util.Arrays;

import com.traneptora.jxlatte.io.Bitreader;

public class TransformInfo
{
    public static final int RCT = 0;
    public static final int PALETTE = 1;
    public static final int SQUEEZE = 2;

    public final int tr;
    public final int beginC;
    public final int rctType;
    public final int numC;
    public final int nbColors;
    public final int nbDeltas;
    public final int dPred;
    public final SqueezeParam[] sp;

    public TransformInfo(Bitreader reader)
        throws IOException
    {
        this.tr = reader.readBits(2);
        if (this.tr != SQUEEZE) {
            this.beginC = reader.readU32(0, 3, 8, 6, 72, 10, 1096, 13);
        } else {
            this.beginC = 0;
        }
        if (this.tr == RCT) {
            this.rctType = reader.readU32(6, 0, 0, 2, 2, 4, 10, 6);
        } else {
            this.rctType = 0;
        }
        if (this.tr == PALETTE) {
            this.numC = reader.readU32(1, 0, 3, 0, 4, 0, 1, 13);
            this.nbColors = reader.readU32(0, 8, 256, 10, 1280, 12, 5376, 16);
            this.nbDeltas = reader.readU32(0, 0, 1, 8, 257, 10, 1281, 16);
            this.dPred = reader.readBits(4);
        } else {
            this.numC = this.nbColors = this.nbDeltas = this.dPred = 0;
        }
        if (this.tr == SQUEEZE) {
            int numSq = reader.readU32(0, 0, 1, 4, 9, 6, 41, 8);
            this.sp = new SqueezeParam[numSq];
            for (int i = 0; i < numSq; i++) {
                this.sp[i] = new SqueezeParam(reader);
            }
        } else {
            this.sp = null;
        }
    }

    @Override
    public String toString()
    {
        String trtype;
        switch (this.tr) {
            case RCT:
                trtype = "RCT";
                break;

            case PALETTE:
                trtype = "palette";
                break;

            case SQUEEZE:
                trtype = "squeeze";
                break;

            default:
                trtype = "???";
        }
        return String.format(
            "TransformInfo [tr=%s, beginC=%s, rctType=%s, numC=%s, nbColors=%s, nbDeltas=%s, dPred=%s, sp=%s]",
            trtype, this.beginC, this.rctType, this.numC, this.nbColors, this.nbDeltas, this.dPred,
            Arrays.toString(this.sp));
    }
}
