package com.gtmodstudio.app.viewer;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class ObjModel {

    public final float[] vertices;
    public final float[] normals;
    public final int vertexCount;

    private ObjModel(float[] vertices, float[] normals) {
        this.vertices = vertices;
        this.normals = normals;
        this.vertexCount = vertices.length / 3;
    }

    public static ObjModel load(InputStream input) throws IOException {
        List<float[]> positions = new ArrayList<>();
        List<float[]> triangles = new ArrayList<>();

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
                    String index = parts[i].split("/")[0];
                    int value = Integer.parseInt(index);

                    face[i - 1] = value > 0
                        ? value - 1
                        : positions.size() + value;
                }

                for (int i = 1; i < face.length - 1; i++) {
                    triangles.add(positions.get(face[0]));
                    triangles.add(positions.get(face[i]));
                    triangles.add(positions.get(face[i + 1]));
                }
            }
        }

        reader.close();

        if (triangles.isEmpty()) {
            throw new IOException("OBJ contains no valid faces.");
        }

        float[] output = new float[triangles.size() * 3];

        int offset = 0;

        for (float[] point : triangles) {
            output[offset++] = point[0];
            output[offset++] = point[1];
            output[offset++] = point[2];
        }

        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;

        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;

        for (int i = 0; i < output.length; i += 3) {
            minX = Math.min(minX, output[i]);
            minY = Math.min(minY, output[i + 1]);
            minZ = Math.min(minZ, output[i + 2]);

            maxX = Math.max(maxX, output[i]);
            maxY = Math.max(maxY, output[i + 1]);
            maxZ = Math.max(maxZ, output[i + 2]);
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

        for (int i = 0; i < output.length; i += 3) {
            output[i] = (output[i] - centerX) * scale;
            output[i + 1] = (output[i + 1] - centerY) * scale;
            output[i + 2] = (output[i + 2] - centerZ) * scale;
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

        return new ObjModel(output, generatedNormals);
    }
}
