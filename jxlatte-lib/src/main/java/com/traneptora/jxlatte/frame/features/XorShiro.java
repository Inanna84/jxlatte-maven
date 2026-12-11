package com.traneptora.jxlatte.frame.features;

import java.util.Random;

public class XorShiro
    extends Random
{

    private static final long serialVersionUID = 0xe9f7cb31bea47c85L;

    public static long splitMix64(long z)
    {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    private long[] state0 = new long[8];
    private long[] state1 = new long[8];
    private int[] batch = new int[16];
    private int batchPos = this.batch.length;

    public XorShiro(int seed0, int seed1, int seed2, int seed3)
    {
        this(((long)seed0 << 32) | (seed1 & 0xFF_FF_FF_FFL),
            ((long)seed2 << 32) | (seed3 & 0xFF_FF_FF_FFL));
    }

    public XorShiro(long seed0, long seed1)
    {
        this.state0[0] = splitMix64(seed0 + 0x9e3779b97f4a7c15L);
        this.state1[0] = splitMix64(seed1 + 0x9e3779b97f4a7c15L);
        for (int i = 1; i < 8; i++) {
            this.state0[i] = splitMix64(this.state0[i - 1]);
            this.state1[i] = splitMix64(this.state1[i - 1]);
        }
    }

    public void fill(int[] bits)
    {
        for (int i = 0; i < bits.length; i++) {
            if (this.batchPos >= this.batch.length) {
                this.fillBatch();
            }
            bits[i] = this.batch[this.batchPos++];
        }
    }

    @Override
    public int next(int bits)
    {
        if (this.batchPos >= this.batch.length) {
            this.fillBatch();
        }
        return this.batch[this.batchPos++] >>> (32 - bits);
    }

    private void fillBatch()
    {
        for (int i = 0; i < 8; i++) {
            final long a = this.state1[i];
            long b = this.state0[i];
            final long c = a + b;
            this.state0[i] = a;
            b ^= b << 23;
            this.state1[i] = b ^ a ^ (b >>> 18) ^ (a >>> 5);
            this.batch[2 * i] = (int)(c & 0xFF_FF_FF_FFL);
            this.batch[2 * i + 1] = (int)(c >>> 32);
        }
        this.batchPos = 0;
    }
}
