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
    private boolean editMode = false;
    private float lastPinchDistance = 0f;
    private TextView hint;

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
            renderer.setWireframe(wireframe);
            mode.setText(wireframe ? "SOLID" : "WIREFRAME");
            glView.requestRender();
        });

        Button edit = button("EDIT VERTEX");
        edit.setOnClickListener(v -> {
            editMode = !editMode;
            renderer.setEditMode(editMode);
            edit.setText(editMode ? "VIEW MODE" : "EDIT VERTEX");
            hint.setText(editMode
                ? "Tap a green point to select a vertex"
                : "Drag to rotate  •  Pinch to zoom");
            glView.requestRender();
        });

        controls.addView(open, new LinearLayout.LayoutParams(
            0, dp(55), 1
        ));

        controls.addView(mode, new LinearLayout.LayoutParams(
            0, dp(55), 1
        ));

        controls.addView(edit, new LinearLayout.LayoutParams(
            0, dp(55), 1
        ));

        root.addView(controls);

        LinearLayout moveRow1 = new LinearLayout(this);
        moveRow1.setGravity(Gravity.CENTER);
        moveRow1.setOrientation(LinearLayout.HORIZONTAL);

        addMoveButton(moveRow1, "X-", -1f, 0f, 0f);
        addMoveButton(moveRow1, "X+", 1f, 0f, 0f);
        addMoveButton(moveRow1, "Y-", 0f, -1f, 0f);

        root.addView(moveRow1, new LinearLayout.LayoutParams(
            -1, dp(48)
        ));

        LinearLayout moveRow2 = new LinearLayout(this);
        moveRow2.setGravity(Gravity.CENTER);
        moveRow2.setOrientation(LinearLayout.HORIZONTAL);

        addMoveButton(moveRow2, "Y+", 0f, 1f, 0f);
        addMoveButton(moveRow2, "Z-", 0f, 0f, -1f);
        addMoveButton(moveRow2, "Z+", 0f, 0f, 1f);

        root.addView(moveRow2, new LinearLayout.LayoutParams(
            -1, dp(48)
        ));

        hint = text(
            "Drag to rotate  •  Pinch to zoom",
            11, gray
        );

        root.addView(hint, new LinearLayout.LayoutParams(
            -1, dp(38)
        ));

        setContentView(root);

        glView.setOnTouchListener((v, event) -> {
            if (renderer == null) return true;

            int action = event.getActionMasked();

            if (action == MotionEvent.ACTION_DOWN) {
                lastX = event.getX();
                lastY = event.getY();

                if (editMode) {
                    int selected = renderer.pickVertex(
                        event.getX(), event.getY()
                    );

                    glView.requestRender();

                    if (selected >= 0) {
                        hint.setText(
                            "Selected vertex: " + (selected + 1)
                            + "  •  Use X/Y/Z to move"
                        );
                    } else {
                        hint.setText("No vertex selected");
                    }
                }

                return true;
            }

            if (action == MotionEvent.ACTION_POINTER_DOWN
                    && event.getPointerCount() >= 2) {
                float dx = event.getX(0) - event.getX(1);
                float dy = event.getY(0) - event.getY(1);
                lastPinchDistance = (float)Math.sqrt(dx * dx + dy * dy);
                return true;
            }

            if (action == MotionEvent.ACTION_MOVE) {
                if (event.getPointerCount() >= 2) {
                    float dx = event.getX(0) - event.getX(1);
                    float dy = event.getY(0) - event.getY(1);
                    float distance = (float)Math.sqrt(dx * dx + dy * dy);

                    if (lastPinchDistance > 0f) {
                        renderer.zoom(
                            (lastPinchDistance - distance) * 0.01f
                        );
                    }

                    lastPinchDistance = distance;

                } else if (!editMode) {
                    float x = event.getX();
                    float y = event.getY();

                    renderer.rotate(x - lastX, y - lastY);

                    lastX = x;
                    lastY = y;
                }

                glView.requestRender();
                return true;
            }

            if (action == MotionEvent.ACTION_POINTER_UP
                    || action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                lastPinchDistance = 0f;
            }

            return true;
        });
    }

    private void addMoveButton(
            LinearLayout parent,
            String label,
            float dx, float dy, float dz) {

        Button b = button(label);
        b.setTextSize(12);

        b.setOnClickListener(v -> {
            if (!editMode) {
                Toast.makeText(this,
                    "Enable EDIT VERTEX first.",
                    Toast.LENGTH_SHORT).show();
                return;
            }

            if (renderer.moveSelectedVertex(
                    dx * 0.05f,
                    dy * 0.05f,
                    dz * 0.05f)) {

                glView.requestRender();
                hint.setText(
                    "Vertex " + (renderer.getSelectedVertex() + 1)
                    + " moved"
                );

            } else {
                Toast.makeText(this,
                    "Select a vertex first.",
                    Toast.LENGTH_SHORT).show();
            }
        });

        parent.addView(b, new LinearLayout.LayoutParams(
            0, dp(48), 1
        ));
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
