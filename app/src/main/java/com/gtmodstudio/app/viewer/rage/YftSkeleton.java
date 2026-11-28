package com.gtmodstudio.app.viewer.rage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class YftSkeleton {

    public final List<YftBone> bones;

    public YftSkeleton(List<YftBone> bones) {
        if (bones == null || bones.isEmpty()) {
            throw new IllegalArgumentException(
                    "Skeleton has no bones.");
        }

        List<YftBone> copy = new ArrayList<>(bones.size());

        for (int i = 0; i < bones.size(); i++) {
            YftBone bone = bones.get(i);

            if (bone == null || bone.index != i) {
                throw new IllegalArgumentException(
                        "Invalid bone index at " + i);
            }

            if (bone.hasParent() &&
                    (bone.parentIndex >= bones.size() ||
                     bone.parentIndex == bone.index)) {
                throw new IllegalArgumentException(
                        "Invalid parent for bone " + bone.name);
            }

            copy.add(bone);
        }

        validateHierarchy(copy);

        this.bones = Collections.unmodifiableList(copy);
    }

    private static void validateHierarchy(List<YftBone> bones) {
        byte[] state = new byte[bones.size()];
        int[] path = new int[bones.size()];

        for (int start = 0; start < bones.size(); start++) {
            int current = start;
            int length = 0;

            while (current >= 0 && state[current] == 0) {
                state[current] = 1;
                path[length++] = current;
                current = bones.get(current).parentIndex;
            }

            if (current >= 0 && state[current] == 1) {
                throw new IllegalArgumentException(
                        "Skeleton hierarchy contains a cycle at bone "
                        + current);
            }

            for (int i = 0; i < length; i++) {
                state[path[i]] = 2;
            }
        }
    }

    public int getBoneCount() {
        return bones.size();
    }

    public YftBone getBone(int index) {
        if (index < 0 || index >= bones.size()) {
            return null;
        }

        return bones.get(index);
    }

    public YftBone findBone(String name) {
        if (name == null) {
            return null;
        }

        for (YftBone bone : bones) {
            if (bone.name.equalsIgnoreCase(name)) {
                return bone;
            }
        }

        return null;
    }

    public List<YftBone> getChildren(int parentIndex) {
        List<YftBone> result = new ArrayList<>();

        for (YftBone bone : bones) {
            if (bone.parentIndex == parentIndex) {
                result.add(bone);
            }
        }

        return Collections.unmodifiableList(result);
    }

    public int getRootCount() {
        int count = 0;

        for (YftBone bone : bones) {
            if (!bone.hasParent()) {
                count++;
            }
        }

        return count;
    }
}
