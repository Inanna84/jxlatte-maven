package com.traneptora.jxlatte.bundle;

import java.io.IOException;
import java.util.Arrays;

import com.traneptora.jxlatte.io.Bitreader;
import com.traneptora.jxlatte.io.InvalidBitstreamException;

public class PassesInfo
{
    public final int numPasses;
    public final int numDS;
    public final int[] shift;
    public final int[] downSample;
    public final int[] lastPass;

    public PassesInfo()
    {
        this.numPasses = 1;
        this.numDS = 0;
        this.shift = new int[1];
        this.downSample = new int[] {1};
        this.lastPass = new int[0];
    }

    public PassesInfo(Bitreader reader)
        throws IOException
    {
        this.numPasses = reader.readU32(1, 0, 2, 0, 3, 0, 4, 3);
        this.numDS = this.numPasses != 1 ? reader.readU32(0, 0, 1, 0, 2, 0, 3, 1) : 0;
        if (this.numDS >= this.numPasses) {
            throw new InvalidBitstreamException("num_ds < num_passes violated");
        }
        this.shift = new int[this.numPasses];
        for (int i = 0; i < this.numPasses - 1; i++) {
            this.shift[i] = reader.readBits(2);
        }
        this.shift[this.numPasses - 1] = 0;
        this.downSample = new int[this.numDS + 1];
        for (int i = 0; i < this.numDS; i++) {
            this.downSample[i] = 1 << reader.readBits(2);
        }
        this.lastPass = new int[this.numDS + 1];
        for (int i = 0; i < this.numDS; i++) {
            this.lastPass[i] = reader.readU32(0, 0, 1, 0, 2, 0, 0, 3);
        }
        this.downSample[this.numDS] = 1;
        this.lastPass[this.numDS] = this.numPasses - 1;
    }

    @Override
    public String toString()
    {
        return String.format("PassesInfo [numPasses=%s, numDS=%s, shift=%s, downSample=%s, lastPass=%s]",
            this.numPasses,
            this.numDS, Arrays.toString(this.shift), Arrays.toString(this.downSample), Arrays.toString(this.lastPass));
    }
}
