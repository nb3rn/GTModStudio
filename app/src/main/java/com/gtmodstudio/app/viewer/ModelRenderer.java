package com.gtmodstudio.app.viewer;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class ModelRenderer implements GLSurfaceView.Renderer {

    private volatile ObjModel model;
    private volatile FloatBuffer vertexBuffer;
    private volatile FloatBuffer normalBuffer;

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

    private final String vertexShader =
        "uniform mat4 uMVP;" +
        "attribute vec3 aPosition;" +
        "attribute vec3 aNormal;" +
        "varying vec3 vNormal;" +
        "void main() {" +
        "vNormal = aNormal;" +
        "gl_Position = uMVP * vec4(aPosition, 1.0);" +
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

    public void setModel(ObjModel newModel) {
        if (newModel == null) return;

        FloatBuffer vertices = createBuffer(newModel.vertices);
        FloatBuffer normals = createBuffer(newModel.normals);

        model = newModel;
        vertexBuffer = vertices;
        normalBuffer = normals;

        rotationX = -15f;
        rotationY = 25f;
        zoom = 4f;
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
        GLES20.glViewport(0, 0, width, height);

        Matrix.perspectiveM(
            projection, 0, 45f,
            (float) width / Math.max(height, 1),
            0.1f, 100f
        );
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        GLES20.glClear(
            GLES20.GL_COLOR_BUFFER_BIT |
            GLES20.GL_DEPTH_BUFFER_BIT
        );

        ObjModel currentModel = model;
        FloatBuffer vertices = vertexBuffer;
        FloatBuffer normals = normalBuffer;

        if (currentModel == null || vertices == null || normals == null) {
            return;
        }

        GLES20.glUseProgram(program);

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

        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvp, 0);
        GLES20.glUniform4f(colorHandle, 0.72f, 0.82f, 0.9f, 1f);
        GLES20.glUniform3f(lightHandle, -0.4f, 0.7f, 1f);

        vertices.position(0);
        normals.position(0);

        GLES20.glEnableVertexAttribArray(positionHandle);
        GLES20.glVertexAttribPointer(
            positionHandle, 3, GLES20.GL_FLOAT,
            false, 0, vertices
        );

        GLES20.glEnableVertexAttribArray(normalHandle);
        GLES20.glVertexAttribPointer(
            normalHandle, 3, GLES20.GL_FLOAT,
            false, 0, normals
        );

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

        GLES20.glDisableVertexAttribArray(positionHandle);
        GLES20.glDisableVertexAttribArray(normalHandle);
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
}
