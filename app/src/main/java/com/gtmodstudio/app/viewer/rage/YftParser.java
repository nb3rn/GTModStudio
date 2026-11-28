package com.gtmodstudio.app.viewer.rage;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

public final class YftParser {

    private static final long SYSTEM_BASE = 0x50000000L;

    private YftParser() {
    }

    public static YftModel parseModel(Rsc7Resource resource)
            throws IOException {

        YftSkeleton skeleton = YftSkeletonParser.parse(resource);
        List<YftMesh> meshes = parse(
                resource, skeleton.getBoneCount());

        return new YftModel(meshes, skeleton);
    }

    public static List<YftMesh> parse(Rsc7Resource resource)
            throws IOException {
        YftSkeleton skeleton = YftSkeletonParser.parse(resource);
        return parse(resource, skeleton.getBoneCount());
    }

    private static List<YftMesh> parse(
            Rsc7Resource resource, int boneCount)
            throws IOException {

        if (resource == null ||
                resource.systemData == null) {
            throw new IOException("Missing YFT resource data.");
        }

        byte[] data = resource.systemData;

        if (data.length < 4 ||
                data[0] != 'F' ||
                data[1] != 'R' ||
                data[2] != 'A' ||
                data[3] != 'G') {
            throw new IOException("Invalid YFT FRAG resource.");
        }

        List<YftMesh> meshes = new ArrayList<>();

        int position = 0;

        while (position < data.length) {
            int mesh = findMagic(data, "MESH", position);

            if (mesh < 0) {
                break;
            }

            position = mesh + 4;

            if (!hasRange(data, mesh, 64)) {
                continue;
            }

            int vertexBuffer = resolve(
                    pointer(data, mesh + 24), data.length);

            int indexBuffer = resolve(
                    pointer(data, mesh + 56), data.length);

            if (!hasMagic(data, vertexBuffer, "VBUF") ||
                    !hasMagic(data, indexBuffer, "IBUF")) {
                continue;
            }

            int stride = int32(data, vertexBuffer + 8);

            int vertexData = resolve(
                    pointer(data, vertexBuffer + 16),
                    data.length);

            long vertexCount = uint32(
                    data, vertexBuffer + 24);

            long indexCount = uint32(
                    data, indexBuffer + 8);

            int indexData = resolve(
                    pointer(data, indexBuffer + 16),
                    data.length);

            if (stride < 12 || stride > 256 ||
                    vertexData < 0 || indexData < 0 ||
                    vertexCount == 0 || indexCount == 0 ||
                    indexCount % 3 != 0 ||
                    vertexCount > Integer.MAX_VALUE / 4 ||
                    indexCount > Integer.MAX_VALUE) {
                continue;
            }

            long vertexBytes = vertexCount * stride;
            long indexBytes = indexCount * 2L;

            if (vertexBytes > Integer.MAX_VALUE ||
                    indexBytes > Integer.MAX_VALUE ||
                    !hasRange(data, vertexData, (int) vertexBytes) ||
                    !hasRange(data, indexData, (int) indexBytes)) {
                continue;
            }

            float[] vertices =
                    new float[(int) vertexCount * 3];

            byte[] boneIndices = stride >= 20
                    ? new byte[(int) vertexCount * 4] : null;
            byte[] boneWeights = stride >= 20
                    ? new byte[(int) vertexCount * 4] : null;
            boolean skinValid = stride >= 20;

            ByteBuffer buffer = ByteBuffer.wrap(data)
                    .order(ByteOrder.LITTLE_ENDIAN);

            boolean valid = true;

            for (int i = 0; i < (int) vertexCount; i++) {
                int offset = vertexData + i * stride;

                float x = buffer.getFloat(offset);
                float y = buffer.getFloat(offset + 4);
                float z = buffer.getFloat(offset + 8);

                if (!Float.isFinite(x) ||
                        !Float.isFinite(y) ||
                        !Float.isFinite(z)) {
                    valid = false;
                    break;
                }

                vertices[i * 3] = x;
                vertices[i * 3 + 1] = y;
                vertices[i * 3 + 2] = z;

                if (skinValid) {
                    int weightSum = 0;
                    int active = 0;

                    for (int j = 0; j < 4; j++) {
                        int weight = data[offset + 12 + j] & 255;
                        int bone = data[offset + 16 + j] & 255;
                        int attribute = i * 4 + j;

                        boneWeights[attribute] =
                                data[offset + 12 + j];
                        boneIndices[attribute] =
                                data[offset + 16 + j];

                        weightSum += weight;

                        if (weight > 0) {
                            active++;
                            if (bone >= boneCount) {
                                skinValid = false;
                            }
                        }
                    }

                    if (weightSum != 255 || active == 0) {
                        skinValid = false;
                    }
                }
            }

            if (!valid) {
                continue;
            }

            int[] indices = new int[(int) indexCount];

            for (int i = 0; i < (int) indexCount; i++) {
                int value = buffer.getShort(indexData + i * 2)
                        & 0xFFFF;

                if (value >= vertexCount) {
                    valid = false;
                    break;
                }

                indices[i] = value;
            }

            if (!valid) {
                continue;
            }

            meshes.add(new YftMesh(
                    vertices,
                    indices,
                    stride,
                    skinValid ? boneIndices : null,
                    skinValid ? boneWeights : null));
        }

        if (meshes.isEmpty()) {
            throw new IOException("No valid YFT meshes found.");
        }

        return meshes;
    }

    private static long pointer(byte[] data, int offset) {
        if (!hasRange(data, offset, 8)) {
            return 0;
        }

        ByteBuffer buffer = ByteBuffer.wrap(data)
                .order(ByteOrder.LITTLE_ENDIAN);

        return buffer.getLong(offset);
    }

    private static int resolve(long address, int length) {
        if (address < SYSTEM_BASE) {
            return -1;
        }

        long offset = address - SYSTEM_BASE;

        if (offset < 0 || offset >= length) {
            return -1;
        }

        return (int) offset;
    }

    private static int int32(byte[] data, int offset) {
        return ByteBuffer.wrap(data)
                .order(ByteOrder.LITTLE_ENDIAN)
                .getInt(offset);
    }

    private static long uint32(byte[] data, int offset) {
        return int32(data, offset) & 0xFFFFFFFFL;
    }

    private static boolean hasMagic(
            byte[] data, int offset, String magic) {

        if (offset < 0 || !hasRange(data, offset, 4)) {
            return false;
        }

        for (int i = 0; i < 4; i++) {
            if (data[offset + i] != (byte) magic.charAt(i)) {
                return false;
            }
        }

        return true;
    }

    private static int findMagic(
            byte[] data, String magic, int start) {

        for (int i = Math.max(0, start);
                i <= data.length - 4; i++) {

            if (hasMagic(data, i, magic)) {
                return i;
            }
        }

        return -1;
    }

    private static boolean hasRange(
            byte[] data, int offset, int length) {

        return offset >= 0 &&
                length >= 0 &&
                offset <= data.length - length;
    }
}
