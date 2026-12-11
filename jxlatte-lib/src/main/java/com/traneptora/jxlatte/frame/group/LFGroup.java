package com.traneptora.jxlatte.frame.group;

import java.io.IOException;

import com.traneptora.jxlatte.frame.Frame;
import com.traneptora.jxlatte.frame.FrameFlags;
import com.traneptora.jxlatte.frame.modular.ModularChannel;
import com.traneptora.jxlatte.frame.modular.ModularStream;
import com.traneptora.jxlatte.frame.vardct.HFMetadata;
import com.traneptora.jxlatte.frame.vardct.LFCoefficients;
import com.traneptora.jxlatte.io.Bitreader;
import com.traneptora.jxlatte.io.Loggers;
import com.traneptora.jxlatte.util.Dimension;
import com.traneptora.jxlatte.util.ImageBuffer;

public class LFGroup
{

    public final LFCoefficients lfCoeff;
    public final HFMetadata hfMetadata;
    public final int lfGroupID;
    public final Frame frame;
    public final Dimension blockSize;
    public final ModularStream modularLFGroup;

    public LFGroup(Bitreader reader, Frame parent, int index, ModularChannel[] replaced,
        ImageBuffer[] lfBuffer)
        throws IOException
    {
        this.lfGroupID = index;
        this.frame = parent;
        Dimension pixelSize = this.frame.getLFGroupSize(this.lfGroupID);
        this.blockSize = new Dimension(pixelSize.height >> 3, pixelSize.width >> 3);
        if (parent.getFrameHeader().encoding == FrameFlags.VARDCT) {
            this.lfCoeff = new LFCoefficients(reader, this.lfGroupID, this.blockSize, parent, lfBuffer);
        } else {
            this.lfCoeff = null;
        }

        this.modularLFGroup = new ModularStream(reader, this.frame, 1 + this.frame.getNumLFGroups() +
            this.lfGroupID, replaced);
        try {
            this.modularLFGroup.decodeChannels(reader);
        } catch (IOException ioe) {
            this.frame.getLoggers().log(Loggers.LOG_VERBOSE, "Error in LF Group: %d", this.lfGroupID);
            throw ioe;
        }

        if (parent.getFrameHeader().encoding == FrameFlags.VARDCT) {
            this.hfMetadata = new HFMetadata(reader, this.lfGroupID, this.blockSize, parent);
        } else {
            this.hfMetadata = null;
        }
    }
}
