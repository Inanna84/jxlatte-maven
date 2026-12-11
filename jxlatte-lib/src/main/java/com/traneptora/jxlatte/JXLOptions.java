package com.traneptora.jxlatte;

import com.traneptora.jxlatte.io.Loggers;

/**
 * Decoder-side options for {@link JXLDecoder} / {@link JXLCodestreamDecoder}.
 * CLI output settings live in {@code com.traneptora.jxlatte.CliOptions}.
 */
public class JXLOptions
{

    /** Leave peak detection to the transform heuristics. */
    public static final int PEAK_DETECT_AUTO = -1;
    /** Always run peak detection during color transforms. */
    public static final int PEAK_DETECT_ON = 1;
    /** Never run peak detection during color transforms. */
    public static final int PEAK_DETECT_OFF = 2;

    public int verbosity = Loggers.LOG_BASE;
    public boolean renderVarblocks = false;
    public boolean parseOnly = false;
    /** When true, spot-color extras are left as separate channels (not rendered into color). */
    public boolean norenderSpotColors = false;

    /** Optional label used in decoder info logs (e.g. input path or {@code <stdin>}). */
    public String input = null;

    public JXLOptions()
    {

    }

    public JXLOptions(JXLOptions options)
    {
        this.verbosity = options.verbosity;
        this.renderVarblocks = options.renderVarblocks;
        this.parseOnly = options.parseOnly;
        this.norenderSpotColors = options.norenderSpotColors;
        this.input = options.input;
    }
}
