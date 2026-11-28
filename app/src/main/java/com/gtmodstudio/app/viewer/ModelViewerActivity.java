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
import android.widget.ScrollView;
import android.widget.FrameLayout;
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
    private int displayMode = 1;
    private boolean editMode = false;
    private float lastPinchDistance = 0f;
    private float lastPinchMidX = 0f;
    private float lastPinchMidY = 0f;
    private TextView hint;
    private TextView xyzReadout;
    private boolean vertexDragUndoSaved = false;
    private boolean triangleDragUndoSaved = false;
    private boolean vertexDragActive = false;
    private boolean triangleDragActive = false;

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

        FrameLayout viewerFrame = new FrameLayout(this);
        FrameLayout.LayoutParams glParams = new FrameLayout.LayoutParams(
            -1, -1
        );
        viewerFrame.addView(glView, glParams);

        xyzReadout = text("X: --  Y: --  Z: --", 11, Color.WHITE);
        xyzReadout.setGravity(Gravity.CENTER);
        xyzReadout.setPadding(dp(10), dp(6), dp(10), dp(6));
        xyzReadout.setBackgroundColor(Color.argb(190, 8, 15, 22));

        FrameLayout.LayoutParams xyzParams =
            new FrameLayout.LayoutParams(
                -2, -2, Gravity.TOP | Gravity.RIGHT
            );
        xyzParams.setMargins(0, dp(8), dp(8), 0);
        viewerFrame.addView(xyzReadout, xyzParams);

        // Main workspace: vertical tool shelf on the left, 3D view on the right.
        LinearLayout workspace = new LinearLayout(this);
        workspace.setOrientation(LinearLayout.HORIZONTAL);

        ScrollView toolsScroll = new ScrollView(this);
        toolsScroll.setFillViewport(true);
        toolsScroll.setBackgroundColor(Color.rgb(17, 27, 37));

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.VERTICAL);
        toolbar.setPadding(dp(3), dp(5), dp(3), dp(5));

        TextView meshLabel = text("MESH", 10, green);
        toolbar.addView(meshLabel, new LinearLayout.LayoutParams(-1, dp(27)));

        addToolButton(toolbar, "SELECT", () -> {
            editMode = true;
            renderer.setEditMode(true);
            hint.setText("Tap a vertex or polygon to select it");
        });

        addToolButton(toolbar, "VERTEX", () -> {
            editMode = true;
            renderer.setEditMode(true);
            hint.setText("Vertex edit mode • Tap a green point");
        });

        addToolButton(toolbar, "POLYGON", () -> {
            editMode = true;
            renderer.setEditMode(true);
            hint.setText("Polygon edit mode • Tap a triangle");
        });

        addToolButton(toolbar, "EXTRUDE", this::runExtrude);
        addToolButton(toolbar, "BEVEL", this::runBevel);
        addToolButton(toolbar, "DELETE", () -> {
            if (renderer.deleteSelectedTriangle()) {
                hint.setText("Selected polygon deleted");
                updateXYZ();
                glView.requestRender();
            } else {
                Toast.makeText(this, "Select a polygon first.",
                    Toast.LENGTH_SHORT).show();
            }
        });

        TextView primitiveLabel = text("CREATE", 10, green);
        toolbar.addView(primitiveLabel,
            new LinearLayout.LayoutParams(-1, dp(27)));

        addToolButton(toolbar, "PRIMITIVE", this::showPrimitivePicker);
        addToolButton(toolbar, "FACE", this::runCreateFace);


        toolsScroll.addView(toolbar);
        workspace.addView(toolsScroll, new LinearLayout.LayoutParams(
            dp(86), -1
        ));

        workspace.addView(viewerFrame, new LinearLayout.LayoutParams(
            0, -1, 1
        ));

        root.addView(workspace, new LinearLayout.LayoutParams(
            -1, 0, 1
        ));

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        controls.setOrientation(LinearLayout.HORIZONTAL);

        Button open = button("LOAD PROJECT");
        open.setOnClickListener(v -> loadSelectedProject());

        String[] displayLabels = {
            "WIRE + VERTEX",
            "SOLID + VERTEX",
            "WIRE ONLY",
            "SOLID ONLY"
        };

        Button mode = button(displayLabels[displayMode]);
        renderer.setDisplayMode(displayMode);
        mode.setOnClickListener(v -> {
            displayMode = (displayMode + 1) % 4;
            renderer.setDisplayMode(displayMode);
            mode.setText(displayLabels[displayMode]);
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

        LinearLayout viewRow1 = new LinearLayout(this);
        viewRow1.setGravity(Gravity.CENTER);
        viewRow1.setOrientation(LinearLayout.HORIZONTAL);

        addViewButton(viewRow1, "FRONT");
        addViewButton(viewRow1, "BACK");
        addViewButton(viewRow1, "LEFT");

        root.addView(viewRow1, new LinearLayout.LayoutParams(
            -1, dp(46)
        ));

        LinearLayout viewRow2 = new LinearLayout(this);
        viewRow2.setGravity(Gravity.CENTER);
        viewRow2.setOrientation(LinearLayout.HORIZONTAL);

        addViewButton(viewRow2, "RIGHT");
        addViewButton(viewRow2, "TOP");
        addViewButton(viewRow2, "BOTTOM");

        root.addView(viewRow2, new LinearLayout.LayoutParams(
            -1, dp(46)
        ));

        LinearLayout freeRow = new LinearLayout(this);
        freeRow.setGravity(Gravity.CENTER);
        Button freeView = button("FREE VIEW");
        freeView.setTextSize(12);
        freeView.setOnClickListener(v -> {
            renderer.setFreeView();
            hint.setText("Free view • Drag to rotate • Pinch to zoom");
            glView.requestRender();
        });
        freeRow.addView(freeView, new LinearLayout.LayoutParams(
            -1, dp(42)
        ));
        root.addView(freeRow);

        LinearLayout editRow = new LinearLayout(this);
        editRow.setGravity(Gravity.CENTER);
        editRow.setOrientation(LinearLayout.HORIZONTAL);

        Button deleteVertex = button("DELETE VERTEX");
        deleteVertex.setTextSize(11);
        deleteVertex.setOnClickListener(v -> {
            if (!editMode) {
                Toast.makeText(this,
                    "Enable EDIT VERTEX first.",
                    Toast.LENGTH_SHORT).show();
                return;
            }

            if (renderer.deleteSelectedVertex()) {
                hint.setText("Vertex deleted");
                updateXYZ();
                glView.requestRender();
            } else {
                Toast.makeText(this,
                    "Select a vertex first. The last face cannot be deleted.",
                    Toast.LENGTH_SHORT).show();
            }
        });

        Button deleteTriangle = button("DELETE TRIANGLE");
        deleteTriangle.setTextSize(11);
        deleteTriangle.setOnClickListener(v -> {
            if (!editMode) {
                Toast.makeText(this,
                    "Enable EDIT VERTEX first.",
                    Toast.LENGTH_SHORT).show();
                return;
            }

            if (renderer.deleteSelectedTriangle()) {
                hint.setText("Triangle deleted");
                updateXYZ();
                glView.requestRender();
            } else {
                Toast.makeText(this,
                    "Select a triangle first. The last face cannot be deleted.",
                    Toast.LENGTH_SHORT).show();
            }
        });

        Button undoEdit = button("UNDO");
        undoEdit.setTextSize(11);
        undoEdit.setOnClickListener(v -> {
            if (renderer.undoLastEdit()) {
                hint.setText("Last edit restored");
                updateXYZ();
                glView.requestRender();
            } else {
                Toast.makeText(this,
                    "Nothing to undo.",
                    Toast.LENGTH_SHORT).show();
            }
        });

        editRow.addView(deleteVertex,
            new LinearLayout.LayoutParams(0, dp(46), 1));
        editRow.addView(deleteTriangle,
            new LinearLayout.LayoutParams(0, dp(46), 1));
        editRow.addView(undoEdit,
            new LinearLayout.LayoutParams(0, dp(46), 1));

        root.addView(editRow, new LinearLayout.LayoutParams(
            -1, dp(46)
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
                vertexDragUndoSaved = false;
                triangleDragUndoSaved = false;
                vertexDragActive = false;
                triangleDragActive = false;

                if (editMode) {
                    int selected = renderer.pickVertex(lastX, lastY);

                    if (selected >= 0) {
                        vertexDragActive = true;
                        hint.setText(
                            renderer.getSelectedElementInfo()
                            + " • Drag to move selected vertices"
                        );
                    } else if (selected == -2) {
                        hint.setText("Vertex selection cancelled");
                    } else {
                        int triangle = renderer.pickTriangle(lastX, lastY);

                        if (triangle >= 0) {
                            triangleDragActive = true;
                            hint.setText(
                                renderer.getSelectedElementInfo()
                                + " • Drag to move selected faces"
                            );
                        } else if (triangle == -2) {
                            hint.setText("Polygon selection cancelled");
                        } else {
                            hint.setText(
                                "No selection • Drag to rotate"
                            );
                        }
                    }

                    updateXYZ();
                    glView.requestRender();
                }

                return true;
            }

            if (action == MotionEvent.ACTION_POINTER_DOWN
                    && event.getPointerCount() >= 2) {
                float dx = event.getX(0) - event.getX(1);
                float dy = event.getY(0) - event.getY(1);
                lastPinchDistance = (float)Math.sqrt(dx * dx + dy * dy);
                lastPinchMidX = (event.getX(0) + event.getX(1)) * 0.5f;
                lastPinchMidY = (event.getY(0) + event.getY(1)) * 0.5f;
                return true;
            }

            if (action == MotionEvent.ACTION_MOVE) {
                if (event.getPointerCount() >= 2) {
                    float dx = event.getX(0) - event.getX(1);
                    float dy = event.getY(0) - event.getY(1);
                    float distance = (float)Math.sqrt(dx * dx + dy * dy);

                    float midX = (event.getX(0) + event.getX(1)) * 0.5f;
                    float midY = (event.getY(0) + event.getY(1)) * 0.5f;

                    if (lastPinchDistance > 0f) {
                        renderer.zoom(
                            (lastPinchDistance - distance) * 0.01f
                        );
                        if (renderer.isOrthographicView()) {
                            renderer.pan(
                                midX - lastPinchMidX,
                                midY - lastPinchMidY
                            );
                        }
                    }

                    lastPinchDistance = distance;
                    lastPinchMidX = midX;
                    lastPinchMidY = midY;
                } else {
                    float x = event.getX();
                    float y = event.getY();
                    float dx = x - lastX;
                    float dy = y - lastY;

                    if (editMode && vertexDragActive) {
                        if (!vertexDragUndoSaved &&
                                (Math.abs(dx) > 0.5f || Math.abs(dy) > 0.5f)) {
                            renderer.saveUndoState();
                            vertexDragUndoSaved = true;
                        }

                        renderer.moveSelectedVertexScreen(dx, dy);
                    } else if (editMode && triangleDragActive) {
                        if (!triangleDragUndoSaved &&
                                (Math.abs(dx) > 0.5f || Math.abs(dy) > 0.5f)) {
                            renderer.saveUndoState();
                            triangleDragUndoSaved = true;
                        }

                        renderer.moveSelectedTriangleScreen(dx, dy);
                    } else {
                        if (renderer.isOrthographicView()) {
                            renderer.pan(dx, dy);
                        } else {
                            renderer.rotate(dx, dy);
                        }
                    }

                    updateXYZ();
                    lastX = x;
                    lastY = y;
                }

                glView.requestRender();
                return true;
            }

            if (action == MotionEvent.ACTION_POINTER_UP) {
                int remainingPointer = event.getActionIndex() == 0 ? 1 : 0;

                if (remainingPointer < event.getPointerCount()) {
                    lastX = event.getX(remainingPointer);
                    lastY = event.getY(remainingPointer);
                }

                lastPinchDistance = 0f;
                lastPinchMidX = 0f;
                lastPinchMidY = 0f;
                vertexDragUndoSaved = false;
                triangleDragUndoSaved = false;
            }

            if (action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                lastPinchDistance = 0f;
                lastPinchMidX = 0f;
                lastPinchMidY = 0f;
                vertexDragUndoSaved = false;
                triangleDragUndoSaved = false;
            }

            return true;
        });
    }


    private void addToolButton(
            LinearLayout parent, String label, Runnable action) {
        Button b = button(label);
        b.setTextSize(9);
        b.setPadding(dp(1), 0, dp(1), 0);
        b.setMinHeight(dp(42));
        b.setOnClickListener(v -> action.run());

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            -1, dp(43)
        );
        lp.setMargins(0, dp(2), 0, dp(2));
        parent.addView(b, lp);
    }

    private void showPrimitivePicker() {
        String[] names = {
            "Cube", "Cylinder", "Sphere",
            "Cone", "Tube", "Torus"
        };

        new AlertDialog.Builder(this)
            .setTitle("CREATE PRIMITIVE")
            .setItems(names, (dialog, which) -> {
                String[] types = {
                    "CUBE", "CYLINDER", "SPHERE",
                    "CONE", "TUBE", "TORUS"
                };

                if (renderer.addPrimitive(types[which])) {
                    hint.setText(names[which] + " created");
                    updateXYZ();
                    glView.requestRender();
                } else {
                    Toast.makeText(this, "Cannot create primitive.",
                        Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("CANCEL", null)
            .show();
    }

    private void runCreateFace() {
        if (renderer.createFaceFromSelectedVertices()) {
            hint.setText("Face created from selected vertices");
            updateXYZ();
            glView.requestRender();
        } else {
            Toast.makeText(this,
                "Select at least 3 vertices first.",
                Toast.LENGTH_SHORT).show();
        }
    }

    private void runExtrude() {
        if (renderer.extrudeSelectedTriangle(0.25f)) {
            hint.setText("Polygon extruded");
            updateXYZ();
            glView.requestRender();
        } else {
            Toast.makeText(this,
                "Select a polygon first using EDIT mode.",
                Toast.LENGTH_SHORT).show();
        }
    }

    private void runBevel() {
        if (renderer.bevelSelectedTriangle(0.20f)) {
            hint.setText("Polygon bevel applied");
            updateXYZ();
            glView.requestRender();
        } else {
            Toast.makeText(this,
                "Select a polygon first using EDIT mode.",
                Toast.LENGTH_SHORT).show();
        }
    }

    private void updateXYZ() {
        if (xyzReadout == null || renderer == null) return;
        xyzReadout.setText(renderer.getSelectedElementInfo());
    }

    private void addViewButton(LinearLayout parent, String viewName) {
        Button b = button(viewName);
        b.setTextSize(11);

        b.setOnClickListener(v -> {
            renderer.setView(viewName);
            glView.requestRender();
        });

        parent.addView(b, new LinearLayout.LayoutParams(
            0, dp(46), 1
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
