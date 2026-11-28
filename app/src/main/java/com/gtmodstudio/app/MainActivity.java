package com.gtmodstudio.app;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.provider.OpenableColumns;
import androidx.documentfile.provider.DocumentFile;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

public class MainActivity extends Activity {

    int bg = Color.rgb(12, 19, 27);
    int panel = Color.rgb(25, 36, 47);
    int green = Color.rgb(0, 220, 165);
    int white = Color.WHITE;
    int gray = Color.rgb(165, 180, 190);

    TextView selectedFile;

    static final int REQUEST_FILE = 100;
    static final int REQUEST_FOLDER = 101;

    int dp(float value) {
        return (int)(value * getResources().getDisplayMetrics().density);
    }

    GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);

        buildUI();
    }

    void buildUI() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(bg);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(16));
        root.setBackgroundColor(bg);

        scroll.addView(root, new ScrollView.LayoutParams(
            -1, -1
        ));

        // HEADER
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);

        TextView logo = new TextView(this);
        logo.setText("GT");
        logo.setTextColor(bg);
        logo.setTextSize(21);
        logo.setTypeface(null, Typeface.BOLD);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(shape(green, 15));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            dp(55), dp(55)
        );
        header.addView(logo, lp);

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.setPadding(dp(13), 0, 0, 0);

        TextView title = new TextView(this);
        title.setText("MOD STUDIO");
        title.setTextColor(white);
        title.setTextSize(22);
        title.setTypeface(null, Typeface.BOLD);

        TextView subtitle = new TextView(this);
        subtitle.setText("PS2 GAME WORKSHOP");
        subtitle.setTextColor(green);
        subtitle.setTextSize(10);

        heading.addView(title);
        heading.addView(subtitle);
        header.addView(heading);

        root.addView(header);

        TextView welcome = new TextView(this);
        welcome.setText("Your game modding workspace.");
        welcome.setTextColor(gray);
        welcome.setTextSize(13);
        welcome.setPadding(0, dp(22), 0, dp(16));
        root.addView(welcome);

        // PROJECT SELECTION
        addCard(root, "SELECT FILE", "Choose ISO, VOL, OBJ or image files",
            "＋", green, 0, v -> openFile("*/*", REQUEST_FILE));

        addCard(root, "SELECT FOLDER", "Choose a folder containing game assets",
            "▣", green, 0, v -> openFolder());

        // SECTION TITLE
        TextView section = new TextView(this);
        section.setText("TOOLS & WORKSPACE");
        section.setTextColor(gray);
        section.setTextSize(11);
        section.setTypeface(null, Typeface.BOLD);
        section.setPadding(0, dp(25), 0, dp(10));
        root.addView(section);

        // TWO COLUMN GRID
        addRow(root,
            "3D MODEL VIEWER", "Preview OBJ models", "◇",
            "TEXTURE VIEWER", "View PNG / JPG / BMP", "▧"
        );

        addRow(root,
            "EXTRACT / DUMP", "Extract game assets", "↓",
            "BUILD / REPACK", "Rebuild game files", "↑"
        );

        // SELECTED FILE PANEL
        TextView fileTitle = new TextView(this);
        fileTitle.setText("CURRENT PROJECT");
        fileTitle.setTextColor(gray);
        fileTitle.setTextSize(11);
        fileTitle.setTypeface(null, Typeface.BOLD);
        fileTitle.setPadding(0, dp(24), 0, dp(9));
        root.addView(fileTitle);

        selectedFile = new TextView(this);
        selectedFile.setText("No project selected\\nSelect a file or folder to get started.");
        selectedFile.setTextColor(gray);
        selectedFile.setTextSize(12);
        selectedFile.setPadding(dp(16), dp(16), dp(16), dp(16));
        selectedFile.setBackground(shape(panel, 14));
        root.addView(selectedFile, new LinearLayout.LayoutParams(
            -1, -2
        ));

        // FLEXIBLE SPACE
        View spacer = new View(this);
        root.addView(spacer, new LinearLayout.LayoutParams(
            1, 0, 1
        ));

        // FOOTER
        TextView footer = new TextView(this);
        footer.setText("GT MOD STUDIO  •  ANDROID EDITION\\nVERSION 1.0.0");
        footer.setTextColor(Color.rgb(105, 125, 140));
        footer.setTextSize(10);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(25), 0, dp(8));
        root.addView(footer);

        setContentView(scroll);
    }

    void addRow(LinearLayout root,
                String title1, String desc1, String icon1,
                String title2, String desc2, String icon2) {

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout.LayoutParams rowParams =
            new LinearLayout.LayoutParams(-1, -2);
        rowParams.setMargins(0, 0, 0, dp(10));

        row.addView(createCard(title1, desc1, icon1, v ->
            startActivity(new Intent(this, com.gtmodstudio.app.viewer.ModelViewerActivity.class))
        ), new LinearLayout.LayoutParams(0, dp(132), 1));

        View gap = new View(this);
        row.addView(gap, new LinearLayout.LayoutParams(dp(10), 1));

        row.addView(createCard(title2, desc2, icon2, v ->
            openFile("image/*", 102)
        ), new LinearLayout.LayoutParams(0, dp(132), 1));

        root.addView(row, rowParams);

        // Replace placeholder actions where needed
        row.getChildAt(0).setOnClickListener(v ->
            startActivity(new Intent(this, com.gtmodstudio.app.viewer.ModelViewerActivity.class))
        );
        row.getChildAt(2).setOnClickListener(v -> {
            if (title2.equals("TEXTURE VIEWER")) {
                startActivity(new Intent(this,
                    com.gtmodstudio.app.TextureEditorActivity.class));
            } else {
                openFile("image/*", 102);
            }
        });
    }

    void addCard(LinearLayout root, String title, String desc,
                 String icon, int color, int height,
                 View.OnClickListener action) {

        View card = createCard(title, desc, icon, action);
        LinearLayout.LayoutParams params =
            new LinearLayout.LayoutParams(-1, dp(height == 0 ? 100 : height));
        params.setMargins(0, 0, 0, dp(5));
        root.addView(card, params);
    }

    View createCard(String title, String desc, String icon,
                    View.OnClickListener action) {

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(15), dp(13), dp(12), dp(13));
        card.setBackground(shape(panel, 16));
        card.setElevation(dp(2));

        TextView symbol = new TextView(this);
        symbol.setText(icon);
        symbol.setTextColor(green);
        symbol.setTextSize(22);
        symbol.setTypeface(null, Typeface.BOLD);

        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextColor(white);
        heading.setTextSize(12);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setPadding(0, dp(7), 0, dp(4));

        TextView description = new TextView(this);
        description.setText(desc);
        description.setTextColor(gray);
        description.setTextSize(10);

        card.addView(symbol);
        card.addView(heading);
        card.addView(description);

        card.setClickable(true);
        card.setOnClickListener(action);

        return card;
    }

    void openFile(String type, int request) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType(type);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION
            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        );
        startActivityForResult(intent, request);
    }

    void openFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION
            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        );
        startActivityForResult(intent, REQUEST_FOLDER);
    }

    String getFileDisplayName(Uri uri) {
        String name = uri.getLastPathSegment();

        try (android.database.Cursor cursor = getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) name = cursor.getString(index);
            }
        } catch (Exception ignored) {}

        return name == null ? "Selected item" : name;
    }

    void refreshProjectDisplay() {
        if (selectedFile == null) return;

        if (!ProjectSession.hasSelection(this)) {
            selectedFile.setText(
                "No project selected\nSelect a file or folder to get started.");
            return;
        }

        String type = ProjectSession.isFolder(this)
                ? "SELECTED FOLDER" : "SELECTED FILE";

        selectedFile.setText(
            type + "\n" + ProjectSession.getName(this)
            + "\n\n" + ProjectSession.getUri(this));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshProjectDisplay();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);

        if (result != RESULT_OK || data == null) return;

        Uri uri = data.getData();
        if (uri == null) return;

        boolean isFolder = request == REQUEST_FOLDER;
        String displayName;

        if (isFolder) {
            DocumentFile folder = DocumentFile.fromTreeUri(this, uri);
            displayName = folder != null && folder.getName() != null
                    ? folder.getName() : "Selected folder";
        } else {
            displayName = getFileDisplayName(uri);
        }

        ProjectSession.saveSelection(
            this, data, uri, isFolder, displayName);

        refreshProjectDisplay();
        showMessage((isFolder ? "Folder" : "File")
                + " selected: " + displayName);
    }

    void showMessage(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
