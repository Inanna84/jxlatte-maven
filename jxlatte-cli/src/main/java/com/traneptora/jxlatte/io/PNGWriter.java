package com.traneptora.jxlatte.io;

import java.io.ByteArrayOutputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

import com.traneptora.jxlatte.JXLImage;
import com.traneptora.jxlatte.JXLOptions;
import com.traneptora.jxlatte.color.CIEPrimaries;
import com.traneptora.jxlatte.color.CIEXY;
import com.traneptora.jxlatte.color.ColorFlags;
import com.traneptora.jxlatte.color.ColorManagement;
import com.traneptora.jxlatte.util.ImageBuffer;

public class PNGWriter
{

    public static final int makeLeTag(int a, int b, int c, int d)
    {
        return (a & 0xff) | ((b & 0xff) << 8) | ((c & 0xff) << 16) | ((d & 0xff) << 24);
    }

    public static final int makeBeTag(int a, int b, int c, int d)
    {
        return makeLeTag(d, c, b, a);
    }

    public static final void writeBeTag(int tag, OutputStream out)
        throws IOException
    {
        if (out instanceof DataOutput) {
            DataOutput dout = (DataOutput)out;
            dout.writeInt(tag);
        } else {
            out.write(tag >>> 24);
            out.write((tag >>> 16) & 0xff);
            out.write((tag >>> 8) & 0xff);
            out.write(tag & 0xff);
        }
    }

    private static final int TAG_IHDR = makeBeTag('I', 'H', 'D', 'R');
    private static final int TAG_IEND = makeBeTag('I', 'E', 'N', 'D');
    private static final int TAG_IDAT = makeBeTag('I', 'D', 'A', 'T');
    private static final int TAG_SRGB = makeBeTag('s', 'R', 'G', 'B');
    private static final int TAG_ICCP = makeBeTag('i', 'C', 'C', 'P');
    private static final byte[] jxlatteBytes = new byte[] {'j', 'x', 'l', 'a', 't', 't', 'e', '\0'};

    private int bitDepth;
    private ImageBuffer[] buffer;
    private DataOutputStream out;
    private int height;
    private int width;
    private int colorMode;
    private int colorChannels;
    private int totalChannels;
    private int alphaIndex;
    private int deflateLevel;
    private CIEPrimaries primaries;
    private CIEXY whitePoint;
    private CRC32 crc32 = new CRC32();
    private byte[] iccProfile = null;
    private boolean hdr;
    private int tf;
    private int maxValue;
    private boolean writeSrgbIcc = false;

    public PNGWriter(JXLImage image)
    {
        this(image, -1, false, JXLOptions.PEAK_DETECT_AUTO);
    }

    public PNGWriter(JXLImage image, boolean hdr)
    {
        this(image, -1, hdr, JXLOptions.PEAK_DETECT_AUTO);
    }

    public PNGWriter(JXLImage image, int bitDepth, boolean hdr, int peakDetect)
    {
        this(image, bitDepth, Deflater.DEFAULT_COMPRESSION, hdr, peakDetect);
    }

    public PNGWriter(JXLImage image, int bitDepth, int deflateLevel, boolean hdr, int peakDetect)
    {
        if (bitDepth <= 0) {
            bitDepth = hdr || image.getHeader().getBitDepthHeader().bitsPerSample > 8 ? 16 : 8;
        }
        if (bitDepth != 8 && bitDepth != 16) {
            throw new IllegalArgumentException("PNG only supports 8 and 16");
        }
        this.hdr = hdr;
        boolean gray = image.getColorEncoding() == ColorFlags.CE_GRAY;
        this.primaries = hdr ? ColorManagement.PRI_BT2100 : ColorManagement.PRI_SRGB;
        this.whitePoint = ColorManagement.WP_D65;
        this.tf = hdr ? ColorFlags.TF_PQ : ColorFlags.TF_SRGB;
        this.iccProfile = image.getICCProfile();
        image = this.iccProfile != null ? image : image.transform(this.primaries, this.whitePoint, this.tf, peakDetect);
        this.bitDepth = bitDepth;
        this.maxValue = ~(~0 << bitDepth);
        this.width = image.getWidth();
        this.height = image.getHeight();
        this.alphaIndex = image.getAlphaIndex();
        this.deflateLevel = deflateLevel;
        if (gray) {
            this.colorMode = this.alphaIndex >= 0 ? 4 : 0;
            this.colorChannels = 1;
        } else {
            this.colorMode = this.alphaIndex >= 0 ? 6 : 2;
            this.colorChannels = 3;
        }
        this.totalChannels = this.colorChannels + (this.alphaIndex >= 0 ? 1 : 0);
        boolean coerce = image.isAlphaPremultiplied();
        ImageBuffer[] bufferPre = image.getBuffer(false);
        this.buffer = new ImageBuffer[this.totalChannels];
        for (int c = 0; c < this.colorChannels; c++) {
            this.buffer[c] = new ImageBuffer(bufferPre[c]);
        }
        if (this.alphaIndex >= 0) {
            this.buffer[this.colorChannels] = new ImageBuffer(bufferPre[this.colorChannels + this.alphaIndex]);
        }
        if (!coerce) {
            for (int c = 0; c < this.buffer.length; c++) {
                if (this.buffer[c].isInt()
                    && image.getTaggedBitDepth(c < this.colorChannels ? c : c + this.alphaIndex) != bitDepth) {
                    coerce = true;
                    break;
                }
            }
        }
        if (coerce) {
            for (int c = 0; c < this.buffer.length; c++) {
                this.buffer[c].castToFloat(image.getTaggedBitDepth(c < this.colorChannels ? c : c + this.alphaIndex));
            }
        }
        if (image.isAlphaPremultiplied()) {
            float[][] a = this.buffer[this.colorChannels].getFloatBuffer();
            for (int c = 0; c < this.colorChannels; c++) {
                float[][] buff = this.buffer[c].getFloatBuffer();
                for (int y = 0; y < this.buffer[c].height; y++) {
                    for (int x = 0; x < this.buffer[c].width; x++) {
                        buff[y][x] /= a[y][x];
                    }
                }
            }
        }
        for (ImageBuffer element : this.buffer) {
            if (!element.isInt()) {
                element.castToIntWithMax(this.maxValue);
            }
            element.clamp(this.maxValue);
        }
    }

    public void setWriteSrgbIcc(boolean force)
    {
        this.writeSrgbIcc = force;
    }

    private void writeIHDR()
        throws IOException
    {
        ByteArrayOutputStream bout = new ByteArrayOutputStream();
        DataOutputStream dout = new DataOutputStream(bout);
        dout.writeInt(TAG_IHDR);
        dout.writeInt(this.width);
        dout.writeInt(this.height);
        dout.writeByte(this.bitDepth);
        dout.writeByte(this.colorMode);
        dout.writeByte(0); // compression method 0 (zlib)
        dout.writeByte(0); // filter method 0 (standard)
        dout.writeByte(0); // not interlaced
        dout.close();
        byte[] buf = bout.toByteArray();
        this.crc32.reset();
        this.out.writeInt(buf.length - 4);
        this.out.write(buf);
        this.crc32.update(buf);
        this.out.writeInt((int)this.crc32.getValue());
    }

    private void writeSRGB()
        throws IOException
    {
        if (this.iccProfile != null || this.hdr) {
            return;
        }
        DataOutputStream dout = new DataOutputStream(this.out);
        dout.writeInt(0x00_00_00_01);
        dout.writeInt(TAG_SRGB); // sRGB
        dout.write(1); // relative colorimetric
        dout.writeInt(0xD9_C9_2C_7F); // crc
        dout.flush();
    }

    private void writeICCP()
        throws IOException
    {
        boolean compressedICC = false;
        int iccLen;
        if (this.iccProfile == null) {
            this.iccProfile = new byte[8192];
            String streamName = this.hdr ? "/bt2020-d65-pq.icc.zz" : "/bt709-d65-srgb.icc.zz";
            try (InputStream in = PNGWriter.class.getResourceAsStream(streamName)) {
                int remaining = IOHelper.readFully(in, this.iccProfile);
                iccLen = this.iccProfile.length - remaining;
            }
            compressedICC = true;
        } else {
            iccLen = this.iccProfile.length;
        }
        ByteArrayOutputStream bout = new ByteArrayOutputStream();
        DataOutputStream dout = new DataOutputStream(bout);
        dout.writeInt(TAG_ICCP); // iCCP
        dout.write(jxlatteBytes); // includes NUL terminator
        dout.write(0); // compression method 0
        if (compressedICC) {
            dout.write(this.iccProfile, 0, iccLen);
            dout.flush();
            dout.close();
        } else {
            Deflater deflater = new Deflater(this.deflateLevel);
            try (DeflaterOutputStream defout = new DeflaterOutputStream(dout, deflater)) {
                defout.write(this.iccProfile, 0, iccLen);
                defout.flush();
            } finally {
                deflater.end();
            }
        }
        byte[] buf = bout.toByteArray();
        this.out.writeInt(buf.length - 4);
        this.out.write(buf);
        this.crc32.reset();
        this.crc32.update(buf);
        this.out.writeInt((int)this.crc32.getValue());
    }

    private void writeIDAT(Deflater deflater)
        throws IOException
    {
        ByteArrayOutputStream bout = new ByteArrayOutputStream();
        writeBeTag(TAG_IDAT, bout);
        DataOutputStream dout = new DataOutputStream(new DeflaterOutputStream(bout, deflater));
        int[][][] buffers = Stream.of(this.buffer).map(ImageBuffer::getIntBuffer).toArray(int[][][]::new);
        if (this.bitDepth == 8) {
            for (int y = 0; y < this.height; y++) {
                dout.writeByte(0); // filter 0
                for (int x = 0; x < this.width; x++) {
                    for (int[][] buffer2 : buffers) {
                        dout.writeByte(buffer2[y][x]);
                    }
                }
            }
        } else {
            for (int y = 0; y < this.height; y++) {
                dout.writeByte(0); // filter 0
                for (int x = 0; x < this.width; x++) {
                    for (int[][] buffer2 : buffers) {
                        dout.writeShort(buffer2[y][x]);
                    }
                }
            }
        }
        dout.close();
        byte[] buff = bout.toByteArray();
        this.out.writeInt(buff.length - 4);
        this.out.write(buff);
        this.crc32.reset();
        this.crc32.update(buff);
        this.out.writeInt((int)this.crc32.getValue());
    }

    public void write(OutputStream outputStream)
        throws IOException
    {
        this.out = new DataOutputStream(outputStream);
        this.out.writeLong(0x8950_4E47_0D0A_1A0AL); // png signature
        this.writeIHDR();
        if (this.hdr || this.iccProfile != null || this.writeSrgbIcc) {
            this.writeICCP();
        } else {
            this.writeSRGB();
        }
        Deflater deflater = new Deflater(this.deflateLevel);
        try {
            this.writeIDAT(deflater);
        } finally {
            deflater.end();
        }
        this.out.writeInt(0);
        this.out.writeInt(TAG_IEND); // IEND
        this.out.writeInt(0xAE_42_60_82); // crc32 for IEND
    }
}
