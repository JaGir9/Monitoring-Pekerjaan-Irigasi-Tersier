package id.nexcore.stripmap;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Monitoring Pekerjaan Irigasi Tersier — strip map pekerjaan irigasi, semua manual, offline. */
public class MainActivity extends Activity {
    private static final String PREFS = "stripmap";
    private static final String KEY_PROJECT = "project_json";
    private static final int REQ_EXPORT = 77;

    private Workspace workspace;
    private Model.Project project;
    private Button jobPickerButton;
    // v1.8: daftar pekerjaan di dialog terpisah (bukan nested scroll
    // di dalam ScrollView halaman) agar scroll tidak bisa macet.
    private AlertDialog jobPickerDialog;
    private LinearLayout jobDialogListBox;
    private ScrollView jobDialogScroll;
    private EditText jobSearchBox;
    private boolean jobDialogRebuilding = false;
    private boolean viewCumulative = false;
    private Button modeDateButton, modeCumulativeButton;
    private FrameLayout rootView;
    private final Logic.JobPickerState jobPicker = new Logic.JobPickerState();
    private float savedPxPerMeter = 3f;
    private StripMapView mapView;
    private LinearLayout labelsColumn, legendBox, recapBox, volumeBox, segmentBox, sisaBox;
    private LinearLayout locationTabsBox, allLocationsBox, detailBox;
    private TextView activeLocationText;
    private boolean volumeFormulaOpen = false; // v2.5: rumus bisa dilipat
    private TextView summaryText, warningText, zoomLabel;
    private String pendingExport; // png / pdf / xlsx / csv

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager)
                    getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && getCurrentFocus() != null)
                imm.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
        } catch (Exception ignored) {}
    }

    // ---------- Responsif menyeluruh (v1.5) ----------
    private double screenWidthDp() {
        return getResources().getDisplayMetrics().widthPixels
                / (double) getResources().getDisplayMetrics().density;
    }
    private double screenHeightDp() {
        return getResources().getDisplayMetrics().heightPixels
                / (double) getResources().getDisplayMetrics().density;
    }
    private double fontScale() {
        return getResources().getConfiguration().fontScale;
    }
    private int actionCols() {
        return Logic.actionColumns(screenWidthDp(), fontScale());
    }
    private float rText(float base) {
        return Logic.responsiveTextSize(base, screenWidthDp());
    }

    /** Tinggi status/navigation bar dari resource sistem (cadangan insets). */
    private int systemBarHeightPx(String name) {
        int id = getResources().getIdentifier(name, "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 0;
    }

    /** Tinggi layar yang benar-benar tersedia untuk konten (dp). */
    private double availableHeightDp() {
        double density = getResources().getDisplayMetrics().density;
        if (rootView != null && rootView.getHeight() > 0) {
            int h = rootView.getHeight()
                    - rootView.getPaddingTop() - rootView.getPaddingBottom();
            if (h > 0) return h / density;
        }
        double h = screenHeightDp()
                - systemBarHeightPx("status_bar_height") / density
                - systemBarHeightPx("navigation_bar_height") / density;
        return Math.max(0, h);
    }

    /** Rotasi / ubah ukuran / font: bangun ulang tata letak, data & zoom tetap. */
    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (mapView != null) savedPxPerMeter = mapView.getPxPerMeter();
        // Dialog pemilih + kata kunci cari dipertahankan saat rotasi/font:
        // dialog lama ditutup, dibangun ulang dengan ukuran baru.
        boolean pickerWasOpen = jobPickerDialog != null && jobPickerDialog.isShowing();
        String query = jobSearchBox == null ? "" : jobSearchBox.getText().toString();
        if (pickerWasOpen) {
            jobDialogRebuilding = true;
            jobPickerDialog.dismiss();
            jobDialogRebuilding = false;
        }
        buildUi();
        refresh();
        if (pickerWasOpen) openJobPickerDialog(query);
    }

    /** Dialog selalu selebar layar HP / dibatasi di tablet, tombol terjangkau. */
    private AlertDialog showResponsive(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.create();
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    dp(Logic.dialogWidthDp(screenWidthDp())),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return dialog;
    }
    /**
     * Dialog form: tombol Simpan hanya menutup bila validasi lulus
     * (save mengembalikan true); bila gagal dialog tetap terbuka agar
     * isian pengguna tidak hilang.
     */
    private AlertDialog showForm(AlertDialog.Builder builder,
                                 java.util.function.BooleanSupplier save) {
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(dlg -> dialog
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> { if (save.getAsBoolean()) dialog.dismiss(); }));
        dialog.show();
        sizeResponsive(dialog);
        return dialog;
    }

    private void sizeResponsive(AlertDialog dialog) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    dp(Logic.dialogWidthDp(screenWidthDp())),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    /** Susun tombol jadi grid: kolom menyesuaikan lebar layar + font. */
    private void addButtonGrid(LinearLayout parent, List<Button> buttons) {
        int cols = Math.max(1, Math.min(actionCols(), Math.max(1, buttons.size())));
        for (int i = 0; i < buttons.size(); i += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = i; j < Math.min(i + cols, buttons.size()); j++)
                row.addView(buttons.get(j));
            // Sel kosong agar tombol baris terakhir tidak melebar berlebihan.
            for (int j = Math.min(i + cols, buttons.size()); j < i + cols; j++) {
                View filler = new View(this);
                filler.setLayoutParams(new LinearLayout.LayoutParams(
                        0, 1, 1f));
                row.addView(filler);
            }
            parent.addView(row);
        }
    }
    private void addButtonGrid(LinearLayout parent, Button... buttons) {
        addButtonGrid(parent, java.util.Arrays.asList(buttons));
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String json = prefs.getString(KEY_PROJECT, null);
        viewCumulative = prefs.getBoolean("view_cumulative", false);
        // JSON v1 (satu proyek) otomatis dimigrasi jadi "Pekerjaan 1".
        // JSON rusak: cadangkan aslinya dulu, jangan ditimpa diam-diam.
        workspace = json == null ? Workspace.initial() : Workspace.tryFromJson(json);
        if (workspace == null) {
            prefs.edit().putString("project_json_backup_rusak", json).commit();
            workspace = Workspace.initial();
            toast("Data tersimpan rusak dan sudah dicadangkan. "
                    + "Aplikasi mulai dari kosong; data asli tidak ditimpa tanpa cadangan.");
        }
        project = workspace.activeProject();
        if (savedInstanceState != null)
            pendingExport = savedInstanceState.getString("pending_export");
        save(); // tulis ulang format v2 agar migrasi tersimpan
        buildUi();
        refresh();
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("pending_export", pendingExport);
    }

    private void save() {
        if (workspace != null && workspace.activeEntry() != null)
            workspace.activeEntry().syncSharedFieldsFromActive();
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_PROJECT, workspace.toJson()).commit();
    }

    private void saveAndRefresh() { save(); refresh(); }

    // ---------- UI dasar ----------
    private TextView tv(String text, float size, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(rText(size));
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button btn(String text, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(rText(14));
        b.setSingleLine(false);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(8), dp(6), dp(8), dp(6));
        b.setMinHeight(dp(52));
        b.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        b.setLayoutParams(lp);
        return b;
    }

    /**
     * Tombol selebar form untuk susunan vertikal. btn() bawaan memakai
     * lebar 0 + bobot untuk baris horizontal; di form vertikal bobot itu
     * membuat tombol tidak terlihat dan jaraknya sangat jauh.
     */
    private Button fullWidthButton(Button b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(3), 0, dp(3));
        b.setLayoutParams(lp);
        return b;
    }

    private LinearLayout rowOf(View... views) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (View v : views) row.addView(v);
        return row;
    }

    private LinearLayout card() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), 0xFFD7DEDA);
        box.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        box.setLayoutParams(lp);
        return box;
    }

    private void buildUi() {
        // Akar FrameLayout opak: padding insets diterapkan di akar, jadi
        // area di belakang status bar/navigation bar selalu warna latar
        // aplikasi dan konten yang digeser tidak pernah masuk/tertutup
        // di bawah jam/sinyal/baterai (edge-to-edge targetSdk 35).
        // ScrollView di dalamnya di-clip ke padding-nya sendiri.
        // Edge-to-edge: insets kita tangani sendiri di akar. Warna bar
        // disamakan latar aplikasi agar area jam/sinyal/baterai opak.
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(0xFFF4F6F4);
        getWindow().setNavigationBarColor(0xFFF4F6F4);
        FrameLayout root = new FrameLayout(this);
        rootView = root;
        root.setBackgroundColor(0xFFF4F6F4);
        // Padding awal dari tinggi bar sistem: konten (termasuk judul)
        // tidak pernah mulai/tergeser masuk ke area status bar, bahkan
        // sebelum callback insets pertama tiba (cacat screenshot v1.5).
        root.setPadding(0, systemBarHeightPx("status_bar_height"), 0,
                systemBarHeightPx("navigation_bar_height"));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(true);
        scroll.setBackgroundColor(0xFFF4F6F4);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padH = Logic.contentPaddingDp(screenWidthDp());
        content.setPadding(dp(padH), dp(14), dp(padH), dp(24));
        scroll.addView(content);
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            // Insets asli (termasuk cutout); cadangan tinggi bar sistem
            // bila inset atas/bawah dilaporkan 0.
            int top = Math.max(insets.getSystemWindowInsetTop(),
                    systemBarHeightPx("status_bar_height"));
            int bottom = Math.max(insets.getSystemWindowInsetBottom(),
                    systemBarHeightPx("navigation_bar_height"));
            v.setPadding(insets.getSystemWindowInsetLeft(), top,
                    insets.getSystemWindowInsetRight(), bottom);
            return insets;
        });
        setContentView(root);
        root.requestApplyInsets();

        content.addView(tv("Monitoring Pekerjaan Irigasi Tersier", 24, true, 0xFF1B3A24));
        content.addView(tv("Strip map pekerjaan irigasi — semua diisi manual, offline.",
                13, false, 0xFF546E5A));

        LinearLayout jobsCard = card();
        jobsCard.addView(tv("Pekerjaan / PokTan", 17, true, 0xFF1B3A24));
        jobsCard.addView(tv("Pilih Pekerjaan/PokTan sekali saja. Di dalamnya "
                + "bisa ada Lokasi A, B, C, dan seterusnya; ketuk tombol lokasi "
                + "untuk pindah tanpa ganti pekerjaan. Tahan tombol lokasi untuk "
                + "edit/hapus lokasi.",
                12, false, 0xFF546E5A));
        // Pemilih: yang tampil hanya 1 pekerjaan aktif; ketuk membuka
        // dialog daftar tersendiri (v1.8, anti macet nested scroll).
        jobPickerButton = new Button(this);
        jobPickerButton.setAllCaps(false);
        jobPickerButton.setSingleLine(false);
        jobPickerButton.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        jobPickerButton.setTextSize(rText(14));
        jobPickerButton.setMinHeight(dp(60));
        jobPickerButton.setPadding(dp(14), dp(10), dp(14), dp(10));
        jobPickerButton.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        jobPickerButton.setOnClickListener(v -> openJobPickerDialog(""));
        jobsCard.addView(jobPickerButton);
        Button addJob = btn("+ Pekerjaan / PokTan Baru", v -> addNewJob());
        addJob.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        jobsCard.addView(addJob);
        jobsCard.addView(tv("Lokasi di dalam PokTan ini", 15, true, 0xFF1B3A24));
        HorizontalScrollView locationScroll = new HorizontalScrollView(this);
        locationScroll.setHorizontalScrollBarEnabled(false);
        locationTabsBox = new LinearLayout(this);
        locationTabsBox.setOrientation(LinearLayout.HORIZONTAL);
        locationScroll.addView(locationTabsBox);
        jobsCard.addView(locationScroll);
        activeLocationText = tv("", 14, true, 0xFF1B5E20);
        activeLocationText.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable activeBg = new GradientDrawable();
        activeBg.setColor(0xFFE8F5E9);
        activeBg.setCornerRadius(dp(10));
        activeBg.setStroke(dp(1), 0xFF81C784);
        activeLocationText.setBackground(activeBg);
        jobsCard.addView(activeLocationText);
        content.addView(jobsCard);

        LinearLayout summaryCard = card();
        summaryText = tv("", 15, false, 0xFF263238);
        summaryCard.addView(summaryText);
        warningText = tv("", 13, true, 0xFFB71C1C);
        summaryCard.addView(warningText);
        content.addView(summaryCard);

        List<Button> actions = new ArrayList<>();
        actions.add(btn("Edit Lokasi", v -> showProjectDialog()));
        actions.add(btn("+ Segmen", v -> showSegmentDialog(null, null, -1, Double.NaN, Double.NaN)));
        actions.add(btn("+ Pengecualian", v -> showExclusionDialog(null)));
        actions.add(btn("Pengaturan Warna", v -> showColorSettingsDialog()));
        actions.add(btn("Jenis Pekerjaan", v -> showTypesDialog()));
        actions.add(btn("Ekspor", v -> showExportDialog()));
        actions.add(btn("Bagikan Rekap", v -> shareRecap()));
        actions.add(btn("Reset Lokasi Ini", v -> showResetDialog()));
        addButtonGrid(content, actions);

        allLocationsBox = new LinearLayout(this);
        allLocationsBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(allLocationsBox);
        detailBox = new LinearLayout(this);
        detailBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(detailBox);

        detailBox.addView(tv("Strip Map", 17, true, 0xFF1B3A24));
        // Pilihan tampilan: per tanggal update / keseluruhan kumulatif.
        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeDateButton = btn("Per Tanggal Update", v -> setViewCumulative(false));
        modeCumulativeButton = btn("Keseluruhan (Kumulatif)",
                v -> setViewCumulative(true));
        modeRow.addView(modeDateButton);
        modeRow.addView(modeCumulativeButton);
        detailBox.addView(modeRow);
        detailBox.addView(tv("Per Tanggal Update: segmen per tanggal isi. "
                + "Keseluruhan: segmen yang nyambung digabung kumulatif; "
                + "yang terpotong pengecualian/terlewat tetap terpisah.",
                12, false, 0xFF546E5A));
        LinearLayout zoomRow = new LinearLayout(this);
        zoomRow.setOrientation(LinearLayout.HORIZONTAL);
        zoomRow.setGravity(Gravity.CENTER_VERTICAL);
        Button zoomOut = btn("Zoom \u2212", v -> setZoom(mapView.getPxPerMeter() / 1.4f));
        Button zoomIn = btn("Zoom +", v -> setZoom(mapView.getPxPerMeter() * 1.4f));
        zoomLabel = tv("", 13, false, 0xFF546E5A);
        zoomLabel.setPadding(dp(6), 0, dp(6), 0);
        zoomRow.addView(zoomOut);
        zoomRow.addView(zoomIn);
        zoomRow.addView(zoomLabel);
        detailBox.addView(zoomRow);
        detailBox.addView(tv("Geser strip map ke samping. Ketuk segmen, celah, atau pita pengecualian untuk detail.",
                12, false, 0xFF546E5A));

        LinearLayout mapCard = card();
        LinearLayout mapRow = new LinearLayout(this);
        mapRow.setOrientation(LinearLayout.HORIZONTAL);
        labelsColumn = new LinearLayout(this);
        labelsColumn.setOrientation(LinearLayout.VERTICAL);
        labelsColumn.setLayoutParams(new LinearLayout.LayoutParams(
                dp(Logic.labelColumnWidthDp(screenWidthDp())),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        mapRow.addView(labelsColumn);
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mapView = new StripMapView(this);
        mapView.setPxPerMeter(savedPxPerMeter);
        mapView.setListener(new StripMapView.Listener() {
            @Override public void onSegmentTap(Model.Segment s) { showSegmentDetail(s); }
            @Override public void onGapTap(String side, Model.WorkType type,
                                           Logic.Interval gap, boolean marked) {
                showGapDialog(side, type, gap, marked);
            }
            @Override public void onExclusionTap(Model.Exclusion e) { showExclusionDetail(e); }
        });
        mapView.setCumulative(viewCumulative);
        hsv.addView(mapView);
        // Beri tahu strip map area yang benar-benar terlihat agar label
        // tepi tidak setengah terpotong saat digeser.
        hsv.getViewTreeObserver().addOnScrollChangedListener(() ->
                mapView.setVisibleRange(hsv.getScrollX(), hsv.getWidth()));
        hsv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) ->
                mapView.setVisibleRange(hsv.getScrollX(), hsv.getWidth()));
        mapRow.addView(hsv);
        mapCard.addView(mapRow);
        legendBox = new LinearLayout(this);
        legendBox.setOrientation(LinearLayout.VERTICAL);
        mapCard.addView(legendBox);
        detailBox.addView(mapCard);

        detailBox.addView(tv("Rekap per Sisi & Jenis", 17, true, 0xFF1B3A24));
        recapBox = new LinearLayout(this);
        recapBox.setOrientation(LinearLayout.VERTICAL);
        detailBox.addView(recapBox);

        detailBox.addView(tv("Volume Terpasang", 17, true, 0xFF1B3A24));
        volumeBox = new LinearLayout(this);
        volumeBox.setOrientation(LinearLayout.VERTICAL);
        detailBox.addView(volumeBox);

        detailBox.addView(tv("Daftar Segmen Pekerjaan", 17, true, 0xFF1B3A24));
        segmentBox = new LinearLayout(this);
        segmentBox.setOrientation(LinearLayout.VERTICAL);
        detailBox.addView(segmentBox);

        detailBox.addView(tv("Daftar Sisa & Pengecualian", 17, true, 0xFF1B3A24));
        sisaBox = new LinearLayout(this);
        sisaBox.setOrientation(LinearLayout.VERTICAL);
        detailBox.addView(sisaBox);

        content.addView(tv("Data tersimpan lokal di HP ini. Tidak memakai GPS, sensor, kamera, atau internet.",
                12, false, 0xFF78909C));
        content.addView(poweredByFooter());
    }

    /** Logo kecil di paling bawah halaman utama: identitas pembuat
     *  tanpa mengganggu strip map, volume, dan laporan. */
    private LinearLayout poweredByFooter() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, dp(18), 0, dp(8));
        ImageView logo = new ImageView(this);
        logo.setContentDescription("Logo JaGir9");
        Bitmap bitmap = loadJaGir9Logo();
        if (bitmap != null) logo.setImageBitmap(bitmap);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(46), dp(46));
        logoLp.setMargins(0, 0, dp(10), 0);
        logo.setLayoutParams(logoLp);
        row.addView(logo);
        TextView label = tv("Powered by JaGir9", 15, true, 0xFF455A64);
        label.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(label);
        return row;
    }

    private Bitmap loadJaGir9Logo() {
        try (InputStream in = getResources().openRawResource(R.raw.logo_jagir9);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) >= 0) out.write(buffer, 0, n);
            byte[] png = Base64.decode(out.toString("UTF-8"), Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(png, 0, png.length);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- Banyak pekerjaan / lokasi ----------
    private String jobText(Workspace.Entry e, boolean active) {
        e.ensureLocations();
        if (e.locations.size() > 1) {
            return e.label + " • " + e.project.locationShort()
                    + "\n" + e.locations.size() + " lokasi • CPCL total "
                    + Logic.formatMeters(e.totalCpcl()) + " • "
                    + Logic.formatNumberId(Logic.totalMLari(e.totalCpcl()))
                    + " m lari" + (active ? " • aktif" : "");
        }
        return Logic.jobSummaryText(e.label, e.project.locationShort(),
                e.project.effectiveCpcl(), e.project.totalMLari(),
                e.project.staStart, e.project.staEnd, active);
    }

    private Button locationTabButton(String text, boolean active, boolean add,
                                     View.OnClickListener click) {
        Button b = btn(text, click);
        b.setMinWidth(dp(add ? 132 : 150));
        b.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(active ? 0xFF1B3A24 : add ? 0xFFFFF3E0 : Color.WHITE);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(2), add ? 0xFFF28C28 : 0xFF1B3A24);
        b.setBackground(bg);
        b.setTextColor(active ? Color.WHITE : add ? 0xFF8D5A2B : 0xFF1B3A24);
        return b;
    }

    private void refreshLocations() {
        if (locationTabsBox == null) return;
        Workspace.Entry entry = workspace.activeEntry();
        entry.ensureLocations();
        project = entry.activeLocation().project;
        locationTabsBox.removeAllViews();
        if (entry.locations.size() > 1) {
            locationTabsBox.addView(locationTabButton("SEMUA", entry.showAll, false, v -> {
                entry.showAll = true;
                saveAndRefresh();
            }));
        }
        for (Workspace.Location loc : entry.locations) {
            boolean active = !entry.showAll && loc.id == entry.activeLocationId;
            Button tab = locationTabButton(loc.label + "\n"
                    + Logic.formatSta(loc.project.staStart) + "–"
                    + Logic.formatSta(loc.project.staEnd), active, false, v -> {
                entry.setActiveLocation(loc.id);
                project = workspace.activeProject();
                saveAndRefresh();
            });
            tab.setOnLongClickListener(v -> {
                showLocationActions(loc);
                return true;
            });
            locationTabsBox.addView(tab);
        }
        locationTabsBox.addView(locationTabButton("+ LOKASI\n"
                + entry.nextLocationLabel().replace("Lokasi ", "tambah "),
                false, true, v -> showAddLocationDialog()));
        if (entry.showAll && entry.locations.size() > 1) {
            activeLocationText.setText("Tampilan SEMUA — total gabungan di bawah. "
                    + "Untuk mengisi, ketuk Lokasi A/B/C yang mau diisi.");
        } else {
            Workspace.Location loc = entry.activeLocation();
            activeLocationText.setText("Sedang diisi: " + loc.label.toUpperCase(Locale.US)
                    + "\nCPCL " + Logic.formatMeters(loc.project.effectiveCpcl())
                    + " • STA " + Logic.formatSta(loc.project.staStart)
                    + "–" + Logic.formatSta(loc.project.staEnd));
        }
    }

    private boolean requireActiveLocation() {
        Workspace.Entry entry = workspace.activeEntry();
        if (entry != null && entry.showAll && entry.locations.size() > 1) {
            toast("Pilih Lokasi A/B/C dulu. Tampilan SEMUA hanya untuk melihat total.");
            return false;
        }
        return true;
    }

    private void showLocationActions(Workspace.Location loc) {
        Workspace.Entry entry = workspace.activeEntry();
        String[] items = entry.locations.size() > 1
                ? new String[]{"Buka", "Edit Lokasi Ini", "Hapus Lokasi Ini"}
                : new String[]{"Buka", "Edit Lokasi Ini"};
        showResponsive(new AlertDialog.Builder(this)
                .setTitle(loc.label)
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        entry.setActiveLocation(loc.id);
                        project = workspace.activeProject();
                        saveAndRefresh();
                    } else if (which == 1) {
                        entry.setActiveLocation(loc.id);
                        project = workspace.activeProject();
                        save();
                        refresh();
                        showProjectDialog();
                    } else {
                        confirmAction("Hapus " + loc.label
                                + " beserta segmen, pengecualian, dan titik ukurnya? "
                                + "Lokasi lain dalam PokTan ini tidak ikut terhapus.", () -> {
                            entry.deleteLocation(loc.id);
                            project = workspace.activeProject();
                            saveAndRefresh();
                            toast(loc.label + " dihapus");
                        });
                    }
                }));
    }

    private void showAddLocationDialog() {
        Workspace.Entry entry = workspace.activeEntry();
        entry.ensureLocations();
        LinearLayout box = formBox();
        EditText name = input("Nama lokasi", entry.nextLocationLabel(), false);
        EditText cpcl = input("CPCL dalam meter, mis. 125", "", true);
        EditText staStart = input("STA awal, mis. 0+000 atau -0+120", "0+000", true);
        TextView computed = tv("", 13, true, 0xFF2E7D32);
        Runnable update = () -> {
            try {
                double cpclVal = Logic.parseCpcl(cpcl.getText().toString());
                double start = Logic.parseSta(staStart.getText().toString());
                computed.setText("STA akhir otomatis: "
                        + Logic.formatSta(Logic.staEndFromCpcl(start, cpclVal))
                        + " • total " + Logic.formatNumberId(Logic.totalMLari(cpclVal))
                        + " m lari");
            } catch (Exception e) {
                computed.setText("Isi CPCL dan STA awal. STA minus juga bisa, mis. -0+120.");
            }
        };
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { update.run(); }
            @Override public void afterTextChanged(Editable s) {}
        };
        cpcl.addTextChangedListener(watcher);
        staStart.addTextChangedListener(watcher);
        box.addView(tv("Masih di " + entry.label, 14, true, 0xFF1B3A24));
        box.addView(tv("Nama lokasi", 13, true, 0xFF37474F)); box.addView(name);
        box.addView(tv("CPCL (m)", 13, true, 0xFF37474F)); box.addView(cpcl);
        box.addView(tv("STA awal", 13, true, 0xFF37474F)); box.addView(staStart);
        box.addView(computed);
        update.run();
        showForm(new AlertDialog.Builder(this)
                .setTitle("Tambah Lokasi")
                .setView(scrollOf(box))
                .setNegativeButton("Batal", null)
                .setPositiveButton("Simpan Lokasi", null), () -> {
                    try {
                        double cpclVal = Logic.parseCpcl(cpcl.getText().toString());
                        double start = Logic.parseSta(staStart.getText().toString());
                        Workspace.Location loc = entry.addLocation(
                                name.getText().toString(), cpclVal, start);
                        project = workspace.activeProject();
                        saveAndRefresh();
                        toast(loc.label + " dibuat dan langsung aktif");
                        return true;
                    } catch (IllegalArgumentException e) {
                        toast(e.getMessage());
                        return false;
                    }
                });
    }

    private void refreshAllLocations() {
        if (allLocationsBox == null) return;
        allLocationsBox.removeAllViews();
        Workspace.Entry entry = workspace.activeEntry();
        entry.ensureLocations();
        boolean show = entry.showAll && entry.locations.size() > 1;
        allLocationsBox.setVisibility(show ? View.VISIBLE : View.GONE);
        if (detailBox != null) detailBox.setVisibility(show ? View.GONE : View.VISIBLE);
        if (!show) return;
        Workspace.Combined combined = Workspace.combined(entry);
        LinearLayout total = card();
        total.addView(tv("TOTAL GABUNGAN POKTAN", 18, true, 0xFF1B3A24));
        total.addView(tv("CPCL total " + Logic.formatMeters(combined.cpclTotal)
                + " • " + Logic.formatNumberId(combined.totalMLari) + " m lari • "
                + entry.locations.size() + " lokasi", 14, false, 0xFF546E5A));
        for (Model.WorkType type : entry.locations.get(0).project.types) {
            Logic.RecapTotal r = combined.recapByType.get(type.id);
            if (r == null) continue;
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(0, dp(5), 0, 0);
            line.addView(swatch(type.color, 0));
            TextView text = tv(type.name + ": selesai "
                    + Logic.formatNumberId(r.selesaiTotal) + " / "
                    + Logic.formatNumberId(r.totalBersih) + " m lari • sisa "
                    + Logic.formatNumberId(r.sisaTotal) + " • "
                    + Logic.formatPercent(r.persenTotal), 14, false, 0xFF263238);
            text.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            line.addView(text);
            total.addView(line);
            ProgressBar bar = new ProgressBar(this, null,
                    android.R.attr.progressBarStyleHorizontal);
            bar.setMax(1000);
            bar.setProgress((int) Math.round(r.persenTotal * 10));
            bar.getProgressDrawable().setTint(type.color);
            bar.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(10)));
            total.addView(bar);
        }
        allLocationsBox.addView(total);

        LinearLayout material = shadeBox(0xFF1B3A24, 12);
        material.addView(tv("HASIL AKHIR MATERIAL GABUNGAN", 17, true, 0xFFFFD54F));
        material.addView(tv("Batu " + Volume.fmtVol(combined.batu) + " m³"
                + "\nPasir " + Volume.fmtVol(combined.pasir) + " m³"
                + "\nSemen " + Volume.fmtKg(combined.semenKg) + " kg = "
                + combined.semenZakBulat + " zak"
                + "\nPlesteran " + Volume.fmtArea(combined.plesterTotal) + " m²"
                + "\nAcian " + Volume.fmtArea(combined.acianTotal) + " m²"
                + "\nPasangan Batu " + Volume.fmtVol(combined.pasanganTotal) + " m³",
                15, true, Color.WHITE));
        material.addView(tv("Jumlah semua lokasi. Rincian per lokasi ada di kartu bawah "
                + "dan halaman depan PDF.", 12, false, 0xFFD7E8D7));
        allLocationsBox.addView(material);

        for (Workspace.Location loc : entry.locations) {
            Model.Project p = loc.project;
            Volume.Result vr = Volume.compute(p);
            LinearLayout locCard = card();
            locCard.setOnClickListener(v -> {
                entry.setActiveLocation(loc.id);
                project = workspace.activeProject();
                saveAndRefresh();
            });
            locCard.addView(tv(loc.label.toUpperCase(Locale.US)
                    + "  •  ketuk untuk isi", 17, true, 0xFF1B3A24));
            locCard.addView(tv("CPCL " + Logic.formatMeters(p.effectiveCpcl())
                    + " • STA " + Logic.formatSta(p.staStart) + "–"
                    + Logic.formatSta(p.staEnd), 13, false, 0xFF546E5A));
            for (Model.WorkType type : p.types) {
                Logic.RecapTotal r = Logic.recapTotal(p.effectiveCpcl(),
                        p.staStart, p.staEnd,
                        p.segmentIntervals(Logic.SIDE_LEFT, type.id),
                        p.segmentIntervals(Logic.SIDE_RIGHT, type.id),
                        p.exclusionIntervals(Logic.SIDE_LEFT, type.id),
                        p.exclusionIntervals(Logic.SIDE_RIGHT, type.id));
                locCard.addView(tv(type.name + " " + Logic.formatPercent(r.persenTotal)
                        + " (" + Logic.formatNumberId(r.selesaiTotal) + " / "
                        + Logic.formatNumberId(r.totalBersih) + " m lari)",
                        13, false, 0xFF263238));
                ProgressBar bar = new ProgressBar(this, null,
                        android.R.attr.progressBarStyleHorizontal);
                bar.setMax(1000);
                bar.setProgress((int) Math.round(r.persenTotal * 10));
                bar.getProgressDrawable().setTint(type.color);
                bar.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(8)));
                locCard.addView(bar);
            }
            locCard.addView(tv("Pasangan " + Volume.fmtVol(vr.pasanganTotal) + " m³"
                    + " • Plesteran " + Volume.fmtArea(vr.plesterTotal) + " m²"
                    + " • Acian " + Volume.fmtArea(vr.acianTotal) + " m²"
                    + "\nBatu " + Volume.fmtVol(vr.batu) + " m³"
                    + " • Pasir " + Volume.fmtVol(vr.pasirTotal) + " m³"
                    + " • Semen " + Volume.fmtKg(vr.semenTotalKg) + " kg ("
                    + vr.semenZakBulat + " zak)", 13, true, 0xFF1B5E20));
            allLocationsBox.addView(locCard);
        }
    }

    /** Perbarui tombol pemilih (tampil 1 aktif) + daftar dialog bila terbuka. */
    private void refreshJobs() {
        if (jobPickerButton == null) return;
        Workspace.Entry activeEntry = workspace.activeEntry();
        jobPickerButton.setText(jobText(activeEntry, true) + "  \u25be");
        jobPickerButton.setTextColor(Color.WHITE);
        GradientDrawable pickerBg = new GradientDrawable();
        pickerBg.setColor(0xFF2E7D32);
        pickerBg.setCornerRadius(dp(12));
        pickerBg.setStroke(dp(2), 0xFF1B5E20);
        jobPickerButton.setBackground(pickerBg);
        if (jobPickerDialog != null && jobPickerDialog.isShowing())
            refreshJobDialogList(false);
    }

    /**
     * Dialog pemilih pekerjaan (v1.8). Daftar berada di jendela
     * tersendiri dengan ScrollView sendiri — tidak ada ScrollView
     * halaman utama di atasnya, jadi tidak ada konflik gesture
     * nested scroll yang membuat daftar macet (cacat v1.6/v1.7:
     * listener baris melarang ScrollView daftar meng-intercept
     * gerakan dari baris, sehingga scroll tidak jalan sampai
     * daftar ditutup-dibuka lagi).
     */
    private void openJobPickerDialog(String initialQuery) {
        if (jobPickerDialog != null && jobPickerDialog.isShowing()) return;
        jobPicker.open();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(8), dp(16), dp(4));

        jobSearchBox = new EditText(this);
        jobSearchBox.setHint("Cari pekerjaan: nama, PokTan, D.I., desa, CPCL…");
        jobSearchBox.setSingleLine(true);
        jobSearchBox.setTextSize(16);
        jobSearchBox.setInputType(InputType.TYPE_CLASS_TEXT);
        jobSearchBox.setMinHeight(dp(52));
        jobSearchBox.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (initialQuery != null && !initialQuery.isEmpty())
            jobSearchBox.setText(initialQuery);
        jobSearchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                // Saring saja; jangan auto-scroll melawan pengguna.
                refreshJobDialogList(false);
                if (jobDialogScroll != null) jobDialogScroll.scrollTo(0, 0);
            }
        });
        root.addView(jobSearchBox);

        jobDialogListBox = new LinearLayout(this);
        jobDialogListBox.setOrientation(LinearLayout.VERTICAL);
        jobDialogListBox.setPadding(0, dp(6), 0, dp(2));
        jobDialogScroll = new ScrollView(this);
        jobDialogScroll.setFillViewport(false);
        jobDialogScroll.setVerticalScrollBarEnabled(true);
        jobDialogScroll.setScrollbarFadingEnabled(false);
        jobDialogScroll.setVerticalFadingEdgeEnabled(true);
        jobDialogScroll.setFadingEdgeLength(dp(16));
        jobDialogScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        jobDialogScroll.addView(jobDialogListBox);
        root.addView(jobDialogScroll);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Pilih Pekerjaan")
                .setView(root)
                .setNeutralButton("+ Pekerjaan Baru", (d, w) -> addNewJob())
                .setNegativeButton("Tutup", null)
                .create();
        jobPickerDialog = dialog;
        dialog.setOnDismissListener(d -> {
            jobPicker.close();
            if (!jobDialogRebuilding) hideKeyboard();
            jobPickerDialog = null;
            jobDialogListBox = null;
            jobDialogScroll = null;
            jobSearchBox = null;
            refreshJobs();
        });
        dialog.show();
        sizeResponsive(dialog);
        if (dialog.getWindow() != null)
            dialog.getWindow().setSoftInputMode(
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        // Auto-scroll ke aktif hanya sekali saat dialog pertama dibuka.
        refreshJobDialogList(true);
    }

    private void dismissJobPickerDialog() {
        if (jobPickerDialog != null && jobPickerDialog.isShowing())
            jobPickerDialog.dismiss();
    }

    /**
     * Isi ulang daftar di dialog. scrollToActive hanya saat dialog
     * pertama dibuka; penyaringan/refresh tidak menggeser posisi.
     */
    private void refreshJobDialogList(boolean scrollToActive) {
        if (jobDialogListBox == null || jobDialogScroll == null) return;
        jobDialogListBox.removeAllViews();
        String query = jobSearchBox == null ? "" : jobSearchBox.getText().toString();
        List<Workspace.Entry> shown = new ArrayList<>();
        for (Workspace.Entry e : workspace.entries) {
            Model.Project p = e.project;
            if (Logic.jobMatchesSearch(query, e.label, p.name, p.kabupaten,
                    p.kecamatan, p.desa, p.di, p.poktan,
                    Logic.formatMeters(p.effectiveCpcl()),
                    Logic.formatNumberId(p.effectiveCpcl())))
                shown.add(e);
        }
        int activeIndex = 0;
        for (int i = 0; i < shown.size(); i++)
            if (shown.get(i).id == workspace.activeId) activeIndex = i;
        if (shown.isEmpty()) {
            TextView empty = tv("Tidak ada pekerjaan yang cocok dengan \""
                    + query.trim() + "\". Hapus kata kunci untuk melihat semua.",
                    13, false, 0xFF546E5A);
            empty.setPadding(dp(12), dp(14), dp(12), dp(14));
            empty.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            jobDialogListBox.addView(empty);
        }
        for (Workspace.Entry e : shown) {
            boolean active = e.id == workspace.activeId;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(active ? 0xFF2E7D32 : 0xFFF1F5F1);
            bg.setCornerRadius(dp(12));
            bg.setStroke(dp(active ? 2 : 1), active ? 0xFF1B5E20 : 0xFFB9C8BC);
            row.setBackground(bg);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.setMargins(0, dp(3), 0, dp(3));
            row.setLayoutParams(rowLp);
            row.setPadding(dp(12), dp(8), dp(4), dp(8));
            row.setMinimumHeight(dp(64));

            TextView label = tv(jobText(e, active), 13, active,
                    active ? Color.WHITE : 0xFF263238);
            label.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(label);

            final long id = e.id;
            Button menu = new Button(this);
            menu.setText("\u22ee");
            menu.setAllCaps(false);
            menu.setTextSize(18);
            menu.setTextColor(active ? Color.WHITE : 0xFF37474F);
            menu.setBackgroundColor(Color.TRANSPARENT);
            menu.setMinWidth(dp(48));
            menu.setMinHeight(dp(52));
            menu.setContentDescription("Aksi " + e.label);
            menu.setOnClickListener(v -> showJobActions(id));
            row.addView(menu);

            // Tanpa listener sentuh khusus: ScrollView dialog bebas
            // meng-intercept gerakan scroll dari baris (ketuk tetap
            // memilih, geser tetap scroll, fling tidak nyangkut).
            row.setOnClickListener(v -> {
                jobPicker.select(id);
                dismissJobPickerDialog();
                openJob(id);
            });
            row.setOnLongClickListener(v -> { showJobActions(id); return true; });
            jobDialogListBox.addView(row);
        }
        // Batas tampil: maks 5 baris dan ~50% layar, muat di dialog.
        double density = getResources().getDisplayMetrics().density;
        int listWidthPx = dp(Math.max(200,
                Logic.dialogWidthDp(screenWidthDp()) - 32));
        List<Double> rowHeightsDp = new ArrayList<>();
        int widthSpec = View.MeasureSpec.makeMeasureSpec(
                Math.max(1, listWidthPx), View.MeasureSpec.EXACTLY);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        for (int i = 0; i < jobDialogListBox.getChildCount(); i++) {
            View row = jobDialogListBox.getChildAt(i);
            row.measure(widthSpec, heightSpec);
            LinearLayout.LayoutParams lp =
                    (LinearLayout.LayoutParams) row.getLayoutParams();
            rowHeightsDp.add((row.getMeasuredHeight() + lp.topMargin + lp.bottomMargin)
                    / density);
        }
        double visibleDp = Logic.jobPickerDialogListHeightDp(
                rowHeightsDp, 8, availableHeightDp());
        jobDialogScroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp((float) visibleDp)));
        if (scrollToActive && query.trim().isEmpty()) {
            final double scrollDp = Logic.dropdownInitialScrollDp(
                    rowHeightsDp, 8, activeIndex, visibleDp);
            final ScrollView sc = jobDialogScroll;
            sc.post(() -> sc.scrollTo(0, dp((float) scrollDp)));
        }
    }

    private void openJob(long id) {
        if (workspace.setActive(id)) {
            project = workspace.activeProject();
            saveAndRefresh();
        }
    }

    private void addNewJob() {
        dismissJobPickerDialog();
        hideKeyboard();
        Workspace.Entry e = workspace.addNew();
        project = workspace.activeProject();
        saveAndRefresh();
        toast(e.label + " dibuat — isi lokasi dan CPCL-nya");
        showProjectDialog();
    }

    private void showJobActions(long id) {
        Workspace.Entry e = workspace.entryById(id);
        if (e == null) return;
        String[] items = {"Buka", "Ganti Nama", "Duplikat", "Hapus"};
        showResponsive(new AlertDialog.Builder(this)
                .setTitle(e.label)
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        dismissJobPickerDialog();
                        openJob(id);
                    } else if (which == 1) {
                        dismissJobPickerDialog();
                        showRenameJobDialog(id);
                    } else if (which == 2) {
                        // Dialog pemilih tetap terbuka, daftar diperbarui.
                        if (jobSearchBox != null) jobSearchBox.setText("");
                        Workspace.Entry copy = workspace.duplicate(id);
                        project = workspace.activeProject();
                        saveAndRefresh();
                        toast("Diduplikat jadi " + copy.label);
                    } else {
                        if (workspace.entries.size() <= 1) {
                            toast("Pekerjaan terakhir tidak bisa dihapus. "
                                    + "Buat pekerjaan baru dulu, atau kosongkan isinya.");
                        } else {
                            confirmAction("Hapus " + e.label + " beserta semua segmennya? "
                                    + "Pekerjaan lain tidak ikut terhapus.", () -> {
                                workspace.delete(id);
                                project = workspace.activeProject();
                                saveAndRefresh();
                                toast(e.label + " dihapus");
                            });
                        }
                    }
                }));
    }

    private void showRenameJobDialog(long id) {
        Workspace.Entry e = workspace.entryById(id);
        if (e == null) return;
        LinearLayout box = formBox();
        EditText name = input("Nama pekerjaan / lokasi", e.label, false);
        box.addView(name);
        showForm(new AlertDialog.Builder(this)
                .setTitle("Ganti Nama Pekerjaan")
                .setView(scrollOf(box))
                .setNegativeButton("Batal", null)
                .setPositiveButton("Simpan", null), () -> {
                    if (workspace.rename(id, name.getText().toString())) {
                        saveAndRefresh();
                        return true;
                    }
                    toast("Nama tidak boleh kosong");
                    return false;
                });
    }

    private void setViewCumulative(boolean cumulative) {
        viewCumulative = cumulative;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putBoolean("view_cumulative", cumulative).apply();
        if (mapView != null) mapView.setCumulative(cumulative);
        refreshModeButtons();
    }

    private void refreshModeButtons() {
        if (modeDateButton == null || modeCumulativeButton == null) return;
        modeDateButton.setBackgroundColor(viewCumulative ? 0xFFE0E0E0 : 0xFF2E7D32);
        modeDateButton.setTextColor(viewCumulative ? 0xFF263238 : Color.WHITE);
        modeCumulativeButton.setBackgroundColor(viewCumulative ? 0xFF2E7D32 : 0xFFE0E0E0);
        modeCumulativeButton.setTextColor(viewCumulative ? Color.WHITE : 0xFF263238);
    }

    private void setZoom(float v) {
        mapView.setPxPerMeter(v);
        zoomLabel.setText(String.format(Locale.US, "%.1fx", mapView.getPxPerMeter() / 3f)
                .replace('.', ','));
    }

    // ---------- Refresh ----------
    private void refresh() {
        project = workspace.activeProject();
        refreshJobs();
        refreshLocations();
        refreshAllLocations();
        refreshModeButtons();
        if (mapView != null) mapView.setCumulative(viewCumulative);
        StringBuilder sb = new StringBuilder();
        Workspace.Entry activeEntry = workspace.activeEntry();
        sb.append(activeEntry.label).append("\n");
        if (activeEntry.locations.size() > 1) {
            sb.append(activeEntry.showAll ? "SEMUA LOKASI" :
                    activeEntry.activeLocation().label).append("\n");
        }
        sb.append(Model.locationHeader(project));
        if (project.name.trim().isEmpty() && project.kecamatan.trim().isEmpty()
                && project.desa.trim().isEmpty() && project.di.trim().isEmpty()
                && project.poktan.trim().isEmpty()) {
            sb.append("Data lokasi belum diisi — ketuk Edit Lokasi.\n");
        }
        summaryText.setText(sb.toString().trim());

        List<String> warnings = computeWarnings();
        warningText.setText(warnings.isEmpty() ? "" :
                "⚠ " + String.join("\n⚠ ", warnings));
        warningText.setVisibility(warnings.isEmpty() ? View.GONE : View.VISIBLE);

        mapView.setProject(project);
        setZoom(mapView.getPxPerMeter());
        refreshLabels();
        refreshLegend();
        refreshRecap();
        refreshVolume();
        refreshSegments();
        refreshSisa();
    }

    private void refreshLabels() {
        labelsColumn.removeAllViews();
        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) mapView.rulerHeightPx()));
        labelsColumn.addView(spacer);
        for (StripMapView.Row row : StripMapView.rows(project)) {
            TextView label = tv(row.label(), 11, true, 0xFF37474F);
            label.setGravity(Gravity.CENTER_VERTICAL);
            label.setMaxLines(3);
            label.setPadding(0, 0, dp(6), 0);
            label.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, (int) mapView.rowHeightPx()));
            labelsColumn.addView(label);
        }
    }

    private View swatch(final int color, final int style) {
        // Arsir (belum dikerjakan / pengecualian) digambar persis seperti
        // pita strip map + legenda ekspor: satu warna, satu alpha, arsir
        // yang sama, bukan kotak pekat/hitam.
        View v = new View(this) {
            @Override protected void onDraw(Canvas c) {
                super.onDraw(c);
                if (style != 1 && style != 2) return;
                RectF r = new RectF(1, 1, getWidth() - 1, getHeight() - 1);
                if (style == 2) {
                    StripMapView.drawExclusionSwatch(c, r, color, dp(14));
                } else {
                    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(StripMapView.withAlpha(color, 60));
                    c.drawRect(r, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(1f, dp(1)));
                    p.setColor(color);
                    c.save();
                    c.clipRect(r);
                    float gap = Math.max(5f, dp(6));
                    for (float x = r.left - r.height(); x < r.right; x += gap)
                        c.drawLine(x, r.bottom, x + r.height(), r.top, p);
                    c.restore();
                    c.drawRect(r, p);
                }
            }
        };
        if (style == 3) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.WHITE);
            bg.setStroke(dp(2), color, dp(4), dp(3));
            bg.setCornerRadius(dp(3));
            v.setBackground(bg);
        } else if (style == 0) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(color);
            bg.setStroke(dp(1), StripMapView.darken(color));
            bg.setCornerRadius(dp(3));
            v.setBackground(bg);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(30), dp(18));
        lp.setMargins(0, 0, dp(8), 0);
        v.setLayoutParams(lp);
        return v;
    }

    private void refreshLegend() {
        legendBox.removeAllViews();
        legendBox.addView(tv("Legenda warna:", 13, true, 0xFF263238));
        List<String> names = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        List<Integer> styles = new ArrayList<>();
        for (Model.WorkType t : project.types) { names.add(t.name); colors.add(t.color); styles.add(0); }
        names.add("Belum dikerjakan"); colors.add(project.colorUnfinished); styles.add(1);
        names.add("Pengecualian (jalan umum dll)"); colors.add(project.colorExclusion); styles.add(2);
        names.add("Belum diisi"); colors.add(project.colorUnfilled); styles.add(3);
        int legendCols = Logic.legendColumns(screenWidthDp(), fontScale());
        for (int i = 0; i < names.size(); i += legendCols) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(3), 0, dp(3));
            for (int j = i; j < Math.min(i + legendCols, names.size()); j++) {
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.HORIZONTAL);
                cell.setGravity(Gravity.CENTER_VERTICAL);
                cell.setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                cell.addView(swatch(colors.get(j), styles.get(j)));
                TextView legendName = tv(names.get(j), 12, false, 0xFF263238);
                legendName.setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                cell.addView(legendName);
                row.addView(cell);
            }
            legendBox.addView(row);
        }
    }

    private Logic.Recap recapFor(String side, Model.WorkType type) {
        return Logic.recap(project.staStart, project.staEnd,
                project.segmentIntervals(side, type.id),
                project.exclusionIntervals(side, type.id));
    }

    private Logic.RecapTotal recapTotalFor(Model.WorkType type) {
        return Logic.recapTotal(project.effectiveCpcl(), project.staStart, project.staEnd,
                project.segmentIntervals(Logic.SIDE_LEFT, type.id),
                project.segmentIntervals(Logic.SIDE_RIGHT, type.id),
                project.exclusionIntervals(Logic.SIDE_LEFT, type.id),
                project.exclusionIntervals(Logic.SIDE_RIGHT, type.id));
    }

    private void refreshRecap() {
        recapBox.removeAllViews();
        // Kartu total m lari kiri + kanan (CPCL x 2).
        LinearLayout total = card();
        total.addView(tv("Total m Lari (Kiri + Kanan)", 15, true, 0xFF1B3A24));
        double cpcl = project.effectiveCpcl();
        total.addView(tv("CPCL " + Logic.formatMeters(cpcl)
                + " • target kiri " + Logic.formatMeters(cpcl)
                + " • target kanan " + Logic.formatMeters(cpcl)
                + "\nTotal target kotor " + Logic.formatNumberId(project.totalMLari())
                + " m lari", 13, false, 0xFF263238));
        for (Model.WorkType type : project.types) {
            Logic.RecapTotal t = recapTotalFor(type);
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(0, dp(4), 0, 0);
            line.addView(swatch(type.color, 0));
            StringBuilder txt = new StringBuilder();
            txt.append(type.name)
                    .append(": selesai ").append(Logic.formatNumberId(t.selesaiTotal))
                    .append(" m lari (kiri ").append(Logic.formatMeters(t.selesaiKiri))
                    .append(" + kanan ").append(Logic.formatMeters(t.selesaiKanan)).append(")")
                    .append(" • sisa ").append(Logic.formatNumberId(t.sisaTotal)).append(" m lari")
                    .append(" • ").append(Logic.formatPercent(t.persenTotal));
            if (t.adaPengecualian()) {
                txt.append("\n  pengecualian kiri ").append(Logic.formatMeters(t.pengecualianKiri))
                        .append(" • kanan ").append(Logic.formatMeters(t.pengecualianKanan))
                        .append(" • target bersih total ")
                        .append(Logic.formatNumberId(t.totalBersih)).append(" m lari")
                        .append(" (kotor ").append(Logic.formatNumberId(t.totalKotor)).append(")");
            }
            TextView totalText = tv(txt.toString(), 13, false, 0xFF263238);
            totalText.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            line.addView(totalText);
            total.addView(line);
            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(1000);
            bar.setProgress((int) Math.round(t.persenTotal * 10));
            bar.getProgressDrawable().setTint(type.color);
            bar.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(10)));
            total.addView(bar);
        }
        recapBox.addView(total);
        for (String side : new String[]{Logic.SIDE_LEFT, Logic.SIDE_RIGHT}) {
            LinearLayout box = card();
            box.addView(tv("Sisi " + Logic.sideLabel(side), 15, true, 0xFF1B3A24));
            for (Model.WorkType type : project.types) {
                Logic.Recap r = recapFor(side, type);
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.setGravity(Gravity.CENTER_VERTICAL);
                line.setPadding(0, dp(4), 0, 0);
                line.addView(swatch(type.color, 0));
                TextView sideText = tv(type.name + ": selesai " + Logic.formatMeters(r.selesai)
                        + " • belum " + Logic.formatMeters(r.belum)
                        + " • pengecualian " + Logic.formatMeters(r.exclusionLength)
                        + " • target bersih " + Logic.formatMeters(r.targetBersih)
                        + (r.exclusionLength > Logic.EPS
                                ? " (kotor " + Logic.formatMeters(r.projectLength) + ")" : "")
                        + " \u2022 " + Logic.formatPercent(r.persen), 13, false, 0xFF263238);
                sideText.setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                line.addView(sideText);
                box.addView(line);
                ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                bar.setMax(1000);
                bar.setProgress((int) Math.round(r.persen * 10));
                bar.getProgressDrawable().setTint(type.color);
                bar.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(10)));
                box.addView(bar);
            }
            recapBox.addView(box);
        }
    }

    // ---------- Volume terpasang rapi (v2.5) ----------
    private LinearLayout shadeBox(int color, int radiusDp) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radiusDp));
        box.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        box.setLayoutParams(lp);
        return box;
    }

    private TextView cellText(String text, float size, boolean bold, int color,
                              float weight, boolean right) {
        TextView t = tv(text, size, bold, color);
        t.setGravity(right ? Gravity.END : Gravity.START);
        t.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, weight));
        t.setPadding(dp(4), dp(3), dp(4), dp(3));
        return t;
    }

    private LinearLayout tableRow(String[] row, boolean header, boolean zebra) {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        if (header) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF1B3A24);
            bg.setCornerRadius(dp(6));
            line.setBackground(bg);
        } else if (zebra) {
            line.setBackgroundColor(0xFFF0F4F0);
        }
        boolean strong = header || row[0].startsWith("Volume")
                || row[0].startsWith("Luas");
        line.addView(cellText(row[0], 13, strong,
                header ? Color.WHITE : 0xFF263238, 2.2f, false));
        for (int i = 1; i < 4; i++)
            line.addView(cellText(row[i], 13, header || i == 3,
                    header ? Color.WHITE : 0xFF263238, 1f, true));
        return line;
    }

    private void refreshVolume() {
        if (volumeBox == null) return;
        volumeBox.removeAllViews();
        Volume.Result r = Volume.compute(project);
        LinearLayout box = card();
        box.addView(tv("Volume Terpasang", 16, true, 0xFF1B3A24));
        if (!r.hasPoints()) {
            box.addView(tv("Belum ada titik ukur STA \u2022 volume terpasang 0. "
                    + "Tambahkan titik ukur (a1, a2, b1, b2, H, t) untuk mulai "
                    + "menghitung; titik berikutnya digabung dan dirata-rata "
                    + "dengan titik lama, bisa dilanjutkan kapan pun.",
                    13, false, 0xFF546E5A));
        } else {
            box.addView(tv(r.pointCount + " titik ukur STA digabung rata-rata",
                    12, false, 0xFF546E5A));
            for (int i = 0; i < project.points.size(); i++) {
                Model.MeasurePoint pt = project.points.get(i);
                LinearLayout pointCard = card();
                TextView title = tv(Volume.pointTitle(pt, i), 14, true, 0xFF263238);
                title.setOnClickListener(v -> showPointDialog(pt));
                pointCard.addView(title);
                pointCard.addView(tv(Volume.pointDims(pt), 12, false, 0xFF546E5A));
                addButtonGrid(pointCard,
                        btn("Edit", v -> showPointDialog(pt)),
                        btn("Hapus", v -> confirmDelete(
                                "Hapus titik ukur ini? Rata-rata dan volume "
                                        + "akan dihitung ulang dari titik yang tersisa.",
                                () -> {
                                    project.points.remove(pt);
                                    saveAndRefresh();
                                })));
                box.addView(pointCard);
            }
            // Kotak rata-rata dimensi.
            LinearLayout avg = shadeBox(0xFFE8F0E9, 10);
            avg.addView(tv("Rata-rata dari " + r.pointCount + " titik ukur (m)",
                    13, true, 0xFF1B3A24));
            String[][] cells = Volume.averageCells(r);
            for (int row = 0; row < 2; row++) {
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                for (int i = 0; i < cells[row].length; i++) {
                    TextView c = cellText(cells[row][i], row == 0 ? 12 : 13,
                            true, row == 0 ? 0xFF546E5A : 0xFF263238, 1f, false);
                    c.setGravity(Gravity.CENTER);
                    line.addView(c);
                }
                avg.addView(line);
            }
            box.addView(avg);
            // Sket rata-rata hasil akhir, sama seperti ekspor.
            box.addView(tv("Sket rata-rata dari " + r.pointCount
                    + " titik ukur", 13, true, 0xFF37474F));
            DimensionSketchView avgSketch = new DimensionSketchView(this,
                    typeColor(3, "Plesteran", Model.COLOR_PLESTERAN),
                    typeColor(4, "Acian", Model.COLOR_ACIAN));
            String[] avgValues = Volume.averageSketchValues(r);
            avgSketch.setValues(avgValues[0], avgValues[1], avgValues[2],
                    avgValues[3], avgValues[4], avgValues[5],
                    avgValues[6], avgValues[7]);
            avgSketch.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            box.addView(avgSketch);
            // Tabel hasil Kiri | Kanan | Total.
            java.util.List<String[]> rows = Volume.tableRows(project, r);
            for (int i = 0; i < rows.size(); i++)
                box.addView(tableRow(rows.get(i), i == 0, i % 2 == 0));
            if (r.pasanganType == null || r.plesterType == null
                    || r.acianType == null)
                box.addView(tv("Catatan: ada jenis Pasangan Batu/Plesteran/Acian "
                        + "yang tidak ditemukan, panjang otomatisnya 0 "
                        + "(pakai override manual).", 12, false, 0xFFB71C1C));
            // Kotak kesimpulan HASIL AKHIR paling akhir, menonjol.
            LinearLayout hasil = shadeBox(0xFF1B3A24, 12);
            hasil.addView(tv("HASIL AKHIR", 15, true, 0xFFFFD54F));
            for (String[] row : Volume.conclusionRows(r)) {
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.setGravity(Gravity.CENTER_VERTICAL);
                line.addView(cellText(row[0], 13, false, Color.WHITE, 1.5f, false));
                LinearLayout right = new LinearLayout(this);
                right.setOrientation(LinearLayout.VERTICAL);
                right.setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
                TextView value = tv(row[1], 14, true, Color.WHITE);
                value.setGravity(Gravity.END);
                right.addView(value);
                TextView detail = tv(row[2], 11, false, 0xFFC8D8CC);
                detail.setGravity(Gravity.END);
                right.addView(detail);
                line.addView(right);
                hasil.addView(line);
            }
            box.addView(hasil);
        }
        // Rumus & koefisien kecil, bisa dilipat.
        Button toggle = btn(volumeFormulaOpen
                        ? "Detail Rumus & Koefisien \u25B2" : "Detail Rumus & Koefisien \u25BC",
                v -> {
                    volumeFormulaOpen = !volumeFormulaOpen;
                    refreshVolume();
                });
        LinearLayout toggleRow = new LinearLayout(this);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        toggleRow.addView(toggle);
        box.addView(toggleRow);
        if (volumeFormulaOpen) {
            for (Volume.CalcSection section : Volume.detailedSections(project, r)) {
                box.addView(tv(section.title, 13, true, 0xFF1B3A24));
                StringBuilder rumus = new StringBuilder();
                for (String line : section.lines)
                    rumus.append(line).append("\n");
                box.addView(tv(rumus.toString().trim(), 12, false, 0xFF37474F));
            }
            StringBuilder catatan = new StringBuilder();
            for (String line : Volume.detailedNotes(r))
                catatan.append(line).append("\n\n");
            box.addView(tv(catatan.toString().trim(), 12, false, 0xFF546E5A));
        }
        addButtonGrid(box,
                btn("+ Titik Ukur STA", v -> showPointDialog(null)),
                btn("Pengaturan Volume", v -> showVolumeSettingsDialog()));
        volumeBox.addView(box);
    }

    /** Warna jenis pekerjaan aktif dari id bawaan, fallback nama/default. */
    private int typeColor(long id, String name, int fallback) {
        if (project != null && project.types != null) {
            for (Model.WorkType type : project.types)
                if (type.id == id) return type.color;
            for (Model.WorkType type : project.types)
                if (name.equalsIgnoreCase(type.name)) return type.color;
        }
        return fallback;
    }

    /** Form titik ukur: dialog tidak tertutup bila validasi gagal. */
    private void showPointDialog(Model.MeasurePoint existing) {
        if (!requireActiveLocation()) return;
        LinearLayout box = formBox();
        // v3.0: STA dua kotak angka depan + belakang, tanda + default
        // di tengah, tanpa nama bebas. Kosong/0/00/000 semuanya nol.
        String[] staParts = existing != null
                ? Volume.staParts(existing.name) : new String[]{"0", "000"};
        EditText staFront = input("0", staParts[0], false);
        staFront.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        staFront.setGravity(Gravity.CENTER);
        staFront.setTextSize(20);
        staFront.setSelectAllOnFocus(true);
        EditText staBack = input("000", staParts[1], false);
        staBack.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        staBack.setGravity(Gravity.CENTER);
        staBack.setTextSize(20);
        staBack.setSelectAllOnFocus(true);
        TextView staResult = tv("", 15, true, 0xFF1B5E20);
        Runnable updateStaResult = () -> {
            try {
                staResult.setText("Hasil tersimpan: STA " + Volume.composeSta(
                        staFront.getText().toString(), staBack.getText().toString()));
                staResult.setTextColor(0xFF1B5E20);
            } catch (IllegalArgumentException e) {
                staResult.setText("Hasil tersimpan: periksa angka STA");
                staResult.setTextColor(0xFFB71C1C);
            }
        };
        TextWatcher staWatcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { updateStaResult.run(); }
        };
        staFront.addTextChangedListener(staWatcher);
        staBack.addTextChangedListener(staWatcher);
        updateStaResult.run();
        // Penjelasan cara isi tertutup secara default; diklik baru
        // muncul ke bawah, diklik lagi tertutup.
        TextView staHelp = tv("• Angka depan dan belakang boleh kosong, "
                + "0, 00, atau 000 — hasilnya sama.\n"
                + "• Belakang 50 tersimpan STA 0+050.\n"
                + "• Belakang 69,8 tersimpan STA 0+069,8.\n"
                + "• Ke belakang/minus: angka depan isi -0, belakang 050 "
                + "tersimpan STA -0+050.\n"
                + "• Tanda + sudah default di tengah.",
                12, false, 0xFF546E5A);
        staHelp.setVisibility(View.GONE);
        Button staHelpToggle = btn("Cara isi / penjelasan \u25BC", v -> {
            boolean open = staHelp.getVisibility() != View.VISIBLE;
            staHelp.setVisibility(open ? View.VISIBLE : View.GONE);
            ((Button) v).setText(open
                    ? "Cara isi / penjelasan \u25B2" : "Cara isi / penjelasan \u25BC");
        });
        staHelpToggle.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        // Tanggal: titik baru default tanggal sekarang dari HP; klik
        // tanggalnya untuk memilih tahun/bulan/tanggal di kalender.
        // Edit titik lama tetap tanggal tersimpan.
        String todayIso = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .format(new java.util.Date());
        String initialDate = existing != null && existing.date != null
                && !existing.date.isEmpty() ? existing.date : todayIso;
        String[] selectedDateIso = {initialDate};
        Button dateButton = btn("", v -> {
            String cur = selectedDateIso[0];
            if (cur == null || cur.isEmpty()) cur = todayIso;
            String[] pp = cur.split("-");
            new DatePickerDialog(this, (view, y, m, d) -> {
                selectedDateIso[0] = String.format(Locale.US,
                        "%04d-%02d-%02d", y, m + 1, d);
                ((Button) v).setText(Logic.formatDateId(selectedDateIso[0])
                        + "  \u25BC  (klik untuk memilih)");
            }, Integer.parseInt(pp[0]), Integer.parseInt(pp[1]) - 1,
                    Integer.parseInt(pp[2])).show();
        });
        dateButton.setText(Logic.formatDateId(selectedDateIso[0])
                + "  \u25BC  (klik untuk memilih)");
        dateButton.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        dateButton.setTextSize(16);
        EditText a1 = numericInput("a1 lebar atas pasangan kiri (m), mis. 0,308",
                existing != null ? Volume.dimText(existing.a1) : "");
        EditText a2 = numericInput("a2 lebar atas pasangan kanan (m), mis. 0,313",
                existing != null ? Volume.dimText(existing.a2) : "");
        EditText b1 = numericInput("b1 lebar bawah pasangan kiri (m), mis. 0,402",
                existing != null ? Volume.dimText(existing.b1) : "");
        EditText b2 = numericInput("b2 lebar bawah pasangan kanan (m), mis. 0,407",
                existing != null ? Volume.dimText(existing.b2) : "");
        EditText h = numericInput("H tinggi dinding (m), mis. 0,394",
                existing != null ? Volume.dimText(existing.h) : "");
        EditText t = numericInput("t (m), mis. 0,20",
                existing != null ? Volume.dimText(existing.t) : "");
        EditText capB1 = numericInput("B1 lebar bukaan atas saluran (m, boleh kosong)",
                existing != null ? Volume.dimText(existing.capB1) : "");
        EditText capB2 = numericInput("B2 lebar dasar saluran (m, boleh kosong)",
                existing != null ? Volume.dimText(existing.capB2) : "");

        box.addView(tv("STA titik", 13, true, 0xFF37474F));
        LinearLayout staRow = new LinearLayout(this);
        staRow.setOrientation(LinearLayout.HORIZONTAL);
        staRow.setGravity(Gravity.CENTER_VERTICAL);
        staFront.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView plus = tv("+", 24, true, 0xFF1B5E20);
        plus.setGravity(Gravity.CENTER);
        plus.setPadding(dp(10), 0, dp(10), 0);
        staBack.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f));
        staRow.addView(staFront);
        staRow.addView(plus);
        staRow.addView(staBack);
        box.addView(staRow);
        LinearLayout staLabels = new LinearLayout(this);
        staLabels.setOrientation(LinearLayout.HORIZONTAL);
        TextView frontLabel = tv("angka depan", 11, false, 0xFF546E5A);
        frontLabel.setGravity(Gravity.CENTER);
        frontLabel.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView plusLabel = tv("otomatis", 11, true, 0xFF1B5E20);
        plusLabel.setGravity(Gravity.CENTER);
        TextView backLabel = tv("angka belakang", 11, false, 0xFF546E5A);
        backLabel.setGravity(Gravity.CENTER);
        backLabel.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f));
        staLabels.addView(frontLabel);
        staLabels.addView(plusLabel);
        staLabels.addView(backLabel);
        box.addView(staLabels);
        box.addView(staResult);
        box.addView(fullWidthButton(staHelpToggle));
        box.addView(staHelp);
        box.addView(tv("Tanggal ukur", 13, true, 0xFF37474F));
        box.addView(fullWidthButton(dateButton));
        box.addView(tv("Dimensi penampang (meter, koma desimal). "
                + "a = lebar atas pasangan (dipakai plester/acian), "
                + "b = lebar bawah pasangan, 1 = kiri, 2 = kanan.", 12, false, 0xFF546E5A));
        // v3.3: sket tipikal sebagai patokan posisi dimensi. Garis
        // plesteran/acian menyambung atas a1/a2 ke dinding dalam H dan
        // warnanya mengikuti warna jenis pada pekerjaan aktif
        // (default biru #1E88E5 / hijau #43A047).
        box.addView(tv("Sket patokan dimensi", 13, true, 0xFF37474F));
        DimensionSketchView dimensionSketch = new DimensionSketchView(this,
                typeColor(3, "Plesteran", Model.COLOR_PLESTERAN),
                typeColor(4, "Acian", Model.COLOR_ACIAN));
        dimensionSketch.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(dimensionSketch);
        Runnable updateSketch = () -> dimensionSketch.setValues(
                Volume.sketchValueText(a1.getText().toString()),
                Volume.sketchValueText(a2.getText().toString()),
                Volume.sketchValueText(b1.getText().toString()),
                Volume.sketchValueText(b2.getText().toString()),
                Volume.sketchValueText(h.getText().toString()),
                Volume.sketchValueText(t.getText().toString()),
                Volume.sketchValueText(capB1.getText().toString()),
                Volume.sketchValueText(capB2.getText().toString()));
        TextWatcher sketchWatcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence cs, int a,
                    int b, int c) {}
            @Override public void onTextChanged(CharSequence cs, int a,
                    int b, int c) {}
            @Override public void afterTextChanged(Editable e) {
                updateSketch.run();
            }
        };
        for (EditText field : new EditText[]{a1, a2, b1, b2, h, t,
                capB1, capB2})
            field.addTextChangedListener(sketchWatcher);
        updateSketch.run();
        box.addView(tv("Angka pada sket terisi otomatis mengikuti isian "
                + "di bawah, mis. b1 diisi 0,527 label b1 langsung "
                + "menampilkan 0,527. Garis plesteran dan acian mengikuti "
                + "warna jenisnya "
                + "di strip map: menyambung dari atas a1/a2 ke dinding "
                + "dalam H sampai dasar saluran.", 12, false, 0xFF546E5A));
        box.addView(tv("a1 — lebar atas pasangan kiri", 13, true, 0xFF37474F)); box.addView(a1);
        box.addView(tv("a2 — lebar atas pasangan kanan", 13, true, 0xFF37474F)); box.addView(a2);
        box.addView(tv("b1 — lebar bawah pasangan kiri", 13, true, 0xFF37474F)); box.addView(b1);
        box.addView(tv("b2 — lebar bawah pasangan kanan", 13, true, 0xFF37474F)); box.addView(b2);
        box.addView(tv("H — tinggi dinding", 13, true, 0xFF37474F)); box.addView(h);
        box.addView(tv("t", 13, true, 0xFF37474F)); box.addView(t);
        box.addView(tv("B1/B2 — dimensi saluran tercatat saja (boleh kosong). "
                + "Tidak dipakai hitungan volume, plesteran, acian, maupun material.",
                12, false, 0xFF546E5A));
        box.addView(tv("B1 — lebar bukaan atas saluran (opsional)", 13, true, 0xFF37474F));
        box.addView(capB1);
        box.addView(tv("B2 — lebar dasar saluran (opsional)", 13, true, 0xFF37474F));
        box.addView(capB2);

        showForm(new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Tambah Titik Ukur STA" : "Edit Titik Ukur STA")
                .setView(scrollOf(box))
                .setNegativeButton("Batal", null)
                .setPositiveButton("Simpan", null), () -> {
                    try {
                        String staName = Volume.composeSta(
                                staFront.getText().toString(),
                                staBack.getText().toString());
                        String dateIso = selectedDateIso[0];
                        double va1 = Volume.parseDimension(a1.getText().toString(), "a1", false);
                        double va2 = Volume.parseDimension(a2.getText().toString(), "a2", false);
                        double vb1 = Volume.parseDimension(b1.getText().toString(), "b1", false);
                        double vb2 = Volume.parseDimension(b2.getText().toString(), "b2", false);
                        double vh = Volume.parseDimension(h.getText().toString(), "H", false);
                        double vt = Volume.parseDimension(t.getText().toString(), "t", false);
                        Double vcap1 = Volume.parseDimension(capB1.getText().toString(), "B1", true);
                        Double vcap2 = Volume.parseDimension(capB2.getText().toString(), "B2", true);
                        Model.MeasurePoint pt = existing != null
                                ? existing : new Model.MeasurePoint();
                        if (existing == null) pt.id = project.newId();
                        pt.name = staName;
                        pt.stage = Volume.STAGE_PASANGAN; // default tersembunyi, tidak ditampilkan
                        pt.date = dateIso;
                        pt.a1 = va1; pt.a2 = va2; pt.b1 = vb1; pt.b2 = vb2;
                        pt.h = vh; pt.t = vt;
                        pt.capB1 = vcap1; pt.capB2 = vcap2;
                        if (existing == null) project.points.add(pt);
                        saveAndRefresh();
                        return true;
                    } catch (IllegalArgumentException e) {
                        toast(e.getMessage());
                        return false;
                    }
                });
    }

    /** Pengaturan tinggi plester/acian + override panjang manual per sisi. */
    private void showVolumeSettingsDialog() {
        if (!requireActiveLocation()) return;
        Model.VolumeSettings vs = project.volume;
        Volume.Result r = Volume.compute(project);
        LinearLayout box = formBox();
        List<String> modes = java.util.Arrays.asList("H saja", "H + t", "Manual");
        Spinner plesterMode = spinner(modes, heightModeIndex(vs.plesterHeightMode));
        Spinner acianMode = spinner(modes, heightModeIndex(vs.acianHeightMode));
        EditText plesterManual = numericInput("Tinggi manual plesteran (m), mis. 0,50",
                vs.plesterManualHeight > 0 ? Volume.dimText(vs.plesterManualHeight) : "");
        EditText acianManual = numericInput("Tinggi manual acian (m), mis. 0,50",
                vs.acianManualHeight > 0 ? Volume.dimText(vs.acianManualHeight) : "");
        EditText pasL = overrideInput(vs.pasanganLeftOverride);
        EditText pasR = overrideInput(vs.pasanganRightOverride);
        EditText plesL = overrideInput(vs.plesterLeftOverride);
        EditText plesR = overrideInput(vs.plesterRightOverride);
        EditText acL = overrideInput(vs.acianLeftOverride);
        EditText acR = overrideInput(vs.acianRightOverride);

        box.addView(tv("Tinggi plesteran (dalam + atas)", 13, true, 0xFF37474F));
        box.addView(plesterMode);
        box.addView(tv("Tinggi manual plesteran (hanya bila Manual)", 13, true, 0xFF37474F));
        box.addView(plesterManual);
        box.addView(tv("Tinggi acian (dalam + atas)", 13, true, 0xFF37474F));
        box.addView(acianMode);
        box.addView(tv("Tinggi manual acian (hanya bila Manual)", 13, true, 0xFF37474F));
        box.addView(acianManual);
        box.addView(tv("Panjang manual per sisi (m). Kosong = otomatis dari segmen. "
                + "Angka otomatis saat ini ditampilkan di label.", 12, false, 0xFF546E5A));
        box.addView(tv("Pasangan Batu kiri — otomatis " + Volume.fmt(r.pasanganLenLeftAuto) + " m",
                13, true, 0xFF37474F)); box.addView(pasL);
        box.addView(tv("Pasangan Batu kanan — otomatis " + Volume.fmt(r.pasanganLenRightAuto) + " m",
                13, true, 0xFF37474F)); box.addView(pasR);
        box.addView(tv("Plesteran kiri — otomatis " + Volume.fmt(r.plesterLenLeftAuto) + " m",
                13, true, 0xFF37474F)); box.addView(plesL);
        box.addView(tv("Plesteran kanan — otomatis " + Volume.fmt(r.plesterLenRightAuto) + " m",
                13, true, 0xFF37474F)); box.addView(plesR);
        box.addView(tv("Acian kiri — otomatis " + Volume.fmt(r.acianLenLeftAuto) + " m",
                13, true, 0xFF37474F)); box.addView(acL);
        box.addView(tv("Acian kanan — otomatis " + Volume.fmt(r.acianLenRightAuto) + " m",
                13, true, 0xFF37474F)); box.addView(acR);

        showForm(new AlertDialog.Builder(this)
                .setTitle("Pengaturan Volume")
                .setView(scrollOf(box))
                .setNegativeButton("Batal", null)
                .setPositiveButton("Simpan", null), () -> {
                    try {
                        String pm = heightModeKey(plesterMode.getSelectedItemPosition());
                        String am = heightModeKey(acianMode.getSelectedItemPosition());
                        double pmh = parseManualHeight(plesterManual, pm, "Tinggi manual plesteran");
                        double amh = parseManualHeight(acianManual, am, "Tinggi manual acian");
                        Double vPasL = Volume.parseOverrideLength(pasL.getText().toString(), "Panjang Pasangan Batu kiri");
                        Double vPasR = Volume.parseOverrideLength(pasR.getText().toString(), "Panjang Pasangan Batu kanan");
                        Double vPlesL = Volume.parseOverrideLength(plesL.getText().toString(), "Panjang Plesteran kiri");
                        Double vPlesR = Volume.parseOverrideLength(plesR.getText().toString(), "Panjang Plesteran kanan");
                        Double vAcL = Volume.parseOverrideLength(acL.getText().toString(), "Panjang Acian kiri");
                        Double vAcR = Volume.parseOverrideLength(acR.getText().toString(), "Panjang Acian kanan");
                        vs.plesterHeightMode = pm;
                        vs.acianHeightMode = am;
                        vs.plesterManualHeight = pmh;
                        vs.acianManualHeight = amh;
                        vs.pasanganLeftOverride = vPasL;
                        vs.pasanganRightOverride = vPasR;
                        vs.plesterLeftOverride = vPlesL;
                        vs.plesterRightOverride = vPlesR;
                        vs.acianLeftOverride = vAcL;
                        vs.acianRightOverride = vAcR;
                        saveAndRefresh();
                        return true;
                    } catch (IllegalArgumentException e) {
                        toast(e.getMessage());
                        return false;
                    }
                });
    }

    private EditText overrideInput(Double value) {
        return numericInput("Kosong = otomatis", value == null ? "" : Volume.dimText(value));
    }

    private int heightModeIndex(String mode) {
        if (Model.VolumeSettings.HEIGHT_HT.equals(mode)) return 1;
        if (Model.VolumeSettings.HEIGHT_MANUAL.equals(mode)) return 2;
        return 0;
    }

    private String heightModeKey(int index) {
        if (index == 1) return Model.VolumeSettings.HEIGHT_HT;
        if (index == 2) return Model.VolumeSettings.HEIGHT_MANUAL;
        return Model.VolumeSettings.HEIGHT_H;
    }

    private double parseManualHeight(EditText field, String mode, String label) {
        String raw = field.getText().toString().trim();
        if (raw.isEmpty()) {
            if (Model.VolumeSettings.HEIGHT_MANUAL.equals(mode))
                throw new IllegalArgumentException(label + " belum diisi (meter, mis. 0,50)");
            return 0;
        }
        return Volume.parseDimension(raw, label, false);
    }

    private void refreshSegments() {
        segmentBox.removeAllViews();
        if (project.segments.isEmpty()) {
            segmentBox.addView(tv("Belum ada segmen. Ketuk + Segmen untuk menambah.",
                    13, false, 0xFF546E5A));
            return;
        }
        List<Model.Segment> sorted = new ArrayList<>(project.segments);
        Collections.sort(sorted, Comparator
                .comparing((Model.Segment s) -> s.side)
                .thenComparingDouble(s -> s.start));
        for (Model.Segment s : sorted) {
            Model.WorkType type = project.typeById(s.typeId);
            LinearLayout box = card();
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.addView(swatch(type == null ? 0xFF607D8B : type.color, 0));
            String text = Logic.sideLabel(s.side) + " • " + (type == null ? "?" : type.name)
                    + "\nSTA " + Logic.formatStaRange(s.start, s.end)
                    + "\nTanggal update: " + (s.date == null || s.date.isEmpty()
                            ? "sebelumnya" : Logic.formatDateId(s.date))
                    + (s.note.isEmpty() ? "" : "\n" + s.note);
            TextView segText = tv(text, 13, false, 0xFF263238);
            segText.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            line.addView(segText);
            box.addView(line);
            List<Button> segActions = new ArrayList<>();
            segActions.add(btn("Edit", v -> showSegmentDialog(s, null, -1, -1, -1)));
            if (!Logic.SIDE_BOTH.equals(s.side)) {
                segActions.add(btn("Duplikat ke " + Logic.sideLabel(Logic.oppositeSide(s.side)),
                        v -> duplicateSegment(s)));
            }
            segActions.add(btn("Hapus", v -> confirmDelete(
                    "Hapus segmen ini?", () -> { project.segments.remove(s); saveAndRefresh(); })));
            addButtonGrid(box, segActions);
            segmentBox.addView(box);
        }
    }

    private void refreshSisa() {
        sisaBox.removeAllViews();
        boolean any = false;
        for (String side : new String[]{Logic.SIDE_LEFT, Logic.SIDE_RIGHT}) {
            for (Model.WorkType type : project.types) {
                List<Logic.Interval> gaps = Logic.gaps(project.staStart, project.staEnd,
                        project.segmentIntervals(side, type.id),
                        project.exclusionIntervals(side, type.id));
                for (Logic.Interval gap : gaps) {
                    any = true;
                    boolean marked = project.isGapMarked(side, type.id, gap);
                    LinearLayout box = card();
                    String text = (marked ? "Belum dikerjakan" : "Belum diisi / cek")
                            + " — " + Logic.sideLabel(side) + " • " + type.name
                            + "\nSTA " + Logic.formatStaRange(gap.start, gap.end);
                    box.addView(tv(text, 13, false, marked ? 0xFFB71C1C : 0xFF546E5A));
                    List<Button> gapActions = new ArrayList<>();
                    gapActions.add(btn("Jadikan pekerjaan", v ->
                            showSegmentDialog(null, side, type.id, gap.start, gap.end)));
                    if (!marked) {
                        gapActions.add(btn("Tandai belum dikerjakan", v -> {
                            Model.MarkedGap g = new Model.MarkedGap();
                            g.side = side; g.typeId = type.id;
                            g.start = gap.start; g.end = gap.end;
                            project.markedGaps.add(g);
                            saveAndRefresh();
                        }));
                    } else {
                        gapActions.add(btn("Batalkan tanda", v -> {
                            project.markedGaps.removeIf(g -> g.side.equals(side)
                                    && g.typeId == type.id
                                    && g.start < gap.end - Logic.EPS
                                    && gap.start < g.end - Logic.EPS);
                            saveAndRefresh();
                        }));
                    }
                    addButtonGrid(box, gapActions);
                    sisaBox.addView(box);
                }
            }
        }
        // Bernomor otomatis urut STA, terpisah per lokasi (sama seperti ekspor).
        java.util.List<Model.Exclusion> sortedExcl = Model.sortedExclusions(project);
        for (int ei = 0; ei < sortedExcl.size(); ei++) {
            Model.Exclusion e = sortedExcl.get(ei);
            any = true;
            LinearLayout box = card();
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.addView(swatch(project.colorExclusion, 2));
            String text = (ei + 1) + ". " + Model.exclusionLine(project, e)
                    + (e.note.isEmpty() ? "" : "\n" + e.note);
            TextView exText = tv(text, 13, false, 0xFF263238);
            exText.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            line.addView(exText);
            box.addView(line);
            addButtonGrid(box,
                    btn("Edit", v -> showExclusionDialog(e)),
                    btn("Hapus", v -> confirmDelete(
                            "Hapus pengecualian ini?",
                            () -> { project.exclusions.remove(e); saveAndRefresh(); })));
            sisaBox.addView(box);
        }
        if (!any) sisaBox.addView(tv("Tidak ada sisa/pengecualian.", 13, false, 0xFF546E5A));
    }

    private List<String> computeWarnings() {
        List<String> warnings = new ArrayList<>();
        for (Model.Segment s : project.segments) {
            if (s.start < project.staStart - Logic.EPS || s.end > project.staEnd + Logic.EPS) {
                Model.WorkType t = project.typeById(s.typeId);
                warnings.add("Segmen " + Logic.sideLabel(s.side) + " • "
                        + (t == null ? "?" : t.name) + " STA " + Logic.formatSta(s.start)
                        + "–" + Logic.formatSta(s.end) + " di luar rentang STA "
                        + Logic.formatSta(project.staStart) + "–"
                        + Logic.formatSta(project.staEnd)
                        + " (bagian luar tidak dihitung rekap).");
            }
        }
        for (Model.Exclusion e : project.exclusions) {
            if (e.start < project.staStart - Logic.EPS || e.end > project.staEnd + Logic.EPS) {
                warnings.add("Pengecualian " + e.reason + " STA "
                        + Logic.formatStaRange(e.start, e.end)
                        + " di luar rentang STA " + Logic.formatSta(project.staStart)
                        + "–" + Logic.formatSta(project.staEnd) + ".");
            }
        }
        for (String side : new String[]{Logic.SIDE_LEFT, Logic.SIDE_RIGHT}) {
            for (Model.WorkType type : project.types) {
                List<Model.Segment> segs = new ArrayList<>();
                for (Model.Segment s : project.segments) {
                    if (s.typeId == type.id && Logic.expandSides(s.side).contains(side)) segs.add(s);
                }
                for (int i = 0; i < segs.size(); i++) {
                    for (int j = i + 1; j < segs.size(); j++) {
                        if (new Logic.Interval(segs.get(i).start, segs.get(i).end)
                                .overlaps(new Logic.Interval(segs.get(j).start, segs.get(j).end))) {
                            warnings.add("Tumpang tindih " + Logic.sideLabel(side) + " • " + type.name
                                    + " STA " + Logic.formatSta(segs.get(i).start) + "–"
                                    + Logic.formatSta(segs.get(i).end) + " dengan STA "
                                    + Logic.formatSta(segs.get(j).start) + "–"
                                    + Logic.formatSta(segs.get(j).end)
                                    + " (rekap tidak dobel hitung).");
                        }
                    }
                }
                if (Logic.anyOverlap(project.segmentIntervals(side, type.id),
                        project.exclusionIntervals(side, type.id))) {
                    warnings.add("Segmen " + Logic.sideLabel(side) + " • " + type.name
                            + " menabrak pengecualian (bagian itu tidak dihitung selesai).");
                }
            }
        }
        return warnings;
    }

    private void duplicateSegment(Model.Segment s) {
        String side = Logic.oppositeSide(s.side);
        List<String> warns = segmentWarnings(null, side, s.typeId, s.start, s.end);
        Runnable apply = () -> {
            Model.Segment copy = new Model.Segment();
            copy.id = project.newId();
            copy.side = side;
            copy.typeId = s.typeId;
            copy.start = s.start; copy.end = s.end; copy.note = s.note;
            copy.date = s.date;
            project.segments.add(copy);
            saveAndRefresh();
            Toast.makeText(this, "Segmen diduplikat ke sisi " + Logic.sideLabel(side),
                    Toast.LENGTH_SHORT).show();
        };
        if (warns.isEmpty()) apply.run();
        else confirmWarnings(warns, apply);
    }

    private void confirmDelete(String message, Runnable action) {
        showResponsive(new AlertDialog.Builder(this)
                .setTitle("Konfirmasi")
                .setMessage(message)
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus", (d, w) -> action.run())
                );
    }

    // ---------- Form helpers ----------
    private EditText input(String hint, String value, boolean number) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setMinHeight(dp(52));
        if (number) e.setInputType(InputType.TYPE_CLASS_TEXT);
        return e;
    }

    /** Isian ukuran: keyboard angka saja + koma desimal, seperti STA. */
    private EditText numericInput(String hint, String value) {
        EditText e = input(hint, value, false);
        e.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        return e;
    }

    private Spinner spinner(List<String> items, int selected) {
        Spinner sp = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, items);
        sp.setAdapter(adapter);
        sp.setSelection(Math.max(0, Math.min(selected, items.size() - 1)));
        sp.setMinimumHeight(dp(52));
        return sp;
    }

    private LinearLayout formBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int formPad = screenWidthDp() < 340 ? 14 : 20;
        box.setPadding(dp(formPad), dp(8), dp(formPad), dp(8));
        return box;
    }

    private ScrollView scrollOf(View v) {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(false);
        sv.addView(v);
        return sv;
    }

    /** Radio STA akhir/Panjang: vertikal bila layar sempit/font besar. */
    private RadioGroup modeRadioGroup(RadioButton a, RadioButton b) {
        RadioGroup g = new RadioGroup(this);
        g.setOrientation(Logic.actionColumns(screenWidthDp(), fontScale()) <= 1
                ? RadioGroup.VERTICAL : RadioGroup.HORIZONTAL);
        a.setTextSize(rText(14)); b.setTextSize(rText(14));
        a.setMinHeight(dp(48)); b.setMinHeight(dp(48));
        g.addView(a); g.addView(b);
        return g;
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    private static final String[] SIDE_KEYS = {Logic.SIDE_LEFT, Logic.SIDE_RIGHT, Logic.SIDE_BOTH};
    private static final String[] SIDE_LABELS = {"Kiri", "Kanan", "Keduanya"};

    private int sideIndex(String side) {
        for (int i = 0; i < SIDE_KEYS.length; i++) if (SIDE_KEYS[i].equals(side)) return i;
        return 0;
    }

    // ---------- Dialog data pekerjaan / lokasi ----------
    private void showProjectDialog() {
        if (!requireActiveLocation()) return;
        LinearLayout box = formBox();
        EditText name = input("Mis. Rehabilitasi Jaringan Tersier", project.name, false);
        EditText kabupaten = input("Kabupaten", project.kabupaten, false);
        EditText kecamatan = input("Nama kecamatan", project.kecamatan, false);
        EditText desa = input("Nama desa", project.desa, false);
        EditText di = input("Nama D.I.", project.di, false);
        EditText poktan = input("Nama D.I.", project.poktan, false);
        EditText cpcl = input("CPCL dalam meter, mis. 100",
                project.cpcl > 0 ? trimNumber(project.cpcl) : "", true);
        EditText staStart = input("STA awal, mis. 0+000", Logic.formatSta(project.staStart), true);
        EditText staEnd = input("STA akhir manual, mis. 0+200",
                Logic.formatSta(project.staEnd), true);
        TextView computed = tv("", 13, true, 0xFF2E7D32);
        Runnable updateComputed = () -> {
            String cpclRaw = cpcl.getText().toString().trim();
            if (cpclRaw.isEmpty()) {
                // Sinkronkan STA akhir manual ke nilai terakhir agar
                // rentang tidak menyusut diam-diam saat Simpan.
                try {
                    double start0 = Logic.parseSta(staStart.getText().toString());
                    if (project.cpcl > 0)
                        staEnd.setText(Logic.formatSta(
                                Logic.staEndFromCpcl(start0, project.cpcl)));
                } catch (Exception ignored) {}
                staEnd.setEnabled(true);
                computed.setText("CPCL kosong: STA akhir diisi manual di bawah. "
                        + "Isi CPCL agar STA akhir dan total m lari terhitung otomatis.");
                return;
            }
            try {
                double cpclVal = Logic.parseCpcl(cpclRaw);
                double start = Logic.parseSta(staStart.getText().toString());
                double end = Logic.staEndFromCpcl(start, cpclVal);
                staEnd.setEnabled(false);
                computed.setText("STA akhir otomatis: " + Logic.formatSta(end)
                        + " • kiri " + Logic.formatMeters(cpclVal)
                        + " + kanan " + Logic.formatMeters(cpclVal)
                        + " = " + Logic.formatNumberId(Logic.totalMLari(cpclVal)) + " m lari");
            } catch (Exception e) {
                staEnd.setEnabled(true);
                computed.setText(e.getMessage() == null ? "" : e.getMessage());
            }
        };
        android.text.TextWatcher watcher = new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { updateComputed.run(); }
            @Override public void afterTextChanged(android.text.Editable s) {}
        };
        cpcl.addTextChangedListener(watcher);
        staStart.addTextChangedListener(watcher);

        box.addView(tv("Nama Pekerjaan", 13, true, 0xFF37474F)); box.addView(name);
        box.addView(tv("Kabupaten", 13, true, 0xFF37474F)); box.addView(kabupaten);
        box.addView(tv("Kecamatan", 13, true, 0xFF37474F)); box.addView(kecamatan);
        box.addView(tv("Desa", 13, true, 0xFF37474F)); box.addView(desa);
        box.addView(tv("D.I.", 13, true, 0xFF37474F)); box.addView(di);
        box.addView(tv("PokTan", 13, true, 0xFF37474F)); box.addView(poktan);
        box.addView(tv("CPCL (m) — panjang saluran, kiri + kanan jadi m lari",
                13, true, 0xFF37474F)); box.addView(cpcl);
        box.addView(tv("STA awal", 13, true, 0xFF37474F)); box.addView(staStart);
        box.addView(computed);
        box.addView(tv("STA akhir (manual, hanya bila CPCL kosong)",
                13, true, 0xFF37474F)); box.addView(staEnd);
        updateComputed.run();
        showForm(new AlertDialog.Builder(this)
                .setTitle("Data Pekerjaan / " + workspace.activeEntry().activeLocation().label)
                .setView(scrollOf(box))
                .setNegativeButton("Batal", null)
                .setPositiveButton("Simpan", null), () -> {
                    try {
                        double start = Logic.parseSta(staStart.getText().toString());
                        String cpclRaw = cpcl.getText().toString().trim();
                        double cpclVal = 0;
                        double end;
                        if (cpclRaw.isEmpty()) {
                            // Perilaku lama: STA akhir manual.
                            end = Logic.parseSta(staEnd.getText().toString());
                        } else {
                            cpclVal = Logic.parseCpcl(cpclRaw);
                            end = Logic.staEndFromCpcl(start, cpclVal);
                        }
                        String err = Logic.validateRange(start, end);
                        if (err != null) { toast(err); return false; }
                        project.name = name.getText().toString().trim();
                        project.kabupaten = kabupaten.getText().toString().trim();
                        project.kecamatan = kecamatan.getText().toString().trim();
                        project.desa = desa.getText().toString().trim();
                        project.di = di.getText().toString().trim();
                        project.poktan = poktan.getText().toString().trim();
                        project.cpcl = cpclVal;
                        project.staStart = start;
                        project.staEnd = end;
                        saveAndRefresh();
                        return true;
                    } catch (IllegalArgumentException e) {
                        toast(e.getMessage());
                        return false;
                    }
                });
    }

    // ---------- Dialog segmen ----------
    private void showSegmentDialog(Model.Segment existing, String presetSide,
                                   long presetTypeId, double presetStart, double presetEnd) {
        if (!requireActiveLocation()) return;
        LinearLayout box = formBox();
        Spinner sideSp = spinner(java.util.Arrays.asList(SIDE_LABELS),
                sideIndex(existing != null ? existing.side
                        : presetSide != null ? presetSide : Logic.SIDE_LEFT));
        List<String> typeNames = new ArrayList<>();
        int typeSel = 0;
        for (int i = 0; i < project.types.size(); i++) {
            typeNames.add(project.types.get(i).name);
            long want = existing != null ? existing.typeId : presetTypeId;
            if (project.types.get(i).id == want) typeSel = i;
        }
        Spinner typeSp = spinner(typeNames, typeSel);
        double startVal = existing != null ? existing.start
                : !Double.isNaN(presetStart) ? presetStart : project.staStart;
        double endVal = existing != null ? existing.end
                : !Double.isNaN(presetEnd) ? presetEnd : Math.min(project.staEnd, startVal + 50);
        EditText staStart = input("STA awal, mis. 0+060", Logic.formatSta(startVal), true);

        RadioButton modeEnd = new RadioButton(this);
        modeEnd.setText("STA akhir");
        RadioButton modeLength = new RadioButton(this);
        modeLength.setText("Panjang (m)");
        RadioGroup modeGroup = modeRadioGroup(modeEnd, modeLength);
        modeEnd.setChecked(true);
        EditText staEndOrLength = input("STA akhir, mis. 0+110", Logic.formatSta(endVal), true);
        TextView computed = tv("", 13, false, 0xFF2E7D32);
        Runnable updateComputed = () -> {
            try {
                double start = Logic.parseSta(staStart.getText().toString());
                double end = modeLength.isChecked()
                        ? Logic.endFromLength(start,
                                Logic.parseSta(staEndOrLength.getText().toString()))
                        : Logic.parseSta(staEndOrLength.getText().toString());
                computed.setText("STA " + Logic.formatStaRange(start, end));
            } catch (Exception e) {
                computed.setText("");
            }
        };
        modeGroup.setOnCheckedChangeListener((g, id) -> {
            staEndOrLength.setHint(modeLength.isChecked()
                    ? "Panjang dalam meter, mis. 50" : "STA akhir, mis. 0+110");
            if (modeLength.isChecked()) {
                try {
                    double start = Logic.parseSta(staStart.getText().toString());
                    double end = Logic.parseSta(staEndOrLength.getText().toString());
                    if (end > start) staEndOrLength.setText(trimNumber(end - start));
                } catch (Exception ignored) {}
            } else {
                // Panjang -> STA akhir: konversi balik agar tidak salah baca.
                try {
                    double start = Logic.parseSta(staStart.getText().toString());
                    double len = Logic.parseSta(staEndOrLength.getText().toString());
                    if (len > 0) staEndOrLength.setText(Logic.formatSta(start + len));
                } catch (Exception ignored) {}
            }
            updateComputed.run();
        });
        android.text.TextWatcher watcher = new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { updateComputed.run(); }
            @Override public void afterTextChanged(android.text.Editable s) {}
        };
        staStart.addTextChangedListener(watcher);
        staEndOrLength.addTextChangedListener(watcher);
        EditText note = input("Catatan (boleh kosong)",
                existing != null ? existing.note : "", false);
        // Tanggal update: segmen baru default hari ini; segmen lama
        // tanpa tanggal tampil kosong (sebelumnya), bisa diisi saat edit.
        String todayIso = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .format(new java.util.Date());
        EditText dateInput = input("Tanggal update, mis. 26-12-2026",
                existing != null ? Logic.formatDateId(existing.date)
                        : Logic.formatDateId(todayIso), false);
        Button pickDate = btn("Pilih Tanggal", v -> {
            String cur;
            try { cur = Logic.parseDateId(dateInput.getText().toString()); }
            catch (Exception e) { cur = todayIso; }
            if (cur.isEmpty()) cur = todayIso;
            String[] pp = cur.split("-");
            new DatePickerDialog(this, (view, y, m, d) ->
                    dateInput.setText(String.format(Locale.US, "%02d-%02d-%04d", d, m + 1, y)),
                    Integer.parseInt(pp[0]), Integer.parseInt(pp[1]) - 1,
                    Integer.parseInt(pp[2])).show();
        });

        box.addView(tv("Sisi", 13, true, 0xFF37474F)); box.addView(sideSp);
        box.addView(tv("Jenis pekerjaan", 13, true, 0xFF37474F)); box.addView(typeSp);
        box.addView(tv("STA awal", 13, true, 0xFF37474F)); box.addView(staStart);
        box.addView(tv("Isi salah satu:", 13, true, 0xFF37474F));
        box.addView(modeGroup);
        box.addView(staEndOrLength);
        box.addView(computed);
        box.addView(tv("Tanggal update", 13, true, 0xFF37474F));
        box.addView(dateInput);
        box.addView(fullWidthButton(pickDate));
        box.addView(tv("Catatan", 13, true, 0xFF37474F)); box.addView(note);
        updateComputed.run();

        final AlertDialog[] formHolder = new AlertDialog[1];
        formHolder[0] = showForm(new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Tambah Pekerjaan" : "Edit Pekerjaan")
                .setView(scrollOf(box))
                .setNegativeButton("Batal", null)
                .setPositiveButton("Simpan", null), () -> {
                    try {
                        double start = Logic.parseSta(staStart.getText().toString());
                        double end = modeLength.isChecked()
                                ? Logic.endFromLength(start,
                                        Logic.parseSta(staEndOrLength.getText().toString()))
                                : Logic.parseSta(staEndOrLength.getText().toString());
                        String err = Logic.validateRange(start, end);
                        if (err != null) { toast(err); return false; }
                        String dateIso = Logic.parseDateId(dateInput.getText().toString());
                        String side = SIDE_KEYS[sideSp.getSelectedItemPosition()];
                        long typeId = project.types.get(typeSp.getSelectedItemPosition()).id;
                        List<String> warns = segmentWarnings(existing, side, typeId, start, end);
                        Runnable apply = () -> {
                            Model.Segment s = existing != null ? existing : new Model.Segment();
                            if (existing == null) s.id = project.newId();
                            s.side = side; s.typeId = typeId;
                            s.start = start; s.end = end;
                            s.date = dateIso;
                            s.note = note.getText().toString().trim();
                            if (existing == null) project.segments.add(s);
                            saveAndRefresh();
                        };
                        if (warns.isEmpty()) {
                            apply.run();
                            return true;
                        }
                        // Batal di peringatan: form tetap terbuka, isian utuh.
                        confirmWarnings(warns, () -> {
                            apply.run();
                            if (formHolder[0] != null) formHolder[0].dismiss();
                        });
                        return false;
                    } catch (IllegalArgumentException e) {
                        toast(e.getMessage());
                        return false;
                    }
                });
    }

    private String trimNumber(double v) {
        // Pertahankan sampai 3 desimal (mis. 5,25 m), buang nol berlebih.
        String s = String.format(Locale.US, "%.3f", v);
        if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s.replace('.', ',');
    }

    private List<String> segmentWarnings(Model.Segment exclude, String side,
                                         long typeId, double start, double end) {
        List<String> warns = new ArrayList<>();
        if (start < project.staStart - Logic.EPS || end > project.staEnd + Logic.EPS) {
            warns.add("STA " + Logic.formatStaRange(start, end)
                    + " di luar rentang pekerjaan STA " + Logic.formatSta(project.staStart)
                    + "–" + Logic.formatSta(project.staEnd)
                    + (project.cpcl > 0 ? " (CPCL " + Logic.formatMeters(project.cpcl) + ")" : "")
                    + ". Bagian di luar rentang tidak dihitung rekap.");
        }
        Logic.Interval cand = new Logic.Interval(start, end);
        for (String sd : Logic.expandSides(side)) {
            for (Model.Segment s : project.segments) {
                if (s == exclude || s.typeId != typeId) continue;
                if (!Logic.expandSides(s.side).contains(sd)) continue;
                if (cand.overlaps(new Logic.Interval(s.start, s.end))) {
                    warns.add("Tumpang tindih dengan segmen " + Logic.sideLabel(sd)
                            + " STA " + Logic.formatSta(s.start) + "–" + Logic.formatSta(s.end)
                            + " jenis yang sama.");
                }
            }
            for (Model.Exclusion e : project.exclusions) {
                if (!e.appliesTo(typeId)) continue;
                if (!Logic.expandSides(e.side).contains(sd)) continue;
                if (cand.overlaps(new Logic.Interval(e.start, e.end))) {
                    warns.add("Menabrak pengecualian " + e.reason + " sisi "
                            + Logic.sideLabel(sd) + " STA " + Logic.formatSta(e.start)
                            + "–" + Logic.formatSta(e.end) + ".");
                }
            }
        }
        return warns;
    }

    private void confirmWarnings(List<String> warns, Runnable apply) {
        showResponsive(new AlertDialog.Builder(this)
                .setTitle("Peringatan")
                .setMessage(String.join("\n", warns)
                        + "\n\nRekap tidak akan dobel hitung. Tetap simpan?")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Tetap Simpan", (d, w) -> apply.run())
                );
    }

    // ---------- Dialog pengecualian ----------
    private static final String[] REASONS = {
            "Jalan Umum", "Jembatan", "Gorong-gorong", "Bangunan", "Pohon", "Lainnya"};

    private void showExclusionDialog(Model.Exclusion existing) {
        if (!requireActiveLocation()) return;
        LinearLayout box = formBox();
        Spinner sideSp = spinner(java.util.Arrays.asList(SIDE_LABELS),
                sideIndex(existing != null ? existing.side : Logic.SIDE_BOTH));
        int reasonSel = REASONS.length - 1;
        if (existing != null) {
            for (int i = 0; i < REASONS.length; i++)
                if (REASONS[i].equals(existing.reason)) reasonSel = i;
        }
        Spinner reasonSp = spinner(java.util.Arrays.asList(REASONS), reasonSel);
        EditText reasonFree = input("Alasan lain (isi bila pilih Lainnya)",
                existing != null && reasonSel == REASONS.length - 1 ? existing.reason : "", false);
        EditText staStart = input("STA awal, mis. 0+080",
                Logic.formatSta(existing != null ? existing.start : project.staStart), true);
        RadioButton modeEnd = new RadioButton(this); modeEnd.setText("STA akhir");
        RadioButton modeLength = new RadioButton(this); modeLength.setText("Panjang (m)");
        RadioGroup modeGroup = modeRadioGroup(modeEnd, modeLength);
        modeEnd.setChecked(true);
        EditText staEndOrLength = input("STA akhir, mis. 0+088",
                Logic.formatSta(existing != null ? existing.end
                        : Math.min(project.staEnd, project.staStart + 8)), true);
        modeGroup.setOnCheckedChangeListener((g, id) -> {
            staEndOrLength.setHint(modeLength.isChecked()
                    ? "Panjang dalam meter, mis. 8" : "STA akhir, mis. 0+088");
            if (modeLength.isChecked()) {
                try {
                    double start = Logic.parseSta(staStart.getText().toString());
                    double end = Logic.parseSta(staEndOrLength.getText().toString());
                    if (end > start) staEndOrLength.setText(trimNumber(end - start));
                } catch (Exception ignored) {}
            }
        });
        EditText note = input("Catatan (boleh kosong)",
                existing != null ? existing.note : "", false);
        TextView computedEx = tv("", 13, false, 0xFF2E7D32);
        Runnable updateComputedEx = () -> {
            try {
                double st = Logic.parseSta(staStart.getText().toString());
                double en = modeLength.isChecked()
                        ? Logic.endFromLength(st,
                                Logic.parseSta(staEndOrLength.getText().toString()))
                        : Logic.parseSta(staEndOrLength.getText().toString());
                computedEx.setText(en > st
                        ? "STA " + Logic.formatStaRange(st, en) : "");
            } catch (Exception e) {
                computedEx.setText("");
            }
        };
        android.text.TextWatcher watcherEx = new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                updateComputedEx.run();
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        };
        staStart.addTextChangedListener(watcherEx);
        staEndOrLength.addTextChangedListener(watcherEx);
        // Ganti mode STA akhir <-> Panjang: konversi nilai + pratinjau jarak.
        modeGroup.setOnCheckedChangeListener((g, id) -> {
            staEndOrLength.setHint(modeLength.isChecked()
                    ? "Panjang dalam meter, mis. 8" : "STA akhir, mis. 0+088");
            if (modeLength.isChecked()) {
                try {
                    double st = Logic.parseSta(staStart.getText().toString());
                    double en = Logic.parseSta(staEndOrLength.getText().toString());
                    if (en > st) staEndOrLength.setText(trimNumber(en - st));
                } catch (Exception ignored) {}
            } else {
                try {
                    double st = Logic.parseSta(staStart.getText().toString());
                    double len = Logic.parseSta(staEndOrLength.getText().toString());
                    if (len > 0) staEndOrLength.setText(Logic.formatSta(st + len));
                } catch (Exception ignored) {}
            }
            updateComputedEx.run();
        });
        // Cakupan jenis pekerjaan: pengecualian hanya mengenai jenis yang
        // dicentang. Data lama (tanpa cakupan) tampil semua tercentang.
        List<CheckBox> typeChecks = new ArrayList<>();
        LinearLayout typeBox = new LinearLayout(this);
        typeBox.setOrientation(LinearLayout.VERTICAL);
        for (Model.WorkType t : project.types) {
            CheckBox cb = new CheckBox(this);
            cb.setText(t.name);
            cb.setTextSize(rText(14));
            cb.setMinHeight(dp(48));
            cb.setChecked(existing == null || existing.appliesTo(t.id));
            typeChecks.add(cb);
            typeBox.addView(cb);
        }
        LinearLayout scopeButtons = new LinearLayout(this);
        scopeButtons.setOrientation(LinearLayout.VERTICAL);
        addButtonGrid(scopeButtons,
                btn("Centang Semua", v -> {
                    for (CheckBox cb : typeChecks) cb.setChecked(true);
                }),
                btn("Bersihkan", v -> {
                    for (CheckBox cb : typeChecks) cb.setChecked(false);
                }));
        box.addView(tv("Sisi", 13, true, 0xFF37474F)); box.addView(sideSp);
        box.addView(tv("Berlaku untuk jenis pekerjaan (centang yang terkena saja):",
                13, true, 0xFF37474F));
        box.addView(typeBox);
        box.addView(scopeButtons);
        box.addView(tv("Mis. eksisting lama yang hanya menghalangi plesteran: "
                + "centang Plesteran saja. Jalan umum yang memotong semua: "
                + "centang semua.", 12, false, 0xFF546E5A));
        box.addView(tv("Alasan pengecualian", 13, true, 0xFF37474F)); box.addView(reasonSp);
        box.addView(reasonFree);
        box.addView(tv("STA awal", 13, true, 0xFF37474F)); box.addView(staStart);
        box.addView(tv("Isi salah satu:", 13, true, 0xFF37474F));
        box.addView(modeGroup);
        box.addView(staEndOrLength);
        box.addView(computedEx);
        updateComputedEx.run();
        box.addView(tv("Catatan", 13, true, 0xFF37474F)); box.addView(note);
        box.addView(tv("Pengecualian hanya mengurangi target bersih jenis yang "
                + "dicentang dan tidak dihitung belum selesai.",
                12, false, 0xFF546E5A));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Tambah Pengecualian" : "Edit Pengecualian")
                .setView(scrollOf(box))
                .setNegativeButton("Batal", null)
                .setPositiveButton("Simpan", null)
                .create();
        dialog.setOnShowListener(dlg -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    try {
                        double start = Logic.parseSta(staStart.getText().toString());
                        double end = modeLength.isChecked()
                                ? Logic.endFromLength(start,
                                        Logic.parseSta(staEndOrLength.getText().toString()))
                                : Logic.parseSta(staEndOrLength.getText().toString());
                        String err = Logic.validateRange(start, end);
                        if (err != null) { toast(err); return; }
                        List<Long> selectedTypeIds = new ArrayList<>();
                        for (int i = 0; i < project.types.size(); i++)
                            if (typeChecks.get(i).isChecked())
                                selectedTypeIds.add(project.types.get(i).id);
                        if (selectedTypeIds.isEmpty()) {
                            toast("Centang minimal satu jenis pekerjaan yang terkena "
                                    + "pengecualian ini.");
                            return;
                        }
                        String side = SIDE_KEYS[sideSp.getSelectedItemPosition()];
                        String reason = REASONS[reasonSp.getSelectedItemPosition()];
                        if ("Lainnya".equals(reason)) {
                            String free = reasonFree.getText().toString().trim();
                            if (!free.isEmpty()) reason = free;
                        }
                        List<String> warns = new ArrayList<>();
                        if (start < project.staStart - Logic.EPS
                                || end > project.staEnd + Logic.EPS) {
                            warns.add("Pengecualian STA " + Logic.formatStaRange(start, end)
                                    + " di luar rentang pekerjaan STA "
                                    + Logic.formatSta(project.staStart) + "–"
                                    + Logic.formatSta(project.staEnd) + ".");
                        }
                        Logic.Interval cand = new Logic.Interval(start, end);
                        for (String sd : Logic.expandSides(side)) {
                            for (Model.Segment s : project.segments) {
                                if (!selectedTypeIds.contains(s.typeId)) continue;
                                if (!Logic.expandSides(s.side).contains(sd)) continue;
                                if (cand.overlaps(new Logic.Interval(s.start, s.end))) {
                                    Model.WorkType t = project.typeById(s.typeId);
                                    warns.add("Menabrak segmen " + Logic.sideLabel(sd) + " • "
                                            + (t == null ? "?" : t.name) + " STA "
                                            + Logic.formatSta(s.start) + "–"
                                            + Logic.formatSta(s.end) + ".");
                                }
                            }
                        }
                        final String finalReason = reason;
                        Runnable apply = () -> {
                            Model.Exclusion e = existing != null ? existing : new Model.Exclusion();
                            if (existing == null) e.id = project.newId();
                            e.side = side; e.start = start; e.end = end;
                            e.reason = finalReason;
                            e.note = note.getText().toString().trim();
                            // Simpan id eksplisit: jenis baru nanti tidak
                            // tiba-tiba ikut terpotong pengecualian lama.
                            e.typeIds = new ArrayList<>(selectedTypeIds);
                            if (existing == null) project.exclusions.add(e);
                            dialog.dismiss();
                            saveAndRefresh();
                        };
                        if (warns.isEmpty()) apply.run();
                        else confirmWarnings(warns, apply);
                    } catch (IllegalArgumentException e) {
                        toast(e.getMessage());
                    }
                }));
        dialog.show();
        sizeResponsive(dialog);
    }

    // ---------- Detail ketuk strip map ----------
    private void showSegmentDetail(Model.Segment s) {
        Model.WorkType type = project.typeById(s.typeId);
        showResponsive(new AlertDialog.Builder(this)
                .setTitle((type == null ? "Pekerjaan" : type.name) + " — " + Logic.sideLabel(s.side))
                .setMessage("STA " + Logic.formatStaRange(s.start, s.end)
                        + "\nPanjang " + Logic.formatMeters(s.end - s.start)
                        + "\nTanggal update: " + (s.date == null || s.date.isEmpty()
                                ? "sebelumnya (belum diisi)" : Logic.formatDateId(s.date))
                        + (s.note.isEmpty() ? "" : "\nCatatan: " + s.note))
                .setNegativeButton("Tutup", null)
                .setPositiveButton("Edit", (d, w) -> showSegmentDialog(s, null, -1, -1, -1))
                );
    }

    private void showExclusionDetail(Model.Exclusion e) {
        showResponsive(new AlertDialog.Builder(this)
                .setTitle("Pengecualian: " + e.reason)
                .setMessage("Sisi " + Logic.sideLabel(e.side)
                        + "\nBerlaku untuk: " + Model.exclusionScopeLabel(project, e)
                        + "\nSTA " + Logic.formatStaRange(e.start, e.end)
                        + "\nPanjang " + Logic.formatMeters(e.end - e.start)
                        + "\nTidak dihitung belum selesai; hanya mengurangi target bersih"
                        + " jenis yang dipilih."
                        + (e.note.isEmpty() ? "" : "\nCatatan: " + e.note))
                .setNegativeButton("Tutup", null)
                .setPositiveButton("Edit", (d, w) -> showExclusionDialog(e))
                );
    }

    private void showGapDialog(String side, Model.WorkType type,
                               Logic.Interval gap, boolean marked) {
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle((marked ? "Belum dikerjakan" : "Belum diisi / cek")
                        + " — " + Logic.sideLabel(side) + " • " + type.name)
                .setMessage("STA " + Logic.formatStaRange(gap.start, gap.end)
                        + "\nPanjang " + Logic.formatMeters(gap.length()))
                .setNegativeButton("Tutup", null)
                .setPositiveButton("Jadikan pekerjaan", (d, w) ->
                        showSegmentDialog(null, side, type.id, gap.start, gap.end));
        if (!marked) {
            b.setNeutralButton("Tandai belum dikerjakan", (d, w) -> {
                Model.MarkedGap g = new Model.MarkedGap();
                g.side = side; g.typeId = type.id; g.start = gap.start; g.end = gap.end;
                project.markedGaps.add(g);
                saveAndRefresh();
            });
        } else {
            b.setNeutralButton("Batalkan tanda", (d, w) -> {
                project.markedGaps.removeIf(g -> g.side.equals(side)
                        && g.typeId == type.id
                        && g.start < gap.end - Logic.EPS
                        && gap.start < g.end - Logic.EPS);
                saveAndRefresh();
            });
        }
        showResponsive(b);
    }

    // ---------- Jenis pekerjaan ----------
    private void showTypesDialog() {
        LinearLayout box = formBox();
        for (Model.WorkType type : project.types) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.addView(swatch(type.color, 0));
            TextView name = tv(type.name, 14, false, 0xFF263238);
            name.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            line.addView(name);
            Button edit = btn("Edit nama", v -> showRenameTypeDialog(type));
            edit.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            line.addView(edit);
            box.addView(line);
        }
        EditText newName = input("Nama jenis baru, mis. Siaran / Beton", "", false);
        box.addView(tv("Tambah jenis baru (warna otomatis belum dipakai):",
                13, true, 0xFF37474F));
        box.addView(newName);
        showForm(new AlertDialog.Builder(this)
                .setTitle("Jenis Pekerjaan")
                .setView(scrollOf(box))
                .setNegativeButton("Tutup", null)
                .setPositiveButton("Tambah Jenis", null), () -> {
                    String name = newName.getText().toString().trim();
                    if (name.isEmpty()) { toast("Isi nama jenis baru dulu"); return false; }
                    for (Model.WorkType t0 : project.types)
                        if (t0.name.equalsIgnoreCase(name)) {
                            toast("Jenis " + name + " sudah ada");
                            return false;
                        }
                    List<Integer> used = new ArrayList<>();
                    for (Model.WorkType t : project.types) used.add(t.color);
                    used.add(project.colorUnfinished);
                    used.add(project.colorExclusion);
                    Model.WorkType t = new Model.WorkType(project.newId(), name,
                            Logic.nextUnusedColor(used));
                    project.types.add(t);
                    saveAndRefresh();
                    toast("Jenis " + name + " ditambah, warna " + Logic.toHexColor(t.color));
                    return true;
                });
    }

    private void showRenameTypeDialog(Model.WorkType type) {
        EditText name = input("Nama jenis", type.name, false);
        LinearLayout box = formBox();
        box.addView(name);
        showForm(new AlertDialog.Builder(this)
                .setTitle("Edit Nama Jenis")
                .setView(scrollOf(box))
                .setNegativeButton("Batal", null)
                .setPositiveButton("Simpan", null), () -> {
                    String v = name.getText().toString().trim();
                    if (v.isEmpty()) { toast("Nama tidak boleh kosong"); return false; }
                    for (Model.WorkType t0 : project.types)
                        if (t0 != type && t0.name.equalsIgnoreCase(v)) {
                            toast("Jenis " + v + " sudah ada");
                            return false;
                        }
                    type.name = v;
                    saveAndRefresh();
                    return true;
                });
    }

    // ---------- Pengaturan warna ----------
    private static class ColorEntry {
        String key; // "type:<id>" / unfinished / exclusion / unfilled
        String name;
        int color;
        int defaultColor;
        int style;
    }

    private List<ColorEntry> colorEntries() {
        List<ColorEntry> entries = new ArrayList<>();
        List<Model.WorkType> defaults = Model.defaultTypes();
        for (Model.WorkType t : project.types) {
            ColorEntry e = new ColorEntry();
            e.key = "type:" + t.id; e.name = t.name; e.color = t.color; e.style = 0;
            e.defaultColor = t.defaultColor;
            for (Model.WorkType d : defaults) if (d.id == t.id) e.defaultColor = d.color;
            entries.add(e);
        }
        ColorEntry un = new ColorEntry();
        un.key = "unfinished"; un.name = "Belum dikerjakan";
        un.color = project.colorUnfinished; un.defaultColor = Model.COLOR_UNFINISHED; un.style = 1;
        entries.add(un);
        ColorEntry ex = new ColorEntry();
        ex.key = "exclusion"; ex.name = "Pengecualian (jalan umum dll)";
        ex.color = project.colorExclusion; ex.defaultColor = Model.COLOR_EXCLUSION; ex.style = 2;
        entries.add(ex);
        ColorEntry uf = new ColorEntry();
        uf.key = "unfilled"; uf.name = "Belum diisi";
        uf.color = project.colorUnfilled; uf.defaultColor = Model.COLOR_UNFILLED; uf.style = 3;
        entries.add(uf);
        return entries;
    }

    private void applyColor(String key, int color) {
        if (key.startsWith("type:")) {
            long id = Long.parseLong(key.substring(5));
            Model.WorkType t = project.typeById(id);
            if (t != null) t.color = color;
        } else if (key.equals("unfinished")) project.colorUnfinished = color;
        else if (key.equals("exclusion")) project.colorExclusion = color;
        else if (key.equals("unfilled")) project.colorUnfilled = color;
    }

    private void showColorSettingsDialog() {
        LinearLayout box = formBox();
        box.addView(tv("Ketuk jenis/status untuk mengganti warnanya. "
                + "Warna berlaku untuk semua segmen jenis itu (kiri + kanan) dan legenda.",
                12, false, 0xFF546E5A));
        final AlertDialog[] holder = new AlertDialog[1];
        for (ColorEntry e : colorEntries()) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(0, dp(6), 0, dp(6));
            line.addView(swatch(e.color, e.style));
            TextView label = tv(e.name + "\n" + Logic.toHexColor(e.color), 13, false, 0xFF263238);
            label.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            line.addView(label);
            Button edit = btn("Edit warna", v -> {
                if (holder[0] != null) holder[0].dismiss();
                showColorEditor(e);
            });
            edit.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            line.addView(edit);
            box.addView(line);
        }
        holder[0] = showResponsive(new AlertDialog.Builder(this)
                .setTitle("Pengaturan Warna")
                .setView(scrollOf(box))
                .setNegativeButton("Tutup", null)
                .setPositiveButton("Reset ke Warna Default", (d, w) -> {
                    for (ColorEntry e : colorEntries()) applyColor(e.key, e.defaultColor);
                    saveAndRefresh();
                    toast("Warna dikembalikan ke default");
                }));
    }

    private void showColorEditor(ColorEntry entry) {
        final int[] current = {entry.color};
        LinearLayout box = formBox();
        TextView preview = tv("  Pratinjau: " + entry.name + "  ", 15, true, Color.WHITE);
        preview.setGravity(Gravity.CENTER);
        preview.setPadding(dp(8), dp(12), dp(8), dp(12));
        box.addView(preview);
        TextView warn = tv("", 13, true, 0xFFB71C1C);
        box.addView(warn);

        SeekBar[] sliders = new SeekBar[3];
        TextView[] sliderLabels = new TextView[3];
        String[] channelNames = {"Merah (R)", "Hijau (G)", "Biru (B)"};
        EditText hex = input("Hex, mis. #1E88E5", Logic.toHexColor(entry.color), false);

        Runnable refreshPreview = () -> {
            int c = current[0];
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(c);
            bg.setCornerRadius(dp(8));
            preview.setBackground(bg);
            preview.setTextColor(StripMapView.isDark(c) ? Color.WHITE : 0xFF263238);
            preview.setText("  Pratinjau: " + entry.name + "  " + Logic.toHexColor(c) + "  ");
            int[] channels = {(c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF};
            for (int i = 0; i < 3; i++) {
                if (sliders[i].getProgress() != channels[i]) sliders[i].setProgress(channels[i]);
                sliderLabels[i].setText(channelNames[i] + ": " + channels[i]);
            }
            if (!hex.getText().toString().equalsIgnoreCase(Logic.toHexColor(c)))
                hex.setText(Logic.toHexColor(c));
            StringBuilder w = new StringBuilder();
            for (ColorEntry other : colorEntries()) {
                if (other.key.equals(entry.key)) continue;
                if (Logic.isSimilarColor(c, other.color)) {
                    if (w.length() > 0) w.append("\n");
                    w.append("⚠ Warna ini sama/terlalu mirip dengan ").append(other.name)
                            .append(" (").append(Logic.toHexColor(other.color)).append(").");
                }
            }
            warn.setText(w.toString());
            warn.setVisibility(w.length() == 0 ? View.GONE : View.VISIBLE);
        };

        box.addView(tv("Pilih dari palet:", 13, true, 0xFF37474F));
        int[] palette = {
                0xFF8D5A2B, 0xFFF28C28, 0xFF1E88E5, 0xFF43A047, 0xFFE53935, 0xFF37474F,
                0xFF8E24AA, 0xFF00897B, 0xFFD81B60, 0xFF3949AB, 0xFF7CB342, 0xFFFB8C00,
                0xFF00ACC1, 0xFF5E35B1, 0xFFC0CA33, 0xFF6D4C41, 0xFF000000, 0xFFFFFFFF};
        int paletteCols = Logic.paletteColumns(screenWidthDp(), fontScale());
        for (int i = 0; i < palette.length; i += paletteCols) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = i; j < Math.min(i + paletteCols, palette.length); j++) {
                final int c = palette[j];
                Button sw = new Button(this);
                sw.setText("");
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(c);
                bg.setCornerRadius(dp(6));
                bg.setStroke(dp(1), 0xFF90A4AE);
                sw.setBackground(bg);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
                lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                sw.setLayoutParams(lp);
                sw.setOnClickListener(v -> { current[0] = c; refreshPreview.run(); });
                row.addView(sw);
            }
            box.addView(row);
        }

        box.addView(tv("Atur manual (slider RGB):", 13, true, 0xFF37474F));
        for (int i = 0; i < 3; i++) {
            sliderLabels[i] = tv(channelNames[i], 13, false, 0xFF37474F);
            sliders[i] = new SeekBar(this);
            sliders[i].setMax(255);
            final int idx = i;
            sliders[i].setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    if (!fromUser) return;
                    int c = current[0];
                    int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                    if (idx == 0) r = progress; else if (idx == 1) g = progress; else b = progress;
                    current[0] = 0xFF000000 | (r << 16) | (g << 8) | b;
                    refreshPreview.run();
                }
                @Override public void onStartTrackingTouch(SeekBar sb) {}
                @Override public void onStopTrackingTouch(SeekBar sb) {}
            });
            box.addView(sliderLabels[i]);
            box.addView(sliders[i]);
        }

        box.addView(tv("Atau input hex:", 13, true, 0xFF37474F));
        LinearLayout hexRow = new LinearLayout(this);
        hexRow.setOrientation(LinearLayout.HORIZONTAL);
        hex.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hexRow.addView(hex);
        Button applyHex = btn("Terapkan", v -> {
            try {
                current[0] = Logic.parseHexColor(hex.getText().toString());
                refreshPreview.run();
            } catch (IllegalArgumentException e) {
                toast(e.getMessage());
            }
        });
        applyHex.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        hexRow.addView(applyHex);
        box.addView(hexRow);
        refreshPreview.run();

        showResponsive(new AlertDialog.Builder(this)
                .setTitle("Warna: " + entry.name)
                .setView(scrollOf(box))
                .setNegativeButton("Batal", null)
                .setNeutralButton("Reset Default", (d, w) -> {
                    applyColor(entry.key, entry.defaultColor);
                    saveAndRefresh();
                })
                .setPositiveButton("Simpan", (d, w) -> {
                    // Hex yang diubah tapi lupa "Terapkan" tetap dipakai.
                    try {
                        int hexColor = Logic.parseHexColor(hex.getText().toString());
                        if (hexColor != current[0]) current[0] = hexColor;
                    } catch (IllegalArgumentException e) {
                        toast(e.getMessage());
                        return;
                    }
                    applyColor(entry.key, current[0]);
                    saveAndRefresh();
                }));
    }

    // ---------- Reset ----------
    private void showResetDialog() {
        if (!requireActiveLocation()) return;
        String resetScope = workspace.activeEntry().label + " • "
                + workspace.activeEntry().activeLocation().label;
        showResponsive(new AlertDialog.Builder(this)
                .setTitle("Reset Lokasi Ini")
                .setMessage("Hanya " + resetScope
                        + " yang diganti. Pekerjaan/lokasi lain tidak berubah.\n\n"
                        + "Kosongkan segmennya saja, atau kosongkan semua isi pekerjaan ini?")
                .setNegativeButton("Batal", null)
                .setNeutralButton("Kosongkan Ini", (d, w) -> confirmAction(
                        "Kosongkan semua segmen, pengecualian, dan titik ukur volume di "
                                + resetScope + "?",
                        () -> {
                            // Segmen/pengecualian/tanda + titik ukur dan
                            // pengaturan/override volume dikosongkan;
                            // lokasi, CPCL, jenis, dan warna dipertahankan.
                            project.segments.clear();
                            project.exclusions.clear();
                            project.markedGaps.clear();
                            project.resetVolume();
                            saveAndRefresh();
                        }))
                .setPositiveButton("Kosongkan Semua", (d, w) -> confirmAction(
                        "Ganti isi " + resetScope
                                + " menjadi kosong/0?",
                        () -> {
                            workspace.replaceActiveProject(Model.emptyProject());
                            project = workspace.activeProject();
                            saveAndRefresh();
                        }))
                );
    }

    private void confirmAction(String message, Runnable action) {
        showResponsive(new AlertDialog.Builder(this)
                .setTitle("Konfirmasi")
                .setMessage(message)
                .setNegativeButton("Batal", null)
                .setPositiveButton("Ya", (d, w) -> action.run())
                );
    }

    // ---------- Rekap teks / CSV ----------
    private String recapTextSingle() {
        StringBuilder sb = new StringBuilder();
        // Judul teks bagikan: nama pekerjaan saja, bukan nama daftar kerja.
        sb.append(Model.exportTitle(project)).append("\n");
        sb.append(Model.locationHeader(project));
        sb.append("Tampilan strip map: ").append(viewCumulative
                ? "Keseluruhan (kumulatif, yang nyambung digabung)"
                : "Per Tanggal Update").append("\n\n");
        sb.append("Total m lari (kiri + kanan):\n");
        for (Model.WorkType type : project.types) {
            Logic.RecapTotal t = recapTotalFor(type);
            sb.append("- ").append(type.name)
                    .append(": selesai ").append(Logic.formatNumberId(t.selesaiTotal))
                    .append(" m lari (kiri ").append(Logic.formatMeters(t.selesaiKiri))
                    .append(" + kanan ").append(Logic.formatMeters(t.selesaiKanan)).append(")")
                    .append(", sisa ").append(Logic.formatNumberId(t.sisaTotal)).append(" m lari")
                    .append(", target bersih ").append(Logic.formatNumberId(t.totalBersih))
                    .append(" m lari");
            if (t.adaPengecualian())
                sb.append(" (kotor ").append(Logic.formatNumberId(t.totalKotor))
                        .append(", pengecualian kiri ").append(Logic.formatMeters(t.pengecualianKiri))
                        .append(" + kanan ").append(Logic.formatMeters(t.pengecualianKanan)).append(")");
            sb.append(", progres ").append(Logic.formatPercent(t.persenTotal)).append("\n");
        }
        sb.append("\n");
        for (String side : new String[]{Logic.SIDE_LEFT, Logic.SIDE_RIGHT}) {
            sb.append("Sisi ").append(Logic.sideLabel(side)).append(":\n");
            for (Model.WorkType type : project.types) {
                Logic.Recap r = recapFor(side, type);
                sb.append("- ").append(type.name)
                        .append(": selesai ").append(Logic.formatMeters(r.selesai))
                        .append(", belum ").append(Logic.formatMeters(r.belum))
                        .append(", pengecualian ").append(Logic.formatMeters(r.exclusionLength))
                        .append(", target bersih ").append(Logic.formatMeters(r.targetBersih))
                        .append(", progres ").append(Logic.formatPercent(r.persen))
                        .append("\n");
            }
            sb.append("\n");
        }
        if (!project.segments.isEmpty()) {
            sb.append("Segmen pekerjaan:\n");
            for (Model.Segment sgm : project.segments) {
                Model.WorkType t = project.typeById(sgm.typeId);
                sb.append("- ").append(Logic.sideLabel(sgm.side)).append(" \u2022 ")
                        .append(t == null ? "?" : t.name)
                        .append(" STA ").append(Logic.formatStaRange(sgm.start, sgm.end))
                        .append(" • ").append(sgm.date == null || sgm.date.isEmpty()
                                ? "sebelumnya" : Logic.formatDateId(sgm.date))
                        .append("\n");
            }
            sb.append("\n");
        }
        boolean adaSisa = false;
        for (String side : new String[]{Logic.SIDE_LEFT, Logic.SIDE_RIGHT}) {
            for (Model.WorkType type : project.types) {
                for (Logic.Interval gap : Logic.gaps(project.staStart, project.staEnd,
                        project.segmentIntervals(side, type.id),
                        project.exclusionIntervals(side, type.id))) {
                    if (!adaSisa) { sb.append("Sisa / celah:\n"); adaSisa = true; }
                    sb.append("- ").append(project.isGapMarked(side, type.id, gap)
                                    ? "Belum dikerjakan" : "Belum diisi")
                            .append(" \u2014 ").append(Logic.sideLabel(side)).append(" \u2022 ")
                            .append(type.name).append(" STA ")
                            .append(Logic.formatStaRange(gap.start, gap.end)).append("\n");
                }
            }
        }
        if (adaSisa) sb.append("\n");
        if (!project.exclusions.isEmpty()) {
            sb.append("Penjelasan Pengecualian:\n");
            for (String line : Model.numberedExclusionLines(project))
                sb.append(line).append("\n");
        }
        sb.append("\n").append(Volume.detailText(project));
        sb.append("\nLegenda warna:\n");
        for (Model.WorkType t : project.types)
            sb.append("- ").append(t.name).append(" ").append(Logic.toHexColor(t.color)).append("\n");
        sb.append("- Belum dikerjakan ").append(Logic.toHexColor(project.colorUnfinished)).append("\n");
        sb.append("- Pengecualian ").append(Logic.toHexColor(project.colorExclusion)).append("\n");
        sb.append("- Belum diisi ").append(Logic.toHexColor(project.colorUnfilled)).append("\n");
        return sb.toString();
    }

    private String csvTextSingle() {
        StringBuilder sb = new StringBuilder();
        sb.append("Judul;").append(csvCell(Model.exportTitle(project))).append("\n");
        sb.append("LOKASI PEKERJAAN\n");
        sb.append("Nama Pekerjaan;").append(csvCell(project.name)).append("\n");
        sb.append("Kabupaten;").append(csvCell(project.kabupaten)).append("\n");
        sb.append("Kecamatan;").append(csvCell(project.kecamatan)).append("\n");
        sb.append("Desa;").append(csvCell(project.desa)).append("\n");
        sb.append("D.I.;").append(csvCell(project.di)).append("\n");
        sb.append("PokTan;").append(csvCell(project.poktan)).append("\n");
        sb.append("CPCL (m);").append(trimNumber(project.effectiveCpcl())).append("\n");
        sb.append("Target kiri (m);").append(trimNumber(project.effectiveCpcl())).append("\n");
        sb.append("Target kanan (m);").append(trimNumber(project.effectiveCpcl())).append("\n");
        sb.append("Total m lari (m);").append(trimNumber(project.totalMLari())).append("\n");
        sb.append("STA awal;").append(Logic.formatSta(project.staStart)).append("\n");
        sb.append("STA akhir;").append(Logic.formatSta(project.staEnd)).append("\n\n");
        sb.append("SEGMEN PEKERJAAN\n");
        sb.append("Sisi;Jenis;STA awal;STA akhir;Panjang (m);Tanggal Update;Warna;Catatan\n");
        for (Model.Segment s : project.segments) {
            Model.WorkType t = project.typeById(s.typeId);
            sb.append(Logic.sideLabel(s.side)).append(";")
                    .append(csvCell(t == null ? "" : t.name)).append(";")
                    .append(Logic.formatSta(s.start)).append(";")
                    .append(Logic.formatSta(s.end)).append(";")
                    .append(trimNumber(s.end - s.start)).append(";")
                    .append(s.date == null || s.date.isEmpty()
                            ? "sebelumnya" : Logic.formatDateId(s.date)).append(";")
                    .append(t == null ? "" : Logic.toHexColor(t.color)).append(";")
                    .append(csvCell(s.note)).append("\n");
        }
        sb.append("\nPENGECUALIAN\n");
        sb.append("No;Sisi;Alasan;Berlaku untuk jenis;STA awal;STA akhir;Panjang (m);Rentang STA;Catatan\n");
        java.util.List<Model.Exclusion> csvExcl = Model.sortedExclusions(project);
        for (int ei = 0; ei < csvExcl.size(); ei++) {
            Model.Exclusion e = csvExcl.get(ei);
            sb.append(ei + 1).append(";")
                    .append(Logic.sideLabel(e.side)).append(";")
                    .append(csvCell(e.reason)).append(";")
                    .append(csvCell(Model.exclusionScopeLabel(project, e))).append(";")
                    .append(Logic.formatSta(e.start)).append(";")
                    .append(Logic.formatSta(e.end)).append(";")
                    .append(trimNumber(e.end - e.start)).append(";")
                    .append(csvCell(Logic.formatStaRangeFull(e.start, e.end))).append(";")
                    .append(csvCell(e.note)).append("\n");
        }
        sb.append("\nREKAP\n");
        sb.append("Sisi;Jenis;Selesai (m);Belum (m);Pengecualian (m);Target bersih (m);Progres\n");
        for (String side : new String[]{Logic.SIDE_LEFT, Logic.SIDE_RIGHT}) {
            for (Model.WorkType type : project.types) {
                Logic.Recap r = recapFor(side, type);
                sb.append(Logic.sideLabel(side)).append(";")
                        .append(csvCell(type.name)).append(";")
                        .append(trimNumber(r.selesai)).append(";")
                        .append(trimNumber(r.belum)).append(";")
                        .append(trimNumber(r.exclusionLength)).append(";")
                        .append(trimNumber(r.targetBersih)).append(";")
                        .append(Logic.formatPercent(r.persen)).append("\n");
            }
        }
        sb.append("\nREKAP TOTAL M LARI (KIRI + KANAN)\n");
        sb.append("Jenis;CPCL (m);Target kiri (m);Target kanan (m);Total kotor (m lari);"
                + "Pengecualian kiri (m);Pengecualian kanan (m);Target bersih total (m lari);"
                + "Selesai kiri (m);Selesai kanan (m);Selesai total (m lari);Sisa (m lari);Progres\n");
        for (Model.WorkType type : project.types) {
            Logic.RecapTotal t = recapTotalFor(type);
            sb.append(csvCell(type.name)).append(";")
                    .append(trimNumber(t.cpcl)).append(";")
                    .append(trimNumber(t.targetKiriKotor)).append(";")
                    .append(trimNumber(t.targetKananKotor)).append(";")
                    .append(trimNumber(t.totalKotor)).append(";")
                    .append(trimNumber(t.pengecualianKiri)).append(";")
                    .append(trimNumber(t.pengecualianKanan)).append(";")
                    .append(trimNumber(t.totalBersih)).append(";")
                    .append(trimNumber(t.selesaiKiri)).append(";")
                    .append(trimNumber(t.selesaiKanan)).append(";")
                    .append(trimNumber(t.selesaiTotal)).append(";")
                    .append(trimNumber(t.sisaTotal)).append(";")
                    .append(Logic.formatPercent(t.persenTotal)).append("\n");
        }
        sb.append("\nSISA / CELAH\n");
        sb.append("Sisi;Jenis;Status;STA awal;STA akhir;Panjang (m)\n");
        for (String side : new String[]{Logic.SIDE_LEFT, Logic.SIDE_RIGHT}) {
            for (Model.WorkType type : project.types) {
                List<Logic.Interval> gaps = Logic.gaps(project.staStart, project.staEnd,
                        project.segmentIntervals(side, type.id),
                        project.exclusionIntervals(side, type.id));
                for (Logic.Interval gap : gaps) {
                    sb.append(Logic.sideLabel(side)).append(";")
                            .append(csvCell(type.name)).append(";")
                            .append(project.isGapMarked(side, type.id, gap)
                                    ? "Belum dikerjakan" : "Belum diisi").append(";")
                            .append(Logic.formatSta(gap.start)).append(";")
                            .append(Logic.formatSta(gap.end)).append(";")
                            .append(trimNumber(gap.length())).append("\n");
                }
            }
        }
        // Volume terpasang (v2.3): titik, rata-rata, hasil, material, rumus.
        Volume.Result vr = Volume.compute(project);
        sb.append("\nVOLUME TERPASANG\n");
        sb.append("TITIK UKUR STA\n");
        sb.append("No;STA titik;Tanggal;a1 lebar atas pasangan kiri (m);"
                + "a2 lebar atas pasangan kanan (m);b1 lebar bawah pasangan kiri (m);"
                + "b2 lebar bawah pasangan kanan (m);H (m);t (m);"
                + "B1 lebar bukaan atas saluran tercatat (m);"
                + "B2 lebar dasar saluran tercatat (m)\n");
        for (int i = 0; i < project.points.size(); i++) {
            Model.MeasurePoint pt = project.points.get(i);
            sb.append(i + 1).append(";")
                    .append(csvCell(Volume.displayPointName(pt.name, i))).append(";")
                    .append(pt.date == null || pt.date.isEmpty()
                            ? "" : Logic.formatDateId(pt.date)).append(";")
                    .append(trimNumber(pt.a1)).append(";")
                    .append(trimNumber(pt.a2)).append(";")
                    .append(trimNumber(pt.b1)).append(";")
                    .append(trimNumber(pt.b2)).append(";")
                    .append(trimNumber(pt.h)).append(";")
                    .append(trimNumber(pt.t)).append(";")
                    .append(pt.capB1 == null ? "" : trimNumber(pt.capB1)).append(";")
                    .append(pt.capB2 == null ? "" : trimNumber(pt.capB2)).append("\n");
        }
        if (project.points.isEmpty())
            sb.append("Belum ada titik ukur STA; volume terpasang 0.\n");
        sb.append("RINGKASAN VOLUME\n");
        for (String line : Volume.resultLines(project, vr))
            sb.append(csvCell(line)).append("\n");
        sb.append("DETAIL RUMUS & KOEFISIEN\n");
        for (String line : Volume.detailedLines(project, vr))
            sb.append(csvCell(line)).append("\n");
        return sb.toString();
    }

    private String combinedTextHeader() {
        Workspace.Entry entry = workspace.activeEntry();
        Workspace.Combined c = Workspace.combined(entry);
        StringBuilder sb = new StringBuilder();
        sb.append("RINGKASAN GABUNGAN POKTAN\n");
        sb.append(entry.label).append(" • ").append(entry.locations.size())
                .append(" lokasi • CPCL total ").append(Logic.formatMeters(c.cpclTotal))
                .append(" • ").append(Logic.formatNumberId(c.totalMLari)).append(" m lari\n");
        for (Model.WorkType type : entry.locations.get(0).project.types) {
            Logic.RecapTotal r = c.recapByType.get(type.id);
            if (r != null) sb.append("- ").append(type.name).append(": selesai ")
                    .append(Logic.formatNumberId(r.selesaiTotal)).append(" / ")
                    .append(Logic.formatNumberId(r.totalBersih)).append(" m lari, sisa ")
                    .append(Logic.formatNumberId(r.sisaTotal)).append(", ")
                    .append(Logic.formatPercent(r.persenTotal)).append("\n");
        }
        sb.append("\nTOTAL VOLUME & MATERIAL GABUNGAN\n");
        sb.append("Lokasi;Pasangan Batu;Plesteran;Acian;Batu;Pasir;Semen\n");
        for (Workspace.Location loc : entry.locations) {
            Volume.Result r = Volume.compute(loc.project);
            sb.append(loc.label).append(";")
                    .append(Volume.fmtVol(r.pasanganTotal)).append(" m³;")
                    .append(Volume.fmtArea(r.plesterTotal)).append(" m²;")
                    .append(Volume.fmtArea(r.acianTotal)).append(" m²;")
                    .append(Volume.fmtVol(r.batu)).append(" m³;")
                    .append(Volume.fmtVol(r.pasirTotal)).append(" m³;")
                    .append(Volume.fmtKg(r.semenTotalKg)).append(" kg (")
                    .append(r.semenZakBulat).append(" zak)\n");
        }
        sb.append("TOTAL POKTAN;").append(Volume.fmtVol(c.pasanganTotal)).append(" m³;")
                .append(Volume.fmtArea(c.plesterTotal)).append(" m²;")
                .append(Volume.fmtArea(c.acianTotal)).append(" m²;")
                .append(Volume.fmtVol(c.batu)).append(" m³;")
                .append(Volume.fmtVol(c.pasir)).append(" m³;")
                .append(Volume.fmtKg(c.semenKg)).append(" kg (")
                .append(c.semenZakBulat).append(" zak)\n\n");
        sb.append("HASIL AKHIR MATERIAL GABUNGAN\n")
                .append("Batu ").append(Volume.fmtVol(c.batu)).append(" m³\n")
                .append("Pasir ").append(Volume.fmtVol(c.pasir)).append(" m³\n")
                .append("Semen ").append(Volume.fmtKg(c.semenKg)).append(" kg = ")
                .append(c.semenZakBulat).append(" zak\n")
                .append("Plesteran ").append(Volume.fmtArea(c.plesterTotal)).append(" m²\n")
                .append("Acian ").append(Volume.fmtArea(c.acianTotal)).append(" m²\n");
        return sb.toString();
    }

    private String recapText() {
        Workspace.Entry entry = workspace.activeEntry();
        entry.ensureLocations();
        if (entry.locations.size() <= 1) return recapTextSingle();
        Model.Project old = project;
        StringBuilder sb = new StringBuilder(combinedTextHeader());
        for (Workspace.Location loc : entry.locations) {
            project = loc.project;
            sb.append("\n\n===== ").append(loc.label.toUpperCase(Locale.US))
                    .append(" =====\n").append(recapTextSingle());
        }
        project = old;
        return sb.toString();
    }

    private String csvText() {
        Workspace.Entry entry = workspace.activeEntry();
        entry.ensureLocations();
        if (entry.locations.size() <= 1) return csvTextSingle();
        Model.Project old = project;
        StringBuilder sb = new StringBuilder(combinedTextHeader());
        for (Workspace.Location loc : entry.locations) {
            project = loc.project;
            sb.append("\n\n===== ").append(loc.label.toUpperCase(Locale.US))
                    .append(" =====\n").append(csvTextSingle());
        }
        project = old;
        return sb.toString();
    }

    private String csvCell(String s) {
        if (s == null) return "";
        // Netralkan injeksi formula Excel.
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        if (s.contains(";") || s.contains("\"") || s.contains("\n"))
            return "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    // ---------- Ekspor ----------
    private void showExportDialog() {
        String[] items = {"Gambar PNG (Monitoring / Volume / Lengkap)",
                "PDF (strip map + rekap + volume + detail per 5 m di akhir)",
                "Excel (.xlsx) berumus — detail, bisa diedit & dilanjut manual",
                "CSV (segmen + rekap + volume, tanpa rumus)"};
        showResponsive(new AlertDialog.Builder(this)
                .setTitle("Ekspor")
                .setItems(items, (d, which) -> {
                    if (which == 0) showPngChoiceDialog();
                    else startExport(which == 1 ? "pdf" : which == 2 ? "xlsx" : "csv");
                }));
    }

    /** Pilihan isi gambar PNG (v2.3). */
    private void showPngChoiceDialog() {
        String[] items = {
                "Monitoring — strip map + legenda + pengecualian + ringkasan rekap",
                "Volume — detail volume terpasang saja",
                "Lengkap — monitoring + volume terpasang"};
        showResponsive(new AlertDialog.Builder(this)
                .setTitle("Gambar PNG")
                .setItems(items, (d, which) -> startExport(
                        which == 0 ? "png" : which == 1 ? "png-volume" : "png-lengkap")));
    }

    private void startExport(String kind) {
        pendingExport = kind;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(kind.startsWith("png") ? "image/png"
                : kind.equals("pdf") ? "application/pdf"
                : kind.equals("xlsx") ? "application/vnd.openxmlformats-officedocument"
                        + ".spreadsheetml.sheet"
                : "text/csv");
        intent.putExtra(Intent.EXTRA_TITLE, exportFileName(pendingExport));
        try {
            startActivityForResult(intent, REQ_EXPORT);
        } catch (Exception e) {
            toast("Pemilih file tidak tersedia: " + e.getMessage());
        }
    }

    private String exportFileName(String kind) {
        if (kind.equals("png-volume"))
            return workspace.exportBaseName() + "-Volume.png";
        if (kind.equals("png-lengkap"))
            return workspace.exportBaseName() + "-Lengkap.png";
        return workspace.exportBaseName() + "." + kind;
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_EXPORT || resultCode != RESULT_OK || data == null
                || data.getData() == null || pendingExport == null) return;
        Uri uri = data.getData();
        try {
            // Render dulu ke memori: file tujuan lama tidak terpotong
            // bila render gagal di tengah.
            java.io.ByteArrayOutputStream mem = new java.io.ByteArrayOutputStream();
            if (pendingExport.startsWith("png")) {
                Bitmap bmp = renderBitmap(pendingExport.equals("png-volume")
                        ? ExportPlan.PNG_VOLUME
                        : pendingExport.equals("png-lengkap")
                                ? ExportPlan.PNG_LENGKAP : ExportPlan.PNG_MONITORING);
                if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, mem))
                    throw new IllegalStateException("Gagal membuat PNG");
                bmp.recycle();
            } else if (pendingExport.equals("pdf")) {
                writePdf(mem);
            } else if (pendingExport.equals("xlsx")) {
                mem.write(XlsxExport.build(workspace.activeEntry(), viewCumulative));
            } else {
                mem.write(0xEF); mem.write(0xBB); mem.write(0xBF); // BOM UTF-8 Excel
                mem.write(csvText().getBytes(StandardCharsets.UTF_8));
            }
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new IllegalStateException("File tidak bisa dibuka");
                out.write(mem.toByteArray());
                out.flush();
            }
            toast("Ekspor " + pendingExport.toUpperCase(Locale.US) + " tersimpan");
        } catch (Exception e) {
            toast("Ekspor gagal: " + e.getMessage());
        }
        pendingExport = null;
    }

    /** Gambar teks menyusut agar judul panjang tidak keluar halaman ekspor. */
    private void drawFittedText(Canvas c, String text, float x, float y,
                                Paint paint, float maxWidth) {
        float size = paint.getTextSize();
        while (size > 12 && paint.measureText(text) > maxWidth) {
            size -= 2;
            paint.setTextSize(size);
        }
        c.drawText(text, x, y, paint);
    }

    private Bitmap renderBitmap(int pngMode) {
        Workspace.Entry entry = workspace.activeEntry();
        entry.ensureLocations();
        if (entry.showAll && entry.locations.size() > 1) {
            int[] size = ExportRenderer.combinedPngSize(entry);
            Bitmap bmp = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
            ExportRenderer.drawCombinedPng(new Canvas(bmp), entry);
            return bmp;
        }
        int[] size = ExportRenderer.pngSize(project, pngMode);
        Bitmap bmp = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        String label = entry.locations.size() > 1
                ? entry.label + " • " + entry.activeLocation().label : entry.label;
        ExportRenderer.drawPng(c, project, label, viewCumulative, pngMode);
        return bmp;
    }

    private void writePdf(OutputStream out) throws Exception {
        // A4 landscape: halaman strip map + halaman rekap berkartu visual
        // seperti tampilan aplikasi (swatch, progress bar), bukan teks polos.
        PdfDocument doc = new PdfDocument();
        int pageW = (int) ExportPlan.PAGE_W, pageH = (int) ExportPlan.PAGE_H;
        int pages = ExportRenderer.pdfPageCount(workspace.activeEntry());
        try {
            for (int i = 0; i < pages; i++) {
                PdfDocument.PageInfo info =
                        new PdfDocument.PageInfo.Builder(pageW, pageH, i + 1).create();
                PdfDocument.Page page = doc.startPage(info);
                ExportRenderer.drawPdfPage(page.getCanvas(), workspace.activeEntry(),
                        viewCumulative, i);
                doc.finishPage(page);
            }
            doc.writeTo(out);
        } finally {
            doc.close();
        }
    }

    private void shareRecap() {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_SUBJECT, "Rekap — " + Model.exportTitle(project));
        intent.putExtra(Intent.EXTRA_TEXT, recapText());
        try {
            startActivity(Intent.createChooser(intent, "Bagikan rekap"));
        } catch (Exception e) {
            toast("Tidak ada aplikasi untuk berbagi: " + e.getMessage());
        }
    }
}
