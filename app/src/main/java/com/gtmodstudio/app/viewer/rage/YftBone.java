package com.gtmodstudio.app.viewer.rage;

public final class YftBone {

    public final int index;
    public final long hash;
    public final String name;
    public final int parentIndex;

    public final float[] rotation;
    public final float[] translation;
    public final float[] scale;

    public final float[] matrixA;
    public final float[] matrixB;

    public YftBone(
            int index,
            long hash,
            String name,
            int parentIndex,
            float[] rotation,
            float[] translation,
            float[] scale,
            float[] matrixA,
            float[] matrixB) {

        if (index < 0 ||
                name == null ||
                rotation == null || rotation.length != 4 ||
                translation == null || translation.length != 3 ||
                scale == null || scale.length < 3 ||
                matrixA == null || matrixA.length != 16 ||
                matrixB == null || matrixB.length != 16) {
            throw new IllegalArgumentException(
                    "Invalid YFT bone data.");
        }

        this.index = index;
        this.hash = hash & 0xFFFFFFFFL;
        this.name = name;
        this.parentIndex = parentIndex;

        this.rotation = rotation.clone();
        this.translation = translation.clone();
        this.scale = scale.clone();

        this.matrixA = matrixA.clone();
        this.matrixB = matrixB.clone();
    }

    public boolean hasParent() {
        return parentIndex >= 0;
    }
}
