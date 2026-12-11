package com.traneptora.jxlatte.color;

import java.io.IOException;

import com.traneptora.jxlatte.io.Bitreader;
import com.traneptora.jxlatte.io.InvalidBitstreamException;

public class ColorEncodingBundle
{
    public final boolean useIccProfile;
    public final int colorEncoding;
    public final int whitePoint;
    public final CIEXY white;
    public final int primaries;
    public final CIEPrimaries prim;
    public final int tf;
    public final int renderingIntent;

    public ColorEncodingBundle()
    {
        this.useIccProfile = false;
        this.colorEncoding = ColorFlags.CE_RGB;
        this.whitePoint = ColorFlags.WP_D65;
        this.white = ColorFlags.getWhitePoint(this.whitePoint);
        this.primaries = ColorFlags.PRI_SRGB;
        this.prim = ColorFlags.getPrimaries(this.primaries);
        this.tf = ColorFlags.TF_SRGB;
        this.renderingIntent = ColorFlags.RI_RELATIVE;
    }

    public ColorEncodingBundle(Bitreader reader)
        throws IOException
    {
        boolean allDefault = reader.readBool();
        this.useIccProfile = allDefault ? false : reader.readBool();
        if (!allDefault) {
            this.colorEncoding = reader.readEnum();
        } else {
            this.colorEncoding = ColorFlags.CE_RGB;
        }
        if (!ColorFlags.validateColorEncoding(this.colorEncoding)) {
            throw new InvalidBitstreamException("Invalid ColorSpace enum");
        }
        if (!allDefault && !this.useIccProfile && this.colorEncoding != ColorFlags.CE_XYB) {
            this.whitePoint = reader.readEnum();
        } else {
            this.whitePoint = ColorFlags.WP_D65;
        }
        if (!ColorFlags.validateWhitePoint(this.whitePoint)) {
            throw new InvalidBitstreamException("Invalid WhitePoint enum");
        }
        if (this.whitePoint == ColorFlags.WP_CUSTOM) {
            this.white = CIEXY.readCustom(reader);
        } else {
            this.white = ColorFlags.getWhitePoint(this.whitePoint);
        }
        if (!allDefault && !this.useIccProfile && this.colorEncoding != ColorFlags.CE_XYB
            && this.colorEncoding != ColorFlags.CE_GRAY) {
            this.primaries = reader.readEnum();
        } else {
            this.primaries = ColorFlags.PRI_SRGB;
        }
        if (!ColorFlags.validatePrimaries(this.primaries)) {
            throw new InvalidBitstreamException("Invalid Primaries enum");
        }
        if (this.primaries == ColorFlags.PRI_CUSTOM) {
            CIEXY pRed = CIEXY.readCustom(reader);
            CIEXY pGreen = CIEXY.readCustom(reader);
            CIEXY pBlue = CIEXY.readCustom(reader);
            this.prim = new CIEPrimaries(pRed, pGreen, pBlue);
        } else {
            this.prim = ColorFlags.getPrimaries(this.primaries);
        }
        if (!allDefault && !this.useIccProfile) {
            boolean useGamma = reader.readBool();
            if (useGamma) {
                this.tf = reader.readBits(24);
            } else {
                this.tf = (1 << 24) + reader.readEnum();
            }
            if (!ColorFlags.validateTransfer(this.tf)) {
                throw new InvalidBitstreamException("Illegal transfer function");
            }
            this.renderingIntent = reader.readEnum();
            if (!ColorFlags.validateRenderingIntent(this.renderingIntent)) {
                throw new InvalidBitstreamException("Invalid RenderingIntent enum");
            }
        } else {
            this.tf = ColorFlags.TF_SRGB;
            this.renderingIntent = ColorFlags.RI_RELATIVE;
        }
    }

    @Override
    public String toString()
    {
        return String.format(
            "ColorEncodingBundle [useIccProfile=%s, colorEncoding=%s, whitePoint=%s, white=%s, primaries=%s, prim=%s, tf=%s, renderingIntent=%s]",
            this.useIccProfile, this.colorEncoding, this.whitePoint, this.white, this.primaries, this.prim, this.tf,
            this.renderingIntent);
    }

}
