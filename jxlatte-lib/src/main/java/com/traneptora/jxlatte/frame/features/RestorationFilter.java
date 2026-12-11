package com.traneptora.jxlatte.frame.features;

import java.io.IOException;
import java.util.Arrays;

import com.traneptora.jxlatte.bundle.Extensions;
import com.traneptora.jxlatte.frame.FrameFlags;
import com.traneptora.jxlatte.io.Bitreader;

public class RestorationFilter
{

    public final boolean gab;
    public final boolean customGab;
    public final float[] gab1Weights = new float[] {0.115169525f, 0.115169525f, 0.115169525f};
    public final float[] gab2Weights = new float[] {0.061248592f, 0.061248592f, 0.061248592f};
    public final int epfIterations;
    public final boolean epfSharpCustom;
    public final float[] epfSharpLut = new float[] {0f, 1f / 7f, 2f / 7f, 3f / 7f, 4f / 7f, 5f / 7f, 6f / 7f, 1f};
    public final boolean epfWeightCustom;
    public final float[] epfChannelScale = new float[] {40.0f, 5.0f, 3.5f};
    public final boolean epfSigmaCustom;
    public final float epfQuantMul;
    public final float epfPass0SigmaScale;
    public final float epfPass2SigmaScale;
    public final float epfBorderSadMul;
    public final float epfSigmaForModular;
    public final Extensions extensions;

    public RestorationFilter()
    {
        this.gab = true;
        this.customGab = false;
        this.epfIterations = 2;
        this.epfSharpCustom = false;
        this.epfWeightCustom = false;
        this.epfSigmaCustom = false;
        this.epfQuantMul = 0.46f;
        this.epfPass0SigmaScale = 0.9f;
        this.epfPass2SigmaScale = 6.5f;
        this.epfBorderSadMul = 2f / 3f;
        this.epfSigmaForModular = 1.0f;
        this.extensions = new Extensions();
        for (int i = 0; i < 8; i++) {
            this.epfSharpLut[i] *= this.epfQuantMul;
        }
    }

    public RestorationFilter(Bitreader reader, int encoding)
        throws IOException
    {
        boolean allDefault = reader.readBool();
        this.gab = allDefault ? true : reader.readBool();
        this.customGab = !allDefault && this.gab ? reader.readBool() : false;
        if (this.customGab) {
            for (int i = 0; i < 3; i++) {
                this.gab1Weights[i] = reader.readF16();
                this.gab2Weights[i] = reader.readF16();
            }
        }
        this.epfIterations = allDefault ? 2 : reader.readBits(2);
        this.epfSharpCustom =
            !allDefault && this.epfIterations > 0 && encoding == FrameFlags.VARDCT ? reader.readBool() : false;
        if (this.epfSharpCustom) {
            for (int i = 0; i < this.epfSharpLut.length; i++) {
                this.epfSharpLut[i] = reader.readF16();
            }
        }
        this.epfWeightCustom = !allDefault && this.epfIterations > 0 ? reader.readBool() : false;
        if (this.epfWeightCustom) {
            for (int i = 0; i < this.epfChannelScale.length; i++) {
                this.epfChannelScale[i] = reader.readF16();
            }
            reader.readBits(32); // ok
        }
        this.epfSigmaCustom = !allDefault && this.epfIterations > 0 ? reader.readBool() : false;
        this.epfQuantMul = this.epfSigmaCustom && encoding == FrameFlags.VARDCT ? reader.readF16() : 0.46f;
        this.epfPass0SigmaScale = this.epfSigmaCustom ? reader.readF16() : 0.9f;
        this.epfPass2SigmaScale = this.epfSigmaCustom ? reader.readF16() : 6.5f;
        this.epfBorderSadMul = this.epfSigmaCustom ? reader.readF16() : 2f / 3f;
        this.epfSigmaForModular = !allDefault && this.epfIterations > 0 && encoding == FrameFlags.MODULAR
            ? reader.readF16() : 1.0f;
        this.extensions = allDefault ? new Extensions() : Extensions.readExtensions(reader);
        for (int i = 0; i < 8; i++) {
            this.epfSharpLut[i] *= this.epfQuantMul;
        }
    }

    @Override
    public String toString()
    {
        return String.format(
            "RestorationFilter [gab=%s, customGab=%s, gab1Weights=%s, gab2Weights=%s, epfIterations=%s, epfSharpCustom=%s, epfSharpLut=%s, epfWeightCustom=%s, epfChannelScale=%s, epfSigmaCustom=%s, epfQuantMul=%s, epfPass0SigmaScale=%s, epfPass2SigmaScale=%s, epfBorderSadMul=%s, epfSigmaForModular=%s, extensions=%s]",
            this.gab, this.customGab, Arrays.toString(this.gab1Weights), Arrays.toString(this.gab2Weights),
            this.epfIterations,
            this.epfSharpCustom, Arrays.toString(this.epfSharpLut), this.epfWeightCustom,
            Arrays.toString(this.epfChannelScale),
            this.epfSigmaCustom, this.epfQuantMul, this.epfPass0SigmaScale, this.epfPass2SigmaScale,
            this.epfBorderSadMul,
            this.epfSigmaForModular, this.extensions);
    }
}
