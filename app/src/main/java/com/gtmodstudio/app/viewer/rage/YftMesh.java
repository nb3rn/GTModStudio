package com.gtmodstudio.app.viewer.rage;

public final class YftMesh {

    public final float[] vertices;
    public final int[] indices;
    public final int stride;

    // Four raw bone indices and four raw weights per vertex.
    // Null when this mesh does not use the validated skin format.
    public final byte[] boneIndices;
    public final byte[] boneWeights;

    public YftMesh(
            float[] vertices,
            int[] indices,
            int stride) {

        this(vertices, indices, stride, null, null);
    }

    public YftMesh(
            float[] vertices,
            int[] indices,
            int stride,
            byte[] boneIndices,
            byte[] boneWeights) {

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

        if ((boneIndices == null) != (boneWeights == null)) {
            throw new IllegalArgumentException(
                    "Incomplete YFT skinning data.");
        }

        if (boneIndices != null &&
                (boneIndices.length != vertexCount * 4 ||
                 boneWeights.length != vertexCount * 4)) {
            throw new IllegalArgumentException(
                    "Invalid YFT skinning attribute count.");
        }

        for (int index : indices) {
            if (index < 0 || index >= vertexCount) {
                throw new IllegalArgumentException(
                        "YFT mesh index out of range.");
            }
        }

        this.vertices = vertices;
        this.indices = indices;
        this.stride = stride;
        this.boneIndices = boneIndices;
        this.boneWeights = boneWeights;
    }

    public int getVertexCount() {
        return vertices.length / 3;
    }

    public int getTriangleCount() {
        return indices.length / 3;
    }

    public boolean hasSkinning() {
        return boneIndices != null && boneWeights != null;
    }
}
