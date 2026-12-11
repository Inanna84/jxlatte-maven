package com.traneptora.jxlatte.frame.modular;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.traneptora.jxlatte.entropy.EntropyStream;
import com.traneptora.jxlatte.frame.Frame;
import com.traneptora.jxlatte.io.Bitreader;
import com.traneptora.jxlatte.io.InvalidBitstreamException;
import com.traneptora.jxlatte.io.Loggers;
import com.traneptora.jxlatte.util.Dimension;

public class ModularStream
    implements Iterable<ModularChannel>
{

    private static final int[][] kDeltaPalette = {
        {0, 0, 0}, {4, 4, 4}, {11, 0, 0}, {0, 0, -13}, {0, -12, 0}, {-10, -10, -10},
        {-18, -18, -18}, {-27, -27, -27}, {-18, -18, 0}, {0, 0, -32}, {-32, 0, 0}, {-37, -37, -37},
        {0, -32, -32}, {24, 24, 45}, {50, 50, 50}, {-45, -24, -24}, {-24, -45, -45}, {0, -24, -24},
        {-34, -34, 0}, {-24, 0, -24}, {-45, -45, -24}, {64, 64, 64}, {-32, 0, -32}, {0, -32, 0},
        {-32, 0, 32}, {-24, -45, -24}, {45, 24, 45}, {24, -24, -45}, {-45, -24, 24}, {80, 80, 80},
        {64, 0, 0}, {0, 0, -64}, {0, -64, -64}, {-24, -24, 45}, {96, 96, 96}, {64, 64, 0},
        {45, -24, -24}, {34, -34, 0}, {112, 112, 112}, {24, -45, -45}, {45, 45, -24}, {0, -32, 32},
        {24, -24, 45}, {0, 96, 96}, {45, -24, 24}, {24, -45, -24}, {-24, -45, 24}, {0, -64, 0},
        {96, 0, 0}, {128, 128, 128}, {64, 0, 64}, {144, 144, 144}, {96, 96, 0}, {-36, -36, 36},
        {45, -24, -45}, {45, -45, -24}, {0, 0, -96}, {0, 128, 128}, {0, 96, 0}, {45, 24, -45},
        {-128, 0, 0}, {24, -45, 24}, {-45, 24, -45}, {64, 0, -64}, {64, -64, -64}, {96, 0, 96},
        {45, -45, 24}, {24, 45, -45}, {64, 64, -64}, {128, 128, 0}, {0, 0, -128}, {-24, 45, -45},
    };

    private static final int[][] permutationLut = new int[][] {
        {0, 1, 2}, {1, 2, 0}, {2, 0, 1},
        {0, 2, 1}, {1, 0, 2}, {2, 1, 0},
    };

    private int nbMetaChannels = 0;
    private int streamIndex;
    private int distMultiplier;

    private MATree tree;
    private WPParams wpParams;
    private TransformInfo[] transforms;
    private Frame frame;
    private EntropyStream stream = null;
    private boolean transformed = false;
    private Loggers loggers;

    private List<ModularChannel> channels = new ArrayList<>();

    private Map<Integer, SqueezeParam[]> squeezeMap = new HashMap<>();

    public ModularStream(Bitreader reader, Frame frame,
        int streamIndex, int channelCount, int ecStart)
        throws IOException
    {
        this(reader, frame, streamIndex, channelCount, ecStart, null);
    }

    public ModularStream(Bitreader reader, Frame frame,
        int streamIndex, ModularChannel[] channelArray)
        throws IOException
    {
        this(reader, frame, streamIndex, channelArray.length, 0, channelArray);
    }

    private ModularStream(Bitreader reader, Frame frame, int streamIndex,
        int channelCount, int ecStart, ModularChannel[] channelArray)
        throws IOException
    {
        this.frame = frame;
        this.loggers = frame.getLoggers();
        this.streamIndex = streamIndex;
        if (channelCount == 0) {
            this.tree = null;
            this.wpParams = null;
            this.transforms = new TransformInfo[0];
            this.distMultiplier = 1;
            return;
        }
        boolean useGlobalTree = reader.readBool();
        this.wpParams = new WPParams(reader);
        int nbTransforms = reader.readU32(0, 0, 1, 0, 2, 4, 18, 8);
        this.transforms = new TransformInfo[nbTransforms];
        for (int i = 0; i < nbTransforms; i++) {
            this.transforms[i] = new TransformInfo(reader);
        }

        if (channelArray == null) {
            Dimension size = frame.getModularFrameSize();
            for (int i = 0; i < channelCount; i++) {
                int dimShift = i < ecStart ? 0 : frame.globalMetadata.getExtraChannelInfo(i - ecStart).dimShift;
                this.channels.add(new ModularChannel(size.height, size.width, dimShift, dimShift));
            }
        } else {
            this.channels.addAll(Arrays.asList(channelArray));
        }

        this.loggers.log(Loggers.LOG_TRACE, "Transforms: %s", (Object)this.transforms);
        for (int i = 0; i < nbTransforms; i++) {
            if (this.transforms[i].tr == TransformInfo.PALETTE) {
                if (this.transforms[i].beginC < this.nbMetaChannels) {
                    this.nbMetaChannels += 2 - this.transforms[i].numC;
                } else {
                    this.nbMetaChannels++;
                }
                int start = this.transforms[i].beginC + 1;
                for (int j = start; j < this.transforms[i].beginC + this.transforms[i].numC; j++) {
                    this.channels.remove(start);
                }
                if (this.transforms[i].nbDeltas > 0 && this.transforms[i].dPred == 6) {
                    this.channels.get(this.transforms[i].beginC).forceWP = true;
                }
                this.channels.add(0, new ModularChannel(this.transforms[i].numC, this.transforms[i].nbColors, -1, -1));
            } else if (this.transforms[i].tr == TransformInfo.SQUEEZE) {
                List<SqueezeParam> squeezeList = new ArrayList<>();
                if (this.transforms[i].sp.length == 0) {
                    int first = this.nbMetaChannels;
                    int count = this.channels.size() - first;
                    Dimension size = new Dimension(this.channels.get(0).size);
                    if (count > 2 && size.equals(this.channels.get(first + 1).size)) {
                        squeezeList.add(new SqueezeParam(true, false, first + 1, 2));
                        squeezeList.add(new SqueezeParam(false, false, first + 1, 2));
                    }
                    if (size.height >= size.width && size.height > 8) {
                        squeezeList.add(new SqueezeParam(false, true, first, count));
                        size.height = (size.height + 1) / 2;
                    }
                    while (size.width > 8 || size.height > 8) {
                        if (size.width > 8) {
                            squeezeList.add(new SqueezeParam(true, true, first, count));
                            size.width = (size.width + 1) / 2;
                        }
                        if (size.height > 8) {
                            squeezeList.add(new SqueezeParam(false, true, first, count));
                            size.height = (size.height + 1) / 2;
                        }
                    }
                } else {
                    squeezeList.addAll(Arrays.asList(this.transforms[i].sp));
                }
                SqueezeParam[] spa = squeezeList.stream().toArray(SqueezeParam[]::new);
                this.squeezeMap.put(i, spa);
                for (SqueezeParam element : spa) {
                    int begin = element.beginC;
                    int end = begin + element.numC - 1;
                    int offset = element.inPlace ? end + 1 : this.channels.size();
                    if (begin < this.nbMetaChannels) {
                        if (!element.inPlace) {
                            throw new InvalidBitstreamException("squeeze meta must be in place");
                        }
                        if (end >= this.nbMetaChannels) {
                            throw new InvalidBitstreamException("squeeze meta must end in meta");
                        }
                        this.nbMetaChannels += element.numC;
                    }
                    for (int k = begin; k <= end; k++) {
                        ModularChannel residu;
                        ModularChannel chan = this.channels.get(k);
                        int r = offset + k - begin;
                        if (element.horizontal) {
                            int w = chan.size.width;
                            chan.size.width = (w + 1) / 2;
                            chan.hshift++;
                            residu = ModularChannel.copyOf(chan);
                            residu.size.width = w / 2;
                        } else {
                            int h = chan.size.height;
                            chan.size.height = (h + 1) / 2;
                            chan.vshift++;
                            residu = ModularChannel.copyOf(chan);
                            residu.size.height = h / 2;
                        }
                        this.channels.add(r, residu);
                    }
                }
            } else if (this.transforms[i].tr == TransformInfo.RCT) {
                // RCT doesn't modify the channel list
                continue;
            } else {
                throw new InvalidBitstreamException("Illegal Transform " + i + ": " + this.transforms[i].tr);
            }
        }
        if (!useGlobalTree) {
            this.tree = MATree.readTree(this.loggers, reader);
            this.loggers.log(Loggers.LOG_TRACE, "tree: %s", this.tree);
        } else {
            this.tree = frame.getGlobalTree();
        }
        this.stream = new EntropyStream(this.tree.getStream());

        this.distMultiplier = this.channels.stream().mapToInt(c -> c.size.width).reduce(0, Math::max);
        this.loggers.log(Loggers.LOG_TRACE, "channels: %s", this.channels);
    }

    public void decodeChannels(Bitreader reader)
        throws IOException
    {
        this.decodeChannels(reader, false);
    }

    public void decodeChannels(Bitreader reader, boolean partial)
        throws IOException
    {
        int groupDim = this.frame.getFrameHeader().groupDim;
        int channelIndex = 0;
        for (int i = 0; i < this.channels.size(); i++) {
            ModularChannel channel = this.getChannel(i);
            if (partial && i >= this.nbMetaChannels
                && (channel.size.height > groupDim || channel.size.width > groupDim)) {
                break;
            }
            if (channel.size.width == 0 || channel.size.height == 0) {
                channel.allocate();
            } else {
                channel.decode(reader, this.stream, this.wpParams, this.tree, this, channelIndex, this.streamIndex,
                    this.distMultiplier,
                    this.loggers);
                channelIndex++;
            }
        }
        if (this.stream != null && !this.stream.validateFinalState()) {
            throw new InvalidBitstreamException(String.format(
                "Illegal final modular state at stream index: %d", this.streamIndex));
        }
        if (!partial) {
            this.applyTransforms();
        }
    }

    public int getEncodedChannelCount()
    {
        return this.channels.size();
    }

    public ModularChannel getChannel(int index)
    {
        return this.channels.get(index);
    }

    @Override
    public Iterator<ModularChannel> iterator()
    {
        return this.channels.iterator();
    }

    public void applyTransforms()
        throws InvalidBitstreamException
    {
        if (this.transformed) {
            return;
        }
        this.transformed = true;
        for (int i = this.transforms.length - 1; i >= 0; i--) {
            if (this.transforms[i].tr == TransformInfo.SQUEEZE) {
                SqueezeParam[] spa = this.squeezeMap.get(i);
                for (int j = spa.length - 1; j >= 0; j--) {
                    SqueezeParam sp = spa[j];
                    int begin = sp.beginC;
                    int end = begin + sp.numC - 1;
                    int offset = sp.inPlace ? end + 1 : this.channels.size() + begin - end - 1;
                    for (int c = begin; c <= end; c++) {
                        int r = offset + c - begin;
                        ModularChannel chan = this.getChannel(c);
                        ModularChannel residu = this.getChannel(r);
                        ModularChannel output;
                        if (sp.horizontal) {
                            ModularChannel outputInfo = new ModularChannel(chan.size.height,
                                chan.size.width + residu.size.width, chan.vshift, chan.hshift - 1);
                            output = ModularChannel.inverseHorizontalSqueeze(outputInfo, chan, residu);
                        } else {
                            ModularChannel outputInfo = new ModularChannel(chan.size.height + residu.size.height,
                                chan.size.width, chan.vshift - 1, chan.hshift);
                            output = ModularChannel.inverseVerticalSqueeze(outputInfo, chan, residu);
                        }
                        this.channels.set(c, output);
                    }
                    for (int c = 0; c < end - begin + 1; c++) {
                        this.channels.remove(offset);
                    }
                }
            } else if (this.transforms[i].tr == TransformInfo.RCT) {
                int permutation = this.transforms[i].rctType / 7;
                int type = this.transforms[i].rctType % 7;
                ModularChannel[] v = new ModularChannel[3];
                int start = this.transforms[i].beginC;
                for (int j = 0; j < 3; j++) {
                    v[j] = this.getChannel(start + j);
                }
                int height = v[0].size.height;
                int width = v[0].size.width;
                if (!v[1].size.equals(v[0].size) || !v[2].size.equals(v[1].size)) {
                    throw new InvalidBitstreamException("RCT must be performed on three equal size channels");
                }
                switch (type) {
                    case 0:
                        break;

                    case 1:
                        for (int y = 0; y < height; y++) {
                            for (int x = 0; x < width; x++) {
                                v[2].buffer[y][x] += v[0].buffer[y][x];
                            }
                        }
                        break;

                    case 2:
                        for (int y = 0; y < height; y++) {
                            for (int x = 0; x < width; x++) {
                                v[1].buffer[y][x] += v[0].buffer[y][x];
                            }
                        }
                        break;

                    case 3:
                        for (int y = 0; y < height; y++) {
                            for (int x = 0; x < width; x++) {
                                final int a = v[0].buffer[y][x];
                                v[2].buffer[y][x] += a;
                                v[1].buffer[y][x] += a;
                            }
                        }
                        break;

                    case 4:
                        for (int y = 0; y < height; y++) {
                            for (int x = 0; x < width; x++) {
                                v[1].buffer[y][x] += (v[0].buffer[y][x] + v[2].buffer[y][x]) >> 1;
                            }
                        }
                        break;

                    case 5:
                        for (int y = 0; y < height; y++) {
                            for (int x = 0; x < width; x++) {
                                final int a = v[0].buffer[y][x];
                                final int ac = a + v[2].buffer[y][x];
                                v[1].buffer[y][x] += (a + ac) >> 1;
                                v[2].buffer[y][x] = ac;
                            }
                        }
                        break;

                    case 6:
                        for (int y = 0; y < height; y++) {
                            for (int x = 0; x < width; x++) {
                                final int b = v[1].buffer[y][x];
                                final int c = v[2].buffer[y][x];
                                final int tmp = v[0].buffer[y][x] - (c >> 1);
                                final int f = tmp - (b >> 1);
                                v[0].buffer[y][x] = f + b;
                                v[1].buffer[y][x] = c + tmp;
                                v[2].buffer[y][x] = f;
                            }
                        }
                        break;

                    default:
                        throw new IllegalStateException("Challenge complete how did we get here");
                }
                for (int j = 0; j < 3; j++) {
                    this.channels.set(start + permutationLut[permutation][j], v[j]);
                }
            } else if (this.transforms[i].tr == TransformInfo.PALETTE) {
                int first = this.transforms[i].beginC + 1;
                int endC = this.transforms[i].beginC + this.transforms[i].numC - 1;
                int last = endC + 1;
                int bitDepth = this.frame.globalMetadata.getBitDepthHeader().bitsPerSample;
                ModularChannel firstChannel = this.getChannel(first);
                ModularChannel c0 = this.getChannel(0);
                for (int j = first + 1; j <= last; j++) {
                    this.channels.add(j, ModularChannel.copyOf(firstChannel));
                }
                for (int c = 0; c < this.transforms[i].numC; c++) {
                    ModularChannel chan = this.getChannel(first + c);
                    for (int y = 0; y < firstChannel.size.height; y++) {
                        for (int x = 0; x < firstChannel.size.width; x++) {
                            int index = chan.buffer[y][x];
                            boolean isDelta = index < this.transforms[i].nbDeltas;
                            int value;
                            if (index >= 0 && index < this.transforms[i].nbColors) {
                                value = c0.buffer[c][index];
                            } else if (index >= this.transforms[i].nbColors) {
                                index -= this.transforms[i].nbColors;
                                if (index < 64) {
                                    value = ((index >> (2 * c)) % 4) * ((1 << bitDepth) - 1) / 4
                                        + (1 << Math.max(0, bitDepth - 3));
                                } else {
                                    index -= 64;
                                    for (int k = 0; k < c; k++) {
                                        index /= 5;
                                    }
                                    value = (index % 5) * ((1 << bitDepth) - 1) / 4;
                                }
                            } else if (c < 3) {
                                index = (-index - 1) % 143;
                                value = kDeltaPalette[(index + 1) >> 1][c];
                                if ((index & 1) == 0) {
                                    value = -value;
                                }
                                if (bitDepth > 8) {
                                    value <<= Math.min(bitDepth, 24) - 8;
                                }
                            } else {
                                value = 0;
                            }
                            chan.buffer[y][x] = value;
                            if (isDelta) {
                                chan.buffer[y][x] += (int)chan.prediction(y, x, this.transforms[i].dPred);
                            }
                        }
                    }
                }
                this.channels.remove(0);
                if (this.transforms[i].beginC < this.nbMetaChannels) {
                    this.nbMetaChannels -= 2 - this.transforms[i].numC;
                } else {
                    this.nbMetaChannels--;
                }
            }
        }
    }

    public EntropyStream getEntropyStream()
    {
        return this.stream;
    }

    public int[][][] getDecodedBuffer()
    {
        int[][][] bands = new int[this.channels.size()][][];
        for (int i = 0; i < bands.length; i++) {
            bands[i] = this.getChannel(i).buffer;
        }
        return bands;
    }
}
