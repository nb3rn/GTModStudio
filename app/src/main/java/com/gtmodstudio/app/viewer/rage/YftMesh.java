package com.gtmodstudio.app.viewer.rage;

public final class YftMesh {

    public final float[] vertices;
    public final int[] indices;
    public final int stride;

    public YftMesh(
            float[] vertices,
            int[] indices,
            int stride) {

        if (vertices == null ||
                vertices.length == 0 ||
                vertices.length % 3 != 0 ||
                indices == null ||
                indices.length == 0 ||
                indices.length % 3 != 0 ||
                stride < 12) {
            throw new IllegalArgumentException(
                    "Invalid YFT mesh data.");
        }

        int vertexCount = vertices.length / 3;

        for (int index : indices) {
            if (index < 0 || index >= vertexCount) {
                throw new IllegalArgumentException(
                        "YFT mesh index out of range.");
            }
        }

        this.vertices = vertices;
        this.indices = indices;
        this.stride = stride;
    }

    public int getVertexCount() {
        return vertices.length / 3;
    }

    public int getTriangleCount() {
        return indices.length / 3;
    }
}
