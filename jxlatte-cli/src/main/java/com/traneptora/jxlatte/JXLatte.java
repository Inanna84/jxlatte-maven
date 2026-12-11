package com.traneptora.jxlatte;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.InflaterInputStream;

import com.traneptora.jxlatte.color.ColorFlags;
import com.traneptora.jxlatte.io.InvalidBitstreamException;
import com.traneptora.jxlatte.io.Loggers;
import com.traneptora.jxlatte.io.NpyWriter;
import com.traneptora.jxlatte.io.PFMWriter;
import com.traneptora.jxlatte.io.PNGWriter;
import com.traneptora.jxlatte.util.functional.ExceptionalConsumer;

public class JXLatte
{

    public static final String JXLATTE_VERSION = "0.1.0";

    private static final List<String> yesOptions = Arrays.asList("", "yes", "true");
    private static final List<String> noOptions = Arrays.asList("no", "false");

    /** Flags that take a required value as the next argv when written without {@code =}. */
    private static final Set<String> VALUE_NEXT = new HashSet<>(Arrays.asList(
        "format", "png-depth", "png-compression", "threads",
        "icc_out", "metadata_out", "orig_icc_out", "preview_out"));

    private static void writeImage(ExceptionalConsumer<? super OutputStream> writer,
        String outputFilename)
        throws IOException
    {
        boolean stdout = outputFilename.equals("-");
        OutputStream out = new BufferedOutputStream(stdout ? System.out : new FileOutputStream(outputFilename));
        try {
            writer.accept(out);
            out.flush();
        } finally {
            if (!outputFilename.equals("-")) {
                out.close();
            }
        }
    }

    private static void writePNG(String outputFilename, JXLImage image, CliOptions options)
        throws IOException
    {
        boolean hdr = options.hdr == CliOptions.HDR_AUTO ? image.isHDR() : options.hdr == CliOptions.HDR_ON;
        int bitDepth = hdr ? 16 : options.outputDepth;
        PNGWriter writer = new PNGWriter(image, bitDepth, options.outputCompression, hdr, options.peakDetect);
        writer.setWriteSrgbIcc(options.forceSrgbIcc);
        writeImage(writer::write, outputFilename);
    }

    private static void writePFM(String outputFilename, JXLImage image, CliOptions options)
        throws IOException
    {
        PFMWriter writer = new PFMWriter(image);
        writeImage(writer::write, outputFilename);
    }

    /**
     * Conformance runners call lcms2 on {@code --icc_out}; an empty profile segfaults the
     * ctypes binding. Fall back to a bundled sRGB (or gray) ICC when the image has none.
     */
    private static byte[] resolveIccProfile(JXLImage image)
        throws IOException
    {
        if (image != null && image.hasICCProfile()) {
            return image.getICCProfile();
        }
        boolean gray = image != null && image.getColorEncoding() == ColorFlags.CE_GRAY;
        String resource = gray ? "/bt709-d65-srgb-gray.icc.zz" : "/bt709-d65-srgb.icc.zz";
        try (InputStream in = JXLatte.class.getResourceAsStream(resource)) {
            if (in == null) {
                return new byte[0];
            }
            try (InflaterInputStream zin = new InflaterInputStream(in);
                ByteArrayOutputStream bout = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = zin.read(buf)) >= 0) {
                    bout.write(buf, 0, n);
                }
                return bout.toByteArray();
            }
        }
    }

    private static void writeSideOutputs(CliOptions options, JXLImage lastImage, int frameCount)
        throws IOException
    {
        byte[] icc = resolveIccProfile(lastImage);
        if (options.iccOut != null) {
            Files.write(Paths.get(options.iccOut), icc);
        }
        if (options.origIccOut != null) {
            Files.write(Paths.get(options.origIccOut), icc);
        }
        if (options.metadataOut != null) {
            StringBuilder meta = new StringBuilder(32 + frameCount * 16);
            meta.append("{\"frames\":[");
            for (int i = 0; i < frameCount; i++) {
                if (i > 0) {
                    meta.append(',');
                }
                meta.append("{\"name\":\"\"}");
            }
            meta.append("]}");
            Files.write(Paths.get(options.metadataOut), meta.toString().getBytes(StandardCharsets.US_ASCII));
        }
        // preview_out: accepted for djxl compatibility; preview decode is unsupported
    }

    private static void usage(boolean success)
    {
        String[] lines = new String[] {
            "jxlatte, version: " + JXLATTE_VERSION,
            "Usage: java -jar jxlatte.jar [options...] [--] <input.jxl> [output]",
            "",
            "Options: ",
            "    --help",
            "        print this message",
            "    --info",
            "        output info about the input file",
            "    --info=verbose, --verbose, --v",
            "        be more verbose with info",
            "    --debug",
            "        turn on debugging output",
            "",
            "    --format=<png|pfm|npy>",
            "        write image in this output format",
            "    --png-depth=N",
            "        use N-bit output for PNG, N must be 8 or 16",
            "    --png-compression=N",
            "        use zlib level N to compress PNG output, N must be 0-9",
            "    --png-hdr",
            "        output PNG files in HDR",
            "        (BT.2020 Primaries, D65 White Point, PQ Transfer)",
            "    --png-peak-detect",
            "        Run peak detection when writing SDR PNGs",
            "    --png-force-srgb-icc",
            "        Force writing an ICC profile to the output PNG even when writing sRGB",
            "",
            "    --icc_out <file>",
            "        write the decoded ICC profile (for conformance runners)",
            "    --metadata_out <file>",
            "        write minimal frame metadata JSON (for conformance runners)",
            "    --orig_icc_out <file>",
            "        write the original ICC profile if available",
            "    --preview_out <file>",
            "        accepted for djxl compatibility (preview not supported)",
            "    --norender_spotcolors",
            "        omit spot-color channels from NPY output",
            "",
            "    --draw-varblocks",
            "        Show varblocks for VarDCT images",
            "    --threads=N",
            "        Use N threads (0 for auto)",
            "    --parse-only",
            "        Read through the input without decoding frame data",
            "",
            "If the output filename is not provided, jxlatte will discard the decoded pixels.",
        };
        System.err.println(String.join(String.format("%n"), lines));
        System.exit(success ? 0 : 1);
    }

    private static boolean parseFlag(String name, String value, String valueL)
    {
        if (yesOptions.contains(valueL)) {
            return true;
        } else if (noOptions.contains(valueL)) {
            return false;
        } else {
            System.err.format("jxlatte: Unknown --%s flag: %s%n", name, valueL);
            System.exit(1);
            return false;
        }
    }

    private static boolean arrayContains(String value, String... arr)
    {
        return Stream.<String> of(arr).anyMatch(value::equals);
    }

    /**
     * @return next index to process in {@code args}
     */
    private static int parseOption(CliOptions options, String[] args, int index, boolean foundMM)
    {
        String arg = args[index];
        if (foundMM || !arg.startsWith("--")) {
            if (options.input == null) {
                options.input = arg;
                return index + 1;
            }
            if (options.output == null) {
                options.output = arg;
                return index + 1;
            }
            System.err.format("jxlatte: Invalid trailing argument: %s%n", arg);
            System.exit(1);
        }
        if (arg.equals("--")) {
            return index + 1;
        }

        int indexEq = arg.indexOf("=");
        String key = indexEq >= 0 ? arg.substring(2, indexEq) : arg.substring(2);
        String value = indexEq >= 0 ? arg.substring(indexEq + 1) : "";
        String keyL = key.toLowerCase(Locale.ROOT);
        int next = index + 1;
        if (indexEq < 0 && VALUE_NEXT.contains(keyL)) {
            if (next >= args.length) {
                System.err.format("jxlatte: Missing value for --%s%n", keyL);
                System.exit(1);
            }
            value = args[next];
            next++;
        }
        String valueL = value.toLowerCase(Locale.ROOT);

        switch (keyL) {
            case "":
                return next;

            case "help":
                usage(true);
                return next;

            case "format":
                if (valueL.equals("png")) {
                    options.outputFormat = CliOptions.OUTPUT_PNG;
                } else if (valueL.equals("pfm")) {
                    options.outputFormat = CliOptions.OUTPUT_PFM;
                } else if (valueL.equals("npy")) {
                    options.outputFormat = CliOptions.OUTPUT_NPY;
                } else {
                    System.err.format("jxlatte: Unknown --format: %s%n", value);
                    System.exit(1);
                }
                return next;

            case "debug":
                options.debug = parseFlag(key, value, valueL);
                return next;

            case "png-force-srgb-icc":
                options.forceSrgbIcc = parseFlag(key, value, valueL);
                return next;

            case "png-hdr":
                if (arrayContains(valueL, "", "auto")) {
                    options.hdr = CliOptions.HDR_AUTO;
                } else if (arrayContains(valueL, "yes", "true", "hdr")) {
                    options.hdr = CliOptions.HDR_ON;
                } else if (arrayContains(valueL, "no", "false", "sdr")) {
                    options.hdr = CliOptions.HDR_OFF;
                } else {
                    System.err.format("jxlatte: Unknown --png-hdr flag: %s%n", value);
                    System.exit(1);
                }
                return next;

            case "png-depth":
                try {
                    options.outputDepth = Integer.parseInt(valueL);
                } catch (NumberFormatException nfe) {
                    System.err.format("jxlatte: Not an integer: %s%n", value);
                    System.exit(1);
                }
                if (options.outputDepth != 8 && options.outputDepth != 16) {
                    System.err.println("jxlatte: Only 8-bit and 16-bit outputs supported in PNG");
                    System.exit(1);
                }
                return next;

            case "png-compression":
                try {
                    options.outputCompression = Integer.parseInt(valueL);
                } catch (NumberFormatException nfe) {
                    System.err.format("jxlatte: Not an integer: %s%n", value);
                    System.exit(1);
                }
                if (options.outputCompression < 0 || options.outputCompression > 9) {
                    System.err.println("jxlatte: Only compression 0-9 supported in PNG");
                    System.exit(1);
                }
                return next;

            case "png-peak-detect":
                if (arrayContains(valueL, "", "auto")) {
                    options.peakDetect = JXLOptions.PEAK_DETECT_AUTO;
                } else if (arrayContains(valueL, "yes", "true")) {
                    options.peakDetect = JXLOptions.PEAK_DETECT_ON;
                } else if (arrayContains(valueL, "no", "false")) {
                    options.peakDetect = JXLOptions.PEAK_DETECT_OFF;
                } else {
                    System.err.format("jxlatte: Unknown --png-peak-detect flag: %s%n", value);
                    System.exit(1);
                }
                return next;

            case "info":
                if (arrayContains(valueL, "", "info", "yes", "true")) {
                    options.decoder.verbosity = Loggers.LOG_INFO;
                } else if (arrayContains(valueL, "no", "false")) {
                    options.decoder.verbosity = Loggers.LOG_BASE;
                } else if (arrayContains(valueL, "v", "verbose")) {
                    options.decoder.verbosity = Loggers.LOG_VERBOSE;
                } else if (valueL.equals("trace")) {
                    options.decoder.verbosity = Loggers.LOG_TRACE;
                } else {
                    System.err.format("jxlatte: Unknown --info flag: %s%n", value);
                    System.exit(1);
                }
                return next;

            case "v":
            case "verbose":
                if (arrayContains(valueL, "", "yes", "true", "v", "verbose")) {
                    options.decoder.verbosity = Loggers.LOG_VERBOSE;
                } else if (arrayContains(valueL, "no", "false")) {
                    options.decoder.verbosity = Loggers.LOG_BASE;
                } else {
                    System.err.format("jxlatte: Unknown --verbose flag: %s%n", value);
                    System.exit(1);
                }
                return next;

            case "parse-only":
                options.decoder.parseOnly = parseFlag(key, value, valueL);
                return next;

            case "draw-varblocks":
                options.decoder.renderVarblocks = parseFlag(key, value, valueL);
                return next;

            case "norender_spotcolors":
                options.decoder.norenderSpotColors = parseFlag(key, value, valueL);
                return next;

            case "icc_out":
                options.iccOut = value;
                return next;

            case "metadata_out":
                options.metadataOut = value;
                return next;

            case "orig_icc_out":
                options.origIccOut = value;
                return next;

            case "preview_out":
                options.previewOut = value;
                return next;

            case "threads":
                try {
                    options.threads = Integer.parseInt(valueL);
                } catch (NumberFormatException nfe) {
                    System.err.format("jxlatte: Not an integer: %s%n", value);
                    System.exit(1);
                }
                if (options.threads < 0 || options.threads > 65536) {
                    System.err.format("jxlatte: Illegal number of threads: %s%n", value);
                    System.exit(1);
                }
                return next;

            default:
                System.err.format("jxlatte: Unknown arg: %s%n", arg);
                System.exit(1);
                return next;
        }
    }

    private static CliOptions parseOptions(String... args)
    {
        if (args.length == 0) {
            usage(false);
        }
        CliOptions options = new CliOptions();
        boolean foundMM = false;
        for (int i = 0; i < args.length;) {
            if (args[i].equals("--")) {
                foundMM = true;
            }
            i = parseOption(options, args, i, foundMM);
        }

        if (options.input == null) {
            System.err.format("jxlatte: Missing input filename%n%n");
            usage(false);
        }

        if (options.output != null && options.outputFormat == CliOptions.OUTPUT_DEFAULT) {
            int idx = options.output.lastIndexOf('.');
            if (idx >= 0) {
                String ext = options.output.substring(idx + 1).toLowerCase(Locale.ROOT);
                if (ext.equals("pfm")) {
                    options.outputFormat = CliOptions.OUTPUT_PFM;
                } else if (ext.equals("png")) {
                    options.outputFormat = CliOptions.OUTPUT_PNG;
                } else if (ext.equals("npy")) {
                    options.outputFormat = CliOptions.OUTPUT_NPY;
                }
            }
        }

        if (options.output != null && options.outputFormat == CliOptions.OUTPUT_DEFAULT) {
            System.err.println("jxlatte: Unable to determine output format from file extension.");
            System.exit(1);
        }

        if (options.decoder.verbosity < Loggers.LOG_VERBOSE && options.decoder.parseOnly) {
            options.decoder.verbosity = Loggers.LOG_VERBOSE;
        }

        options.decoder.input = options.input.equals("-") ? null : options.input;

        return options;
    }

    private static JXLImage decodeOne(CliOptions options, JXLDecoder decoder)
    {
        try {
            return decoder.decode();
        } catch (EOFException | InvalidBitstreamException ex) {
            System.err.println("jxlatte: Invalid input bitstream");
            if (options.debug) {
                ex.printStackTrace();
            }
            System.exit(3);
        } catch (IOException ioe) {
            System.err.println("jxlatte: I/O error occurred");
            if (options.debug) {
                ioe.printStackTrace();
            }
            System.exit(2);
        } catch (UnsupportedOperationException uoe) {
            System.err.format("jxlatte: %s%n", uoe.getMessage());
            if (options.debug) {
                uoe.printStackTrace();
            }
            System.exit(4);
        } catch (Exception re) {
            System.err.println("jxlatte: BUG: " + re.getMessage());
            re.printStackTrace();
            System.exit(4);
        }
        return null;
    }

    private static void handleWriteError(CliOptions options, Exception ex)
    {
        if (ex instanceof FileNotFoundException) {
            System.err.println("jxlatte: Could not open output file for writing");
        } else {
            System.err.println("jxlatte: Error writing output file");
        }
        if (options.debug) {
            ex.printStackTrace();
        }
        System.exit(2);
    }

    private static void decodeAndWrite(CliOptions options, JXLDecoder decoder)
    {
        if (options.outputFormat == CliOptions.OUTPUT_NPY && options.output != null) {
            decodeAndWriteNpy(options, decoder);
            return;
        }

        while (true) {
            JXLImage image = decodeOne(options, decoder);
            boolean atEnd;
            try {
                atEnd = decoder.atEnd();
            } catch (IOException ioe) {
                handleWriteError(options, ioe);
                return;
            }
            if (image == null) {
                if (!(options.decoder.parseOnly && !atEnd)) {
                    break;
                }
                continue;
            }
            if (options.output != null) {
                try {
                    if (options.outputFormat == CliOptions.OUTPUT_PFM) {
                        System.err.println("Decoded to pixels, writing PFM output.");
                        writePFM(options.output, image, options);
                    } else if (options.outputFormat == CliOptions.OUTPUT_PNG) {
                        System.err.println("Decoded to pixels, writing PNG output.");
                        writePNG(options.output, image, options);
                    }
                    writeSideOutputs(options, image, 1);
                } catch (IOException ioe) {
                    handleWriteError(options, ioe);
                }
            } else {
                System.err.println("Decoded to pixels, discarding output.");
            }
            break;
        }
    }

    private static void decodeAndWriteNpy(CliOptions options, JXLDecoder decoder)
    {
        NpyWriter npy = new NpyWriter(options.decoder.norenderSpotColors);
        JXLImage last = null;
        while (true) {
            JXLImage image = decodeOne(options, decoder);
            boolean atEnd;
            try {
                atEnd = decoder.atEnd();
            } catch (IOException ioe) {
                handleWriteError(options, ioe);
                return;
            }
            if (image == null) {
                if (options.decoder.parseOnly && !atEnd) {
                    continue;
                }
                break;
            }
            npy.addFrame(image);
            last = image;
            if (atEnd) {
                break;
            }
        }
        if (npy.getFrameCount() == 0) {
            System.err.println("jxlatte: No frames decoded for NPY output");
            System.exit(3);
        }
        try {
            System.err.format("Decoded %d frame(s), writing NPY output.%n",
                Integer.valueOf(npy.getFrameCount()));
            writeImage(npy::write, options.output);
            writeSideOutputs(options, last, npy.getFrameCount());
        } catch (IOException ioe) {
            handleWriteError(options, ioe);
        }
    }

    public static void main(String[] args)
    {
        CliOptions options = parseOptions(args);

        JXLDecoder decoder = null;
        try {
            decoder = options.input.equals("-")
                ? new JXLDecoder(System.in, options.decoder)
                : new JXLDecoder(options.input, options.decoder);
        } catch (FileNotFoundException ex) {
            System.err.format("jxlatte: Unable to open file: %s%n", options.input);
            System.exit(2);
        }

        decodeAndWrite(options, decoder);

        try {
            decoder.close();
        } catch (IOException ioe) {
            if (options.debug) {
                ioe.printStackTrace();
            }
            System.exit(2);
        }

        if (options.output != null && options.output.equals("-")) {
            System.out.close();
        }
    }

    private JXLatte()
    {

    }
}
