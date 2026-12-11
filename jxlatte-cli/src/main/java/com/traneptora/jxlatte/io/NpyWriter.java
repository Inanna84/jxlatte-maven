package com.traneptora.jxlatte.io;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.traneptora.jxlatte.JXLImage;
import com.traneptora.jxlatte.JXLOptions;
import com.traneptora.jxlatte.bundle.ExtraChannelType;
import com.traneptora.jxlatte.bundle.ImageHeader;
import com.traneptora.jxlatte.util.ImageBuffer;

/**
 * Writes decoded frames as a NumPy {@code .npy} v1.0 array of shape
 * {@code (frames, height, width, channels)} with little-endian float64 samples.
 */
public class NpyWriter
{

    private final boolean norenderSpotColors;
    private final List<float[][][]> frames = new ArrayList<float[][][]>();
    private int height = -1;
    private int width = -1;
    private int channels = -1;

    public NpyWriter(boolean norenderSpotColors)
    {
        this.norenderSpotColors = norenderSpotColors;
    }

    public NpyWriter()
    {
        this(false);
    }

    public int getFrameCount()
    {
        return frames.size();
    }

    /**
     * Deep-copies and color-prepares a decoded frame for conformance-style dumps, then queues it.
     */
    public void addFrame(JXLImage image)
    {
        addPreparedFrame(prepareFrame(image));
    }

    public void addPreparedFrame(JXLImage image)
    {
        float[][][] plane = extractPlanes(image, norenderSpotColors);
        if (height < 0) {
            height = image.getHeight();
            width = image.getWidth();
            channels = plane.length;
        } else if (image.getHeight() != height || image.getWidth() != width || plane.length != channels) {
            throw new IllegalArgumentException("Frame geometry/channels mismatch across animation frames");
        }
        frames.add(plane);
    }

    /**
     * Prepares a frame the way the conformance harness expects: deep-copy first so
     * {@link JXLImage#transfer(int, int)} cannot mutate the decoder canvas.
     */
    public static JXLImage prepareFrame(JXLImage source)
    {
        JXLImage image = new JXLImage(source);
        if (image.getHeader().isXYBEncoded()) {
            return image;
        }
        if (image.hasICCProfile()) {
            return image;
        }
        if (image.getTransfer() != image.getTaggedTransfer()) {
            return image.transfer(image.getTaggedTransfer(), JXLOptions.PEAK_DETECT_OFF);
        }
        return image;
    }

    public void write(OutputStream out)
        throws IOException
    {
        if (frames.isEmpty())
            throw new IllegalStateException("No frames to write");
        writeArray(out, framesToDoubles());
    }

    /** Writes a C-ordered float64 array of shape {@code (F, H, W, C)}. */
    public static void writeArray(OutputStream out, double[][][][] data)
        throws IOException
    {
        int frames = data.length;
        if (frames == 0)
            throw new IllegalArgumentException("empty array");
        int height = data[0].length;
        int width = data[0][0].length;
        int channels = data[0][0][0].length;
        String dict = String.format(
            "{'descr': '<f8', 'fortran_order': False, 'shape': (%d, %d, %d, %d), }",
            frames, height, width, channels);
        writeHeader(out, dict);
        ByteBuffer buf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        for (int f = 0; f < frames; f++) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    for (int c = 0; c < channels; c++) {
                        buf.clear();
                        buf.putDouble(data[f][y][x][c]);
                        out.write(buf.array(), 0, 8);
                    }
                }
            }
        }
    }

    private double[][][][] framesToDoubles()
    {
        int fCount = frames.size();
        double[][][][] data = new double[fCount][height][width][channels];
        for (int f = 0; f < fCount; f++) {
            float[][][] plane = frames.get(f);
            for (int c = 0; c < channels; c++) {
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        data[f][y][x][c] = plane[c][y][x];
                    }
                }
            }
        }
        return data;
    }

    private static void writeHeader(OutputStream out, String dict)
        throws IOException
    {
        // magic(6) + ver(2) + hlen(2) + header must be multiple of 64
        int prefix = 10;
        int pad = 64 - ((prefix + dict.length() + 1) % 64);
        if (pad == 64)
            pad = 0;
        StringBuilder header = new StringBuilder(dict.length() + pad + 1);
        header.append(dict);
        for (int i = 0; i < pad; i++)
            header.append(' ');
        header.append('\n');
        byte[] headerBytes = header.toString().getBytes(StandardCharsets.US_ASCII);
        if (headerBytes.length > 65535)
            throw new IllegalArgumentException("npy header too large");

        out.write(0x93);
        out.write(new byte[] {'N', 'U', 'M', 'P', 'Y'});
        out.write(1);
        out.write(0);
        out.write(headerBytes.length & 0xff);
        out.write((headerBytes.length >>> 8) & 0xff);
        out.write(headerBytes);
    }

    static float[][][] extractPlanes(JXLImage image, boolean norenderSpotColors)
    {
        ImageBuffer[] buffer = image.getBuffer(false);
        ImageHeader header = image.getHeader();
        int colors = image.getColorChannelCount();
        List<Integer> indices = new ArrayList<Integer>();
        for (int c = 0; c < buffer.length; c++) {
            if (c >= colors) {
                int type = header.getExtraChannelInfo(c - colors).type;
                if (norenderSpotColors && type == ExtraChannelType.SPOT_COLOR)
                    continue;
            }
            indices.add(Integer.valueOf(c));
        }

        float[][][] planes = new float[indices.size()][][];
        for (int i = 0; i < indices.size(); i++) {
            int c = indices.get(i).intValue();
            ImageBuffer src = buffer[c];
            ImageBuffer nb;
            if (src.isInt()) {
                nb = new ImageBuffer(src);
                nb.castToFloat(image.getTaggedBitDepth(c));
            } else {
                nb = src;
            }
            planes[i] = nb.getFloatBuffer();
        }
        return planes;
    }
}
