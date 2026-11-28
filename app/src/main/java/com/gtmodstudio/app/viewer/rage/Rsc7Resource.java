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

        Rsc7Header header = Rsc7Header.parse(fileData);

        long totalSize =
                header.systemSize + header.graphicsSize;

        if (totalSize <= 0 ||
                totalSize >= Integer.MAX_VALUE) {
            throw new IOException("Invalid RSC7 size.");
        }

        if (fileData.length <= 16) {
            throw new IOException("RSC7 body is missing.");
        }

        int expectedSize = (int) totalSize;

        byte[] body = Arrays.copyOfRange(
                fileData, 16, fileData.length);

        byte[] data = decompressOrRaw(body, expectedSize);

        byte[] system = Arrays.copyOfRange(
                data, 0, (int) header.systemSize);

        byte[] graphics = Arrays.copyOfRange(
                data,
                (int) header.systemSize,
                expectedSize);

        return new Rsc7Resource(header, system, graphics);
    }

    private static byte[] decompressOrRaw(
            byte[] body,
            int expectedSize) throws IOException {

        byte[] output = new byte[expectedSize + 1];
        Inflater inflater = new Inflater(true);
        int offset = 0;

        try {
            inflater.setInput(body);

            while (!inflater.finished() &&
                    offset < output.length) {

                int count;

                try {
                    count = inflater.inflate(
                            output,
                            offset,
                            output.length - offset);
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

            if (!inflater.finished()) {
                throw new IOException(
                        "RSC7 decompressed data exceeds expected size.");
            }

            if (offset != expectedSize) {
                throw new IOException(
                        "RSC7 size mismatch. Expected "
                        + expectedSize + ", got " + offset);
            }

            return Arrays.copyOf(output, expectedSize);

        } finally {
            inflater.end();
        }
    }
}
