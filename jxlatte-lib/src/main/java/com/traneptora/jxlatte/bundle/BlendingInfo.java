package com.traneptora.jxlatte.bundle;

import java.io.IOException;
import java.util.Objects;

import com.traneptora.jxlatte.frame.FrameFlags;
import com.traneptora.jxlatte.io.Bitreader;

public class BlendingInfo
{
    public final int mode;
    public final int alphaChannel;
    public final boolean clamp;
    public final int source;

    public BlendingInfo()
    {
        this(0, 0, false, 0);
    }

    public BlendingInfo(int mode, int alphaChannel, boolean clamp, int source)
    {
        this.mode = mode;
        this.alphaChannel = alphaChannel;
        this.clamp = clamp;
        this.source = source;
    }

    public BlendingInfo(Bitreader reader, boolean extra, boolean fullFrame)
        throws IOException
    {
        this.mode = reader.readU32(0, 0, 1, 0, 2, 0, 3, 2);
        if (extra && (this.mode == FrameFlags.BLEND_BLEND || this.mode == FrameFlags.BLEND_MULADD)) {
            this.alphaChannel = reader.readU32(0, 0, 1, 0, 2, 0, 3, 3);
        } else {
            this.alphaChannel = 0;
        }

        if ((extra && (this.mode == FrameFlags.BLEND_BLEND || this.mode == FrameFlags.BLEND_MULADD))
            /* read clamp for MULT even when there are no extra channels */
            || this.mode == FrameFlags.BLEND_MULT) {
            this.clamp = reader.readBool();
        } else {
            this.clamp = false;
        }
        if (this.mode != FrameFlags.BLEND_REPLACE || !fullFrame) {
            this.source = reader.readBits(2);
        } else {
            this.source = 0;
        }
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(this.mode, this.alphaChannel, this.clamp, this.source);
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
        BlendingInfo other = (BlendingInfo)obj;
        return this.mode == other.mode && this.alphaChannel == other.alphaChannel && this.clamp == other.clamp
            && this.source == other.source;
    }

    @Override
    public String toString()
    {
        return String.format("BlendingInfo [mode=%s, alphaChannel=%d, clamp=%b, source=%d]",
            FrameFlags.getBlendModeName(this.mode), this.alphaChannel, this.clamp, this.source);
    }
}
