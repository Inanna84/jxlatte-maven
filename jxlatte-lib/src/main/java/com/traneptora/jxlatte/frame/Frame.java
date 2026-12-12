package com.traneptora.jxlatte.frame;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntUnaryOperator;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.traneptora.jxlatte.JXLOptions;
import com.traneptora.jxlatte.bundle.BitDepthHeader;
import com.traneptora.jxlatte.bundle.ImageHeader;
import com.traneptora.jxlatte.entropy.EntropyStream;
import com.traneptora.jxlatte.frame.features.XorShiro;
import com.traneptora.jxlatte.frame.features.spline.Spline;
import com.traneptora.jxlatte.frame.group.LFGroup;
import com.traneptora.jxlatte.frame.group.Pass;
import com.traneptora.jxlatte.frame.group.PassGroup;
import com.traneptora.jxlatte.frame.modular.MATree;
import com.traneptora.jxlatte.frame.modular.ModularChannel;
import com.traneptora.jxlatte.frame.vardct.HFGlobal;
import com.traneptora.jxlatte.frame.vardct.HFPass;
import com.traneptora.jxlatte.frame.vardct.TransformType;
import com.traneptora.jxlatte.io.Bitreader;
import com.traneptora.jxlatte.io.InvalidBitstreamException;
import com.traneptora.jxlatte.io.Loggers;
import com.traneptora.jxlatte.util.Dimension;
import com.traneptora.jxlatte.util.ImageBuffer;
import com.traneptora.jxlatte.util.MathHelper;
import com.traneptora.jxlatte.util.Point;
import com.traneptora.jxlatte.util.Rectangle;
import com.traneptora.jxlatte.util.functional.ExceptionalRunnable;
import com.traneptora.jxlatte.util.functional.FunctionalHelper;

public class Frame
{

    public static final int[] cMap = new int[] {1, 0, 2};

    private static Point[] epfCross = new Point[] {
        new Point(0, 0),
        new Point(0, -1), new Point(0, 1),
        new Point(-1, 0), new Point(1, 0),
    };

    private static Point[] epfDoubleCross = new Point[] {
        new Point(0, 0),
        new Point(0, -1), new Point(0, 1), new Point(-1, 0), new Point(1, 0),
        new Point(-1, 1), new Point(1, 1), new Point(1, -1), new Point(-1, -1),
        new Point(0, -2), new Point(0, 2), new Point(2, 0), new Point(-2, 0),
    };

    private static final float[][] laplacian = new float[][] {
        {0.16f, 0.16f, 0.16f, 0.16f, 0.16f},
        {0.16f, 0.16f, 0.16f, 0.16f, 0.16f},
        {0.16f, 0.16f, -3.84f, 0.16f, 0.16f},
        {0.16f, 0.16f, 0.16f, 0.16f, 0.16f},
        {0.16f, 0.16f, 0.16f, 0.16f, 0.16f},
    };

    private Bitreader globalReader;
    private FrameHeader header;
    private int numGroups;
    private int numLFGroups;

    private List<CompletableFuture<Bitreader>> bitreaders = new ArrayList<>();
    private int[] tocPermutation;
    private int[] tocLengths;
    private LFGlobal lfGlobal;
    public final ImageHeader globalMetadata;
    private boolean permutedTOC;
    private ImageBuffer[] buffer;
    private float[][][] noiseBuffer;
    private Pass[] passes;
    private boolean decoded = false;
    private HFGlobal hfGlobal;
    private LFGroup[] lfGroups;
    private int groupRowStride;
    private int lfGroupRowStride;
    private MATree globalTree;
    private Rectangle bounds;
    private Loggers loggers;
    private JXLOptions options;

    public Frame(Bitreader reader, ImageHeader globalMetadata, Loggers loggers, JXLOptions options)
    {
        this.globalReader = reader;
        this.globalMetadata = globalMetadata;
        this.loggers = loggers;
        this.options = options;
    }

    public Frame(Frame frame)
    {
        this(frame, true);
    }

    public Frame(Frame frame, boolean copyBuffer)
    {
        if (!frame.decoded) {
            throw new IllegalArgumentException();
        }
        this.decoded = frame.decoded;
        this.header = new FrameHeader(frame.header);
        this.numGroups = frame.numGroups;
        this.numLFGroups = frame.numLFGroups;
        this.tocPermutation = frame.tocPermutation;
        this.tocLengths = frame.tocLengths;
        this.lfGlobal = frame.lfGlobal;
        this.globalMetadata = frame.globalMetadata;
        this.permutedTOC = frame.permutedTOC;
        this.buffer = new ImageBuffer[frame.buffer.length];
        for (int c = 0; c < this.buffer.length; c++) {
            this.buffer[c] = new ImageBuffer(frame.buffer[c], copyBuffer);
        }
        this.loggers = frame.loggers;
        this.options = frame.options;
        this.bounds = this.header.bounds;
        this.groupRowStride = frame.groupRowStride;
        this.lfGroupRowStride = frame.lfGroupRowStride;
    }

    public FrameHeader readFrameHeader()
        throws IOException
    {
        this.globalReader.zeroPadToByte();
        this.header = new FrameHeader(this.globalReader, this.globalMetadata);
        this.bounds = this.header.bounds;
        this.groupRowStride = MathHelper.ceilDiv(this.bounds.size.width, this.header.groupDim);
        this.lfGroupRowStride = MathHelper.ceilDiv(this.bounds.size.width, this.header.groupDim << 3);
        this.numGroups = this.groupRowStride * MathHelper.ceilDiv(this.bounds.size.height, this.header.groupDim);
        this.numLFGroups =
            this.lfGroupRowStride * MathHelper.ceilDiv(this.bounds.size.height, this.header.groupDim << 3);
        return this.header;
    }

    public FrameHeader getFrameHeader()
    {
        return this.header;
    }

    public void skipFrameData()
        throws IOException
    {
        for (int tocLength : this.tocLengths) {
            this.globalReader.skipBits(tocLength << 3);
        }
    }

    public void readTOC()
        throws IOException
    {
        int tocEntries;
        if (this.numGroups == 1 && this.header.passes.numPasses == 1) {
            tocEntries = 1;
        } else {
            // lfGlobal + one per LfGroup + HfGlobal + HfPassData
            tocEntries = 1 + this.numLFGroups + 1 + this.numGroups * this.header.passes.numPasses;
        }

        this.permutedTOC = this.globalReader.readBool();
        if (this.permutedTOC) {
            EntropyStream tocStream = new EntropyStream(this.loggers, this.globalReader, 8);
            this.tocPermutation = readPermutation(this.globalReader, tocStream, tocEntries, 0);
            if (!tocStream.validateFinalState()) {
                throw new InvalidBitstreamException("Invalid final ANS state decoding TOC");
            }
        } else {
            this.tocPermutation = null;
        }

        this.loggers.log(Loggers.LOG_TRACE, "Permuted TOC: %b", this.permutedTOC);
        if (this.permutedTOC) {
            this.loggers.log(Loggers.LOG_TRACE, "TOC Permutation: %s", this.tocPermutation);
        }

        this.globalReader.zeroPadToByte();
        this.tocLengths = new int[tocEntries];

        for (int i = 0; i < tocEntries; i++) {
            this.bitreaders.add(new CompletableFuture<>());
            this.tocLengths[i] = this.globalReader.readU32(0, 10, 1024, 14, 17408, 22, 4211712, 30);
        }

        this.loggers.log(Loggers.LOG_TRACE, "TOC Lengths: %s", this.tocLengths);
        this.globalReader.zeroPadToByte();
    }

    private byte[] readBuffer(int index)
        throws IOException
    {
        int length = this.tocLengths[index];
        byte[] buffer = new byte[length];
        int read = this.globalReader.read(buffer, 0, length);
        if (read < length) {
            throw new EOFException("Unable to read full TOC entry");
        }
        return buffer;
    }

    private Bitreader getBitreader(int index)
    {
        int i = this.tocLengths.length <= 1 ? 0 : this.tocPermutation != null ? this.tocPermutation[index] : index;
        CompletableFuture<Bitreader> reader = this.bitreaders.get(i);
        return FunctionalHelper.join(reader);
    }

    public static int[] readPermutation(Bitreader reader, EntropyStream stream, int size, int skip)
        throws IOException
    {
        IntUnaryOperator ctx = x -> Math.min(7, MathHelper.ceilLog1p(x));
        int end = stream.readSymbol(reader, ctx.applyAsInt(size));
        if (end > size - skip) {
            throw new InvalidBitstreamException("Illegal end value in lehmer sequence");
        }
        int[] lehmer = new int[size];
        for (int i = skip; i < end + skip; i++) {
            lehmer[i] = stream.readSymbol(reader, ctx.applyAsInt(i > skip ? lehmer[i - 1] : 0));
            if (lehmer[i] >= size - i) {
                throw new InvalidBitstreamException("Illegal lehmer value in lehmer sequence");
            }
        }
        List<Integer> temp = new LinkedList<>();
        int[] permutation = new int[size];
        for (int i = 0; i < size; i++) {
            temp.add(i);
        }
        for (int i = 0; i < size; i++) {
            int index = lehmer[i];
            permutation[i] = temp.remove(index);
        }
        return permutation;
    }

    private ImageBuffer performUpsampling(ImageBuffer ib, int c)
    {
        int color = this.getColorChannelCount();
        int k;
        if (c < color) {
            k = this.header.upsampling;
        } else {
            k = this.header.ecUpsampling[c - color];
        }
        if (k == 1) {
            return ib;
        }
        int depth = this.getBitDepthHeader(c).bitsPerSample;
        ib.castToFloat(depth);
        float[][] buffer = ib.getFloatBuffer();
        int l = MathHelper.ceilLog1p(k - 1) - 1;
        float[][][][] upWeights = this.globalMetadata.getUpWeights()[l];
        float[][] newBuffer = new float[buffer.length * k][];
        for (int y = 0; y < buffer.length; y++) {
            for (int ky = 0; ky < k; ky++) {
                newBuffer[y * k + ky] = new float[buffer[y].length * k];
                for (int x = 0; x < buffer[y].length; x++) {
                    for (int kx = 0; kx < k; kx++) {
                        float[][] weights = upWeights[ky][kx];
                        float total = 0f;
                        float min = Float.MAX_VALUE;
                        float max = Float.MIN_VALUE;
                        for (int iy = 0; iy < 5; iy++) {
                            for (int ix = 0; ix < 5; ix++) {
                                int newY = MathHelper.mirrorCoordinate(y + iy - 2, buffer.length);
                                int newX = MathHelper.mirrorCoordinate(x + ix - 2, buffer[newY].length);
                                float sample = buffer[newY][newX];
                                if (sample < min) {
                                    min = sample;
                                }
                                if (sample > max) {
                                    max = sample;
                                }
                                total += weights[iy][ix] * sample;
                            }
                        }
                        newBuffer[y * k + ky][x * k + kx] = total < min ? min : total > max ? max : total;
                    }
                }
            }
        }
        return new ImageBuffer(newBuffer);
    }

    private void decodeLFGroups(ImageBuffer[] lfBuffer)
        throws IOException
    {
        List<ModularChannel> lfReplacementChannels = new ArrayList<>();
        List<Integer> lfReplacementChannelIndicies = new ArrayList<>();
        for (int i = 0; i < this.lfGlobal.globalModular.getEncodedChannelCount(); i++) {
            ModularChannel chan = this.lfGlobal.globalModular.getChannel(i);
            if (!chan.isDecoded()) {
                if (chan.vshift >= 3 && chan.hshift >= 3) {
                    lfReplacementChannelIndicies.add(i);
                    lfReplacementChannels.add(ModularChannel.copyOf(chan));
                }
            }
        }

        this.lfGroups = new LFGroup[this.numLFGroups];

        for (int lfGroupID = 0; lfGroupID < this.numLFGroups; lfGroupID++) {
            Bitreader reader = this.getBitreader(1 + lfGroupID);
            ModularChannel[] replaced = lfReplacementChannels.stream().map(ModularChannel::copyOf)
                .toArray(ModularChannel[]::new);
            for (ModularChannel info : replaced) {
                int lfGroupHeight = this.header.lfGroupDim >> info.vshift;
                int lfGroupWidth = this.header.lfGroupDim >> info.hshift;
                int rowStride = MathHelper.ceilDiv(info.size.width, lfGroupWidth);
                info.origin.y = (lfGroupID / rowStride) * lfGroupHeight;
                info.origin.x = (lfGroupID % rowStride) * lfGroupWidth;
                info.size.height = Math.min(info.size.height - info.origin.y, lfGroupHeight);
                info.size.width = Math.min(info.size.width - info.origin.x, lfGroupWidth);
            }
            this.lfGroups[lfGroupID] = new LFGroup(reader, this, lfGroupID, replaced, lfBuffer);
        }

        /* populate decoded LF Groups */
        for (int lfGroupID = 0; lfGroupID < this.numLFGroups; lfGroupID++) {
            for (int j = 0; j < lfReplacementChannelIndicies.size(); j++) {
                int index = lfReplacementChannelIndicies.get(j);
                ModularChannel channel = this.lfGlobal.globalModular.getChannel(index);
                channel.allocate();
                ModularChannel newChannelInfo = this.lfGroups[lfGroupID].modularLFGroup.getChannel(j);
                int[][] newChannel = newChannelInfo.buffer;
                for (int y = 0; y < newChannel.length; y++) {
                    System.arraycopy(newChannel[y], 0, channel.buffer[y + newChannelInfo.origin.y],
                        newChannelInfo.origin.x, newChannel[y].length);
                }
            }
        }
    }

    private void decodePasses(Bitreader reader)
        throws IOException
    {
        this.passes = new Pass[this.header.passes.numPasses];
        for (int pass = 0; pass < this.passes.length; pass++) {
            this.passes[pass] = new Pass(reader, this, pass, pass > 0 ? this.passes[pass - 1].minShift : 0);
        }
    }

    private void decodePassGroups()
        throws IOException
    {
        int numPasses = this.passes.length;
        PassGroup[][] passGroups = new PassGroup[numPasses][this.numGroups];

        for (int pass0 = 0; pass0 < numPasses; pass0++) {
            final int pass = pass0;
            for (int group0 = 0; group0 < this.numGroups; group0++) {
                final int group = group0;
                Bitreader reader = this.getBitreader(2 + this.numLFGroups + pass * this.numGroups + group);
                ModularChannel[] replaced = Stream.of(this.passes[pass].replacedChannels).filter(Objects::nonNull)
                    .map(ModularChannel::copyOf).toArray(ModularChannel[]::new);
                for (ModularChannel info : replaced) {
                    int groupHeight = this.header.groupDim >> info.vshift;
                    int groupWidth = this.header.groupDim >> info.hshift;
                    int rowStride = MathHelper.ceilDiv(info.size.width, groupWidth);
                    info.origin.y = (group / rowStride) * groupHeight;
                    info.origin.x = (group % rowStride) * groupWidth;
                    info.size.height = Math.min(info.size.height - info.origin.y, groupHeight);
                    info.size.width = Math.min(info.size.width - info.origin.x, groupWidth);
                }
                passGroups[pass][group] = new PassGroup(reader, Frame.this, pass, group, replaced);
            }
        }

        for (int pass = 0; pass < numPasses; pass++) {
            int j = 0;
            for (int i = 0; i < this.passes[pass].replacedChannels.length; i++) {
                if (this.passes[pass].replacedChannels[i] == null) {
                    continue;
                }
                ModularChannel channel = this.lfGlobal.globalModular.getChannel(i);
                channel.allocate();
                for (int group = 0; group < this.numGroups; group++) {
                    ModularChannel newChannelInfo = passGroups[pass][group].modularStream.getChannel(j);
                    int[][] buff = newChannelInfo.buffer;
                    for (int y = 0; y < buff.length; y++) {
                        System.arraycopy(buff[y], 0, channel.buffer[y + newChannelInfo.origin.y],
                            newChannelInfo.origin.x, buff[y].length);
                    }
                }
                j++;
            }
        }

        if (this.header.encoding == FrameFlags.VARDCT) {
            float[][][] buffers = new float[3][][];
            for (int c = 0; c < 3; c++) {
                this.buffer[c].castToFloat(this.globalMetadata.getBitDepthHeader().bitsPerSample);
                buffers[c] = this.buffer[c].getFloatBuffer();
            }
            for (int pass = 0; pass < numPasses; pass++) {
                for (int group = 0; group < this.numGroups; group++) {
                    PassGroup passGroup = passGroups[pass][group];
                    PassGroup prev = pass > 0 ? passGroups[pass - 1][group] : null;
                    passGroup.invertVarDCT(buffers, prev);
                }
            }
        }
    }

    public void decodeFrame(ImageBuffer[] lfBuffer)
        throws IOException
    {
        if (this.decoded) {
            throw new IllegalStateException("Already decoded this frame");
        }
        this.decoded = true;

        CompletableFuture.runAsync(ExceptionalRunnable.of(() -> {
            Throwable readerException = null;
            if (this.tocLengths.length != 1) {
                for (int i = 0; i < this.tocLengths.length; i++) {
                    try {
                        byte[] buffer = this.readBuffer(i);
                        this.bitreaders.get(i).complete(new Bitreader(new ByteArrayInputStream(buffer)));
                    } catch (Throwable ex) {
                        readerException = ex;
                        for (int j = i; j < this.tocLengths.length; j++) {
                            this.bitreaders.get(j).completeExceptionally(ex);
                        }
                        break;
                    }
                }
            } else {
                this.bitreaders.get(0).complete(this.globalReader);
            }
            if (readerException != null) {
                throw readerException;
            }
        }));

        this.lfGlobal = new LFGlobal(this.getBitreader(0), this);
        Dimension paddedSize = this.getPaddedFrameSize();

        int colors = this.getColorChannelCount();

        this.buffer = new ImageBuffer[colors + this.globalMetadata.getExtraChannelCount()];
        for (int c = 0; c < this.buffer.length; c++) {
            Dimension channelSize = new Dimension(paddedSize);
            if (c < 3 && c < colors) {
                channelSize.height >>= this.header.jpegUpsamplingY[c];
                channelSize.width >>= this.header.jpegUpsamplingX[c];
            }
            boolean isFloat;
            if (c < colors) {
                isFloat = this.globalMetadata.isXYBEncoded() || this.header.encoding == FrameFlags.VARDCT ||
                    this.globalMetadata.getBitDepthHeader().expBits != 0;
            } else {
                isFloat = this.globalMetadata.getExtraChannelInfo(c - colors).bitDepth.expBits != 0;
            }
            this.buffer[c] = new ImageBuffer(isFloat ? ImageBuffer.TYPE_FLOAT : ImageBuffer.TYPE_INT,
                channelSize.height, channelSize.width);
        }

        this.decodeLFGroups(lfBuffer);

        Bitreader hfGlobalReader = this.getBitreader(1 + this.numLFGroups);
        if (this.header.encoding == FrameFlags.VARDCT) {
            this.hfGlobal = new HFGlobal(hfGlobalReader, this);
        } else {
            this.hfGlobal = null;
        }
        this.decodePasses(hfGlobalReader);

        this.decodePassGroups();

        this.lfGlobal.globalModular.applyTransforms();
        int[][][] modularBuffer = this.lfGlobal.globalModular.getDecodedBuffer();

        for (int c = 0; c < modularBuffer.length; c++) {
            int cIn = c;
            boolean isModularColor = this.header.encoding == FrameFlags.MODULAR && c < this.getColorChannelCount();
            boolean isModularXYB = this.globalMetadata.isXYBEncoded() && isModularColor;
            // X, Y, B is encoded as Y, X, (B - Y)
            int cOut = (isModularXYB ? cMap[c] : c) + this.buffer.length - modularBuffer.length;
            float scaleFactor = isModularXYB ? this.lfGlobal.lfDequant[cOut] : 1.0f;
            if (isModularXYB && cIn == 2) {
                float[][] outBuffer = this.buffer[cOut].getFloatBuffer();
                for (int y = 0; y < this.bounds.size.height; y++) {
                    for (int x = 0; x < this.bounds.size.width; x++) {
                        outBuffer[y][x] = scaleFactor * (modularBuffer[0][y][x] + modularBuffer[2][y][x]);
                    }
                }
            } else if (isModularXYB) {
                float[][] outBuffer = this.buffer[cOut].getFloatBuffer();
                for (int y = 0; y < this.bounds.size.height; y++) {
                    for (int x = 0; x < this.bounds.size.width; x++) {
                        outBuffer[y][x] = scaleFactor * modularBuffer[cIn][y][x];
                    }
                }
            } else if (this.buffer[cOut].isFloat()) {
                // float samples are stored as their bits
                // cOut, not c: in VarDCT frames, the modular buffer holds only the extra channels
                BitDepthHeader bitDepth = this.getBitDepthHeader(cOut);
                float[][] outBuffer = this.buffer[cOut].getFloatBuffer();
                for (int y = 0; y < this.bounds.size.height; y++) {
                    for (int x = 0; x < this.bounds.size.width; x++) {
                        outBuffer[y][x] = MathHelper.floatFromBits(modularBuffer[cIn][y][x],
                            bitDepth.bitsPerSample, bitDepth.expBits);
                    }
                }
            } else {
                int[][] outBuffer = this.buffer[cOut].getIntBuffer();
                for (int y = 0; y < this.bounds.size.height; y++) {
                    System.arraycopy(modularBuffer[cIn][y], 0, outBuffer[y], 0, this.bounds.size.width);
                }
            }
        }

        this.invertSubsampling();
        if (this.header.restorationFilter.gab) {
            this.performGabConvolution();
        }
        if (this.header.restorationFilter.epfIterations > 0) {
            this.performEdgePreservingFilter();
        }
    }

    // do this in RGB
    public void drawVarblocks()
    {
        float[][][] buff = Stream.of(this.buffer[0], this.buffer[1], this.buffer[2]).map(b -> {
            b.castToFloat(this.globalMetadata.getBitDepthHeader().bitsPerSample);
            return b.getFloatBuffer();
        }).toArray(float[][][]::new);
        for (LFGroup lfg : this.lfGroups) {
            Point pixelPos = this.getLFGroupLocation(lfg.lfGroupID);
            pixelPos.y <<= 11;
            pixelPos.x <<= 11;
            for (Point block : lfg.hfMetadata.blockList) {
                TransformType tt = lfg.hfMetadata.dctSelect[block.y][block.x];
                float hue = ((tt.type * MathHelper.PHI_BAR) % 1.0f) * 2f * (float)Math.PI;
                float rFactor = ((float)Math.cos(hue) + 0.5f) / 1.5f;
                float gFactor = ((float)Math.cos(hue - 2f * (float)Math.PI / 3f) + 1f) / 2f;
                float bFactor = ((float)Math.cos(hue - 4f * (float)Math.PI / 3f) + 1f) / 2f;
                int cornerY = (block.y << 3) + pixelPos.y;
                int cornerX = (block.x << 3) + pixelPos.x;
                for (int y = 0; y < tt.pixelHeight; y++) {
                    for (int x = 0; x < tt.pixelWidth; x++) {
                        float sampleR = buff[0][y + cornerY][x + cornerX];
                        float sampleG = buff[1][y + cornerY][x + cornerX];
                        float sampleB = buff[2][y + cornerY][x + cornerX];
                        if (x == 0 || y == 0) {
                            buff[1][y + cornerY][x + cornerX] = 0f;
                            buff[0][y + cornerY][x + cornerX] = 0f;
                            buff[2][y + cornerY][x + cornerX] = 0f;
                        } else {
                            float light = 0.25f * (sampleR + sampleB) + 0.5f * sampleG;
                            light = (float)Math.cbrt(light) * 0.5f + 0.25f;
                            buff[0][y + cornerY][x + cornerX] = rFactor * 0.5f + 0.5f * sampleR / light;
                            buff[1][y + cornerY][x + cornerX] = gFactor * 0.5f + 0.5f * sampleG / light;
                            buff[2][y + cornerY][x + cornerX] = bFactor * 0.5f + 0.5f * sampleB / light;
                        }
                    }
                }
            }
        }
    }

    private void performGabConvolution()
    {
        int colors = this.getColorChannelCount();
        float[] normGabBase = new float[colors];
        float[] normGabAdj = new float[colors];
        float[] normGabDiag = new float[colors];
        for (int c = 0; c < colors; c++) {
            float gabW1 = this.header.restorationFilter.gab1Weights[c];
            float gabW2 = this.header.restorationFilter.gab2Weights[c];
            float mult = 1f / (1f + 4f * (gabW1 + gabW2));
            normGabBase[c] = mult;
            normGabAdj[c] = gabW1 * mult;
            normGabDiag[c] = gabW2 * mult;
        }
        for (int c = 0; c < colors; c++) {
            this.buffer[c].castToFloat(this.globalMetadata.getBitDepthHeader().bitsPerSample);
            int height = this.buffer[c].height;
            int width = this.buffer[c].width;
            /* the filter mirrors at the edge of the frame, not at the edge of the padded buffer */
            int frameHeight = Math.min(this.bounds.size.height, height);
            int frameWidth = Math.min(this.bounds.size.width, width);
            float[][] buffC = this.buffer[c].getFloatBuffer();
            ImageBuffer newBuffer = new ImageBuffer(ImageBuffer.TYPE_FLOAT, height, width);
            float[][] newBufferF = newBuffer.getFloatBuffer();
            for (int y = 0; y < height; y++) {
                int north = MathHelper.mirrorCoordinate(y - 1, frameHeight);
                int south = MathHelper.mirrorCoordinate(y + 1, frameHeight);
                float[] buffR = buffC[y];
                float[] buffN = buffC[north];
                float[] buffS = buffC[south];
                float[] newBuffR = newBufferF[y];
                for (int x = 0; x < width; x++) {
                    int west = MathHelper.mirrorCoordinate(x - 1, frameWidth);
                    int east = MathHelper.mirrorCoordinate(x + 1, frameWidth);
                    float adj = buffR[west] + buffR[east] + buffN[x] + buffS[x];
                    float diag = buffN[west] + buffN[east] + buffS[west] + buffS[east];
                    newBuffR[x] = normGabBase[c] * buffR[x] + normGabAdj[c] * adj + normGabDiag[c] * diag;
                }
            }
            this.buffer[c] = newBuffer;
        }
    }

    private void performEdgePreservingFilter()
        throws InvalidBitstreamException
    {
        float stepMultiplier = 1.65f * 4f * (1f - MathHelper.SQRT_H);
        Dimension paddedSize = this.getPaddedFrameSize();
        int blockHeight = (paddedSize.height + 7) >> 3;
        int blockWidth = (paddedSize.width + 7) >> 3;
        float[][] inverseSigma = null;
        float invModularSigma = 0f;
        int colors = this.getColorChannelCount();
        if (this.header.encoding == FrameFlags.VARDCT) {
            inverseSigma = new float[blockHeight][blockWidth];
            float globalScale = 65536.0f / this.lfGlobal.globalScale;
            for (int y = 0; y < blockHeight; y++) {
                int lfY = y >> 8;
                int bY = y - (lfY << 8);
                int lfR = lfY * this.lfGroupRowStride;
                for (int x = 0; x < blockWidth; x++) {
                    int lfX = x >> 8;
                    int bX = x - (lfX << 8);
                    LFGroup lfg = this.lfGroups[lfR + lfX];
                    int hf = lfg.hfMetadata.hfMultiplier[bY][bX];
                    int sharpness = lfg.hfMetadata.hfStreamBuffer[3][bY][bX];
                    if (sharpness < 0 || sharpness > 7) {
                        throw new InvalidBitstreamException("Invalid EPF Sharpness: " + sharpness);
                    }
                    for (int c = 0; c < 3; c++) {
                        float sigma = globalScale * this.header.restorationFilter.epfSharpLut[sharpness] / hf;
                        inverseSigma[y][x] = 1.0f / sigma;
                    }
                }
            }
        } else {
            invModularSigma = 1f / this.header.restorationFilter.epfSigmaForModular;
        }

        ImageBuffer[] outputBuffer = new ImageBuffer[colors];
        for (int c = 0; c < colors; c++) {
            this.buffer[c].castToFloat(this.globalMetadata.getBitDepthHeader().bitsPerSample);
            outputBuffer[c] = new ImageBuffer(ImageBuffer.TYPE_FLOAT, paddedSize.height, paddedSize.width);
        }

        for (int i = 0; i < 3; i++) {
            if (i == 0 && this.header.restorationFilter.epfIterations < 3) {
                continue;
            }
            if (i == 2 && this.header.restorationFilter.epfIterations < 2) {
                break;
            }
            float[][][] inputBuffers = Stream.of(this.buffer).limit(colors)
                .map(ImageBuffer::getFloatBuffer).toArray(float[][][]::new);
            float[][][] outputBuffers = Stream.of(outputBuffer).limit(colors)
                .map(ImageBuffer::getFloatBuffer).toArray(float[][][]::new);
            float sigmaScale;
            if (i == 0) {
                sigmaScale = stepMultiplier * this.header.restorationFilter.epfPass0SigmaScale;
            } else if (i == 2) {
                sigmaScale = stepMultiplier * this.header.restorationFilter.epfPass2SigmaScale;
            } else {
                sigmaScale = stepMultiplier;
            }
            Point[] crossList = i == 0 ? epfDoubleCross : epfCross;
            /* the filter mirrors at the edge of the frame, not at the edge of the padded buffer */
            Dimension frameSize = this.bounds.size;
            float[] sumChannels = new float[colors];
            for (int y = 0; y < paddedSize.height; y++) {
                for (int x = 0; x < paddedSize.width; x++) {
                    float s;
                    if (this.header.encoding == FrameFlags.VARDCT) {
                        s = inverseSigma[y >> 3][x >> 3];
                    } else {
                        s = invModularSigma;
                    }
                    if (s != s || s > (1f / 0.3f)) {
                        for (int c = 0; c < outputBuffers.length; c++) {
                            outputBuffers[c][y][x] = inputBuffers[c][y][x];
                        }
                        continue;
                    }
                    float sumWeights = 0f;
                    Arrays.fill(sumChannels, 0.0f);
                    for (Point cross : crossList) {
                        float dist = i == 2 ? this.epfDistance2(inputBuffers, colors, y, x, cross, frameSize)
                            : this.epfDistance1(inputBuffers, colors, y, x, cross, frameSize);
                        float weight = this.epfWeight(sigmaScale, dist, s, y, x);
                        sumWeights += weight;
                        int mY = MathHelper.mirrorCoordinate(y + cross.y, frameSize.height);
                        int mX = MathHelper.mirrorCoordinate(x + cross.x, frameSize.width);
                        for (int c = 0; c < colors; c++) {
                            sumChannels[c] += inputBuffers[c][mY][mX] * weight;
                        }
                    }
                    for (int c = 0; c < outputBuffers.length; c++) {
                        outputBuffers[c][y][x] = sumChannels[c] / sumWeights;
                    }
                }
            }
            for (int c = 0; c < colors; c++) {
                /* swapping lets us reuse the output buffer without reallocating */
                ImageBuffer tmp = this.buffer[c];
                this.buffer[c] = outputBuffer[c];
                outputBuffer[c] = tmp;
            }
        }
    }

    private float epfDistance1(float[][][] buffer, int colors, int basePosY, int basePosX,
        Point dCross, Dimension frameSize)
    {
        float dist = 0f;
        for (int c = 0; c < 3; c++) {
            int i = colors == 1 ? 0 : c;
            float[][] buffC = buffer[i];
            float scale = this.header.restorationFilter.epfChannelScale[c];
            for (Point cross : epfCross) {
                int pY = MathHelper.mirrorCoordinate(basePosY + cross.y, frameSize.height);
                int pX = MathHelper.mirrorCoordinate(basePosX + cross.x, frameSize.width);
                int dY = MathHelper.mirrorCoordinate(basePosY + dCross.y + cross.y, frameSize.height);
                int dX = MathHelper.mirrorCoordinate(basePosX + dCross.x + cross.x, frameSize.width);
                dist += Math.abs(buffC[pY][pX] - buffC[dY][dX]) * scale;
            }
        }

        return dist;
    }

    private float epfDistance2(float[][][] buffer, int colors, int basePosY, int basePosX,
        Point cross, Dimension frameSize)
    {
        float dist = 0f;
        for (int c = 0; c < 3; c++) {
            int i = colors == 1 ? 0 : c;
            float[][] buffC = buffer[i];
            int dY = MathHelper.mirrorCoordinate(basePosY + cross.y, frameSize.height);
            int dX = MathHelper.mirrorCoordinate(basePosX + cross.x, frameSize.width);
            dist += Math.abs(buffC[basePosY][basePosX] - buffC[dY][dX])
                * this.header.restorationFilter.epfChannelScale[c];
        }
        return dist;
    }

    private float epfWeight(float sigmaScale, float distance, float inverseSigma, int refY, int refX)
    {
        int modY = refY & 0b111;
        int modX = refX & 0b111;
        if (modY == 0 || modY == 7 || modX == 0 || modX == 7) {
            distance *= this.header.restorationFilter.epfBorderSadMul;
        }

        float v = 1f - distance * sigmaScale * inverseSigma;
        return v < 0f ? 0f : v;
    }

    private void invertSubsampling()
    {
        for (int c = 0; c < 3; c++) {
            int xShift = this.header.jpegUpsamplingX[c];
            while (xShift-- > 0) {
                ImageBuffer oldBuffer = this.buffer[c];
                oldBuffer.castToFloat(this.globalMetadata.getBitDepthHeader().bitsPerSample);
                float[][] oldChannel = oldBuffer.getFloatBuffer();
                ImageBuffer newBuffer = new ImageBuffer(ImageBuffer.TYPE_FLOAT, oldBuffer.height, oldBuffer.width * 2);
                float[][] newChannel = newBuffer.getFloatBuffer();
                for (int y = 0; y < oldChannel.length; y++) {
                    float[] oldRow = oldChannel[y];
                    float[] newRow = newChannel[y];
                    for (int x = 0; x < oldRow.length; x++) {
                        float b75 = 0.75f * oldRow[x];
                        newRow[2 * x] = b75 + 0.25f * oldRow[x == 0 ? 0 : x - 1];
                        newRow[2 * x + 1] = b75 + 0.25f * oldRow[x + 1 == oldRow.length ? oldRow.length - 1 : x + 1];
                    }
                }
                this.buffer[c] = newBuffer;
            }
            int yShift = this.header.jpegUpsamplingY[c];
            while (yShift-- > 0) {
                ImageBuffer oldBuffer = this.buffer[c];
                oldBuffer.castToFloat(this.globalMetadata.getBitDepthHeader().bitsPerSample);
                float[][] oldChannel = oldBuffer.getFloatBuffer();
                ImageBuffer newBuffer = new ImageBuffer(ImageBuffer.TYPE_FLOAT, oldBuffer.height * 2, oldBuffer.width);
                float[][] newChannel = newBuffer.getFloatBuffer();
                for (int y = 0; y < oldChannel.length; y++) {
                    float[] oldRow = oldChannel[y];
                    float[] oldRowPrev = oldChannel[y == 0 ? 0 : y - 1];
                    float[] oldRowNext = oldChannel[y + 1 == oldChannel.length ? oldChannel.length - 1 : y + 1];
                    float[] firstNewRow = newChannel[2 * y];
                    float[] secondNewRow = newChannel[2 * y + 1];
                    for (int x = 0; x < oldRow.length; x++) {
                        float b75 = 0.75f * oldRow[x];
                        firstNewRow[x] = b75 + 0.25f * oldRowPrev[x];
                        secondNewRow[x] = b75 + 0.25f * oldRowNext[x];
                    }
                }
                this.buffer[c] = newBuffer;
            }
        }
    }

    public void upsample()
    {
        for (int c = 0; c < this.buffer.length; c++) {
            this.buffer[c] = this.performUpsampling(this.buffer[c], c);
        }
        this.bounds.size.height *= this.header.upsampling;
        this.bounds.size.width *= this.header.upsampling;
        this.bounds.origin.y *= this.header.upsampling;
        this.bounds.origin.x *= this.header.upsampling;
        this.groupRowStride = MathHelper.ceilDiv(this.bounds.size.width, this.header.groupDim);
        this.lfGroupRowStride = MathHelper.ceilDiv(this.bounds.size.width, this.header.groupDim << 3);
        this.numGroups = this.groupRowStride * MathHelper.ceilDiv(this.bounds.size.height, this.header.groupDim);
        this.numLFGroups =
            this.lfGroupRowStride * MathHelper.ceilDiv(this.bounds.size.height, this.header.groupDim << 3);
    }

    public void renderSplines()
    {
        if (this.lfGlobal.splines == null) {
            return;
        }
        for (int s = 0; s < this.lfGlobal.splines.numSplines; s++) {
            Spline spline = new Spline(s, this.lfGlobal.splines.controlPoints[s]);
            spline.renderSpline(this);
        }
    }

    public void initializeNoise(long seed0)
    {
        if (this.lfGlobal.noiseParameters == null) {
            return;
        }
        int colors = this.getColorChannelCount();
        float[][][] localNoiseBuffer = new float[colors][this.bounds.size.height][this.bounds.size.width];
        for (int group = 0; group < this.numGroups; group++) {
            Point groupLocation = this.getGroupLocation(group);
            int y0 = groupLocation.y << this.header.logGroupDim;
            int x0 = groupLocation.x << this.header.logGroupDim;
            long seed1 = ((x0 & 0xFF_FF_FF_FFL) << 32) | (y0 & 0xFF_FF_FF_FFL);
            int ySize = Math.min(this.header.groupDim, this.header.bounds.size.height - y0);
            int xSize = Math.min(this.header.groupDim, this.header.bounds.size.width - x0);
            XorShiro rng = new XorShiro(seed0, seed1);
            int[] bits = new int[16];
            for (int c = 0; c < localNoiseBuffer.length; c++) {
                for (int y = 0; y < ySize; y++) {
                    for (int x = 0; x < xSize; x += 16) {
                        rng.fill(bits);
                        for (int i = 0; i < 16 && x + i < xSize; i++) {
                            int f = (bits[i] >>> 9) | 0x3f_80_00_00;
                            localNoiseBuffer[c][y0 + y][x0 + x + i] = Float.intBitsToFloat(f);
                        }
                    }
                }
            }
        }
        this.noiseBuffer = new float[colors][this.bounds.size.height][this.bounds.size.width];
        for (int c = 0; c < colors; c++) {
            for (int y = 0; y < this.bounds.size.height; y++) {
                for (int x = 0; x < this.bounds.size.width; x++) {
                    for (int iy = 0; iy < 5; iy++) {
                        for (int ix = 0; ix < 5; ix++) {
                            int cy = MathHelper.mirrorCoordinate(y + iy - 2, this.bounds.size.height);
                            int cx = MathHelper.mirrorCoordinate(x + ix - 2, this.bounds.size.width);
                            this.noiseBuffer[c][y][x] += localNoiseBuffer[c][cy][cx] * laplacian[iy][ix];
                        }
                    }
                }
            }
        }
    }

    public void synthesizeNoise()
    {
        if (this.lfGlobal.noiseParameters == null) {
            return;
        }
        final float[] lut = this.lfGlobal.noiseParameters;
        float[][][] buffers = new float[3][][];
        for (int c = 0; c < 3; c++) {
            this.buffer[c].castToFloat(this.globalMetadata.getBitDepthHeader().bitsPerSample);
            buffers[c] = this.buffer[c].getFloatBuffer();
        }
        for (int y = 0; y < this.bounds.size.height; y++) {
            for (int x = 0; x < this.bounds.size.width; x++) {
                float inScaledR = buffers[1][y][x] + buffers[0][y][x];
                inScaledR = inScaledR < 0f ? 0f : 3f * inScaledR;
                float inScaledG = buffers[1][y][x] - buffers[0][y][x];
                inScaledG = inScaledG < 0f ? 0f : 3f * inScaledG;
                int intInR;
                float fracInR;
                if (inScaledR >= 7.0f) {
                    intInR = 6;
                    fracInR = 1.0f;
                } else {
                    intInR = (int)inScaledR;
                    fracInR = inScaledR - intInR;
                }
                int intInG;
                float fracInG;
                if (inScaledG >= 7.0f) {
                    intInG = 6;
                    fracInG = 1.0f;
                } else {
                    intInG = (int)inScaledG;
                    fracInG = inScaledG - intInG;
                }
                float sr = (lut[intInR + 1] - lut[intInR]) * fracInR + lut[intInR];
                float sg = (lut[intInG + 1] - lut[intInG]) * fracInG + lut[intInG];
                sr = MathHelper.clampAsc(sr, 0.0f, 1.0f);
                sg = MathHelper.clampAsc(sg, 0.0f, 1.0f);
                float nr = sr * (0.00171875f * this.noiseBuffer[0][y][x] + 0.21828125f * this.noiseBuffer[2][y][x]);
                float ng = sg * (0.00171875f * this.noiseBuffer[1][y][x] + 0.21828125f * this.noiseBuffer[2][y][x]);
                float nrg = nr + ng;
                buffers[1][y][x] += nrg;
                buffers[0][y][x] += this.lfGlobal.lfChanCorr.baseCorrelationX * nrg + nr - ng;
                buffers[2][y][x] += this.lfGlobal.lfChanCorr.baseCorrelationB * nrg;
            }
        }
    }

    public LFGlobal getLFGlobal()
    {
        return this.lfGlobal;
    }

    public HFGlobal getHFGlobal()
    {
        return this.hfGlobal;
    }

    public HFPass getHFPass(int index)
    {
        return this.passes[index].hfPass;
    }

    public LFGroup getLFGroupForGroup(int groupID)
    {
        Point pos = this.getGroupLocation(groupID);
        return this.lfGroups[(pos.y >> 3) * this.lfGroupRowStride + (pos.x >> 3)];
    }

    public int getNumLFGroups()
    {
        return this.numLFGroups;
    }

    public int getNumGroups()
    {
        return this.numGroups;
    }

    public int getGroupRowStride()
    {
        return this.groupRowStride;
    }

    public int getLFGroupRowStride()
    {
        return this.lfGroupRowStride;
    }

    public ImageBuffer[] getBuffer()
    {
        return this.buffer;
    }

    /**
     * Returns the bit depth of the frame buffer channel {@code c}. This is not
     * {@code globalMetadata.getBitDepthHeader(c)}: a frame has three color channels if it is XYB
     * or VarDCT, even if the image is grayscale.
     */
    private BitDepthHeader getBitDepthHeader(int c)
    {
        int colors = this.getColorChannelCount();
        return c < colors ? this.globalMetadata.getBitDepthHeader()
            : this.globalMetadata.getExtraChannelInfo(c - colors).bitDepth;
    }

    public int getColorChannelCount()
    {
        return this.globalMetadata.isXYBEncoded() || this.header.encoding == FrameFlags.VARDCT
            ? 3 : this.globalMetadata.getColorChannelCount();
    }

    public boolean isDecoded()
    {
        return this.decoded;
    }

    public Point getGroupLocation(int groupID)
    {
        return new Point(groupID / this.groupRowStride, groupID % this.groupRowStride);
    }

    /**
     * returns the location of the LF Group, in LF Group units
     */
    public Point getLFGroupLocation(int lfGroupID)
    {
        return new Point(lfGroupID / this.lfGroupRowStride, lfGroupID % this.lfGroupRowStride);
    }

    /*
     * @return The position of this group within this LF Group, 1-incrementing
     */
    public Point groupPosInLFGroup(int lfGroupID, int groupID)
    {
        Point gr = this.getGroupLocation(groupID);
        Point lf = this.getLFGroupLocation(lfGroupID);
        gr.y -= lf.y << 3;
        gr.x -= lf.x << 3;
        return gr;
    }

    public Dimension getGroupSize(int groupID)
    {
        Point pos = this.getGroupLocation(groupID);
        Dimension paddedSize = this.getPaddedFrameSize();
        int height = Math.min(this.header.groupDim, paddedSize.height - pos.y * this.header.groupDim);
        int width = Math.min(this.header.groupDim, paddedSize.width - pos.x * this.header.groupDim);
        return new Dimension(height, width);
    }

    /**
     * returns the size of the LF Group, in pixels
     */
    public Dimension getLFGroupSize(int lfGroupID)
    {
        Point pos = this.getLFGroupLocation(lfGroupID);
        Dimension paddedSize = this.getPaddedFrameSize();
        int height = Math.min(this.header.lfGroupDim, paddedSize.height - pos.y * this.header.lfGroupDim);
        int width = Math.min(this.header.lfGroupDim, paddedSize.width - pos.x * this.header.lfGroupDim);
        return new Dimension(height, width);
    }

    public Dimension getPaddedFrameSize()
    {
        int factorY = 1 << IntStream.of(this.header.jpegUpsamplingY).max().getAsInt();
        int factorX = 1 << IntStream.of(this.header.jpegUpsamplingX).max().getAsInt();
        int height, width;
        if (this.header.encoding == FrameFlags.VARDCT) {
            height = (this.bounds.size.height + 7) >> 3;
            width = (this.bounds.size.width + 7) >> 3;
        } else {
            height = this.bounds.size.height;
            width = this.bounds.size.width;
        }
        height = MathHelper.ceilDiv(height, factorY);
        width = MathHelper.ceilDiv(width, factorX);
        if (this.header.encoding == FrameFlags.VARDCT) {
            return new Dimension((height * factorY) << 3, (width * factorX) << 3);
        } else {
            return new Dimension(height * factorY, width * factorX);
        }
    }

    public Dimension getModularFrameSize()
    {
        return this.bounds.size;
    }

    public MATree getGlobalTree()
    {
        return this.globalTree;
    }

    public void setGlobalTree(MATree tree)
    {
        this.globalTree = tree;
    }

    public int getGroupBlockDim()
    {
        return this.header.groupDim >> 3;
    }

    public boolean isVisible()
    {
        return (this.header.type == FrameFlags.REGULAR_FRAME || this.header.type == FrameFlags.SKIP_PROGRESSIVE)
            && (this.header.duration != 0 || this.header.isLast);
    }

    public void printDebugInfo()
    {
        this.loggers.log(Loggers.LOG_VERBOSE, "Frame Info:");
        this.loggers.log(Loggers.LOG_VERBOSE, "    Encoding: %s",
            this.header.encoding == FrameFlags.VARDCT ? "VarDCT" : "Modular");
        String type = this.header.type == FrameFlags.REGULAR_FRAME ? "Regular"
            : this.header.type == FrameFlags.LF_FRAME ? "LF Frame"
                : this.header.type == FrameFlags.REFERENCE_ONLY ? "Reference Only"
                    : this.header.type == FrameFlags.SKIP_PROGRESSIVE ? "Skip Progressive"
                        : "????";
        this.loggers.log(Loggers.LOG_VERBOSE, "    Type: %s", type);
        this.loggers.log(Loggers.LOG_VERBOSE, "    Size: %dx%d", this.bounds.size.width, this.bounds.size.height);
        this.loggers.log(Loggers.LOG_VERBOSE, "    Origin: (%d, %d)", this.bounds.origin.x, this.bounds.origin.y);
        this.loggers.log(Loggers.LOG_VERBOSE, "    YCbCr: %b", this.header.doYCbCr);
    }

    public Loggers getLoggers()
    {
        return this.loggers;
    }
}
