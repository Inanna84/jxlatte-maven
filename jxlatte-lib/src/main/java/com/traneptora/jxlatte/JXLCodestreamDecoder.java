package com.traneptora.jxlatte;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import com.traneptora.jxlatte.bundle.BitDepthHeader;
import com.traneptora.jxlatte.bundle.BlendingInfo;
import com.traneptora.jxlatte.bundle.ExtraChannelInfo;
import com.traneptora.jxlatte.bundle.ExtraChannelType;
import com.traneptora.jxlatte.bundle.ImageHeader;
import com.traneptora.jxlatte.color.ColorEncodingBundle;
import com.traneptora.jxlatte.color.ColorFlags;
import com.traneptora.jxlatte.color.OpsinInverseMatrix;
import com.traneptora.jxlatte.frame.Frame;
import com.traneptora.jxlatte.frame.FrameFlags;
import com.traneptora.jxlatte.frame.FrameHeader;
import com.traneptora.jxlatte.frame.features.Patch;
import com.traneptora.jxlatte.io.Bitreader;
import com.traneptora.jxlatte.io.Demuxer;
import com.traneptora.jxlatte.io.InvalidBitstreamException;
import com.traneptora.jxlatte.io.Loggers;
import com.traneptora.jxlatte.io.PushbackInputStream;
import com.traneptora.jxlatte.util.Dimension;
import com.traneptora.jxlatte.util.ImageBuffer;
import com.traneptora.jxlatte.util.MathHelper;
import com.traneptora.jxlatte.util.Point;
import com.traneptora.jxlatte.util.Rectangle;

public class JXLCodestreamDecoder
{

    private static void copyToCanvas(ImageBuffer canvas, Point patchStart, Point frameOffset,
        Dimension size, ImageBuffer frameBuffer)
    {
        Object[] canvasB = canvas.getBackingBuffer();
        Object[] frameB = frameBuffer.getBackingBuffer();
        for (int y = 0; y < size.height; y++) {
            System.arraycopy(frameB[y + frameOffset.y], frameOffset.x,
                canvasB[y + patchStart.y], patchStart.x, size.width);
        }
    }

    private static float[][] transposeBufferFloat(float[][] src, int orientation)
    {
        int srcHeight = src.length;
        int srcWidth = srcHeight == 0 ? 0 : src[0].length;
        if (srcHeight == 0 || srcWidth == 0) {
            return src;
        }
        int srcH1 = srcHeight - 1;
        int srcW1 = srcWidth - 1;
        float[][] dest = orientation > 4 ? new float[srcWidth][srcHeight]
            : orientation > 1 ? new float[srcHeight][srcWidth] : null;
        switch (orientation) {
            case 1:
                return src;

            case 2:
                // flip horizontally
                for (int y = 0; y < srcHeight; y++) {
                    for (int x = 0; x < srcWidth; x++) {
                        dest[y][srcW1 - x] = src[y][x];
                    }
                }
                return dest;

            case 3:
                // rotate 180 degrees
                for (int y = 0; y < srcHeight; y++) {
                    for (int x = 0; x < srcWidth; x++) {
                        dest[srcH1 - y][srcW1 - x] = src[y][x];
                    }
                }
                return dest;

            case 4:
                // flip vertically
                for (int y = 0; y < srcHeight; y++) {
                    System.arraycopy(src[y], 0, dest[srcH1 - y], 0, srcWidth);
                }
                return dest;

            case 5:
                // transpose
                for (int y = 0; y < srcHeight; y++) {
                    for (int x = 0; x < srcWidth; x++) {
                        dest[x][y] = src[y][x];
                    }
                }
                return dest;

            case 6:
                // rotate clockwise
                for (int y = 0; y < srcHeight; y++) {
                    for (int x = 0; x < srcWidth; x++) {
                        dest[x][srcH1 - y] = src[y][x];
                    }
                }
                return dest;

            case 7:
                // skew transpose
                for (int y = 0; y < srcHeight; y++) {
                    for (int x = 0; x < srcWidth; x++) {
                        dest[srcW1 - x][srcH1 - y] = src[y][x];
                    }
                }
                return dest;

            case 8:
                // rotate counterclockwise
                for (int y = 0; y < srcHeight; y++) {
                    for (int x = 0; x < srcWidth; x++) {
                        dest[srcW1 - x][y] = src[y][x];
                    }
                }
                return dest;

            default:
                throw new IllegalStateException("Challenge complete how did we get here");
        }
    }

    private static int[][] transposeBufferInt(int[][] src, int orientation)
    {
        int srcHeight = src.length;
        int srcWidth = srcHeight == 0 ? 0 : src[0].length;
        if (srcHeight == 0 || srcWidth == 0) {
            return src;
        }
        int srcH1 = srcHeight - 1;
        int srcW1 = srcWidth - 1;
        int[][] dest = orientation > 4 ? new int[srcWidth][srcHeight]
            : orientation > 1 ? new int[srcHeight][srcWidth] : null;
        switch (orientation) {
            case 1:
                return src;

            case 2:
                // flip horizontally
                for (int y = 0; y < srcHeight; y++) {
                    for (int x = 0; x < srcWidth; x++) {
                        dest[y][srcW1 - x] = src[y][x];
                    }
                }
                return dest;

            case 3:
                // rotate 180 degrees
                for (int y = 0; y < srcHeight; y++) {
                    for (int x = 0; x < srcWidth; x++) {
                        dest[srcH1 - y][srcW1 - x] = src[y][x];
                    }
                }
                return dest;

            case 4:
                // flip vertically
                for (int y = 0; y < srcHeight; y++) {
                    System.arraycopy(src[y], 0, dest[srcH1 - y], 0, srcWidth);
                }
                return dest;

            case 5:
                // transpose
                for (int y = 0; y < srcHeight; y++) {
                    for (int x = 0; x < srcWidth; x++) {
                        dest[x][y] = src[y][x];
                    }
                }
                return dest;

            case 6:
                // rotate clockwise
                for (int y = 0; y < srcHeight; y++) {
                    for (int x = 0; x < srcWidth; x++) {
                        dest[x][srcH1 - y] = src[y][x];
                    }
                }
                return dest;

            case 7:
                // skew transpose
                for (int y = 0; y < srcHeight; y++) {
                    for (int x = 0; x < srcWidth; x++) {
                        dest[srcW1 - x][srcH1 - y] = src[y][x];
                    }
                }
                return dest;

            case 8:
                // rotate counterclockwise
                for (int y = 0; y < srcHeight; y++) {
                    for (int x = 0; x < srcWidth; x++) {
                        dest[srcW1 - x][y] = src[y][x];
                    }
                }
                return dest;

            default:
                throw new IllegalStateException("Challenge complete how did we get here");
        }
    }

    private static ImageBuffer transposeBuffer(ImageBuffer src, int orientation)
    {
        if (src.isInt()) {
            return new ImageBuffer(transposeBufferInt(src.getIntBuffer(), orientation));
        } else {
            return new ImageBuffer(transposeBufferFloat(src.getFloatBuffer(), orientation));
        }
    }

    private Bitreader bitreader;
    private PushbackInputStream in;
    private ImageHeader imageHeader;
    private JXLOptions options;
    private Demuxer demuxer;
    private boolean skippedPreview = false;
    private long visibleFrames = 0L;
    private long invisibleFrames = 0L;
    private int totalFrames = 0;
    private ImageBuffer[][] reference = new ImageBuffer[4][];
    private ImageBuffer[][] lfBuffer = new ImageBuffer[5][];
    private ImageBuffer[] canvas;

    public JXLCodestreamDecoder(PushbackInputStream in, JXLOptions options, Demuxer demuxer)
    {
        this.in = in;
        this.bitreader = new Bitreader(in);
        this.options = options;
        this.demuxer = demuxer;
    }

    private void computePatches(Frame frame)
        throws InvalidBitstreamException
    {
        FrameHeader header = frame.getFrameHeader();
        ImageBuffer[] frameBuffer = frame.getBuffer();
        int colorChannels = this.imageHeader.getColorChannelCount();
        int extraChannels = this.imageHeader.getExtraChannelCount();
        Patch[] patches = frame.getLFGlobal().patches;
        for (Patch patch : patches) {
            if (patch.ref > 3) {
                throw new InvalidBitstreamException("Patch out of range");
            }
            ImageBuffer[] refBuffer = this.reference[patch.ref];
            // technically you can reference a nonexistent frame
            // you wouldn't but it's not against the rules
            if (refBuffer == null) {
                continue;
            }
            Point lowerCorner = patch.bounds.computeLowerCorner();
            if (lowerCorner.y > refBuffer[0].height || lowerCorner.x > refBuffer[0].width) {
                throw new InvalidBitstreamException("Patch too large");
            }
            for (int j = 0; j < patch.positions.length; j++) {
                int y0 = patch.positions[j].y;
                int x0 = patch.positions[j].x;
                if (y0 < 0 || x0 < 0 || patch.bounds.size.height + y0 > header.bounds.size.height ||
                    patch.bounds.size.width + x0 > header.bounds.size.width) {
                    throw new InvalidBitstreamException("Patch size out of bounds");
                }
                for (int d = 0; d < colorChannels + extraChannels; d++) {
                    int c = d < colorChannels ? 0 : d - colorChannels + 1;
                    BlendingInfo info = patch.blendingInfos[j][c];
                    if (info.mode == 0) {
                        continue;
                    }
                    if (info.mode > 3 && header.upsampling > 1 && c > 0 &&
                        header.ecUpsampling[c - 1] << this.imageHeader
                            .getExtraChannelInfo(c - 1).dimShift != header.upsampling) {
                        throw new InvalidBitstreamException("Alpha channel upsampling mismatch during patches");
                    }
                    this.blendBuffers(frameBuffer[d], frameBuffer, refBuffer, patch.positions[j],
                        patch.positions[j], patch.bounds.origin, patch.bounds.size, d,
                        frame, info, true);
                }
            }
        }
    }

    public void performColorTransforms(OpsinInverseMatrix matrix, Frame frame)
    {
        if (matrix == null && !frame.getFrameHeader().doYCbCr) {
            return;
        }
        ImageBuffer[] buffer = frame.getBuffer();
        float[][][] buffers = new float[3][][];
        int depth = this.imageHeader.getBitDepthHeader().bitsPerSample;
        for (int c = 0; c < 3; c++) {
            buffer[c].castToFloat(depth);
            buffers[c] = buffer[c].getFloatBuffer();
        }

        if (matrix != null) {
            matrix.invertXYB(buffers, this.imageHeader.getToneMapping().intensityTarget);
        }

        if (frame.getFrameHeader().doYCbCr) {
            Dimension paddedSize = frame.getPaddedFrameSize();
            for (int y = 0; y < paddedSize.height; y++) {
                for (int x = 0; x < paddedSize.width; x++) {
                    float cb = buffers[0][y][x];
                    float yh = buffers[1][y][x] + 0.50196078431372549019f;
                    float cr = buffers[2][y][x];
                    buffers[0][y][x] = yh + 1.402f * cr;
                    buffers[1][y][x] = yh - 0.34413628620102214650f * cb - 0.71413628620102214650f * cr;
                    buffers[2][y][x] = yh + 1.772f * cb;
                }
            }
        }
    }

    private static void blendAdd(ImageBuffer canvas, ImageBuffer frame, ImageBuffer ref,
        Point patchStart, Point frameOffset, Point refOffset, Dimension size)
    {
        if (frame.isInt()) {
            int[][] cb = canvas.getIntBuffer();
            int[][] rb = ref.getIntBuffer();
            int[][] fb = frame.getIntBuffer();
            for (int y = 0; y < size.height; y++) {
                int cy = y + patchStart.y;
                int fy = y + frameOffset.y;
                int ry = y + refOffset.y;
                for (int x = 0; x < size.width; x++) {
                    int cx = x + patchStart.x;
                    int fx = x + frameOffset.x;
                    int rx = x + refOffset.x;
                    cb[cy][cx] = rb[ry][rx] + fb[fy][fx];
                }
            }
        } else {
            float[][] cb = canvas.getFloatBuffer();
            float[][] rb = ref.getFloatBuffer();
            float[][] fb = frame.getFloatBuffer();
            for (int y = 0; y < size.height; y++) {
                int cy = y + patchStart.y;
                int fy = y + frameOffset.y;
                int ry = y + refOffset.y;
                for (int x = 0; x < size.width; x++) {
                    int cx = x + patchStart.x;
                    int fx = x + frameOffset.x;
                    int rx = x + refOffset.x;
                    cb[cy][cx] = rb[ry][rx] + fb[fy][fx];
                }
            }
        }
    }

    private static void blendMult(ImageBuffer canvas, ImageBuffer frame, ImageBuffer ref,
        Point patchStart, Point frameOffset, Point refOffset, Dimension size, boolean clamp)
    {
        float[][] cf = canvas.getFloatBuffer();
        float[][] rf = ref.getFloatBuffer();
        float[][] ff = frame.getFloatBuffer();
        for (int y = 0; y < size.height; y++) {
            int cy = y + patchStart.y;
            int fy = y + frameOffset.y;
            int ry = y + refOffset.y;
            for (int x = 0; x < size.width; x++) {
                int cx = x + patchStart.x;
                int fx = x + frameOffset.x;
                int rx = x + refOffset.x;
                float newSample = ff[fy][fx];
                if (clamp) {
                    newSample = MathHelper.clampAsc(newSample, 0.0f, 1.0f);
                }
                cf[cy][cx] = newSample * rf[ry][rx];
            }
        }
    }

    private static void blendBlend(ImageBuffer canvas, ImageBuffer frame, ImageBuffer ref,
        ImageBuffer frameAlpha, ImageBuffer refAlpha,
        Point patchStart, Point frameOffset, Point refOffset, Dimension size,
        boolean isAlpha, boolean hasExtra, boolean clamp, boolean premult)
    {
        /* if there's no extra channels, then alpha = 1.0 resolves this into blendAdd */
        if (!hasExtra) {
            blendAdd(canvas, frame, ref, patchStart, frameOffset, refOffset, size);
            return;
        }
        float[][] oaf = isAlpha ? null : refAlpha.getFloatBuffer();
        float[][] naf = isAlpha ? null : frameAlpha.getFloatBuffer();
        float[][] rf = ref.getFloatBuffer();
        float[][] ff = frame.getFloatBuffer();
        float[][] cf = canvas.getFloatBuffer();
        for (int y = 0; y < size.height; y++) {
            int cy = y + patchStart.y;
            int fy = y + frameOffset.y;
            int ry = y + refOffset.y;
            for (int x = 0; x < size.width; x++) {
                int cx = x + patchStart.x;
                int fx = x + frameOffset.x;
                int rx = x + refOffset.x;
                float oldSample = rf[ry][rx];
                float newSample = ff[fy][fx];
                float oldAlpha = isAlpha ? oldSample : oaf[ry][rx];
                float newAlpha = isAlpha ? newSample : naf[fy][fx];
                if (clamp) {
                    newAlpha = MathHelper.clampAsc(newAlpha, 0.0f, 1.0f);
                }
                if (isAlpha) {
                    cf[cy][cx] = oldAlpha + newAlpha * (1.0f - oldAlpha);
                } else if (premult) {
                    cf[cy][cx] = newSample + oldSample * (1.0f - newAlpha);
                } else {
                    cf[cy][cx] = (newSample * newAlpha + oldSample * oldAlpha * (1.0f - newAlpha))
                        / (oldAlpha + newAlpha * (1.0f - oldAlpha));
                }
            }
        }
    }

    private static void blendMulAdd(ImageBuffer canvas, ImageBuffer frame, ImageBuffer ref,
        ImageBuffer frameAlpha, Point patchStart, Point frameOffset, Point refOffset, Dimension size,
        boolean isAlpha, boolean hasExtra, boolean clamp)
    {
        if (!hasExtra) {
            blendAdd(canvas, frame, ref, patchStart, frameOffset, refOffset, size);
            return;
        }
        if (isAlpha) {
            /* For the alpha channel itself, the values of the source frame are preserved: alpha = old_alpha. */
            copyToCanvas(canvas, patchStart, frameOffset, size, ref);
            return;
        }
        float[][] naf = frameAlpha.getFloatBuffer();
        float[][] rf = ref.getFloatBuffer();
        float[][] ff = frame.getFloatBuffer();
        float[][] cf = canvas.getFloatBuffer();
        for (int y = 0; y < size.height; y++) {
            int cy = y + patchStart.y;
            int fy = y + frameOffset.y;
            int ry = y + refOffset.y;
            for (int x = 0; x < size.width; x++) {
                int cx = x + patchStart.x;
                int fx = x + frameOffset.x;
                int rx = x + refOffset.x;
                float oldSample = rf[ry][rx];
                float newSample = ff[fy][fx];
                float newAlpha = naf[fy][fx];
                if (clamp) {
                    newAlpha = MathHelper.clampAsc(newAlpha, 0.0f, 1.0f);
                }
                cf[cy][cx] = oldSample + newAlpha * newSample;
            }
        }
    }

    private void blendBuffers(ImageBuffer canvas, ImageBuffer[] frameBuffers, ImageBuffer[] refBuffers,
        Point patchStart, Point frameOffset, Point refOffset, Dimension blendSize, int idx,
        Frame src, BlendingInfo info, boolean patch)
        throws InvalidBitstreamException
    {
        int colors = this.imageHeader.getColorChannelCount();
        int frameColors = src.getColorChannelCount();
        ImageBuffer frameBuffer = frameBuffers[colors != frameColors ? (idx == 0 ? 1 : idx + 2) : idx];
        int exIdx = idx - colors;
        boolean isExtra = exIdx >= 0;
        boolean hasExtra = this.imageHeader.getExtraChannelCount() > 0;
        ExtraChannelInfo extraInfo = isExtra ? this.imageHeader.getExtraChannelInfo(exIdx) : null;
        /* is this channel an alpha channel */
        boolean isAlpha = isExtra && extraInfo.type == ExtraChannelType.ALPHA;
        /* the alpha channel associated with this channel */
        ExtraChannelInfo alphaInfo = hasExtra ? this.imageHeader.getExtraChannelInfo(info.alphaChannel) : null;
        /* the BitDepthHeader for this channel */
        BitDepthHeader bitDepth = isExtra ? extraInfo.bitDepth : this.imageHeader.getBitDepthHeader();
        boolean premult = hasExtra && alphaInfo.alphaAssociated;
        /* If one of these is already float cast the other one to float too */
        if (canvas.getType() != frameBuffer.getType()) {
            frameBuffer.castToFloat(bitDepth.bitsPerSample);
            canvas.castToFloat(bitDepth.bitsPerSample);
        }
        if (info.mode == FrameFlags.BLEND_REPLACE || refBuffers == null && info.mode == FrameFlags.BLEND_ADD) {
            copyToCanvas(canvas, patchStart, frameOffset, blendSize, frameBuffer);
            return;
        }
        if (refBuffers[idx] == null) {
            refBuffers[idx] = new ImageBuffer(canvas.getType(), canvas.height, canvas.width);
        }
        ImageBuffer refBuffer = refBuffers[idx];
        ImageBuffer refAlpha = hasExtra ? refBuffers[colors + info.alphaChannel] : null;
        ImageBuffer frameAlpha = hasExtra ? frameBuffers[frameColors + info.alphaChannel] : null;
        if (hasExtra && (info.mode == FrameFlags.BLEND_BLEND || info.mode == FrameFlags.BLEND_MULADD)) {
            int alphaDepth = alphaInfo.bitDepth.bitsPerSample;
            if (info.mode == FrameFlags.BLEND_BLEND) {
                if (refAlpha == null) {
                    refAlpha = new ImageBuffer(ImageBuffer.TYPE_FLOAT, canvas.height, canvas.width);
                    refBuffers[colors + info.alphaChannel] = refAlpha;
                }
                refBuffers[colors + info.alphaChannel].castToFloat(alphaDepth);
            }
            frameBuffers[frameColors + info.alphaChannel].castToFloat(alphaDepth);
        }
        boolean shouldCast = info.mode == FrameFlags.BLEND_MULT
            || info.mode == FrameFlags.BLEND_BLEND && hasExtra
            || info.mode == FrameFlags.BLEND_MULADD && hasExtra && !isAlpha;
        /* if one of these is already float then cast the others too */
        if (shouldCast || refBuffer.getType() != frameBuffer.getType()) {
            frameBuffer.castToFloat(bitDepth.bitsPerSample);
            canvas.castToFloat(bitDepth.bitsPerSample);
            refBuffer.castToFloat(bitDepth.bitsPerSample);
        }
        int mode = info.mode;
        boolean below = false;
        if (patch) {
            if (info.mode == 0) {
                return;
            }
            switch (info.mode) {
                case 5:
                    mode = FrameFlags.BLEND_BLEND;
                    below = true;
                    break;

                case 6:
                    mode = FrameFlags.BLEND_MULADD;
                    break;

                case 7:
                    mode = FrameFlags.BLEND_MULADD;
                    below = true;
                    break;

                default:
                    mode = info.mode - 1;
            }
        }
        ImageBuffer oldBuffer = frameBuffer;
        ImageBuffer newBuffer = refBuffer;
        if (below) {
            newBuffer = frameBuffer;
            oldBuffer = refBuffer;
        }
        switch (mode) {
            case FrameFlags.BLEND_ADD:
                blendAdd(canvas, oldBuffer, newBuffer,
                    patchStart, frameOffset, refOffset, blendSize);
                break;

            case FrameFlags.BLEND_MULT:
                blendMult(canvas, oldBuffer, newBuffer,
                    patchStart, frameOffset, refOffset, blendSize, info.clamp);
                break;

            case FrameFlags.BLEND_BLEND:
                blendBlend(canvas, oldBuffer, newBuffer, frameAlpha, refAlpha,
                    patchStart, frameOffset, refOffset, blendSize, isAlpha, hasExtra, info.clamp, premult);
                break;

            case FrameFlags.BLEND_MULADD:
                blendMulAdd(canvas, oldBuffer, newBuffer, frameAlpha,
                    patchStart, frameOffset, refOffset, blendSize, isAlpha, hasExtra, info.clamp);
                break;

            default:
                throw new InvalidBitstreamException("Illegal blend mode");
        }
    }

    public void blendFrame(ImageBuffer[] canvas, Frame frame)
        throws InvalidBitstreamException
    {
        Dimension imageSize = this.imageHeader.getSize();
        Rectangle canvasBounds = new Rectangle(imageSize);
        FrameHeader header = frame.getFrameHeader();
        /* patchStart is where to lay onto the canvas */
        Point patchStart = header.bounds.origin.withinBounds(canvasBounds);
        /* frameOffset is offset in-frame to start blending from */
        Point frameOffset = new Point(patchStart.y - header.bounds.origin.y, patchStart.x - header.bounds.origin.x);
        Point lowerCorner = header.bounds.computeLowerCorner();
        int blendHeight = Math.min(lowerCorner.y, imageSize.height) - patchStart.y;
        int blendWidth = Math.min(lowerCorner.x, imageSize.width) - patchStart.x;
        Dimension blendSize = new Dimension(blendHeight, blendWidth);
        ImageBuffer[] frameBuffers = frame.getBuffer();
        int colors = this.imageHeader.getColorChannelCount();
        for (int c = 0; c < canvas.length; c++) {
            BlendingInfo info = c >= colors ? header.ecBlendingInfo[c - colors] : header.blendingInfo;
            ImageBuffer[] refBuffers = this.reference[info.source];
            /*
             * Outside the frame's crop, the result is the reference frame it blends onto, not the previous canvas.
             * An empty reference slot is all zeros. A reference frame saved before the color transform has the size
             * of its own frame, so it may be smaller than the canvas.
             */
            ImageBuffer ref = refBuffers != null ? refBuffers[c] : null;
            ImageBuffer canvasBuffer = new ImageBuffer(ref != null ? ref.getType() : frameBuffers[0].getType(),
                imageSize.height, imageSize.width);
            if (ref != null) {
                int height = Math.min(ref.height, imageSize.height);
                int width = Math.min(ref.width, imageSize.width);
                Object[] src = ref.getBackingBuffer();
                Object[] dest = canvasBuffer.getBackingBuffer();
                for (int y = 0; y < height; y++) {
                    System.arraycopy(src[y], 0, dest[y], 0, width);
                }
            }
            canvas[c] = canvasBuffer;
            this.blendBuffers(canvasBuffer, frameBuffers, refBuffers, patchStart, frameOffset, patchStart, blendSize,
                c, frame, info, false);
        }
    }

    public boolean atEnd()
        throws IOException
    {
        return this.bitreader != null && this.bitreader.atEnd();
    }

    public JXLImage decode()
        throws IOException
    {
        return this.decode(new PrintWriter(new OutputStreamWriter(System.err, StandardCharsets.UTF_8)));
    }

    public ImageHeader readHeader()
        throws IOException
    {
        return this.readHeader(new PrintWriter(new OutputStreamWriter(System.err, StandardCharsets.UTF_8)));
    }

    /**
     * Reads the image header (including the ICC profile, if any), without decoding any frames.
     * Does nothing if the header has already been read, either by a previous call to this method or by
     * {@link #decode(PrintWriter)}.
     *
     * @return the image header
     */
    public ImageHeader readHeader(PrintWriter err)
        throws IOException
    {
        if (this.imageHeader != null) {
            return this.imageHeader;
        }
        Loggers loggers = new Loggers(this.options, err);
        this.bitreader.showBits(16); // force the level to be populated
        int level = this.demuxer.getLevel();
        this.imageHeader = ImageHeader.read(loggers, this.bitreader, level);
        loggers.log(Loggers.LOG_INFO, "Image: %s", this.options.input != null ? this.options.input : "<stdin>");
        loggers.log(Loggers.LOG_INFO, "    Level: %d", level);
        Dimension size = this.imageHeader.getSize();
        loggers.log(Loggers.LOG_INFO, "    Size: %dx%d", size.width, size.height);
        boolean gray = this.imageHeader.getColorChannelCount() < 3;
        boolean alpha = this.imageHeader.hasAlpha();
        loggers.log(Loggers.LOG_INFO, "    Pixel Format: %s",
            gray ? (alpha ? "Gray + Alpha" : "Grayscale") : (alpha ? "RGBA" : "RGB"));
        loggers.log(Loggers.LOG_INFO, "    Bit Depth: %d", this.imageHeader.getBitDepthHeader().bitsPerSample);
        loggers.log(Loggers.LOG_VERBOSE, "    Extra Channels: %d", this.imageHeader.getExtraChannelCount());
        loggers.log(Loggers.LOG_VERBOSE, "    XYB Encoded: %b", this.imageHeader.isXYBEncoded());
        ColorEncodingBundle ce = this.imageHeader.getColorEncoding();
        if (!gray) {
            loggers.log(Loggers.LOG_VERBOSE, "    Primaries: %s",
                ColorFlags.primariesToString(ce.primaries));
        }
        loggers.log(Loggers.LOG_VERBOSE, "    White Point: %s", ColorFlags.whitePointToString(ce.whitePoint));
        loggers.log(Loggers.LOG_VERBOSE, "    Transfer Function: %s", ColorFlags.transferToString(ce.tf));
        if (this.imageHeader.getAnimationHeader() != null) {
            loggers.log(Loggers.LOG_INFO, "    Animated: true");
        }
        this.canvas =
            new ImageBuffer[this.imageHeader.getColorChannelCount() + this.imageHeader.getExtraChannelCount()];
        return this.imageHeader;
    }

    public JXLImage decode(PrintWriter err)
        throws IOException
    {
        if (this.atEnd()) {
            return null;
        }
        Loggers loggers = new Loggers(this.options, err);
        this.bitreader.showBits(16); // force the level to be populated
        this.readHeader(err);
        Dimension size = this.imageHeader.getSize();

        if (this.imageHeader.getPreviewSize() != null && !this.skippedPreview) {
            JXLOptions previewOptions = new JXLOptions(this.options);
            previewOptions.parseOnly = true;
            Frame frame = new Frame(this.bitreader, this.imageHeader, loggers, previewOptions);
            frame.readFrameHeader();
            frame.readTOC();
            frame.skipFrameData();
            this.skippedPreview = true;
        }

        OpsinInverseMatrix matrix = null;
        if (this.imageHeader.isXYBEncoded()) {
            ColorEncodingBundle bundle = this.imageHeader.getColorEncoding();
            matrix = this.imageHeader.getOpsinInverseMatrix().getMatrix(bundle.prim, bundle.white);
        }

        FrameHeader header;

        do {
            Frame frame = new Frame(this.bitreader, this.imageHeader, loggers, this.options);
            header = frame.readFrameHeader();
            if (this.totalFrames++ == 0) {
                loggers.log(Loggers.LOG_INFO, "    Lossless: %s",
                    header.encoding == FrameFlags.VARDCT || this.imageHeader.isXYBEncoded() ? "No" : "Possibly");
            }
            frame.printDebugInfo();
            loggers.log(Loggers.LOG_TRACE, "%s", header);
            frame.readTOC();
            if (this.options.parseOnly) {
                frame.skipFrameData();
                continue;
            }
            if (this.lfBuffer[header.lfLevel] == null && (header.flags & FrameFlags.USE_LF_FRAME) != 0) {
                throw new InvalidBitstreamException("LF Level too large");
            }
            frame.decodeFrame(this.lfBuffer[header.lfLevel]);
            if (header.lfLevel > 0) {
                this.lfBuffer[header.lfLevel - 1] = frame.getBuffer();
            }
            if (header.type == FrameFlags.LF_FRAME) {
                continue;
            }
            boolean save = (header.saveAsReference != 0 || header.duration == 0)
                && !header.isLast && header.type != FrameFlags.LF_FRAME;
            if (frame.isVisible()) {
                this.visibleFrames++;
                this.invisibleFrames = 0;
            } else {
                this.invisibleFrames++;
            }
            frame.upsample();
            frame.initializeNoise((this.visibleFrames << 32) | this.invisibleFrames);
            if (save && header.saveBeforeCT) {
                this.reference[header.saveAsReference] = Stream.of(frame.getBuffer()).map(
                    b -> new ImageBuffer(b)).toArray(ImageBuffer[]::new);
            }
            this.computePatches(frame);
            frame.renderSplines();
            frame.synthesizeNoise();
            this.performColorTransforms(matrix, frame);
            if (header.encoding == FrameFlags.VARDCT && this.options.renderVarblocks) {
                frame.drawVarblocks();
            }
            if (this.canvas[0] == null) {
                for (int c = 0; c < this.canvas.length; c++) {
                    this.canvas[c] = new ImageBuffer(frame.getBuffer()[0].getType(), size.height, size.width);
                }
            }
            if (header.type == FrameFlags.REGULAR_FRAME || header.type == FrameFlags.SKIP_PROGRESSIVE) {
                /* blendFrame fills a new canvas, so the reference frames never share it */
                this.canvas = new ImageBuffer[this.canvas.length];
                this.blendFrame(this.canvas, frame);
            }
            if (save && !header.saveBeforeCT) {
                this.reference[header.saveAsReference] = this.canvas;
            }
        } while (!header.isLast && header.duration == 0);

        this.bitreader.zeroPadToByte();
        byte[] drain = this.bitreader.drainCache();
        if (drain != null) {
            this.demuxer.pushBack(drain);
        }
        while ((drain = this.in.drain()) != null) {
            this.demuxer.pushBack(drain);
        }

        if (this.options.parseOnly) {
            return null;
        }

        int orientation = this.imageHeader.getOrientation();

        /*
         * With orientation 1, transposeBuffer returns the canvas arrays themselves. If more frames follow, the
         * decoder keeps blending onto the canvas, so the returned image must not share them: otherwise changing
         * the returned image corrupts the following frames.
         */
        boolean copyCanvas = orientation == 1 && !header.isLast;
        ImageBuffer[] orientedCanvas = new ImageBuffer[this.canvas.length];
        for (int i = 0; i < orientedCanvas.length; i++) {
            orientedCanvas[i] = copyCanvas ? new ImageBuffer(this.canvas[i])
                : transposeBuffer(this.canvas[i], orientation);
        }

        return new JXLImage(orientedCanvas, this.imageHeader);
    }
}
