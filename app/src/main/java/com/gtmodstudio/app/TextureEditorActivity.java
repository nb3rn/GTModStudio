package com.gtmodstudio.app;

import android.app.Activity;
import android.app.AlertDialog;
import androidx.documentfile.provider.DocumentFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.GestureDetector;
import android.widget.*;

import java.io.InputStream;
import java.io.OutputStream;

public class TextureEditorActivity extends Activity {

    static class CheckerboardDrawable extends Drawable {
        private final Paint paint = new Paint();
        private final int cellSize;

        CheckerboardDrawable(int size) {
            cellSize = Math.max(4, size);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect bounds = getBounds();
            int right = bounds.right;
            int bottom = bounds.bottom;

            for (int y = bounds.top; y < bottom; y += cellSize) {
                for (int x = bounds.left; x < right; x += cellSize) {
                    boolean light =
                        ((x - bounds.left) / cellSize +
                         (y - bounds.top) / cellSize) % 2 == 0;

                    paint.setColor(light
                        ? Color.rgb(75, 85, 95)
                        : Color.rgb(42, 50, 60));

                    canvas.drawRect(
                        x, y,
                        Math.min(x + cellSize, right),
                        Math.min(y + cellSize, bottom),
                        paint
                    );
                }
            }
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(
            android.graphics.ColorFilter filter) {
            paint.setColorFilter(filter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }

    private static final int IMPORT = 200;
    private static final int SAVE = 201;

    private final int bg = Color.rgb(12,19,27);
    private final int panel = Color.rgb(25,36,47);
    private final int green = Color.rgb(0,220,165);

    private Bitmap bitmap;
    private ImageView image;
    private TextView empty, info;
    private float zoom = 1f;
    private int rotation = 0;
    private final Matrix imageMatrix = new Matrix();
    private ScaleGestureDetector scaleDetector;
    private GestureDetector gestureDetector;
    private float lastX, lastY;
    private float baseScale = 1f;
    private Bitmap undoBitmap;
    private boolean cutMode = false;
    private int tolerance = 35;
    private Button cutButton;

    int dp(float v) {
        return (int)(v * getResources().getDisplayMetrics().density);
    }

    GradientDrawable shape(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(14));
        return d;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        buildUI();
        loadSelectedProject();
    }

    void buildUI() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16),dp(16),dp(16),dp(12));
        root.setBackgroundColor(bg);

        TextView title = new TextView(this);
        title.setText("TEXTURE EDITOR");
        title.setTextColor(Color.WHITE);
        title.setTextSize(21);
        title.setTypeface(null,1);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Import • Replace • Preview • Save As");
        subtitle.setTextColor(green);
        subtitle.setTextSize(12);
        subtitle.setPadding(0,dp(5),0,dp(14));
        root.addView(subtitle);

        LinearLayout actions = new LinearLayout(this);
        addButton(actions,"IMPORT",v -> chooseImage());
        addButton(actions,"REPLACE",v -> chooseImage());
        addButton(actions,"SAVE AS",v -> saveImage());
        root.addView(actions);

        FrameLayout preview = new FrameLayout(this);
        preview.setBackground(new CheckerboardDrawable(dp(12)));
        LinearLayout.LayoutParams pp =
            new LinearLayout.LayoutParams(-1,0,1);
        pp.setMargins(0,dp(14),0,dp(12));
        root.addView(preview,pp);

        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.MATRIX);
        setupTouchControls();
        preview.addView(image,new FrameLayout.LayoutParams(-1,-1));
        image.setVisibility(View.GONE);

        empty = new TextView(this);
        empty.setText("NO TEXTURE LOADED\n\nTap IMPORT to select PNG, JPG or BMP.");
        empty.setTextColor(Color.LTGRAY);
        empty.setTextSize(14);
        empty.setGravity(Gravity.CENTER);
        preview.addView(empty,new FrameLayout.LayoutParams(-1,-1));

        LinearLayout tools = new LinearLayout(this);
        addButton(tools,"−",v -> changeZoom(0.8f));
        addButton(tools,"100%",v -> resetZoom());
        addButton(tools,"+",v -> changeZoom(1.25f));
        addButton(tools,"ROTATE 90°",v -> rotateImage());
        root.addView(tools);

        LinearLayout editTools = new LinearLayout(this);
        cutButton = addCutButton(editTools);
        addButton(editTools, "UNDO", v -> undoCut());
        root.addView(editTools);

        TextView toleranceTitle = new TextView(this);
        toleranceTitle.setText("BACKGROUND TOLERANCE: 35");
        toleranceTitle.setTextColor(Color.LTGRAY);
        toleranceTitle.setTextSize(11);
        toleranceTitle.setPadding(0, dp(8), 0, 0);
        root.addView(toleranceTitle);

        SeekBar toleranceBar = new SeekBar(this);
        toleranceBar.setMax(100);
        toleranceBar.setProgress(35);
        toleranceBar.setOnSeekBarChangeListener(
            new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar bar,
                    int progress, boolean fromUser) {
                    tolerance = progress * 255 / 100;
                    toleranceTitle.setText(
                        "BACKGROUND TOLERANCE: " + progress);
                }
                public void onStartTrackingTouch(SeekBar bar) {}
                public void onStopTrackingTouch(SeekBar bar) {}
            });
        root.addView(toleranceBar);

        info = new TextView(this);
        info.setText("No image selected");
        info.setTextColor(Color.LTGRAY);
        info.setTextSize(11);
        info.setPadding(0,dp(12),0,0);
        root.addView(info);

        setContentView(root);
    }

    void addButton(LinearLayout parent,String label,
                   View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(10);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setBackground(new RippleDrawable(
            ColorStateList.valueOf(Color.rgb(65, 90, 105)),
            shape(panel), null));
        b.setOnClickListener(action);

        LinearLayout.LayoutParams p =
            new LinearLayout.LayoutParams(0,dp(48),1);
        p.setMargins(dp(2),0,dp(2),0);
        parent.addView(b,p);
    }

    Button addCutButton(LinearLayout parent) {
        Button b = new Button(this);
        b.setTextSize(10);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setBackground(new RippleDrawable(
            ColorStateList.valueOf(Color.rgb(65, 90, 105)),
            shape(panel), null));

        LinearLayout.LayoutParams lp =
            new LinearLayout.LayoutParams(0, dp(48), 1);
        lp.setMargins(dp(2), 0, dp(2), 0);
        parent.addView(b, lp);

        b.setOnClickListener(v -> {
            if (bitmap == null) {
                Toast.makeText(this, "Import a texture first",
                    Toast.LENGTH_SHORT).show();
                return;
            }

            setCutMode(!cutMode);
            info.setText(cutMode
                ? "CUT MODE: Tap the background color to remove it"
                : "Cut mode disabled");
        });

        updateCutButton();
        return b;
    }

    void updateCutButton() {
        if (cutButton == null) return;

        String label = "●  CUT BG";
        SpannableString styled = new SpannableString(label);
        styled.setSpan(
            new ForegroundColorSpan(cutMode
                ? green : Color.GRAY),
            0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        cutButton.setText(styled);
    }

    void setCutMode(boolean enabled) {
        cutMode = enabled;
        updateCutButton();
    }

    void chooseImage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION |
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION |
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        );
        startActivityForResult(i, IMPORT);
    }

    void loadSelectedProject() {
        Uri uri = ProjectSession.getUri(this);

        if (uri == null) return;

        if (!ProjectSession.isFolder(this)) {
            String name = ProjectSession.getName(this);

            if (!isImageFile(name)) {
                Toast.makeText(this,
                    "The selected file is not an image.",
                    Toast.LENGTH_LONG).show();
                return;
            }

            loadImage(uri);
            return;
        }

        DocumentFile folder = DocumentFile.fromTreeUri(this, uri);

        if (folder == null || !folder.canRead()) {
            Toast.makeText(this,
                "Cannot access the selected folder.",
                Toast.LENGTH_LONG).show();
            return;
        }

        List<DocumentFile> images = new ArrayList<>();
        findImages(folder, images, 0);

        if (images.isEmpty()) {
            Toast.makeText(this,
                "No supported images found in this folder.",
                Toast.LENGTH_LONG).show();
            return;
        }

        if (images.size() == 1) {
            loadImage(images.get(0).getUri());
            return;
        }

        String[] names = new String[images.size()];

        for (int i = 0; i < images.size(); i++) {
            names[i] = images.get(i).getName();
        }

        new AlertDialog.Builder(this)
            .setTitle("SELECT TEXTURE")
            .setItems(names, (dialog, which) ->
                loadImage(images.get(which).getUri()))
            .setNegativeButton("CANCEL", null)
            .show();
    }

    boolean isImageFile(String name) {
        if (name == null) return false;

        String lower = name.toLowerCase(Locale.ROOT);

        return lower.endsWith(".png") ||
               lower.endsWith(".jpg") ||
               lower.endsWith(".jpeg") ||
               lower.endsWith(".bmp") ||
               lower.endsWith(".webp");
    }

    void findImages(
            DocumentFile directory,
            List<DocumentFile> output,
            int depth) {

        if (depth > 8 || output.size() >= 200) return;

        try {
            for (DocumentFile child : directory.listFiles()) {
                if (output.size() >= 200) break;

                if (child.isDirectory()) {
                    findImages(child, output, depth + 1);
                } else if (isImageFile(child.getName()) &&
                           child.canRead()) {
                    output.add(child);
                }
            }
        } catch (Exception ignored) {
        }
    }

    void loadImage(Uri uri) {
        try (InputStream in =
                getContentResolver().openInputStream(uri)) {

            Bitmap loaded = BitmapFactory.decodeStream(in);

            if (loaded == null)
                throw new Exception("Invalid image");

            if (bitmap != null && !bitmap.isRecycled())
                bitmap.recycle();

            if (undoBitmap != null && !undoBitmap.isRecycled())
                undoBitmap.recycle();

            undoBitmap = null;
            bitmap = loaded;
            setCutMode(false);
            rotation = 0;

            image.setImageBitmap(bitmap);
            image.post(() -> fitImage());
            image.setVisibility(View.VISIBLE);
            empty.setVisibility(View.GONE);

            info.setText(bitmap.getWidth() + " × " +
                bitmap.getHeight() + " px • " + bitmap.getConfig());

            Toast.makeText(this, "Texture loaded",
                Toast.LENGTH_SHORT).show();

        } catch (Exception e) {
            Toast.makeText(this, "Cannot open image: " +
                e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);

        if (result != RESULT_OK || data == null ||
            data.getData() == null) return;

        Uri uri = data.getData();

        if (request == IMPORT) {
            int flags = data.getFlags() &
                (Intent.FLAG_GRANT_READ_URI_PERMISSION |
                 Intent.FLAG_GRANT_WRITE_URI_PERMISSION);

            try {
                getContentResolver()
                    .takePersistableUriPermission(uri, flags);
            } catch (Exception ignored) {
            }

            loadImage(uri);
        }

        if (request == SAVE) writeImage(uri);
    }

    void setupTouchControls() {
        scaleDetector = new ScaleGestureDetector(this,
            new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector detector) {
                    applyScale(detector.getScaleFactor(),
                        detector.getFocusX(), detector.getFocusY());
                    return true;
                }
            });

        gestureDetector = new GestureDetector(this,
            new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onDoubleTap(MotionEvent e) {
                    fitImage();
                    return true;
                }
            });

        image.setOnTouchListener((v, event) -> {
            scaleDetector.onTouchEvent(event);
            gestureDetector.onTouchEvent(event);

            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastX = event.getX();
                    lastY = event.getY();
                    break;

                case MotionEvent.ACTION_POINTER_DOWN:
                    lastX = event.getX(0);
                    lastY = event.getY(0);
                    break;

                case MotionEvent.ACTION_MOVE:
                    if (event.getPointerCount() == 1 &&
                        !scaleDetector.isInProgress()) {
                        float x = event.getX();
                        float y = event.getY();

                        imageMatrix.postTranslate(
                            x - lastX, y - lastY);
                        image.setImageMatrix(imageMatrix);

                        lastX = x;
                        lastY = y;
                    }
                    break;

                case MotionEvent.ACTION_POINTER_UP: {
                    int remaining = event.getActionIndex() == 0 ? 1 : 0;
                    if (remaining < event.getPointerCount()) {
                        lastX = event.getX(remaining);
                        lastY = event.getY(remaining);
                    }
                    break;
                }

                case MotionEvent.ACTION_UP:
                    if (cutMode) {
                        cutBackgroundAt(event.getX(), event.getY());
                    }
                    break;

                case MotionEvent.ACTION_CANCEL:
                    break;
            }
            return true;
        });
    }

    void applyScale(float factor, float focusX, float focusY) {
        if (bitmap == null) return;

        float[] values = new float[9];
        imageMatrix.getValues(values);
        float current = values[Matrix.MSCALE_X];

        float target = Math.max(baseScale * 0.5f,
            Math.min(baseScale * 8f, current * factor));

        float adjusted = target / current;
        imageMatrix.postScale(adjusted, adjusted, focusX, focusY);
        image.setImageMatrix(imageMatrix);
    }

    void fitImage() {
        if (bitmap == null || image.getWidth() == 0 ||
            image.getHeight() == 0) return;

        float sx = (float) image.getWidth() / bitmap.getWidth();
        float sy = (float) image.getHeight() / bitmap.getHeight();
        baseScale = Math.min(sx, sy);

        float dx = (image.getWidth() - bitmap.getWidth() * baseScale) / 2f;
        float dy = (image.getHeight() - bitmap.getHeight() * baseScale) / 2f;

        imageMatrix.reset();
        imageMatrix.setScale(baseScale, baseScale);
        imageMatrix.postTranslate(dx, dy);
        image.setImageMatrix(imageMatrix);
        zoom = 1f;
    }

    void changeZoom(float factor) {
        if (bitmap == null) return;
        applyScale(factor, image.getWidth() / 2f,
            image.getHeight() / 2f);
    }

    void resetZoom() {
        fitImage();
    }

    void rotateImage() {
        if(bitmap == null) return;

        // Rotation changes the image state, so discard the old undo snapshot.
        if (undoBitmap != null && !undoBitmap.isRecycled()) {
            undoBitmap.recycle();
            undoBitmap = null;
        }

        Matrix m = new Matrix();
        m.postRotate(90);

        Bitmap rotated = Bitmap.createBitmap(
            bitmap,0,0,bitmap.getWidth(),
            bitmap.getHeight(),m,true);

        if(bitmap != rotated && !bitmap.isRecycled())
            bitmap.recycle();

        bitmap = rotated;
        rotation = (rotation+90)%360;
        image.setImageBitmap(bitmap);
        image.post(() -> fitImage());

        info.setText(bitmap.getWidth()+" × "+
            bitmap.getHeight()+" px • Rotated "+rotation+"°");
    }

    boolean similarColor(int color, int target) {
        if (Color.alpha(color) == 0) return false;

        return Math.abs(Color.red(color) - Color.red(target)) <= tolerance &&
            Math.abs(Color.green(color) - Color.green(target)) <= tolerance &&
            Math.abs(Color.blue(color) - Color.blue(target)) <= tolerance;
    }

    void cutBackgroundAt(float viewX, float viewY) {
        if (bitmap == null) return;

        Matrix inverse = new Matrix();
        if (!imageMatrix.invert(inverse)) return;

        float[] point = {viewX, viewY};
        inverse.mapPoints(point);

        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int x = (int) point[0];
        int y = (int) point[1];

        if (x < 0 || y < 0 || x >= w || y >= h) {
            Toast.makeText(this, "Tap inside the image",
                Toast.LENGTH_SHORT).show();
            return;
        }

        int count = w * h;
        if (count > 4000000) {
            Toast.makeText(this,
                "Image too large for this cut tool. Resize it first.",
                Toast.LENGTH_LONG).show();
            return;
        }

        int[] pixels = new int[count];
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h);

        int start = y * w + x;
        int target = pixels[start];

        if (Color.alpha(target) == 0) {
            Toast.makeText(this, "That pixel is already transparent",
                Toast.LENGTH_SHORT).show();
            return;
        }

        int[] queue = new int[count];
        int head = 0;
        int tail = 0;

        queue[tail++] = start;
        pixels[start] = 0;

        while (head < tail) {
            int index = queue[head++];
            int px = index % w;
            int py = index / w;

            if (px > 0) {
                int n = index - 1;
                if (similarColor(pixels[n], target)) {
                    pixels[n] = 0;
                    queue[tail++] = n;
                }
            }

            if (px < w - 1) {
                int n = index + 1;
                if (similarColor(pixels[n], target)) {
                    pixels[n] = 0;
                    queue[tail++] = n;
                }
            }

            if (py > 0) {
                int n = index - w;
                if (similarColor(pixels[n], target)) {
                    pixels[n] = 0;
                    queue[tail++] = n;
                }
            }

            if (py < h - 1) {
                int n = index + w;
                if (similarColor(pixels[n], target)) {
                    pixels[n] = 0;
                    queue[tail++] = n;
                }
            }
        }

        Bitmap edited = null;
        Bitmap snapshot = null;

        try {
            edited = Bitmap.createBitmap(
                pixels, w, h, Bitmap.Config.ARGB_8888);
            snapshot = bitmap.copy(Bitmap.Config.ARGB_8888, false);

            if (snapshot == null)
                throw new RuntimeException("Cannot create undo snapshot");
        } catch (Exception e) {
            if (edited != null && !edited.isRecycled())
                edited.recycle();

            if (snapshot != null && !snapshot.isRecycled())
                snapshot.recycle();

            Toast.makeText(this, "Edit failed: " + e.getMessage(),
                Toast.LENGTH_LONG).show();
            return;
        }

        if (undoBitmap != null && !undoBitmap.isRecycled())
            undoBitmap.recycle();

        Bitmap previous = bitmap;
        undoBitmap = snapshot;
        bitmap = edited;
        image.setImageBitmap(edited);
        image.setImageMatrix(imageMatrix);

        if (previous != edited && !previous.isRecycled())
            previous.recycle();

        setCutMode(false);
        info.setText("Background removed • " + tail +
            " pixels • Undo available");

        Toast.makeText(this, "Background removed",
            Toast.LENGTH_SHORT).show();
    }

    void undoCut() {
        if (undoBitmap == null || undoBitmap.isRecycled()) {
            Toast.makeText(this, "Nothing to undo",
                Toast.LENGTH_SHORT).show();
            return;
        }

        Bitmap previous = bitmap;
        Bitmap restored = undoBitmap;
        undoBitmap = null;
        bitmap = restored;

        image.setImageBitmap(restored);
        image.setImageMatrix(imageMatrix);

        if (previous != null && previous != restored &&
            !previous.isRecycled()) {
            previous.recycle();
        }

        setCutMode(false);

        info.setText(bitmap.getWidth() + " × " +
            bitmap.getHeight() + " px • Cut undone");
    }

    void saveImage() {
        if(bitmap == null) {
            Toast.makeText(this,"Import a texture first",
                Toast.LENGTH_SHORT).show();
            return;
        }

        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/png");
        i.putExtra(Intent.EXTRA_TITLE,"texture_edited.png");
        startActivityForResult(i,SAVE);
    }

    void writeImage(Uri uri) {
        try {
            OutputStream out =
                getContentResolver().openOutputStream(uri,"w");

            if(out == null) throw new Exception("Cannot create file");

            bitmap.compress(Bitmap.CompressFormat.PNG,100,out);
            out.flush();
            out.close();

            Toast.makeText(this,"Texture saved as PNG",
                Toast.LENGTH_LONG).show();

        } catch(Exception e) {
            Toast.makeText(this,"Save failed: "+e.getMessage(),
                Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if(bitmap != null && !bitmap.isRecycled())
            bitmap.recycle();
        if(undoBitmap != null && !undoBitmap.isRecycled())
            undoBitmap.recycle();
    }
}
