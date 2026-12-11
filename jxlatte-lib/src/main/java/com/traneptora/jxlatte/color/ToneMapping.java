package com.traneptora.jxlatte.color;

import java.io.IOException;

import com.traneptora.jxlatte.io.Bitreader;
import com.traneptora.jxlatte.io.InvalidBitstreamException;

public class ToneMapping
{
    public final float intensityTarget;
    public final float minNits;
    public final boolean relativeToMaxDisplay;
    public final float linearBelow;

    public ToneMapping()
    {
        this.intensityTarget = 255f;
        this.minNits = 0f;
        this.relativeToMaxDisplay = false;
        this.linearBelow = 0f;
    }

    public ToneMapping(Bitreader reader)
        throws IOException
    {
        if (reader.readBool()) {
            this.intensityTarget = 255f;
            this.minNits = 0f;
            this.relativeToMaxDisplay = false;
            this.linearBelow = 0f;
        } else {
            this.intensityTarget = reader.readF16();
            if (this.intensityTarget <= 0f) {
                throw new InvalidBitstreamException("Intensity Target must be positive");
            }
            this.minNits = reader.readF16();
            if (this.minNits < 0f) {
                throw new InvalidBitstreamException("Min Nits must be positive");
            }
            if (this.minNits > this.intensityTarget) {
                throw new InvalidBitstreamException("Min Nits must be at most the Intensity Target");
            }
            this.relativeToMaxDisplay = reader.readBool();
            this.linearBelow = reader.readF16();
            if (this.relativeToMaxDisplay && (this.linearBelow < 0f || this.linearBelow > 1f)) {
                throw new InvalidBitstreamException("Linear Below out of relative range");
            }
            if (!this.relativeToMaxDisplay && this.linearBelow < 0f) {
                throw new InvalidBitstreamException("Linear Below must be nonnegative");
            }
        }
    }
}
