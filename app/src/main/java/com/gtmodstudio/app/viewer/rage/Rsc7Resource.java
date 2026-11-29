package com.gtmodstudio.app.viewer.rage;

import java.io.IOException;
import java.util.Arrays;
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

        int expectedSize = (int) totalSize;

        // Inflate directly from the original file.
        // No intermediate compressed-body copy is needed.
        byte[] data = decompress(
                fileData,
                16,
                fileData.length - 16,
                expectedSize
        );

        int systemSize = (int) header.systemSize;

        byte[] system = Arrays.copyOfRange(
                data, 0, systemSize);

        byte[] graphics = Arrays.copyOfRange(
                data, systemSize, expectedSize);

        return new Rsc7Resource(header, system, graphics);
    }

    private static byte[] decompress(
            byte[] input,
            int inputOffset,
            int inputLength,
            int expectedSize) throws IOException {

        if (expectedSize <= 0) {
            throw new IOException("Invalid decompressed size.");
        }

        // Allocate exactly the expected output size.
        byte[] output = new byte[expectedSize];

        Inflater inflater = new Inflater(true);

        try {
            inflater.setInput(input, inputOffset, inputLength);

            int offset = 0;

            while (offset < expectedSize &&
                    !inflater.finished()) {

                int count;

                try {
                    count = inflater.inflate(
                            output,
                            offset,
                            expectedSize - offset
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

            // Probe one byte to detect output larger than the header size.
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

            if (offset != expectedSize) {
                throw new IOException(
                        "RSC7 size mismatch. Expected "
                        + expectedSize + ", got " + offset);
            }

            return output;

        } finally {
            inflater.end();
        }
    }
}
