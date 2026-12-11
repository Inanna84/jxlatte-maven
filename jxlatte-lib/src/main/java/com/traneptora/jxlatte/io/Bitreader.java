package com.traneptora.jxlatte.io;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;

import com.traneptora.jxlatte.util.MathHelper;

public class Bitreader
    extends InputStream
{

    private InputStream in;
    private long cache = 0;
    private int cacheBits = 0;
    private long bitsRead = 0;

    public Bitreader(InputStream in)
    {
        this.in = in;
    }

    @Override
    public int read(byte[] buffer)
        throws IOException
    {
        return this.read(buffer, 0, buffer.length);
    }

    public boolean readBool()
        throws IOException
    {
        return this.readBits(1) != 0;
    }

    public int readU32(int c0, int u0, int c1, int u1, int c2, int u2, int c3, int u3)
        throws IOException
    {
        int choice = this.readBits(2);
        int[] c = new int[] {c0, c1, c2, c3};
        int[] u = new int[] {u0, u1, u2, u3};
        return c[choice] + this.readBits(u[choice]);
    }

    public long readU64()
        throws IOException
    {
        int index = this.readBits(2);
        if (index == 0) {
            return 0L;
        }
        if (index == 1) {
            return 1L + this.readBits(4);
        }
        if (index == 2) {
            return 17L + this.readBits(8);
        }
        long value = this.readBits(12);
        int shift = 12;
        while (this.readBool()) {
            if (shift == 60) {
                value |= (long)this.readBits(4) << shift;
                break;
            }
            value |= (long)this.readBits(8) << shift;
            shift += 8;
        }
        return value;
    }

    public float readF16()
        throws IOException
    {
        int bits16 = this.readBits(16);
        float f = MathHelper.floatFromF16(bits16);
        if (!Float.isFinite(f)) {
            throw new InvalidBitstreamException("Illegal infinite/NaN float16");
        }
        return f;
    }

    public int readEnum()
        throws IOException
    {
        int constant = this.readU32(0, 0, 1, 0, 2, 4, 18, 6);
        if (constant > 63) {
            throw new InvalidBitstreamException("Enum constant > 63");
        }
        return constant;
    }

    /* used with ANS */
    public int readU8()
        throws IOException
    {
        if (!this.readBool()) {
            return 0;
        }
        int n = this.readBits(3);
        if (n == 0) {
            return 1;
        }
        return this.readBits(n) + (1 << n);
    }

    public int readICCVarint()
        throws IOException
    {
        long value = 0;
        for (int shift = 0; shift < 63; shift += 7) {
            long b = this.readBits(8);
            value |= (b & 127L) << shift;
            if (b <= 127L) {
                break;
            }
        }
        if (value > Integer.MAX_VALUE) {
            throw new InvalidBitstreamException("ICC Varint Overflow");
        }
        return (int)value;
    }

    public boolean atEnd()
        throws IOException
    {
        try {
            this.showBits(1);
        } catch (EOFException eof) {
            return true;
        }
        return false;
    }

    /**
     * @param bits Reads 0-32 bits from the bitstream
     * @return the value of those bits
     */
    public int readBits(int bits)
        throws IOException
    {
        if (bits == 0) {
            return 0;
        }
        if (bits < 0 || bits > 32) {
            throw new IllegalArgumentException("Must read between 0-32 bits, inclusive");
        }
        if (bits <= this.cacheBits) {
            int ret = (int)(this.cache & ~(~0L << bits));
            this.cacheBits -= bits;
            this.cache >>>= bits;
            this.bitsRead += bits;
            return ret;
        }
        int count = this.in.available();
        int max = (64 - this.cacheBits) / 8;
        count = count > 0 ? (count < max ? count : max) : 1;
        boolean eof = false;
        for (int i = 0; i < count; i++) {
            int b = this.in.read();
            if (b < 0) {
                eof = true;
                break;
            }
            this.cache |= (b & 0xFFL) << this.cacheBits;
            this.cacheBits += 8;
        }
        if (eof && bits > this.cacheBits) {
            throw new EOFException(String.format("unable to read enough bits: %d + %d", this.getBitsCount(), bits));
        }
        return this.readBits(bits);
    }

    /**
     * @param bits Reads 0-32 bits from the bitstream, but puts them back
     * @return the value of those bits
     */
    public int showBits(int bits)
        throws IOException
    {
        int n = 0;
        while (bits > 0) {
            try {
                n = this.readBits(bits);
                break;
            } catch (EOFException eof) {
                if (bits-- == 1) {
                    throw eof;
                }
            }
        }
        this.bitsRead -= bits;
        this.cache = (this.cache << bits) | (n & ~(~0L << bits));
        this.cacheBits += bits;
        return n;
    }

    public void zeroPadToByte()
        throws IOException
    {
        int remaining = this.cacheBits % 8;
        if (remaining > 0) {
            int padding = this.readBits(remaining);
            if (padding != 0) {
                throw new InvalidBitstreamException("Nonzero zero-padding-to-byte");
            }
        }
    }

    @Override
    public void close()
        throws IOException
    {
        this.in.close();
    }

    @Override
    public long skip(long bytes)
        throws IOException
    {
        return this.skipBits(bytes << 3) >> 3;
    }

    /**
     * @param bits Skips any number of bits from the bitstream
     * @return The number of bits skipped
     */
    public long skipBits(long bits)
        throws IOException
    {
        if (bits < 0) {
            throw new IllegalArgumentException();
        }
        if (bits == 0) {
            return 0;
        }
        if (bits <= this.cacheBits) {
            this.cacheBits -= (int)bits;
            this.cache >>>= bits;
            this.bitsRead += bits;
            return bits;
        }
        long cacheSave = this.cacheBits;
        this.skipBits(this.cacheBits);
        bits -= cacheSave;
        long dangler = bits % 8L;
        long skipped = bits - dangler - 8L * IOHelper.skipFully(this.in, (bits - dangler) / 8L);
        this.bitsRead += skipped;
        skipped += cacheSave;
        this.readBits((int)dangler);
        return skipped + dangler;
    }

    public long getBitsCount()
    {
        return this.bitsRead;
    }

    @Override
    public int read()
        throws IOException
    {
        try {
            return this.readBits(8);
        } catch (EOFException eof) {
            return -1;
        }
    }

    public byte[] drainCache()
        throws IOException
    {
        if (!this.isAligned()) {
            throw new IllegalStateException("You must align before drainCache");
        }
        int cacheBytes = this.cacheBits / 8;
        if (cacheBytes == 0) {
            return null;
        }
        byte[] buffer = new byte[cacheBytes];
        this.read(buffer);
        return buffer;
    }

    public boolean isAligned()
    {
        return (this.cacheBits & 0b111) == 0;
    }

    @Override
    public int read(byte[] buffer, int offset, int length)
        throws IOException
    {
        if (length <= 0) {
            return 0;
        }
        if (!this.isAligned()) {
            int i;
            for (i = 0; i < length; i++) {
                int b = this.read();
                if (b == -1) {
                    break;
                }
                buffer[i + offset] = (byte)b;
            }
            return i;
        }
        int cacheBytes = this.cacheBits >> 3;
        for (int i = 0; i < cacheBytes; i++) {
            if (length-- < 1) {
                return i;
            }
            buffer[offset + i] = (byte)this.readBits(8);
        }
        int remaining = IOHelper.readFully(this.in, buffer, offset + cacheBytes, length);
        this.bitsRead += (length - remaining) * 8L;
        int ret = cacheBytes + length - remaining;
        if (ret == 0) {
            return -1;
        }
        return ret;
    }
}
