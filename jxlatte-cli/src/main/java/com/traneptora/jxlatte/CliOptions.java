package com.traneptora.jxlatte;

import java.util.zip.Deflater;

/**
 * CLI-only options (I/O paths, output format, PNG/NPY knobs).
 * Decoder behavior is configured via {@link #decoder}.
 */
public class CliOptions
{

    public static final int OUTPUT_DEFAULT = -1;
    public static final int OUTPUT_PNG = 0;
    public static final int OUTPUT_PFM = 1;
    public static final int OUTPUT_NPY = 2;

    public static final int HDR_AUTO = -1;
    public static final int HDR_ON = 1;
    public static final int HDR_OFF = 2;

    public final JXLOptions decoder = new JXLOptions();

    public boolean debug = false;
    public int outputFormat = OUTPUT_DEFAULT;
    public int hdr = HDR_AUTO;
    public int outputDepth = -1;
    public int outputCompression = Deflater.BEST_SPEED;
    public int peakDetect = JXLOptions.PEAK_DETECT_AUTO;
    public int threads = 0;
    public boolean forceSrgbIcc = false;

    public String input = null;
    public String output = null;

    /** Side outputs for the libjxl conformance runner (djxl-compatible). */
    public String iccOut = null;
    public String metadataOut = null;
    public String origIccOut = null;
    public String previewOut = null;

    public CliOptions()
    {

    }
}
