package com.gtmodstudio.app.viewer.rage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class YftModel {

    public final List<YftMesh> meshes;
    public final YftSkeleton skeleton;

    public YftModel(
            List<YftMesh> meshes,
            YftSkeleton skeleton) {

        if (meshes == null || meshes.isEmpty()) {
            throw new IllegalArgumentException(
                    "YFT model has no meshes.");
        }

        if (skeleton == null) {
            throw new IllegalArgumentException(
                    "YFT model has no skeleton.");
        }

        this.meshes = Collections.unmodifiableList(
                new ArrayList<>(meshes));

        this.skeleton = skeleton;
    }

    public int getMeshCount() {
        return meshes.size();
    }

    public int getBoneCount() {
        return skeleton.getBoneCount();
    }
}
