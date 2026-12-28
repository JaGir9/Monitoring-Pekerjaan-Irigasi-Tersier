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
        String left = Model.exportTitle(p) + (p.locationShort().isEmpty() ? "" : " • " + p.locationShort())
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

    /**
     * Gambar satu halaman PDF (0 = strip map, lalu halaman lanjutan
     * penjelasan pengecualian bila sangat banyak, berikutnya rekap,
     * detail volume terpasang, dan paling akhir Detail Strip Map
     * Per 5 m yang diperbesar per 50 m per halaman).
     */
    public static void drawPdfPage(Canvas c, Model.Project p, String label,
                                   boolean cumulative, int pageIndex) {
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
        footer(c, p, label, pageIndex + 1);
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
        c.drawText("Strip map pekerjaan irigasi • Tampilan: "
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

    // ---------- PNG ----------
    public static int[] pngSize(Model.Project p) {
        return ExportPlan.pngSize(p);
    }

    public static int[] pngSize(Model.Project p, int mode) {
        return ExportPlan.pngSize(p, mode);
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
