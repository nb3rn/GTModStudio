package com.gtmodstudio.app.viewer.rage;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class YftSkeletonParser {

    private static final long SYSTEM_BASE = 0x50000000L;

    private static final int RECORD_SIZE = 16;
    private static final int METADATA_SIZE = 80;
    private static final int MATRIX_SIZE = 64;
    private static final int MAX_BONES = 4096;
    private static final int MAX_NAME_LENGTH = 128;

    private YftSkeletonParser() {
    }

    public static YftSkeleton parse(Rsc7Resource resource)
            throws IOException {

        if (resource == null || resource.systemData == null) {
            throw new IOException("Missing YFT System data.");
        }

        byte[] data = resource.systemData;
        ByteBuffer b = ByteBuffer.wrap(data)
                .order(ByteOrder.LITTLE_ENDIAN);

        YftSkeleton result = null;
        int validCandidates = 0;

        for (int i = 0; i <= data.length - 4; i++) {
            if (b.getInt(i) != 0x4C454B53) {
                continue;
            }

            try {
                YftSkeleton candidate = parseAt(b, i);

                result = candidate;
                validCandidates++;

                if (validCandidates > 1) {
                    throw new IOException(
                            "Multiple valid SKEL sections found.");
                }

            } catch (IOException e) {
                // Ignore invalid SKEL candidates.
            } catch (IllegalArgumentException e) {
                // Ignore candidates with invalid hierarchy.
            }
        }

        if (result == null) {
            throw new IOException(
                    "No valid YFT skeleton found.");
        }

        return result;
    }

    private static YftSkeleton parseAt(
            ByteBuffer b,
            int skel) throws IOException {

        requireRange(b, skel, 0x40);

        int packedCount = b.getInt(skel + 0x18);
        int count = (packedCount >>> 16) & 0xFFFF;

        if (count <= 0 || count > MAX_BONES) {
            throw new IOException("Invalid bone count.");
        }

        long skeletonData = b.getLong(skel + 0x10);
        long metadataAddress = b.getLong(skel + 0x20);
        long matrixAAddress = b.getLong(skel + 0x28);
        long matrixBAddress = b.getLong(skel + 0x30);

        int skeletonOffset = resolve(
                b, skeletonData, 8);

        long recordsAddress = b.getLong(skeletonOffset);

        // The records pointer may start at a non-zero bone index.
        int recordsPointerOffset = resolve(
                b, recordsAddress, RECORD_SIZE);

        long firstStoredIndex = Integer.toUnsignedLong(
                b.getInt(recordsPointerOffset + 4));

        if (firstStoredIndex >= count) {
            throw new IOException("Invalid first bone record index.");
        }

        long recordsOffsetLong = recordsPointerOffset
                - firstStoredIndex * RECORD_SIZE;

        if (recordsOffsetLong < 0 ||
                recordsOffsetLong > Integer.MAX_VALUE) {
            throw new IOException("Invalid bone records base.");
        }

        int recordsOffset = (int) recordsOffsetLong;
        requireRange(b, recordsOffset, count * RECORD_SIZE);

        long recordsBaseAddress = SYSTEM_BASE + recordsOffset;

        int metadataOffset = resolve(
                b, metadataAddress, (long) count * METADATA_SIZE);

        int matrixAOffset = resolve(
                b, matrixAAddress, (long) count * MATRIX_SIZE);

        int matrixBOffset = resolve(
                b, matrixBAddress, (long) count * MATRIX_SIZE);

        int[] parentIndices = new int[count];

        for (int i = 0; i < count; i++) {
            int record = recordsOffset + i * RECORD_SIZE;

            long storedIndex = Integer.toUnsignedLong(
                    b.getInt(record + 4));

            if (storedIndex != i) {
                throw new IOException(
                        "Invalid bone record index at " + i);
            }

            long parentAddress = b.getLong(record + 8);

            if (parentAddress == 0) {
                parentIndices[i] = -1;
                continue;
            }

            long relative = parentAddress - recordsBaseAddress;

            if (relative < 0 ||
                    relative % RECORD_SIZE != 0 ||
                    relative / RECORD_SIZE >= count) {
                throw new IOException(
                        "Invalid parent pointer at bone " + i);
            }

            parentIndices[i] = (int) (
                    relative / RECORD_SIZE);
        }

        List<YftBone> bones = new ArrayList<>(count);

        for (int i = 0; i < count; i++) {
            int record = recordsOffset + i * RECORD_SIZE;
            int metadata = metadataOffset + i * METADATA_SIZE;

            long hash = Integer.toUnsignedLong(
                    b.getInt(record));

            float[] rotation = readFloats(
                    b, metadata, 4);

            float[] translation = readFloats(
                    b, metadata + 0x10, 3);

            float[] scale = readFloats(
                    b, metadata + 0x20, 3);

            long nameAddress = b.getLong(metadata + 0x38);
            String name = readName(b, nameAddress);

            float[] matrixA = readFloats(
                    b,
                    matrixAOffset + i * MATRIX_SIZE,
                    16);

            float[] matrixB = readFloats(
                    b,
                    matrixBOffset + i * MATRIX_SIZE,
                    16);

            bones.add(new YftBone(
                    i,
                    hash,
                    name,
                    parentIndices[i],
                    rotation,
                    translation,
                    scale,
                    matrixA,
                    matrixB
            ));
        }

        return new YftSkeleton(bones);
    }

    private static int resolve(
            ByteBuffer b,
            long address,
            long requiredSize) throws IOException {

        if (address == 0 ||
                (address >>> 32) != 0 ||
                address < SYSTEM_BASE) {
            throw new IOException("Invalid RSC7 pointer.");
        }

        long offset = address - SYSTEM_BASE;

        if (offset < 0 ||
                requiredSize < 0 ||
                offset > b.limit() ||
                requiredSize > b.limit() - offset) {
            throw new IOException(
                    "RSC7 pointer outside System data.");
        }

        return (int) offset;
    }

    private static void requireRange(
            ByteBuffer b,
            int offset,
            int size) throws IOException {

        if (offset < 0 ||
                size < 0 ||
                offset > b.limit() - size) {
            throw new IOException(
                    "Truncated SKEL section.");
        }
    }

    private static float[] readFloats(
            ByteBuffer b,
            int offset,
            int count) throws IOException {

        requireRange(b, offset, count * 4);

        float[] values = new float[count];

        for (int i = 0; i < count; i++) {
            float value = b.getFloat(offset + i * 4);

            if (!Float.isFinite(value)) {
                throw new IOException(
                        "Non-finite skeleton float.");
            }

            values[i] = value;
        }

        return values;
    }

    private static String readName(
            ByteBuffer b,
            long address) throws IOException {

        int offset = resolve(b, address, 1);
        int end = Math.min(
                b.limit(),
                offset + MAX_NAME_LENGTH);

        int length = 0;

        while (offset + length < end &&
                b.get(offset + length) != 0) {
            length++;
        }

        if (length == 0 ||
                length >= MAX_NAME_LENGTH ||
                offset + length >= b.limit() ||
                b.get(offset + length) != 0) {
            throw new IOException(
                    "Invalid skeleton bone name.");
        }

        for (int i = 0; i < length; i++) {
            int value = b.get(offset + i) & 0xFF;

            if (value < 0x20 || value > 0x7E) {
                throw new IOException(
                        "Invalid character in bone name.");
            }
        }

        return new String(
                b.array(),
                offset,
                length,
                StandardCharsets.US_ASCII);
    }
}
