package com.traneptora.jxlatte.frame.vardct;

import java.io.IOException;

import com.traneptora.jxlatte.entropy.EntropyStream;
import com.traneptora.jxlatte.io.Bitreader;
import com.traneptora.jxlatte.io.InvalidBitstreamException;
import com.traneptora.jxlatte.io.Loggers;
import com.traneptora.jxlatte.util.MathHelper;

public class HFBlockContext
{
    public final int[] clusterMap;
    public final int numClusters;
    public final int[][] lfThresholds = new int[3][];
    public final int[] qfThresholds;
    public final int numLFContexts;

    public HFBlockContext(Bitreader reader, Loggers loggers)
        throws IOException
    {
        boolean useDefault = reader.readBool();
        if (useDefault) {
            this.clusterMap = new int[] {
                0, 1, 2, 2, 3, 3, 4, 5, 6, 6, 6, 6, 6,
                7, 8, 9, 9, 10, 11, 12, 13, 14, 14, 14, 14, 14,
                7, 8, 9, 9, 10, 11, 12, 13, 14, 14, 14, 14, 14,
            };
            this.numClusters = 15;
            this.qfThresholds = new int[0];
            this.lfThresholds[0] = this.lfThresholds[1] = this.lfThresholds[2] = new int[0];
            this.numLFContexts = 1;
            return;
        }
        int[] nbLFThresh = new int[3];
        int lfCtx = 1;
        for (int i = 0; i < 3; i++) {
            nbLFThresh[i] = reader.readBits(4);
            lfCtx *= nbLFThresh[i] + 1;
            this.lfThresholds[i] = new int[nbLFThresh[i]];
            for (int j = 0; j < nbLFThresh[i]; j++) {
                int t = reader.readU32(0, 4, 16, 8, 272, 16, 65808, 32);
                this.lfThresholds[i][j] = MathHelper.unpackSigned(t);
            }
        }
        this.numLFContexts = lfCtx;
        int nbQfThresh = reader.readBits(4);
        this.qfThresholds = new int[nbQfThresh];
        // SPEC: spec is missing the "1 + " here.
        for (int i = 0; i < nbQfThresh; i++) {
            this.qfThresholds[i] = 1 + reader.readU32(0, 2, 4, 3, 12, 5, 44, 8);
        }
        int bSize = 39 * (nbQfThresh + 1);
        for (int i = 0; i < 3; i++) {
            bSize *= nbLFThresh[i] + 1;
        }
        if (bSize > 39 * 64) {
            throw new InvalidBitstreamException("HF block Size too large");
        }
        this.clusterMap = new int[bSize];
        this.numClusters = EntropyStream.readClusterMap(loggers, reader, this.clusterMap, 16);
        loggers.log(Loggers.LOG_TRACE, "HFBlockContext Cluster Map: %s", this.clusterMap);
    }
}
