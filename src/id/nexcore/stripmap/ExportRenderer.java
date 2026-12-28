package id.nexcore.stripmap;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.List;

/**
 * Menggambar ekspor visual ke Canvas: PDF A4 landscape profesional
 * (halaman strip map + halaman rekap berkartu seperti tampilan aplikasi,
 * bukan tulisan polos) dan PNG strip map + legenda + ringkasan rekap.
 * Tata letak/pagination dari ExportPlan (logika murni, teruji JVM).
 */
public final class ExportRenderer {
    private ExportRenderer() {}

    private static final int BG = 0xFFF4F6F4;
    private static final int INK = 0xFF263238;
    private static final int DARK_GREEN = 0xFF1B3A24;
    private static final int GREY = 0xFF546E5A;
    private static final int BORDER = 0xFFD9DEDA;

    private static Paint paint(int color, float size, boolean bold) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setTextSize(size);
        p.setFakeBoldText(bold);
        return p;
    }

    private static void drawFitted(Canvas c, String text, float x, float y,
                                   Paint p, float maxWidth) {
        float size = p.getTextSize();
        while (size > 8 && p.measureText(text) > maxWidth) {
            size -= 0.5f;
            p.setTextSize(size);
        }
        c.drawText(text, x, y, p);
    }

    private static void card(Canvas c, float x, float y, float w, float h, float radius) {
        Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadow.setStyle(Paint.Style.FILL);
        shadow.setColor(0x1A000000);
        c.drawRoundRect(new RectF(x + 2, y + 3, x + w + 2, y + h + 3), radius, radius, shadow);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Color.WHITE);
        c.drawRoundRect(new RectF(x, y, x + w, y + h), radius, radius, fill);
        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1f);
        stroke.setColor(BORDER);
        c.drawRoundRect(new RectF(x, y, x + w, y + h), radius, radius, stroke);
    }

    private static void footer(Canvas c, Model.Project p, String label, int pageNo) {
        Paint pnt = paint(GREY, 9f, false);
        String left = Model.exportTitle(p)
                + (label == null || label.isEmpty() ? "" : " • " + label)
                + (p.locationShort().isEmpty() ? "" : " • " + p.locationShort())
                + " • Monitoring Pekerjaan Irigasi Tersier";
        drawFitted(c, left, ExportPlan.MARGIN, ExportPlan.PAGE_H - 18, pnt,
                ExportPlan.CONTENT_W - 110);
        String right = "Halaman " + pageNo;
        c.drawText(right, ExportPlan.PAGE_W - ExportPlan.MARGIN - pnt.measureText(right),
                ExportPlan.PAGE_H - 18, pnt);
    }

    // ---------- PDF ----------
    public static int pdfPageCount(Model.Project p) {
        return ExportPlan.pdfPageCount(p);
    }

    public static int pdfPageCount(Workspace.Entry entry) {
        return ExportPlan.pdfPageCount(entry);
    }

    /** PDF multi-lokasi: gabungan di depan, lalu detail tiap lokasi. */
    public static void drawPdfPage(Canvas c, Workspace.Entry entry,
                                   boolean cumulative, int pageIndex) {
        entry.ensureLocations();
        if (entry.locations.size() <= 1) {
            drawPdfPage(c, entry.activeLocation().project, entry.label,
                    cumulative, pageIndex);
            return;
        }
        int combinedPages = ExportPlan.pdfCombinedPages(entry);
        if (pageIndex < combinedPages) {
            c.drawColor(BG);
            Model.Project first = entry.locations.get(0).project;
            drawFitted(c, pageIndex == 0
                            ? "Ringkasan Gabungan — " + Model.exportTitle(first)
                            : "Total Volume & Material Gabungan — " + Model.exportTitle(first),
                    ExportPlan.MARGIN, 52, paint(DARK_GREEN, 19f, true),
                    ExportPlan.CONTENT_W);
            drawFitted(c, entry.label + " • " + first.locationShort()
                            + " • total di depan, rincian lokasi sesudahnya",
                    ExportPlan.MARGIN, 70, paint(GREY, 10.5f, false),
                    ExportPlan.CONTENT_W);
            drawBlockPage(c, ExportPlan.paginate(ExportPlan.combinedBlocks(entry)),
                    pageIndex);
            footer(c, first, entry.label + " • SEMUA LOKASI", pageIndex + 1);
            return;
        }
        int remaining = pageIndex - combinedPages;
        for (Workspace.Location loc : entry.locations) {
            int pages = ExportPlan.pdfPageCount(loc.project);
            if (remaining < pages) {
                drawPdfPage(c, loc.project, entry.label + " • " + loc.label,
                        cumulative, remaining, pageIndex + 1);
                return;
            }
            remaining -= pages;
        }
    }

    /**
     * Gambar satu halaman PDF (0 = strip map, lalu halaman lanjutan
     * penjelasan pengecualian bila sangat banyak, berikutnya rekap,
     * detail volume terpasang, dan paling akhir Detail Strip Map
     * Per 5 m yang diperbesar per 50 m per halaman).
     */
    public static void drawPdfPage(Canvas c, Model.Project p, String label,
                                   boolean cumulative, int pageIndex) {
        drawPdfPage(c, p, label, cumulative, pageIndex, pageIndex + 1);
    }

    private static void drawPdfPage(Canvas c, Model.Project p, String label,
                                    boolean cumulative, int pageIndex,
                                    int footerPageNo) {
        c.drawColor(BG);
        int cont = ExportPlan.pdfExclusionContinuationPages(p);
        int recapPages = ExportPlan.paginate(ExportPlan.recapBlocks(p)).size();
        int volumePages = ExportPlan.pdfVolumePages(p);
        if (pageIndex == 0) drawMapPage(c, p, label, cumulative);
        else if (pageIndex <= cont) drawExclusionContinuationPage(c, p, label, pageIndex - 1);
        else if (pageIndex <= cont + recapPages)
            drawRecapPage(c, p, label, pageIndex - cont);
        else if (pageIndex <= cont + recapPages + volumePages)
            drawVolumePage(c, p, pageIndex - cont - recapPages - 1);
        else drawDetailPage(c, p, cumulative,
                pageIndex - cont - recapPages - volumePages - 1);
        footer(c, p, label, footerPageNo);
    }

    private static List<String[]> locationFields(Model.Project p) {
        List<String[]> f = new ArrayList<>();
        addField(f, "Nama Pekerjaan", p.name);
        addField(f, "Kabupaten", p.kabupaten);
        addField(f, "Kecamatan", p.kecamatan);
        addField(f, "Desa", p.desa);
        addField(f, "D.I.", p.di);
        addField(f, "PokTan", p.poktan);
        double cpcl = p.effectiveCpcl();
        if (cpcl > 0)
            f.add(new String[]{"CPCL", Logic.formatMeters(cpcl) + " (kiri "
                    + Logic.formatMeters(cpcl) + " + kanan " + Logic.formatMeters(cpcl)
                    + " = " + Logic.formatNumberId(p.totalMLari()) + " m lari)"});
        f.add(new String[]{"STA", Logic.formatSta(p.staStart) + " – "
                + Logic.formatSta(p.staEnd)});
        return f;
    }

    private static void addField(List<String[]> f, String k, String v) {
        if (v != null && !v.trim().isEmpty()) f.add(new String[]{k, v.trim()});
    }

    private static void drawMapPage(Canvas c, Model.Project p, String label,
                                    boolean cumulative) {
        float x = ExportPlan.MARGIN, w = ExportPlan.CONTENT_W;
        drawFitted(c, Model.exportTitle(p),
                x, 52, paint(DARK_GREEN, 21f, true), w);
        c.drawText((label == null || label.isEmpty() ? "" : label + " • ")
                        + "Strip map pekerjaan irigasi • Tampilan: "
                        + (cumulative ? "Keseluruhan (kumulatif, yang nyambung digabung)"
                                : "Per Tanggal Update"),
                x, 70, paint(GREY, 10.5f, false));

        // Kartu lokasi dua kolom.
        List<String[]> fields = locationFields(p);
        int rows = (fields.size() + 1) / 2;
        float locY = 82, locH = 24 + rows * 15f + 8;
        card(c, x, locY, w, locH, 10);
        c.drawText("LOKASI PEKERJAAN", x + 14, locY + 20, paint(DARK_GREEN, 12f, true));
        float colW = (w - 28) / 2f;
        for (int i = 0; i < fields.size(); i++) {
            float cx = x + 14 + (i % 2) * colW;
            float cy = locY + 38 + (i / 2) * 15f;
            String text = fields.get(i)[0] + " : " + fields.get(i)[1];
            Paint pnt = paint(INK, 10.5f, false);
            drawFitted(c, text, cx, cy, pnt, colW - 10);
        }

        // Kartu strip map + legenda, muat satu halaman tanpa terpotong.
        float mapCardY = locY + locH + 12;
        float mapCardH = ExportPlan.PAGE_H - ExportPlan.FOOTER_H - mapCardY - 6;
        card(c, x, mapCardY, w, mapCardH, 10);
        int legendEntries = p.types.size() + 3;
        float legendText = 10.5f;
        float legendH = legendText * 1.7f * (1 + (legendEntries + 1) / 2);
        float rulerH = 24f;
        int rowCount = Math.max(1, StripMapView.rows(p).size());
        float exclH = ExportPlan.pdfExclusionHeight(p);
        float availMap = mapCardH - 24 - legendH - exclH - 10;
        float rowH = Math.max(10f, Math.min(30f, (availMap - rulerH) / rowCount));
        float labelW = 150f;
        float plotW = w - 24 - labelW;
        StripMapView.drawMap(c, p, x + 12, mapCardY + 12, labelW, plotW,
                rulerH, rowH, 10.5f, null, cumulative,
                Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY);
        float mapH = StripMapView.mapHeight(p, rulerH, rowH);
        float legendY = mapCardY + 12 + mapH + 8;
        StripMapView.drawLegend(c, p, x + 14, legendY, w - 28, legendText);
        drawPdfExclusions(c, p, x + 14, legendY + legendH, w - 28);
    }

    /** Penjelasan pengecualian di bawah legenda halaman strip map PDF. */
    private static void drawPdfExclusions(Canvas c, Model.Project p,
                                          float x, float y, float width) {
        c.drawText("Penjelasan Pengecualian", x, y + 14,
                paint(DARK_GREEN, 11.5f, true));
        Paint rule = new Paint(Paint.ANTI_ALIAS_FLAG);
        rule.setColor(BORDER);
        rule.setStrokeWidth(1f);
        c.drawLine(x, y + 19, x + width, y + 19, rule);
        java.util.List<String> all = ExportPlan.exclusionLines(p);
        int shown = ExportPlan.pdfExclusionFirstPageLines(p);
        drawExclusionLines(c, p, all.subList(0, shown), x, y + 36, width,
                ExportPlan.pdfExclusionColumns(p));
        if (shown < all.size()) {
            int cols = ExportPlan.pdfExclusionColumns(p);
            int rows = (shown + cols - 1) / cols;
            c.drawText("Lanjutan penjelasan pengecualian di halaman berikutnya…",
                    x, y + 36 + rows * 14f + 2, paint(GREY, 9.5f, false));
        }
    }

    /** Halaman lanjutan penjelasan pengecualian (bila sangat banyak). */
    private static void drawExclusionContinuationPage(Canvas c, Model.Project p,
                                                      String label, int contIndex) {
        float x = ExportPlan.MARGIN, w = ExportPlan.CONTENT_W;
        drawFitted(c, "Penjelasan Pengecualian (lanjutan) — " + Model.exportTitle(p),
                x, 52, paint(DARK_GREEN, 19f, true), w);
        c.drawText("Bernomor urut STA, terpisah per lokasi pengecualian.",
                x, 70, paint(GREY, 10.5f, false));
        float cardY = 82;
        float cardH = ExportPlan.PAGE_H - ExportPlan.FOOTER_H - cardY - 6;
        card(c, x, cardY, w, cardH, 10);
        java.util.List<String> all = ExportPlan.exclusionLines(p);
        int from = ExportPlan.PDF_EXCL_FIRST_PAGE_LINES
                + contIndex * ExportPlan.PDF_EXCL_CONT_PAGE_LINES;
        int to = Math.min(all.size(), from + ExportPlan.PDF_EXCL_CONT_PAGE_LINES);
        if (from < to)
            drawExclusionLines(c, p, all.subList(from, to), x + 14, cardY + 26,
                    w - 28, 2);
    }

    /** Baris penjelasan bernomor, 1/2 kolom urut ke bawah lalu kolom kanan. */
    private static void drawExclusionLines(Canvas c, Model.Project p,
                                           java.util.List<String> lines,
                                           float x, float firstBaselineY,
                                           float width, int cols) {
        int rows = Math.max(1, (lines.size() + cols - 1) / cols);
        float colW = width / cols;
        for (int i = 0; i < lines.size(); i++) {
            float cx = x + (i / rows) * colW;
            float cy = firstBaselineY + (i % rows) * 14f;
            // Swatch arsir kecil: persis sama dengan pita + legenda.
            RectF sr = new RectF(cx, cy - 9, cx + 26, cy + 3);
            StripMapView.drawExclusionSwatch(c, sr, p.colorExclusion, 12f);
            drawFitted(c, lines.get(i), cx + 34, cy + 2,
                    paint(INK, 10f, false), colW - 40);
        }
    }

    /**
     * Halaman Detail Strip Map Per 5 m di paling akhir PDF (v2.8):
     * strip map yang sama seperti halaman utama, diperbesar maksimum
     * 50 m per halaman, penggaris STA tiap 5 m, label segmen lengkap
     * STA potongan halaman + panjang, dan pita pengecualian cukup lebar
     * untuk nama + STA + jarak di dalamnya.
     */
    private static void drawDetailPage(Canvas c, Model.Project p,
                                       boolean cumulative, int detailIndex) {
        java.util.List<double[]> ranges = ExportPlan.detailRanges(p);
        if (detailIndex < 0 || detailIndex >= ranges.size()) return;
        double start = ranges.get(detailIndex)[0];
        double end = ranges.get(detailIndex)[1];
        float x = ExportPlan.MARGIN, w = ExportPlan.CONTENT_W;
        drawFitted(c, "Detail Strip Map Per 5 m — " + Model.exportTitle(p),
                x, 52, paint(DARK_GREEN, 19f, true), w);
        drawFitted(c, (p.locationShort().isEmpty() ? "" : p.locationShort() + " • ")
                        + "CPCL " + Logic.formatMeters(p.effectiveCpcl())
                        + " • " + Logic.formatNumberId(p.totalMLari()) + " m lari"
                        + " • Detail STA " + Logic.formatSta(start)
                        + " – " + Logic.formatSta(end)
                        + " • Tampilan: " + (cumulative ? "Keseluruhan" : "Per Tanggal Update"),
                x, 70, paint(GREY, 9.5f, false), w);
        float cardY = 82;
        float cardH = ExportPlan.PAGE_H - ExportPlan.FOOTER_H - cardY - 6;
        card(c, x, cardY, w, cardH, 10);
        int legendEntries = p.types.size() + 3;
        float legendText = 10.5f;
        float legendH = legendText * 1.7f * (1 + (legendEntries + 1) / 2);
        float noteH = 18f;
        float rulerH = 24f;
        int rowCount = Math.max(1, StripMapView.rows(p).size());
        float availMap = cardH - 24 - legendH - noteH - 10;
        float rowH = Math.max(14f, Math.min(42f, (availMap - rulerH) / rowCount));
        float labelW = 150f;
        float plotW = w - 24 - labelW;
        StripMapView.drawMapRange(c, p, x + 12, cardY + 12, labelW, plotW,
                rulerH, rowH, 10.5f, null, cumulative,
                Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY,
                start, end, ExportPlan.DETAIL_TICK_STEP, true);
        float mapH = StripMapView.mapHeight(p, rulerH, rowH);
        float legendY = cardY + 12 + mapH + 8;
        StripMapView.drawLegend(c, p, x + 14, legendY, w - 28, legendText);
        drawFitted(c, "Penggaris STA tiap 5 m. Label segmen adalah potongan pada halaman ini; "
                        + "pengecualian tertulis nama, STA, dan jaraknya di dalam pita.",
                x + 14, legendY + legendH + 14, paint(GREY, 9.5f, false), w - 28);
    }

    private static void drawRecapPage(Canvas c, Model.Project p, String label,
                                      int pageIndex) {
        float x = ExportPlan.MARGIN, w = ExportPlan.CONTENT_W;
        drawFitted(c, "Rekap — " + Model.exportTitle(p),
                x, 52, paint(DARK_GREEN, 19f, true), w);
        drawFitted(c, (p.locationShort().isEmpty() ? "" : p.locationShort() + " • ")
                        + "CPCL " + Logic.formatMeters(p.effectiveCpcl())
                        + " • " + Logic.formatNumberId(p.totalMLari()) + " m lari"
                        + " • STA " + Logic.formatSta(p.staStart)
                        + " – " + Logic.formatSta(p.staEnd),
                x, 70, paint(GREY, 9.5f, false), w);
        List<List<ExportPlan.Placed>> pages =
                ExportPlan.paginate(ExportPlan.recapBlocks(p));
        drawBlockPage(c, pages, pageIndex - 1);
    }

    /** Halaman detail volume terpasang (titik banyak lanjut halaman). */
    private static void drawVolumePage(Canvas c, Model.Project p, int idx) {
        float x = ExportPlan.MARGIN, w = ExportPlan.CONTENT_W;
        drawFitted(c, "Volume Terpasang — " + Model.exportTitle(p),
                x, 52, paint(DARK_GREEN, 19f, true), w);
        Volume.Result r = Volume.compute(p);
        drawFitted(c, (p.locationShort().isEmpty() ? "" : p.locationShort() + " • ")
                        + r.pointCount + " titik ukur STA \u2022 pasangan "
                        + Volume.fmtVol(r.pasanganTotal) + " m³ \u2022 pasir "
                        + Volume.fmtVol(r.pasirTotal) + " m³ \u2022 semen "
                        + Volume.fmtKg(r.semenTotalKg) + " kg",
                x, 70, paint(GREY, 9.5f, false), w);
        List<List<ExportPlan.Placed>> pages = ExportPlan.paginate(
                ExportPlan.volumeBlocks(p, ExportPlan.CONTENT_W, 1f));
        drawBlockPage(c, pages, idx);
    }

    /** Gambar blok-blok satu halaman berkartu (rekap / volume). */
    private static void drawBlockPage(Canvas c,
                                      List<List<ExportPlan.Placed>> pages, int idx) {
        float x = ExportPlan.MARGIN, w = ExportPlan.CONTENT_W;
        if (idx < 0 || idx >= pages.size()) return;
        List<ExportPlan.Placed> placed = pages.get(idx);
        float top = ExportPlan.MARGIN + ExportPlan.HEADER_H;
        // Latar kartu per kelompok blok sekartu di halaman ini.
        int i = 0;
        while (i < placed.size()) {
            ExportPlan.Block b = placed.get(i).block;
            if (b.cardId < 0) { i++; continue; }
            int j = i;
            while (j + 1 < placed.size()
                    && placed.get(j + 1).block.cardId == b.cardId) j++;
            float y1 = top + placed.get(i).y;
            float y2 = top + placed.get(j).y + placed.get(j).block.height;
            card(c, x, y1, w, y2 - y1, 10);
            i = j + 1;
        }
        for (ExportPlan.Placed pl : placed)
            drawBlock(c, pl.block, x, top + pl.y, w, 1f);
    }

    /** Gambar satu blok rekap (skala 1 = PDF, >1 = PNG). */
    static void drawBlock(Canvas c, ExportPlan.Block b, float x, float y,
                          float width, float scale) {
        if (b.kind == ExportPlan.KIND_CARD_HEADER) {
            drawFitted(c, b.title, x + 14 * scale, y + 22 * scale,
                    paint(DARK_GREEN, 13.5f * scale, true), width - 28 * scale);
            if (!b.subtitle.isEmpty()) {
                List<String> lines = ExportPlan.wrap(b.subtitle,
                        width - 28 * scale, ExportPlan.TEXT_SIZE * scale);
                Paint pnt = paint(INK, ExportPlan.TEXT_SIZE * scale, false);
                for (int i = 0; i < lines.size(); i++)
                    c.drawText(lines.get(i), x + 14 * scale,
                            y + (38 + i * ExportPlan.LINE_H) * scale, pnt);
            }
        } else if (b.kind == ExportPlan.KIND_ENTRY) {
            // Swatch warna jenis.
            Paint sw = new Paint(Paint.ANTI_ALIAS_FLAG);
            sw.setStyle(Paint.Style.FILL);
            sw.setColor(b.color);
            RectF sr = new RectF(x + 14 * scale, y + 4 * scale,
                    x + 48 * scale, y + 20 * scale);
            c.drawRoundRect(sr, 4 * scale, 4 * scale, sw);
            sw.setStyle(Paint.Style.STROKE);
            sw.setStrokeWidth(Math.max(1f, scale));
            sw.setColor(StripMapView.darken(b.color));
            c.drawRoundRect(sr, 4 * scale, 4 * scale, sw);
            Paint pnt = paint(INK, ExportPlan.TEXT_SIZE * scale, false);
            for (int i = 0; i < b.lines.size(); i++)
                c.drawText(b.lines.get(i), x + 60 * scale,
                        y + (16 + i * ExportPlan.LINE_H) * scale, pnt);
            // Progress bar berwarna sesuai jenis.
            if (b.persen >= 0) {
                float barX = x + 14 * scale, barW = width - 28 * scale;
                float barY = y + b.height - 16 * scale, barH = 7 * scale;
                Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
                track.setStyle(Paint.Style.FILL);
                track.setColor(StripMapView.withAlpha(b.color, 46));
                c.drawRoundRect(new RectF(barX, barY, barX + barW, barY + barH),
                        barH / 2, barH / 2, track);
                float frac = (float) Math.max(0, Math.min(1, b.persen / 100.0));
                if (frac > 0) {
                    Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
                    fill.setStyle(Paint.Style.FILL);
                    fill.setColor(b.color);
                    c.drawRoundRect(new RectF(barX, barY,
                                    barX + Math.max(barH, barW * frac), barY + barH),
                            barH / 2, barH / 2, fill);
                }
            }
        } else if (b.kind == ExportPlan.KIND_SECTION) {
            drawFitted(c, b.title, x, y + 23 * scale,
                    paint(DARK_GREEN, 13f * scale, true), width);
            Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
            line.setColor(BORDER);
            line.setStrokeWidth(Math.max(1f, scale));
            c.drawLine(x, y + 30 * scale, x + width, y + 30 * scale, line);
        } else if (b.kind == ExportPlan.KIND_POINT) {
            drawFitted(c, b.title, x + 14 * scale, y + 12 * scale,
                    paint(INK, 11f * scale, true), width - 28 * scale);
            drawFitted(c, b.subtitle, x + 14 * scale, y + 24 * scale,
                    paint(GREY, 10f * scale, false), width - 28 * scale);
            Paint sep = new Paint(Paint.ANTI_ALIAS_FLAG);
            sep.setColor(BORDER);
            sep.setStrokeWidth(Math.max(1f, scale));
            c.drawLine(x + 14 * scale, y + b.height - 1 * scale,
                    x + width - 14 * scale, y + b.height - 1 * scale, sep);
        } else if (b.kind == ExportPlan.KIND_AVERAGE) {
            float bx = x + 14 * scale, bw = width - 28 * scale;
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setStyle(Paint.Style.FILL);
            bg.setColor(0xFFE8F0E9);
            c.drawRoundRect(new RectF(bx, y + 4 * scale, bx + bw,
                    y + b.height - 4 * scale), 8 * scale, 8 * scale, bg);
            drawFitted(c, b.title, bx + 12 * scale, y + 16 * scale,
                    paint(DARK_GREEN, 11f * scale, true), bw - 24 * scale);
            if (b.rows.size() >= 2) {
                int cols = b.rows.get(0).length;
                float colW = bw / cols;
                for (int i = 0; i < cols; i++) {
                    float cx = bx + colW * i + colW / 2f;
                    Paint lp = paint(GREY, 10f * scale, true);
                    c.drawText(b.rows.get(0)[i],
                            cx - lp.measureText(b.rows.get(0)[i]) / 2f,
                            y + 30 * scale, lp);
                    Paint vp = paint(INK, 11.5f * scale, true);
                    c.drawText(b.rows.get(1)[i],
                            cx - vp.measureText(b.rows.get(1)[i]) / 2f,
                            y + 43 * scale, vp);
                }
            }
        } else if (b.kind == ExportPlan.KIND_POINT_TABLE) {
            float bx = x + 14 * scale, bw = width - 28 * scale;
            float rowH = 15f * scale;
            int cols = b.rows.get(0).length;
            boolean hasAverage = "Rata-rata".equals(b.rows.get(0)[cols - 1]);
            float firstW = 72f * scale;
            float avgW = hasAverage ? 72f * scale : 0;
            float colW = (bw - firstW - avgW) / Math.max(1, cols - 1 - (hasAverage ? 1 : 0));
            for (int i = 0; i < b.rows.size(); i++) {
                String[] row = b.rows.get(i);
                float ry = y + 3 * scale + i * rowH;
                float cx = bx;
                for (int col = 0; col < cols; col++) {
                    float cw = col == 0 ? firstW
                            : (hasAverage && col == cols - 1 ? avgW : colW);
                    Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
                    bg.setStyle(Paint.Style.FILL);
                    bg.setColor(i == 0 ? (col == 0 || (hasAverage && col == cols - 1)
                                    ? DARK_GREEN : 0xFF2E7D32)
                            : (col == 0 || (hasAverage && col == cols - 1)
                                    ? 0xFFE8F0E9 : (i % 2 == 0 ? Color.WHITE : 0xFFF1F8F1)));
                    c.drawRect(new RectF(cx, ry, cx + cw, ry + rowH), bg);
                    Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
                    border.setStyle(Paint.Style.STROKE);
                    border.setStrokeWidth(Math.max(0.7f, 0.7f * scale));
                    border.setColor(0xFFB0BEC5);
                    c.drawRect(new RectF(cx, ry, cx + cw, ry + rowH), border);
                    Paint tp = paint(i == 0 ? Color.WHITE : INK,
                            9.5f * scale, i == 0 || col == 0
                                    || (hasAverage && col == cols - 1));
                    String value = row[col];
                    drawFitted(c, value,
                            cx + (cw - tp.measureText(value)) / 2f,
                            ry + 11f * scale, tp, cw - 6 * scale);
                    cx += cw;
                }
            }
            drawFitted(c, b.subtitle, bx, y + b.height - 4 * scale,
                    paint(GREY, 9f * scale, false), bw);
        } else if (b.kind == ExportPlan.KIND_SKETCH) {
            drawSketchBlock(c, b, x, y, width, scale);
        } else if (b.kind == ExportPlan.KIND_COMBINED_TABLE) {
            float bx = x + 14 * scale, bw = width - 28 * scale;
            int cols = b.rows.isEmpty() ? 1 : b.rows.get(0).length;
            float firstW = bw * 0.16f;
            float colW = (bw - firstW) / Math.max(1, cols - 1);
            float rowH = 17f * scale;
            for (int i = 0; i < b.rows.size(); i++) {
                String[] row = b.rows.get(i);
                float ry = y + 5 * scale + i * rowH;
                boolean total = i == b.rows.size() - 1 && row[0].startsWith("TOTAL");
                Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
                bg.setStyle(Paint.Style.FILL);
                bg.setColor(i == 0 ? DARK_GREEN : total ? 0xFFE8F5E9
                        : (i % 2 == 0 ? Color.WHITE : 0xFFF1F8F1));
                c.drawRect(new RectF(bx, ry, bx + bw, ry + rowH), bg);
                float cx = bx;
                for (int col = 0; col < cols && col < row.length; col++) {
                    float cw = col == 0 ? firstW : colW;
                    Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
                    border.setStyle(Paint.Style.STROKE);
                    border.setStrokeWidth(Math.max(0.7f, 0.7f * scale));
                    border.setColor(0xFFB0BEC5);
                    c.drawRect(new RectF(cx, ry, cx + cw, ry + rowH), border);
                    Paint tp = paint(i == 0 ? Color.WHITE : INK,
                            9.5f * scale, i == 0 || col == 0 || total);
                    String value = row[col];
                    float tx = col == 0 ? cx + 8 * scale
                            : cx + cw - 8 * scale - tp.measureText(value);
                    drawFitted(c, value, Math.max(cx + 4 * scale, tx),
                            ry + 12f * scale, tp, cw - 10 * scale);
                    cx += cw;
                }
            }
        } else if (b.kind == ExportPlan.KIND_TABLE) {
            float bx = x + 14 * scale, bw = width - 28 * scale;
            float labelW = bw * 0.46f;
            float numW = (bw - labelW) / 3f;
            float rowH = 16.5f * scale;
            for (int i = 0; i < b.rows.size(); i++) {
                String[] row = b.rows.get(i);
                float ry = y + 5 * scale + i * rowH;
                if (i == 0) {
                    Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
                    bg.setStyle(Paint.Style.FILL);
                    bg.setColor(DARK_GREEN);
                    c.drawRoundRect(new RectF(bx, ry, bx + bw, ry + rowH),
                            6 * scale, 6 * scale, bg);
                } else if (i % 2 == 0) {
                    Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
                    bg.setStyle(Paint.Style.FILL);
                    bg.setColor(0xFFF0F4F0);
                    c.drawRect(new RectF(bx, ry, bx + bw, ry + rowH), bg);
                }
                boolean totalRow = i > 0 && row[0].startsWith("Volume")
                        || i > 0 && row[0].startsWith("Luas");
                Paint lp = paint(i == 0 ? Color.WHITE : INK,
                        10.5f * scale, i == 0 || totalRow);
                drawFitted(c, row[0], bx + 10 * scale, ry + 12f * scale,
                        lp, labelW - 14 * scale);
                for (int col = 1; col < 4 && col < row.length; col++) {
                    Paint np = paint(i == 0 ? Color.WHITE : INK,
                            10.5f * scale, i == 0 || col == 3);
                    float right = bx + labelW + numW * col - 10 * scale;
                    drawFitted(c, row[col],
                            right - np.measureText(row[col]),
                            ry + 12f * scale, np, numW - 12 * scale);
                }
            }
        } else if (b.kind == ExportPlan.KIND_CONCLUSION) {
            float bx = x + 14 * scale, bw = width - 28 * scale;
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setStyle(Paint.Style.FILL);
            bg.setColor(0xFF1B3A24);
            c.drawRoundRect(new RectF(bx, y + 4 * scale, bx + bw,
                    y + b.height - 4 * scale), 10 * scale, 10 * scale, bg);
            c.drawText(b.title, bx + 14 * scale, y + 20 * scale,
                    paint(0xFFFFD54F, 13f * scale, true));
            float rowH = 18f * scale;
            for (int i = 0; i < b.rows.size(); i++) {
                String[] row = b.rows.get(i);
                float ry = y + 26 * scale + i * rowH;
                Paint lp = paint(Color.WHITE, 11f * scale, false);
                drawFitted(c, row[0], bx + 14 * scale, ry + 12.5f * scale,
                        lp, bw * 0.30f);
                Paint vp = paint(Color.WHITE, 12f * scale, true);
                float right = bx + bw - 14 * scale;
                drawFitted(c, row[1], right - vp.measureText(row[1]),
                        ry + 12.5f * scale, vp, bw * 0.34f);
                if (row.length > 2) {
                    Paint dp = paint(0xFFC8D8CC, 9.5f * scale, false);
                    float dx = bx + bw * 0.33f;
                    drawFitted(c, row[2], dx, ry + 12.5f * scale, dp,
                            bx + bw * 0.63f - dx);
                }
                if (i + 1 < b.rows.size()) {
                    Paint sep = new Paint(Paint.ANTI_ALIAS_FLAG);
                    sep.setColor(0x33FFFFFF);
                    sep.setStrokeWidth(Math.max(1f, scale));
                    c.drawLine(bx + 14 * scale, ry + rowH - 2 * scale,
                            bx + bw - 14 * scale, ry + rowH - 2 * scale, sep);
                }
            }
        } else if (b.kind == ExportPlan.KIND_SUBHEAD) {
            drawFitted(c, b.title, x + 14 * scale, y + 13.5f * scale,
                    paint(DARK_GREEN, 11f * scale, true), width - 28 * scale);
        } else if (b.kind == ExportPlan.KIND_TEXT) {
            float textSize = (b.compactText ? 9f : ExportPlan.TEXT_SIZE) * scale;
            float lineH = (b.compactText ? 11f : ExportPlan.LINE_H) * scale;
            Paint pnt = paint(b.warn ? 0xFFB71C1C : INK, textSize, b.warn);
            for (int i = 0; i < b.lines.size(); i++)
                c.drawText(b.lines.get(i), x + 14 * scale,
                        y + (b.compactText ? 10f : 15f) * scale + i * lineH, pnt);
        } else { // KIND_LINE
            RectF sr = new RectF(x + 2 * scale, y + 3 * scale,
                    x + 36 * scale, y + 19 * scale);
            if (b.hatch) {
                // Pengecualian: persis sama dengan pita + legenda.
                StripMapView.drawExclusionSwatch(c, sr, b.color, 16f * scale);
            } else {
                Paint sw = new Paint(Paint.ANTI_ALIAS_FLAG);
                sw.setStyle(Paint.Style.FILL);
                sw.setColor(b.color);
                c.drawRoundRect(sr, 4 * scale, 4 * scale, sw);
                sw.setStyle(Paint.Style.STROKE);
                sw.setStrokeWidth(Math.max(1f, scale));
                sw.setColor(StripMapView.darken(b.color));
                c.drawRoundRect(sr, 4 * scale, 4 * scale, sw);
            }
            Paint pnt = paint(b.warn ? 0xFFB71C1C : INK,
                    ExportPlan.TEXT_SIZE * scale, b.warn);
            for (int i = 0; i < b.lines.size(); i++)
                c.drawText(b.lines.get(i), x + 46 * scale,
                        y + (15 + i * ExportPlan.LINE_H) * scale, pnt);
        }
    }


    private static void sketchLabel(Canvas c, float cx, float cy,
                                    String value, float scale) {
        Paint tp = paint(0xFF000000, 9.5f * scale, true);
        float w = tp.measureText(value) + 14f * scale;
        float h = 16f * scale;
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setStyle(Paint.Style.FILL);
        bg.setColor(Color.WHITE);
        RectF box = new RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        c.drawRoundRect(box, 3f * scale, 3f * scale, bg);
        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(Math.max(0.8f, scale));
        border.setColor(0xFF000000);
        c.drawRoundRect(box, 3f * scale, 3f * scale, border);
        c.drawText(value, cx - tp.measureText(value) / 2f,
                cy + 3.5f * scale, tp);
    }

    private static void sketchArrowH(Canvas c, float x1, float x2,
                                     float y, float scale) {
        Paint p = paint(0xFF000000, 9f * scale, false);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(0.8f, scale));
        c.drawLine(x1, y, x2, y, p);
        float a = 6f * scale, h = 2.6f * scale;
        c.drawLine(x1, y, x1 + a, y - h, p);
        c.drawLine(x1, y, x1 + a, y + h, p);
        c.drawLine(x2, y, x2 - a, y - h, p);
        c.drawLine(x2, y, x2 - a, y + h, p);
    }

    private static void sketchArrowV(Canvas c, float x, float y1,
                                     float y2, float scale) {
        Paint p = paint(0xFF000000, 9f * scale, false);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(0.8f, scale));
        c.drawLine(x, y1, x, y2, p);
        float a = 6f * scale, h = 2.6f * scale;
        c.drawLine(x, y1, x - h, y1 + a, p);
        c.drawLine(x, y1, x + h, y1 + a, p);
        c.drawLine(x, y2, x - h, y2 - a, p);
        c.drawLine(x, y2, x + h, y2 - a, p);
    }

    private static String sketchValue(ExportPlan.Block b, String name) {
        for (String[] row : b.rows) if (row[0].equals(name)) return row[1];
        return "-";
    }

    /**
     * Sket tipikal ekspor v3.4: dinding bertitik memanjang ke atas,
     * panah + label rata-rata, garis plesteran/acian menyambung dan
     * warnanya mengikuti warna jenis aktif di strip map.
     */
    private static void drawSketchBlock(Canvas c, ExportPlan.Block b,
                                        float x, float y, float width,
                                        float scale) {
        float bx = x + 14f * scale, bw = width - 28f * scale;
        float panelY = y + 3f * scale, panelH = b.height - 6f * scale;
        float leftW = bw * 0.62f;
        Paint panel = new Paint(Paint.ANTI_ALIAS_FLAG);
        panel.setStyle(Paint.Style.FILL);
        panel.setColor(Color.WHITE);
        c.drawRoundRect(new RectF(bx, panelY, bx + leftW, panelY + panelH),
                8f * scale, 8f * scale, panel);
        Paint panelBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
        panelBorder.setStyle(Paint.Style.STROKE);
        panelBorder.setStrokeWidth(Math.max(0.8f, scale));
        panelBorder.setColor(0xFFB0BEC5);
        c.drawRoundRect(new RectF(bx, panelY, bx + leftW, panelY + panelH),
                8f * scale, 8f * scale, panelBorder);

        // Geometri tinggi/sempit seperti referensi, bukan persegi.
        float cx = bx + leftW / 2f;
        float lx = cx - 105f * scale, ltx = cx - 50f * scale;
        float lix = cx - 35f * scale, rix = cx + 35f * scale;
        float rtx = cx + 50f * scale, rx = cx + 105f * scale;
        float yt = panelY + 42f * scale;
        float yf = panelY + 158f * scale;
        float yb = panelY + 184f * scale;

        // Titik pasangan batu di dalam kedua dinding.
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        dot.setStyle(Paint.Style.FILL);
        dot.setColor(0xFF000000);
        float step = 11f * scale, dotR = 1.25f * scale;
        for (float yy = yt + 8f * scale; yy < yb - 4f * scale; yy += step) {
            float frac = yy <= yf ? (yy - yt) / Math.max(1f, yf - yt) : 1f;
            float leftInner = ltx + (lix - ltx) * frac;
            float rightInner = rtx + (rix - rtx) * frac;
            for (float xx = lx + 8f * scale; xx < rx - 4f * scale; xx += step) {
                if ((xx > lx + 3f * scale && xx < leftInner - 3f * scale)
                        || (xx > rightInner + 3f * scale && xx < rx - 3f * scale))
                    c.drawRect(new RectF(xx - dotR, yy - dotR,
                            xx + dotR, yy + dotR), dot);
            }
        }
        // Garis luar dinding + dasar saluran.
        Paint wall = paint(0xFF000000, 9f * scale, false);
        wall.setStyle(Paint.Style.STROKE);
        wall.setStrokeWidth(Math.max(1.2f, 1.6f * scale));
        float[][] leftWall = {{lx, yt}, {ltx, yt}, {lix, yf}, {lix, yb}, {lx, yb}, {lx, yt}};
        float[][] rightWall = {{rtx, yt}, {rx, yt}, {rx, yb}, {rix, yb}, {rix, yf}, {rtx, yt}};
        for (int i = 0; i + 1 < leftWall.length; i++)
            c.drawLine(leftWall[i][0], leftWall[i][1],
                    leftWall[i + 1][0], leftWall[i + 1][1], wall);
        for (int i = 0; i + 1 < rightWall.length; i++)
            c.drawLine(rightWall[i][0], rightWall[i][1],
                    rightWall[i + 1][0], rightWall[i + 1][1], wall);
        c.drawLine(lix, yf, rix, yf, wall);
        for (float xx = lix + 8f * scale; xx < rix - 6f * scale; xx += 14f * scale) {
            c.drawLine(xx, yf, xx + 4f * scale, yf + 6f * scale, wall);
            c.drawLine(xx + 4f * scale, yf + 6f * scale, xx + 8f * scale, yf, wall);
        }
        // Garis permukaan menyambung: atas -> dinding dalam H -> dasar.
        int[] colors = {b.plesterColor, b.acianColor};
        float[] offsets = {4f * scale, 9f * scale};
        for (int i = 0; i < 2; i++) {
            Paint line = paint(colors[i], 9f * scale, false);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(Math.max(2f, 3.6f * scale));
            float o = offsets[i];
            c.drawLine(lx, yt - o, ltx + o, yt - o, line);
            c.drawLine(ltx + o, yt - o, lix + o, yf, line);
            c.drawLine(rx, yt - o, rtx - o, yt - o, line);
            c.drawLine(rtx - o, yt - o, rix - o, yf, line);
        }
        // Panah dimensi atas/bawah/kanan.
        Paint guide = paint(0xFF000000, 9f * scale, false);
        guide.setStyle(Paint.Style.STROKE);
        guide.setStrokeWidth(Math.max(0.7f, 0.8f * scale));
        float[] topXs = {lx, ltx, rtx, rx};
        for (float gx : topXs)
            c.drawLine(gx, yt - 30f * scale, gx, yt - 13f * scale, guide);
        sketchArrowH(c, lx, ltx, yt - 20f * scale, scale);
        sketchArrowH(c, ltx, rtx, yt - 20f * scale, scale);
        sketchArrowH(c, rtx, rx, yt - 20f * scale, scale);
        float[] bottomXs = {lx, lix, rix, rx};
        for (float gx : bottomXs)
            c.drawLine(gx, yb + 3f * scale, gx, yb + 20f * scale, guide);
        sketchArrowH(c, lx, lix, yb + 13f * scale, scale);
        sketchArrowH(c, lix, rix, yb + 13f * scale, scale);
        sketchArrowH(c, rix, rx, yb + 13f * scale, scale);
        float dimX = rx + 42f * scale;
        c.drawLine(rx + 8f * scale, yt, dimX + 8f * scale, yt, guide);
        c.drawLine(rx + 8f * scale, yf, dimX + 8f * scale, yf, guide);
        c.drawLine(rx + 8f * scale, yb, dimX + 8f * scale, yb, guide);
        sketchArrowV(c, dimX, yt, yf, scale);
        sketchArrowV(c, dimX, yf, yb, scale);
        // Label rata-rata otomatis.
        sketchLabel(c, (lx + ltx) / 2f, yt - 38f * scale,
                "a1: " + sketchValue(b, "a1"), scale);
        sketchLabel(c, (ltx + rtx) / 2f, yt - 38f * scale,
                "B1: " + sketchValue(b, "B1"), scale);
        sketchLabel(c, (rtx + rx) / 2f, yt - 38f * scale,
                "a2: " + sketchValue(b, "a2"), scale);
        sketchLabel(c, (lx + lix) / 2f, yb + 31f * scale,
                "b1: " + sketchValue(b, "b1"), scale);
        sketchLabel(c, (lix + rix) / 2f, yb + 31f * scale,
                "B2: " + sketchValue(b, "B2"), scale);
        sketchLabel(c, (rix + rx) / 2f, yb + 31f * scale,
                "b2: " + sketchValue(b, "b2"), scale);
        sketchLabel(c, rx + 27f * scale, (yt + yf) / 2f,
                "H: " + sketchValue(b, "H"), scale);
        sketchLabel(c, rx + 27f * scale, (yf + yb) / 2f,
                "t: " + sketchValue(b, "t"), scale);
        String caption = "SKET TIPIKAL POTONGAN MELINTANG PASANGAN BATU (METER)";
        Paint cap = paint(0xFF000000, 8.5f * scale, true);
        drawFitted(c, caption, cx - cap.measureText(caption) / 2f,
                panelY + panelH - 24f * scale, cap, leftW - 20f * scale);
        // Legenda warna mengikuti strip map.
        float legendY = panelY + panelH - 10f * scale;
        String[] legendNames = {"Plesteran: atas + dalam H", "Acian: atas + dalam H"};
        float[] legendXs = {bx + 28f * scale, bx + leftW / 2f + 8f * scale};
        for (int i = 0; i < 2; i++) {
            Paint line = paint(colors[i], 9f * scale, false);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(Math.max(2.4f, 4f * scale));
            c.drawLine(legendXs[i], legendY, legendXs[i] + 34f * scale, legendY, line);
            drawFitted(c, legendNames[i], legendXs[i] + 40f * scale,
                    legendY + 3.5f * scale,
                    paint(0xFF000000, 8.5f * scale, true),
                    leftW / 2f - 52f * scale);
        }

        // Kolom rata-rata dimensi di samping sket.
        float rx0 = bx + leftW + 12f * scale;
        float rw = bw - leftW - 12f * scale;
        c.drawRoundRect(new RectF(rx0, panelY, rx0 + rw, panelY + panelH),
                8f * scale, 8f * scale, panel);
        c.drawRoundRect(new RectF(rx0, panelY, rx0 + rw, panelY + panelH),
                8f * scale, 8f * scale, panelBorder);
        drawFitted(c, "RATA-RATA DIMENSI", rx0 + 14f * scale,
                panelY + 22f * scale, paint(0xFF000000, 12f * scale, true),
                rw - 28f * scale);
        drawFitted(c, "PENAMPANG (m):", rx0 + 14f * scale,
                panelY + 39f * scale, paint(0xFF000000, 12f * scale, true),
                rw - 28f * scale);
        String[][] labels = {
                {"a1", "L Atas Kiri (a1)"}, {"a2", "L Atas Kanan (a2)"},
                {"B1", "L Bukaan Atas (B1)"}, {"b1", "L Bawah Kiri (b1)"},
                {"b2", "L Bawah Kanan (b2)"}, {"B2", "L Dasar Saluran (B2)"},
                {"H", "Tinggi Saluran (H)"}, {"t", "Tinggi Pondasi (t)"}};
        float ly = panelY + 62f * scale;
        for (String[] item : labels) {
            drawFitted(c, "• " + item[1], rx0 + 14f * scale, ly,
                    paint(INK, 10f * scale, false), rw - 92f * scale);
            String value = sketchValue(b, item[0]) + " m";
            Paint vp = paint(0xFF000000, 10.5f * scale, true);
            c.drawText(value, rx0 + rw - 14f * scale - vp.measureText(value), ly, vp);
            ly += 17f * scale;
        }
        Paint sep = new Paint(Paint.ANTI_ALIAS_FLAG);
        sep.setColor(BORDER);
        sep.setStrokeWidth(Math.max(0.8f, scale));
        c.drawLine(rx0 + 14f * scale, ly + 2f * scale,
                rx0 + rw - 14f * scale, ly + 2f * scale, sep);
        drawFitted(c, "Warna garis sket mengikuti", rx0 + 14f * scale,
                ly + 20f * scale, paint(DARK_GREEN, 10f * scale, true),
                rw - 28f * scale);
        drawFitted(c, "warna Plesteran/Acian di strip map.", rx0 + 14f * scale,
                ly + 35f * scale, paint(DARK_GREEN, 10f * scale, true),
                rw - 28f * scale);
    }

    // ---------- PNG ----------
    public static int[] pngSize(Model.Project p) {
        return ExportPlan.pngSize(p);
    }

    public static int[] pngSize(Model.Project p, int mode) {
        return ExportPlan.pngSize(p, mode);
    }

    public static int[] combinedPngSize(Workspace.Entry entry) {
        return ExportPlan.combinedPngSize(entry);
    }

    /** PNG SEMUA: total gabungan + material per lokasi di depan. */
    public static void drawCombinedPng(Canvas c, Workspace.Entry entry) {
        entry.ensureLocations();
        Model.Project first = entry.locations.get(0).project;
        c.drawColor(BG);
        float scale = 1800f / ExportPlan.PAGE_W;
        c.save();
        c.scale(scale, scale);
        drawFitted(c, "Ringkasan Gabungan — " + Model.exportTitle(first),
                ExportPlan.MARGIN, 52, paint(DARK_GREEN, 21f, true),
                ExportPlan.CONTENT_W);
        drawFitted(c, entry.label + " • " + first.locationShort()
                        + " • SEMUA LOKASI",
                ExportPlan.MARGIN, 74, paint(GREY, 11f, false),
                ExportPlan.CONTENT_W);
        float y = 92;
        List<ExportPlan.Block> blocks = ExportPlan.combinedBlocks(entry);
        int i = 0;
        while (i < blocks.size()) {
            int cardId = blocks.get(i).cardId;
            int j = i;
            float h = 0;
            while (j < blocks.size() && blocks.get(j).cardId == cardId) {
                h += blocks.get(j).height;
                j++;
            }
            card(c, ExportPlan.MARGIN, y, ExportPlan.CONTENT_W, h + 8, 10);
            float by = y + 4;
            for (int k = i; k < j; k++) {
                drawBlock(c, blocks.get(k), ExportPlan.MARGIN, by,
                        ExportPlan.CONTENT_W, 1f);
                by += blocks.get(k).height;
            }
            y += h + 20;
            i = j;
        }
        c.restore();
    }

    /** PNG Monitoring: kepala lokasi + strip map + legenda + ringkasan rekap. */
    public static void drawPng(Canvas c, Model.Project p, String label,
                               boolean cumulative) {
        drawPng(c, p, label, cumulative, ExportPlan.PNG_MONITORING);
    }

    /**
     * PNG per pilihan (v2.3): Monitoring, Volume (detail volume saja),
     * Lengkap (monitoring + detail volume di bawahnya).
     * Judul selalu nama pekerjaan saja.
     */
    public static void drawPng(Canvas c, Model.Project p, String label,
                               boolean cumulative, int mode) {
        int width = 1800;
        c.drawColor(Color.WHITE);
        float titleH = drawPngHeader(c, p, width, mode == ExportPlan.PNG_VOLUME
                ? "Volume Terpasang — titik ukur STA, rata-rata, volume, material"
                : "Tampilan: " + (cumulative
                        ? "Keseluruhan (kumulatif, yang nyambung digabung)"
                        : "Per Tanggal Update"));
        if (mode == ExportPlan.PNG_VOLUME) {
            drawVolumeCard(c, p, 36, titleH + 14, width - 72);
            return;
        }
        float bottom = drawMonitoringBody(c, p, cumulative, width, titleH);
        if (mode == ExportPlan.PNG_LENGKAP)
            drawVolumeCard(c, p, 36, bottom + 28, width - 72);
    }

    /** Kepala PNG: judul nama pekerjaan + lokasi. Kembalikan tinggi kepala. */
    private static float drawPngHeader(Canvas c, Model.Project p, int width,
                                       String subtitle) {
        String[] locLines = Model.locationHeader(p).trim().split("\n");
        float titleH = 108 + locLines.length * 34 + 34;
        drawFitted(c, Model.exportTitle(p),
                36, 56, paint(DARK_GREEN, 38f, true), width - 72);
        Paint sub = paint(0xFF37474F, 26f, false);
        float ly = 100;
        for (String line : locLines) { c.drawText(line, 36, ly, sub); ly += 34; }
        drawFitted(c, subtitle, 36, ly + 4, paint(GREY, 24f, false), width - 72);
        return titleH;
    }

    /** Kartu detail volume di PNG. Kembalikan y bawah kartu. */
    private static float drawVolumeCard(Canvas c, Model.Project p,
                                        float cardX, float cardY, float cardW) {
        float scale = 2.2f;
        List<ExportPlan.Block> blocks = ExportPlan.volumeBlocks(p, cardW, scale);
        float cardH = 16;
        for (ExportPlan.Block b : blocks) cardH += b.height;
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setStyle(Paint.Style.FILL);
        bg.setColor(BG);
        c.drawRoundRect(new RectF(cardX, cardY, cardX + cardW, cardY + cardH),
                22, 22, bg);
        card(c, cardX, cardY, cardW, cardH, 22);
        float y = cardY + 8;
        for (ExportPlan.Block b : blocks) {
            drawBlock(c, b, cardX, y, cardW, scale);
            y += b.height;
        }
        return cardY + cardH;
    }

    /** Badan PNG monitoring. Kembalikan y bawah kartu rekap. */
    private static float drawMonitoringBody(Canvas c, Model.Project p,
                                            boolean cumulative, int width,
                                            float titleH) {
        float labelW = 300, plotW = width - 72 - labelW, rulerH = 56, rowH = 50;
        float mapTop = titleH + 14;
        StripMapView.drawMap(c, p, 36, mapTop, labelW, plotW, rulerH, rowH, 24f,
                null, cumulative, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY);
        float mapH = StripMapView.mapHeight(p, rulerH, rowH);
        float legendH = StripMapView.drawLegend(c, p, 36, mapTop + mapH + 24,
                width - 72, 24f);
        // Penjelasan pengecualian di bawah legenda, sebelum kartu rekap.
        float scale = 2.2f;
        float exclY = mapTop + mapH + 24 + legendH + 10;
        float ey = exclY;
        for (ExportPlan.Block b : ExportPlan.exclusionBlocks(p, width - 72, scale)) {
            drawBlock(c, b, 36, ey, width - 72, scale);
            ey += b.height;
        }
        // Ringkasan rekap visual (kartu Total m Lari) di bawah pengecualian.
        float cardX = 36, cardW = width - 72;
        float cardY = ey + 16;
        List<ExportPlan.Block> blocks = ExportPlan.totalCardBlocks(p, cardW, scale);
        float cardH = 0;
        for (ExportPlan.Block b : blocks) cardH += b.height;
        cardH += 16;
        // Latar halaman PNG putih; kartu diberi latar hijau sangat pucat
        // agar terbaca sebagai kartu rekap.
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setStyle(Paint.Style.FILL);
        bg.setColor(BG);
        c.drawRoundRect(new RectF(cardX, cardY, cardX + cardW, cardY + cardH),
                22, 22, bg);
        card(c, cardX, cardY, cardW, cardH, 22);
        float y = cardY + 8;
        for (ExportPlan.Block b : blocks) {
            drawBlock(c, b, cardX, y, cardW, scale);
            y += b.height;
        }
        return cardY + cardH;
    }
}
