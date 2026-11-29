package com.gtmodstudio.app.viewer.rage;

import java.io.IOException;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

public final class Rsc7Resource {

    public final Rsc7Header header;
    public final byte[] systemData;
    public final byte[] graphicsData;

    private Rsc7Resource(
            Rsc7Header header,
            byte[] systemData,
            byte[] graphicsData) {

        this.header = header;
        this.systemData = systemData;
        this.graphicsData = graphicsData;
    }

    public static Rsc7Resource parse(byte[] fileData)
            throws IOException {

        if (fileData == null || fileData.length <= 16) {
            throw new IOException("RSC7 body is missing.");
        }

        Rsc7Header header = Rsc7Header.parse(fileData);

        long totalSize =
                header.systemSize + header.graphicsSize;

        if (header.systemSize < 0 ||
                header.graphicsSize < 0 ||
                totalSize <= 0 ||
                totalSize >= Integer.MAX_VALUE) {
            throw new IOException("Invalid RSC7 size.");
        }

        byte[][] sections = decompress(
                fileData,
                16,
                fileData.length - 16,
                (int) header.systemSize,
                (int) header.graphicsSize
        );

        return new Rsc7Resource(
                header,
                sections[0],
                sections[1]
        );
    }

    private static byte[][] decompress(
            byte[] input,
            int inputOffset,
            int inputLength,
            int systemSize,
            int graphicsSize) throws IOException {

        if (systemSize <= 0 || graphicsSize < 0) {
            throw new IOException("Invalid decompressed size.");
        }

        // Inflate directly into the final section arrays.
        // Avoid a temporary combined output array and copies.
        byte[] system = new byte[systemSize];
        byte[] graphics = new byte[graphicsSize];

        Inflater inflater = new Inflater(true);

        try {
            inflater.setInput(input, inputOffset, inputLength);

            inflateSection(inflater, system);
            inflateSection(inflater, graphics);

            // Probe one byte to detect output larger than
            // the sizes declared by the RSC7 header.
            if (!inflater.finished()) {
                byte[] probe = new byte[1];

                int extra;

                try {
                    extra = inflater.inflate(probe);
                } catch (DataFormatException e) {
                    throw new IOException(
                            "Invalid RSC7 DEFLATE stream.", e);
                }

                if (extra > 0) {
                    throw new IOException(
                            "RSC7 decompressed data exceeds expected size.");
                }
            }

            if (!inflater.finished()) {
                throw new IOException(
                        "Incomplete RSC7 DEFLATE stream.");
            }

            return new byte[][] { system, graphics };

        } finally {
            inflater.end();
        }
    }

    private static void inflateSection(
            Inflater inflater,
            byte[] output) throws IOException {

        int offset = 0;

        while (offset < output.length &&
                !inflater.finished()) {

            int count;

            try {
                count = inflater.inflate(
                        output,
                        offset,
                        output.length - offset
                );
            } catch (DataFormatException e) {
                throw new IOException(
                        "Invalid RSC7 DEFLATE stream.", e);
            }

            offset += count;

            if (count == 0 && !inflater.finished()) {
                if (inflater.needsDictionary()) {
                    throw new IOException(
                            "RSC7 requires a dictionary.");
                }

                if (inflater.needsInput()) {
                    throw new IOException(
                            "Incomplete RSC7 DEFLATE stream.");
                }

                throw new IOException(
                        "RSC7 decompression stalled.");
            }
        }

        if (offset != output.length) {
            throw new IOException(
                    "RSC7 size mismatch. Expected "
                    + output.length + ", got " + offset);
        }
    }
}
