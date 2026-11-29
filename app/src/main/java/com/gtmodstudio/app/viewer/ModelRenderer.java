package com.gtmodstudio.app.viewer;

import com.gtmodstudio.app.viewer.rage.YftModel;
import com.gtmodstudio.app.viewer.rage.YftBone;
import com.gtmodstudio.app.viewer.rage.YftSkeleton;
import com.gtmodstudio.app.viewer.rage.YftMesh;
import com.gtmodstudio.app.viewer.rage.YftModelConverter;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class ModelRenderer implements GLSurfaceView.Renderer {

    private volatile ObjModel model;
    private volatile float[] editableVertices;
    private volatile MeshBuffers meshBuffers;

    private volatile ArrayList<YftMeshState> yftMeshStates;
    private volatile int selectedYftMesh = -1;
    private volatile YftSkeleton yftSkeleton;
    private volatile ArrayList<YftBoneState> yftBoneStates;
    private volatile int selectedYftBone = -1;
    private volatile FloatBuffer yftBoneMarkers;

    private static final class YftMeshState {
        final int index;
        final int vertexStart;
        final int vertexCount;
        final int triangleStart;
        final int triangleCount;
        final int[] triangleBones;
        final ShortBuffer wireframeEdges;
        volatile boolean visible = true;
        volatile boolean deleted = false;
        volatile float offsetX = 0f;
        volatile float offsetY = 0f;
        volatile float offsetZ = 0f;

        YftMeshState(int index, int vertexStart, int vertexCount,
                     int triangleStart, int triangleCount,
                     int[] triangleBones,
                     ShortBuffer wireframeEdges) {
            this.index = index;
            this.vertexStart = vertexStart;
            this.vertexCount = vertexCount;
            this.triangleStart = triangleStart;
            this.triangleCount = triangleCount;
            this.triangleBones = triangleBones;
            this.wireframeEdges = wireframeEdges;
        }
    }

    private static final class YftBoneState {
        final int index;
        final YftBone bone;
        volatile boolean visible = true;
        volatile boolean deleted = false;
        volatile float offsetX = 0f;
        volatile float offsetY = 0f;
        volatile float offsetZ = 0f;
        volatile boolean hasMarker = false;

        YftBoneState(int index, YftBone bone) {
            this.index = index;
            this.bone = bone;
        }
    }

    private static int getYftVertexBone(YftMesh mesh, int vertex) {
        if (mesh == null || !mesh.hasSkinning() ||
                vertex < 0 || vertex >= mesh.getVertexCount()) {
            return -1;
        }

        int base = vertex * 4;
        int found = -1;
        int active = 0;

        for (int i = 0; i < 4; i++) {
            if ((mesh.boneWeights[base + i] & 255) == 0) {
                continue;
            }

            found++;
            active = mesh.boneIndices[base + i] & 255;
            if (found > 0) return -1;
        }

        return found == 0 ? -1 : active;
    }

    private static final class MeshBuffers {
        final ObjModel model;
        final FloatBuffer vertices;
        final FloatBuffer normals;
        final FloatBuffer source;

        MeshBuffers(ObjModel model, FloatBuffer vertices,
                    FloatBuffer normals, FloatBuffer source) {
            this.model = model;
            this.vertices = vertices;
            this.normals = normals;
            this.source = source;
        }
    }

    private static final class MeshSnapshot {
        final float[] vertices;
        final int[] indices;

        MeshSnapshot(float[] vertices, int[] indices) {
            this.vertices = vertices.clone();
            this.indices = indices.clone();
        }
    }

    // One coherent set of data consumed by the OpenGL render thread.
    private static final class RenderFrameState {
        final MeshBuffers mesh;
        final ArrayList<YftMeshState> yftMeshes;
        final ArrayList<YftBoneState> yftBones;
        final FloatBuffer boneMarkers;

        RenderFrameState(
                MeshBuffers mesh,
                ArrayList<YftMeshState> yftMeshes,
                ArrayList<YftBoneState> yftBones,
                FloatBuffer boneMarkers) {
            this.mesh = mesh;
            this.yftMeshes = yftMeshes;
            this.yftBones = yftBones;
            this.boneMarkers = boneMarkers;
        }
    }

    private volatile RenderFrameState renderFrameState;

    private void publishRenderFrameState() {
        renderFrameState = new RenderFrameState(
            meshBuffers,
            yftMeshStates,
            yftBoneStates,
            yftBoneMarkers
        );
    }

    private final ArrayDeque<MeshSnapshot> undoStack =
        new ArrayDeque<>();

    private int program;
    private int positionHandle, normalHandle;
    private int mvpHandle, colorHandle, lightHandle;
    private int pointSizeHandle;
    private FloatBuffer boneCubeVertices;
    private FloatBuffer boneCubeNormals;

    private final float[] projection = new float[16];
    private final float[] view = new float[16];
    private final float[] modelMatrix = new float[16];
    private final float[] vp = new float[16];
    private final float[] mvp = new float[16];
    private final float[] meshMvp = new float[16];

    private volatile float rotationX = -15f;
    private volatile float rotationY = 25f;
    private volatile float zoom = 4f;
    private volatile float panX = 0f;
    private volatile float panY = 0f;
    private volatile float modelOffsetX = 0f;
    private volatile float modelOffsetY = 0f;
    private volatile float modelOffsetZ = 0f;
    private volatile boolean orthographicView = false;
    private volatile boolean wireframe = false;
    private volatile boolean editMode = false;
    private volatile int selectedVertex = -1;
    private volatile int selectedTriangle = -1;
    private volatile boolean showVertices = true;

    private final LinkedHashSet<Integer> selectedVertices =
        new LinkedHashSet<>();
    private final LinkedHashSet<Integer> selectedTriangles =
        new LinkedHashSet<>();

    private volatile int viewportWidth = 1;
    private volatile int viewportHeight = 1;

    private final String vertexShader =
        "uniform mat4 uMVP;" +
        "uniform float uPointSize;" +
        "attribute vec3 aPosition;" +
        "attribute vec3 aNormal;" +
        "varying vec3 vNormal;" +
        "void main() {" +
        "vNormal = aNormal;" +
        "gl_Position = uMVP * vec4(aPosition, 1.0);" +
        "gl_PointSize = uPointSize;" +
        "}";

    private final String fragmentShader =
        "precision mediump float;" +
        "varying vec3 vNormal;" +
        "uniform vec4 uColor;" +
        "uniform vec3 uLight;" +
        "void main() {" +
        "float light = max(dot(normalize(vNormal)," +
        "normalize(uLight)), 0.0);" +
        "float brightness = 0.25 + light * 0.75;" +
        "gl_FragColor = vec4(uColor.rgb * brightness, uColor.a);" +
        "}";

    public ModelRenderer() {
    }


    public static final class PreparedObjModel {
        private final ObjModel model;
        private final float[] editableVertices;
        private final MeshBuffers meshBuffers;

        private PreparedObjModel(
                ObjModel model,
                float[] editableVertices,
                MeshBuffers meshBuffers) {
            this.model = model;
            this.editableVertices = editableVertices;
            this.meshBuffers = meshBuffers;
        }
    }

    public PreparedObjModel prepareObjModel(ObjModel newModel) {
        if (newModel == null) return null;

        float[] points = newModel.sourceVertices.clone();

        MeshBuffers buffers = new MeshBuffers(
            newModel,
            createBuffer(newModel.vertices),
            createBuffer(newModel.normals),
            createBuffer(points)
        );

        return new PreparedObjModel(newModel, points, buffers);
    }

    public synchronized void installPreparedObjModel(
            PreparedObjModel prepared) {
        if (prepared == null) return;

        yftMeshStates = null;
        selectedYftMesh = -1;
        yftSkeleton = null;
        yftBoneStates = null;
        selectedYftBone = -1;
        yftBoneMarkers = null;

        model = prepared.model;
        editableVertices = prepared.editableVertices;
        meshBuffers = prepared.meshBuffers;

        rotationX = -15f;
        rotationY = 25f;
        zoom = 4f;
        panX = 0f;
        panY = 0f;
        modelOffsetX = 0f;
        modelOffsetY = 0f;
        modelOffsetZ = 0f;
        orthographicView = false;
        selectedVertex = -1;
        selectedTriangle = -1;
        selectedVertices.clear();
        selectedTriangles.clear();
        undoStack.clear();

        publishRenderFrameState();
    }

    public synchronized void setModel(ObjModel newModel) {
        setModelInternal(newModel, true);
    }

    private void setModelInternal(
            ObjModel newModel, boolean publish) {
        if (newModel == null) return;

        yftMeshStates = null;
        selectedYftMesh = -1;
        yftSkeleton = null;
        yftBoneStates = null;
        selectedYftBone = -1;
        yftBoneMarkers = null;

        float[] points = newModel.sourceVertices.clone();

        MeshBuffers buffers = new MeshBuffers(
            newModel,
            createBuffer(newModel.vertices),
            createBuffer(newModel.normals),
            createBuffer(points)
        );

        model = newModel;
        editableVertices = points;
        meshBuffers = buffers;

        rotationX = -15f;
        rotationY = 25f;
        zoom = 4f;
        panX = 0f;
        panY = 0f;
        modelOffsetX = 0f;
        modelOffsetY = 0f;
        modelOffsetZ = 0f;
        orthographicView = false;
        selectedVertex = -1;
        selectedTriangle = -1;
        selectedVertices.clear();
        selectedTriangles.clear();
        undoStack.clear();

        if (publish) {
            publishRenderFrameState();
        }
    }


    public static final class PreparedYftModel {
        private final ObjModel model;
        private final float[] editableVertices;
        private final MeshBuffers meshBuffers;
        private final ArrayList<YftMeshState> meshStates;
        private final ArrayList<YftBoneState> boneStates;
        private final YftSkeleton skeleton;
        private final FloatBuffer boneMarkers;

        private PreparedYftModel(
                ObjModel model,
                float[] editableVertices,
                MeshBuffers meshBuffers,
                ArrayList<YftMeshState> meshStates,
                ArrayList<YftBoneState> boneStates,
                YftSkeleton skeleton,
                FloatBuffer boneMarkers) {
            this.model = model;
            this.editableVertices = editableVertices;
            this.meshBuffers = meshBuffers;
            this.meshStates = meshStates;
            this.boneStates = boneStates;
            this.skeleton = skeleton;
            this.boneMarkers = boneMarkers;
        }
    }

    public PreparedYftModel prepareYftModel(YftModel yft)
            throws java.io.IOException {

        if (yft == null || yft.meshes == null ||
                yft.meshes.isEmpty()) {
            throw new java.io.IOException("YFT has no meshes.");
        }

        for (YftMesh mesh : yft.meshes) {
            if (mesh == null) {
                throw new java.io.IOException(
                    "YFT contains an empty mesh.");
            }
        }

        ObjModel combined = YftModelConverter.toObjModel(yft);
        float[] points = combined.sourceVertices.clone();

        MeshBuffers buffers = new MeshBuffers(
            combined,
            createBuffer(combined.vertices),
            createBuffer(combined.normals),
            createBuffer(points)
        );

        ArrayList<YftMeshState> states = new ArrayList<>();
        int vertexStart = 0;
        int triangleStart = 0;

        for (int i = 0; i < yft.meshes.size(); i++) {
            YftMesh mesh = yft.meshes.get(i);
            int[] triangleBones =
                new int[mesh.getTriangleCount()];

            java.util.Arrays.fill(triangleBones, -1);

            if (mesh.hasSkinning()) {
                for (int t = 0;
                        t < mesh.getTriangleCount(); t++) {
                    int indexOffset = t * 3;

                    int a = getYftVertexBone(
                        mesh, mesh.indices[indexOffset]);
                    int b = getYftVertexBone(
                        mesh, mesh.indices[indexOffset + 1]);
                    int c = getYftVertexBone(
                        mesh, mesh.indices[indexOffset + 2]);

                    if (a >= 0 && a == b && b == c) {
                        triangleBones[t] = a;
                    }
                }
            }

            states.add(new YftMeshState(
                i, vertexStart, mesh.getVertexCount(),
                triangleStart, mesh.getTriangleCount(),
                triangleBones,
                createYftWireframeEdges(mesh)
            ));

            vertexStart += mesh.getVertexCount();
            triangleStart += mesh.getTriangleCount();
        }

        ArrayList<YftBoneState> bones = new ArrayList<>();

        if (yft.skeleton != null) {
            for (int i = 0;
                    i < yft.skeleton.getBoneCount(); i++) {
                bones.add(new YftBoneState(
                    i, yft.skeleton.getBone(i)));
            }
        }

        float[] sums = new float[bones.size() * 3];
        int[] counts = new int[bones.size()];
        int sourceVertexStart = 0;

        for (YftMesh mesh : yft.meshes) {
            if (mesh.hasSkinning()) {
                for (int v = 0;
                        v < mesh.getVertexCount(); v++) {
                    int bone = getYftVertexBone(mesh, v);

                    if (bone < 0 || bone >= bones.size()) {
                        continue;
                    }

                    int sourceOffset =
                        (sourceVertexStart + v) * 3;

                    if (sourceOffset < 0 ||
                            sourceOffset + 2 >= points.length) {
                        continue;
                    }

                    int sumOffset = bone * 3;
                    sums[sumOffset] += points[sourceOffset];
                    sums[sumOffset + 1] += points[sourceOffset + 1];
                    sums[sumOffset + 2] += points[sourceOffset + 2];
                    counts[bone]++;
                }
            }

            sourceVertexStart += mesh.getVertexCount();
        }

        float[] markerPositions = new float[bones.size() * 3];

        for (int i = 0; i < bones.size(); i++) {
            if (counts[i] <= 0) continue;

            int offset = i * 3;
            float x = sums[offset] / counts[i];
            float y = sums[offset + 1] / counts[i];
            float z = sums[offset + 2] / counts[i];

            if (!Float.isFinite(x) ||
                    !Float.isFinite(y) ||
                    !Float.isFinite(z)) {
                continue;
            }

            markerPositions[offset] = x;
            markerPositions[offset + 1] = y;
            markerPositions[offset + 2] = z;
            bones.get(i).hasMarker = true;
        }

        FloatBuffer markers = bones.isEmpty()
            ? null : createBuffer(markerPositions);

        return new PreparedYftModel(
            combined, points, buffers, states, bones,
            yft.skeleton, markers
        );
    }

    public synchronized void installPreparedYftModel(
            PreparedYftModel prepared) {

        if (prepared == null) return;

        model = prepared.model;
        editableVertices = prepared.editableVertices;
        meshBuffers = prepared.meshBuffers;

        yftMeshStates = prepared.meshStates;
        selectedYftMesh = prepared.meshStates.isEmpty() ? -1 : 0;

        yftSkeleton = prepared.skeleton;
        yftBoneStates = prepared.boneStates;
        selectedYftBone = prepared.boneStates.isEmpty() ? -1 : 0;

        yftBoneMarkers = prepared.boneMarkers;

        rotationX = -15f;
        rotationY = 25f;
        zoom = 4f;
        panX = 0f;
        panY = 0f;

        modelOffsetX = 0f;
        modelOffsetY = 0f;
        modelOffsetZ = 0f;
        orthographicView = false;

        selectedVertex = -1;
        selectedTriangle = -1;
        selectedVertices.clear();
        selectedTriangles.clear();
        undoStack.clear();

        publishRenderFrameState();
    }

    public synchronized void setYftModel(YftModel yft)
            throws java.io.IOException {
        installPreparedYftModel(prepareYftModel(yft));
    }

    public synchronized int getYftMeshCount() {
        return yftMeshStates == null ? 0 : yftMeshStates.size();
    }

    public synchronized int getSelectedYftMesh() {
        return selectedYftMesh;
    }

    public synchronized boolean selectYftMesh(int index) {
        ArrayList<YftMeshState> states = yftMeshStates;
        if (states == null || index < 0 || index >= states.size()) {
            return false;
        }

        YftMeshState state = states.get(index);
        if (state.deleted || !state.visible) return false;

        selectedYftMesh = index;
        selectedVertex = -1;
        selectedTriangle = -1;
        selectedVertices.clear();
        selectedTriangles.clear();
        return true;
    }
    public synchronized int getYftBoneCount() {
        ArrayList<YftBoneState> states = yftBoneStates;
        return states == null ? 0 : states.size();
    }

    public synchronized int getSelectedYftBone() {
        return selectedYftBone;
    }

    public synchronized String getYftBoneName(int index) {
        ArrayList<YftBoneState> states = yftBoneStates;
        if (states == null || index < 0 || index >= states.size()) {
            return "";
        }
        return states.get(index).bone.name;
    }

    public synchronized String getYftBoneParentName(int index) {
        ArrayList<YftBoneState> states = yftBoneStates;
        if (states == null || index < 0 || index >= states.size()) {
            return "";
        }

        YftBone bone = states.get(index).bone;
        int parent = bone.parentIndex;
        return parent < 0 || parent >= states.size()
            ? "ROOT" : states.get(parent).bone.name;
    }

    public synchronized boolean selectYftBone(int index) {
        ArrayList<YftBoneState> states = yftBoneStates;
        if (states == null || index < 0 || index >= states.size()) {
            return false;
        }

        YftBoneState state = states.get(index);
        if (state.deleted || !state.visible) return false;

        selectedYftBone = index;
        return true;
    }

    public synchronized boolean isYftBoneVisible(int index) {
        ArrayList<YftBoneState> states = yftBoneStates;
        return states != null && index >= 0 && index < states.size()
            && states.get(index).visible && !states.get(index).deleted;
    }

    public synchronized boolean isYftBoneDeleted(int index) {
        ArrayList<YftBoneState> states = yftBoneStates;
        return states != null && index >= 0 && index < states.size()
            && states.get(index).deleted;
    }

    public synchronized boolean setYftBoneVisible(
            int index, boolean visible) {
        ArrayList<YftBoneState> states = yftBoneStates;
        if (states == null || index < 0 || index >= states.size()) {
            return false;
        }

        YftBoneState state = states.get(index);
        if (state.deleted) return false;

        state.visible = visible;
        if (!visible && selectedYftBone == index) {
            selectedYftBone = -1;
        }
        return true;
    }

    public synchronized boolean deleteSelectedYftBone() {
        ArrayList<YftBoneState> states = yftBoneStates;
        int index = selectedYftBone;

        if (states == null || index < 0 || index >= states.size()) {
            return false;
        }

        YftBoneState state = states.get(index);
        if (state.deleted) return false;

        state.deleted = true;
        state.visible = false;
        selectedYftBone = -1;

        for (YftBoneState next : states) {
            if (!next.deleted && next.visible) {
                selectedYftBone = next.index;
                break;
            }
        }
        return true;
    }

    public synchronized boolean moveSelectedYftBone(
            float dx, float dy, float dz) {
        ArrayList<YftBoneState> states = yftBoneStates;
        int index = selectedYftBone;

        if (states == null || index < 0 || index >= states.size()) {
            return false;
        }

        YftBoneState state = states.get(index);
        if (state.deleted || !state.visible ||
                !Float.isFinite(dx) ||
                !Float.isFinite(dy) ||
                !Float.isFinite(dz)) {
            return false;
        }

        state.offsetX += dx;
        state.offsetY += dy;
        state.offsetZ += dz;
        return true;
    }

    public synchronized boolean moveSelectedYftMesh(float dx, float dy, float dz) {
        ArrayList<YftMeshState> states = yftMeshStates;
        int index = selectedYftMesh;
        if (states == null || index < 0 || index >= states.size()) return false;

        YftMeshState state = states.get(index);
        if (state.deleted || !state.visible) return false;
        if (!Float.isFinite(dx) || !Float.isFinite(dy) || !Float.isFinite(dz)) return false;

        state.offsetX += dx;
        state.offsetY += dy;
        state.offsetZ += dz;
        return true;
    }

    private void useYftMeshMatrix(YftMeshState state) {
        useYftMeshMatrix(state, null);
    }

    private void useYftMeshMatrix(
            YftMeshState state, YftBoneState bone) {
        System.arraycopy(mvp, 0, meshMvp, 0, 16);

        Matrix.translateM(
            meshMvp, 0,
            state.offsetX, state.offsetY, state.offsetZ
        );

        if (bone != null) {
            Matrix.translateM(
                meshMvp, 0,
                bone.offsetX, bone.offsetY, bone.offsetZ
            );
        }

        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, meshMvp, 0);
    }

    private void drawYftRange(
            YftMeshState state,
            int runStart,
            int first,
            int count,
            boolean wireframe,
            boolean indexedWireframe) {

        if (count <= 0) return;

        if (wireframe && indexedWireframe) {
            ShortBuffer edges = state.wireframeEdges;
            edges.position(runStart * 6);

            GLES20.glDrawElements(
                GLES20.GL_LINES,
                (count / 3) * 6,
                GLES20.GL_UNSIGNED_SHORT,
                edges
            );
            return;
        }

        drawYftRange(first, count, wireframe);
    }

    private void drawYftRange(
            int first, int count, boolean wireframe) {
        if (count <= 0) return;

        if (wireframe) {
            for (int v = first; v < first + count; v += 3) {
                GLES20.glDrawArrays(GLES20.GL_LINE_LOOP, v, 3);
            }
        } else {
            GLES20.glDrawArrays(
                GLES20.GL_TRIANGLES, first, count
            );
        }
    }



    public synchronized boolean isYftMeshDeleted(int index) {

        ArrayList<YftMeshState> states = yftMeshStates;
        return states != null && index >= 0 && index < states.size()
            && states.get(index).deleted;
    }

    public synchronized boolean isYftMeshVisible(int index) {
        ArrayList<YftMeshState> states = yftMeshStates;
        return states != null && index >= 0 && index < states.size()
            && states.get(index).visible && !states.get(index).deleted;
    }

    public synchronized boolean setYftMeshVisible(
            int index, boolean visible) {
        ArrayList<YftMeshState> states = yftMeshStates;
        if (states == null || index < 0 || index >= states.size()) {
            return false;
        }

        YftMeshState state = states.get(index);
        if (state.deleted) return false;

        state.visible = visible;

        if (!visible && selectedYftMesh == index) {
            selectedYftMesh = -1;
            selectedVertex = -1;
            selectedTriangle = -1;
            selectedVertices.clear();
            selectedTriangles.clear();
        }
        return true;
    }

    public synchronized boolean deleteSelectedYftMesh() {
        ArrayList<YftMeshState> states = yftMeshStates;
        int index = selectedYftMesh;

        if (states == null || index < 0 || index >= states.size()) {
            return false;
        }

        YftMeshState state = states.get(index);
        if (state.deleted) return false;

        state.deleted = true;
        state.visible = false;
        selectedYftMesh = -1;

        for (YftMeshState next : states) {
            if (!next.deleted && next.visible) {
                selectedYftMesh = next.index;
                break;
            }
        }
        return true;
    }

    private FloatBuffer createBuffer(float[] data) {
        FloatBuffer buffer = ByteBuffer
            .allocateDirect(data.length * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer();

        buffer.put(data);
        buffer.position(0);
        return buffer;
    }

    private static float[][] createBoneCubeGeometry(float size) {
        float s = size;
        float[] positions = new float[36 * 3];
        float[] normals = new float[36 * 3];

        float[][][] faces = {
            {{-s,-s,s}, {s,-s,s}, {s,s,s}, {-s,s,s}},
            {{s,-s,-s}, {-s,-s,-s}, {-s,s,-s}, {s,s,-s}},
            {{s,-s,s}, {s,-s,-s}, {s,s,-s}, {s,s,s}},
            {{-s,-s,-s}, {-s,-s,s}, {-s,s,s}, {-s,s,-s}},
            {{-s,s,s}, {s,s,s}, {s,s,-s}, {-s,s,-s}},
            {{-s,-s,-s}, {s,-s,-s}, {s,-s,s}, {-s,-s,s}}
        };

        float[][] faceNormals = {
            {0f, 0f, 1f}, {0f, 0f, -1f},
            {1f, 0f, 0f}, {-1f, 0f, 0f},
            {0f, 1f, 0f}, {0f, -1f, 0f}
        };

        int[] order = {0, 1, 2, 0, 2, 3};
        int out = 0;

        for (int f = 0; f < faces.length; f++) {
            for (int index : order) {
                float[] v = faces[f][index];
                float[] n = faceNormals[f];

                positions[out] = v[0];
                positions[out + 1] = v[1];
                positions[out + 2] = v[2];

                normals[out] = n[0];
                normals[out + 1] = n[1];
                normals[out + 2] = n[2];
                out += 3;
            }
        }

        return new float[][] {positions, normals};
    }

    private static ShortBuffer createYftWireframeEdges(YftMesh mesh) {
        if (mesh == null || mesh.indices == null ||
                mesh.indices.length == 0 ||
                mesh.indices.length % 3 != 0) {
            return null;
        }

        for (int index : mesh.indices) {
            if (index < 0 || index > 65535) {
                return null;
            }
        }

        long byteCount = (long) mesh.indices.length * 4L;
        if (byteCount <= 0 || byteCount > Integer.MAX_VALUE) {
            return null;
        }

        ByteBuffer bytes;
        try {
            bytes = ByteBuffer
                .allocateDirect((int) byteCount)
                .order(ByteOrder.nativeOrder());
        } catch (OutOfMemoryError error) {
            return null;
        }

        ShortBuffer edges = bytes.asShortBuffer();

        for (int i = 0; i < mesh.indices.length; i += 3) {
            short a = (short) mesh.indices[i];
            short b = (short) mesh.indices[i + 1];
            short c = (short) mesh.indices[i + 2];

            edges.put(a).put(b);
            edges.put(b).put(c);
            edges.put(c).put(a);
        }

        edges.position(0);
        return edges;
    }

    private int compileShader(int type, String source) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, source);
        GLES20.glCompileShader(shader);

        int[] status = new int[1];
        GLES20.glGetShaderiv(
            shader, GLES20.GL_COMPILE_STATUS, status, 0
        );

        if (status[0] == 0) {
            String error = GLES20.glGetShaderInfoLog(shader);
            GLES20.glDeleteShader(shader);
            throw new RuntimeException("Shader error: " + error);
        }

        return shader;
    }

    private void createProgram() {
        int vertex = compileShader(
            GLES20.GL_VERTEX_SHADER, vertexShader
        );

        int fragment = compileShader(
            GLES20.GL_FRAGMENT_SHADER, fragmentShader
        );

        program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, vertex);
        GLES20.glAttachShader(program, fragment);
        GLES20.glLinkProgram(program);

        int[] status = new int[1];
        GLES20.glGetProgramiv(
            program, GLES20.GL_LINK_STATUS, status, 0
        );

        if (status[0] == 0) {
            throw new RuntimeException(
                "Link error: " + GLES20.glGetProgramInfoLog(program)
            );
        }

        positionHandle = GLES20.glGetAttribLocation(program, "aPosition");
        normalHandle = GLES20.glGetAttribLocation(program, "aNormal");
        mvpHandle = GLES20.glGetUniformLocation(program, "uMVP");
        colorHandle = GLES20.glGetUniformLocation(program, "uColor");
        lightHandle = GLES20.glGetUniformLocation(program, "uLight");
        pointSizeHandle = GLES20.glGetUniformLocation(program, "uPointSize");

        GLES20.glDeleteShader(vertex);
        GLES20.glDeleteShader(fragment);
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES20.glClearColor(0.047f, 0.074f, 0.106f, 1f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_CULL_FACE);
        GLES20.glCullFace(GLES20.GL_BACK);
        createProgram();

        float[][] cube = createBoneCubeGeometry(0.018f);
        boneCubeVertices = createBuffer(cube[0]);
        boneCubeNormals = createBuffer(cube[1]);
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        viewportWidth = Math.max(width, 1);
        viewportHeight = Math.max(height, 1);

        GLES20.glViewport(0, 0, width, height);

        updateProjection();
    }

    private void updateProjection() {
        float aspect = (float) viewportWidth / viewportHeight;

        if (orthographicView) {
            float halfHeight = zoom * 0.41421356f;

            Matrix.orthoM(
                projection, 0,
                -halfHeight * aspect,
                halfHeight * aspect,
                -halfHeight,
                halfHeight,
                0.1f, 100f
            );
        } else {
            Matrix.perspectiveM(
                projection, 0, 45f,
                aspect, 0.1f, 100f
            );
        }
    }


    // Gizmo axes use Z-up coordinates:
    // 0 = X (left/right), 1 = Y (front/back), 2 = Z (up/down).
    // Internally the current renderer uses Y-up, so Y and Z are mapped.
    public synchronized boolean moveModelAxis(int axis, float amount) {
        if (model == null || !Float.isFinite(amount)) return false;

        switch (axis) {
            case 0:
                modelOffsetX += amount;
                break;
            case 1:
                modelOffsetZ += amount;
                break;
            case 2:
                modelOffsetY += amount;
                break;
            default:
                return false;
        }
        return true;
    }

    // Return the model to its original pivot without changing its mesh.

    // Screen coordinates for the world-space XYZ gizmo:
    // centerX, centerY, XendX, XendY, YendX, YendY, ZendX, ZendY.
    public synchronized float[] getGizmoScreenData() {
        if (model == null || viewportWidth <= 0 || viewportHeight <= 0) {
            return null;
        }

        updateMatrices();

        float[] cameraVP = new float[16];
        Matrix.multiplyMM(cameraVP, 0, projection, 0, view, 0);

        float[] result = new float[8];
        // Screen gizmo order: X = horizontal, Y = depth, Z = vertical.
        // Renderer storage remains Y-up, therefore semantic Y/Z are swapped.
        float[][] points = {
            {modelOffsetX, modelOffsetY, modelOffsetZ, 1f},
            {modelOffsetX + 0.75f, modelOffsetY, modelOffsetZ, 1f},
            {modelOffsetX, modelOffsetY, modelOffsetZ + 0.75f, 1f},
            {modelOffsetX, modelOffsetY + 0.75f, modelOffsetZ, 1f}
        };

        for (int i = 0; i < points.length; i++) {
            float[] clip = new float[4];
            Matrix.multiplyMV(clip, 0, cameraVP, 0, points[i], 0);

            if (clip[3] <= 0.001f) return null;

            float nx = clip[0] / clip[3];
            float ny = clip[1] / clip[3];

            result[i * 2] = (nx + 1f) * 0.5f * viewportWidth;
            result[i * 2 + 1] =
                (1f - ny) * 0.5f * viewportHeight;
        }

        return result;
    }

    public synchronized void resetModelOrigin() {
        modelOffsetX = 0f;
        modelOffsetY = 0f;
        modelOffsetZ = 0f;
    }

    public synchronized String getModelPositionInfo() {
        return String.format(
            java.util.Locale.US,
            "Model | X: %.3f  Y: %.3f  Z: %.3f",
            modelOffsetX, modelOffsetZ, modelOffsetY
        );
    }

    private void updateMatrices() {
        updateProjection();
        Matrix.setLookAtM(
            view, 0,
            0f, 0f, zoom,
            0f, 0f, 0f,
            0f, 1f, 0f
        );
        Matrix.translateM(view, 0, -panX, -panY, 0f);

        Matrix.setIdentityM(modelMatrix, 0);
        Matrix.translateM(modelMatrix, 0,
            modelOffsetX, modelOffsetY, modelOffsetZ);
        Matrix.rotateM(modelMatrix, 0, rotationX, 1f, 0f, 0f);
        Matrix.rotateM(modelMatrix, 0, rotationY, 0f, 1f, 0f);

        Matrix.multiplyMM(vp, 0, view, 0, modelMatrix, 0);
        Matrix.multiplyMM(mvp, 0, projection, 0, vp, 0);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        GLES20.glClear(
            GLES20.GL_COLOR_BUFFER_BIT |
            GLES20.GL_DEPTH_BUFFER_BIT
        );

        RenderFrameState frame = renderFrameState;

        if (frame == null) {
            return;
        }

        MeshBuffers mesh = frame.mesh;

        if (mesh == null) {
            return;
        }

        ObjModel currentModel = mesh.model;
        FloatBuffer vertices = mesh.vertices;
        FloatBuffer normals = mesh.normals;
        FloatBuffer points = mesh.source;

        if (currentModel == null || vertices == null || normals == null) {
            return;
        }

        GLES20.glUseProgram(program);

        updateMatrices();

        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvp, 0);
        GLES20.glUniform3f(lightHandle, -0.4f, 0.7f, 1f);
        GLES20.glUniform1f(pointSizeHandle, 18f);

        vertices.position(0);
        normals.position(0);

        GLES20.glEnableVertexAttribArray(positionHandle);
        GLES20.glEnableVertexAttribArray(normalHandle);

        GLES20.glVertexAttribPointer(
            positionHandle, 3, GLES20.GL_FLOAT,
            false, 0, vertices
        );

        GLES20.glVertexAttribPointer(
            normalHandle, 3, GLES20.GL_FLOAT,
            false, 0, normals
        );

        GLES20.glUniform4f(colorHandle, 0.72f, 0.82f, 0.9f, 1f);

        ArrayList<YftMeshState> yftStates = frame.yftMeshes;
        ArrayList<YftBoneState> frameBones = frame.yftBones;

        if (yftStates == null) {
            if (wireframe) {
                GLES20.glDisable(GLES20.GL_CULL_FACE);
                GLES20.glLineWidth(1.5f);

                for (int i = 0; i < currentModel.vertexCount; i += 3) {
                    GLES20.glDrawArrays(GLES20.GL_LINE_LOOP, i, 3);
                }

                GLES20.glEnable(GLES20.GL_CULL_FACE);
            } else {
                GLES20.glDrawArrays(
                    GLES20.GL_TRIANGLES, 0, currentModel.vertexCount
                );
            }
        } else {
            if (wireframe) {
                GLES20.glDisable(GLES20.GL_CULL_FACE);
                GLES20.glLineWidth(1.5f);
            }

            for (YftMeshState state : yftStates) {
                if (!state.visible || state.deleted) continue;

                boolean indexedWireframe =
                    wireframe &&
                    points != null &&
                    state.wireframeEdges != null;

                if (wireframe) {
                    if (indexedWireframe) {
                        points.position(state.vertexStart * 3);
                        GLES20.glVertexAttribPointer(
                            positionHandle, 3, GLES20.GL_FLOAT,
                            false, 0, points
                        );

                        GLES20.glDisableVertexAttribArray(normalHandle);
                        GLES20.glVertexAttrib3f(
                            normalHandle, 0f, 0f, 1f
                        );
                    } else {
                        vertices.position(0);
                        normals.position(0);

                        GLES20.glVertexAttribPointer(
                            positionHandle, 3, GLES20.GL_FLOAT,
                            false, 0, vertices
                        );

                        GLES20.glEnableVertexAttribArray(normalHandle);
                        GLES20.glVertexAttribPointer(
                            normalHandle, 3, GLES20.GL_FLOAT,
                            false, 0, normals
                        );
                    }
                }

                ArrayList<YftBoneState> bones = frameBones;
                int runStart = -1;
                int runBone = -1;

                for (int t = 0; t <= state.triangleCount; t++) {
                    int boneIndex = t < state.triangleCount
                        ? state.triangleBones[t] : -2;

                    boolean draw = t < state.triangleCount;
                    YftBoneState bone = null;

                    if (draw && boneIndex >= 0) {
                        if (bones == null || boneIndex >= bones.size()) {
                            boneIndex = -1;
                        } else {
                            bone = bones.get(boneIndex);
                            draw = bone.visible && !bone.deleted;
                        }
                    }

                    int groupBone = boneIndex >= 0 ? boneIndex : -1;

                    if (draw && runStart < 0) {
                        runStart = t;
                        runBone = groupBone;
                    } else if (draw && runBone != groupBone) {
                        int first = (state.triangleStart + runStart) * 3;
                        int count = (t - runStart) * 3;

                        YftBoneState runState =
                            runBone >= 0 && bones != null &&
                            runBone < bones.size()
                                ? bones.get(runBone) : null;

                        useYftMeshMatrix(state, runState);
                        drawYftRange(state, runStart, first, count, wireframe, indexedWireframe);

                        runStart = t;
                        runBone = groupBone;
                    } else if (!draw && runStart >= 0) {
                        int first = (state.triangleStart + runStart) * 3;
                        int count = (t - runStart) * 3;

                        YftBoneState runState =
                            runBone >= 0 && bones != null &&
                            runBone < bones.size()
                                ? bones.get(runBone) : null;

                        useYftMeshMatrix(state, runState);
                        drawYftRange(state, runStart, first, count, wireframe, indexedWireframe);

                        runStart = -1;
                        runBone = -1;
                    }
                }
            }

            if (wireframe) {
                GLES20.glEnable(GLES20.GL_CULL_FACE);

                vertices.position(0);
                normals.position(0);

                GLES20.glVertexAttribPointer(
                    positionHandle, 3, GLES20.GL_FLOAT,
                    false, 0, vertices
                );

                GLES20.glEnableVertexAttribArray(normalHandle);
                GLES20.glVertexAttribPointer(
                    normalHandle, 3, GLES20.GL_FLOAT,
                    false, 0, normals
                );
            }

            GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvp, 0);
        }

        ArrayList<Integer> faceSnapshot;
        synchronized (this) {
            faceSnapshot = new ArrayList<>(selectedTriangles);
        }

        if (faceSnapshot.isEmpty() && selectedTriangle >= 0) {
            faceSnapshot.add(selectedTriangle);
        }

        if (editMode && yftStates == null) {
            for (int face : faceSnapshot) {
                if (face < 0 ||
                    face >= currentModel.triangleIndices.length / 3) {
                    continue;
                }

                vertices.position(face * 9);
                GLES20.glVertexAttribPointer(
                    positionHandle, 3, GLES20.GL_FLOAT,
                    false, 0, vertices
                );

                GLES20.glEnable(GLES20.GL_POLYGON_OFFSET_FILL);
                GLES20.glPolygonOffset(-1f, -1f);
                GLES20.glUniform4f(
                    colorHandle, 1f, 0.42f, 0.02f, 1f
                );
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3);
                GLES20.glDisable(GLES20.GL_POLYGON_OFFSET_FILL);

                GLES20.glUniform4f(
                    colorHandle, 1f, 1f, 0.15f, 1f
                );
                GLES20.glLineWidth(5f);
                GLES20.glDrawArrays(GLES20.GL_LINE_LOOP, 0, 3);
            }
            vertices.position(0);
        }

        // Display source vertices according to the selected display mode.
        if (showVertices && points != null) {
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            GLES20.glDisableVertexAttribArray(normalHandle);
            GLES20.glVertexAttrib3f(normalHandle, 0f, 0f, 1f);

            GLES20.glUniform4f(colorHandle, 0f, 0.9f, 0.55f, 1f);

            points.position(0);

            GLES20.glVertexAttribPointer(
                positionHandle, 3, GLES20.GL_FLOAT,
                false, 0, points
            );

            if (yftStates == null) {
                GLES20.glDrawArrays(
                    GLES20.GL_POINTS, 0, currentModel.sourceVertexCount
                );
            } else {
                for (YftMeshState state : yftStates) {
                    if (!state.visible || state.deleted) continue;

                    useYftMeshMatrix(state);
                      GLES20.glDrawArrays(
                        GLES20.GL_POINTS,
                        state.vertexStart,
                        state.vertexCount
                    );
                }
                  GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvp, 0);
            }

            // Highlight every selected vertex.
            ArrayList<Integer> vertexSnapshot;
            synchronized (this) {
                vertexSnapshot = new ArrayList<>(selectedVertices);
            }

            if (vertexSnapshot.isEmpty() && selectedVertex >= 0) {
                vertexSnapshot.add(selectedVertex);
            }

            GLES20.glUniform4f(
                colorHandle, 1f, 0.12f, 0.12f, 1f
            );

            for (int selected : (yftStates == null ? vertexSnapshot : java.util.Collections.<Integer>emptyList())) {
                if (selected < 0 ||
                    selected >= currentModel.sourceVertexCount) {
                    continue;
                }

                points.position(selected * 3);
                GLES20.glVertexAttribPointer(
                    positionHandle, 3, GLES20.GL_FLOAT,
                    false, 0, points
                );
                GLES20.glDrawArrays(GLES20.GL_POINTS, 0, 1);
            }

            points.position(0);
            GLES20.glEnableVertexAttribArray(normalHandle);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        }

        // Draw actual 3D bone cubes above the model.
        FloatBuffer markerBuffer = frame.boneMarkers;
        ArrayList<YftBoneState> markerStates = frameBones;

        if (markerBuffer != null && markerStates != null &&
                boneCubeVertices != null && boneCubeNormals != null) {

            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            GLES20.glDisable(GLES20.GL_CULL_FACE);

            boneCubeVertices.position(0);
            boneCubeNormals.position(0);

            GLES20.glEnableVertexAttribArray(positionHandle);
            GLES20.glEnableVertexAttribArray(normalHandle);

            GLES20.glVertexAttribPointer(
                positionHandle, 3, GLES20.GL_FLOAT,
                false, 0, boneCubeVertices
            );
            GLES20.glVertexAttribPointer(
                normalHandle, 3, GLES20.GL_FLOAT,
                false, 0, boneCubeNormals
            );

            for (int i = 0; i < markerStates.size(); i++) {
                YftBoneState bone = markerStates.get(i);

                if (!bone.hasMarker || !bone.visible || bone.deleted) {
                    continue;
                }

                int offset = i * 3;
                if (offset + 2 >= markerBuffer.limit()) {
                    continue;
                }

                float x = markerBuffer.get(offset);
                float y = markerBuffer.get(offset + 1);
                float z = markerBuffer.get(offset + 2);

                if (!Float.isFinite(x) ||
                        !Float.isFinite(y) ||
                        !Float.isFinite(z)) {
                    continue;
                }

                System.arraycopy(mvp, 0, meshMvp, 0, 16);
                Matrix.translateM(
                    meshMvp, 0,
                    x + bone.offsetX,
                    y + bone.offsetY,
                    z + bone.offsetZ
                );

                GLES20.glUniformMatrix4fv(
                    mvpHandle, 1, false, meshMvp, 0
                );

                if (bone.index == selectedYftBone) {
                    GLES20.glUniform4f(
                        colorHandle, 1f, 0.48f, 0.05f, 1f
                    );
                } else {
                    GLES20.glUniform4f(
                        colorHandle, 1f, 0.82f, 0.08f, 1f
                    );
                }

                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 36);
            }

            System.arraycopy(mvp, 0, meshMvp, 0, 16);
            GLES20.glUniformMatrix4fv(
                mvpHandle, 1, false, mvp, 0
            );

            GLES20.glEnable(GLES20.GL_CULL_FACE);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        }

        GLES20.glDisableVertexAttribArray(positionHandle);
        GLES20.glDisableVertexAttribArray(normalHandle);
    }


    public synchronized void saveUndoState() {
        if (model == null || editableVertices == null) return;

        undoStack.push(new MeshSnapshot(
            editableVertices,
            model.triangleIndices
        ));

        while (undoStack.size() > 20) {
            undoStack.removeLast();
        }
    }


    public synchronized boolean addPrimitive(String type) {
        MeshFactory.Mesh primitive = MeshFactory.create(type);

        if (model == null || editableVertices == null) {
            saveUndoState();
            installMesh(primitive.vertices, primitive.indices);
            selectedVertex = -1;
            selectedTriangle = -1;
            return true;
        }

        float[] oldVertices = editableVertices;
        int[] oldIndices = model.triangleIndices;

        int vertexOffset = oldVertices.length / 3;
        int[] combinedIndices = new int[
            oldIndices.length + primitive.indices.length
        ];

        System.arraycopy(oldIndices, 0, combinedIndices, 0,
            oldIndices.length);

        for (int i = 0; i < primitive.indices.length; i++) {
            combinedIndices[oldIndices.length + i] =
                primitive.indices[i] + vertexOffset;
        }

        float[] combinedVertices = java.util.Arrays.copyOf(
            oldVertices,
            oldVertices.length + primitive.vertices.length
        );

        System.arraycopy(
            primitive.vertices, 0,
            combinedVertices, oldVertices.length,
            primitive.vertices.length
        );

        saveUndoState();
        installMesh(combinedVertices, combinedIndices);
        selectedVertex = -1;
        selectedTriangle = -1;
        return true;
    }

    public synchronized boolean extrudeSelectedTriangle(float distance) {
        ObjModel current = model;
        if (current == null || editableVertices == null) return false;

        int face = selectedTriangle;
        int[] oldIndices = current.triangleIndices;
        float[] oldVertices = editableVertices;

        if (face < 0 || face * 3 + 2 >= oldIndices.length) return false;

        int offset = face * 3;
        int a = oldIndices[offset];
        int b = oldIndices[offset + 1];
        int c = oldIndices[offset + 2];

        int ao = a * 3;
        int bo = b * 3;
        int co = c * 3;

        float ax = oldVertices[bo] - oldVertices[ao];
        float ay = oldVertices[bo + 1] - oldVertices[ao + 1];
        float az = oldVertices[bo + 2] - oldVertices[ao + 2];

        float bx = oldVertices[co] - oldVertices[ao];
        float by = oldVertices[co + 1] - oldVertices[ao + 1];
        float bz = oldVertices[co + 2] - oldVertices[ao + 2];

        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;

        float length = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length < 0.000001f) return false;

        nx = nx / length * distance;
        ny = ny / length * distance;
        nz = nz / length * distance;

        int base = oldVertices.length / 3;
        float[] newVertices = java.util.Arrays.copyOf(
            oldVertices, oldVertices.length + 9
        );

        int[] sourceIds = {a, b, c};
        for (int i = 0; i < 3; i++) {
            int from = sourceIds[i] * 3;
            int to = oldVertices.length + i * 3;

            newVertices[to] = oldVertices[from] + nx;
            newVertices[to + 1] = oldVertices[from + 1] + ny;
            newVertices[to + 2] = oldVertices[from + 2] + nz;
        }

        int[] extra = {
            base, base + 1, base + 2,
            a, b, base + 1,
            a, base + 1, base,
            b, c, base + 2,
            b, base + 2, base + 1,
            c, a, base,
            c, base, base + 2
        };

        int[] newIndices = java.util.Arrays.copyOf(
            oldIndices, oldIndices.length + extra.length
        );
        System.arraycopy(extra, 0, newIndices,
            oldIndices.length, extra.length);

        saveUndoState();
        installMesh(newVertices, newIndices);
        selectedTriangle = oldIndices.length / 3;
        selectedVertex = -1;
        return true;
    }

    public synchronized boolean bevelSelectedTriangle(float amount) {
        ObjModel current = model;
        if (current == null || editableVertices == null) return false;

        int face = selectedTriangle;
        int[] oldIndices = current.triangleIndices;
        float[] oldVertices = editableVertices;

        if (face < 0 || face * 3 + 2 >= oldIndices.length) return false;

        amount = Math.max(0.01f, Math.min(0.45f, amount));

        int offset = face * 3;
        int a = oldIndices[offset];
        int b = oldIndices[offset + 1];
        int c = oldIndices[offset + 2];

        int ao = a * 3;
        int bo = b * 3;
        int co = c * 3;

        float cx = (oldVertices[ao] + oldVertices[bo] +
            oldVertices[co]) / 3f;
        float cy = (oldVertices[ao + 1] + oldVertices[bo + 1] +
            oldVertices[co + 1]) / 3f;
        float cz = (oldVertices[ao + 2] + oldVertices[bo + 2] +
            oldVertices[co + 2]) / 3f;

        int base = oldVertices.length / 3;
        float[] newVertices = java.util.Arrays.copyOf(
            oldVertices, oldVertices.length + 9
        );

        int[] sourceIds = {a, b, c};

        for (int i = 0; i < 3; i++) {
            int from = sourceIds[i] * 3;
            int to = oldVertices.length + i * 3;

            newVertices[to] = cx +
                (oldVertices[from] - cx) * (1f - amount);
            newVertices[to + 1] = cy +
                (oldVertices[from + 1] - cy) * (1f - amount);
            newVertices[to + 2] = cz +
                (oldVertices[from + 2] - cz) * (1f - amount);
        }

        int[] newIndices = oldIndices.clone();

        newIndices[offset] = base;
        newIndices[offset + 1] = base + 1;
        newIndices[offset + 2] = base + 2;

        int[] extra = {
            a, b, base + 1,
            a, base + 1, base,
            b, c, base + 2,
            b, base + 2, base + 1,
            c, a, base,
            c, base, base + 2
        };

        int oldLength = newIndices.length;
        newIndices = java.util.Arrays.copyOf(
            newIndices, oldLength + extra.length
        );
        System.arraycopy(extra, 0, newIndices,
            oldLength, extra.length);

        saveUndoState();
        installMesh(newVertices, newIndices);
        selectedTriangle = face;
        selectedVertex = -1;
        return true;
    }

    private void installMesh(float[] source, int[] indices) {
        ObjModel updated = ObjModel.fromMesh(source, indices, model);

        MeshBuffers buffers = new MeshBuffers(
            updated,
            createBuffer(updated.vertices),
            createBuffer(updated.normals),
            createBuffer(source)
        );

        model = updated;
        editableVertices = source.clone();
        meshBuffers = buffers;
        publishRenderFrameState();
        selectedVertex = -1;
        selectedTriangle = -1;
        selectedVertices.clear();
        selectedTriangles.clear();
    }

    public synchronized boolean deleteSelectedVertex() {
        ObjModel current = model;
        float[] source = editableVertices;
        int selected = selectedVertex;

        if (current == null || source == null ||
                selected < 0 || selected >= current.sourceVertexCount) {
            return false;
        }

        int[] oldIndices = current.triangleIndices;
        int keptCount = 0;

        for (int i = 0; i < oldIndices.length; i += 3) {
            if (oldIndices[i] != selected &&
                    oldIndices[i + 1] != selected &&
                    oldIndices[i + 2] != selected) {
                keptCount += 3;
            }
        }

        if (keptCount == 0) return false;

        int[] remap = new int[current.sourceVertexCount];
        java.util.Arrays.fill(remap, -1);

        boolean[] used = new boolean[current.sourceVertexCount];

        for (int i = 0; i < oldIndices.length; i += 3) {
            int a = oldIndices[i];
            int b = oldIndices[i + 1];
            int c = oldIndices[i + 2];

            if (a == selected || b == selected || c == selected) {
                continue;
            }

            used[a] = true;
            used[b] = true;
            used[c] = true;
        }

        int newVertexCount = 0;
        for (int i = 0; i < used.length; i++) {
            if (used[i]) remap[i] = newVertexCount++;
        }

        float[] newVertices = new float[newVertexCount * 3];

        for (int i = 0; i < used.length; i++) {
            if (!used[i]) continue;

            System.arraycopy(
                source, i * 3,
                newVertices, remap[i] * 3,
                3
            );
        }

        int[] newIndices = new int[keptCount];
        int out = 0;

        for (int i = 0; i < oldIndices.length; i += 3) {
            int a = oldIndices[i];
            int b = oldIndices[i + 1];
            int c = oldIndices[i + 2];

            if (a == selected || b == selected || c == selected) {
                continue;
            }

            newIndices[out++] = remap[a];
            newIndices[out++] = remap[b];
            newIndices[out++] = remap[c];
        }

        saveUndoState();
        installMesh(newVertices, newIndices);
        selectedVertex = -1;
        return true;
    }

    public synchronized boolean undoLastEdit() {
        if (undoStack.isEmpty() || model == null) return false;

        MeshSnapshot snapshot = undoStack.pop();
        installMesh(snapshot.vertices, snapshot.indices);
        selectedVertex = -1;
        return true;
    }

    public synchronized boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public synchronized boolean moveSelectedVertex(
            float dx, float dy, float dz) {

        ObjModel current = model;
        float[] original = editableVertices;
        float[] points = original == null ? null : original.clone();

        LinkedHashSet<Integer> moving =
            new LinkedHashSet<>(selectedVertices);

        if (moving.isEmpty() && selectedVertex >= 0) {
            moving.add(selectedVertex);
        }

        if (current == null || points == null || moving.isEmpty()) {
            return false;
        }

        boolean moved = false;

        for (int selected : moving) {
            if (selected < 0 ||
                selected >= current.sourceVertexCount) {
                continue;
            }

            int offset = selected * 3;
            points[offset] += dx;
            points[offset + 1] += dy;
            points[offset + 2] += dz;
            moved = true;
        }

        if (!moved) return false;

        float[] expanded = new float[current.triangleIndices.length * 3];

        for (int i = 0; i < current.triangleIndices.length; i++) {
            int source = current.triangleIndices[i] * 3;
            int target = i * 3;

            expanded[target] = points[source];
            expanded[target + 1] = points[source + 1];
            expanded[target + 2] = points[source + 2];
        }

        float[] normals = new float[expanded.length];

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
                int p = i + j * 3;
                normals[p] = nx;
                normals[p + 1] = ny;
                normals[p + 2] = nz;
            }
        }

        MeshBuffers updated = new MeshBuffers(
            current,
            createBuffer(expanded),
            createBuffer(normals),
            createBuffer(points)
        );

        editableVertices = points;
        meshBuffers = updated;
        publishRenderFrameState();

        return true;
    }

    public synchronized boolean moveSelectedVertexScreen(
            float dxPixels, float dyPixels) {

        if (selectedVertex < 0 || viewportHeight <= 0) {
            return false;
        }

        float worldPerPixel =
            (2f * zoom * 0.41421356f) / viewportHeight;

        float[] modelMatrix = new float[16];
        float[] inverseModel = new float[16];
        float[] screenDelta = new float[4];
        float[] modelDelta = new float[4];

        Matrix.setIdentityM(modelMatrix, 0);
        Matrix.rotateM(modelMatrix, 0, rotationX, 1f, 0f, 0f);
        Matrix.rotateM(modelMatrix, 0, rotationY, 0f, 1f, 0f);

        if (!Matrix.invertM(inverseModel, 0, modelMatrix, 0)) {
            return false;
        }

        screenDelta[0] = dxPixels * worldPerPixel;
        screenDelta[1] = -dyPixels * worldPerPixel;
        screenDelta[2] = 0f;
        screenDelta[3] = 0f;

        Matrix.multiplyMV(
            modelDelta, 0, inverseModel, 0, screenDelta, 0
        );

        return moveSelectedVertex(
            modelDelta[0],
            modelDelta[1],
            modelDelta[2]
        );
    }

    public synchronized boolean deleteSelectedTriangle() {
        ObjModel current = model;
        float[] source = editableVertices;
        int selected = selectedTriangle;

        if (current == null || source == null || selected < 0 ||
                selected >= current.triangleIndices.length / 3 ||
                current.triangleIndices.length <= 3) {
            return false;
        }

        int[] oldIndices = current.triangleIndices;
        int[] newIndices = new int[oldIndices.length - 3];

        int start = selected * 3;
        System.arraycopy(oldIndices, 0, newIndices, 0, start);
        System.arraycopy(
            oldIndices, start + 3,
            newIndices, start,
            oldIndices.length - start - 3
        );

        saveUndoState();
        installMesh(source.clone(), newIndices);
        selectedVertex = -1;
        selectedTriangle = -1;
        return true;
    }

    public synchronized boolean moveSelectedTriangleScreen(
            float dxPixels, float dyPixels) {

        ObjModel current = model;
        float[] source = editableVertices;

        if (current == null || source == null ||
                (selectedTriangles.isEmpty() && selectedTriangle < 0) ||
                viewportHeight <= 0) {
            return false;
        }

        boolean[] movedVertices = new boolean[source.length / 3];
        int triangleCount = current.triangleIndices.length / 3;

        if (selectedTriangles.isEmpty()) {
            if (selectedTriangle >= triangleCount) return false;

            int offset = selectedTriangle * 3;
            for (int i = 0; i < 3; i++) {
                int vertex = current.triangleIndices[offset + i];
                if (vertex >= 0 && vertex < movedVertices.length) {
                    movedVertices[vertex] = true;
                }
            }
        } else {
            for (int face : selectedTriangles) {
                if (face < 0 || face >= triangleCount) continue;

                int offset = face * 3;
                for (int i = 0; i < 3; i++) {
                    int vertex = current.triangleIndices[offset + i];
                    if (vertex >= 0 && vertex < movedVertices.length) {
                        movedVertices[vertex] = true;
                    }
                }
            }
        }

        float worldPerPixel =
            (2f * zoom * 0.41421356f) / viewportHeight;

        float[] transform = new float[16];
        float[] inverse = new float[16];
        float[] screenDelta = new float[] {
            dxPixels * worldPerPixel,
            -dyPixels * worldPerPixel,
            0f, 0f
        };
        float[] modelDelta = new float[4];

        Matrix.setIdentityM(transform, 0);
        Matrix.rotateM(transform, 0, rotationX, 1f, 0f, 0f);
        Matrix.rotateM(transform, 0, rotationY, 0f, 1f, 0f);

        if (!Matrix.invertM(inverse, 0, transform, 0)) {
            return false;
        }

        Matrix.multiplyMV(modelDelta, 0, inverse, 0, screenDelta, 0);

        float[] points = source.clone();

        for (int vertex = 0; vertex < movedVertices.length; vertex++) {
            if (!movedVertices[vertex]) continue;

            int offset = vertex * 3;
            points[offset] += modelDelta[0];
            points[offset + 1] += modelDelta[1];
            points[offset + 2] += modelDelta[2];
        }

        float[] expanded =
            new float[current.triangleIndices.length * 3];

        for (int i = 0; i < current.triangleIndices.length; i++) {
            int from = current.triangleIndices[i] * 3;
            int to = i * 3;
            System.arraycopy(points, from, expanded, to, 3);
        }

        float[] normals = new float[expanded.length];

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

            float length = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (length > 0f) {
                nx /= length;
                ny /= length;
                nz /= length;
            }

            for (int j = 0; j < 3; j++) {
                int offset = i + j * 3;
                normals[offset] = nx;
                normals[offset + 1] = ny;
                normals[offset + 2] = nz;
            }
        }

        meshBuffers = new MeshBuffers(
            current,
            createBuffer(expanded),
            createBuffer(normals),
            createBuffer(points)
        );
        editableVertices = points;
        publishRenderFrameState();
        return true;
    }

    public void setFreeView() {
        orthographicView = false;
        rotationX = -15f;
        rotationY = 25f;
        panX = 0f;
        panY = 0f;
    }

    public boolean isOrthographicView() {
        return orthographicView;
    }

    public void pan(float dxPixels, float dyPixels) {
        if (!orthographicView || viewportHeight <= 0) return;

        float worldPerPixel =
            (2f * zoom * 0.41421356f) / viewportHeight;

        panX -= dxPixels * worldPerPixel;
        panY += dyPixels * worldPerPixel;
    }

    public void rotate(float dx, float dy) {
        if (orthographicView) return;

        rotationY += dx * 0.5f;
        rotationX = Math.max(
            -89f, Math.min(89f, rotationX + dy * 0.5f)
        );
    }

    public void zoom(float amount) {
        zoom = Math.max(1.5f, Math.min(12f, zoom + amount));
    }

    public void setWireframe(boolean enabled) {
        wireframe = enabled;
    }

    // 0 wireframe + vertex, 1 solid + vertex
    // 2 wireframe only, 3 solid only
    public void setDisplayMode(int mode) {
        int value = ((mode % 4) + 4) % 4;
        wireframe = value == 0 || value == 2;
        showVertices = value == 0 || value == 1;
    }

    public synchronized void setEditMode(boolean enabled) {
        editMode = enabled;
        selectedVertex = -1;
        selectedTriangle = -1;
        selectedVertices.clear();
        selectedTriangles.clear();
    }

    private int lastSelected(LinkedHashSet<Integer> selection) {
        int result = -1;
        for (int value : selection) result = value;
        return result;
    }

    public synchronized int getSelectedVertexCount() {
        return selectedVertices.size();
    }

    public synchronized int getSelectedTriangleCount() {
        return selectedTriangles.size();
    }


    public synchronized boolean createFaceFromSelectedVertices() {
        if (editableVertices == null || selectedVertices.size() < 3) {
            return false;
        }

        final ArrayList<Integer> order =
            new ArrayList<>(selectedVertices);

        final int vertexCount = editableVertices.length / 3;
        for (int id : order) {
            if (id < 0 || id >= vertexCount) return false;
        }

        final float[] center = new float[3];
        for (int id : order) {
            int i = id * 3;
            center[0] += editableVertices[i];
            center[1] += editableVertices[i + 1];
            center[2] += editableVertices[i + 2];
        }

        center[0] /= order.size();
        center[1] /= order.size();
        center[2] /= order.size();

        int first = order.get(0) * 3;
        final float[] u = {
            editableVertices[first] - center[0],
            editableVertices[first + 1] - center[1],
            editableVertices[first + 2] - center[2]
        };

        float uLength = (float) Math.sqrt(
            u[0] * u[0] + u[1] * u[1] + u[2] * u[2]
        );
        if (uLength < 0.00001f) return false;

        for (int i = 0; i < 3; i++) u[i] /= uLength;

        float[] normal = null;

        for (int n = 1; n < order.size(); n++) {
            int index = order.get(n) * 3;

            float x = editableVertices[index] - center[0];
            float y = editableVertices[index + 1] - center[1];
            float z = editableVertices[index + 2] - center[2];

            float nx = u[1] * z - u[2] * y;
            float ny = u[2] * x - u[0] * z;
            float nz = u[0] * y - u[1] * x;

            float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);

            if (length > 0.00001f) {
                normal = new float[] {
                    nx / length, ny / length, nz / length
                };
                break;
            }
        }

        if (normal == null) return false;

        final float[] v = {
            normal[1] * u[2] - normal[2] * u[1],
            normal[2] * u[0] - normal[0] * u[2],
            normal[0] * u[1] - normal[1] * u[0]
        };

        Collections.sort(order, new Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                int ia = a * 3;
                int ib = b * 3;

                float ax = editableVertices[ia] - center[0];
                float ay = editableVertices[ia + 1] - center[1];
                float az = editableVertices[ia + 2] - center[2];

                float bx = editableVertices[ib] - center[0];
                float by = editableVertices[ib + 1] - center[1];
                float bz = editableVertices[ib + 2] - center[2];

                double angleA = Math.atan2(
                    ax * v[0] + ay * v[1] + az * v[2],
                    ax * u[0] + ay * u[1] + az * u[2]
                );

                double angleB = Math.atan2(
                    bx * v[0] + by * v[1] + bz * v[2],
                    bx * u[0] + by * u[1] + bz * u[2]
                );

                return Double.compare(angleA, angleB);
            }
        });

        int[] oldIndices = model.triangleIndices;
        int[] newIndices = new int[
            oldIndices.length + (order.size() - 2) * 3
        ];

        System.arraycopy(
            oldIndices, 0, newIndices, 0, oldIndices.length
        );

        int out = oldIndices.length;
        int firstVertex = order.get(0);

        for (int i = 1; i < order.size() - 1; i++) {
            newIndices[out++] = firstVertex;
            newIndices[out++] = order.get(i);
            newIndices[out++] = order.get(i + 1);
        }

        saveUndoState();
        installMesh(editableVertices.clone(), newIndices);
        return true;
    }

    public void setView(String view) {
        if (view == null) return;

        panX = 0f;
        panY = 0f;

        switch (view.toUpperCase(java.util.Locale.ROOT)) {
            case "FRONT":
                orthographicView = true;
                rotationX = 0f;
                rotationY = 0f;
                break;
            case "BACK":
                orthographicView = true;
                rotationX = 0f;
                rotationY = 180f;
                break;
            case "LEFT":
                orthographicView = true;
                rotationX = 0f;
                rotationY = 90f;
                break;
            case "RIGHT":
                orthographicView = true;
                rotationX = 0f;
                rotationY = -90f;
                break;
            case "TOP":
                orthographicView = true;
                rotationX = 90f;
                rotationY = 0f;
                break;
            case "BOTTOM":
                orthographicView = true;
                rotationX = -90f;
                rotationY = 0f;
                break;
        }
    }

    public boolean isEditMode() {
        return editMode;
    }

    public int getSelectedTriangle() {
        return selectedTriangle;
    }

    public int getSelectedVertex() {
        return selectedVertex;
    }

    public synchronized int pickVertex(float screenX, float screenY) {
        ObjModel current = model;

        if (!editMode || current == null) return -1;

        float[] editable = editableVertices;
        if (editable == null) return -1;

        float[] p = new float[4];
        float[] clip = new float[4];

        int bestIndex = -1;
        float bestDistance = 30f * 30f;

        float[] localProjection = new float[16];
        float[] localView = new float[16];
        float[] localModel = new float[16];
        float[] localVP = new float[16];
        float[] localMVP = new float[16];

        float aspect = (float) viewportWidth /
            Math.max(viewportHeight, 1);

        if (orthographicView) {
            float halfHeight = zoom * 0.41421356f;

            Matrix.orthoM(
                localProjection, 0,
                -halfHeight * aspect,
                halfHeight * aspect,
                -halfHeight,
                halfHeight,
                0.1f, 100f
            );
        } else {
            Matrix.perspectiveM(
                localProjection, 0, 45f,
                aspect, 0.1f, 100f
            );
        }

        Matrix.setLookAtM(
            localView, 0,
            0f, 0f, zoom,
            0f, 0f, 0f,
            0f, 1f, 0f
        );
        Matrix.translateM(localView, 0, -panX, -panY, 0f);

        Matrix.setIdentityM(localModel, 0);
        Matrix.rotateM(localModel, 0, rotationX, 1f, 0f, 0f);
        Matrix.rotateM(localModel, 0, rotationY, 0f, 1f, 0f);

        Matrix.multiplyMM(localVP, 0, localView, 0, localModel, 0);
        Matrix.multiplyMM(
            localMVP, 0, localProjection, 0, localVP, 0
        );

        for (int i = 0; i < current.sourceVertexCount; i++) {

            int offset = i * 3;

            p[0] = editable[offset];
            p[1] = editable[offset + 1];
            p[2] = editable[offset + 2];
            p[3] = 1f;

            Matrix.multiplyMV(clip, 0, localMVP, 0, p, 0);

            if (clip[3] <= 0f) continue;

            float ndcX = clip[0] / clip[3];
            float ndcY = clip[1] / clip[3];
            float ndcZ = clip[2] / clip[3];

            if (ndcZ < -1f || ndcZ > 1f) continue;

            float x = (ndcX + 1f) * 0.5f * viewportWidth;
            float y = (1f - ndcY) * 0.5f * viewportHeight;

            float dx = x - screenX;
            float dy = y - screenY;
            float distance = dx * dx + dy * dy;

            if (distance < bestDistance) {
                bestDistance = distance;
                bestIndex = i;
            }
        }

        if (bestIndex < 0) return -1;

        if (selectedVertices.contains(bestIndex)) {
            selectedVertices.remove(bestIndex);
        } else {
            selectedVertices.add(bestIndex);
        }

        selectedVertex = lastSelected(selectedVertices);
        selectedTriangle = -1;
        selectedTriangles.clear();
        return selectedVertices.contains(bestIndex) ? bestIndex : -2;
    }

    public synchronized int pickTriangle(float screenX, float screenY) {
        ObjModel current = model;
        float[] editable = editableVertices;

        if (!editMode || current == null || editable == null ||
                viewportWidth <= 0 || viewportHeight <= 0) {
            return -1;
        }

        float[] projectionMatrix = new float[16];
        float[] viewMatrix = new float[16];
        float[] modelMatrix = new float[16];
        float[] vpMatrix = new float[16];
        float[] mvpMatrix = new float[16];
        float[] inverseMvp = new float[16];

        float aspect = (float) viewportWidth / viewportHeight;

        if (orthographicView) {
            float halfHeight = zoom * 0.41421356f;
            Matrix.orthoM(
                projectionMatrix, 0,
                -halfHeight * aspect, halfHeight * aspect,
                -halfHeight, halfHeight,
                0.1f, 100f
            );
        } else {
            Matrix.perspectiveM(
                projectionMatrix, 0, 45f, aspect, 0.1f, 100f
            );
        }

        Matrix.setLookAtM(
            viewMatrix, 0,
            0f, 0f, zoom,
            0f, 0f, 0f,
            0f, 1f, 0f
        );
        Matrix.translateM(viewMatrix, 0, -panX, -panY, 0f);

        Matrix.setIdentityM(modelMatrix, 0);
        Matrix.rotateM(modelMatrix, 0, rotationX, 1f, 0f, 0f);
        Matrix.rotateM(modelMatrix, 0, rotationY, 0f, 1f, 0f);

        Matrix.multiplyMM(vpMatrix, 0, viewMatrix, 0, modelMatrix, 0);
        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, vpMatrix, 0);

        if (!Matrix.invertM(inverseMvp, 0, mvpMatrix, 0)) {
            return -1;
        }

        float ndcX = 2f * screenX / viewportWidth - 1f;
        float ndcY = 1f - 2f * screenY / viewportHeight;

        float[] nearPoint = {ndcX, ndcY, -1f, 1f};
        float[] farPoint = {ndcX, ndcY, 1f, 1f};

        float[] nearWorld = new float[4];
        float[] farWorld = new float[4];

        Matrix.multiplyMV(nearWorld, 0, inverseMvp, 0, nearPoint, 0);
        Matrix.multiplyMV(farWorld, 0, inverseMvp, 0, farPoint, 0);

        if (Math.abs(nearWorld[3]) < 0.000001f ||
                Math.abs(farWorld[3]) < 0.000001f) {
            return -1;
        }

        float ox = nearWorld[0] / nearWorld[3];
        float oy = nearWorld[1] / nearWorld[3];
        float oz = nearWorld[2] / nearWorld[3];

        float dx = farWorld[0] / farWorld[3] - ox;
        float dy = farWorld[1] / farWorld[3] - oy;
        float dz = farWorld[2] / farWorld[3] - oz;

        int[] indices = current.triangleIndices;
        int bestTriangle = -1;
        float nearest = Float.MAX_VALUE;

        for (int i = 0; i + 2 < indices.length; i += 3) {
            int ia = indices[i] * 3;
            int ib = indices[i + 1] * 3;
            int ic = indices[i + 2] * 3;

            float distance = rayTriangle(
                ox, oy, oz, dx, dy, dz,
                editable[ia], editable[ia + 1], editable[ia + 2],
                editable[ib], editable[ib + 1], editable[ib + 2],
                editable[ic], editable[ic + 1], editable[ic + 2]
            );

            if (distance >= 0f && distance < nearest) {
                nearest = distance;
                bestTriangle = i / 3;
            }
        }

        if (bestTriangle < 0) return -1;

        if (selectedTriangles.contains(bestTriangle)) {
            selectedTriangles.remove(bestTriangle);
        } else {
            selectedTriangles.add(bestTriangle);
        }

        selectedTriangle = lastSelected(selectedTriangles);
        selectedVertex = -1;
        selectedVertices.clear();
        return selectedTriangles.contains(bestTriangle) ? bestTriangle : -2;
    }

    private static float rayTriangle(
            float ox, float oy, float oz,
            float dx, float dy, float dz,
            float ax, float ay, float az,
            float bx, float by, float bz,
            float cx, float cy, float cz) {

        float e1x = bx - ax;
        float e1y = by - ay;
        float e1z = bz - az;

        float e2x = cx - ax;
        float e2y = cy - ay;
        float e2z = cz - az;

        float px = dy * e2z - dz * e2y;
        float py = dz * e2x - dx * e2z;
        float pz = dx * e2y - dy * e2x;

        float det = e1x * px + e1y * py + e1z * pz;
        if (Math.abs(det) < 0.000001f) return -1f;

        float invDet = 1f / det;
        float tx = ox - ax;
        float ty = oy - ay;
        float tz = oz - az;

        float u = (tx * px + ty * py + tz * pz) * invDet;
        if (u < 0f || u > 1f) return -1f;

        float qx = ty * e1z - tz * e1y;
        float qy = tz * e1x - tx * e1z;
        float qz = tx * e1y - ty * e1x;

        float v = (dx * qx + dy * qy + dz * qz) * invDet;
        if (v < 0f || u + v > 1f) return -1f;

        float t = (e2x * qx + e2y * qy + e2z * qz) * invDet;
        return t >= 0f ? t : -1f;
    }

    public synchronized String getSelectedElementInfo() {
        ObjModel current = model;
        float[] editable = editableVertices;

        if (current == null || editable == null) return "No selection";

        int vertex = selectedVertex;

        if (vertex >= 0 && vertex < current.sourceVertexCount) {
            int o = vertex * 3;
            float x = editable[o] / current.scale + current.centerX;
            float y = editable[o + 1] / current.scale + current.centerY;
            float z = editable[o + 2] / current.scale + current.centerZ;

            return String.format(
                java.util.Locale.US,
                "Vertex %d | X: %.5f  Y: %.5f  Z: %.5f",
                vertex + 1, x, y, z
            );
        }

        int face = selectedTriangle;
        int[] indices = current.triangleIndices;

        if (face >= 0 && face * 3 + 2 < indices.length) {
            int a = indices[face * 3] * 3;
            int b = indices[face * 3 + 1] * 3;
            int c = indices[face * 3 + 2] * 3;

            float x = (editable[a] + editable[b] + editable[c]) /
                (3f * current.scale) + current.centerX;
            float y = (editable[a + 1] + editable[b + 1] + editable[c + 1]) /
                (3f * current.scale) + current.centerY;
            float z = (editable[a + 2] + editable[b + 2] + editable[c + 2]) /
                (3f * current.scale) + current.centerZ;

            return String.format(
                java.util.Locale.US,
                "Triangle %d | Center X: %.5f  Y: %.5f  Z: %.5f",
                face + 1, x, y, z
            );
        }

        return "No selection";
    }
}
