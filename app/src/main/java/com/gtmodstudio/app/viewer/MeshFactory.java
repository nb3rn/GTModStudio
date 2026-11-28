package com.gtmodstudio.app.viewer;

import java.util.ArrayList;

public final class MeshFactory {

    public static final class Mesh {
        public final float[] vertices;
        public final int[] indices;

        Mesh(float[] vertices, int[] indices) {
            this.vertices = vertices;
            this.indices = indices;
        }
    }

    private MeshFactory() {}

    private static class Builder {
        ArrayList<Float> v = new ArrayList<>();
        ArrayList<Integer> f = new ArrayList<>();

        int vertex(float x, float y, float z) {
            int id = v.size() / 3;
            v.add(x);
            v.add(y);
            v.add(z);
            return id;
        }

        void tri(int a, int b, int c) {
            f.add(a);
            f.add(b);
            f.add(c);
        }

        Mesh build() {
            float[] vertices = new float[v.size()];
            int[] indices = new int[f.size()];

            for (int i = 0; i < v.size(); i++)
                vertices[i] = v.get(i);

            for (int i = 0; i < f.size(); i++)
                indices[i] = f.get(i);

            return new Mesh(vertices, indices);
        }
    }

    public static Mesh create(String type) {
        if (type == null) return cube();

        switch (type.toUpperCase()) {
            case "CYLINDER": return cylinder(32);
            case "SPHERE": return sphere(24, 16);
            case "CONE": return cone(32);
            case "TUBE": return tube(32);
            case "TORUS": return torus(32, 12);
            default: return cube();
        }
    }

    public static Mesh cube() {
        Builder b = new Builder();

        float[][] p = {
            {-0.5f,-0.5f,-0.5f},
            { 0.5f,-0.5f,-0.5f},
            { 0.5f, 0.5f,-0.5f},
            {-0.5f, 0.5f,-0.5f},
            {-0.5f,-0.5f, 0.5f},
            { 0.5f,-0.5f, 0.5f},
            { 0.5f, 0.5f, 0.5f},
            {-0.5f, 0.5f, 0.5f}
        };

        for (float[] q : p)
            b.vertex(q[0], q[1], q[2]);

        int[][] faces = {
            {0,2,1},{0,3,2},
            {4,5,6},{4,6,7},
            {0,1,5},{0,5,4},
            {3,7,6},{3,6,2},
            {0,4,7},{0,7,3},
            {1,2,6},{1,6,5}
        };

        for (int[] f : faces)
            b.tri(f[0], f[1], f[2]);

        return b.build();
    }

    public static Mesh cylinder(int segments) {
        Builder b = new Builder();
        segments = Math.max(8, segments);

        int[] bottom = new int[segments];
        int[] top = new int[segments];

        for (int i = 0; i < segments; i++) {
            double a = 2.0 * Math.PI * i / segments;
            float x = (float)Math.cos(a) * 0.5f;
            float z = (float)Math.sin(a) * 0.5f;

            bottom[i] = b.vertex(x, -0.5f, z);
            top[i] = b.vertex(x, 0.5f, z);
        }

        int cb = b.vertex(0, -0.5f, 0);
        int ct = b.vertex(0, 0.5f, 0);

        for (int i = 0; i < segments; i++) {
            int n = (i + 1) % segments;

            b.tri(bottom[i], bottom[n], top[n]);
            b.tri(bottom[i], top[n], top[i]);

            b.tri(cb, bottom[n], bottom[i]);
            b.tri(ct, top[i], top[n]);
        }

        return b.build();
    }

    public static Mesh cone(int segments) {
        Builder b = new Builder();
        segments = Math.max(8, segments);

        int[] ring = new int[segments];

        for (int i = 0; i < segments; i++) {
            double a = 2.0 * Math.PI * i / segments;
            ring[i] = b.vertex(
                (float)Math.cos(a) * 0.5f,
                -0.5f,
                (float)Math.sin(a) * 0.5f
            );
        }

        int tip = b.vertex(0, 0.5f, 0);
        int center = b.vertex(0, -0.5f, 0);

        for (int i = 0; i < segments; i++) {
            int n = (i + 1) % segments;
            b.tri(ring[i], ring[n], tip);
            b.tri(center, ring[n], ring[i]);
        }

        return b.build();
    }

    public static Mesh sphere(int segments, int rings) {
        Builder b = new Builder();
        segments = Math.max(8, segments);
        rings = Math.max(4, rings);

        int[][] grid = new int[rings + 1][segments];

        for (int r = 0; r <= rings; r++) {
            double phi = Math.PI * r / rings;

            for (int s = 0; s < segments; s++) {
                double theta = 2.0 * Math.PI * s / segments;

                float x = (float)(
                    0.5 * Math.sin(phi) * Math.cos(theta)
                );
                float y = (float)(0.5 * Math.cos(phi));
                float z = (float)(
                    0.5 * Math.sin(phi) * Math.sin(theta)
                );

                grid[r][s] = b.vertex(x, y, z);
            }
        }

        for (int r = 0; r < rings; r++) {
            for (int s = 0; s < segments; s++) {
                int n = (s + 1) % segments;

                int a = grid[r][s];
                int c = grid[r + 1][s];
                int d = grid[r + 1][n];
                int e = grid[r][n];

                if (r > 0) b.tri(a, c, e);
                if (r < rings - 1) b.tri(e, c, d);
            }
        }

        return b.build();
    }

    public static Mesh tube(int segments) {
        Builder b = new Builder();
        segments = Math.max(8, segments);

        int[][] rings = new int[4][segments];

        for (int i = 0; i < segments; i++) {
            double a = 2.0 * Math.PI * i / segments;
            float x = (float)Math.cos(a);
            float z = (float)Math.sin(a);

            rings[0][i] = b.vertex(x * 0.5f, -0.5f, z * 0.5f);
            rings[1][i] = b.vertex(x * 0.5f,  0.5f, z * 0.5f);
            rings[2][i] = b.vertex(x * 0.3f, -0.5f, z * 0.3f);
            rings[3][i] = b.vertex(x * 0.3f,  0.5f, z * 0.3f);
        }

        for (int i = 0; i < segments; i++) {
            int n = (i + 1) % segments;

            b.tri(rings[0][i], rings[0][n], rings[1][n]);
            b.tri(rings[0][i], rings[1][n], rings[1][i]);

            b.tri(rings[2][n], rings[2][i], rings[3][i]);
            b.tri(rings[2][n], rings[3][i], rings[3][n]);

            b.tri(rings[1][i], rings[1][n], rings[3][n]);
            b.tri(rings[1][i], rings[3][n], rings[3][i]);

            b.tri(rings[0][n], rings[0][i], rings[2][i]);
            b.tri(rings[0][n], rings[2][i], rings[2][n]);
        }

        return b.build();
    }

    public static Mesh torus(int segments, int sides) {
        Builder b = new Builder();
        segments = Math.max(8, segments);
        sides = Math.max(6, sides);

        int[][] grid = new int[segments][sides];

        float major = 0.36f;
        float minor = 0.14f;

        for (int i = 0; i < segments; i++) {
            double u = 2.0 * Math.PI * i / segments;

            for (int j = 0; j < sides; j++) {
                double v = 2.0 * Math.PI * j / sides;

                float ring = major + minor * (float)Math.cos(v);

                float x = ring * (float)Math.cos(u);
                float y = minor * (float)Math.sin(v);
                float z = ring * (float)Math.sin(u);

                grid[i][j] = b.vertex(x, y, z);
            }
        }

        for (int i = 0; i < segments; i++) {
            int ni = (i + 1) % segments;

            for (int j = 0; j < sides; j++) {
                int nj = (j + 1) % sides;

                int a = grid[i][j];
                int c = grid[ni][j];
                int d = grid[ni][nj];
                int e = grid[i][nj];

                b.tri(a, c, e);
                b.tri(e, c, d);
            }
        }

        return b.build();
    }
}
