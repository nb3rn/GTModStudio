package com.gtmodstudio.app.viewer;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.opengl.GLSurfaceView;
import android.widget.Toast;

import java.io.InputStream;

public class ModelViewerActivity extends Activity {

    private static final int PICK_OBJ = 301;

    private int bg = Color.rgb(12, 19, 27);
    private int green = Color.rgb(0, 220, 165);
    private int gray = Color.rgb(165, 180, 190);

    private GLSurfaceView glView;
    private ModelRenderer renderer;
    private TextView fileName;
    private float lastX, lastY;
    private boolean wireframe = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUI();
    }

    private int dp(float value) {
        return (int)(value * getResources()
            .getDisplayMetrics().density);
    }

    private TextView text(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        return b;
    }

    private void buildUI() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(14), dp(14), dp(12));
        root.setBackgroundColor(bg);

        TextView title = text("3D MODEL VIEWER", 20, Color.WHITE);
        root.addView(title, new LinearLayout.LayoutParams(
            -1, dp(48)
        ));

        fileName = text("No OBJ model loaded", 12, gray);
        root.addView(fileName, new LinearLayout.LayoutParams(
            -1, dp(35)
        ));

        glView = new GLSurfaceView(this);
        glView.setEGLContextClientVersion(2);
        glView.setPreserveEGLContextOnPause(true);

        renderer = new ModelRenderer();
        glView.setRenderer(renderer);

        root.addView(glView, new LinearLayout.LayoutParams(
            -1, 0, 1
        ));

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        controls.setOrientation(LinearLayout.HORIZONTAL);

        Button open = button("OPEN OBJ");
        open.setOnClickListener(v -> openObj());

        Button mode = button("WIREFRAME");
        mode.setOnClickListener(v -> {
            wireframe = !wireframe;
            if (renderer != null) {
                renderer.setWireframe(wireframe);
            }
            mode.setText(wireframe ? "SOLID" : "WIREFRAME");
        });

        controls.addView(open, new LinearLayout.LayoutParams(
            0, dp(55), 1
        ));

        controls.addView(mode, new LinearLayout.LayoutParams(
            0, dp(55), 1
        ));

        root.addView(controls);

        TextView hint = text(
            "Drag to rotate  •  Pinch to zoom",
            11, gray
        );

        root.addView(hint, new LinearLayout.LayoutParams(
            -1, dp(38)
        ));

        setContentView(root);

        glView.setOnTouchListener((v, event) -> {
            if (renderer == null) return true;

            if (event.getPointerCount() == 1) {
                if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    float x = event.getX();
                    float y = event.getY();

                    renderer.rotate(x - lastX, y - lastY);

                    lastX = x;
                    lastY = y;
                }

                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    lastX = event.getX();
                    lastY = event.getY();
                }
            }

            if (event.getPointerCount() == 2) {
                if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    float dx = event.getX(0) - event.getX(1);
                    float dy = event.getY(0) - event.getY(1);

                    float distance = (float)Math.sqrt(
                        dx * dx + dy * dy
                    );

                    renderer.zoom((500f - distance) * 0.001f);
                }
            }

            return true;
        });
    }

    private void openObj() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, PICK_OBJ);
    }

    @Override
    protected void onActivityResult(
        int requestCode, int resultCode, Intent data
    ) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == PICK_OBJ &&
            resultCode == RESULT_OK &&
            data != null) {

            Uri uri = data.getData();

            if (uri == null) return;

            try {
                getContentResolver().takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                );

                InputStream input =
                    getContentResolver().openInputStream(uri);

                ObjModel model = ObjModel.load(input);

                if (input != null) input.close();

                renderer.setModel(model);
                glView.requestRender();

                fileName.setText(
                    uri.getLastPathSegment() +
                    "  •  " + model.vertexCount + " vertices"
                );

                Toast.makeText(
                    this, "3D model loaded!",
                    Toast.LENGTH_SHORT
                ).show();

            } catch (Exception e) {
                Toast.makeText(
                    this,
                    "OBJ error: " + e.getMessage(),
                    Toast.LENGTH_LONG
                ).show();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (glView != null) glView.onResume();
    }

    @Override
    protected void onPause() {
        if (glView != null) glView.onPause();
        super.onPause();
    }

}
