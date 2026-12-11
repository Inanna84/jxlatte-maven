package com.traneptora.jxlatte.io;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

import com.traneptora.jxlatte.util.functional.ExceptionalSupplier;

public class Demuxer
    implements ExceptionalSupplier<byte[]>, Closeable
{

    private static final byte[] CONTAINER_SIGNATURE = new byte[] {
        0x00, 0x00, 0x00, 0x0C, 'J', 'X', 'L', ' ', 0x0D, 0x0A, (byte)0x87, 0x0A
    };

    private static final int JXLC = (int)makeTag(new byte[] {'j', 'x', 'l', 'c'});
    private static final int JXLP = (int)makeTag(new byte[] {'j', 'x', 'l', 'p'});
    private static final int JXLL = (int)makeTag(new byte[] {'j', 'x', 'l', 'l'});

    public static long makeTag(byte[] tagArray, int offset, int length)
    {
        long tag = 0;
        for (int i = offset; i < offset + length; i++) {
            tag = (tag << 8) | (tagArray[i] & 0xFF);
        }
        return tag;
    }

    public static long makeTag(byte[] tagArray)
    {
        return makeTag(tagArray, 0, tagArray.length);
    }

    private PushbackInputStream in;
    private int level = 5;
    private boolean foundSignature = false;
    private long posInBox = 0;
    private long boxSize;
    // true if the current box has size 0 in its header, i.e. extends to EOF
    private boolean unbounded;
    private boolean container;

    public Demuxer(InputStream in)
    {
        this.in = new PushbackInputStream(in);
    }

    public int getLevel()
    {
        return this.level;
    }

    public void reset()
    {
        this.level = 5;
        this.foundSignature = false;
        this.posInBox = 0;
        this.unbounded = false;
    }

    public void pushBack(byte[] buffer)
    {
        this.in.pushBack(buffer);
    }

    private byte[] containerDemux()
        throws IOException
    {
        byte[] boxSizeArray = new byte[8];
        byte[] boxTag = new byte[4];
        while (true) {
            int c = IOHelper.readFully(this.in, boxSizeArray, 0, 4);
            if (c != 0) {
                if (c < 4) {
                    throw new InvalidBitstreamException("Truncated box size");
                }

                return new byte[0];
            }
            long rawSize = makeTag(boxSizeArray, 0, 4);
            int headerSize = 8;
            if (rawSize == 1) {
                if (IOHelper.readFully(this.in, boxSizeArray, 0, 8) != 0) {
                    throw new InvalidBitstreamException("Truncated extended size");
                }
                rawSize = makeTag(boxSizeArray, 0, 8);
                headerSize = 16;
            }
            // box size includes the header; 0 means the box extends to EOF
            this.unbounded = rawSize == 0;
            if (!this.unbounded && rawSize < headerSize) {
                throw new InvalidBitstreamException("Illegal box size");
            }
            this.boxSize = this.unbounded ? 0 : rawSize - headerSize;
            if (IOHelper.readFully(this.in, boxTag) != 0) {
                throw new InvalidBitstreamException("Truncated box tag");
            }
            int tag = (int)makeTag(boxTag);
            if (tag == JXLL) {
                if (this.unbounded || this.boxSize != 1L) {
                    throw new InvalidBitstreamException("jxll box must be size == 1");
                }
                int l = this.in.read();
                if (l != 5 && l != 10) {
                    throw new InvalidBitstreamException(String.format("Invalid level: %d", this.level));
                }
                this.level = l;
                continue;
            }
            if (tag == JXLP) {
                if (IOHelper.readFully(this.in, boxTag) != 0) {
                    throw new InvalidBitstreamException("Truncated sequence number");
                }
                if (!this.unbounded) {
                    if (this.boxSize < 4) {
                        throw new InvalidBitstreamException("Illegal jxlp box size");
                    }
                    this.boxSize -= 4;
                }
            }
            if (tag == JXLP || tag == JXLC) {
                this.posInBox = 0;
                return this.supplyExceptionally();
            }
            if (this.unbounded) {
                // a non-codestream box that extends to EOF: discard the rest of the file
                byte[] discard = new byte[4096];
                while (this.in.read(discard) >= 0) {

                }
                return new byte[0];
            }
            long s = IOHelper.skipFully(this.in, this.boxSize);
            if (s != 0) {
                throw new InvalidBitstreamException("Truncated extra box");
            }
        }
    }

    @Override
    public byte[] supplyExceptionally()
        throws IOException
    {
        if (!this.foundSignature) {
            byte[] signature = new byte[12];
            int remaining = IOHelper.readFully(this.in, signature);
            this.foundSignature = true;
            this.unbounded = false;
            if (!Arrays.equals(signature, CONTAINER_SIGNATURE)) {
                if (remaining != 0) {
                    // shorter than 12 bytes, kinda sus
                    byte[] buf = new byte[signature.length - remaining];
                    System.arraycopy(signature, 0, buf, 0, buf.length);
                    signature = buf;
                }
                this.boxSize = 0;
                this.posInBox = signature.length;
                this.container = false;
                return signature;
            } else {
                this.boxSize = 12;
                this.posInBox = 12;
                this.container = true;
            }
        }

        if (!this.container || this.unbounded || this.posInBox < this.boxSize) {
            int len = 4096;
            if (this.boxSize > 0 && this.boxSize - this.posInBox < len) {
                len = (int)(Math.min(Integer.MAX_VALUE, this.boxSize - this.posInBox));
            }
            byte[] buf = new byte[len];
            int remaining = IOHelper.readFully(this.in, buf);
            this.posInBox += len - remaining;
            if (remaining > 0) {
                if (remaining == len) {
                    return new byte[0];
                }
                byte[] b2 = new byte[len - remaining];
                System.arraycopy(buf, 0, b2, 0, b2.length);
                buf = b2;
            }
            return buf;
        }

        return this.containerDemux();
    }

    @Override
    public void close()
        throws IOException
    {
        this.in.close();
    }
}
