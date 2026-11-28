package com.gtmodstudio.app.viewer.rage;

import com.gtmodstudio.app.viewer.ObjModel;

import java.io.IOException;
import java.util.List;

public final class YftModelConverter {

    private YftModelConverter() {
    }

    public static ObjModel toObjModel(YftModel model)
            throws IOException {

        if (model == null || model.meshes == null ||
                model.meshes.isEmpty()) {
            throw new IOException("YFT model has no meshes.");
        }

        long totalVertices = 0;
        long totalIndices = 0;

        for (YftMesh mesh : model.meshes) {
            if (mesh == null) {
                throw new IOException("YFT contains an empty mesh.");
            }

            totalVertices += mesh.getVertexCount();
            totalIndices += mesh.indices.length;
        }

        if (totalVertices == 0 ||
                totalIndices == 0 ||
                totalVertices > Integer.MAX_VALUE / 3 ||
                totalIndices > Integer.MAX_VALUE) {
            throw new IOException("YFT model is too large.");
        }

        float[] vertices =
                new float[(int) totalVertices * 3];

        int[] indices =
                new int[(int) totalIndices];

        int vertexOffset = 0;
        int vertexPosition = 0;
        int indexPosition = 0;

        for (YftMesh mesh : model.meshes) {

            System.arraycopy(
                    mesh.vertices,
                    0,
                    vertices,
                    vertexPosition,
                    mesh.vertices.length
            );

            vertexPosition += mesh.vertices.length;

            for (int index : mesh.indices) {
                indices[indexPosition++] =
                        index + vertexOffset;
            }

            vertexOffset += mesh.getVertexCount();
        }

        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;

        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;

        for (int i = 0; i < vertices.length; i += 3) {
            float x = vertices[i];
            float y = vertices[i + 1];
            float z = vertices[i + 2];

            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            minZ = Math.min(minZ, z);

            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
            maxZ = Math.max(maxZ, z);
        }

        float centerX = (minX + maxX) * 0.5f;
        float centerY = (minY + maxY) * 0.5f;
        float centerZ = (minZ + maxZ) * 0.5f;

        float size = Math.max(
                maxX - minX,
                Math.max(maxY - minY, maxZ - minZ)
        );

        if (!Float.isFinite(size) || size <= 0f) {
            throw new IOException("Invalid YFT dimensions.");
        }

        float scale = 2f / size;

        for (int i = 0; i < vertices.length; i += 3) {
            vertices[i] = (vertices[i] - centerX) * scale;
            vertices[i + 1] = (vertices[i + 1] - centerY) * scale;
            vertices[i + 2] = (vertices[i + 2] - centerZ) * scale;
        }

        return ObjModel.fromMesh(vertices, indices, null);
    }
}
