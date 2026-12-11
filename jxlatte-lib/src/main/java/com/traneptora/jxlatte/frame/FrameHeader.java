package com.traneptora.jxlatte.frame;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.IntStream;

import com.traneptora.jxlatte.bundle.BlendingInfo;
import com.traneptora.jxlatte.bundle.Extensions;
import com.traneptora.jxlatte.bundle.ImageHeader;
import com.traneptora.jxlatte.bundle.PassesInfo;
import com.traneptora.jxlatte.frame.features.RestorationFilter;
import com.traneptora.jxlatte.io.Bitreader;
import com.traneptora.jxlatte.util.Dimension;
import com.traneptora.jxlatte.util.MathHelper;
import com.traneptora.jxlatte.util.Point;
import com.traneptora.jxlatte.util.Rectangle;

public class FrameHeader
{

    public final int type;
    public final int encoding;
    public final long flags;
    public final boolean doYCbCr;
    public final boolean isSubsampled;
    public final int[] jpegUpsamplingY;
    public final int[] jpegUpsamplingX;
    public final int upsampling;
    public final int[] ecUpsampling;
    public final int groupSizeShift;
    public final int groupDim;
    public final int lfGroupDim;
    public final int logGroupDim;
    public final int logLFGroupDim;
    public final int xqmScale;
    public final int bqmScale;
    public final PassesInfo passes;
    public final int lfLevel;
    public final boolean haveCrop;
    public Rectangle bounds;
    public final BlendingInfo blendingInfo;
    public final BlendingInfo[] ecBlendingInfo;
    public final int duration;
    public final int timecode;
    public final boolean isLast;
    public final int saveAsReference;
    public final boolean saveBeforeCT;
    public final String name;
    public final RestorationFilter restorationFilter;
    public final Extensions extensions;

    public FrameHeader(FrameHeader header)
    {
        this.type = header.type;
        this.encoding = header.encoding;
        this.flags = header.flags;
        this.doYCbCr = header.doYCbCr;
        this.jpegUpsamplingY = header.jpegUpsamplingY;
        this.jpegUpsamplingX = header.jpegUpsamplingX;
        this.upsampling = header.upsampling;
        this.ecUpsampling = header.ecUpsampling;
        this.groupSizeShift = header.groupSizeShift;
        this.groupDim = header.groupDim;
        this.lfGroupDim = header.lfGroupDim;
        this.logGroupDim = header.logGroupDim;
        this.logLFGroupDim = header.logLFGroupDim;
        this.xqmScale = header.xqmScale;
        this.bqmScale = header.bqmScale;
        this.passes = header.passes;
        this.lfLevel = header.lfLevel;
        this.haveCrop = header.haveCrop;
        this.bounds = new Rectangle(header.bounds);
        this.blendingInfo = header.blendingInfo;
        this.ecBlendingInfo = header.ecBlendingInfo;
        this.duration = header.duration;
        this.timecode = header.timecode;
        this.isLast = header.isLast;
        this.saveAsReference = header.saveAsReference;
        this.saveBeforeCT = header.saveBeforeCT;
        this.name = header.name;
        this.restorationFilter = header.restorationFilter;
        this.extensions = header.extensions;
        this.isSubsampled = header.isSubsampled;
    }

    public FrameHeader(Bitreader reader, ImageHeader parent)
        throws IOException
    {
        boolean allDefault = reader.readBool();
        this.type = allDefault ? FrameFlags.REGULAR_FRAME : reader.readBits(2);
        this.encoding = allDefault ? FrameFlags.VARDCT : reader.readBits(1);
        this.flags = allDefault ? 0 : reader.readU64();
        this.doYCbCr = (!allDefault && !parent.isXYBEncoded()) ? reader.readBool() : false;
        this.jpegUpsamplingY = new int[3];
        this.jpegUpsamplingX = new int[3];
        if (this.doYCbCr && (this.flags & FrameFlags.USE_LF_FRAME) == 0) {
            for (int i = 0; i < 3; i++) {
                int mode = reader.readBits(2);
                switch (mode) {
                    case 1:
                        this.jpegUpsamplingY[i] = 1;
                        this.jpegUpsamplingX[i] = 1;
                        break;

                    case 2:
                        this.jpegUpsamplingY[i] = 0;
                        this.jpegUpsamplingX[i] = 1;
                        break;

                    case 3:
                        this.jpegUpsamplingY[i] = 1;
                        this.jpegUpsamplingX[i] = 0;
                        break;

                    default:
                        break;
                }
            }
        }
        this.ecUpsampling = new int[parent.getExtraChannelCount()];
        if (!allDefault && (this.flags & FrameFlags.USE_LF_FRAME) == 0) {
            this.upsampling = 1 << reader.readBits(2);
            for (int i = 0; i < this.ecUpsampling.length; i++) {
                this.ecUpsampling[i] = 1 << reader.readBits(2);
            }
        } else {
            this.upsampling = 1;
            Arrays.fill(this.ecUpsampling, 1);
        }
        this.groupSizeShift = this.encoding == FrameFlags.MODULAR ? reader.readBits(2) : 1;
        this.groupDim = 128 << this.groupSizeShift;
        this.lfGroupDim = this.groupDim << 3;
        this.logGroupDim = MathHelper.ceilLog2(this.groupDim);
        this.logLFGroupDim = MathHelper.ceilLog2(this.lfGroupDim);
        if (parent.isXYBEncoded() && this.encoding == FrameFlags.VARDCT) {
            if (!allDefault) {
                this.xqmScale = reader.readBits(3);
                this.bqmScale = reader.readBits(3);
            } else {
                this.xqmScale = 3;
                this.bqmScale = 2;
            }
        } else {
            this.xqmScale = 2;
            this.bqmScale = 2;
        }
        this.passes =
            (!allDefault && this.type != FrameFlags.REFERENCE_ONLY) ? new PassesInfo(reader) : new PassesInfo();
        this.lfLevel = this.type == FrameFlags.LF_FRAME ? 1 + reader.readBits(2) : 0;
        this.haveCrop = (!allDefault && this.type != FrameFlags.LF_FRAME) ? reader.readBool() : false;
        this.bounds = new Rectangle();
        Dimension imageSize = parent.getSize();
        if (this.haveCrop && this.type != FrameFlags.REFERENCE_ONLY) {
            int x0 = reader.readU32(0, 8, 256, 11, 2304, 14, 18688, 30);
            int y0 = reader.readU32(0, 8, 256, 11, 2304, 14, 18688, 30);
            this.bounds.origin.x = MathHelper.unpackSigned(x0);
            this.bounds.origin.y = MathHelper.unpackSigned(y0);
        }
        if (this.haveCrop) {
            this.bounds.size.width = reader.readU32(0, 8, 256, 11, 2304, 14, 18688, 30);
            this.bounds.size.height = reader.readU32(0, 8, 256, 11, 2304, 14, 18688, 30);
        } else {
            this.bounds.size = new Dimension(imageSize);
        }
        boolean normalFrame =
            !allDefault && (this.type == FrameFlags.REGULAR_FRAME || this.type == FrameFlags.SKIP_PROGRESSIVE);
        Point lowerCorner = this.bounds.computeLowerCorner();
        boolean fullFrame = this.bounds.origin.y <= 0 && this.bounds.origin.x <= 0
            && lowerCorner.y >= imageSize.height
            && lowerCorner.x >= imageSize.width;
        // intentionally computed after fullFrame
        this.bounds.size.height = MathHelper.ceilDiv(this.bounds.size.height, this.upsampling);
        this.bounds.size.width = MathHelper.ceilDiv(this.bounds.size.width, this.upsampling);
        this.bounds.size.height = MathHelper.ceilDiv(this.bounds.size.height, 1 << (3 * this.lfLevel));
        this.bounds.size.width = MathHelper.ceilDiv(this.bounds.size.width, 1 << (3 * this.lfLevel));
        this.ecBlendingInfo = new BlendingInfo[parent.getExtraChannelCount()];
        if (normalFrame) {
            this.blendingInfo = new BlendingInfo(reader, this.ecBlendingInfo.length > 0, fullFrame);
            for (int i = 0; i < this.ecBlendingInfo.length; i++) {
                this.ecBlendingInfo[i] = new BlendingInfo(reader, true, fullFrame);
            }
        } else {
            this.blendingInfo = new BlendingInfo();
            Arrays.fill(this.ecBlendingInfo, this.blendingInfo);
        }
        this.duration =
            normalFrame && parent.getAnimationHeader() != null ? reader.readU32(0, 0, 1, 0, 0, 8, 0, 32) : 0;
        this.timecode = normalFrame && parent.getAnimationHeader() != null && parent.getAnimationHeader().have_timecodes
            ? reader.readBits(32) : 0;
        this.isLast = normalFrame ? reader.readBool() : this.type == FrameFlags.REGULAR_FRAME;
        this.saveAsReference = !allDefault && this.type != FrameFlags.LF_FRAME && !this.isLast ? reader.readBits(2) : 0;
        this.saveBeforeCT = !allDefault && (this.type == FrameFlags.REFERENCE_ONLY || fullFrame
            && (this.type == FrameFlags.REGULAR_FRAME || this.type == FrameFlags.SKIP_PROGRESSIVE)
            && (this.duration == 0 || this.saveAsReference != 0)
            && !this.isLast && this.blendingInfo.mode == FrameFlags.BLEND_REPLACE)
                ? reader.readBool() : false;
        if (allDefault) {
            this.name = "";
        } else {
            int nameLen = reader.readU32(0, 0, 0, 4, 16, 5, 48, 10);
            byte[] buffer = new byte[nameLen];
            for (int i = 0; i < nameLen; i++) {
                buffer[i] = (byte)reader.readBits(8);
            }
            this.name = new String(buffer, StandardCharsets.UTF_8);
        }
        this.restorationFilter = allDefault ? new RestorationFilter() : new RestorationFilter(reader, this.encoding);
        this.extensions = allDefault ? new Extensions() : Extensions.readExtensions(reader);
        int maxJPY = IntStream.of(this.jpegUpsamplingY).reduce(Math::max).getAsInt();
        int maxJPX = IntStream.of(this.jpegUpsamplingX).reduce(Math::max).getAsInt();
        this.isSubsampled = maxJPX > 0 || maxJPY > 0;
        this.bounds.size.height = MathHelper.ceilDiv(this.bounds.size.height, 1 << maxJPY) << maxJPY;
        this.bounds.size.width = MathHelper.ceilDiv(this.bounds.size.width, 1 << maxJPX) << maxJPX;
        for (int i = 0; i < 3; i++) {
            this.jpegUpsamplingY[i] = maxJPY - this.jpegUpsamplingY[i];
            this.jpegUpsamplingX[i] = maxJPX - this.jpegUpsamplingX[i];
        }
    }

    @Override
    public String toString()
    {
        return String.format(
            "FrameHeader [type=%s, encoding=%s, flags=%s, doYCbCr=%s, jpegUpsamplingY=%s, jpegUpsamplingX=%s, upsampling=%s, ecUpsampling=%s, groupSizeShift=%s, groupDim=%s, lfGroupDim=%s, logGroupDim=%s, logLFGroupDim=%s, xqmScale=%s, bqmScale=%s, passes=%s, lfLevel=%s, haveCrop=%s, bounds=%s, blendingInfo=%s, ecBlendingInfo=%s, duration=%s, timecode=%s, isLast=%s, saveAsReference=%s, saveBeforeCT=%s, name=%s, restorationFilter=%s, extensions=%s]",
            this.type, this.encoding, this.flags, this.doYCbCr, Arrays.toString(this.jpegUpsamplingY),
            Arrays.toString(this.jpegUpsamplingX),
            this.upsampling, Arrays.toString(this.ecUpsampling), this.groupSizeShift, this.groupDim, this.lfGroupDim,
            this.logGroupDim,
            this.logLFGroupDim, this.xqmScale, this.bqmScale, this.passes, this.lfLevel, this.haveCrop, this.bounds,
            this.blendingInfo,
            Arrays.toString(this.ecBlendingInfo), this.duration, this.timecode, this.isLast, this.saveAsReference,
            this.saveBeforeCT, this.name,
            this.restorationFilter, this.extensions);
    }
}
