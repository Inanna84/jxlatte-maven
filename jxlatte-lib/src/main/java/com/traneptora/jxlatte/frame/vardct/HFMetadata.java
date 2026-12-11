package com.traneptora.jxlatte.frame.vardct;

import java.io.IOException;
import java.util.Arrays;

import com.traneptora.jxlatte.frame.Frame;
import com.traneptora.jxlatte.frame.modular.ModularChannel;
import com.traneptora.jxlatte.frame.modular.ModularStream;
import com.traneptora.jxlatte.io.Bitreader;
import com.traneptora.jxlatte.io.InvalidBitstreamException;
import com.traneptora.jxlatte.util.Dimension;
import com.traneptora.jxlatte.util.MathHelper;
import com.traneptora.jxlatte.util.Point;

public class HFMetadata
{
    public final int nbBlocks;
    public final TransformType[][] dctSelect;
    public final int[][] hfMultiplier;
    public final int[][][] hfStreamBuffer;
    public final Point[] blockList;

    public HFMetadata(Bitreader reader, int parentID, Dimension parentSize, Frame frame)
        throws IOException
    {
        int n = MathHelper.ceilLog2(parentSize.height * parentSize.width);
        this.nbBlocks = 1 + reader.readBits(n);
        int correlationHeight = (parentSize.height + 7) / 8;
        int correlationWidth = (parentSize.width + 7) / 8;
        ModularChannel xFromY = new ModularChannel(correlationHeight, correlationWidth, 0, 0);
        ModularChannel bFromY = new ModularChannel(correlationHeight, correlationWidth, 0, 0);
        ModularChannel blockInfo = new ModularChannel(2, this.nbBlocks, 0, 0);
        ModularChannel sharpness = new ModularChannel(parentSize.height, parentSize.width, 0, 0);
        ModularStream hfStream = new ModularStream(reader, frame, 1 + 2 * frame.getNumLFGroups() + parentID,
            new ModularChannel[] {xFromY, bFromY, blockInfo, sharpness});
        hfStream.decodeChannels(reader);
        this.hfStreamBuffer = hfStream.getDecodedBuffer();
        hfStream = null;
        this.dctSelect = new TransformType[parentSize.height][parentSize.width];
        this.hfMultiplier = new int[parentSize.height][parentSize.width];
        int[][] blockInfoBuffer = this.hfStreamBuffer[2];
        Point lastBlock = new Point();
        TransformType[] tta = TransformType.values();
        this.blockList = new Point[this.nbBlocks];
        for (int i = 0; i < this.nbBlocks; i++) {
            int type = blockInfoBuffer[0][i];
            if (type > 26 || type < 0) {
                throw new InvalidBitstreamException("Invalid Transform Type: " + type);
            }
            TransformType tt = tta[type];
            Point pos = this.placeBlock(lastBlock, tt, 1 + blockInfoBuffer[1][i]);
            lastBlock = new Point(pos);
            this.blockList[i] = pos;
        }
    }

    public String getBlockMapAsciiArt()
    {
        String[][] strings = new String[2 * this.dctSelect.length + 1][2 * this.dctSelect[0].length + 1];
        int k = 0;
        for (Point block : this.blockList) {
            int dw = this.dctSelect[block.y][block.x].dctSelectWidth;
            int dh = this.dctSelect[block.y][block.x].dctSelectHeight;
            strings[2 * block.y + 1][2 * block.x + 1] = String.format("%03d", k++ % 1000);
            for (int x = 0; x < dw; x++) {
                strings[2 * block.y][2 * (block.x + x)] = "+";
                strings[2 * block.y][2 * (block.x + x) + 1] = "---";
                strings[2 * (block.y + dh)][2 * (block.x + x)] = "+";
                strings[2 * (block.y + dh)][2 * (block.x + x) + 1] = "---";
            }
            for (int y = 0; y < dh; y++) {
                strings[2 * (block.y + y)][2 * block.x] = "+";
                strings[2 * (block.y + y) + 1][2 * block.x] = "|";
                strings[2 * (block.y + y)][2 * (block.x + dw)] = "+";
                strings[2 * (block.y + y) + 1][2 * (block.x + dw)] = "|";
            }
            strings[2 * (block.y + dh)][2 * (block.x + dw)] = "+";
        }
        StringBuilder builder = new StringBuilder();
        for (String[] string : strings) {
            for (int x = 0; x < string.length; x++) {
                String s = string[x];
                if (s == null) {
                    if (x % 2 == 0) {
                        s = " ";
                    } else {
                        s = "   ";
                    }
                }
                builder.append(s);
            }
            builder.append(String.format("%n"));
        }
        return builder.toString();
    }

    private Point placeBlock(Point lastBlock, TransformType block, int mul)
        throws InvalidBitstreamException
    {
        outerY: for (int y = lastBlock.y, x = lastBlock.x; y < this.dctSelect.length; y++, x = 0) {
            final TransformType[] dctY = this.dctSelect[y];
            outerX: for (; x < dctY.length; x++) {
                // block too big to put here
                if (block.dctSelectWidth + x > dctY.length) {
                    continue outerY;
                }
                // space occupied
                for (int ix = 0; ix < block.dctSelectWidth; ix++) {
                    final TransformType tt = dctY[x + ix];
                    if (tt != null) {
                        x += tt.dctSelectWidth - 1;
                        continue outerX;
                    }
                }
                Point pos = new Point(y, x);
                for (int iy = 0; iy < block.dctSelectHeight; iy++) {
                    Arrays.fill(this.dctSelect[y + iy], x, x + block.dctSelectWidth, block);
                    Arrays.fill(this.hfMultiplier[y + iy], x, x + block.dctSelectWidth, mul);
                }
                return pos;
            }
        }
        throw new InvalidBitstreamException("Could not find place for block: " + lastBlock);
    }
}
