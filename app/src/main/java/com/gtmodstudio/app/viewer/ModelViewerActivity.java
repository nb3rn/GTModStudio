package com.gtmodstudio.app.viewer;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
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
import java.util.concurrent.atomic.AtomicLong;

import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import com.gtmodstudio.app.viewer.rage.Rsc7Resource;
import com.gtmodstudio.app.viewer.rage.YftModel;
import com.gtmodstudio.app.viewer.rage.YftParser;
import com.gtmodstudio.app.viewer.rage.YftModelConverter;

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
    private int selectionMode = 0; // 0 SELECT, 1 VERTEX, 2 POLYGON
    private float lastPinchDistance = 0f;
    private float lastPinchMidX = 0f;
    private float lastPinchMidY = 0f;
    private TextView hint;
    private TextView xyzReadout;
    private FrameLayout yftPanel;
    private LinearLayout yftMeshRows;
    private Button yftPanelToggle;
    private GizmoOverlay gizmoOverlay;
    private boolean vertexDragUndoSaved = false;
    private boolean triangleDragUndoSaved = false;
    private boolean vertexDragActive = false;
    private boolean triangleDragActive = false;
    private final AtomicLong yftLoadGeneration = new AtomicLong();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUI();
        loadSelectedProject();
    }

    private void refreshYftMeshPanel() {
        if (yftMeshRows == null || renderer == null) return;

        yftMeshRows.removeAllViews();

        TextView meshTitle = text("MESHES", 11, green);
        yftMeshRows.addView(meshTitle,
            new LinearLayout.LayoutParams(-1, dp(34)));

        int count = renderer.getYftMeshCount();

        for (int i = 0; i < count; i++) {
            final int meshIndex = i;

            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(dp(2), 0, dp(2), 0);

            CheckBox visible = new CheckBox(this);
            visible.setButtonTintList(
                android.content.res.ColorStateList.valueOf(green));
            visible.setText(String.format(Locale.US, "%02d", i + 1));
            visible.setTextColor(Color.WHITE);
            visible.setTextSize(11);
            visible.setChecked(renderer.isYftMeshVisible(i));
            visible.setEnabled(!renderer.isYftMeshDeleted(i));
            visible.setOnCheckedChangeListener((buttonView, checked) -> {
                if (renderer.setYftMeshVisible(meshIndex, checked)) {
                    refreshYftMeshPanel();
                    glView.requestRender();
                }
            });

            Button select = button("MESH " +
                String.format(Locale.US, "%02d", i + 1));
            select.setTextSize(10);
            select.setPadding(dp(2), 0, dp(2), 0);
            select.setOnClickListener(v -> {
                if (renderer.selectYftMesh(meshIndex)) {
                    hint.setText("Selected YFT mesh " + (meshIndex + 1));
                    refreshYftMeshPanel();
                    glView.requestRender();
                } else {
                    Toast.makeText(this, "Mesh is hidden or deleted.",
                        Toast.LENGTH_SHORT).show();
                }
            });

            row.addView(visible,
                new LinearLayout.LayoutParams(dp(58), dp(42)));
            row.addView(select,
                new LinearLayout.LayoutParams(0, dp(42), 1));
            yftMeshRows.addView(row,
                new LinearLayout.LayoutParams(-1, dp(42)));

            if (renderer.getSelectedYftMesh() == i) {
                row.setBackgroundColor(Color.rgb(35, 65, 75));
            }
        }

        int boneCount = renderer.getYftBoneCount();

        if (boneCount > 0) {
            TextView boneTitle = text("BONES", 11, green);
            yftMeshRows.addView(boneTitle,
                new LinearLayout.LayoutParams(-1, dp(38)));

            Button deleteBone = button("DELETE SELECTED BONE");
            deleteBone.setTextSize(10);
            yftMeshRows.addView(deleteBone,
                new LinearLayout.LayoutParams(-1, dp(42)));

            deleteBone.setOnClickListener(v -> {
                if (renderer.deleteSelectedYftBone()) {
                    refreshYftMeshPanel();
                    glView.requestRender();
                    hint.setText("Bone deleted for this viewer session only");
                } else {
                    Toast.makeText(this, "Select a visible bone first.",
                        Toast.LENGTH_SHORT).show();
                }
            });

            TextView boneMoveLabel =
                text("MOVE SELECTED BONE (STEP 0.05)", 9, green);
            yftMeshRows.addView(boneMoveLabel,
                new LinearLayout.LayoutParams(-1, dp(30)));

            for (int axis = 0; axis < 3; axis++) {
                final int axisIndex = axis;
                String axisName = axis == 0 ? "X" : axis == 1 ? "Y" : "Z";

                LinearLayout moveRow = new LinearLayout(this);
                moveRow.setGravity(Gravity.CENTER_VERTICAL);
                moveRow.setOrientation(LinearLayout.HORIZONTAL);

                Button minus = button(axisName + " -");
                minus.setTextSize(10);
                moveRow.addView(minus,
                    new LinearLayout.LayoutParams(0, dp(38), 1));

                Button plus = button(axisName + " +");
                plus.setTextSize(10);
                moveRow.addView(plus,
                    new LinearLayout.LayoutParams(0, dp(38), 1));

                minus.setOnClickListener(v -> {
                    float step = -0.05f;
                    if (renderer.moveSelectedYftBone(
                            axisIndex == 0 ? step : 0f,
                            axisIndex == 1 ? step : 0f,
                            axisIndex == 2 ? step : 0f)) {
                        glView.requestRender();
                        hint.setText("Bone moved " + axisName + " -0.05");
                    } else {
                        Toast.makeText(this, "Select a visible bone first.",
                            Toast.LENGTH_SHORT).show();
                    }
                });

                plus.setOnClickListener(v -> {
                    float step = 0.05f;
                    if (renderer.moveSelectedYftBone(
                            axisIndex == 0 ? step : 0f,
                            axisIndex == 1 ? step : 0f,
                            axisIndex == 2 ? step : 0f)) {
                        glView.requestRender();
                        hint.setText("Bone moved " + axisName + " +0.05");
                    } else {
                        Toast.makeText(this, "Select a visible bone first.",
                            Toast.LENGTH_SHORT).show();
                    }
                });

                yftMeshRows.addView(moveRow,
                    new LinearLayout.LayoutParams(-1, dp(38)));
            }

            for (int i = 0; i < boneCount; i++) {
                final int boneIndex = i;

                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(dp(2), 0, dp(2), 0);

                CheckBox visible = new CheckBox(this);
                visible.setButtonTintList(
                    android.content.res.ColorStateList.valueOf(green));
                visible.setText(String.format(Locale.US, "%02d", i));
                visible.setTextColor(Color.WHITE);
                visible.setTextSize(11);
                visible.setChecked(renderer.isYftBoneVisible(i));
                visible.setEnabled(!renderer.isYftBoneDeleted(i));
                visible.setOnCheckedChangeListener((buttonView, checked) -> {
                    if (renderer.setYftBoneVisible(boneIndex, checked)) {
                        refreshYftMeshPanel();
                        glView.requestRender();
                    }
                });

                String boneName = renderer.getYftBoneName(i);
                String parentName = renderer.getYftBoneParentName(i);

                Button select = button(boneName);
                select.setTextSize(10);
                select.setPadding(dp(2), 0, dp(2), 0);
                select.setOnClickListener(v -> {
                    if (renderer.selectYftBone(boneIndex)) {
                        hint.setText("Selected bone: " + boneName +
                            "  |  Parent: " + parentName);
                        refreshYftMeshPanel();
                        glView.requestRender();
                    } else {
                        Toast.makeText(this, "Bone is hidden or deleted.",
                            Toast.LENGTH_SHORT).show();
                    }
                });

                row.addView(visible,
                    new LinearLayout.LayoutParams(dp(58), dp(42)));
                row.addView(select,
                    new LinearLayout.LayoutParams(0, dp(42), 1));
                yftMeshRows.addView(row,
                    new LinearLayout.LayoutParams(-1, dp(42)));

                if (renderer.getSelectedYftBone() == i) {
                    row.setBackgroundColor(Color.rgb(35, 65, 75));
                }
            }
        } else {
            TextView noBones = text(
                "NO SKELETON / STATIC MODEL", 10, Color.LTGRAY);
            yftMeshRows.addView(noBones,
                new LinearLayout.LayoutParams(-1, dp(38)));
        }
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


    private class GizmoOverlay extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int activeAxis = -1;
        private float lastX, lastY;
        private float axisDX, axisDY;
        private float axisLengthSquared;

        GizmoOverlay() {
            super(ModelViewerActivity.this);
            setWillNotDraw(false);
        }

        private float[] data() {
            return renderer == null ? null : renderer.getGizmoScreenData();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);

            float[] d = data();
            if (d == null) return;

            drawAxis(canvas, d[0], d[1], d[2], d[3],
                Color.rgb(255, 65, 65), "X");
            drawAxis(canvas, d[0], d[1], d[4], d[5],
                Color.rgb(0, 230, 120), "Y");
            drawAxis(canvas, d[0], d[1], d[6], d[7],
                Color.rgb(55, 135, 255), "Z");

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(d[0], d[1], dp(5), paint);
        }

        private void drawAxis(Canvas canvas, float sx, float sy,
                              float ex, float ey, int color, String label) {
            paint.setColor(color);
            paint.setStrokeWidth(dp(4));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawLine(sx, sy, ex, ey, paint);

            float angle = (float)Math.atan2(ey - sy, ex - sx);
            float head = dp(10);
            Path arrow = new Path();
            arrow.moveTo(ex, ey);
            arrow.lineTo(
                ex - head * (float)Math.cos(angle - 0.5f),
                ey - head * (float)Math.sin(angle - 0.5f)
            );
            arrow.moveTo(ex, ey);
            arrow.lineTo(
                ex - head * (float)Math.cos(angle + 0.5f),
                ey - head * (float)Math.sin(angle + 0.5f)
            );
            canvas.drawPath(arrow, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setTextSize(dp(13));
            paint.setFakeBoldText(true);
            canvas.drawText(label, ex + dp(5), ey - dp(4), paint);
            paint.setFakeBoldText(false);
        }

        private float distanceToSegment(float px, float py,
                                        float ax, float ay,
                                        float bx, float by) {
            float dx = bx - ax;
            float dy = by - ay;
            float length = dx * dx + dy * dy;
            if (length <= 0.001f) {
                return (float)Math.hypot(px - ax, py - ay);
            }
            float t = ((px - ax) * dx + (py - ay) * dy) / length;
            t = Math.max(0f, Math.min(1f, t));
            return (float)Math.hypot(
                px - (ax + t * dx),
                py - (ay + t * dy)
            );
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX();
            float y = event.getY();

            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                float[] d = data();
                if (d == null) return false;

                float best = dp(25);
                int chosen = -1;
                for (int axis = 0; axis < 3; axis++) {
                    int i = 2 + axis * 2;
                    float distance = distanceToSegment(
                        x, y, d[0], d[1], d[i], d[i + 1]
                    );
                    if (distance < best) {
                        best = distance;
                        chosen = axis;
                    }
                }

                if (chosen < 0) return false;

                activeAxis = chosen;
                int i = 2 + chosen * 2;
                axisDX = d[i] - d[0];
                axisDY = d[i + 1] - d[1];
                axisLengthSquared =
                    axisDX * axisDX + axisDY * axisDY;
                lastX = x;
                lastY = y;
                return true;
            }

            if (event.getActionMasked() == MotionEvent.ACTION_MOVE &&
                    activeAxis >= 0) {
                float dx = x - lastX;
                float dy = y - lastY;

                // Recalculate the projected axis as the model moves.
                float[] current = data();
                if (current != null) {
                    int i = 2 + activeAxis * 2;
                    axisDX = current[i] - current[0];
                    axisDY = current[i + 1] - current[1];
                    axisLengthSquared =
                        axisDX * axisDX + axisDY * axisDY;

                    if (axisLengthSquared > 1f) {
                        float amount = (
                            dx * axisDX + dy * axisDY
                        ) / axisLengthSquared * 0.75f;

                        if (Float.isFinite(amount) &&
                                Math.abs(amount) > 0.00001f &&
                                renderer.moveModelAxis(activeAxis, amount)) {
                            xyzReadout.setText(
                                renderer.getModelPositionInfo()
                            );
                            glView.requestRender();
                            invalidate();
                        }
                    }
                }

                lastX = x;
                lastY = y;
                return true;
            }

            if (event.getActionMasked() == MotionEvent.ACTION_UP ||
                    event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                activeAxis = -1;
                return true;
            }

            return activeAxis >= 0;
        }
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

        gizmoOverlay = new GizmoOverlay();
        viewerFrame.addView(gizmoOverlay, glParams);

        Button toolsShow = button("TOOLS");
        toolsShow.setTextSize(10);
        toolsShow.setVisibility(View.GONE);
        FrameLayout.LayoutParams toolsShowParams =
            new FrameLayout.LayoutParams(
                -2, dp(42), Gravity.TOP | Gravity.LEFT
            );
        toolsShowParams.setMargins(dp(6), dp(6), 0, 0);
        viewerFrame.addView(toolsShow, toolsShowParams);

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

        yftPanelToggle = button("YFT LIST");
        yftPanelToggle.setTextSize(10);
        yftPanelToggle.setVisibility(View.GONE);

        FrameLayout.LayoutParams toggleParams =
            new FrameLayout.LayoutParams(
                -2, dp(40), Gravity.TOP | Gravity.RIGHT);
        toggleParams.setMargins(0, dp(52), dp(8), 0);
        viewerFrame.addView(yftPanelToggle, toggleParams);

        yftPanel = new FrameLayout(this);
        yftPanel.setBackgroundColor(Color.rgb(17, 27, 37));
        yftPanel.setVisibility(View.GONE);

        LinearLayout panelContent = new LinearLayout(this);
        panelContent.setOrientation(LinearLayout.VERTICAL);
        panelContent.setPadding(dp(7), dp(7), dp(7), dp(7));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);

        TextView panelTitle = text("YFT MESHES", 12, green);
        header.addView(panelTitle,
            new LinearLayout.LayoutParams(0, dp(38), 1));

        Button closePanel = button("X");
        closePanel.setTextSize(11);
        header.addView(closePanel,
            new LinearLayout.LayoutParams(dp(42), dp(38)));
        closePanel.setOnClickListener(
            v -> yftPanel.setVisibility(View.GONE));
        panelContent.addView(header);

        Button deleteMesh = button("DELETE SELECTED MESH");
        deleteMesh.setTextSize(10);
        panelContent.addView(deleteMesh,
            new LinearLayout.LayoutParams(-1, dp(42)));
        deleteMesh.setOnClickListener(v -> {
            if (renderer.deleteSelectedYftMesh()) {
                refreshYftMeshPanel();
                glView.requestRender();
                hint.setText("Mesh deleted for this viewer session only");
            } else {
                Toast.makeText(this, "Select a visible mesh first.",
                    Toast.LENGTH_SHORT).show();
            }
        });

        TextView moveLabel = text("MOVE SELECTED MESH  (STEP 0.05)", 9, green);
        moveLabel.setGravity(Gravity.CENTER);
        panelContent.addView(moveLabel,
            new LinearLayout.LayoutParams(-1, dp(30)));

        for (int axis = 0; axis < 3; axis++) {
            final int axisIndex = axis;
            LinearLayout moveRow = new LinearLayout(this);
            moveRow.setOrientation(LinearLayout.HORIZONTAL);

            String axisName = axis == 0 ? "X" : axis == 1 ? "Y" : "Z";
            TextView axisLabel = text(axisName, 11, Color.WHITE);
            axisLabel.setGravity(Gravity.CENTER);
            moveRow.addView(axisLabel,
                new LinearLayout.LayoutParams(dp(28), dp(38)));

            Button minus = button(axisName + " -");
            minus.setTextSize(10);
            moveRow.addView(minus,
                new LinearLayout.LayoutParams(0, dp(38), 1));

            Button plus = button(axisName + " +");
            plus.setTextSize(10);
            moveRow.addView(plus,
                new LinearLayout.LayoutParams(0, dp(38), 1));

            minus.setOnClickListener(v -> {
                float step = -0.05f;
                boolean moved = renderer.moveSelectedYftMesh(
                    axisIndex == 0 ? step : 0f,
                    axisIndex == 1 ? step : 0f,
                    axisIndex == 2 ? step : 0f
                );
                if (moved) {
                    glView.requestRender();
                    hint.setText("Moved mesh " + axisName + " -0.05");
                } else {
                    Toast.makeText(this, "Select a visible mesh first.",
                        Toast.LENGTH_SHORT).show();
                }
            });

            plus.setOnClickListener(v -> {
                float step = 0.05f;
                boolean moved = renderer.moveSelectedYftMesh(
                    axisIndex == 0 ? step : 0f,
                    axisIndex == 1 ? step : 0f,
                    axisIndex == 2 ? step : 0f
                );
                if (moved) {
                    glView.requestRender();
                    hint.setText("Moved mesh " + axisName + " +0.05");
                } else {
                    Toast.makeText(this, "Select a visible mesh first.",
                        Toast.LENGTH_SHORT).show();
                }
            });

            panelContent.addView(moveRow,
                new LinearLayout.LayoutParams(-1, dp(38)));
        }

        ScrollView meshScroll = new ScrollView(this);
        yftMeshRows = new LinearLayout(this);
        yftMeshRows.setOrientation(LinearLayout.VERTICAL);
        meshScroll.addView(yftMeshRows);
        panelContent.addView(meshScroll,
            new LinearLayout.LayoutParams(-1, 0, 1));

        yftPanel.addView(panelContent,
            new FrameLayout.LayoutParams(-1, -1));

        FrameLayout.LayoutParams panelParams =
            new FrameLayout.LayoutParams(
                dp(205), -1, Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        panelParams.setMargins(0, dp(4), dp(4), dp(4));
        viewerFrame.addView(yftPanel, panelParams);

        yftPanelToggle.setOnClickListener(v -> {
            boolean show = yftPanel.getVisibility() != View.VISIBLE;
            yftPanel.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) refreshYftMeshPanel();
        });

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

        final float[] menuStartX = {0f};
        meshLabel.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                menuStartX[0] = event.getX();
                return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                float dx = event.getX() - menuStartX[0];
                if (dx < -dp(40)) {
                    toolsScroll.setVisibility(View.GONE);
                    toolsShow.setVisibility(View.VISIBLE);
                }
                return true;
            }
            return true;
        });

        toolsShow.setOnClickListener(v -> {
            toolsScroll.setVisibility(View.VISIBLE);
            toolsShow.setVisibility(View.GONE);
        });
        toolbar.addView(meshLabel, new LinearLayout.LayoutParams(-1, dp(27)));

        addToolButton(toolbar, "SELECT", () -> {
            selectionMode = 0;
            editMode = true;
            renderer.setEditMode(true);
            hint.setText("SELECT • Choose a vertex or polygon without moving it");
        });

        addToolButton(toolbar, "VERTEX", () -> {
            selectionMode = 1;
            editMode = true;
            renderer.setEditMode(true);
            hint.setText("VERTEX • Select and move vertices");
        });

        addToolButton(toolbar, "POLYGON", () -> {
            selectionMode = 2;
            editMode = true;
            renderer.setEditMode(true);
            hint.setText("POLYGON • Select and move polygons");
        });

        addToolButton(toolbar, "EXTRUDE", this::runExtrude);
        addToolButton(toolbar, "BEVEL", this::runBevel);
        addToolButton(toolbar, "DELETE", () -> {
            if (renderer.deleteSelectedTriangle()) {
                hint.setText("Selected polygon deleted");
                updateXYZ();
                glView.requestRender();
            if (gizmoOverlay != null) gizmoOverlay.invalidate();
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

        LinearLayout bottomPanel = new LinearLayout(this);
        bottomPanel.setOrientation(LinearLayout.VERTICAL);
        bottomPanel.setBackgroundColor(bg);

        Button bottomShow = button("SHOW CONTROLS");
        bottomShow.setTextSize(11);
        bottomShow.setVisibility(View.GONE);

        TextView bottomHandle = text(
            "SWIPE DOWN  •  HIDE CONTROLS",
            10, green
        );
        bottomHandle.setBackgroundColor(Color.rgb(17, 27, 37));
        bottomPanel.addView(bottomHandle,
            new LinearLayout.LayoutParams(-1, dp(25)));

        final float[] bottomStartY = {0f};
        bottomHandle.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                bottomStartY[0] = event.getY();
                return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                float dy = event.getY() - bottomStartY[0];
                if (dy > dp(35)) {
                    bottomPanel.setVisibility(View.GONE);
                    bottomShow.setVisibility(View.VISIBLE);
                }
                return true;
            }
            return true;
        });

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
            if (gizmoOverlay != null) gizmoOverlay.invalidate();
        });

        Button edit = button("EDIT VERTEX");
        edit.setOnClickListener(v -> {
            editMode = !editMode;
            selectionMode = editMode ? 1 : 0;
            renderer.setEditMode(editMode);
            edit.setText(editMode ? "VIEW MODE" : "EDIT VERTEX");
            hint.setText(editMode
                ? "VERTEX • Select and move vertices"
                : "Drag to rotate  •  Pinch to zoom");
            glView.requestRender();
            if (gizmoOverlay != null) gizmoOverlay.invalidate();
        });


        Button resetOrigin = button("RESET 0");
        resetOrigin.setTextSize(11);
        resetOrigin.setOnClickListener(v -> {
            renderer.resetModelOrigin();
            xyzReadout.setText(renderer.getModelPositionInfo());
            hint.setText("Model position reset to origin (0, 0, 0)");
            glView.requestRender();
            if (gizmoOverlay != null) gizmoOverlay.invalidate();
            gizmoOverlay.invalidate();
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

        controls.addView(resetOrigin, new LinearLayout.LayoutParams(
            0, dp(55), 1
        ));

        bottomPanel.addView(controls);

        LinearLayout viewRow1 = new LinearLayout(this);
        viewRow1.setGravity(Gravity.CENTER);
        viewRow1.setOrientation(LinearLayout.HORIZONTAL);

        addViewButton(viewRow1, "FRONT");
        addViewButton(viewRow1, "BACK");
        addViewButton(viewRow1, "LEFT");

        bottomPanel.addView(viewRow1, new LinearLayout.LayoutParams(
            -1, dp(46)
        ));

        LinearLayout viewRow2 = new LinearLayout(this);
        viewRow2.setGravity(Gravity.CENTER);
        viewRow2.setOrientation(LinearLayout.HORIZONTAL);

        addViewButton(viewRow2, "RIGHT");
        addViewButton(viewRow2, "TOP");
        addViewButton(viewRow2, "BOTTOM");

        bottomPanel.addView(viewRow2, new LinearLayout.LayoutParams(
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
            if (gizmoOverlay != null) gizmoOverlay.invalidate();
        });
        freeRow.addView(freeView, new LinearLayout.LayoutParams(
            -1, dp(42)
        ));
        bottomPanel.addView(freeRow);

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
            if (gizmoOverlay != null) gizmoOverlay.invalidate();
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
            if (gizmoOverlay != null) gizmoOverlay.invalidate();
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
            if (gizmoOverlay != null) gizmoOverlay.invalidate();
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

        bottomPanel.addView(editRow, new LinearLayout.LayoutParams(
            -1, dp(46)
        ));

        hint = text(
            "Drag to rotate  •  Pinch to zoom",
            11, gray
        );

        bottomPanel.addView(hint, new LinearLayout.LayoutParams(
            -1, dp(38)
        ));


        root.addView(bottomPanel, new LinearLayout.LayoutParams(
            -1, -2
        ));

        bottomShow.setOnClickListener(v -> {
            bottomPanel.setVisibility(View.VISIBLE);
            bottomShow.setVisibility(View.GONE);
        });
        root.addView(bottomShow, new LinearLayout.LayoutParams(
            -1, dp(42)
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
                    if (selectionMode == 0) {
                        int selected = renderer.pickVertex(lastX, lastY);

                        if (selected >= 0 || selected == -2) {
                            hint.setText(renderer.getSelectedElementInfo());
                        } else {
                            int triangle = renderer.pickTriangle(lastX, lastY);
                            hint.setText(triangle >= -1
                                ? renderer.getSelectedElementInfo()
                                : "No element selected");
                        }

                    } else if (selectionMode == 1) {
                        int selected = renderer.pickVertex(lastX, lastY);

                        if (selected >= 0) {
                            vertexDragActive = true;
                            hint.setText(renderer.getSelectedElementInfo()
                                + " • Drag to move selected vertices");
                        } else if (selected == -2) {
                            hint.setText("Vertex selection cancelled");
                        } else {
                            hint.setText("No vertex found");
                        }

                    } else if (selectionMode == 2) {
                        int triangle = renderer.pickTriangle(lastX, lastY);

                        if (triangle >= 0) {
                            triangleDragActive = true;
                            hint.setText(renderer.getSelectedElementInfo()
                                + " • Drag to move selected polygons");
                        } else if (triangle == -2) {
                            hint.setText("Polygon selection cancelled");
                        } else {
                            hint.setText("No polygon found");
                        }
                    }

                    updateXYZ();
                    glView.requestRender();
                    if (gizmoOverlay != null) gizmoOverlay.invalidate();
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

                    if (editMode && selectionMode == 0) {
                        // SELECT mode: selection only, no geometry or camera movement.
                    } else if (editMode && selectionMode == 1 && vertexDragActive) {
                        if (!vertexDragUndoSaved &&
                                (Math.abs(dx) > 0.5f || Math.abs(dy) > 0.5f)) {
                            renderer.saveUndoState();
                            vertexDragUndoSaved = true;
                        }

                        renderer.moveSelectedVertexScreen(dx, dy);
                    } else if (editMode && selectionMode == 2 && triangleDragActive) {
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
            if (gizmoOverlay != null) gizmoOverlay.invalidate();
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
            if (gizmoOverlay != null) gizmoOverlay.invalidate();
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
            if (gizmoOverlay != null) gizmoOverlay.invalidate();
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
            if (gizmoOverlay != null) gizmoOverlay.invalidate();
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
            if (gizmoOverlay != null) gizmoOverlay.invalidate();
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
            if (gizmoOverlay != null) gizmoOverlay.invalidate();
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

            if (name == null || !isSupportedModel(name)) {
                Toast.makeText(this,
                    "Select an OBJ or YFT model file.",
                    Toast.LENGTH_LONG).show();
                return;
            }

            loadModel(uri, name);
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
                "No OBJ or YFT files found in this folder.",
                Toast.LENGTH_LONG).show();
            return;
        }

        if (models.size() == 1) {
            DocumentFile model = models.get(0);
            loadModel(model.getUri(), model.getName());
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
                loadModel(selected.getUri(), selected.getName());
            })
            .setNegativeButton("CANCEL", null)
            .show();
    }

    private boolean isSupportedModel(String name) {
        if (name == null) return false;

        String lower = name.toLowerCase(Locale.ROOT);

        return lower.endsWith(".obj") ||
                lower.endsWith(".yft");
    }


    private void loadModel(Uri uri, String name) {
        if (name == null) return;

        final long generation;
        synchronized (yftLoadGeneration) {
            generation = yftLoadGeneration.incrementAndGet();
        }

        if (name.toLowerCase(Locale.ROOT).endsWith(".yft")) {
            loadYft(uri, name, generation);
        } else {
            loadObj(uri, name, generation);
        }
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
                        isSupportedModel(name) &&
                        child.canRead()) {
                        output.add(child);
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }


    private void loadObj(
            Uri uri, String name, long generation) {

        fileName.setText("Loading " + name + "...");

        new Thread(() -> {
            try (InputStream input =
                    getContentResolver().openInputStream(uri)) {

                if (input == null) {
                    throw new java.io.IOException(
                        "Cannot open OBJ file.");
                }

                ObjModel model = ObjModel.load(input);

                if (generation != yftLoadGeneration.get()) return;

                ModelRenderer.PreparedObjModel prepared =
                    renderer.prepareObjModel(model);

                if (generation != yftLoadGeneration.get()) return;

                glView.queueEvent(() -> {
                    synchronized (yftLoadGeneration) {
                        if (generation != yftLoadGeneration.get()) return;
                        renderer.installPreparedObjModel(prepared);
                    }

                    runOnUiThread(() -> {
                        if (generation != yftLoadGeneration.get()) {
                            return;
                        }

                        glView.requestRender();

                        if (gizmoOverlay != null) {
                            gizmoOverlay.invalidate();
                        }

                        yftPanel.setVisibility(View.GONE);
                        yftPanelToggle.setVisibility(View.GONE);

                        fileName.setText(
                            name + "  •  " +
                            model.vertexCount + " vertices"
                        );

                        Toast.makeText(this,
                            "3D model loaded!",
                            Toast.LENGTH_SHORT).show();
                    });
                });

            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (generation != yftLoadGeneration.get()) {
                        return;
                    }

                    fileName.setText("Failed to load model");

                    Toast.makeText(this,
                        "OBJ error: " + e.getMessage(),
                        Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void loadYft(
            Uri uri, String name, long generation) {

        fileName.setText("Loading " + name + "...");

        new Thread(() -> {
            try (InputStream input =
                    getContentResolver().openInputStream(uri)) {

                if (input == null) {
                    throw new java.io.IOException(
                        "Cannot open YFT file.");
                }

                ByteArrayOutputStream output =
                        new ByteArrayOutputStream();

                byte[] buffer = new byte[8192];
                int count;

                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                }

                if (generation != yftLoadGeneration.get()) return;

                Rsc7Resource resource =
                    Rsc7Resource.parse(output.toByteArray());

                YftModel yft = YftParser.parseModel(resource);

                if (generation != yftLoadGeneration.get()) return;

                ModelRenderer.PreparedYftModel prepared =
                    renderer.prepareYftModel(yft);

                if (generation != yftLoadGeneration.get()) return;

                glView.queueEvent(() -> {
                    synchronized (yftLoadGeneration) {
                        if (generation != yftLoadGeneration.get()) return;
                        renderer.installPreparedYftModel(prepared);
                    }

                    runOnUiThread(() -> {
                        if (generation != yftLoadGeneration.get()) {
                            return;
                        }

                        glView.requestRender();

                        if (gizmoOverlay != null) {
                            gizmoOverlay.invalidate();
                        }

                        yftPanelToggle.setVisibility(View.VISIBLE);
                        refreshYftMeshPanel();

                        fileName.setText(
                            name + "  •  " +
                            yft.getMeshCount() + " meshes  •  " +
                            yft.getBoneCount() + " bones"
                        );

                        Toast.makeText(this,
                            "YFT model loaded!",
                            Toast.LENGTH_SHORT).show();
                    });
                });

            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (generation != yftLoadGeneration.get()) {
                        return;
                    }

                    fileName.setText("Failed to load YFT");

                    Toast.makeText(this,
                        "YFT error: " + e.getMessage(),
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
