package com.traneptora.jxlatte.frame.modular;

import java.io.IOException;

import com.traneptora.jxlatte.io.Bitreader;

public class WPParams
{
    public final int param1;
    public final int param2;
    public final int param3a;
    public final int param3b;
    public final int param3c;
    public final int param3d;
    public final int param3e;
    public final int[] weight = new int[4];

    public WPParams(Bitreader reader)
        throws IOException
    {
        if (reader.readBool()) {
            this.param1 = 16;
            this.param2 = 10;
            this.param3a = this.param3b = this.param3c = 7;
            this.param3d = this.param3e = 0;
            this.weight[0] = 13;
            this.weight[1] = this.weight[2] = this.weight[3] = 12;
        } else {
            this.param1 = reader.readBits(5);
            this.param2 = reader.readBits(5);
            this.param3a = reader.readBits(5);
            this.param3b = reader.readBits(5);
            this.param3c = reader.readBits(5);
            this.param3d = reader.readBits(5);
            this.param3e = reader.readBits(5);
            this.weight[0] = reader.readBits(4);
            this.weight[1] = reader.readBits(4);
            this.weight[2] = reader.readBits(4);
            this.weight[3] = reader.readBits(4);
        }
    }
}
