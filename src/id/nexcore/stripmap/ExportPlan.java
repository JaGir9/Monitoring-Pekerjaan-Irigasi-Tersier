package id.nexcore.stripmap;

import java.util.ArrayList;
import java.util.List;

/**
 * Rencana tata letak ekspor visual (PDF/PNG), logika murni tanpa Android:
 * blok kartu rekap seperti tampilan aplikasi (Total m Lari, Sisi Kiri,
 * Sisi Kanan, swatch warna, progress bar), daftar sisa/pengecualian dan
 * segmen, lalu pagination agar tidak meluber keluar halaman.
 * ExportRenderer menggambar blok-blok ini ke Canvas.
 */
public final class ExportPlan {
    private ExportPlan() {}

    // A4 landscape dalam point (842 x 595), margin 36.
    public static final float PAGE_W = 842f;
    public static final float PAGE_H = 595f;
    public static final float MARGIN = 36f;
    public static final float CONTENT_W = PAGE_W - 2 * MARGIN; // 770
    public static final float HEADER_H = 46f;   // judul halaman rekap
    public static final float FOOTER_H = 30f;
    public static final float TEXT_SIZE = 10.5f;
    public static final float LINE_H = 14f;

    public static final int KIND_CARD_HEADER = 1;
    public static final int KIND_ENTRY = 2;
    public static final int KIND_SECTION = 3;
    public static final int KIND_LINE = 4;
    /** Baris teks polos terbungkus (detail volume), tanpa swatch. */
    public static final int KIND_TEXT = 5;
    /** Satu titik ukur ringkas: judul tebal + dimensi kecil (v2.5). */
    public static final int KIND_POINT = 6;
    /** Kotak rata-rata dimensi: label di atas, nilai di bawah (v2.5). */
    public static final int KIND_AVERAGE = 7;
    /** Tabel hasil Kiri | Kanan | Total, angka sejajar kanan (v2.5). */
    public static final int KIND_TABLE = 8;
    /** Kotak kesimpulan HASIL AKHIR menonjol di paling akhir (v2.5). */
    public static final int KIND_CONCLUSION = 9;
    /** Judul kecil di dalam kartu, mis. "Rumus & Koefisien" (v2.5). */
    public static final int KIND_SUBHEAD = 10;
    /** Tabel titik STA: kolom STA, baris dimensi, rata-rata (v3.4). */
    public static final int KIND_POINT_TABLE = 11;
    /** Sket tipikal memanjang ke atas + rata-rata dimensi (v3.4). */
    public static final int KIND_SKETCH = 12;
    /** Tabel gabungan per lokasi, kolom banyak (v3.5). */
    public static final int KIND_COMBINED_TABLE = 13;
    /** Maksimal kolom titik per tabel ekspor agar angka tetap terbaca. */
    public static final int POINTS_PER_TABLE = 10;

    // Pilihan gambar PNG ekspor (v2.3).
    public static final int PNG_MONITORING = 0;
    public static final int PNG_VOLUME = 1;
    public static final int PNG_LENGKAP = 2;

    public static final class Block {
        public int kind;
        public int cardId = -1;
        public String title = "";
        public String subtitle = "";
        public List<String> lines = new ArrayList<>();
        /** Baris tabel/kesimpulan/rata-rata (v2.5). */
        public List<String[]> rows = new ArrayList<>();
        public int color = 0xFF607D8B;
        /** Warna garis sket mengikuti jenis Plesteran/Acian aktif (v3.4). */
        public int plesterColor = Model.COLOR_PLESTERAN;
        public int acianColor = Model.COLOR_ACIAN;
        public double persen = -1; // <0 = tanpa progress bar
        public boolean warn = false;
        public boolean hatch = false; // swatch arsir pengecualian
        public boolean pageBreakBefore = false; // detail rumus mulai halaman PDF baru
        public boolean compactText = false; // detail rumus rapat satu halaman
        public float height = 0;
    }

    public static final class Placed {
        public Block block;
        public float y; // relatif terhadap atas area isi halaman
        public Placed(Block b, float y) { block = b; this.y = y; }
    }

    /** Bungkus teks ke lebar tertentu memakai estimasi lebar konservatif. */
    public static List<String> wrap(String text, float maxWidth, float textSize) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) { out.add(""); return out; }
        for (String para : text.split("\n")) {
            StringBuilder line = new StringBuilder();
            for (String word : para.split(" ")) {
                String candidate = line.length() == 0 ? word : line + " " + word;
                if (line.length() > 0
                        && Logic.estTextWidth(candidate, textSize) > maxWidth) {
                    out.add(line.toString());
                    line = new StringBuilder(word);
                } else {
                    line = new StringBuilder(candidate);
                }
            }
            out.add(line.toString());
        }
        return out;
    }

    private static Block cardHeader(int cardId, String title, String subtitle,
                                    float width, float scale) {
        Block b = new Block();
        b.kind = KIND_CARD_HEADER;
        b.cardId = cardId;
        b.title = title;
        b.subtitle = subtitle == null ? "" : subtitle;
        float h = 30f * scale;
        if (!b.subtitle.isEmpty())
            h += wrap(b.subtitle, width - 28f * scale, TEXT_SIZE * scale).size()
                    * LINE_H * scale + 4f * scale;
        b.height = h;
        return b;
    }

    private static Block entry(int cardId, Model.WorkType type, String text,
                               double persen, float width, float scale) {
        Block b = new Block();
        b.kind = KIND_ENTRY;
        b.cardId = cardId;
        b.color = type.color;
        b.persen = persen;
        // Teks di kanan swatch (46) di dalam padding kartu (28).
        b.lines = wrap(text, width - 74f * scale, TEXT_SIZE * scale);
        b.height = b.lines.size() * LINE_H * scale + 27f * scale; // + progress bar
        return b;
    }

    /** Blok kartu Total m Lari saja (dipakai ringkasan PNG). */
    public static List<Block> totalCardBlocks(Model.Project p, float width, float scale) {
        List<Block> out = new ArrayList<>();
        double cpcl = p.effectiveCpcl();
        out.add(cardHeader(0, "Total m Lari (Kiri + Kanan)",
                "CPCL " + Logic.formatMeters(cpcl)
                        + " • target kiri " + Logic.formatMeters(cpcl)
                        + " • target kanan " + Logic.formatMeters(cpcl)
                        + " • Total target kotor "
                        + Logic.formatNumberId(p.totalMLari()) + " m lari",
                width, scale));
        for (Model.WorkType type : p.types) {
            Logic.RecapTotal t = recapTotal(p, type);
            StringBuilder txt = new StringBuilder();
            txt.append(type.name)
                    .append(": selesai ").append(Logic.formatNumberId(t.selesaiTotal))
                    .append(" m lari (kiri ").append(Logic.formatMeters(t.selesaiKiri))
                    .append(" + kanan ").append(Logic.formatMeters(t.selesaiKanan)).append(")")
                    .append(" • sisa ").append(Logic.formatNumberId(t.sisaTotal))
                    .append(" m lari • ").append(Logic.formatPercent(t.persenTotal));
            if (t.adaPengecualian()) {
                txt.append("\npengecualian kiri ").append(Logic.formatMeters(t.pengecualianKiri))
                        .append(" • kanan ").append(Logic.formatMeters(t.pengecualianKanan))
                        .append(" • target bersih total ")
                        .append(Logic.formatNumberId(t.totalBersih)).append(" m lari")
                        .append(" (kotor ").append(Logic.formatNumberId(t.totalKotor)).append(")");
            }
            out.add(entry(0, type, txt.toString(), t.persenTotal, width, scale));
        }
        return out;
    }

    public static Logic.Recap recapSide(Model.Project p, String side, Model.WorkType type) {
        return Logic.recap(p.staStart, p.staEnd,
                p.segmentIntervals(side, type.id),
                p.exclusionIntervals(side, type.id));
    }

    public static Logic.RecapTotal recapTotal(Model.Project p, Model.WorkType type) {
        return Logic.recapTotal(p.effectiveCpcl(), p.staStart, p.staEnd,
                p.segmentIntervals(Logic.SIDE_LEFT, type.id),
                p.segmentIntervals(Logic.SIDE_RIGHT, type.id),
                p.exclusionIntervals(Logic.SIDE_LEFT, type.id),
                p.exclusionIntervals(Logic.SIDE_RIGHT, type.id));
    }

    /** Semua blok halaman rekap PDF (kartu + sisa + segmen), skala 1. */
    public static List<Block> recapBlocks(Model.Project p) {
        List<Block> out = new ArrayList<>(totalCardBlocks(p, CONTENT_W, 1f));
        int cardId = 1;
        for (String side : new String[]{Logic.SIDE_LEFT, Logic.SIDE_RIGHT}) {
            out.add(cardHeader(cardId, "Sisi " + Logic.sideLabel(side), "", CONTENT_W, 1f));
            for (Model.WorkType type : p.types) {
                Logic.Recap r = recapSide(p, side, type);
                String txt = type.name + ": selesai " + Logic.formatMeters(r.selesai)
                        + " • belum " + Logic.formatMeters(r.belum)
                        + " • pengecualian " + Logic.formatMeters(r.exclusionLength)
                        + " • target bersih " + Logic.formatMeters(r.targetBersih)
                        + (r.exclusionLength > Logic.EPS
                                ? " (kotor " + Logic.formatMeters(r.projectLength) + ")" : "")
                        + " • " + Logic.formatPercent(r.persen);
                out.add(entry(cardId, type, txt, r.persen, CONTENT_W, 1f));
            }
            cardId++;
        }
        // Sisa / celah + pengecualian
        List<Block> sisa = new ArrayList<>();
        for (String side : new String[]{Logic.SIDE_LEFT, Logic.SIDE_RIGHT}) {
            for (Model.WorkType type : p.types) {
                for (Logic.Interval gap : Logic.gaps(p.staStart, p.staEnd,
                        p.segmentIntervals(side, type.id),
                        p.exclusionIntervals(side, type.id))) {
                    boolean marked = p.isGapMarked(side, type.id, gap);
                    Block b = new Block();
                    b.kind = KIND_LINE;
                    b.color = marked ? p.colorUnfinished : p.colorUnfilled;
                    b.warn = marked;
                    b.lines = wrap((marked ? "Belum dikerjakan" : "Belum diisi / cek")
                            + " — " + Logic.sideLabel(side) + " • " + type.name
                            + " • STA " + Logic.formatStaRange(gap.start, gap.end),
                            CONTENT_W - 46f, TEXT_SIZE);
                    b.height = b.lines.size() * LINE_H + 8f;
                    sisa.add(b);
                }
            }
        }
        // Pengecualian bernomor otomatis urut STA, terpisah per lokasi;
        // baris total ringkasan ikut bila lebih dari satu.
        if (!p.exclusions.isEmpty()) {
            for (String line : Model.numberedExclusionLines(p)) {
                Block b = new Block();
                b.kind = KIND_LINE;
                b.color = p.colorExclusion;
                b.hatch = true;
                b.lines = wrap(line, CONTENT_W - 46f, TEXT_SIZE);
                b.height = b.lines.size() * LINE_H + 8f;
                sisa.add(b);
            }
        }
        if (!sisa.isEmpty()) {
            out.add(section("Sisa / Celah & Pengecualian"));
            out.addAll(sisa);
        }
        // Segmen per tanggal update
        if (!p.segments.isEmpty()) {
            out.add(section("Segmen Pekerjaan (per tanggal update)"));
            List<Model.Segment> sorted = new ArrayList<>(p.segments);
            sorted.sort((a, b) -> {
                int c = a.side.compareTo(b.side);
                return c != 0 ? c : Double.compare(a.start, b.start);
            });
            for (Model.Segment seg : sorted) {
                Model.WorkType t = p.typeById(seg.typeId);
                Block b = new Block();
                b.kind = KIND_LINE;
                b.color = t == null ? 0xFF607D8B : t.color;
                b.lines = wrap(Logic.sideLabel(seg.side) + " • "
                        + (t == null ? "?" : t.name)
                        + " • STA " + Logic.formatStaRange(seg.start, seg.end)
                        + " • " + (seg.date == null || seg.date.isEmpty()
                                ? "sebelumnya" : Logic.formatDateId(seg.date))
                        + (seg.note.isEmpty() ? "" : " • " + seg.note),
                        CONTENT_W - 46f, TEXT_SIZE);
                b.height = b.lines.size() * LINE_H + 8f;
                out.add(b);
            }
        }
        return out;
    }

    /**
     * Baris penjelasan pengecualian untuk di bawah strip map hasil ekspor:
     * bernomor otomatis menyesuaikan jumlah (1, 2, 3, 4, 5, ... tanpa
     * batas), urut STA, satu baris per lokasi pengecualian, nama, sisi,
     * cakupan jenis, STA awal - STA akhir (jarak), plus total ringkasan
     * bila lebih dari satu. Kosong -> "Pengecualian: tidak ada" agar
     * pembaca yakin memang tidak ada, bukan lupa dicetak.
     */
    public static List<String> exclusionLines(Model.Project p) {
        return Model.numberedExclusionLines(p);
    }

    /** Blok bagian Penjelasan Pengecualian (judul + baris berarsir). */
    public static List<Block> exclusionBlocks(Model.Project p, float width, float scale) {
        List<Block> out = new ArrayList<>();
        Block head = section("Penjelasan Pengecualian");
        head.height = 34f * scale;
        out.add(head);
        for (String line : exclusionLines(p)) {
            Block b = new Block();
            b.kind = KIND_LINE;
            b.color = p.colorExclusion;
            b.hatch = true;
            b.lines = wrap(line, width - 46f * scale, TEXT_SIZE * scale);
            b.height = b.lines.size() * LINE_H * scale + 8f * scale;
            out.add(b);
        }
        return out;
    }

    public static float exclusionBlocksHeight(Model.Project p, float width, float scale) {
        float h = 0;
        for (Block b : exclusionBlocks(p, width, scale)) h += b.height;
        return h;
    }

    /** Kolom daftar pengecualian di halaman strip map PDF (hemat tinggi). */
    public static int pdfExclusionColumns(Model.Project p) {
        return exclusionLines(p).size() > 3 ? 2 : 1;
    }

    /**
     * Kapasitas baris penjelasan di halaman strip map PDF: maks 4 baris
     * x 2 kolom = 8 baris agar strip map tetap terbaca. Lebih dari itu
     * dilanjut halaman "Penjelasan Pengecualian (lanjutan)" tersendiri,
     * jadi jumlah pengecualian berapa pun tidak terpotong.
     */
    public static final int PDF_EXCL_FIRST_PAGE_LINES = 8;
    /** Kapasitas satu halaman lanjutan penjelasan (2 kolom x 28 baris). */
    public static final int PDF_EXCL_CONT_PAGE_LINES = 56;

    public static int pdfExclusionFirstPageLines(Model.Project p) {
        return Math.min(exclusionLines(p).size(), PDF_EXCL_FIRST_PAGE_LINES);
    }

    public static int pdfExclusionContinuationPages(Model.Project p) {
        int rest = exclusionLines(p).size() - PDF_EXCL_FIRST_PAGE_LINES;
        if (rest <= 0) return 0;
        return (rest + PDF_EXCL_CONT_PAGE_LINES - 1) / PDF_EXCL_CONT_PAGE_LINES;
    }

    /** Tinggi bagian pengecualian di halaman strip map PDF (judul + baris). */
    public static float pdfExclusionHeight(Model.Project p) {
        int n = pdfExclusionFirstPageLines(p);
        int cols = pdfExclusionColumns(p);
        int rows = (n + cols - 1) / cols;
        float h = 36f + rows * 14f + 4f;
        if (pdfExclusionContinuationPages(p) > 0) h += 14f; // catatan lanjutan
        return h;
    }

    private static Block section(String title) {
        Block b = new Block();
        b.kind = KIND_SECTION;
        b.title = title;
        b.height = 34f;
        return b;
    }

    /** Tinggi area isi satu halaman rekap (di bawah header, di atas footer). */
    public static float recapContentHeight() {
        return PAGE_H - MARGIN - HEADER_H - FOOTER_H;
    }

    /**
     * Bagi blok ke halaman-halaman rekap. Kartu yang tidak muat dilanjut
     * halaman berikutnya dengan kepala "(lanjutan)"; tidak ada blok yang
     * meluber keluar area isi.
     */
    public static List<List<Placed>> paginate(List<Block> blocks) {
        float avail = recapContentHeight();
        List<List<Placed>> pages = new ArrayList<>();
        List<Placed> page = new ArrayList<>();
        float y = 0;
        for (int i = 0; i < blocks.size(); i++) {
            Block b = blocks.get(i);
            if (b.pageBreakBefore && y > 0) {
                pages.add(page);
                page = new ArrayList<>();
                y = 0;
            }
            float need = b.height;
            // Kepala kartu/judul bagian jangan yatim di kaki halaman.
            if ((b.kind == KIND_CARD_HEADER || b.kind == KIND_SECTION)
                    && i + 1 < blocks.size())
                need += Math.min(blocks.get(i + 1).height, avail);
            if (y > 0 && y + need > avail) {
                pages.add(page);
                page = new ArrayList<>();
                y = 0;
                if ((b.kind == KIND_ENTRY || b.kind == KIND_TEXT || b.kind == KIND_POINT
                        || b.kind == KIND_TABLE || b.kind == KIND_CONCLUSION)
                        && b.cardId >= 0) {
                    // Lanjutan kartu: kepala pengulang dari kartu asalnya.
                    Block head = continuationHeader(blocks, b.cardId);
                    if (head != null) {
                        page.add(new Placed(head, y));
                        y += head.height;
                    }
                }
            }
            page.add(new Placed(b, y));
            y += b.height;
            // Jarak antar kartu/bagian.
            boolean lastOfCard = b.cardId >= 0
                    && (i + 1 >= blocks.size() || blocks.get(i + 1).cardId != b.cardId);
            if (lastOfCard) y += 14f;
        }
        if (!page.isEmpty() || pages.isEmpty()) pages.add(page);
        return pages;
    }

    private static Block continuationHeader(List<Block> blocks, int cardId) {
        for (Block b : blocks) {
            if (b.kind == KIND_CARD_HEADER && b.cardId == cardId) {
                Block h = new Block();
                h.kind = KIND_CARD_HEADER;
                h.cardId = cardId;
                h.title = b.title + " (lanjutan)";
                h.height = 30f;
                return h;
            }
        }
        return null;
    }

    private static Block textBlock(int cardId, String text, float width, float scale) {
        return textBlock(cardId, text, width, scale, false);
    }

    private static Block textBlock(int cardId, String text, float width,
                                   float scale, boolean compact) {
        Block b = new Block();
        b.kind = KIND_TEXT;
        b.cardId = cardId;
        b.compactText = compact;
        float size = (compact ? 9f : TEXT_SIZE) * scale;
        float lineH = (compact ? 11f : LINE_H) * scale;
        b.lines = wrap(text, width - 28f * scale, size);
        b.height = b.lines.size() * lineH + (compact ? 2f : 7f) * scale;
        return b;
    }

    private static Block pointBlock(Model.MeasurePoint pt, int index, float scale) {
        Block b = new Block();
        b.kind = KIND_POINT;
        b.cardId = 10;
        b.title = Volume.pointTitle(pt, index);
        b.subtitle = Volume.pointDims(pt);
        b.height = 27f * scale;
        return b;
    }

    private static Block averageBlock(Volume.Result r, float scale) {
        Block b = new Block();
        b.kind = KIND_AVERAGE;
        b.cardId = 10;
        b.title = "Rata-rata dari " + r.pointCount + " titik ukur (m)";
        for (String[] row : Volume.averageCells(r)) b.rows.add(row);
        b.height = 50f * scale;
        return b;
    }

    private static Block tableBlock(Model.Project p, Volume.Result r, float scale) {
        Block b = new Block();
        b.kind = KIND_TABLE;
        b.cardId = 10;
        b.rows = Volume.tableRows(p, r);
        b.height = (b.rows.size() * 16.5f + 8f) * scale;
        return b;
    }

    private static Block conclusionBlock(Volume.Result r, float scale) {
        Block b = new Block();
        b.kind = KIND_CONCLUSION;
        b.cardId = 10;
        b.title = "HASIL AKHIR";
        b.rows = Volume.conclusionRows(r);
        b.height = (26f + b.rows.size() * 18f + 8f) * scale;
        return b;
    }

    private static Block subheadBlock(String title, float scale) {
        Block b = new Block();
        b.kind = KIND_SUBHEAD;
        b.cardId = 10;
        b.title = title;
        b.height = 18f * scale;
        return b;
    }

    private static String pointColumnLabel(Model.MeasurePoint pt, int index) {
        String name = Volume.displayPointName(pt.name, index);
        if (name.startsWith("STA ")) name = name.substring(4);
        return name;
    }

    private static String dimOrDash(Double v) {
        return v == null ? "-" : Volume.fmtDim(v);
    }

    /**
     * Tabel titik ukur v3.4: kolom = STA titik, baris =
     * a1/a2/b1/b2/H/t/B1/B2. Maksimal 10 titik per tabel; tabel
     * terakhir memuat kolom Rata-rata dari SEMUA titik (1 titik =
     * angka titik itu, 3 titik = rata-rata 3 titik, dst.). B1/B2
     * kosong tampil "-" dan rata-ratanya hanya dari yang terisi.
     */
    private static Block pointTableBlock(Model.Project p, Volume.Result r,
                                         int from, int to, boolean last,
                                         float scale) {
        Block b = new Block();
        b.kind = KIND_POINT_TABLE;
        b.cardId = 10;
        int count = to - from;
        String[] header = new String[count + (last ? 2 : 1)];
        header[0] = "Dimensi (m)";
        for (int i = 0; i < count; i++)
            header[i + 1] = pointColumnLabel(p.points.get(from + i), from + i);
        if (last) header[header.length - 1] = "Rata-rata";
        b.rows.add(header);
        String[] names = {"a1", "a2", "b1", "b2", "H", "t", "B1", "B2"};
        String[] averages = {
                Volume.fmtDim(r.avgA1), Volume.fmtDim(r.avgA2),
                Volume.fmtDim(r.avgB1), Volume.fmtDim(r.avgB2),
                Volume.fmtDim(r.avgH), Volume.fmtDim(r.avgT),
                dimOrDash(r.avgCapB1), dimOrDash(r.avgCapB2)};
        for (int row = 0; row < names.length; row++) {
            String[] cells = new String[header.length];
            cells[0] = names[row];
            for (int i = 0; i < count; i++) {
                Model.MeasurePoint pt = p.points.get(from + i);
                double[] values = {pt.a1, pt.a2, pt.b1, pt.b2, pt.h, pt.t};
                cells[i + 1] = row < 6 ? Volume.fmtDim(values[row])
                        : dimOrDash(row == 6 ? pt.capB1 : pt.capB2);
            }
            if (last) cells[cells.length - 1] = averages[row];
            b.rows.add(cells);
        }
        b.subtitle = "Kolom = titik STA • baris = dimensi"
                + (last ? " • kolom terakhir = rata-rata semua titik" : "")
                + (p.points.size() > POINTS_PER_TABLE
                        ? " • titik " + (from + 1) + "-" + to
                                + " dari " + p.points.size() : "");
        b.height = (9f * 15f + 18f) * scale;
        return b;
    }

    /**
     * Sket tipikal v3.4 seperti referensi Ryan: dinding pasangan batu
     * bertitik memanjang ke atas (bukan persegi), panah dimensi,
     * label terisi rata-rata otomatis, garis plesteran/acian
     * menyambung atas a1/a2 ke dinding dalam H, warna mengikuti
     * warna jenis Plesteran/Acian yang sedang dipakai di strip map.
     */
    private static Block sketchBlock(Model.Project p, Volume.Result r,
                                     float scale) {
        Block b = new Block();
        b.kind = KIND_SKETCH;
        b.cardId = 10;
        b.plesterColor = r.plesterType != null
                ? r.plesterType.color : Model.COLOR_PLESTERAN;
        b.acianColor = r.acianType != null
                ? r.acianType.color : Model.COLOR_ACIAN;
        b.rows.add(new String[]{"a1", Volume.fmtDim(r.avgA1)});
        b.rows.add(new String[]{"a2", Volume.fmtDim(r.avgA2)});
        b.rows.add(new String[]{"B1", dimOrDash(r.avgCapB1)});
        b.rows.add(new String[]{"b1", Volume.fmtDim(r.avgB1)});
        b.rows.add(new String[]{"b2", Volume.fmtDim(r.avgB2)});
        b.rows.add(new String[]{"B2", dimOrDash(r.avgCapB2)});
        b.rows.add(new String[]{"H", Volume.fmtDim(r.avgH)});
        b.rows.add(new String[]{"t", Volume.fmtDim(r.avgT)});
        b.height = 264f * scale;
        return b;
    }

    /**
     * Blok Volume Terpasang rapi (v3.4): kepala ringkas, tabel titik
     * STA + sket tipikal rata-rata, tabel Kiri/Kanan/Total, kotak HASIL AKHIR paling
     * akhir, lalu Detail Rumus & Koefisien numerik di halaman PDF
     * berikutnya. Dipakai PDF dan PNG
     * Volume/Lengkap; pagination memecahnya bila titiknya banyak.
     */
    public static List<Block> volumeBlocks(Model.Project p, float width, float scale) {
        List<Block> out = new ArrayList<>();
        Volume.Result r = Volume.compute(p);
        out.add(cardHeader(10, "Volume Terpasang",
                r.hasPoints()
                        ? r.pointCount + " titik ukur STA digabung rata-rata"
                        : "Belum ada titik ukur STA \u2022 volume terpasang 0",
                width, scale));
        if (!r.hasPoints()) {
            out.add(textBlock(10, "Tambahkan titik ukur STA (a1, a2, b1, b2, H, t) "
                    + "untuk mulai menghitung volume terpasang.", width, scale));
            return out;
        }
        for (int from = 0; from < p.points.size(); from += POINTS_PER_TABLE) {
            int to = Math.min(p.points.size(), from + POINTS_PER_TABLE);
            out.add(pointTableBlock(p, r, from, to,
                    to == p.points.size(), scale));
        }
        out.add(sketchBlock(p, r, scale));
        out.add(tableBlock(p, r, scale));
        if (r.pasanganType == null || r.plesterType == null || r.acianType == null)
            out.add(textBlock(10, "Catatan: ada jenis Pasangan Batu/Plesteran/Acian "
                    + "yang tidak ditemukan, panjang otomatisnya 0 "
                    + "(pakai override manual).", width, scale));
        out.add(conclusionBlock(r, scale));
        Block detailHead = subheadBlock("Detail Rumus & Koefisien", scale);
        detailHead.pageBreakBefore = true;
        out.add(detailHead);
        for (Volume.CalcSection section : Volume.detailedSections(p, r)) {
            out.add(subheadBlock(section.title, scale));
            for (String line : section.lines)
                out.add(textBlock(10, line, width, scale, true));
        }
        for (String line : Volume.detailedNotes(r))
            out.add(textBlock(10, line, width, scale, true));
        return out;
    }

    public static float volumeBlocksHeight(Model.Project p, float width, float scale) {
        float h = 0;
        for (Block b : volumeBlocks(p, width, scale)) h += b.height;
        return h;
    }

    /** Halaman PDF detail volume (titik banyak lanjut halaman berikut). */
    public static int pdfVolumePages(Model.Project p) {
        return paginate(volumeBlocks(p, CONTENT_W, 1f)).size();
    }

    /**
     * Detail Strip Map Per 5 m di paling akhir PDF (v2.8): strip map yang
     * sama diperbesar maksimum 50 m per halaman agar penggaris STA tiap
     * 5 m tidak rapat, label segmen tidak disingkat, dan pita pengecualian
     * sempit seperti Eksisting Lama cukup lebar untuk nama + STA + jarak.
     * Rentang mengikuti STA awal proyek, potongan terakhir boleh < 50 m.
     */
    public static final double DETAIL_PAGE_SPAN = 50.0;
    public static final double DETAIL_TICK_STEP = 5.0;

    public static List<double[]> detailRanges(Model.Project p) {
        List<double[]> out = new ArrayList<>();
        double lo = p.staStart;
        double hi = Math.max(lo + 1.0, p.staEnd);
        for (double start = lo; start < hi - Logic.EPS; start += DETAIL_PAGE_SPAN)
            out.add(new double[]{start, Math.min(hi, start + DETAIL_PAGE_SPAN)});
        if (out.isEmpty()) out.add(new double[]{lo, hi});
        return out;
    }

    public static int pdfDetailPages(Model.Project p) {
        return detailRanges(p).size();
    }

    /**
     * Jumlah halaman PDF total: 1 halaman strip map + halaman lanjutan
     * penjelasan pengecualian (bila sangat banyak) + halaman rekap
     * + halaman detail volume terpasang + halaman Detail Strip Map
     * Per 5 m paling akhir.
     */
    public static int pdfPageCount(Model.Project p) {
        return 1 + pdfExclusionContinuationPages(p)
                + paginate(recapBlocks(p)).size()
                + pdfVolumePages(p)
                + pdfDetailPages(p);
    }

    /** Blok dua halaman depan gabungan: total dulu, baru rincian lokasi. */
    public static List<Block> combinedBlocks(Workspace.Entry entry) {
        List<Block> out = new ArrayList<>();
        if (entry == null) return out;
        entry.ensureLocations();
        if (entry.locations.size() <= 1) return out;
        Workspace.Combined combined = Workspace.combined(entry);
        Model.Project first = entry.locations.get(0).project;
        out.add(cardHeader(0, "RINGKASAN GABUNGAN POKTAN",
                Model.exportTitle(first) + " • " + first.locationShort()
                        + " • " + entry.locations.size() + " lokasi"
                        + " • CPCL total " + Logic.formatMeters(combined.cpclTotal)
                        + " • " + Logic.formatNumberId(combined.totalMLari) + " m lari",
                CONTENT_W, 1f));
        for (Model.WorkType type : first.types) {
            Logic.RecapTotal r = combined.recapByType.get(type.id);
            if (r == null) continue;
            out.add(entry(0, type, type.name + ": selesai "
                    + Logic.formatNumberId(r.selesaiTotal) + " / "
                    + Logic.formatNumberId(r.totalBersih) + " m lari"
                    + " (kiri " + Logic.formatMeters(r.selesaiKiri)
                    + " + kanan " + Logic.formatMeters(r.selesaiKanan) + ")"
                    + " • sisa " + Logic.formatNumberId(r.sisaTotal)
                    + " m lari • " + Logic.formatPercent(r.persenTotal),
                    r.persenTotal, CONTENT_W, 1f));
        }
        out.add(cardHeader(1, "RINGKASAN PER LOKASI",
                "Strip map, segmen, pengecualian, titik ukur, dan volume tiap lokasi "
                        + "tetap terpisah pada halaman berikutnya.", CONTENT_W, 1f));
        Block locTable = new Block();
        locTable.kind = KIND_COMBINED_TABLE;
        locTable.cardId = 1;
        locTable.rows.add(new String[]{"Lokasi", "CPCL", "STA", "Pasangan", "Plesteran", "Acian"});
        for (Workspace.Location loc : entry.locations) {
            Model.Project p = loc.project;
            String[] pct = new String[3];
            long[] ids = {2, 3, 4};
            for (int i = 0; i < ids.length; i++) {
                Model.WorkType type = null;
                for (Model.WorkType t : p.types) if (t.id == ids[i]) type = t;
                pct[i] = type == null ? "-" : Logic.formatPercent(recapTotal(p, type).persenTotal);
            }
            locTable.rows.add(new String[]{loc.label,
                    Logic.formatMeters(p.effectiveCpcl()),
                    Logic.formatSta(p.staStart) + "–" + Logic.formatSta(p.staEnd),
                    pct[0], pct[1], pct[2]});
        }
        locTable.height = locTable.rows.size() * 17f + 10f;
        out.add(locTable);

        Block materialHead = cardHeader(2, "TOTAL VOLUME & MATERIAL GABUNGAN",
                "Dihitung per lokasi dengan rata-rata dimensinya masing-masing, "
                        + "lalu dijumlahkan. Zak total dari total kg semua lokasi.",
                CONTENT_W, 1f);
        materialHead.pageBreakBefore = true;
        out.add(materialHead);
        Block mat = new Block();
        mat.kind = KIND_COMBINED_TABLE;
        mat.cardId = 2;
        mat.rows.add(new String[]{"Lokasi", "Pasangan Batu", "Plesteran", "Acian",
                "Batu", "Pasir", "Semen"});
        for (Workspace.Location loc : entry.locations) {
            Volume.Result r = Volume.compute(loc.project);
            mat.rows.add(new String[]{loc.label,
                    Volume.fmtVol(r.pasanganTotal) + " m³",
                    Volume.fmtArea(r.plesterTotal) + " m²",
                    Volume.fmtArea(r.acianTotal) + " m²",
                    Volume.fmtVol(r.batu) + " m³",
                    Volume.fmtVol(r.pasirTotal) + " m³",
                    Volume.fmtKg(r.semenTotalKg) + " kg (" + r.semenZakBulat + " zak)"});
        }
        mat.rows.add(new String[]{"TOTAL POKTAN",
                Volume.fmtVol(combined.pasanganTotal) + " m³",
                Volume.fmtArea(combined.plesterTotal) + " m²",
                Volume.fmtArea(combined.acianTotal) + " m²",
                Volume.fmtVol(combined.batu) + " m³",
                Volume.fmtVol(combined.pasir) + " m³",
                Volume.fmtKg(combined.semenKg) + " kg (" + combined.semenZakBulat + " zak)"});
        mat.height = mat.rows.size() * 17f + 10f;
        out.add(mat);
        Block conclusion = new Block();
        conclusion.kind = KIND_CONCLUSION;
        conclusion.cardId = 2;
        conclusion.title = "HASIL AKHIR MATERIAL GABUNGAN";
        conclusion.rows.add(new String[]{"Batu", Volume.fmtVol(combined.batu) + " m³",
                "Jumlah semua lokasi"});
        conclusion.rows.add(new String[]{"Pasir", Volume.fmtVol(combined.pasir) + " m³",
                "Pasangan + plesteran"});
        conclusion.rows.add(new String[]{"Semen", Volume.fmtKg(combined.semenKg) + " kg",
                combined.semenZakBulat + " zak 50 kg dibulatkan ke atas"});
        conclusion.rows.add(new String[]{"Plesteran", Volume.fmtArea(combined.plesterTotal) + " m²",
                "Dalam + atas, kiri + kanan"});
        conclusion.rows.add(new String[]{"Acian", Volume.fmtArea(combined.acianTotal) + " m²",
                "Dalam + atas, kiri + kanan"});
        conclusion.height = 30f + conclusion.rows.size() * 18f + 8f;
        out.add(conclusion);
        return out;
    }

    public static int pdfCombinedPages(Workspace.Entry entry) {
        if (entry == null) return 0;
        entry.ensureLocations();
        return entry.locations.size() <= 1 ? 0
                : paginate(combinedBlocks(entry)).size();
    }

    public static int pdfPageCount(Workspace.Entry entry) {
        if (entry == null) return 0;
        entry.ensureLocations();
        int total = pdfCombinedPages(entry);
        for (Workspace.Location loc : entry.locations)
            total += pdfPageCount(loc.project);
        return total;
    }

    /** Ukuran PNG ekspor {lebar, tinggi}: strip map + legenda + ringkasan rekap. */
    public static int[] pngSize(Model.Project p) {
        return pngSize(p, PNG_MONITORING);
    }

    /**
     * Ukuran PNG per pilihan: Monitoring (strip map + rekap),
     * Volume (kepala lokasi + detail volume), Lengkap (keduanya).
     */
    public static int[] pngSize(Model.Project p, int mode) {
        int width = 1800;
        float scale = 2.2f;
        float titleH = 108 + locationLines(p) * 34 + 34; // judul+lokasi+mode
        float volumeH = volumeBlocksHeight(p, width - 72, scale) + 40;
        if (mode == PNG_VOLUME) {
            int height = (int) Math.ceil(titleH + volumeH + 70);
            return new int[]{width, height};
        }
        float mapH = 56 + Math.max(1, p.types.size() * 2) * 50;
        int legendEntries = p.types.size() + 3;
        float legendH = 24 * 1.7f * (1 + (legendEntries + 1) / 2) + 30;
        float recapH = 30;
        for (Block b : totalCardBlocks(p, width - 72, scale)) recapH += b.height;
        float exclH = exclusionBlocksHeight(p, width - 72, scale) + 26;
        float height = titleH + mapH + legendH + exclH + recapH + 70;
        if (mode == PNG_LENGKAP) height += volumeH + 30;
        return new int[]{width, (int) Math.ceil(height)};
    }

    public static int[] combinedPngSize(Workspace.Entry entry) {
        float h = 150;
        for (Block b : combinedBlocks(entry)) h += b.height + 8;
        float scale = 1800f / PAGE_W;
        return new int[]{1800, (int) Math.ceil(h * scale)};
    }

    public static int locationLines(Model.Project p) {
        return Model.locationHeader(p).trim().split("\n").length;
    }
}
