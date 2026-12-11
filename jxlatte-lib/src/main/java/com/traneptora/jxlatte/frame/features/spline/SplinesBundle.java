package com.traneptora.jxlatte.frame.features.spline;

import java.io.IOException;

import com.traneptora.jxlatte.entropy.EntropyStream;
import com.traneptora.jxlatte.io.Bitreader;
import com.traneptora.jxlatte.io.InvalidBitstreamException;
import com.traneptora.jxlatte.io.Loggers;
import com.traneptora.jxlatte.util.MathHelper;
import com.traneptora.jxlatte.util.Point;

public class SplinesBundle
{

    public final int numSplines;
    public final int quantAdjust;
    public final Point[] splinePos;
    public final int[] controlCount;
    public final Point[][] controlPoints;
    public final int[][] coeffX;
    public final int[][] coeffY;
    public final int[][] coeffB;
    public final int[][] coeffSigma;

    public SplinesBundle(Loggers loggers, Bitreader reader)
        throws IOException
    {
        EntropyStream stream = new EntropyStream(loggers, reader, 6);
        this.numSplines = 1 + stream.readSymbol(reader, 2);
        this.splinePos = new Point[this.numSplines];
        for (int i = 0; i < this.numSplines; i++) {
            int x = stream.readSymbol(reader, 1);
            int y = stream.readSymbol(reader, 1);
            if (i != 0) {
                x = MathHelper.unpackSigned(x) + this.splinePos[i - 1].x;
                y = MathHelper.unpackSigned(y) + this.splinePos[i - 1].y;
            }
            this.splinePos[i] = new Point(y, x);
        }
        this.quantAdjust = MathHelper.unpackSigned(stream.readSymbol(reader, 0));
        this.controlCount = new int[this.numSplines];
        this.controlPoints = new Point[this.numSplines][];
        this.coeffX = new int[this.numSplines][32];
        this.coeffY = new int[this.numSplines][32];
        this.coeffB = new int[this.numSplines][32];
        this.coeffSigma = new int[this.numSplines][32];
        for (int i = 0; i < this.numSplines; i++) {
            this.controlCount[i] = 1 + stream.readSymbol(reader, 3);
            this.controlPoints[i] = new Point[this.controlCount[i]];
            this.controlPoints[i][0] = new Point(this.splinePos[i]);
            int[] deltaY = new int[this.controlCount[i] - 1];
            int[] deltaX = new int[deltaY.length];
            for (int j = 0; j < deltaY.length; j++) {
                deltaX[j] = MathHelper.unpackSigned(stream.readSymbol(reader, 4));
                deltaY[j] = MathHelper.unpackSigned(stream.readSymbol(reader, 4));
            }
            int cY = this.controlPoints[i][0].y;
            int cX = this.controlPoints[i][0].x;
            int dY = 0, dX = 0;
            for (int j = 1; j < this.controlCount[i]; j++) {
                dY += deltaY[j - 1];
                dX += deltaX[j - 1];
                cY += dY;
                cX += dX;
                this.controlPoints[i][j] = new Point(cY, cX);
            }
            for (int j = 0; j < 32; j++) {
                this.coeffX[i][j] = MathHelper.unpackSigned(stream.readSymbol(reader, 5));
            }
            for (int j = 0; j < 32; j++) {
                this.coeffY[i][j] = MathHelper.unpackSigned(stream.readSymbol(reader, 5));
            }
            for (int j = 0; j < 32; j++) {
                this.coeffB[i][j] = MathHelper.unpackSigned(stream.readSymbol(reader, 5));
            }
            for (int j = 0; j < 32; j++) {
                this.coeffSigma[i][j] = MathHelper.unpackSigned(stream.readSymbol(reader, 5));
            }
        }
        if (!stream.validateFinalState()) {
            throw new InvalidBitstreamException("Illegal final ANS state");
        }
    }
}
