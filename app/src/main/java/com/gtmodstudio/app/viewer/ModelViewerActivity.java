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
import android.app.AlertDialog;
import androidx.documentfile.provider.DocumentFile;
import com.gtmodstudio.app.ProjectSession;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import java.io.InputStream;

public class ModelViewerActivity extends Activity {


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
        loadSelectedProject();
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

        Button open = button("LOAD PROJECT");
        open.setOnClickListener(v -> loadSelectedProject());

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

    private void loadSelectedProject() {
        Uri uri = ProjectSession.getUri(this);

        if (uri == null) {
            Toast.makeText(this,
                "Select a file or folder from the main menu first.",
                Toast.LENGTH_LONG).show();
            return;
        }

        if (!ProjectSession.isFolder(this)) {
            String name = ProjectSession.getName(this);

            if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".obj")) {
                Toast.makeText(this,
                    "The selected file is not an OBJ model.",
                    Toast.LENGTH_LONG).show();
                return;
            }

            loadObj(uri, name);
            return;
        }

        DocumentFile folder = DocumentFile.fromTreeUri(this, uri);

        if (folder == null || !folder.canRead()) {
            Toast.makeText(this,
                "Cannot access the selected folder.",
                Toast.LENGTH_LONG).show();
            return;
        }

        List<DocumentFile> models = new ArrayList<>();
        findObjFiles(folder, models, 0);

        if (models.isEmpty()) {
            Toast.makeText(this,
                "No OBJ files found in this folder.",
                Toast.LENGTH_LONG).show();
            return;
        }

        if (models.size() == 1) {
            DocumentFile model = models.get(0);
            loadObj(model.getUri(), model.getName());
            return;
        }

        String[] names = new String[models.size()];

        for (int i = 0; i < models.size(); i++) {
            names[i] = models.get(i).getName();
        }

        new AlertDialog.Builder(this)
            .setTitle("SELECT 3D MODEL")
            .setItems(names, (dialog, which) -> {
                DocumentFile selected = models.get(which);
                loadObj(selected.getUri(), selected.getName());
            })
            .setNegativeButton("CANCEL", null)
            .show();
    }

    private void findObjFiles(
            DocumentFile directory,
            List<DocumentFile> output,
            int depth) {

        if (depth > 8) return;

        try {
            for (DocumentFile child : directory.listFiles()) {
                if (child.isDirectory()) {
                    findObjFiles(child, output, depth + 1);
                } else {
                    String name = child.getName();

                    if (name != null &&
                        name.toLowerCase(Locale.ROOT).endsWith(".obj") &&
                        child.canRead()) {
                        output.add(child);
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void loadObj(Uri uri, String name) {
        fileName.setText("Loading " + name + "...");

        new Thread(() -> {
            try (InputStream input =
                    getContentResolver().openInputStream(uri)) {

                if (input == null) {
                    throw new java.io.IOException("Cannot open OBJ file.");
                }

                ObjModel model = ObjModel.load(input);
                renderer.setModel(model);

                runOnUiThread(() -> {
                    glView.requestRender();

                    fileName.setText(
                        name + "  •  " + model.vertexCount + " vertices"
                    );

                    Toast.makeText(this,
                        "3D model loaded!",
                        Toast.LENGTH_SHORT).show();
                });

            } catch (Exception e) {
                runOnUiThread(() -> {
                    fileName.setText("Failed to load model");

                    Toast.makeText(this,
                        "OBJ error: " + e.getMessage(),
                        Toast.LENGTH_LONG).show();
                });
            }
        }).start();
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
