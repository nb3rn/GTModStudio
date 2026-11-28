package com.gtmodstudio.app;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

import java.io.InputStream;
import java.io.OutputStream;

public class TextureEditorActivity extends Activity {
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
        preview.setBackground(shape(panel));
        LinearLayout.LayoutParams pp =
            new LinearLayout.LayoutParams(-1,0,1);
        pp.setMargins(0,dp(14),0,dp(12));
        root.addView(preview,pp);

        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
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
        b.setBackground(shape(panel));
        b.setOnClickListener(action);

        LinearLayout.LayoutParams p =
            new LinearLayout.LayoutParams(0,dp(48),1);
        p.setMargins(dp(2),0,dp(2),0);
        parent.addView(b,p);
    }

    void chooseImage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i,IMPORT);
    }

    @Override
    protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);

        if(result != RESULT_OK || data == null ||
           data.getData() == null) return;

        Uri uri = data.getData();

        if(request == IMPORT) {
            try {
                int flags = data.getFlags() &
                    (Intent.FLAG_GRANT_READ_URI_PERMISSION |
                     Intent.FLAG_GRANT_WRITE_URI_PERMISSION);

                try {
                    getContentResolver()
                        .takePersistableUriPermission(uri,flags);
                } catch(Exception ignored) {}

                InputStream in =
                    getContentResolver().openInputStream(uri);
                Bitmap loaded = BitmapFactory.decodeStream(in);
                if(in != null) in.close();

                if(loaded == null)
                    throw new Exception("Invalid image");

                if(bitmap != null && !bitmap.isRecycled())
                    bitmap.recycle();

                bitmap = loaded;
                rotation = 0;
                resetZoom();

                image.setImageBitmap(bitmap);
                image.setVisibility(View.VISIBLE);
                empty.setVisibility(View.GONE);

                info.setText(bitmap.getWidth()+" × "+
                    bitmap.getHeight()+" px • "+bitmap.getConfig());

                Toast.makeText(this,"Texture loaded",
                    Toast.LENGTH_SHORT).show();

            } catch(Exception e) {
                Toast.makeText(this,"Cannot open image: "+
                    e.getMessage(),Toast.LENGTH_LONG).show();
            }
        }

        if(request == SAVE) writeImage(uri);
    }

    void changeZoom(float factor) {
        if(bitmap == null) return;
        zoom = Math.max(0.25f,Math.min(5f,zoom*factor));
        image.setScaleX(zoom);
        image.setScaleY(zoom);
    }

    void resetZoom() {
        zoom = 1f;
        if(image != null) {
            image.setScaleX(1f);
            image.setScaleY(1f);
        }
    }

    void rotateImage() {
        if(bitmap == null) return;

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
        resetZoom();

        info.setText(bitmap.getWidth()+" × "+
            bitmap.getHeight()+" px • Rotated "+rotation+"°");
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
    }
}
