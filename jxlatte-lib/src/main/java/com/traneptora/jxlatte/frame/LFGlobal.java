package com.traneptora.jxlatte.frame;

import java.io.IOException;

import com.traneptora.jxlatte.color.ColorFlags;
import com.traneptora.jxlatte.entropy.EntropyStream;
import com.traneptora.jxlatte.frame.features.Patch;
import com.traneptora.jxlatte.frame.features.spline.SplinesBundle;
import com.traneptora.jxlatte.frame.modular.MATree;
import com.traneptora.jxlatte.frame.modular.ModularStream;
import com.traneptora.jxlatte.frame.vardct.HFBlockContext;
import com.traneptora.jxlatte.frame.vardct.LFChannelCorrelation;
import com.traneptora.jxlatte.io.Bitreader;
import com.traneptora.jxlatte.io.InvalidBitstreamException;
import com.traneptora.jxlatte.io.Loggers;

public class LFGlobal
{
    public final Frame frame;
    public final Patch[] patches;
    public final SplinesBundle splines;
    public final float[] noiseParameters;
    public final float[] lfDequant = new float[] {1f / 4096f, 1f / 512f, 1f / 256f};
    public final int globalScale;
    public final int quantLF;
    public final float[] scaledDequant = new float[3];
    public final HFBlockContext hfBlockCtx;
    public final LFChannelCorrelation lfChanCorr;
    public final ModularStream globalModular;

    public LFGlobal(Bitreader reader, Frame parent)
        throws IOException
    {
        this.frame = parent;
        Loggers loggers = this.frame.getLoggers();
        int extra = this.frame.globalMetadata.getExtraChannelCount();
        FrameHeader header = this.frame.getFrameHeader();
        if ((header.flags & FrameFlags.PATCHES) != 0) {
            EntropyStream stream = new EntropyStream(this.frame.getLoggers(), reader, 10);
            int numPatches = stream.readSymbol(reader, 0);
            this.patches = new Patch[numPatches];
            for (int i = 0; i < numPatches; i++) {
                this.patches[i] = Patch.readPatch(stream, reader, extra, parent.globalMetadata.getNumAlphaChannels());
            }
            if (!stream.validateFinalState()) {
                throw new InvalidBitstreamException("Illegal ANS final state");
            }
        } else {
            this.patches = new Patch[0];
        }
        if ((header.flags & FrameFlags.SPLINES) != 0) {
            if (this.frame.globalMetadata.getColorChannelCount() < 3) {
                throw new InvalidBitstreamException("Cannot do splines in grayscale");
            }
            this.splines = new SplinesBundle(this.frame.getLoggers(), reader);
        } else {
            this.splines = null;
        }
        if ((header.flags & FrameFlags.NOISE) != 0) {
            if (this.frame.globalMetadata.getColorChannelCount() < 3) {
                throw new InvalidBitstreamException("Cannot do noise in grayscale");
            }
            this.noiseParameters = new float[8];
            for (int i = 0; i < this.noiseParameters.length; i++) {
                this.noiseParameters[i] = reader.readBits(10) / 1024.0f;
            }
        } else {
            this.noiseParameters = null;
        }
        if (!reader.readBool()) {
            for (int i = 0; i < 3; i++) {
                this.lfDequant[i] = reader.readF16() * (1f / 128f);
            }
        }
        if (header.encoding == FrameFlags.VARDCT) {
            this.globalScale = reader.readU32(1, 11, 2049, 11, 4097, 12, 8193, 16);
            this.quantLF = reader.readU32(16, 0, 1, 5, 1, 8, 1, 16);
            for (int i = 0; i < 3; i++) {
                this.scaledDequant[i] = (1 << 16) * this.lfDequant[i] / (this.globalScale * this.quantLF);
            }
            this.hfBlockCtx = new HFBlockContext(reader, loggers);
            this.lfChanCorr = LFChannelCorrelation.read(reader);
        } else {
            this.globalScale = 0;
            this.quantLF = 0;
            this.hfBlockCtx = null;
            // default value used for splines and noise in modular mode
            this.lfChanCorr = new LFChannelCorrelation();
        }

        loggers.log(Loggers.LOG_TRACE, "globalScale: %d", this.globalScale);
        loggers.log(Loggers.LOG_TRACE, "quantLF: %d", this.quantLF);
        loggers.log(Loggers.LOG_TRACE, "lfChannelCorrelation: %s", this.lfChanCorr);
        loggers.log(Loggers.LOG_TRACE, "scaledDequant: %s", this.scaledDequant);

        boolean hasGlobalTree = reader.readBool();
        MATree globalTree = hasGlobalTree ? MATree.readTree(parent.getLoggers(), reader) : null;
        this.frame.setGlobalTree(globalTree);
        loggers.log(Loggers.LOG_TRACE, "global tree: %s", globalTree);
        int subModularChannelCount = extra;
        int ecStart = 0;
        if (header.encoding == FrameFlags.MODULAR) {
            if (!header.doYCbCr && !this.frame.globalMetadata.isXYBEncoded()
                && this.frame.globalMetadata.getColorEncoding().colorEncoding == ColorFlags.CE_GRAY) {
                ecStart = 1;
            } else {
                ecStart = 3;
            }
        }
        subModularChannelCount += ecStart;
        this.globalModular = new ModularStream(reader, parent, 0, subModularChannelCount, ecStart);
        this.globalModular.decodeChannels(reader, true);
    }
}
