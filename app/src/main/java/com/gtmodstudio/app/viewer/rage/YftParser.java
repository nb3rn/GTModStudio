package com.gtmodstudio.app.viewer.rage;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class YftParser {

    private static final long SYSTEM_BASE = 0x50000000L;

    private static final int SIG_TABLE = 0x40610A98;
    private static final int SIG_MESH = 0x40618798;
    private static final int SIG_VBUF = 0x4061D3F8;
    private static final int SIG_IBUF = 0x4061D158;

    private static final int MAX_TABLE_MESHES = 256;
    private static final int MAX_TOTAL_MESHES = 512;

    private static final long MAX_TOTAL_VERTICES = 2_000_000L;
    private static final long MAX_TOTAL_INDICES = 4_000_000L;

    private YftParser() {
    }

    public static YftModel parseModel(Rsc7Resource resource)
            throws IOException {

        requireResource(resource);

        if (isFrag(resource.systemData)) {
            YftSkeleton skeleton =
                    YftSkeletonParser.parse(resource);

            List<YftMesh> meshes = parseLegacy(
                    resource, skeleton.getBoneCount());

            return new YftModel(meshes, skeleton);
        }

        List<YftMesh> meshes = parseStaticTables(
                resource.systemData);

        return new YftModel(
                meshes,
                new YftSkeleton(new ArrayList<>()));
    }

    public static List<YftMesh> parse(Rsc7Resource resource)
            throws IOException {

        requireResource(resource);

        if (isFrag(resource.systemData)) {
            YftSkeleton skeleton =
                    YftSkeletonParser.parse(resource);

            return parseLegacy(
                    resource, skeleton.getBoneCount());
        }

        return parseStaticTables(resource.systemData);
    }

    private static void requireResource(Rsc7Resource resource)
            throws IOException {

        if (resource == null ||
                resource.systemData == null ||
                resource.systemData.length < 4) {
            throw new IOException("Missing YFT resource data.");
        }
    }

    private static boolean isFrag(byte[] data) {
        return data.length >= 4 &&
                data[0] == 'F' &&
                data[1] == 'R' &&
                data[2] == 'A' &&
                data[3] == 'G';
    }

    /*
     * Existing FRAG mesh parser.
     * Keep the original mesh and skinning interpretation.
     */
    private static List<YftMesh> parseLegacy(
            Rsc7Resource resource, int boneCount)
            throws IOException {

        byte[] data = resource.systemData;

        if (!isFrag(data)) {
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
                        int weight =
                                data[offset + 12 + j] & 255;

                        int bone =
                                data[offset + 16 + j] & 255;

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

    /*
     * Alternative static mesh table parser.
     *
     * It discovers table signatures instead of relying on
     * a particular filename or fixed resource address.
     */
    private static List<YftMesh> parseStaticTables(byte[] data)
            throws IOException {

        ByteBuffer buffer = ByteBuffer.wrap(data)
                .order(ByteOrder.LITTLE_ENDIAN);

        List<StaticMeshInfo> allMeshes = new ArrayList<>();
        Set<Long> seenDescriptors = new HashSet<>();

        long totalVertices = 0;
        long totalIndices = 0;

        for (int position = 0;
                position <= data.length - 0x28;
                position++) {

            if (buffer.getInt(position) != SIG_TABLE) {
                continue;
            }

            List<StaticMeshInfo> candidate =
                    readStaticTable(data, buffer, position);

            if (candidate == null) {
                continue;
            }

            for (StaticMeshInfo mesh : candidate) {
                if (!seenDescriptors.add(mesh.descriptorAddress)) {
                    continue;
                }

                totalVertices += mesh.vertexCount;
                totalIndices += mesh.indexCount;

                if (allMeshes.size() >= MAX_TOTAL_MESHES ||
                        totalVertices > MAX_TOTAL_VERTICES ||
                        totalIndices > MAX_TOTAL_INDICES) {
                    throw new IOException(
                            "Static YFT exceeds safe mesh limits.");
                }

                allMeshes.add(mesh);
            }
        }

        if (allMeshes.isEmpty()) {
            throw new IOException(
                    "No valid static YFT mesh tables found.");
        }

        List<YftMesh> result =
                new ArrayList<>(allMeshes.size());

        for (StaticMeshInfo mesh : allMeshes) {
            float[] vertices =
                    new float[mesh.vertexCount * 3];

            int[] indices =
                    new int[mesh.indexCount];

            for (int i = 0; i < mesh.vertexCount; i++) {
                int offset = mesh.vertexData + i * mesh.stride;
                int target = i * 3;

                vertices[target] = buffer.getFloat(offset);
                vertices[target + 1] =
                        buffer.getFloat(offset + 4);
                vertices[target + 2] =
                        buffer.getFloat(offset + 8);
            }

            for (int i = 0; i < mesh.indexCount; i++) {
                indices[i] = buffer.getShort(
                        mesh.indexData + i * 2) & 0xFFFF;
            }

            result.add(new YftMesh(
                    vertices,
                    indices,
                    mesh.stride));
        }

        return result;
    }

    /*
     * A table is accepted only if every descriptor and
     * its vertex/index data pass validation.
     */
    private static List<StaticMeshInfo> readStaticTable(
            byte[] data,
            ByteBuffer buffer,
            int tableStruct) {

        if (!hasRange(data, tableStruct, 0x28)) {
            return null;
        }

        int flags = buffer.getInt(tableStruct + 4);

        long tableAddress =
                buffer.getLong(tableStruct + 8);

        int count =
                buffer.getShort(tableStruct + 0x10) & 0xFFFF;

        int capacity =
                buffer.getShort(tableStruct + 0x12) & 0xFFFF;

        if (flags != 1 ||
                count < 1 ||
                count > MAX_TABLE_MESHES ||
                capacity < count ||
                capacity > MAX_TABLE_MESHES) {
            return null;
        }

        int table = resolveRange(
                tableAddress, (long) count * 8L, data.length);

        if (table < 0) {
            return null;
        }

        List<StaticMeshInfo> meshes =
                new ArrayList<>(count);

        Set<Long> localDescriptors = new HashSet<>();

        long tableVertices = 0;
        long tableIndices = 0;

        for (int i = 0; i < count; i++) {
            long descriptorAddress =
                    buffer.getLong(table + i * 8);

            if (!localDescriptors.add(descriptorAddress)) {
                return null;
            }

            int descriptor = resolveRange(
                    descriptorAddress, 0x80, data.length);

            if (descriptor < 0 ||
                    buffer.getInt(descriptor) != SIG_MESH ||
                    buffer.getInt(descriptor + 4) != 1) {
                return null;
            }

            long vertexBufferAddress =
                    buffer.getLong(descriptor + 0x18);

            long indexBufferAddress =
                    buffer.getLong(descriptor + 0x38);

            int vertexBuffer = resolveRange(
                    vertexBufferAddress, 0x38, data.length);

            int indexBuffer = resolveRange(
                    indexBufferAddress, 0x18, data.length);

            if (vertexBuffer < 0 || indexBuffer < 0 ||
                    buffer.getInt(vertexBuffer) != SIG_VBUF ||
                    buffer.getInt(indexBuffer) != SIG_IBUF ||
                    buffer.getInt(vertexBuffer + 4) != 1 ||
                    buffer.getInt(indexBuffer + 4) != 1) {
                return null;
            }

            int stride = buffer.getInt(vertexBuffer + 8);

            long vertexAddress =
                    buffer.getLong(vertexBuffer + 0x10);

            long vertexCountLong =
                    buffer.getInt(vertexBuffer + 0x18)
                            & 0xFFFFFFFFL;

            long indexAddress =
                    buffer.getLong(indexBuffer + 0x10);

            long indexCountLong =
                    buffer.getInt(indexBuffer + 8)
                            & 0xFFFFFFFFL;

            if ((stride != 44 && stride != 52 &&
                    stride != 60 && stride != 68) ||
                    vertexCountLong < 1 ||
                    vertexCountLong > 1_000_000L ||
                    indexCountLong < 3 ||
                    indexCountLong > 3_000_000L ||
                    indexCountLong % 3 != 0 ||
                    (buffer.getInt(descriptor + 0x70)
                            & 0xFFFF) != stride ||
                    (buffer.getInt(descriptor + 0x58)
                            & 0xFFFFFFFFL) != indexCountLong ||
                    buffer.getLong(descriptor + 0x78)
                            != vertexAddress) {
                return null;
            }

            long vertexBytes =
                    vertexCountLong * (long) stride;

            long indexBytes =
                    indexCountLong * 2L;

            int vertexData = resolveRange(
                    vertexAddress, vertexBytes, data.length);

            int indexData = resolveRange(
                    indexAddress, indexBytes, data.length);

            if (vertexData < 0 || indexData < 0) {
                return null;
            }

            int vertexCount = (int) vertexCountLong;
            int indexCount = (int) indexCountLong;

            tableVertices += vertexCountLong;
            tableIndices += indexCountLong;

            if (tableVertices > MAX_TOTAL_VERTICES ||
                    tableIndices > MAX_TOTAL_INDICES) {
                return null;
            }

            for (int v = 0; v < vertexCount; v++) {
                int offset = vertexData + v * stride;

                float x = buffer.getFloat(offset);
                float y = buffer.getFloat(offset + 4);
                float z = buffer.getFloat(offset + 8);

                if (!Float.isFinite(x) ||
                        !Float.isFinite(y) ||
                        !Float.isFinite(z)) {
                    return null;
                }
            }

            for (int j = 0; j < indexCount; j++) {
                int value = buffer.getShort(
                        indexData + j * 2) & 0xFFFF;

                if (value >= vertexCount) {
                    return null;
                }
            }

            meshes.add(new StaticMeshInfo(
                    descriptorAddress,
                    vertexData,
                    indexData,
                    stride,
                    vertexCount,
                    indexCount));
        }

        return meshes;
    }

    private static int resolveRange(
            long address, long size, int dataLength) {

        if (address < SYSTEM_BASE || size < 0) {
            return -1;
        }

        long offset = address - SYSTEM_BASE;

        if (offset < 0 ||
                offset > dataLength ||
                size > dataLength - offset ||
                offset > Integer.MAX_VALUE) {
            return -1;
        }

        return (int) offset;
    }

    private static final class StaticMeshInfo {
        final long descriptorAddress;
        final int vertexData;
        final int indexData;
        final int stride;
        final int vertexCount;
        final int indexCount;

        StaticMeshInfo(
                long descriptorAddress,
                int vertexData,
                int indexData,
                int stride,
                int vertexCount,
                int indexCount) {

            this.descriptorAddress = descriptorAddress;
            this.vertexData = vertexData;
            this.indexData = indexData;
            this.stride = stride;
            this.vertexCount = vertexCount;
            this.indexCount = indexCount;
        }
    }

    private static long pointer(byte[] data, int offset) {
        if (!hasRange(data, offset, 8)) {
            return 0;
        }

        return ByteBuffer.wrap(data)
                .order(ByteOrder.LITTLE_ENDIAN)
                .getLong(offset);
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
