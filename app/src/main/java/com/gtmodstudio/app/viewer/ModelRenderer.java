package com.gtmodstudio.app.viewer;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayDeque;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class ModelRenderer implements GLSurfaceView.Renderer {

    private volatile ObjModel model;
    private volatile float[] editableVertices;
    private volatile MeshBuffers meshBuffers;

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

    private final ArrayDeque<MeshSnapshot> undoStack =
        new ArrayDeque<>();

    private int program;
    private int positionHandle, normalHandle;
    private int mvpHandle, colorHandle, lightHandle;

    private final float[] projection = new float[16];
    private final float[] view = new float[16];
    private final float[] modelMatrix = new float[16];
    private final float[] vp = new float[16];
    private final float[] mvp = new float[16];

    private volatile float rotationX = -15f;
    private volatile float rotationY = 25f;
    private volatile float zoom = 4f;
    private volatile boolean wireframe = false;
    private volatile boolean editMode = false;
    private volatile int selectedVertex = -1;

    private volatile int viewportWidth = 1;
    private volatile int viewportHeight = 1;

    private final String vertexShader =
        "uniform mat4 uMVP;" +
        "attribute vec3 aPosition;" +
        "attribute vec3 aNormal;" +
        "varying vec3 vNormal;" +
        "void main() {" +
        "vNormal = aNormal;" +
        "gl_Position = uMVP * vec4(aPosition, 1.0);" +
        "gl_PointSize = 18.0;" +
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

    public synchronized void setModel(ObjModel newModel) {
        if (newModel == null) return;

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
        selectedVertex = -1;
        undoStack.clear();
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
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        viewportWidth = Math.max(width, 1);
        viewportHeight = Math.max(height, 1);

        GLES20.glViewport(0, 0, width, height);

        Matrix.perspectiveM(
            projection, 0, 45f,
            (float) width / Math.max(height, 1),
            0.1f, 100f
        );
    }

    private void updateMatrices() {
        Matrix.setLookAtM(
            view, 0,
            0f, 0f, zoom,
            0f, 0f, 0f,
            0f, 1f, 0f
        );

        Matrix.setIdentityM(modelMatrix, 0);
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

        MeshBuffers mesh = meshBuffers;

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

        // Display editable source vertices above the model surface.
        if (editMode && points != null) {
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            GLES20.glDisableVertexAttribArray(normalHandle);
            GLES20.glVertexAttrib3f(normalHandle, 0f, 0f, 1f);

            GLES20.glUniform4f(colorHandle, 0f, 0.9f, 0.55f, 1f);

            points.position(0);

            GLES20.glVertexAttribPointer(
                positionHandle, 3, GLES20.GL_FLOAT,
                false, 0, points
            );

            GLES20.glDrawArrays(
                GLES20.GL_POINTS, 0, currentModel.sourceVertexCount
            );

            // Selected vertex is red.
            int selected = selectedVertex;

            if (selected >= 0 &&
                selected < currentModel.sourceVertexCount) {

                GLES20.glUniform4f(
                    colorHandle, 1f, 0.12f, 0.12f, 1f
                );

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

        int selected = selectedVertex;

        if (current == null || points == null ||
            selected < 0 || selected >= current.sourceVertexCount) {
            return false;
        }

        int offset = selected * 3;

        points[offset] += dx;
        points[offset + 1] += dy;
        points[offset + 2] += dz;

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

    public void rotate(float dx, float dy) {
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

    public void setEditMode(boolean enabled) {
        editMode = enabled;
        selectedVertex = -1;
    }

    public void setView(String view) {
        if (view == null) return;

        switch (view.toUpperCase(java.util.Locale.ROOT)) {
            case "FRONT":
                rotationX = 0f;
                rotationY = 0f;
                break;
            case "BACK":
                rotationX = 0f;
                rotationY = 180f;
                break;
            case "LEFT":
                rotationX = 0f;
                rotationY = 90f;
                break;
            case "RIGHT":
                rotationX = 0f;
                rotationY = -90f;
                break;
            case "TOP":
                rotationX = 89f;
                rotationY = 0f;
                break;
            case "BOTTOM":
                rotationX = -89f;
                rotationY = 0f;
                break;
        }
    }

    public boolean isEditMode() {
        return editMode;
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

        Matrix.perspectiveM(
            localProjection, 0, 45f,
            (float) viewportWidth / Math.max(viewportHeight, 1),
            0.1f, 100f
        );

        Matrix.setLookAtM(
            localView, 0,
            0f, 0f, zoom,
            0f, 0f, 0f,
            0f, 1f, 0f
        );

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

        selectedVertex = bestIndex;
        return bestIndex;
    }
}
