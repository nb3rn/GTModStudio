package com.gtmodstudio.app.viewer;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class ObjModel {

    // Expanded triangle data for the existing renderer.
    public final float[] vertices;
    public final float[] normals;
    public final int vertexCount;

    // Editable source mesh data.
    public final float[] sourceVertices;
    public final int[] triangleIndices;
    public final int sourceVertexCount;

    // Transform information for future OBJ export.
    public final float centerX;
    public final float centerY;
    public final float centerZ;
    public final float scale;

    private ObjModel(
            float[] vertices,
            float[] normals,
            float[] sourceVertices,
            int[] triangleIndices,
            float centerX,
            float centerY,
            float centerZ,
            float scale) {

        this.vertices = vertices;
        this.normals = normals;
        this.vertexCount = vertices.length / 3;

        this.sourceVertices = sourceVertices;
        this.triangleIndices = triangleIndices;
        this.sourceVertexCount = sourceVertices.length / 3;

        this.centerX = centerX;
        this.centerY = centerY;
        this.centerZ = centerZ;
        this.scale = scale;
    }

    public static ObjModel fromMesh(
            float[] sourceVertices,
            int[] triangleIndices,
            ObjModel template) {

        if (sourceVertices == null || triangleIndices == null ||
                triangleIndices.length == 0 ||
                triangleIndices.length % 3 != 0) {
            throw new IllegalArgumentException("Invalid editable mesh.");
        }

        float[] expanded = new float[triangleIndices.length * 3];

        for (int i = 0; i < triangleIndices.length; i++) {
            int source = triangleIndices[i] * 3;
            int target = i * 3;

            if (source < 0 || source + 2 >= sourceVertices.length) {
                throw new IllegalArgumentException("Invalid mesh index.");
            }

            expanded[target] = sourceVertices[source];
            expanded[target + 1] = sourceVertices[source + 1];
            expanded[target + 2] = sourceVertices[source + 2];
        }

        float[] generatedNormals = new float[expanded.length];

        for (int i = 0; i < expanded.length; i += 9) {
            float ax = expanded[i + 3] - expanded[i];
            float ay = expanded[i + 4] - expanded[i + 1];
            float az = expanded[i + 5] - expanded[i + 2];

            float bx = expanded[i + 6] - expanded[i];
            float by = expanded[i + 7] - expanded[i + 1];
            float bz = expanded[i + 8] - expanded[i + 2];

            float nx = ay * bz - az * by;
            float ny = az * bx - ax * bz;
            float nz = ax * by - ay * bx;

            float length = (float)Math.sqrt(
                nx * nx + ny * ny + nz * nz
            );

            if (length > 0f) {
                nx /= length;
                ny /= length;
                nz /= length;
            }

            for (int j = 0; j < 3; j++) {
                int offset = i + j * 3;
                generatedNormals[offset] = nx;
                generatedNormals[offset + 1] = ny;
                generatedNormals[offset + 2] = nz;
            }
        }

        return new ObjModel(
            expanded,
            generatedNormals,
            sourceVertices.clone(),
            triangleIndices.clone(),
            template == null ? 0f : template.centerX,
            template == null ? 0f : template.centerY,
            template == null ? 0f : template.centerZ,
            template == null ? 1f : template.scale
        );
    }

    public static ObjModel load(InputStream input) throws IOException {

        List<float[]> positions = new ArrayList<>();
        List<Integer> indices = new ArrayList<>();

        BufferedReader reader = new BufferedReader(
            new InputStreamReader(input)
        );

        String line;

        while ((line = reader.readLine()) != null) {

            line = line.trim();

            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }

            String[] parts = line.split("\\s+");

            if (parts[0].equals("v") && parts.length >= 4) {

                positions.add(new float[] {
                    Float.parseFloat(parts[1]),
                    Float.parseFloat(parts[2]),
                    Float.parseFloat(parts[3])
                });
            }

            if (parts[0].equals("f") && parts.length >= 4) {

                int[] face = new int[parts.length - 1];

                for (int i = 1; i < parts.length; i++) {

                    String indexText = parts[i].split("/")[0];

                    int value = Integer.parseInt(indexText);

                    int index = value > 0
                        ? value - 1
                        : positions.size() + value;

                    if (index < 0 || index >= positions.size()) {
                        throw new IOException(
                            "OBJ contains an invalid vertex index."
                        );
                    }

                    face[i - 1] = index;
                }

                // Triangulate polygon faces.
                for (int i = 1; i < face.length - 1; i++) {
                    indices.add(face[0]);
                    indices.add(face[i]);
                    indices.add(face[i + 1]);
                }
            }
        }

        if (positions.isEmpty() || indices.isEmpty()) {
            throw new IOException("OBJ contains no valid mesh.");
        }

        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;

        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;

        for (float[] p : positions) {

            minX = Math.min(minX, p[0]);
            minY = Math.min(minY, p[1]);
            minZ = Math.min(minZ, p[2]);

            maxX = Math.max(maxX, p[0]);
            maxY = Math.max(maxY, p[1]);
            maxZ = Math.max(maxZ, p[2]);
        }

        float centerX = (minX + maxX) / 2f;
        float centerY = (minY + maxY) / 2f;
        float centerZ = (minZ + maxZ) / 2f;

        float size = Math.max(
            maxX - minX,
            Math.max(maxY - minY, maxZ - minZ)
        );

        if (size <= 0f) {
            throw new IOException("OBJ model has invalid dimensions.");
        }

        float scale = 2f / size;

        // Preserve unique source vertices.
        float[] sourceVertices = new float[positions.size() * 3];

        for (int i = 0; i < positions.size(); i++) {

            float[] p = positions.get(i);

            sourceVertices[i * 3] =
                (p[0] - centerX) * scale;

            sourceVertices[i * 3 + 1] =
                (p[1] - centerY) * scale;

            sourceVertices[i * 3 + 2] =
                (p[2] - centerZ) * scale;
        }

        int[] triangleIndices = new int[indices.size()];

        for (int i = 0; i < indices.size(); i++) {
            triangleIndices[i] = indices.get(i);
        }

        // Expand indexed mesh for the existing OpenGL renderer.
        float[] output = new float[indices.size() * 3];

        int offset = 0;

        for (int index : triangleIndices) {

            int p = index * 3;

            output[offset++] = sourceVertices[p];
            output[offset++] = sourceVertices[p + 1];
            output[offset++] = sourceVertices[p + 2];
        }

        float[] generatedNormals = new float[output.length];

        for (int i = 0; i < output.length; i += 9) {

            float ax = output[i + 3] - output[i];
            float ay = output[i + 4] - output[i + 1];
            float az = output[i + 5] - output[i + 2];

            float bx = output[i + 6] - output[i];
            float by = output[i + 7] - output[i + 1];
            float bz = output[i + 8] - output[i + 2];

            float nx = ay * bz - az * by;
            float ny = az * bx - ax * bz;
            float nz = ax * by - ay * bx;

            float length = (float)Math.sqrt(
                nx * nx + ny * ny + nz * nz
            );

            if (length > 0f) {
                nx /= length;
                ny /= length;
                nz /= length;
            }

            for (int j = 0; j < 3; j++) {

                int p = i + j * 3;

                generatedNormals[p] = nx;
                generatedNormals[p + 1] = ny;
                generatedNormals[p + 2] = nz;
            }
        }

        return new ObjModel(
            output,
            generatedNormals,
            sourceVertices,
            triangleIndices,
            centerX,
            centerY,
            centerZ,
            scale
        );
    }
}
