package com.gtmodstudio.app;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import android.graphics.Typeface;

public class MainActivity extends Activity {

    LinearLayout root;
    TextView selectedFile;

    int bg = Color.rgb(16, 24, 32);
    int panel = Color.rgb(27, 39, 50);
    int green = Color.rgb(0, 214, 163);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        buildUI();
    }

    void buildUI() {
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(22, 28, 22, 28);
        root.setBackgroundColor(bg);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("GT MOD STUDIO");
        title.setTextColor(green);
        title.setTextSize(27);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("PlayStation 2 Model & Texture Workshop");
        subtitle.setTextColor(Color.LTGRAY);
        subtitle.setTextSize(13);
        subtitle.setPadding(0, 5, 0, 25);
        root.addView(subtitle);

        selectedFile = new TextView(this);
        selectedFile.setText("Tiada fail dipilih");
        selectedFile.setTextColor(Color.WHITE);
        selectedFile.setTextSize(14);
        selectedFile.setPadding(15, 18, 15, 18);
        selectedFile.setBackgroundColor(panel);
        root.addView(selectedFile);

        addButton("IMPORT GAME / VOL FILE", "Pilih fail permainan atau VOL", v -> openFile("*/*", 100));
        addButton("3D MODEL VIEWER", "Preview model OBJ dan tekstur", v -> openFile("*/*", 101));
        addButton("TEXTURE / IMAGE VIEWER", "Lihat PNG, JPG dan BMP", v -> openFile("image/*", 102));
        addButton("EXTRACT / DUMP", "Ekstrak arkib dan model permainan", v -> showMessage("Modul ekstrak akan disambungkan."));
        addButton("BUILD / REPACK", "Bina semula fail permainan", v -> showMessage("Modul repack akan disambungkan."));

        TextView footer = new TextView(this);
        footer.setText("GT MOD STUDIO  •  ANDROID EDITION\\nDevelopment Build 1.0.0");
        footer.setTextColor(Color.GRAY);
        footer.setTextSize(11);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, 30, 0, 10);
        root.addView(footer);

        setContentView(scroll);
    }

    void addButton(String heading, String description, View.OnClickListener listener) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(18, 17, 18, 17);
        card.setBackgroundColor(panel);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            -1, -2);
        params.setMargins(0, 14, 0, 0);
        root.addView(card, params);

        TextView h = new TextView(this);
        h.setText(heading);
        h.setTextColor(green);
        h.setTextSize(16);
        h.setTypeface(null, Typeface.BOLD);
        card.addView(h);

        TextView d = new TextView(this);
        d.setText(description);
        d.setTextColor(Color.LTGRAY);
        d.setTextSize(12);
        d.setPadding(0, 6, 0, 0);
        card.addView(d);

        card.setOnClickListener(listener);
        card.setClickable(true);
    }

    void openFile(String type, int request) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType(type);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, request);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);

        if (result == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) {
                String name = uri.getLastPathSegment();
                selectedFile.setText("Fail dipilih:\\n" + name + "\\n" + uri);
            }
        }
    }

    void showMessage(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
