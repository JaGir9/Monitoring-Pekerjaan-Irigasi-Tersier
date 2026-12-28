package id.nexcore.stripmap;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** Tampilan strip map: baris per sisi per jenis, penggaris STA, arsir celah/pengecualian. */
public class StripMapView extends View {
    public interface Listener {
        void onSegmentTap(Model.Segment segment);
        void onGapTap(String side, Model.WorkType type, Logic.Interval gap, boolean marked);
        void onExclusionTap(Model.Exclusion exclusion);
    }

    public static class Hit {
        public RectF rect;
        public String kind; // segment / gap / exclusion
        public Model.Segment segment;
        public Model.Exclusion exclusion;
        public String side;
        public Model.WorkType type;
        public Logic.Interval gap;
        public boolean marked;
    }

    public static class Row {
        public String side;
        public Model.WorkType type;
        public Row(String side, Model.WorkType type) { this.side = side; this.type = type; }
        public String label() {
            return (Logic.SIDE_LEFT.equals(side) ? "KIRI" : "KANAN") + " • " + type.name;
        }
    }

    private Model.Project project;
    private Listener listener;
    private boolean cumulative = false;
    private float visibleLeftPx = -1, visibleWidthPx = -1;
    private float pxPerMeter = 3f;
    private final List<Hit> hits = new ArrayList<>();

    public StripMapView(Context context) {
        super(context);
        setBackgroundColor(Color.WHITE);
    }

    public void setProject(Model.Project p) { project = p; requestLayout(); invalidate(); }
    public void setListener(Listener l) { listener = l; }
    /** Mode tampilan: false=per tanggal update, true=keseluruhan kumulatif. */
    public void setCumulative(boolean v) { cumulative = v; invalidate(); }
    public boolean isCumulative() { return cumulative; }
    /** Area yang benar-benar terlihat di layar (dari HorizontalScrollView). */
    public void setVisibleRange(float leftPx, float widthPx) {
        if (Math.abs(leftPx - visibleLeftPx) > 1 || Math.abs(widthPx - visibleWidthPx) > 1) {
            visibleLeftPx = leftPx; visibleWidthPx = widthPx; invalidate();
        }
    }
    public void setPxPerMeter(float v) { pxPerMeter = Math.max(0.4f, Math.min(30f, v)); requestLayout(); invalidate(); }
    public float getPxPerMeter() { return pxPerMeter; }

    public static List<Row> rows(Model.Project p) {
        List<Row> rows = new ArrayList<>();
        for (String side : new String[]{Logic.SIDE_LEFT, Logic.SIDE_RIGHT})
            for (Model.WorkType t : p.types) rows.add(new Row(side, t));
        return rows;
    }

    private float density() { return getResources().getDisplayMetrics().density; }
    /** Skala font sistem dibatasi agar baris membesar rapi, tidak meledak. */
    private float fontScale() {
        float fs = getResources().getConfiguration().fontScale;
        return Math.max(1f, Math.min(1.5f, fs));
    }
    public float rulerHeightPx() { return 38f * fontScale() * density(); }
    public float rowHeightPx() { return 36f * fontScale() * density(); }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        float range = project == null ? 200f : (float) Math.max(1, project.staEnd - project.staStart);
        int w = (int) Math.ceil(range * pxPerMeter * density()) + (int) (16 * density());
        int rows = project == null ? 8 : rows(project).size();
        int h = (int) Math.ceil(rulerHeightPx() + rows * rowHeightPx() + 8 * density());
        // Lebar mengikuti isi agar bisa scroll horizontal.
        setMeasuredDimension(w, h);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (project == null) return;
        hits.clear();
        float d = density();
        float plotW = (float) (project.staEnd - project.staStart) * pxPerMeter * d;
        float visL = visibleLeftPx >= 0 ? visibleLeftPx : 0;
        float visR = visibleWidthPx > 0 ? visL + visibleWidthPx : getWidth();
        drawMap(canvas, project, 8 * d, 4 * d, 0, plotW, rulerHeightPx(), rowHeightPx(),
                11f * Math.min(fontScale(), 1.3f) * d, hits, cumulative, visL, visR);
    }

    private float touchDownX, touchDownY;

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            touchDownX = event.getX();
            touchDownY = event.getY();
            return true;
        }
        if (event.getAction() == MotionEvent.ACTION_UP && listener != null) {
            // Geser strip map bukan ketuk: abaikan bila jari bergerak jauh.
            float slop = 12f * density();
            if (Math.abs(event.getX() - touchDownX) > slop
                    || Math.abs(event.getY() - touchDownY) > slop)
                return true;
            float x = event.getX(), y = event.getY();
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit h = hits.get(i);
                if (h.rect.contains(x, y)) {
                    if ("exclusion".equals(h.kind)) listener.onExclusionTap(h.exclusion);
                    else if ("segment".equals(h.kind)) listener.onSegmentTap(h.segment);
                    else listener.onGapTap(h.side, h.type, h.gap, h.marked);
                    performClick();
                    return true;
                }
            }
        }
        return super.onTouchEvent(event);
    }

    @Override public boolean performClick() { return super.performClick(); }

    // ---------- Menggambar (dipakai layar + ekspor PNG/PDF) ----------
    public static float mapHeight(Model.Project p, float rulerH, float rowH) {
        return rulerH + rows(p).size() * rowH;
    }

    public static void drawMap(Canvas c, Model.Project p, float x, float y, float labelW,
                               float plotW, float rulerH, float rowH, float textSize,
                               List<Hit> hits) {
        drawMap(c, p, x, y, labelW, plotW, rulerH, rowH, textSize, hits,
                false, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY);
    }

    public static void drawMap(Canvas c, Model.Project p, float x, float y, float labelW,
                               float plotW, float rulerH, float rowH, float textSize,
                               List<Hit> hits, boolean cumulative,
                               float visibleLeft, float visibleRight) {
        drawMapRange(c, p, x, y, labelW, plotW, rulerH, rowH, textSize, hits,
                cumulative, visibleLeft, visibleRight,
                p.staStart, p.staEnd, 0, false);
    }

    /**
     * Strip map pada rentang STA tertentu untuk halaman Detail Per 5 m
     * PDF (v2.8): penggaris dipaksa tiap 5 m dan label segmen memakai
     * potongan STA pada halaman itu, bukan total segmen keseluruhan,
     * agar tidak disingkat dan pita pengecualian tidak kepotong.
     */
    public static void drawMapRange(Canvas c, Model.Project p, float x, float y, float labelW,
                               float plotW, float rulerH, float rowH, float textSize,
                               List<Hit> hits, boolean cumulative,
                               float visibleLeft, float visibleRight,
                               double rangeStart, double rangeEnd,
                               double forcedTickStep, boolean clipLabels) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(0xFF263238);
        text.setTextSize(textSize);
        double lo = rangeStart, hi = Math.max(rangeStart + 1.0, rangeEnd);
        double range = Math.max(1, hi - lo);
        float plotX = x + labelW;
        List<Row> rows = rows(p);
        // Area yang benar-benar terlihat (saat strip map digeser ke samping,
        // label tidak boleh setengah terpotong di tepi layar).
        android.graphics.Rect clip = c.getClipBounds();
        float visLeft = Math.max(plotX, Math.max(clip.left, visibleLeft));
        float visRight = Math.min(plotX + plotW, Math.min(clip.right, visibleRight));
        if (visRight <= visLeft) { visLeft = plotX; visRight = plotX + plotW; }

        // Latar + garis baris
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        c.drawRect(x, y, plotX + plotW, y + rulerH + rows.size() * rowH, paint);

        // Penggaris STA
        double step = forcedTickStep > 0 ? forcedTickStep : tickStep(range, plotW);
        paint.setStrokeWidth(Math.max(1f, textSize / 11f));
        for (double sta = Math.ceil(lo / step) * step; sta <= hi + 0.001; sta += step) {
            float tx = plotX + (float) ((sta - lo) / range) * plotW;
            paint.setColor(0xFFB0BEC5);
            c.drawLine(tx, y + rulerH * 0.55f, tx, y + rulerH + rows.size() * rowH, paint);
            String label = Logic.formatSta(sta);
            float tw = text.measureText(label);
            // Tick di luar area terlihat: labelnya jangan digeser masuk
            // (jadi setengah huruf / menyesatkan), cukup garisnya saja.
            if (tw > visRight - visLeft) continue;
            if (tx < visLeft - tw * 0.6f || tx > visRight + tw * 0.6f) continue;
            float lx = Math.max(visLeft, Math.min(tx - tw / 2, visRight - tw));
            c.drawText(label, lx, y + rulerH * 0.45f, text);
        }
        paint.setColor(0xFF78909C);
        c.drawLine(plotX, y + rulerH, plotX + plotW, y + rulerH, paint);

        // Baris
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            float top = y + rulerH + i * rowH;
            float bottom = top + rowH;
            if (i % 2 == 1) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFF5F7F5);
                c.drawRect(x, top, plotX + plotW, bottom, paint);
            }
            if (labelW > 0) {
                text.setColor(0xFF263238);
                String label = row.label();
                while (label.length() > 4 && text.measureText(label) > labelW - 8)
                    label = label.substring(0, label.length() - 1);
                c.drawText(label, x + 4, top + rowH / 2 + textSize * 0.35f, text);
            }
            float pad = rowH * 0.14f;
            // Celah (belum diisi putih putus-putus / belum dikerjakan merah arsir)
            List<Logic.Interval> gaps = Logic.gaps(lo, hi,
                    p.segmentIntervals(row.side, row.type.id),
                    p.exclusionIntervals(row.side, row.type.id));
            for (Logic.Interval gap : gaps) {
                float gx1 = plotX + (float) ((gap.start - lo) / range) * plotW;
                float gx2 = plotX + (float) ((gap.end - lo) / range) * plotW;
                if (gx2 - gx1 < 1) continue;
                boolean marked = p.isGapMarked(row.side, row.type.id, gap);
                RectF r = new RectF(gx1, top + pad, gx2, bottom - pad);
                if (marked) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(withAlpha(p.colorUnfinished, 60));
                    c.drawRect(r, paint);
                    drawHatch(c, r, p.colorUnfinished, false, textSize);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(p.colorUnfinished);
                    paint.setPathEffect(null);
                    c.drawRect(r, paint);
                } else {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.WHITE);
                    c.drawRect(r, paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(p.colorUnfilled);
                    paint.setPathEffect(new DashPathEffect(
                            new float[]{textSize * 0.5f, textSize * 0.35f}, 0));
                    c.drawRect(r, paint);
                    paint.setPathEffect(null);
                }
                if (hits != null) {
                    Hit h = new Hit();
                    h.rect = new RectF(gx1, top, gx2, bottom);
                    h.kind = "gap"; h.side = row.side; h.type = row.type;
                    h.gap = gap; h.marked = marked;
                    hits.add(h);
                }
            }
            // Segmen pekerjaan: per tanggal update (segmen asli) atau
            // keseluruhan kumulatif (yang nyambung digabung, yang
            // terpotong pengecualian/celah tetap terpisah).
            List<Model.Segment> drawSegs = new ArrayList<>();
            if (cumulative) {
                List<Logic.Interval> pieces = Logic.cumulativeIntervals(
                        p.segmentIntervals(row.side, row.type.id),
                        p.exclusionIntervals(row.side, row.type.id));
                for (Logic.Interval piece : pieces) {
                    Model.Segment cs = new Model.Segment();
                    cs.side = row.side; cs.typeId = row.type.id;
                    cs.start = piece.start; cs.end = piece.end;
                    cs.note = "Kumulatif keseluruhan";
                    drawSegs.add(cs);
                }
            } else {
                for (Model.Segment s : p.segments) {
                    if (s.typeId != row.type.id) continue;
                    if (!Logic.expandSides(s.side).contains(row.side)) continue;
                    drawSegs.add(s);
                }
            }
            for (Model.Segment s : drawSegs) {
                Logic.Interval segClip = Logic.clip(new Logic.Interval(s.start, s.end), lo, hi);
                if (segClip == null) continue;
                float sx1 = plotX + (float) ((segClip.start - lo) / range) * plotW;
                float sx2 = plotX + (float) ((segClip.end - lo) / range) * plotW;
                RectF r = new RectF(sx1, top + pad, sx2, bottom - pad);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(row.type.color);
                c.drawRect(r, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(darken(row.type.color));
                paint.setPathEffect(null);
                c.drawRect(r, paint);
                // Label STA + jarak auto-fit DI DALAM segmen (bagian yang
                // terlihat saat digeser), mengecil bila perlu, tidak
                // pernah meluber keluar segmen. Sempit: jarak saja.
                float vx1 = Math.max(sx1, visLeft), vx2 = Math.min(sx2, visRight);
                if (vx2 - vx1 >= textSize * 2.2f) {
                    RectF labelBox = new RectF(vx1, top + pad, vx2, bottom - pad);
                    Logic.LabelLayout layout = Logic.fitSegmentLabel(
                            clipLabels ? segClip.start : s.start,
                            clipLabels ? segClip.end : s.end,
                            cumulative ? "" : s.date,
                            labelBox.width(), labelBox.height(), textSize);
                    boolean dark = isDark(row.type.color);
                    drawInsideLabel(c, labelBox, layout,
                            dark ? Color.WHITE : 0xFF263238,
                            dark ? 0x55000000 : 0x66FFFFFF, textSize);
                }
                if (hits != null) {
                    Hit h = new Hit();
                    h.rect = new RectF(sx1, top, sx2, bottom);
                    h.kind = "segment"; h.segment = s;
                    hits.add(h);
                }
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0xFFCFD8DC);
            paint.setPathEffect(null);
            c.drawLine(x, bottom, plotX + plotW, bottom, paint);
        }

        // Pita pengecualian HANYA pada baris (sisi x jenis) yang dipilih.
        // Baris terpilih yang berurutan digabung jadi satu pita; baris jenis
        // lain tidak dipotong dan segmennya tidak tertutupi.
        for (Model.Exclusion e : p.exclusions) {
            Logic.Interval clipIv = Logic.clip(new Logic.Interval(e.start, e.end), lo, hi);
            if (clipIv == null) continue;
            float ex1 = plotX + (float) ((clipIv.start - lo) / range) * plotW;
            float ex2 = plotX + (float) ((clipIv.end - lo) / range) * plotW;
            for (String side : Logic.expandSides(e.side)) {
                int sideFirst = Logic.SIDE_LEFT.equals(side) ? 0 : p.types.size();
                int i = 0;
                while (i < p.types.size()) {
                    if (!e.appliesTo(p.types.get(i).id)) { i++; continue; }
                    int j = i;
                    while (j + 1 < p.types.size() && e.appliesTo(p.types.get(j + 1).id)) j++;
                    float top = y + rulerH + (sideFirst + i) * rowH;
                    float bottom = y + rulerH + (sideFirst + j + 1) * rowH;
                    i = j + 1;
                RectF r = new RectF(ex1, top, ex2, bottom);
                drawExclusionSwatch(c, r, p.colorExclusion, textSize);
                // Label pengecualian SELALU di dalam pita: nama + STA +
                // jarak disusun bertumpuk ke bawah memanfaatkan tinggi
                // pita (1/2/3-4 baris), ukuran huruf auto-fit agar pas
                // rapi, tidak pernah chip di luar / menutupi segmen lain /
                // terpotong tepi. Kotak label = bagian pita yang terlihat.
                float bx1 = Math.max(ex1, visLeft), bx2 = Math.min(ex2, visRight);
                if (bx2 - bx1 >= textSize * 1.6f) {
                    RectF labelBox = new RectF(bx1, top, bx2, bottom);
                    Logic.LabelLayout layout = Logic.fitExclusionLabel(
                            e.reason,
                            clipLabels ? clipIv.start : e.start,
                            clipLabels ? clipIv.end : e.end,
                            labelBox.width(), labelBox.height(), textSize);
                    drawInsideLabel(c, labelBox, layout, Color.WHITE,
                            withAlpha(p.colorExclusion, 218), textSize);
                }
                if (hits != null) {
                    Hit h = new Hit();
                    h.rect = new RectF(ex1, top, ex2, bottom);
                    h.kind = "exclusion"; h.exclusion = e;
                    hits.add(h);
                }
                } // while kelompok baris terpilih
            }
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xFF78909C);
        paint.setPathEffect(null);
        c.drawRect(plotX, y + rulerH, plotX + plotW, y + rulerH + rows.size() * rowH, paint);
    }

    /**
     * Gambar label bertumpuk di tengah kotak, dijamin di dalam kotak:
     * ukuran dari Logic.fitLabel diverifikasi ulang dengan ukuran teks
     * asli Paint dan dikecilkan lagi bila perlu, lalu canvas di-clip ke
     * kotak. Label vertikal diputar -90 derajat tetap di dalam kotak.
     */
    private static void drawInsideLabel(Canvas c, RectF box, Logic.LabelLayout layout,
                                        int textColor, int backColor, float baseTextSize) {
        if (layout == null || box.width() <= 2 || box.height() <= 2) return;
        c.save();
        c.clipRect(box);
        RectF drawBox = box;
        if (layout.vertical) {
            float cx = box.centerX(), cy = box.centerY();
            c.rotate(-90, cx, cy);
            drawBox = new RectF(cx - box.height() / 2f, cy - box.width() / 2f,
                    cx + box.height() / 2f, cy + box.width() / 2f);
        }
        float pad = Math.max(2f, baseTextSize * 0.28f);
        float availW = drawBox.width() - 2 * pad;
        float availH = drawBox.height() - 2 * pad;
        if (availW <= 2 || availH <= 2) { c.restore(); return; }
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(textColor);
        text.setFakeBoldText(true);
        float size = (float) layout.textSize;
        text.setTextSize(size);
        float maxW = 0;
        for (String line : layout.lines) maxW = Math.max(maxW, text.measureText(line));
        if (maxW > availW) size *= availW / maxW;
        float totalH = layout.lines.size() * size * 1.18f;
        if (totalH > availH) size *= availH / totalH;
        if (size < 3f) { c.restore(); return; }
        text.setTextSize(size);
        maxW = 0;
        for (String line : layout.lines) maxW = Math.max(maxW, text.measureText(line));
        totalH = layout.lines.size() * size * 1.18f;
        float cx = drawBox.centerX(), cy = drawBox.centerY();
        // Latar label di dalam kotak agar terbaca di atas arsir.
        Paint back = new Paint(Paint.ANTI_ALIAS_FLAG);
        back.setStyle(Paint.Style.FILL);
        back.setColor(backColor);
        float bw = Math.min(drawBox.width() - 2, maxW + pad * 1.2f);
        float bh = Math.min(drawBox.height() - 2, totalH + pad * 0.7f);
        c.drawRoundRect(new RectF(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2),
                Math.min(6f, size * 0.35f), Math.min(6f, size * 0.35f), back);
        float top = cy - totalH / 2f;
        for (int i = 0; i < layout.lines.size(); i++) {
            String line = layout.lines.get(i);
            float tw = text.measureText(line);
            c.drawText(line, cx - tw / 2, top + i * size * 1.18f + size * 0.88f, text);
        }
        c.restore();
    }

    private static double tickStep(double range, float plotW) {
        double[] steps = {5, 10, 25, 50, 100, 250, 500, 1000};
        for (double s : steps) {
            if (range / s <= Math.max(4, plotW / 90f)) return s;
        }
        return 1000;
    }

    /**
     * Satu-satunya cara menggambar pengecualian: isian warna pengecualian
     * alpha Model.EXCLUSION_FILL_ALPHA + arsir silang warna yang sama +
     * garis tepi warna yang sama. Dipakai pita strip map, legenda,
     * swatch Penjelasan Pengecualian, dan daftar sisa di ekspor, supaya
     * tidak ada lagi swatch hitam pekat yang beda dari pitanya.
     */
    public static void drawExclusionSwatch(Canvas c, RectF r, int color, float textSize) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(withAlpha(color, Model.EXCLUSION_FILL_ALPHA));
        c.drawRect(r, p);
        drawHatch(c, r, color, true, textSize);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, textSize / 12f));
        p.setColor(color);
        c.drawRect(r, p);
    }

    private static void drawHatch(Canvas c, RectF r, int color, boolean cross, float textSize) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStrokeWidth(Math.max(1f, textSize / 10f));
        float gap = Math.max(6f, textSize * 0.7f);
        c.save();
        c.clipRect(r);
        for (float x = r.left - r.height(); x < r.right; x += gap) {
            c.drawLine(x, r.bottom, x + r.height(), r.top, p);
            if (cross) c.drawLine(x, r.top, x + r.height(), r.bottom, p);
        }
        c.restore();
    }

    public static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0xFFFFFF);
    }

    public static int darken(int color) {
        int r = (int) (((color >> 16) & 0xFF) * 0.7f);
        int g = (int) (((color >> 8) & 0xFF) * 0.7f);
        int b = (int) ((color & 0xFF) * 0.7f);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    public static boolean isDark(int color) {
        double lum = 0.299 * ((color >> 16) & 0xFF)
                + 0.587 * ((color >> 8) & 0xFF) + 0.114 * (color & 0xFF);
        return lum < 150;
    }

    /** Legenda penjelasan warna. Mengembalikan tinggi yang dipakai. */
    public static float drawLegend(Canvas c, Model.Project p, float x, float y,
                                   float width, float textSize) {
        List<String> names = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        List<Integer> styles = new ArrayList<>(); // 0 penuh, 1 arsir, 2 silang, 3 putus-putus
        for (Model.WorkType t : p.types) { names.add(t.name); colors.add(t.color); styles.add(0); }
        names.add("Belum dikerjakan"); colors.add(p.colorUnfinished); styles.add(1);
        names.add("Pengecualian (jalan umum dll)"); colors.add(p.colorExclusion); styles.add(2);
        names.add("Belum diisi"); colors.add(p.colorUnfilled); styles.add(3);

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(0xFF263238);
        text.setTextSize(textSize);
        text.setFakeBoldText(true);
        c.drawText("Legenda warna:", x, y + textSize, text);
        // Nama legenda panjang menyusut agar tidak keluar kolom/kanvas.
        // (ukuran per entri diatur saat menggambar di bawah)
        text.setFakeBoldText(false);
        float rowH = textSize * 1.7f;
        float top = y + rowH;
        int cols = width > textSize * 42 ? 2 : 1;
        float colW = width / cols;
        float box = textSize * 1.15f;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < names.size(); i++) {
            float cx = x + (i % cols) * colW;
            float cy = top + (i / cols) * rowH;
            RectF r = new RectF(cx, cy, cx + box * 1.6f, cy + box);
            if (styles.get(i) == 3) {
                paint.setStyle(Paint.Style.FILL); paint.setColor(Color.WHITE);
                c.drawRect(r, paint);
                paint.setStyle(Paint.Style.STROKE); paint.setColor(colors.get(i));
                paint.setPathEffect(new DashPathEffect(
                        new float[]{textSize * 0.4f, textSize * 0.3f}, 0));
                c.drawRect(r, paint); paint.setPathEffect(null);
            } else if (styles.get(i) == 2) {
                // Pengecualian: gambar persis sama dengan pita strip map
                // dan swatch penjelasan (satu warna, satu alpha, satu arsir).
                drawExclusionSwatch(c, r, colors.get(i), textSize);
            } else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(styles.get(i) == 0 ? colors.get(i) : withAlpha(colors.get(i), 60));
                c.drawRect(r, paint);
                if (styles.get(i) == 1) drawHatch(c, r, colors.get(i), false, textSize);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(styles.get(i) == 1 ? colors.get(i) : darken(colors.get(i)));
                c.drawRect(r, paint);
            }
            float avail = colW - box * 1.6f - textSize * 0.7f;
            float size = textSize;
            text.setTextSize(size);
            while (size > textSize * 0.55f && text.measureText(names.get(i)) > avail) {
                size -= 1f;
                text.setTextSize(size);
            }
            c.save();
            c.clipRect(cx, cy, cx + colW, cy + rowH);
            c.drawText(names.get(i), cx + box * 1.6f + textSize * 0.5f,
                    cy + box * 0.82f, text);
            c.restore();
            text.setTextSize(textSize);
        }
        int rowsUsed = (names.size() + cols - 1) / cols;
        return rowH + rowsUsed * rowH;
    }
}
