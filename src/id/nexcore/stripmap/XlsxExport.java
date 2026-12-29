package id.nexcore.stripmap;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Ekspor Excel .xlsx sungguhan (zip + XML, tanpa library eksternal).
 * Detail dan komplit agar bisa diedit manual dan dilanjutkan di Excel
 * bila HP mati: sheet Lokasi / Segmen / Pengecualian / Strip Map / Rekap / Volume /
 * Sisa &amp; Celah / Legenda &amp; Warna / Petunjuk, dengan rumus hidup
 * (panjang dari STA, SUMIFS selesai, SUMPRODUCT pengecualian per jenis,
 * target bersih, sisa, persen). Sel kuning pucat = isian manual,
 * sel hijau pucat = rumus (jangan ditimpa kecuali memang mau manual).
 *
 * Catatan jujur rumus Excel: selesai dijumlah dari panjang segmen
 * (SUMIFS), jadi segmen tumpang tindih sisi+jenis sama terhitung dobel
 * di Excel, sedangkan di aplikasi digabung. Kolom Peringatan di sheet
 * Segmen menandai tumpang tindih itu. Bagian segmen di luar rentang
 * STA dan bagian yang menabrak pengecualian juga tidak dipotong rumus
 * Excel; di aplikasi keduanya dipotong dari rekap.
 */
public final class XlsxExport {
    private XlsxExport() {}

    public static final String[] SHEET_NAMES = {
            "Lokasi", "Segmen", "Pengecualian", "Strip Map", "Rekap", "Volume",
            "Sisa & Celah", "Legenda & Warna", "Petunjuk"};

    private static final int SEG_HEADER_ROW = 3;
    private static final int SEG_FIRST_ROW = 4;
    private static final int SEG_EXTRA_ROWS = 30;
    private static final int EXC_HEADER_ROW = 3;
    private static final int EXC_FIRST_ROW = 4;
    private static final int EXC_EXTRA_ROWS = 20;
    private static final int LOK_CPCL_ROW = 9;
    private static final int LOK_STA_AWAL_ROW = 10;
    private static String sheetPrefix = "";

    private static String sheetName(String base) { return sheetPrefix + base; }
    private static String sheetRef(String base) {
        String name = sheetName(base);
        return name.matches("[A-Za-z0-9_]+") ? name : "'" + name.replace("'", "''") + "'";
    }

    // ---------- Model sel/sheet sederhana ----------
    private static final class Cell {
        String text;          // inlineStr
        Double number;        // nilai angka
        String formula;       // tanpa '='
        Double cached;        // nilai cache rumus angka
        String cachedText;    // nilai cache rumus teks
        int style;
        static Cell text(String t, int style) {
            Cell c = new Cell(); c.text = t == null ? "" : t; c.style = style; return c;
        }
        static Cell num(double v, int style) {
            Cell c = new Cell(); c.number = v; c.style = style; return c;
        }
        static Cell formula(String f, double cached, int style) {
            Cell c = new Cell(); c.formula = f; c.cached = cached; c.style = style; return c;
        }
        static Cell formulaText(String f, String cached, int style) {
            Cell c = new Cell(); c.formula = f; c.cachedText = cached; c.style = style; return c;
        }
        static Cell blank(int style) {
            Cell c = new Cell(); c.style = style; return c;
        }
    }

    private static final class Sheet {
        final String name;
        final Map<Integer, Map<Integer, Cell>> rows = new LinkedHashMap<>();
        final Map<Integer, Double> rowHeights = new LinkedHashMap<>();
        final List<String> merges = new ArrayList<>();
        double[] colWidths = new double[0];
        int freezeRow = 0;          // baris pertama yang dibekukan di atasnya
        int freezeCol = 0;          // kolom pertama yang dibekukan di kirinya
        String autoFilter = null;
        int printTitleRows = 0;     // ulangi baris 1..n saat cetak
        final List<String[]> validations = new ArrayList<>(); // range, formula1
        final List<String> dataBars = new ArrayList<>();      // range persen
        final List<String[]> conditionalFills = new ArrayList<>(); // range, nilai, argb
        Sheet(String name) { this.name = name; }
        void put(int row, int col, Cell cell) {
            rows.computeIfAbsent(row, k -> new LinkedHashMap<>()).put(col, cell);
        }
        void merge(int r1, int c1, int r2, int c2) {
            merges.add(colName(c1) + r1 + ":" + colName(c2) + r2);
        }
    }

    // ---------- Gaya ----------
    private static final class Styles {
        final List<String> fonts = new ArrayList<>();
        final List<String> fills = new ArrayList<>();
        final List<String> numFmts = new ArrayList<>(); // "id|code"
        final List<String> xfs = new ArrayList<>();
        final Map<String, Integer> fontIds = new LinkedHashMap<>();
        final Map<String, Integer> fillIds = new LinkedHashMap<>();
        final Map<String, Integer> numFmtIds = new LinkedHashMap<>();
        final Map<String, Integer> xfIds = new LinkedHashMap<>();
        final List<String> dxfs = new ArrayList<>();
        final Map<String, Integer> dxfIds = new LinkedHashMap<>();
        int nextNumFmt = 164;

        Styles() {
            font(false, 11, "FF263238");
            fill(null);                 // 0 none
            fill("FF000000");           // placeholder gray125 diganti di XML
            xf(0, 0, null, null, false, false);
        }
        int font(boolean bold, double size, String argb) {
            String key = bold + "|" + size + "|" + argb;
            Integer id = fontIds.get(key);
            if (id != null) return id;
            String xml = "<font>" + (bold ? "<b/>" : "")
                    + "<sz val=\"" + size + "\"/>"
                    + "<color rgb=\"" + argb + "\"/>"
                    + "<name val=\"Calibri\"/></font>";
            fonts.add(xml);
            int nid = fonts.size() - 1;
            fontIds.put(key, nid);
            return nid;
        }
        int fill(String argb) {
            String key = String.valueOf(argb);
            Integer id = fillIds.get(key);
            if (id != null) return id;
            String xml = argb == null
                    ? "<fill><patternFill patternType=\"none\"/></fill>"
                    : "<fill><patternFill patternType=\"solid\"><fgColor rgb=\""
                            + argb + "\"/><bgColor rgb=\"" + argb
                            + "\"/></patternFill></fill>";
            fills.add(xml);
            int nid = fills.size() - 1;
            fillIds.put(key, nid);
            return nid;
        }
        int numFmt(String code) {
            if (code == null) return 0;
            Integer id = numFmtIds.get(code);
            if (id != null) return id;
            int nid = nextNumFmt++;
            numFmts.add(nid + "|" + code);
            numFmtIds.put(code, nid);
            return nid;
        }
        int xf(int fontId, int fillId, String numFmtCode, String align,
               boolean border, boolean wrap) {
            String key = fontId + "|" + fillId + "|" + numFmtCode + "|" + align
                    + "|" + border + "|" + wrap;
            Integer id = xfIds.get(key);
            if (id != null) return id;
            int fmtId = numFmt(numFmtCode);
            StringBuilder sb = new StringBuilder();
            sb.append("<xf numFmtId=\"").append(fmtId)
                    .append("\" fontId=\"").append(fontId)
                    .append("\" fillId=\"").append(fillId)
                    .append("\" borderId=\"").append(border ? 1 : 0)
                    .append("\" xfId=\"0\"");
            if (fmtId != 0) sb.append(" applyNumberFormat=\"1\"");
            if (fontId != 0) sb.append(" applyFont=\"1\"");
            if (fillId != 0) sb.append(" applyFill=\"1\"");
            if (border) sb.append(" applyBorder=\"1\"");
            if (align != null || wrap) {
                sb.append(" applyAlignment=\"1\"><alignment");
                if (align != null) sb.append(" horizontal=\"").append(align).append("\"");
                sb.append(" vertical=\"center\"");
                if (wrap) sb.append(" wrapText=\"1\"");
                sb.append("/></xf>");
            } else {
                sb.append("/>");
            }
            xfs.add(sb.toString());
            int nid = xfs.size() - 1;
            xfIds.put(key, nid);
            return nid;
        }
        int dxf(String argb) {
            Integer id = dxfIds.get(argb);
            if (id != null) return id;
            dxfs.add("<dxf><font><sz val=\"1\"/><color rgb=\"" + argb
                    + "\"/></font><fill><patternFill><bgColor rgb=\"" + argb
                    + "\"/></patternFill></fill></dxf>");
            int nid = dxfs.size() - 1;
            dxfIds.put(argb, nid);
            return nid;
        }
        int stripHeader() {
            String key = "stripHeader";
            Integer id = xfIds.get(key);
            if (id != null) return id;
            int fontId = font(true, 7, "FFFFFFFF");
            int fillId = fill("FF37474F");
            xfs.add("<xf numFmtId=\"0\" fontId=\"" + fontId + "\" fillId=\"" + fillId
                    + "\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" "
                    + "applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" "
                    + "vertical=\"center\" textRotation=\"90\"/></xf>");
            int nid = xfs.size() - 1;
            xfIds.put(key, nid);
            return nid;
        }
        int stripCell(int argb) {
            String hex = String.format(Locale.US, "FF%06X", argb & 0xFFFFFF);
            return xf(font(false, 1, hex), fill(hex), ";;;", "center", true, false);
        }
        // Gaya siap pakai
        int title()    { return xf(font(true, 15, "FFFFFFFF"), fill("FF1B5E20"), null, "left", false, true); }
        int subtitle() { return xf(font(false, 10, "FF546E5A"), fill(null), null, "left", false, true); }
        int header()   { return xf(font(true, 11, "FFFFFFFF"), fill("FF2E7D32"), null, "center", true, true); }
        int label()    { return xf(font(true, 11, "FF263238"), fill("FFE8F5E9"), null, "left", true, true); }
        int input()    { return xf(font(false, 11, "FF263238"), fill("FFFFF8E1"), null, "left", true, true); }
        int inputNum() { return xf(font(false, 11, "FF263238"), fill("FFFFF8E1"), "#,##0.##", "right", true, false); }
        int inputDate(){ return xf(font(false, 11, "FF263238"), fill("FFFFF8E1"), "dd-mm-yyyy", "center", true, false); }
        int formula()  { return xf(font(false, 11, "FF1B3A24"), fill("FFE8F5E9"), "#,##0.##", "right", true, false); }
        int formulaHideZero() {
            return xf(font(false, 11, "FF1B3A24"), fill("FFE8F5E9"),
                    "#,##0.##;-#,##0.##;\"\"", "right", true, false);
        }
        int formulaText() { return xf(font(false, 11, "FF1B3A24"), fill("FFE8F5E9"), null, "center", true, false); }
        int inputNum3() { return xf(font(false, 11, "FF263238"), fill("FFFFF8E1"), "0.000", "right", true, false); }
        int formula3()  { return xf(font(false, 11, "FF1B3A24"), fill("FFE8F5E9"), "#,##0.000", "right", true, false); }
        int formulaPct()  { return xf(font(true, 11, "FF1B3A24"), fill("FFE8F5E9"), "0.0%", "right", true, false); }
        int cell()     { return xf(font(false, 11, "FF263238"), fill(null), null, "left", true, true); }
        int cellAlt()  { return xf(font(false, 11, "FF263238"), fill("FFF7FAF7"), null, "left", true, true); }
        int center()   { return xf(font(false, 11, "FF263238"), fill(null), null, "center", true, true); }
        int warn()     { return xf(font(true, 10, "FFB71C1C"), fill("FFFFEBEE"), null, "left", true, true); }
        int note()     { return xf(font(false, 10, "FF546E5A"), fill(null), null, "left", false, true); }
        int swatch(int argb) {
            String hex = String.format(Locale.US, "FF%06X", argb & 0xFFFFFF);
            return xf(font(true, 11, "FFFFFFFF"), fill(hex), null, "center", true, false);
        }
        /** Swatch status: tint isian pita (alpha di atas putih) agar sama
         *  terang dengan pita/legenda aplikasi, bukan pekat/hitam. */
        int swatchTint(int argb, int alpha) {
            double a = alpha / 255.0;
            int r = (int) Math.round(((argb >> 16) & 0xFF) * a + 255 * (1 - a));
            int g = (int) Math.round(((argb >> 8) & 0xFF) * a + 255 * (1 - a));
            int b = (int) Math.round((argb & 0xFF) * a + 255 * (1 - a));
            String hex = String.format(Locale.US, "FF%02X%02X%02X", r, g, b);
            return xf(font(true, 11, "FF263238"), fill(hex), null, "center", true, false);
        }
        int typeName(int argb) {
            // Nama jenis dengan latar tint warna jenis agar enak dibaca.
            int r = ((argb >> 16) & 0xFF), g = ((argb >> 8) & 0xFF), b = argb & 0xFF;
            r = (int) (r * 0.22 + 255 * 0.78);
            g = (int) (g * 0.22 + 255 * 0.78);
            b = (int) (b * 0.22 + 255 * 0.78);
            String hex = String.format(Locale.US, "FF%02X%02X%02X", r, g, b);
            return xf(font(true, 11, "FF263238"), fill(hex), null, "left", true, true);
        }
        String toXml() {
            StringBuilder sb = new StringBuilder();
            sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n");
            sb.append("<styleSheet xmlns=\"http://schemas.openxmlformats.org/"
                    + "spreadsheetml/2006/main\">");
            if (!numFmts.isEmpty()) {
                sb.append("<numFmts count=\"").append(numFmts.size()).append("\">");
                for (String nf : numFmts) {
                    int bar = nf.indexOf('|');
                    sb.append("<numFmt numFmtId=\"").append(nf.substring(0, bar))
                            .append("\" formatCode=\"").append(esc(nf.substring(bar + 1)))
                            .append("\"/>");
                }
                sb.append("</numFmts>");
            }
            sb.append("<fonts count=\"").append(fonts.size()).append("\">");
            for (String f : fonts) sb.append(f);
            sb.append("</fonts>");
            sb.append("<fills count=\"").append(fills.size()).append("\">");
            for (int i = 0; i < fills.size(); i++) {
                if (i == 1) sb.append("<fill><patternFill patternType=\"gray125\"/></fill>");
                else sb.append(fills.get(i));
            }
            sb.append("</fills>");
            sb.append("<borders count=\"2\">");
            sb.append("<border><left/><right/><top/><bottom/><diagonal/></border>");
            sb.append("<border>");
            for (String side : new String[]{"left", "right", "top", "bottom"})
                sb.append("<").append(side)
                        .append(" style=\"thin\"><color rgb=\"FFD9DEDA\"/></")
                        .append(side).append(">");
            sb.append("<diagonal/></border></borders>");
            sb.append("<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" "
                    + "fillId=\"0\" borderId=\"0\"/></cellStyleXfs>");
            sb.append("<cellXfs count=\"").append(xfs.size()).append("\">");
            for (String x : xfs) sb.append(x);
            sb.append("</cellXfs>");
            sb.append("<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" "
                    + "builtinId=\"0\"/></cellStyles>");
            if (!dxfs.isEmpty()) {
                sb.append("<dxfs count=\"").append(dxfs.size()).append("\">");
                for (String d : dxfs) sb.append(d);
                sb.append("</dxfs>");
            }
            sb.append("</styleSheet>");
            return sb.toString();
        }
    }

    // ---------- Bantu ----------
    static String colName(int col) { // 1-based
        StringBuilder sb = new StringBuilder();
        int c = col;
        while (c > 0) {
            int rem = (c - 1) % 26;
            sb.insert(0, (char) ('A' + rem));
            c = (c - 1) / 26;
        }
        return sb.toString();
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static String num(double v) {
        if (v == Math.floor(v) && Math.abs(v) < 1e15)
            return String.valueOf((long) v);
        return String.format(Locale.US, "%.6f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    /** Rumus teks STA dari meter: 69,8 -> 0+069,8. */
    private static String staTextFormula(String cellRef) {
        String a = "ABS(" + cellRef + ")";
        return "IF(" + cellRef + "=\"\",\"\",IF(" + cellRef + "<0,\"-\",\"\")&INT(" + a
                + "/1000)&\"+\"&TEXT(INT(MOD(" + a + ",1000)),\"000\")"
                + "&IF(ROUND(MOD(" + a + ",1),3)=0,\"\",\",\""
                + "&SUBSTITUTE(TEXT(ROUND(MOD(" + a + ",1),3),\"0.###\"),\"0.\",\"\")))";
    }

    /** Serial tanggal Excel dari ISO yyyy-MM-dd (tanpa java.time, minSdk 24). */
    static double excelSerial(String iso) {
        String[] p = iso.split("-");
        int y = Integer.parseInt(p[0]), m = Integer.parseInt(p[1]), d = Integer.parseInt(p[2]);
        // days_from_civil (Howard Hinnant), epoch 1970-01-01.
        int yy = m <= 2 ? y - 1 : y;
        int era = Math.floorDiv(yy, 400);
        int yoe = yy - era * 400;
        int mp = (m + 9) % 12;
        int doy = (153 * mp + 2) / 5 + d - 1;
        int doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        long days1970 = era * 146097L + doe - 719468L;
        return days1970 + 25569; // 1899-12-30
    }

    private static double rawSegmentSum(Model.Project p, String side, long typeId) {
        double t = 0;
        for (Model.Segment s : p.segments)
            if (s.typeId == typeId && Logic.expandSides(s.side).contains(side))
                t += Math.max(0, s.end - s.start);
        return t;
    }

    private static double rawExclusionSum(Model.Project p, String side, long typeId) {
        double t = 0;
        for (Model.Exclusion e : p.exclusions)
            if (e.appliesTo(typeId) && Logic.expandSides(e.side).contains(side))
                t += Math.max(0, e.end - e.start);
        return t;
    }

    // ---------- Bangun workbook ----------
    private static List<Sheet> sheetsFor(Model.Project p, boolean cumulative,
                                         Styles st, String prefix, String title) {
        sheetPrefix = prefix;
        List<Sheet> sheets = new ArrayList<>();
        sheets.add(sheetLokasi(p, title, cumulative, st));
        sheets.add(sheetSegmen(p, st));
        sheets.add(sheetPengecualian(p, st));
        sheets.add(sheetStripMap(p, title, st));
        sheets.add(sheetRekap(p, title, st));
        sheets.add(sheetVolume(p, title, st));
        sheets.add(sheetSisa(p, st));
        sheets.add(sheetLegenda(p, st));
        sheets.add(sheetPetunjuk(p, st));
        sheetPrefix = "";
        return sheets;
    }

    private static String volumeLookup(String prefix, String label, String col) {
        sheetPrefix = prefix;
        String ref = sheetRef("Volume");
        sheetPrefix = "";
        return "IFERROR(INDEX(" + ref + "!$" + col + ":$" + col
                + ",MATCH(\"" + label + "\"," + ref + "!$A:$A,0)),0)";
    }

    private static Sheet sheetGabungan(Workspace.Entry entry, Styles st) {
        entry.ensureLocations();
        Workspace.Combined combined = Workspace.combined(entry);
        Model.Project first = entry.locations.get(0).project;
        Sheet s = new Sheet("Gabungan");
        s.colWidths = new double[]{24, 16, 18, 18, 16, 16, 22};
        s.freezeRow = 3;
        titleBlock(s, st, "RINGKASAN GABUNGAN — " + Model.exportTitle(first),
                entry.label + " • " + first.locationShort() + " • "
                        + entry.locations.size() + " lokasi. Total di depan; "
                        + "detail tiap lokasi pada sheet berawalan A/B/C dan seterusnya. "
                        + "Sel hijau berumus dari sheet lokasi.", 7);
        int r = 4;
        s.put(r, 1, Cell.text("CPCL total (m)", st.label()));
        StringBuilder cpclFormula = new StringBuilder();
        for (int i = 0; i < entry.locations.size(); i++) {
            if (i > 0) cpclFormula.append("+");
            sheetPrefix = Workspace.Entry.locationLetters(i) + " ";
            cpclFormula.append(sheetRef("Lokasi")).append("!$B$").append(LOK_CPCL_ROW);
        }
        sheetPrefix = "";
        s.put(r, 2, Cell.formula(cpclFormula.toString(), combined.cpclTotal, st.formula()));
        s.put(r + 1, 1, Cell.text("Total m lari", st.label()));
        s.put(r + 1, 2, Cell.formula("2*B" + r, combined.totalMLari, st.formula()));
        r += 3;
        s.put(r, 1, Cell.text("Progres gabungan per jenis", st.label()));
        s.merge(r, 1, r, 7); r++;
        headerRow(s, st, r, "Jenis", "Selesai (m lari)", "Target bersih (m lari)",
                "Sisa (m lari)", "Progres", "", ""); r++;
        int typeStart = r;
        for (int ti = 0; ti < first.types.size(); ti++) {
            Model.WorkType type = first.types.get(ti);
            Logic.RecapTotal total = combined.recapByType.get(type.id);
            StringBuilder done = new StringBuilder(), target = new StringBuilder();
            for (int i = 0; i < entry.locations.size(); i++) {
                if (i > 0) { done.append("+"); target.append("+"); }
                sheetPrefix = Workspace.Entry.locationLetters(i) + " ";
                String ref = sheetRef("Rekap");
                done.append(ref).append("!E").append(7 + ti);
                target.append(ref).append("!H").append(7 + ti);
            }
            sheetPrefix = "";
            s.put(r, 1, Cell.text(type.name, st.typeName(type.color)));
            s.put(r, 2, Cell.formula(done.toString(),
                    total == null ? 0 : total.selesaiTotal, st.formula()));
            s.put(r, 3, Cell.formula(target.toString(),
                    total == null ? 0 : total.totalBersih, st.formula()));
            s.put(r, 4, Cell.formula("MAX(0,C" + r + "-B" + r + ")",
                    total == null ? 0 : total.sisaTotal, st.formula()));
            s.put(r, 5, Cell.formula("IF(C" + r + "=0,0,B" + r + "/C" + r + ")",
                    total == null || total.totalBersih <= 0 ? 0
                            : total.selesaiTotal / total.totalBersih, st.formulaPct()));
            r++;
        }
        if (!first.types.isEmpty()) s.dataBars.add("E" + typeStart + ":E" + (r - 1));
        r++;
        s.put(r, 1, Cell.text("TOTAL VOLUME & MATERIAL GABUNGAN", st.label()));
        s.merge(r, 1, r, 7); r++;
        headerRow(s, st, r, "Lokasi", "Pasangan Batu (m³)", "Plesteran (m²)",
                "Acian (m²)", "Batu (m³)", "Pasir (m³)", "Semen (kg)"); r++;
        int matStart = r;
        String[][] lookups = {
                {"Volume Pasangan Batu (m³)", "F"},
                {"Volume Plesteran (m²)", "D"},
                {"Volume Acian (m²)", "D"},
                {"Volume Batu (m³)", "D"},
                {"Volume Pasir (m³)", "D"},
                {"Volume Semen (kg)", "D"}};
        for (int i = 0; i < entry.locations.size(); i++) {
            Workspace.Location loc = entry.locations.get(i);
            Volume.Result vr = Volume.compute(loc.project);
            double[] vals = {vr.pasanganTotal, vr.plesterTotal, vr.acianTotal,
                    vr.batu, vr.pasirTotal, vr.semenTotalKg};
            String prefix = Workspace.Entry.locationLetters(i) + " ";
            s.put(r, 1, Cell.text(loc.label, st.label()));
            for (int c = 0; c < lookups.length; c++)
                s.put(r, c + 2, Cell.formula(
                        volumeLookup(prefix, lookups[c][0], lookups[c][1]),
                        vals[c], st.formula3()));
            r++;
        }
        int matEnd = r - 1;
        double[] totals = {combined.pasanganTotal, combined.plesterTotal,
                combined.acianTotal, combined.batu, combined.pasir, combined.semenKg};
        s.put(r, 1, Cell.text("TOTAL POKTAN", st.label()));
        for (int c = 0; c < totals.length; c++) {
            String col = colName(c + 2);
            s.put(r, c + 2, Cell.formula("SUM(" + col + matStart + ":" + col + matEnd + ")",
                    totals[c], st.formula3()));
        }
        int totalRow = r; r += 2;
        s.put(r, 1, Cell.text("HASIL AKHIR MATERIAL GABUNGAN", st.label()));
        s.merge(r, 1, r, 7); r++;
        String[][] hasil = {{"Batu (m³)", "E"}, {"Pasir (m³)", "F"},
                {"Semen (kg)", "G"}, {"Plesteran (m²)", "C"}, {"Acian (m²)", "D"}};
        double[] hasilVals = {combined.batu, combined.pasir, combined.semenKg,
                combined.plesterTotal, combined.acianTotal};
        for (int i = 0; i < hasil.length; i++) {
            s.put(r, 1, Cell.text(hasil[i][0], st.label()));
            s.put(r, 2, Cell.formula(hasil[i][1] + totalRow, hasilVals[i], st.formula3()));
            r++;
        }
        s.put(r, 1, Cell.text("Semen (zak dibulatkan ke atas)", st.label()));
        s.put(r, 2, Cell.formula("ROUNDUP(G" + totalRow + "/50,0)",
                combined.semenZakBulat, st.formula()));
        s.put(r, 3, Cell.text("Dari total kg semua lokasi, baru dibulatkan.", st.note()));
        return s;
    }

    public static byte[] build(Workspace.Entry entry, boolean cumulative)
            throws IOException {
        entry.ensureLocations();
        if (entry.locations.size() <= 1)
            return build(entry.activeLocation().project, entry.label, cumulative);
        Styles st = new Styles();
        List<Sheet> sheets = new ArrayList<>();
        sheets.add(sheetGabungan(entry, st));
        for (int i = 0; i < entry.locations.size(); i++) {
            Workspace.Location loc = entry.locations.get(i);
            String prefix = Workspace.Entry.locationLetters(i) + " ";
            sheets.addAll(sheetsFor(loc.project, cumulative, st, prefix,
                    Model.exportTitle(loc.project) + " — " + loc.label));
        }
        return writeWorkbook(entry.locations.get(0).project, sheets, st);
    }

    public static byte[] build(Model.Project p, String label, boolean cumulative)
            throws IOException {
        Styles st = new Styles();
        List<Sheet> sheets = sheetsFor(p, cumulative, st, "", Model.exportTitle(p));
        return writeWorkbook(p, sheets, st);
    }

    private static byte[] writeWorkbook(Model.Project p, List<Sheet> sheets, Styles st)
            throws IOException {

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bos, StandardCharsets.UTF_8)) {
            put(zip, "[Content_Types].xml", contentTypes(sheets.size()));
            put(zip, "_rels/.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                    + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>"
                    + "</Relationships>");
            put(zip, "docProps/core.xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                    + "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" "
                    + "xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
                    + "<dc:title>" + esc(Model.exportTitle(p)) + "</dc:title>"
                    + "<dc:creator>Monitoring Pekerjaan Irigasi Tersier</dc:creator></cp:coreProperties>");
            put(zip, "xl/workbook.xml", workbookXml(sheets));
            StringBuilder rels = new StringBuilder();
            rels.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
                    .append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
            for (int i = 0; i < sheets.size(); i++)
                rels.append("<Relationship Id=\"rId").append(i + 1)
                        .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
                        .append(i + 1).append(".xml\"/>");
            rels.append("<Relationship Id=\"rId").append(sheets.size() + 1)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
                    .append("</Relationships>");
            put(zip, "xl/_rels/workbook.xml.rels", rels.toString());
            put(zip, "xl/styles.xml", st.toXml());
            for (int i = 0; i < sheets.size(); i++)
                put(zip, "xl/worksheets/sheet" + (i + 1) + ".xml", sheetXml(sheets.get(i)));
        }
        return bos.toByteArray();
    }

    private static void put(ZipOutputStream zip, String name, String content)
            throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String contentTypes(int sheetCount) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
                .append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
                .append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
                .append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
                .append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
                .append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>")
                .append("<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>");
        for (int i = 1; i <= sheetCount; i++)
            sb.append("<Override PartName=\"/xl/worksheets/sheet").append(i)
                    .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
        sb.append("</Types>");
        return sb.toString();
    }

    private static String workbookXml(List<Sheet> sheets) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
                .append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" ")
                .append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">")
                .append("<workbookPr/><bookViews><workbookView activeTab=\"3\"/></bookViews>")
                .append("<sheets>");
        for (int i = 0; i < sheets.size(); i++)
            sb.append("<sheet name=\"").append(esc(sheets.get(i).name))
                    .append("\" sheetId=\"").append(i + 1)
                    .append("\" r:id=\"rId").append(i + 1).append("\"/>");
        sb.append("</sheets>");
        // Judul cetak berulang per sheet.
        StringBuilder dn = new StringBuilder();
        for (int i = 0; i < sheets.size(); i++) {
            Sheet s = sheets.get(i);
            if (s.printTitleRows > 0)
                dn.append("<definedName name=\"_xlnm.Print_Titles\" localSheetId=\"")
                        .append(i).append("\">'").append(esc(s.name)).append("'!$1:$")
                        .append(s.printTitleRows).append("</definedName>");
        }
        if (dn.length() > 0) sb.append("<definedNames>").append(dn).append("</definedNames>");
        sb.append("<calcPr fullCalcOnLoad=\"1\"/></workbook>");
        return sb.toString();
    }

    private static String sheetXml(Sheet s) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
                .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
                .append("<sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr>")
                .append("<sheetViews><sheetView workbookViewId=\"0\" showGridLines=\"0\">");
        if (s.freezeRow > 1 || s.freezeCol > 1) {
            int ySplit = Math.max(0, s.freezeRow - 1);
            int xSplit = Math.max(0, s.freezeCol - 1);
            String topLeft = colName(Math.max(1, s.freezeCol)) + Math.max(1, s.freezeRow);
            String pane = xSplit > 0 && ySplit > 0 ? "bottomRight"
                    : xSplit > 0 ? "topRight" : "bottomLeft";
            sb.append("<pane");
            if (xSplit > 0) sb.append(" xSplit=\"").append(xSplit).append("\"");
            if (ySplit > 0) sb.append(" ySplit=\"").append(ySplit).append("\"");
            sb.append(" topLeftCell=\"").append(topLeft)
                    .append("\" activePane=\"").append(pane)
                    .append("\" state=\"frozen\"/>")
                    .append("<selection pane=\"").append(pane)
                    .append("\" activeCell=\"").append(topLeft)
                    .append("\" sqref=\"").append(topLeft).append("\"/>");
        }
        sb.append("</sheetView></sheetViews>");
        sb.append("<sheetFormatPr defaultRowHeight=\"15\"/>");
        if (s.colWidths.length > 0) {
            sb.append("<cols>");
            for (int i = 0; i < s.colWidths.length; i++)
                sb.append("<col min=\"").append(i + 1).append("\" max=\"").append(i + 1)
                        .append("\" width=\"").append(s.colWidths[i])
                        .append("\" customWidth=\"1\"/>");
            sb.append("</cols>");
        }
        sb.append("<sheetData>");
        List<Integer> rowNums = new ArrayList<>(s.rows.keySet());
        rowNums.sort(null);
        for (int r : rowNums) {
            sb.append("<row r=\"").append(r).append("\"");
            Double h = s.rowHeights.get(r);
            if (h != null) sb.append(" ht=\"").append(h).append("\" customHeight=\"1\"");
            sb.append(">");
            Map<Integer, Cell> cells = s.rows.get(r);
            List<Integer> cols = new ArrayList<>(cells.keySet());
            cols.sort(null);
            for (int c : cols) {
                Cell cell = cells.get(c);
                String ref = colName(c) + r;
                sb.append("<c r=\"").append(ref).append("\" s=\"").append(cell.style).append("\"");
                if (cell.formula != null) {
                    if (cell.cachedText != null) sb.append(" t=\"str\"");
                    sb.append("><f>").append(esc(cell.formula)).append("</f>");
                    if (cell.cachedText != null)
                        sb.append("<v>").append(esc(cell.cachedText)).append("</v>");
                    else if (cell.cached != null)
                        sb.append("<v>").append(num(cell.cached)).append("</v>");
                    sb.append("</c>");
                } else if (cell.number != null) {
                    sb.append("><v>").append(num(cell.number)).append("</v></c>");
                } else if (cell.text != null && !cell.text.isEmpty()) {
                    sb.append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                            .append(esc(cell.text)).append("</t></is></c>");
                } else {
                    sb.append("/>");
                }
            }
            sb.append("</row>");
        }
        sb.append("</sheetData>");
        if (s.autoFilter != null)
            sb.append("<autoFilter ref=\"").append(s.autoFilter).append("\"/>");
        if (!s.merges.isEmpty()) {
            sb.append("<mergeCells count=\"").append(s.merges.size()).append("\">");
            for (String m : s.merges) sb.append("<mergeCell ref=\"").append(m).append("\"/>");
            sb.append("</mergeCells>");
        }
        if (!s.validations.isEmpty()) {
            sb.append("<dataValidations count=\"").append(s.validations.size()).append("\">");
            for (String[] v : s.validations)
                sb.append("<dataValidation type=\"list\" allowBlank=\"1\" showDropDown=\"0\" sqref=\"")
                        .append(v[0]).append("\"><formula1>").append(esc(v[1]))
                        .append("</formula1></dataValidation>");
            sb.append("</dataValidations>");
        }
        for (String range : s.dataBars) {
            sb.append("<conditionalFormatting sqref=\"").append(range).append("\">")
                    .append("<cfRule type=\"dataBar\" priority=\"1\"><dataBar>")
                    .append("<cfvo type=\"num\" val=\"0\"/><cfvo type=\"num\" val=\"1\"/>")
                    .append("<color rgb=\"FF43A047\"/></dataBar></cfRule>")
                    .append("</conditionalFormatting>");
        }
        int cfPriority = 10;
        for (String[] cf : s.conditionalFills) {
            sb.append("<conditionalFormatting sqref=\"").append(cf[0]).append("\">")
                    .append("<cfRule type=\"cellIs\" operator=\"equal\" priority=\"")
                    .append(cfPriority++).append("\" dxfId=\"").append(cf[2])
                    .append("\"><formula>").append(cf[1]).append("</formula></cfRule>")
                    .append("</conditionalFormatting>");
        }
        sb.append("<pageSetup paperSize=\"9\" orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"0\"/>")
                .append("<pageMargins left=\"0.35\" right=\"0.35\" top=\"0.5\" bottom=\"0.5\" header=\"0.3\" footer=\"0.3\"/>")
                .append("<headerFooter><oddFooter><C>&amp;A — Halaman &amp;P dari &amp;N</C></oddFooter></headerFooter>")
                .append("</worksheet>");
        return sb.toString();
    }

    private static void titleBlock(Sheet s, Styles st, String title, String subtitle,
                                   int lastCol) {
        s.put(1, 1, Cell.text(title, st.title()));
        s.merge(1, 1, 1, lastCol);
        s.rowHeights.put(1, 26.0);
        s.put(2, 1, Cell.text(subtitle, st.subtitle()));
        s.merge(2, 1, 2, lastCol);
        s.rowHeights.put(2, 30.0);
    }

    private static void headerRow(Sheet s, Styles st, int row, String... headers) {
        for (int i = 0; i < headers.length; i++)
            s.put(row, i + 1, Cell.text(headers[i], st.header()));
        s.rowHeights.put(row, 32.0);
    }

    // ---------- Sheet Lokasi ----------
    private static Sheet sheetLokasi(Model.Project p, String label, boolean cumulative,
                                     Styles st) {
        Sheet s = new Sheet(sheetName("Lokasi"));
        s.colWidths = new double[]{24, 42, 62};
        s.freezeRow = 3;
        titleBlock(s, st, "LOKASI PEKERJAAN — " + label,
                "Sel KUNING = isian manual, tinggal isi menyesuaikan lapangan. "
                        + "Sel HIJAU = rumus hidup, jangan ditimpa. Ubah CPCL di sini, "
                        + "STA akhir/target/Rekap/Volume ikut berubah otomatis.", 3);
        String[][] fields = {
                {"Nama Pekerjaan", p.name, "Mis. Rehabilitasi Jaringan Tersier"},
                {"Kabupaten", p.kabupaten, ""},
                {"Kecamatan", p.kecamatan, ""},
                {"Desa", p.desa, ""},
                {"D.I.", p.di, ""},
                {"PokTan", p.poktan, ""},
        };
        int r = 3;
        for (String[] f : fields) {
            s.put(r, 1, Cell.text(f[0], st.label()));
            s.put(r, 2, Cell.text(f[1], st.input()));
            s.put(r, 3, Cell.text(f[2], st.note()));
            r++;
        }
        double cpcl = p.effectiveCpcl();
        s.put(LOK_CPCL_ROW, 1, Cell.text("CPCL (m)", st.label()));
        s.put(LOK_CPCL_ROW, 2, Cell.num(cpcl, st.inputNum()));
        s.put(LOK_CPCL_ROW, 3, Cell.text(
                "Panjang saluran satu sisi. Kiri = CPCL, kanan = CPCL, "
                        + "total m lari = 2 × CPCL (rumus di bawah).", st.note()));
        s.put(LOK_STA_AWAL_ROW, 1, Cell.text("STA awal (m)", st.label()));
        s.put(LOK_STA_AWAL_ROW, 2, Cell.num(p.staStart, st.inputNum()));
        s.put(LOK_STA_AWAL_ROW, 3, Cell.text(
                "Meter mutlak, mis. STA 0+000 = 0, STA 0+075 = 75, STA 1+250 = 1250.", st.note()));
        int staAkhir = LOK_STA_AWAL_ROW + 1;
        s.put(staAkhir, 1, Cell.text("STA akhir (m)", st.label()));
        s.put(staAkhir, 2, Cell.formula("B" + LOK_STA_AWAL_ROW + "+B" + LOK_CPCL_ROW,
                p.staStart + cpcl, st.formula()));
        s.put(staAkhir, 3, Cell.text("Rumus: STA awal + CPCL.", st.note()));
        s.put(staAkhir + 1, 1, Cell.text("STA awal", st.label()));
        s.put(staAkhir + 1, 2, Cell.formulaText(staTextFormula("B" + LOK_STA_AWAL_ROW),
                Logic.formatSta(p.staStart), st.formulaText()));
        s.put(staAkhir + 2, 1, Cell.text("STA akhir", st.label()));
        s.put(staAkhir + 2, 2, Cell.formulaText(staTextFormula("B" + staAkhir),
                Logic.formatSta(p.staStart + cpcl), st.formulaText()));
        int tKiri = staAkhir + 3, tKanan = staAkhir + 4, tTotal = staAkhir + 5;
        s.put(tKiri, 1, Cell.text("Target kiri (m)", st.label()));
        s.put(tKiri, 2, Cell.formula("B" + LOK_CPCL_ROW, cpcl, st.formula()));
        s.put(tKanan, 1, Cell.text("Target kanan (m)", st.label()));
        s.put(tKanan, 2, Cell.formula("B" + LOK_CPCL_ROW, cpcl, st.formula()));
        s.put(tTotal, 1, Cell.text("Total m lari (kiri + kanan)", st.label()));
        s.put(tTotal, 2, Cell.formula("B" + tKiri + "+B" + tKanan,
                Logic.totalMLari(cpcl), st.formula()));
        s.put(tTotal, 3, Cell.text("Rumus: target kiri + target kanan.", st.note()));
        int mode = tTotal + 1;
        s.put(mode, 1, Cell.text("Tampilan strip map", st.label()));
        s.put(mode, 2, Cell.text(cumulative
                ? "Keseluruhan (kumulatif, yang nyambung digabung)"
                : "Per Tanggal Update", st.input()));
        s.validations.add(new String[]{"B" + mode,
                "\"Per Tanggal Update,Keseluruhan (kumulatif, yang nyambung digabung)\""});
        s.put(mode, 3, Cell.text("Pilih dari daftar turun (catatan tampilan aplikasi).",
                st.note()));
        s.put(mode + 1, 1, Cell.text("Sumber data", st.label()));
        s.put(mode + 1, 2, Cell.text("Ekspor dari aplikasi Monitoring Pekerjaan Irigasi Tersier. "
                + "File ini bisa diedit dan dilanjutkan manual di Excel.", st.note()));
        s.merge(mode + 1, 2, mode + 1, 3);
        return s;
    }

    // ---------- Sheet Segmen ----------
    private static Sheet sheetSegmen(Model.Project p, Styles st) {
        Sheet s = new Sheet(sheetName("Segmen"));
        s.colWidths = new double[]{6, 12, 20, 15, 15, 14, 15, 34, 14, 14, 30};
        s.freezeRow = SEG_FIRST_ROW;
        s.printTitleRows = SEG_HEADER_ROW;
        titleBlock(s, st, "SEGMEN PEKERJAAN",
                "Sel KUNING tinggal isi: Sisi/Jenis (daftar turun), STA awal (m), "
                        + "STA akhir (m), Tanggal, Catatan. Sel HIJAU rumus (No, Panjang, "
                        + "teks STA, Peringatan) jangan ditimpa. " + SEG_EXTRA_ROWS
                        + " baris kosong berumus siap tambah segmen. STA meter mutlak "
                        + "(0+075 = 75).", 11);
        headerRow(s, st, SEG_HEADER_ROW, "No", "Sisi", "Jenis",
                "STA awal (m)", "STA akhir (m)", "Panjang (m)\n(rumus)",
                "Tanggal Update", "Catatan", "STA awal\n(rumus)", "STA akhir\n(rumus)",
                "Peringatan");
        int lastRow = SEG_FIRST_ROW + p.segments.size() + SEG_EXTRA_ROWS - 1;
        for (int i = 0; i < p.segments.size() + SEG_EXTRA_ROWS; i++) {
            int r = SEG_FIRST_ROW + i;
            Model.Segment seg = i < p.segments.size() ? p.segments.get(i) : null;
            s.put(r, 1, Cell.formula(
                    "IF(AND(B" + r + "=\"\",C" + r + "=\"\",D" + r + "=\"\",E" + r
                            + "=\"\"),\"\",ROW()-" + (SEG_FIRST_ROW - 1) + ")",
                    seg == null ? 0 : i + 1, st.formulaHideZero()));
            if (seg != null) {
                Model.WorkType t = p.typeById(seg.typeId);
                s.put(r, 2, Cell.text(Logic.sideLabel(seg.side), st.input()));
                s.put(r, 3, Cell.text(t == null ? "" : t.name, st.input()));
                s.put(r, 4, Cell.num(seg.start, st.inputNum()));
                s.put(r, 5, Cell.num(seg.end, st.inputNum()));
                if (seg.date != null && !seg.date.isEmpty())
                    s.put(r, 7, Cell.num(excelSerial(seg.date), st.inputDate()));
                else
                    s.put(r, 7, Cell.text("sebelumnya", st.input()));
                s.put(r, 8, Cell.text(seg.note, st.input()));
            } else {
                for (int c : new int[]{2, 3, 4, 5, 7, 8})
                    s.put(r, c, Cell.blank(c == 4 || c == 5 ? st.inputNum()
                            : c == 7 ? st.inputDate() : st.input()));
            }
            double len = seg == null ? 0 : Math.max(0, seg.end - seg.start);
            s.put(r, 6, Cell.formula(
                    "IF(OR(D" + r + "=\"\",E" + r + "=\"\"),0,MAX(0,E" + r + "-D" + r + "))",
                    len, st.formulaHideZero()));
            s.put(r, 9, Cell.formulaText(staTextFormula("D" + r),
                    seg == null ? "" : Logic.formatSta(seg.start), st.formulaText()));
            s.put(r, 10, Cell.formulaText(staTextFormula("E" + r),
                    seg == null ? "" : Logic.formatSta(seg.end), st.formulaText()));
            String warnFormula = "IF(OR(B" + r + "=\"\",C" + r + "=\"\",D" + r + "=\"\",E" + r
                    + "=\"\"),\"\",IF(SUMPRODUCT(($C$" + SEG_FIRST_ROW + ":$C$" + lastRow
                    + "=C" + r + ")*((($B$" + SEG_FIRST_ROW + ":$B$" + lastRow + "=B" + r
                    + ")+($B$" + SEG_FIRST_ROW + ":$B$" + lastRow + "=\"Keduanya\")+(B" + r
                    + "=\"Keduanya\"))>0)*($D$" + SEG_FIRST_ROW + ":$D$" + lastRow + "<E" + r
                    + ")*($E$" + SEG_FIRST_ROW + ":$E$" + lastRow + ">D" + r
                    + "))>1,\"⚠ Tumpang tindih sisi+jenis sama\",\"\"))";
            s.put(r, 11, Cell.formulaText(warnFormula,
                    seg != null && segmentOverlaps(p, seg)
                            ? "⚠ Tumpang tindih sisi+jenis sama" : "", st.warn()));
        }
        int segSum = lastRow + 2;
        s.put(segSum, 1, Cell.text("Jumlah segmen terisi (rumus)", st.label()));
        s.merge(segSum, 1, segSum, 3);
        s.put(segSum, 4, Cell.formula(
                "COUNT(D$" + SEG_FIRST_ROW + ":D$" + lastRow + ")",
                p.segments.size(), st.formula()));
        s.put(segSum + 1, 1, Cell.text("Total panjang semua segmen (rumus)", st.label()));
        s.merge(segSum + 1, 1, segSum + 1, 3);
        double segTotalLen = 0;
        for (Model.Segment sg : p.segments)
            segTotalLen += Math.max(0, sg.end - sg.start);
        s.put(segSum + 1, 4, Cell.formula(
                "SUM(F$" + SEG_FIRST_ROW + ":F$" + lastRow + ")", segTotalLen, st.formula()));
        s.put(segSum + 1, 5, Cell.text(
                "m (semua sisi+jenis; rincian per sisi+jenis ada di Rekap).", st.note()));
        s.merge(segSum + 1, 5, segSum + 1, 11);
        s.autoFilter = "A" + SEG_HEADER_ROW + ":K" + lastRow;
        s.validations.add(new String[]{"B" + SEG_FIRST_ROW + ":B" + lastRow,
                "\"Kiri,Kanan,Keduanya\""});
        StringBuilder types = new StringBuilder("\"");
        for (int i = 0; i < p.types.size(); i++) {
            if (i > 0) types.append(",");
            types.append(p.types.get(i).name.replace("\"", ""));
        }
        types.append("\"");
        s.validations.add(new String[]{"C" + SEG_FIRST_ROW + ":C" + lastRow, types.toString()});
        return s;
    }

    private static boolean segmentOverlaps(Model.Project p, Model.Segment seg) {
        for (Model.Segment o : p.segments) {
            if (o == seg || o.typeId != seg.typeId) continue;
            boolean sideShare = false;
            for (String side : Logic.expandSides(seg.side))
                if (Logic.expandSides(o.side).contains(side)) sideShare = true;
            if (sideShare && seg.start < o.end - Logic.EPS && o.start < seg.end - Logic.EPS)
                return true;
        }
        return false;
    }

    // ---------- Sheet Pengecualian ----------
    private static Sheet sheetPengecualian(Model.Project p, Styles st) {
        Sheet s = new Sheet(sheetName("Pengecualian"));
        int flagFirstCol = 12; // L (K = Rentang STA rumus)
        double[] widths = new double[flagFirstCol - 1 + p.types.size()];
        double[] base = {6, 24, 12, 34, 15, 15, 14, 34, 14, 14, 32};
        System.arraycopy(base, 0, widths, 0, base.length);
        for (int i = base.length; i < widths.length; i++) widths[i] = 15;
        s.colWidths = widths;
        s.freezeRow = EXC_FIRST_ROW;
        s.printTitleRows = EXC_HEADER_ROW;
        titleBlock(s, st, "PENGECUALIAN (BUKAN PEKERJAAN)",
                "Sel KUNING tinggal isi. Jalan umum / eksisting lama / dll. Kolom "
                        + "\"Berlaku untuk jenis\" diisi \"Semua jenis pekerjaan\" atau nama "
                        + "jenis dipisah titik koma, mis. Galian Tanah; Pasangan Batu. "
                        + "Sel HIJAU rumus (No, Panjang, teks STA, penanda Kena per jenis) "
                        + "jangan ditimpa; penanda dipakai Rekap. " + EXC_EXTRA_ROWS
                        + " baris kosong berumus siap tambah.", widths.length);
        headerRow(s, st, EXC_HEADER_ROW, "No", "Nama / Alasan", "Sisi",
                "Berlaku untuk jenis", "STA awal (m)", "STA akhir (m)",
                "Panjang (m)\n(rumus)", "Catatan", "STA awal\n(rumus)", "STA akhir\n(rumus)",
                "Rentang STA\n(rumus)");
        for (int i = 0; i < p.types.size(); i++) {
            Model.WorkType t = p.types.get(i);
            s.put(EXC_HEADER_ROW, flagFirstCol + i,
                    Cell.text("Kena:\n" + t.name, st.swatch(t.color)));
        }
        int lastRow = EXC_FIRST_ROW + p.exclusions.size() + EXC_EXTRA_ROWS - 1;
        // Baris urut STA awal menaik, nomor urut otomatis 1,2,3,...;
        // pengecualian nama sama di STA berbeda tetap baris terpisah.
        java.util.List<Model.Exclusion> sortedExcl = Model.sortedExclusions(p);
        for (int i = 0; i < p.exclusions.size() + EXC_EXTRA_ROWS; i++) {
            int r = EXC_FIRST_ROW + i;
            Model.Exclusion e = i < sortedExcl.size() ? sortedExcl.get(i) : null;
            s.put(r, 1, Cell.formula(
                    "IF(AND(B" + r + "=\"\",E" + r + "=\"\",F" + r + "=\"\"),\"\",ROW()-"
                            + (EXC_FIRST_ROW - 1) + ")",
                    e == null ? 0 : i + 1, st.formulaHideZero()));
            if (e != null) {
                s.put(r, 2, Cell.text(e.reason, st.input()));
                s.put(r, 3, Cell.text(Logic.sideLabel(e.side), st.input()));
                s.put(r, 4, Cell.text(scopeText(p, e), st.input()));
                s.put(r, 5, Cell.num(e.start, st.inputNum()));
                s.put(r, 6, Cell.num(e.end, st.inputNum()));
                s.put(r, 8, Cell.text(e.note, st.input()));
            } else {
                for (int c : new int[]{2, 3, 4, 5, 6, 8})
                    s.put(r, c, Cell.blank(c == 5 || c == 6 ? st.inputNum() : st.input()));
            }
            double len = e == null ? 0 : Math.max(0, e.end - e.start);
            s.put(r, 7, Cell.formula(
                    "IF(OR(E" + r + "=\"\",F" + r + "=\"\"),0,MAX(0,F" + r + "-E" + r + "))",
                    len, st.formulaHideZero()));
            s.put(r, 9, Cell.formulaText(staTextFormula("E" + r),
                    e == null ? "" : Logic.formatSta(e.start), st.formulaText()));
            s.put(r, 10, Cell.formulaText(staTextFormula("F" + r),
                    e == null ? "" : Logic.formatSta(e.end), st.formulaText()));
            s.put(r, 11, Cell.formulaText(
                    "IF($B" + r + "=\"\",\"\",\"STA \"&" + staExpr("E" + r)
                            + "&\" - STA \"&" + staExpr("F" + r)
                            + "&\" (\"&TEXT(G" + r + ",\"#,##0.##\")&\" m)\")",
                    e == null ? "" : Logic.formatStaRangeFull(e.start, e.end),
                    st.formulaText()));
            for (int ti = 0; ti < p.types.size(); ti++) {
                int col = flagFirstCol + ti;
                String cn = colName(col);
                String f = "IF($B" + r + "=\"\",0,--OR($D" + r
                        + "=\"Semua jenis pekerjaan\",ISNUMBER(SEARCH(\"; \"&" + cn + "$"
                        + EXC_HEADER_ROW + "&\";\",\"; \"&$D" + r + "&\";\"))))";
                // Header penanda berisi "Kena:\nNama", jadi cari nama jenisnya
                // langsung agar rumus tetap benar.
                f = "IF($B" + r + "=\"\",0,--OR($D" + r
                        + "=\"Semua jenis pekerjaan\",ISNUMBER(SEARCH(\"; "
                        + p.types.get(ti).name.replace("\"", "") + ";\" ,\"; \"&$D" + r
                        + "&\";\"))))".replace("\" ,", "\",");
                double cached = e != null && e.appliesTo(p.types.get(ti).id) ? 1 : 0;
                s.put(r, col, Cell.formula(f, cached, st.formulaHideZero()));
            }
        }
        s.autoFilter = "A" + EXC_HEADER_ROW + ":" + colName(widths.length) + lastRow;
        s.validations.add(new String[]{"C" + EXC_FIRST_ROW + ":C" + lastRow,
                "\"Kiri,Kanan,Keduanya\""});
        int excSum = lastRow + 2;
        s.put(excSum, 1, Cell.text("Jumlah pengecualian terisi (rumus)", st.label()));
        s.merge(excSum, 1, excSum, 4);
        s.put(excSum, 5, Cell.formula(
                "COUNT(E$" + EXC_FIRST_ROW + ":E$" + lastRow + ")",
                p.exclusions.size(), st.formula()));
        s.put(excSum + 1, 1, Cell.text("Total panjang pengecualian (rumus)", st.label()));
        s.merge(excSum + 1, 1, excSum + 1, 4);
        double excTotalLen = 0;
        for (Model.Exclusion ex : p.exclusions)
            excTotalLen += Math.max(0, ex.end - ex.start);
        s.put(excSum + 1, 5, Cell.formula(
                "SUM(G$" + EXC_FIRST_ROW + ":G$" + lastRow + ")", excTotalLen, st.formula()));
        s.put(excSum + 1, 6, Cell.text(
                "m (semua sisi; yang mengurangi target per jenis dihitung di Rekap).",
                st.note()));
        s.merge(excSum + 1, 6, excSum + 1, 11);
        return s;
    }

    private static String scopeText(Model.Project p, Model.Exclusion e) {
        if (e.appliesToAll(p)) return "Semua jenis pekerjaan";
        List<String> names = new ArrayList<>();
        for (Model.WorkType t : p.types) if (e.typeIds.contains(t.id)) names.add(t.name);
        return names.isEmpty() ? "Semua jenis pekerjaan" : String.join("; ", names);
    }

    // ---------- Sheet Strip Map per 5 m ----------
    private static int stripMapStatus(Model.Project p, String side,
                                      Model.WorkType type, double start, double end) {
        for (Model.Exclusion e : p.exclusions)
            if (e.appliesTo(type.id) && Logic.expandSides(e.side).contains(side)
                    && e.start < end && e.end > start) return 3;
        boolean before = false, after = false;
        for (Model.Segment seg : p.segments) {
            if (seg.typeId != type.id || !Logic.expandSides(seg.side).contains(side)) continue;
            if (seg.start < end && seg.end > start) return 1;
            if (seg.end <= start) before = true;
            if (seg.start >= end) after = true;
        }
        for (Model.MarkedGap g : p.markedGaps)
            if (g.typeId == type.id && side.equals(g.side)
                    && g.start < end && g.end > start) return 2;
        return before && after ? 2 : 0;
    }

    private static String stripMapFormula(String sideLabel, String typeName,
                                          double start, double end) {
        String seg = sheetRef("Segmen"), exc = sheetRef("Pengecualian");
        int segLast = SEG_FIRST_ROW + 60;
        int excLast = EXC_FIRST_ROW + 40;
        String type = "\"" + typeName.replace("\"", "\"\"") + "\"";
        String side = "\"" + sideLabel + "\"";
        String safeType = typeName.replace("\"", "\"\"");
        String excCount = "SUMPRODUCT(((" + exc + "!$C$" + EXC_FIRST_ROW + ":$C$" + excLast
                + "=" + side + ")+(" + exc + "!$C$" + EXC_FIRST_ROW + ":$C$" + excLast
                + "=\"Keduanya\")>0)*(((" + exc + "!$D$" + EXC_FIRST_ROW + ":$D$" + excLast
                + "=\"Semua jenis pekerjaan\")+ISNUMBER(SEARCH(\"; " + safeType
                + ";\",\"; \"&" + exc + "!$D$" + EXC_FIRST_ROW + ":$D$" + excLast + "&\";\"))>0)*("
                + exc + "!$E$" + EXC_FIRST_ROW + ":$E$" + excLast + "<" + num(end) + ")*("
                + exc + "!$F$" + EXC_FIRST_ROW + ":$F$" + excLast + ">" + num(start) + "))";
        String sideMatch = "((" + seg + "!$B$" + SEG_FIRST_ROW + ":$B$" + segLast + "=" + side
                + ")+(" + seg + "!$B$" + SEG_FIRST_ROW + ":$B$" + segLast + "=\"Keduanya\")>0)";
        String typeMatch = "(" + seg + "!$C$" + SEG_FIRST_ROW + ":$C$" + segLast + "=" + type + ")";
        String done = "SUMPRODUCT(" + sideMatch + "*" + typeMatch + "*("
                + seg + "!$D$" + SEG_FIRST_ROW + ":$D$" + segLast + "<" + num(end) + ")*("
                + seg + "!$E$" + SEG_FIRST_ROW + ":$E$" + segLast + ">" + num(start) + "))";
        String before = "SUMPRODUCT(" + sideMatch + "*" + typeMatch + "*("
                + seg + "!$E$" + SEG_FIRST_ROW + ":$E$" + segLast + "<=" + num(start) + "))";
        String after = "SUMPRODUCT(" + sideMatch + "*" + typeMatch + "*("
                + seg + "!$D$" + SEG_FIRST_ROW + ":$D$" + segLast + ">=" + num(end) + "))";
        return "IF(" + excCount + ">0,3,IF(" + done + ">0,1,IF(AND("
                + before + ">0," + after + ">0),2,0)))";
    }

    private static Sheet sheetStripMap(Model.Project p, String label, Styles st) {
        Sheet s = new Sheet(sheetName("Strip Map"));
        double cpcl = Math.max(0, p.effectiveCpcl());
        int intervals = Math.max(1, (int) Math.ceil(cpcl / 5.0));
        int lastCol = intervals + 1;
        s.colWidths = new double[lastCol];
        s.colWidths[0] = 24;
        for (int i = 1; i < lastCol; i++) s.colWidths[i] = 3.2;
        s.freezeRow = 4;
        s.freezeCol = 2;
        s.printTitleRows = 3;
        titleBlock(s, st, label + (p.poktan == null || p.poktan.isEmpty()
                        ? "" : " — " + p.poktan),
                "Strip Map per 5 m • STA " + Logic.formatSta(p.staStart) + "–"
                        + Logic.formatSta(p.staStart + cpcl)
                        + " • Warna langsung terlihat dan berumus dari sheet Segmen & Pengecualian. "
                        + "Ubah STA segmen/pengecualian, warna ikut berubah otomatis.",
                lastCol);
        s.put(3, 1, Cell.text("Sisi / Jenis", st.header()));
        s.rowHeights.put(3, 44.0);
        for (int i = 0; i < intervals; i++) {
            double start = p.staStart + i * 5.0;
            s.put(3, i + 2, Cell.text(Logic.formatSta(start), st.stripHeader()));
        }
        String[] sides = {Logic.SIDE_LEFT, Logic.SIDE_RIGHT};
        int row = 4;
        for (String side : sides) {
            String sideLabel = Logic.sideLabel(side);
            for (Model.WorkType type : p.types) {
                s.rowHeights.put(row, 24.0);
                s.put(row, 1, Cell.text(sideLabel + " — " + type.name, st.label()));
                for (int i = 0; i < intervals; i++) {
                    double start = p.staStart + i * 5.0;
                    double end = Math.min(p.staStart + cpcl, start + 5.0);
                    if (end <= start) end = start + 5.0;
                    int status = stripMapStatus(p, side, type, start, end);
                    int color = status == 3 ? p.colorExclusion
                            : status == 1 ? type.color
                            : status == 2 ? p.colorUnfinished : p.colorUnfilled;
                    // Isian langsung (bukan hanya conditional formatting)
                    // agar warna pasti tampil di Excel/WPS HP; rumus +
                    // conditional formatting menjaga warna tetap hidup
                    // bila Segmen/Pengecualian diedit.
                    s.put(row, i + 2, Cell.formula(
                            stripMapFormula(sideLabel, type.name, start, end),
                            status, st.stripCell(color)));
                }
                String range = "B" + row + ":" + colName(lastCol) + row;
                s.conditionalFills.add(new String[]{range, "3",
                        String.valueOf(st.dxf(String.format(Locale.US, "FF%06X",
                                p.colorExclusion & 0xFFFFFF)))});
                s.conditionalFills.add(new String[]{range, "1",
                        String.valueOf(st.dxf(String.format(Locale.US, "FF%06X",
                                type.color & 0xFFFFFF)))});
                s.conditionalFills.add(new String[]{range, "2",
                        String.valueOf(st.dxf(String.format(Locale.US, "FF%06X",
                                p.colorUnfinished & 0xFFFFFF)))});
                s.conditionalFills.add(new String[]{range, "0",
                        String.valueOf(st.dxf(String.format(Locale.US, "FF%06X",
                                p.colorUnfilled & 0xFFFFFF)))});
                row++;
            }
        }
        int legendTitle = row + 1;
        s.put(legendTitle, 1, Cell.text("Legenda", st.label()));
        int legendRow = legendTitle + 1;
        List<String> legendLabels = new ArrayList<>();
        List<Integer> legendColors = new ArrayList<>();
        for (Model.WorkType type : p.types) {
            legendLabels.add(type.name);
            legendColors.add(type.color);
        }
        legendLabels.add("Belum / celah");
        legendColors.add(p.colorUnfinished);
        legendLabels.add("Pengecualian");
        legendColors.add(p.colorExclusion);
        legendLabels.add("Belum diisi");
        legendColors.add(p.colorUnfilled);
        int col = 2;
        for (int i = 0; i < legendLabels.size(); i++) {
            int swatchEnd = col;
            s.merge(legendRow, col, legendRow, swatchEnd);
            s.put(legendRow, col, Cell.blank(st.stripCell(legendColors.get(i))));
            int labelStart = swatchEnd + 1;
            int labelEnd = Math.min(lastCol, labelStart + 3);
            if (labelStart <= lastCol) {
                s.merge(legendRow, labelStart, legendRow, labelEnd);
                s.put(legendRow, labelStart, Cell.text(legendLabels.get(i), st.cell()));
            }
            col = labelEnd + 1;
            if (col > lastCol) break;
        }
        int noteRow = legendRow + 2;
        s.merge(noteRow, 1, noteRow + 1, lastCol);
        s.put(noteRow, 1, Cell.text(
                "Catatan: satu kolom mewakili 5 m. Batas desimal seperti STA 0+069,8 "
                        + "tetap tercatat persis di sheet Segmen/Pengecualian; sel 5 m yang "
                        + "tersentuh segmen/pengecualian diberi warna statusnya. Merah = celah "
                        + "di antara segmen / belum dikerjakan, abu = belum diisi.",
                st.note()));
        return s;
    }

    // ---------- Sheet Rekap ----------
    private static Sheet sheetRekap(Model.Project p, String label, Styles st) {
        Sheet s = new Sheet(sheetName("Rekap"));
        s.colWidths = new double[]{9, 22, 16, 16, 17, 17, 17, 18, 15, 13};
        s.freezeRow = 3;
        s.printTitleRows = 2;
        double cpcl = p.effectiveCpcl();
        titleBlock(s, st, "REKAP — " + label,
                Model.locationHeader(p).trim().replace("\n", "  ")
                        + "  |  Semua angka di sheet ini HIJAU rumus hidup dari Lokasi, "
                        + "Segmen, Pengecualian — jangan ditimpa; ubah data di sheet "
                        + "kuningnya, rekap m lari/sisa/progres berubah otomatis.", 10);
        int excLast = EXC_FIRST_ROW + p.exclusions.size() + EXC_EXTRA_ROWS - 1;
        int flagFirstCol = 12;

        // Tabel Total m Lari
        int r = 4;
        s.put(r, 1, Cell.text("Total m Lari (Kiri + Kanan)", st.label()));
        s.merge(r, 1, r, 10);
        s.put(r + 1, 1, Cell.formulaText(
                "\"CPCL \"&TEXT(" + sheetRef("Lokasi") + "!$B$" + LOK_CPCL_ROW + ",\"#,##0.##\")&\" m"
                        + " • target kiri \"&TEXT(" + sheetRef("Lokasi") + "!$B$" + LOK_CPCL_ROW
                        + ",\"#,##0.##\")&\" m • target kanan \"&TEXT(" + sheetRef("Lokasi") + "!$B$"
                        + LOK_CPCL_ROW + ",\"#,##0.##\")&\" m • Total target kotor \""
                        + "&TEXT(2*" + sheetRef("Lokasi") + "!$B$" + LOK_CPCL_ROW
                        + ",\"#,##0.##\")&\" m lari (rumus dari Lokasi)\"",
                "CPCL " + Logic.formatMeters(cpcl)
                        + " • target kiri " + Logic.formatMeters(cpcl)
                        + " • target kanan " + Logic.formatMeters(cpcl)
                        + " • Total target kotor " + Logic.formatNumberId(p.totalMLari())
                        + " m lari (rumus dari Lokasi)", st.formulaText()));
        s.merge(r + 1, 1, r + 1, 10);
        int head = r + 2;
        headerRow(s, st, head, "Warna", "Jenis", "Selesai kiri (m)",
                "Selesai kanan (m)", "Selesai total\n(m lari)",
                "Pengecualian\nkiri (m)", "Pengecualian\nkanan (m)",
                "Target bersih total\n(m lari)", "Sisa (m lari)", "Progres");
        int first = head + 1;
        for (int i = 0; i < p.types.size(); i++) {
            Model.WorkType t = p.types.get(i);
            int row = first + i;
            double doneL = rawSegmentSum(p, Logic.SIDE_LEFT, t.id);
            double doneR = rawSegmentSum(p, Logic.SIDE_RIGHT, t.id);
            double excL = rawExclusionSum(p, Logic.SIDE_LEFT, t.id);
            double excR = rawExclusionSum(p, Logic.SIDE_RIGHT, t.id);
            double target = Math.max(0, 2 * cpcl - excL - excR);
            double done = doneL + doneR;
            double sisa = Math.max(0, target - done);
            double pct = target <= 0 ? 0 : done / target;
            String flagCol = colName(flagFirstCol + i);
            s.put(row, 1, Cell.blank(st.swatch(t.color)));
            s.put(row, 2, Cell.text(t.name, st.typeName(t.color)));
            s.put(row, 3, Cell.formula(sumifsDone(row, "Kiri"), doneL, st.formula()));
            s.put(row, 4, Cell.formula(sumifsDone(row, "Kanan"), doneR, st.formula()));
            s.put(row, 5, Cell.formula("C" + row + "+D" + row, done, st.formula()));
            s.put(row, 6, Cell.formula(excFormula(flagCol, excLast, "Kiri"), excL, st.formula()));
            s.put(row, 7, Cell.formula(excFormula(flagCol, excLast, "Kanan"), excR, st.formula()));
            s.put(row, 8, Cell.formula("MAX(0,2*" + sheetRef("Lokasi") + "!$B$" + LOK_CPCL_ROW
                    + "-F" + row + "-G" + row + ")", target, st.formula()));
            s.put(row, 9, Cell.formula("MAX(0,H" + row + "-E" + row + ")", sisa, st.formula()));
            s.put(row, 10, Cell.formula("IF(H" + row + "=0,0,E" + row + "/H" + row + ")",
                    pct, st.formulaPct()));
            s.rowHeights.put(row, 20.0);
        }
        int lastTotal = first + p.types.size() - 1;
        if (p.types.size() > 0) s.dataBars.add("J" + first + ":J" + lastTotal);

        int noteRow = lastTotal + 2;
        s.put(noteRow, 1, Cell.text("Catatan rumus: selesai dijumlah dari panjang segmen "
                + "(SUMIFS). Segmen tumpang tindih sisi+jenis sama terhitung dobel di Excel "
                + "(di aplikasi digabung) — cek kolom Peringatan di sheet Segmen. "
                + "Bagian segmen di luar rentang STA / menabrak pengecualian tidak dipotong "
                + "rumus Excel; di aplikasi dipotong dari rekap.", st.warn()));
        s.merge(noteRow, 1, noteRow + 1, 10);
        s.rowHeights.put(noteRow, 30.0);

        // Tabel per sisi, rumus mengacu tabel total di atas.
        int cur = noteRow + 3;
        for (String side : new String[]{Logic.SIDE_LEFT, Logic.SIDE_RIGHT}) {
            boolean left = Logic.SIDE_LEFT.equals(side);
            s.put(cur, 1, Cell.text("Sisi " + Logic.sideLabel(side), st.label()));
            s.merge(cur, 1, cur, 10);
            int h = cur + 1;
            // Kolom: A warna B jenis C selesai D belum E pengecualian F target bersih G progres
            String[] heads = {"Warna", "Jenis", "Selesai (m)", "Belum (m)",
                    "Pengecualian (m)", "Target bersih (m)", "Progres"};
            for (int i = 0; i < heads.length; i++)
                s.put(h, i + 1, Cell.text(heads[i], st.header()));
            s.rowHeights.put(h, 32.0);
            int f = h + 1;
            for (int i = 0; i < p.types.size(); i++) {
                Model.WorkType t = p.types.get(i);
                int row = f + i;
                int totalRow = first + i;
                double done = rawSegmentSum(p, side, t.id);
                double exc = rawExclusionSum(p, side, t.id);
                double target = Math.max(0, cpcl - exc);
                double belum = Math.max(0, target - done);
                double pct = target <= 0 ? 0 : done / target;
                s.put(row, 1, Cell.blank(st.swatch(t.color)));
                s.put(row, 2, Cell.text(t.name, st.typeName(t.color)));
                s.put(row, 3, Cell.formula((left ? "C" : "D") + totalRow, done, st.formula()));
                s.put(row, 5, Cell.formula((left ? "F" : "G") + totalRow, exc, st.formula()));
                s.put(row, 6, Cell.formula("MAX(0," + sheetRef("Lokasi") + "!$B$" + LOK_CPCL_ROW
                        + "-E" + row + ")", target, st.formula()));
                s.put(row, 4, Cell.formula("MAX(0,F" + row + "-C" + row + ")",
                        belum, st.formula()));
                s.put(row, 7, Cell.formula("IF(F" + row + "=0,0,C" + row + "/F" + row + ")",
                        pct, st.formulaPct()));
                s.rowHeights.put(row, 20.0);
            }
            if (p.types.size() > 0)
                s.dataBars.add("G" + f + ":G" + (f + p.types.size() - 1));
            cur = f + p.types.size() + 1;
        }
        return s;
    }

    private static String sumifsDone(int row, String side) {
        return "SUMIFS(" + sheetRef("Segmen") + "!$F:$F," + sheetRef("Segmen") + "!$C:$C,$B" + row + "," + sheetRef("Segmen") + "!$B:$B,\"" + side
                + "\")+SUMIFS(" + sheetRef("Segmen") + "!$F:$F," + sheetRef("Segmen") + "!$C:$C,$B" + row
                + "," + sheetRef("Segmen") + "!$B:$B,\"Keduanya\")";
    }

    private static String excFormula(String flagCol, int excLast, String side) {
        return "SUMPRODUCT((((" + sheetRef("Pengecualian") + "!$C$" + EXC_FIRST_ROW + ":$C$" + excLast
                + "=\"" + side + "\")+(" + sheetRef("Pengecualian") + "!$C$" + EXC_FIRST_ROW + ":$C$" + excLast
                + "=\"Keduanya\"))>0)*" + sheetRef("Pengecualian") + "!" + flagCol + "$" + EXC_FIRST_ROW
                + ":" + flagCol + "$" + excLast + "*" + sheetRef("Pengecualian") + "!$G$" + EXC_FIRST_ROW
                + ":$G$" + excLast + ")";
    }

    // ---------- Sheet Volume (v2.6: HASIL AKHIR material, zak ROUNDUP) ----------
    private static final int VOL_EXTRA_ROWS = 15;

    /**
     * Sheet Volume berumus hidup: titik ukur input kuning + baris kosong,
     * rata-rata AVERAGE dari semua titik, panjang otomatis dari Rekap
     * (override manual per sisi), volume kiri/kanan/total, material
     * terpakai, koefisien + sumber. Mengedit dimensi titik langsung
     * mengubah rata-rata, volume, dan material.
     */
    private static Sheet sheetVolume(Model.Project p, String label, Styles st) {
        Sheet s = new Sheet(sheetName("Volume"));
        s.colWidths = new double[]{6, 20, 14, 11, 11, 11, 11, 11, 11, 11, 11, 18};
        s.freezeRow = 5;
        s.printTitleRows = 4;
        Volume.Result r = Volume.compute(p);
        Model.VolumeSettings vs = p.volume == null
                ? new Model.VolumeSettings() : p.volume;
        int n = p.points == null ? 0 : p.points.size();
        titleBlock(s, st, "VOLUME TERPASANG — " + label,
                "Titik ukur STA digabung: rata-rata tiap dimensi dari SEMUA titik. "
                        + "Sel KUNING tinggal isi (dimensi, pengaturan, koefisien, override), "
                        + "sel HIJAU rumus jangan ditimpa. Edit dimensi titik, "
                        + "rata-rata/volume/material berubah otomatis. Hanya volume "
                        + "terpasang, tanpa material masuk/sisa. B1/B2 hanya tercatat, "
                        + "tidak dipakai hitungan. Kolom B cukup isi angka STA "
                        + "(mis. 0+025), kolom L menampilkan STA otomatis berumus. "
                        + Volume.SOURCE, 12);

        int first = 5;
        int last = first + n + VOL_EXTRA_ROWS - 1;
        int avgRow = last + 1;
        int countRow = avgRow + 1;
        int setSection = countRow + 2;
        int jenisPas = setSection + 1, jenisPles = setSection + 2, jenisAc = setSection + 3;
        int modePles = setSection + 4, manPles = setSection + 5;
        int modeAc = setSection + 6, manAc = setSection + 7;
        int lenHeader = manAc + 2;
        int lenPasL = lenHeader + 1, lenPasR = lenHeader + 2;
        int lenPlesL = lenHeader + 3, lenPlesR = lenHeader + 4;
        int lenAcL = lenHeader + 5, lenAcR = lenHeader + 6;
        int volSection = lenHeader + 8;
        int topL = volSection + 1, topR = volSection + 2;
        int hPles = volSection + 3, hAc = volSection + 4;
        int volHeader = volSection + 5;
        int volPas = volSection + 6, volPles = volSection + 7, volAc = volSection + 8;
        int matSection = volAc + 2;
        int matBatu = matSection + 1, matPasirPas = matSection + 2;
        int matPasirPles = matSection + 3, matPasirTot = matSection + 4;
        int matSemenPas = matSection + 5, matSemenPles = matSection + 6;
        int matSemenAc = matSection + 7, matSemenTot = matSection + 8;
        int matZak = matSection + 9;
        int hasilSection = matZak + 2;
        int hasilBatu = hasilSection + 1, hasilPasir = hasilSection + 2;
        int hasilSemen = hasilSection + 3, hasilZak = hasilSection + 4;
        int hasilPles = hasilSection + 5, hasilAc = hasilSection + 6;
        int koefSection = hasilAc + 2;
        int kBatu = koefSection + 1, kSemenPas = koefSection + 2;
        int kPasirPas = koefSection + 3, kSemenPles = koefSection + 4;
        int kPasirPles = koefSection + 5, kSemenAc = koefSection + 6;
        int rumusSection = kSemenAc + 2;

        // --- Tabel titik ukur ---
        s.put(3, 1, Cell.text("Titik Ukur STA (dimensi meter; B1/B2 tercatat opsional, tidak dipakai hitungan)", st.label()));
        s.merge(3, 1, 3, 12);
        headerRow(s, st, 4, "No", "STA titik\n(isi angka saja)", "Tanggal",
                "a1\n(atas pasangan kiri)", "a2\n(atas pasangan kanan)",
                "b1\n(bawah pasangan kiri)", "b2\n(bawah pasangan kanan)",
                "H\n(tinggi)", "t", "B1 bukaan atas\nsaluran (tercatat)",
                "B2 dasar\nsaluran (tercatat)", "STA otomatis\n(rumus)");
        for (int i = 0; i < n + VOL_EXTRA_ROWS; i++) {
            int row = first + i;
            Model.MeasurePoint pt = i < n ? p.points.get(i) : null;
            s.put(row, 1, Cell.formula(
                    "IF(AND(B" + row + "=\"\",D" + row + "=\"\"),\"\",ROW()-" + (first - 1) + ")",
                    pt == null ? 0 : i + 1, st.formulaHideZero()));
            if (pt != null) {
                s.put(row, 2, Cell.text(Volume.editPointName(pt.name), st.input()));
                if (pt.date != null && !pt.date.isEmpty())
                    s.put(row, 3, Cell.num(excelSerial(pt.date), st.inputDate()));
                else
                    s.put(row, 3, Cell.blank(st.inputDate()));
                double[] dims = {pt.a1, pt.a2, pt.b1, pt.b2, pt.h, pt.t};
                for (int c = 0; c < dims.length; c++)
                    s.put(row, 4 + c, Cell.num(dims[c], st.inputNum3()));
                s.put(row, 10, pt.capB1 == null ? Cell.blank(st.inputNum3())
                        : Cell.num(pt.capB1, st.inputNum3()));
                s.put(row, 11, pt.capB2 == null ? Cell.blank(st.inputNum3())
                        : Cell.num(pt.capB2, st.inputNum3()));
            } else {
                s.put(row, 2, Cell.blank(st.input()));
                s.put(row, 3, Cell.blank(st.inputDate()));
                for (int c = 4; c <= 11; c++) s.put(row, c, Cell.blank(st.inputNum3()));
            }
            // STA otomatis berumus dari kolom B: angka STA diberi awalan
            // "STA ", yang sudah ada STA tidak dobel, nama bebas apa adanya.
            s.put(row, 12, Cell.formulaText(
                    "IF(TRIM(B" + row + ")=\"\",\"\",IF(ISNUMBER(SEARCH(\"+\",B" + row
                            + ")),IF(LEFT(TRIM(B" + row + "),3)=\"STA\",TRIM(B" + row
                            + "),\"STA \"&TRIM(B" + row + ")),TRIM(B" + row + ")))",
                    pt == null ? "" : Volume.displayPointName(pt.name, i),
                    st.formulaText()));
        }
        s.autoFilter = "A4:L" + last;
        // Rata-rata AVERAGE dari semua titik (baris kosong tidak dihitung).
        s.put(avgRow, 1, Cell.text("Rata-rata dari semua titik (rumus)", st.label()));
        s.merge(avgRow, 1, avgRow, 3);
        double[] avgs = {r.avgA1, r.avgA2, r.avgB1, r.avgB2, r.avgH, r.avgT,
                r.avgCapB1 == null ? 0 : r.avgCapB1,
                r.avgCapB2 == null ? 0 : r.avgCapB2};
        for (int c = 0; c < avgs.length; c++) {
            String col = colName(4 + c);
            s.put(avgRow, 4 + c, Cell.formula(
                    "IF(COUNT(" + col + "$" + first + ":" + col + "$" + last
                            + ")=0,0,AVERAGE(" + col + "$" + first + ":" + col + "$" + last + "))",
                    avgs[c], st.formula3()));
        }
        s.put(countRow, 1, Cell.text("Jumlah titik ukur (rumus)", st.label()));
        s.merge(countRow, 1, countRow, 3);
        s.put(countRow, 4, Cell.formula("COUNT(D$" + first + ":D$" + last + ")",
                n, st.formula()));
        s.put(countRow, 5, Cell.text("titik. Tanpa titik volume = 0.", st.note()));
        s.merge(countRow, 5, countRow, 12);

        // --- Pengaturan ---
        sectionRow(s, st, setSection, "Pengaturan Volume");
        settingText(s, st, jenisPas, "Nama jenis pasangan",
                r.pasanganType == null ? Volume.TYPE_PASANGAN_NAME : r.pasanganType.name,
                "Dicari di sheet Rekap untuk panjang otomatis. Samakan bila jenis diganti nama.");
        settingText(s, st, jenisPles, "Nama jenis plesteran",
                r.plesterType == null ? Volume.TYPE_PLESTER_NAME : r.plesterType.name,
                "Dicari di sheet Rekap untuk panjang otomatis.");
        settingText(s, st, jenisAc, "Nama jenis acian",
                r.acianType == null ? Volume.TYPE_ACIAN_NAME : r.acianType.name,
                "Dicari di sheet Rekap untuk panjang otomatis.");
        settingText(s, st, modePles, "Tinggi plesteran",
                Volume.heightModeLabel(vs.plesterHeightMode),
                "Pilih: H saja / H + t / Manual.");
        settingNum(s, st, manPles, "Tinggi manual plesteran (m)",
                vs.plesterManualHeight, "Hanya dipakai bila tinggi plesteran = Manual.");
        settingText(s, st, modeAc, "Tinggi acian",
                Volume.heightModeLabel(vs.acianHeightMode),
                "Pilih: H saja / H + t / Manual.");
        settingNum(s, st, manAc, "Tinggi manual acian (m)",
                vs.acianManualHeight, "Hanya dipakai bila tinggi acian = Manual.");
        s.validations.add(new String[]{"D" + modePles, "\"H saja,H + t,Manual\""});
        s.validations.add(new String[]{"D" + modeAc, "\"H saja,H + t,Manual\""});
        StringBuilder typeList = new StringBuilder("\"");
        for (int i = 0; i < p.types.size(); i++) {
            if (i > 0) typeList.append(",");
            typeList.append(p.types.get(i).name.replace("\"", ""));
        }
        typeList.append("\"");
        for (int jr : new int[]{jenisPas, jenisPles, jenisAc})
            s.validations.add(new String[]{"D" + jr, typeList.toString()});

        // --- Panjang per sisi ---
        s.put(lenHeader, 1, Cell.text("Panjang (m)", st.header()));
        s.merge(lenHeader, 1, lenHeader, 3);
        s.put(lenHeader, 4, Cell.text("Otomatis\n(rumus)", st.header()));
        s.put(lenHeader, 5, Cell.text("Override\nmanual", st.header()));
        s.put(lenHeader, 6, Cell.text("Dipakai\n(rumus)", st.header()));
        s.put(lenHeader, 7, Cell.text("Keterangan", st.header()));
        s.merge(lenHeader, 7, lenHeader, 11);
        s.rowHeights.put(lenHeader, 32.0);
        // Panjang otomatis Excel dari Rekap (SUMIFS). Di aplikasi segmen
        // tumpang tindih digabung; di Excel terhitung dobel — override
        // manual untuk menyamakan angka aplikasi.
        double pasLAutoXl = rawLen(p, Logic.SIDE_LEFT, r.pasanganType);
        double pasRAutoXl = rawLen(p, Logic.SIDE_RIGHT, r.pasanganType);
        double plesLAutoXl = rawLen(p, Logic.SIDE_LEFT, r.plesterType);
        double plesRAutoXl = rawLen(p, Logic.SIDE_RIGHT, r.plesterType);
        double acLAutoXl = rawLen(p, Logic.SIDE_LEFT, r.acianType);
        double acRAutoXl = rawLen(p, Logic.SIDE_RIGHT, r.acianType);
        lengthRow(s, st, lenPasL, "Panjang Pasangan Batu kiri", jenisPas, "C",
                pasLAutoXl, vs.pasanganLeftOverride);
        lengthRow(s, st, lenPasR, "Panjang Pasangan Batu kanan", jenisPas, "D",
                pasRAutoXl, vs.pasanganRightOverride);
        lengthRow(s, st, lenPlesL, "Panjang Plesteran kiri", jenisPles, "C",
                plesLAutoXl, vs.plesterLeftOverride);
        lengthRow(s, st, lenPlesR, "Panjang Plesteran kanan", jenisPles, "D",
                plesRAutoXl, vs.plesterRightOverride);
        lengthRow(s, st, lenAcL, "Panjang Acian kiri", jenisAc, "C",
                acLAutoXl, vs.acianLeftOverride);
        lengthRow(s, st, lenAcR, "Panjang Acian kanan", jenisAc, "D",
                acRAutoXl, vs.acianRightOverride);
        double pasL = usedXl(pasLAutoXl, vs.pasanganLeftOverride);
        double pasR = usedXl(pasRAutoXl, vs.pasanganRightOverride);
        double plesL = usedXl(plesLAutoXl, vs.plesterLeftOverride);
        double plesR = usedXl(plesRAutoXl, vs.plesterRightOverride);
        double acL = usedXl(acLAutoXl, vs.acianLeftOverride);
        double acR = usedXl(acRAutoXl, vs.acianRightOverride);

        // --- Volume ---
        sectionRow(s, st, volSection, "Volume Terpasang");
        String avgA1 = "D$" + avgRow, avgA2 = "E$" + avgRow;
        String avgB1 = "F$" + avgRow, avgB2 = "G$" + avgRow;
        String avgH = "H$" + avgRow, avgT = "I$" + avgRow;
        String count = "$D$" + countRow;
        valueRow(s, st, topL, "Lebar atas pasangan rata kiri (m)",
                avgA1, r.topLeft,
                "Selalu dari rata a1. B1 tercatat saja, tidak dipakai hitungan.");
        valueRow(s, st, topR, "Lebar atas pasangan rata kanan (m)",
                avgA2, r.topRight,
                "Selalu dari rata a2. B2 tercatat saja, tidak dipakai hitungan.");
        valueRow(s, st, hPles, "Tinggi plesteran terpilih (m)",
                "IF($D$" + modePles + "=\"H + t\"," + avgH + "+" + avgT
                        + ",IF($D$" + modePles + "=\"Manual\",$D$" + manPles + "," + avgH + "))",
                r.plesterHeight, "Sesuai pengaturan tinggi plesteran.");
        valueRow(s, st, hAc, "Tinggi acian terpilih (m)",
                "IF($D$" + modeAc + "=\"H + t\"," + avgH + "+" + avgT
                        + ",IF($D$" + modeAc + "=\"Manual\",$D$" + manAc + "," + avgH + "))",
                r.acianHeight, "Sesuai pengaturan tinggi acian.");
        s.put(volHeader, 1, Cell.text("Hasil", st.header()));
        s.merge(volHeader, 1, volHeader, 3);
        s.put(volHeader, 4, Cell.text("Kiri (rumus)", st.header()));
        s.put(volHeader, 5, Cell.text("Kanan (rumus)", st.header()));
        s.put(volHeader, 6, Cell.text("Total (rumus)", st.header()));
        s.put(volHeader, 7, Cell.text("Rumus", st.header()));
        s.merge(volHeader, 7, volHeader, 11);
        s.rowHeights.put(volHeader, 32.0);
        double pasVolL = n == 0 ? 0 : (r.avgA1 + r.avgB1) / 2 * (r.avgH + r.avgT) * pasL;
        double pasVolR = n == 0 ? 0 : (r.avgA2 + r.avgB2) / 2 * (r.avgH + r.avgT) * pasR;
        double plesVolL = n == 0 ? 0 : (r.plesterHeight + r.topLeft) * plesL;
        double plesVolR = n == 0 ? 0 : (r.plesterHeight + r.topRight) * plesR;
        double acVolL = n == 0 ? 0 : (r.acianHeight + r.topLeft) * acL;
        double acVolR = n == 0 ? 0 : (r.acianHeight + r.topRight) * acR;
        resultRow(s, st, volPas, "Volume Pasangan Batu (m³)",
                "IF(" + count + "=0,0,(" + avgA1 + "+" + avgB1 + ")/2*(" + avgH + "+" + avgT
                        + ")*$F$" + lenPasL + ")",
                "IF(" + count + "=0,0,(" + avgA2 + "+" + avgB2 + ")/2*(" + avgH + "+" + avgT
                        + ")*$F$" + lenPasR + ")",
                pasVolL, pasVolR,
                "Kiri (a1+b1)/2 x (H+t) x panjang kiri; kanan a2/b2.");
        resultRow(s, st, volPles, "Luas Plesteran dalam + atas (m²)",
                "IF(" + count + "=0,0,($D$" + hPles + "+$D$" + topL + ")*$F$" + lenPlesL + ")",
                "IF(" + count + "=0,0,($D$" + hPles + "+$D$" + topR + ")*$F$" + lenPlesR + ")",
                plesVolL, plesVolR,
                "(Tinggi plesteran + rata a1 kiri / rata a2 kanan) x panjang sisi.");
        resultRow(s, st, volAc, "Luas Acian dalam + atas (m²)",
                "IF(" + count + "=0,0,($D$" + hAc + "+$D$" + topL + ")*$F$" + lenAcL + ")",
                "IF(" + count + "=0,0,($D$" + hAc + "+$D$" + topR + ")*$F$" + lenAcR + ")",
                acVolL, acVolR,
                "(Tinggi acian + rata a1 kiri / rata a2 kanan) x panjang sisi.");

        // --- Material terpakai ---
        sectionRow(s, st, matSection, "Material Terpakai (volume terpasang saja)");
        double pasTot = pasVolL + pasVolR;
        double plesTot = plesVolL + plesVolR;
        double acTot = acVolL + acVolR;
        valueRow(s, st, matBatu, "Batu (m³)",
                "$F$" + volPas + "*$D$" + kBatu, pasTot * Volume.KOEF_BATU_PER_M3,
                "Volume pasangan x koefisien batu.");
        valueRow(s, st, matPasirPas, "Pasir pasangan (m³)",
                "$F$" + volPas + "*$D$" + kPasirPas, pasTot * Volume.KOEF_PASIR_PASANGAN,
                "Volume pasangan x koefisien pasir pasangan.");
        valueRow(s, st, matPasirPles, "Pasir plesteran (m³)",
                "$F$" + volPles + "*$D$" + kPasirPles, plesTot * Volume.KOEF_PASIR_PLESTER,
                "Luas plesteran x koefisien pasir plesteran.");
        valueRow(s, st, matPasirTot, "Pasir total (m³)",
                "$D$" + matPasirPas + "+$D$" + matPasirPles,
                pasTot * Volume.KOEF_PASIR_PASANGAN + plesTot * Volume.KOEF_PASIR_PLESTER,
                "Pasir pasangan + pasir plesteran.");
        valueRow(s, st, matSemenPas, "Semen pasangan (kg)",
                "$F$" + volPas + "*$D$" + kSemenPas, pasTot * Volume.KOEF_SEMEN_PASANGAN,
                "Volume pasangan x koefisien semen pasangan.");
        valueRow(s, st, matSemenPles, "Semen plesteran (kg)",
                "$F$" + volPles + "*$D$" + kSemenPles, plesTot * Volume.KOEF_SEMEN_PLESTER,
                "Luas plesteran x koefisien semen plesteran.");
        valueRow(s, st, matSemenAc, "Semen acian (kg)",
                "$F$" + volAc + "*$D$" + kSemenAc, acTot * Volume.KOEF_SEMEN_ACIAN,
                "Luas acian x koefisien semen acian.");
        double semenTot = pasTot * Volume.KOEF_SEMEN_PASANGAN
                + plesTot * Volume.KOEF_SEMEN_PLESTER + acTot * Volume.KOEF_SEMEN_ACIAN;
        valueRow(s, st, matSemenTot, "Semen total (kg)",
                "$D$" + matSemenPas + "+$D$" + matSemenPles + "+$D$" + matSemenAc,
                semenTot, "Semen pasangan + plesteran + acian.");
        valueRow(s, st, matZak, "Semen total (zak, dibulatkan ke atas)",
                "ROUNDUP($D$" + matSemenTot + "/50,0)", Volume.zakBulat(semenTot),
                "Semen kg / 50 kg, dibulatkan ke atas zak utuh.");

        // --- HASIL AKHIR (v2.6: tanpa Volume Pasangan Batu) ---
        sectionRow(s, st, hasilSection, "HASIL AKHIR");
        valueRow(s, st, hasilBatu, "Volume Batu (m³)",
                "$D$" + matBatu, pasTot * Volume.KOEF_BATU_PER_M3,
                "Dari pasangan batu x 1,200 (material terpakai 1:4).");
        valueRow(s, st, hasilPasir, "Volume Pasir (m³)",
                "$D$" + matPasirTot,
                pasTot * Volume.KOEF_PASIR_PASANGAN
                        + plesTot * Volume.KOEF_PASIR_PLESTER,
                "Pasir pasangan + pasir plesteran (acian tanpa pasir).");
        valueRow(s, st, hasilSemen, "Volume Semen (kg)",
                "$D$" + matSemenTot, semenTot,
                "Semen pasangan + semen plesteran + semen acian.");
        valueRow(s, st, hasilZak, "Volume Semen (zak, dibulatkan ke atas)",
                "ROUNDUP($D$" + hasilSemen + "/50,0)", Volume.zakBulat(semenTot),
                "Kg / 50 kg per zak, dibulatkan ke atas zak utuh.");
        valueRow(s, st, hasilPles, "Volume Plesteran (m²)",
                "$F$" + volPles, plesTot, "Kiri + kanan, dalam + atas.");
        valueRow(s, st, hasilAc, "Volume Acian (m²)",
                "$F$" + volAc, acTot, "Kiri + kanan, dalam + atas.");

        // --- Koefisien ---
        sectionRow(s, st, koefSection, "Koefisien Material Terpakai");
        settingNum(s, st, kBatu, "Batu per m³ pasangan 1:4 (m³)",
                Volume.KOEF_BATU_PER_M3, Volume.SOURCE);
        settingNum(s, st, kSemenPas, "Semen per m³ pasangan 1:4 (kg)",
                Volume.KOEF_SEMEN_PASANGAN, "");
        settingNum(s, st, kPasirPas, "Pasir per m³ pasangan 1:4 (m³)",
                Volume.KOEF_PASIR_PASANGAN, "");
        settingNum(s, st, kSemenPles, "Semen per m² plesteran 1:3, 1,5 cm (kg)",
                Volume.KOEF_SEMEN_PLESTER, "");
        settingNum(s, st, kPasirPles, "Pasir per m² plesteran 1:3, 1,5 cm (m³)",
                Volume.KOEF_PASIR_PLESTER, "");
        settingNum(s, st, kSemenAc, "Semen per m² acian (kg)",
                Volume.KOEF_SEMEN_ACIAN, "");

        // --- Detail rumus + koefisien numerik berumus hidup (v2.9) ---
        sectionRow(s, st, rumusSection, "Detail Rumus & Koefisien (rumus hidup)");
        int rr = rumusSection + 1;
        Volume.Result xr = new Volume.Result();
        xr.pointCount = n;
        xr.avgA1 = r.avgA1; xr.avgA2 = r.avgA2; xr.avgB1 = r.avgB1; xr.avgB2 = r.avgB2;
        xr.avgH = r.avgH; xr.avgT = r.avgT;
        xr.pasanganLenLeft = pasL; xr.pasanganLenRight = pasR;
        xr.plesterLenLeft = plesL; xr.plesterLenRight = plesR;
        xr.acianLenLeft = acL; xr.acianLenRight = acR;
        xr.plesterHeight = r.plesterHeight; xr.acianHeight = r.acianHeight;
        xr.pasanganLeft = pasVolL; xr.pasanganRight = pasVolR; xr.pasanganTotal = pasTot;
        xr.plesterLeft = plesVolL; xr.plesterRight = plesVolR; xr.plesterTotal = plesTot;
        xr.acianLeft = acVolL; xr.acianRight = acVolR; xr.acianTotal = acTot;
        xr.batu = pasTot * Volume.KOEF_BATU_PER_M3;
        xr.pasirPasangan = pasTot * Volume.KOEF_PASIR_PASANGAN;
        xr.pasirPlester = plesTot * Volume.KOEF_PASIR_PLESTER;
        xr.pasirTotal = xr.pasirPasangan + xr.pasirPlester;
        xr.semenPasangan = pasTot * Volume.KOEF_SEMEN_PASANGAN;
        xr.semenPlester = plesTot * Volume.KOEF_SEMEN_PLESTER;
        xr.semenAcian = acTot * Volume.KOEF_SEMEN_ACIAN;
        xr.semenTotalKg = semenTot;
        xr.semenTotalZak = semenTot / Volume.KG_PER_ZAK;
        xr.semenZakBulat = Volume.zakBulat(semenTot);
        String tx3 = "\"#,##0.000\"", tx2 = "\"#,##0.00\"", tx1 = "\"#,##0.0\"";
        String[] detailFormulas = {
            null,
            "\"Kiri = (rata a1 + rata b1) / 2 x (rata H + rata t) x panjang kiri\"",
            "\"= (\"&TEXT(" + avgA1 + "," + tx3 + ")&\" + \"&TEXT(" + avgB1 + "," + tx3
                    + ")&\") / 2 x (\"&TEXT(" + avgH + "," + tx3 + ")&\" + \"&TEXT(" + avgT + "," + tx3
                    + ")&\") x \"&TEXT($F$" + lenPasL + "," + tx1 + ")&\" m = \"&TEXT($D$" + volPas + "," + tx3 + ")&\" m³\"",
            "\"Kanan = (rata a2 + rata b2) / 2 x (rata H + rata t) x panjang kanan\"",
            "\"= (\"&TEXT(" + avgA2 + "," + tx3 + ")&\" + \"&TEXT(" + avgB2 + "," + tx3
                    + ")&\") / 2 x (\"&TEXT(" + avgH + "," + tx3 + ")&\" + \"&TEXT(" + avgT + "," + tx3
                    + ")&\") x \"&TEXT($F$" + lenPasR + "," + tx1 + ")&\" m = \"&TEXT($E$" + volPas + "," + tx3 + ")&\" m³\"",
            "\"Total volume pasangan = \"&TEXT($D$" + volPas + "," + tx3 + ")&\" + \"&TEXT($E$" + volPas + "," + tx3 + ")&\" = \"&TEXT($F$" + volPas + "," + tx3 + ")&\" m³\"",
            "\"Koefisien per 1 m³: batu \"&TEXT($D$" + kBatu + "," + tx3 + ")&\" m³ • semen \"&TEXT($D$" + kSemenPas + "," + tx1 + ")&\" kg • pasir \"&TEXT($D$" + kPasirPas + "," + tx3 + ")&\" m³\"",
            "\"Batu = \"&TEXT($F$" + volPas + "," + tx3 + ")&\" x \"&TEXT($D$" + kBatu + "," + tx3 + ")&\" = \"&TEXT($D$" + matBatu + "," + tx3 + ")&\" m³\"",
            "\"Semen = \"&TEXT($F$" + volPas + "," + tx3 + ")&\" x \"&TEXT($D$" + kSemenPas + "," + tx1 + ")&\" = \"&TEXT($D$" + matSemenPas + "," + tx2 + ")&\" kg\"",
            "\"Pasir = \"&TEXT($F$" + volPas + "," + tx3 + ")&\" x \"&TEXT($D$" + kPasirPas + "," + tx3 + ")&\" = \"&TEXT($D$" + matPasirPas + "," + tx3 + ")&\" m³\"",
            null,
            "\"Kiri = (tinggi plesteran terpilih \"&TEXT($D$" + hPles + "," + tx3 + ")&\" + rata a1 \"&TEXT(" + avgA1 + "," + tx3 + ")&\") x panjang plesteran kiri \"&TEXT($F$" + lenPlesL + "," + tx1 + ")&\" m = \"&TEXT($D$" + volPles + "," + tx2 + ")&\" m²\"",
            "\"Kanan = (tinggi plesteran terpilih \"&TEXT($D$" + hPles + "," + tx3 + ")&\" + rata a2 \"&TEXT(" + avgA2 + "," + tx3 + ")&\") x panjang plesteran kanan \"&TEXT($F$" + lenPlesR + "," + tx1 + ")&\" m = \"&TEXT($E$" + volPles + "," + tx2 + ")&\" m²\"",
            "\"Total luas plesteran = \"&TEXT($D$" + volPles + "," + tx2 + ")&\" + \"&TEXT($E$" + volPles + "," + tx2 + ")&\" = \"&TEXT($F$" + volPles + "," + tx2 + ")&\" m²\"",
            "\"Koefisien per 1 m²: semen \"&TEXT($D$" + kSemenPles + "," + tx3 + ")&\" kg • pasir \"&TEXT($D$" + kPasirPles + "," + tx3 + ")&\" m³\"",
            "\"Semen = \"&TEXT($F$" + volPles + "," + tx2 + ")&\" x \"&TEXT($D$" + kSemenPles + "," + tx3 + ")&\" = \"&TEXT($D$" + matSemenPles + "," + tx2 + ")&\" kg\"",
            "\"Pasir = \"&TEXT($F$" + volPles + "," + tx2 + ")&\" x \"&TEXT($D$" + kPasirPles + "," + tx3 + ")&\" = \"&TEXT($D$" + matPasirPles + "," + tx3 + ")&\" m³\"",
            null,
            "\"Kiri = (tinggi acian terpilih \"&TEXT($D$" + hAc + "," + tx3 + ")&\" + rata a1 \"&TEXT(" + avgA1 + "," + tx3 + ")&\") x panjang acian kiri \"&TEXT($F$" + lenAcL + "," + tx1 + ")&\" m = \"&TEXT($D$" + volAc + "," + tx2 + ")&\" m²\"",
            "\"Kanan = (tinggi acian terpilih \"&TEXT($D$" + hAc + "," + tx3 + ")&\" + rata a2 \"&TEXT(" + avgA2 + "," + tx3 + ")&\") x panjang acian kanan \"&TEXT($F$" + lenAcR + "," + tx1 + ")&\" m = \"&TEXT($E$" + volAc + "," + tx2 + ")&\" m²\"",
            "\"Total luas acian = \"&TEXT($D$" + volAc + "," + tx2 + ")&\" + \"&TEXT($E$" + volAc + "," + tx2 + ")&\" = \"&TEXT($F$" + volAc + "," + tx2 + ")&\" m²\"",
            "\"Koefisien per 1 m²: semen \"&TEXT($D$" + kSemenAc + "," + tx2 + ")&\" kg\"",
            "\"Semen = \"&TEXT($F$" + volAc + "," + tx2 + ")&\" x \"&TEXT($D$" + kSemenAc + "," + tx2 + ")&\" = \"&TEXT($D$" + matSemenAc + "," + tx2 + ")&\" kg\"",
            null,
            "\"Batu \"&TEXT($D$" + matBatu + "," + tx3 + ")&\" m³ • Pasir \"&TEXT($D$" + matPasirPas + "," + tx3 + ")&\" + \"&TEXT($D$" + matPasirPles + "," + tx3 + ")&\" = \"&TEXT($D$" + matPasirTot + "," + tx3 + ")&\" m³\"",
            "\"Semen \"&TEXT($D$" + matSemenPas + "," + tx2 + ")&\" + \"&TEXT($D$" + matSemenPles + "," + tx2 + ")&\" + \"&TEXT($D$" + matSemenAc + "," + tx2 + ")&\" = \"&TEXT($D$" + matSemenTot + "," + tx2 + ")&\" kg / 50 = \"&TEXT($D$" + matSemenTot + "/50," + tx2 + ")&\" zak, dibulatkan ke atas menjadi \"&$D$" + matZak + "&\" zak utuh\""
        };
        java.util.List<String> detailCached = new java.util.ArrayList<>();
        for (Volume.CalcSection section : Volume.detailedSections(p, xr)) {
            detailCached.add(section.title);
            detailCached.addAll(section.lines);
        }
        for (int i = 0; i < detailCached.size(); i++) {
            String cached = detailCached.get(i);
            String formula = i < detailFormulas.length ? detailFormulas[i] : null;
            if (formula == null)
                s.put(rr, 1, Cell.text(cached, st.label()));
            else
                s.put(rr, 1, Cell.formulaText(formula, cached, st.formulaText()));
            s.merge(rr, 1, rr, 11);
            s.rowHeights.put(rr, 30.0);
            rr++;
        }
        for (String line : Volume.detailedNotes(xr)) {
            if (line.startsWith("Pembulatan semen:")) continue;
            s.put(rr, 1, Cell.text(line, st.cell()));
            s.merge(rr, 1, rr, 11);
            s.rowHeights.put(rr, 30.0);
            rr++;
        }
        s.put(rr, 1, Cell.text("Catatan Excel: panjang otomatis diambil dari sheet Rekap "
                + "(SUMIFS panjang segmen). Segmen tumpang tindih sisi+jenis sama terhitung "
                + "dobel di Excel, sedangkan di aplikasi digabung dan dipotong pengecualian/"
                + "rentang STA. Isi kolom Override manual untuk menyamakan panjang aplikasi.",
                st.warn()));
        s.merge(rr, 1, rr + 1, 11);
        s.rowHeights.put(rr, 30.0);
        rr += 2;
        // Detail pembulatan semen berumus, baris paling bawah.
        Volume.Result rrHasil = new Volume.Result();
        rrHasil.semenTotalKg = semenTot;
        rrHasil.semenTotalZak = semenTot / Volume.KG_PER_ZAK;
        rrHasil.semenZakBulat = Volume.zakBulat(semenTot);
        s.put(rr, 1, Cell.formulaText(
                "\"Pembulatan semen: \"&TEXT($D$" + hasilSemen
                        + ",\"#,##0.0\")&\" kg / 50 kg = \"&TEXT($D$" + hasilSemen
                        + "/50,\"0.000\")&\" zak, dibulatkan ke atas menjadi \""
                        + "&$D$" + hasilZak + "&\" zak.\"",
                Volume.semenRoundingLine(rrHasil), st.formulaText()));
        s.merge(rr, 1, rr, 11);
        s.rowHeights.put(rr, 30.0);
        return s;
    }

    private static double rawLen(Model.Project p, String side, Model.WorkType type) {
        return type == null ? 0 : rawSegmentSum(p, side, type.id);
    }

    private static double usedXl(double auto, Double override) {
        return override == null ? auto : Math.max(0, override);
    }

    private static void sectionRow(Sheet s, Styles st, int row, String title) {
        s.put(row, 1, Cell.text(title, st.label()));
        s.merge(row, 1, row, 11);
    }

    private static void settingText(Sheet s, Styles st, int row, String label,
                                    String value, String note) {
        s.put(row, 1, Cell.text(label, st.label()));
        s.merge(row, 1, row, 3);
        s.put(row, 4, Cell.text(value, st.input()));
        s.merge(row, 4, row, 6);
        if (note != null && !note.isEmpty()) {
            s.put(row, 7, Cell.text(note, st.note()));
            s.merge(row, 7, row, 11);
        }
    }

    private static void settingNum(Sheet s, Styles st, int row, String label,
                                   double value, String note) {
        s.put(row, 1, Cell.text(label, st.label()));
        s.merge(row, 1, row, 3);
        s.put(row, 4, Cell.num(value, st.inputNum3()));
        if (note != null && !note.isEmpty()) {
            s.put(row, 7, Cell.text(note, st.note()));
            s.merge(row, 7, row, 11);
        }
    }

    private static void lengthRow(Sheet s, Styles st, int row, String label,
                                  int jenisRow, String rekapCol,
                                  double autoCached, Double override) {
        s.put(row, 1, Cell.text(label, st.label()));
        s.merge(row, 1, row, 3);
        s.put(row, 4, Cell.formula(
                "IFERROR(INDEX(" + sheetRef("Rekap") + "!$" + rekapCol + ":$" + rekapCol
                        + ",MATCH($D$" + jenisRow + "," + sheetRef("Rekap") + "!$B:$B,0)),0)",
                autoCached, st.formula()));
        s.put(row, 5, override == null ? Cell.blank(st.inputNum())
                : Cell.num(override, st.inputNum()));
        s.put(row, 6, Cell.formula("IF(E" + row + "=\"\",D" + row + ",E" + row + ")",
                usedXl(autoCached, override), st.formula()));
        s.put(row, 7, Cell.text("Otomatis dari Rekap; override kosong = otomatis.", st.note()));
        s.merge(row, 7, row, 11);
    }

    private static void valueRow(Sheet s, Styles st, int row, String label,
                                 String formula, double cached, String note) {
        s.put(row, 1, Cell.text(label, st.label()));
        s.merge(row, 1, row, 3);
        s.put(row, 4, Cell.formula(formula, cached, st.formula3()));
        if (note != null && !note.isEmpty()) {
            s.put(row, 7, Cell.text(note, st.note()));
            s.merge(row, 7, row, 11);
        }
    }

    private static void resultRow(Sheet s, Styles st, int row, String label,
                                  String formulaLeft, String formulaRight,
                                  double cachedLeft, double cachedRight, String note) {
        s.put(row, 1, Cell.text(label, st.label()));
        s.merge(row, 1, row, 3);
        s.put(row, 4, Cell.formula(formulaLeft, cachedLeft, st.formula3()));
        s.put(row, 5, Cell.formula(formulaRight, cachedRight, st.formula3()));
        s.put(row, 6, Cell.formula("D" + row + "+E" + row,
                cachedLeft + cachedRight, st.formula3()));
        s.put(row, 7, Cell.text(note, st.note()));
        s.merge(row, 7, row, 11);
    }

    // ---------- Sheet Sisa & Celah ----------
    private static Sheet sheetSisa(Model.Project p, Styles st) {
        Sheet s = new Sheet(sheetName("Sisa & Celah"));
        s.colWidths = new double[]{22, 12, 24, 30, 15, 15, 14, 26, 34};
        s.freezeRow = 4;
        s.printTitleRows = 3;
        titleBlock(s, st, "SISA / CELAH & PENGECUALIAN",
                "Daftar celah dari aplikasi saat ekspor (catatan; daftar ini tidak "
                        + "terbentuk ulang otomatis dari Segmen — batas rumus Excel). "
                        + "Panjang + Rentang STA HIJAU berumus. Total sisa per sisi+jenis "
                        + "yang hidup ada di Rekap (Belum/Sisa). Baris kosong KUNING di "
                        + "bawah siap catatan manual berumus.", 9);
        headerRow(s, st, 3, "Status", "Sisi", "Jenis / Alasan", "Berlaku untuk",
                "STA awal (m)", "STA akhir (m)", "Panjang (m)\n(rumus)",
                "Rentang STA (rumus)", "Catatan");
        int r = 4;
        for (String side : new String[]{Logic.SIDE_LEFT, Logic.SIDE_RIGHT}) {
            for (Model.WorkType t : p.types) {
                List<Logic.Interval> gaps = Logic.gaps(p.staStart, p.staEnd,
                        p.segmentIntervals(side, t.id), p.exclusionIntervals(side, t.id));
                for (Logic.Interval gap : gaps) {
                    boolean marked = p.isGapMarked(side, t.id, gap);
                    s.put(r, 1, Cell.text(marked ? "Belum dikerjakan" : "Belum diisi / cek",
                            marked ? st.warn() : st.cell()));
                    s.put(r, 2, Cell.text(Logic.sideLabel(side), st.center()));
                    s.put(r, 3, Cell.text(t.name, st.typeName(t.color)));
                    s.put(r, 4, Cell.text(t.name + " saja", st.cell()));
                    putStaPair(s, st, r, gap.start, gap.end);
                    r++;
                }
            }
        }
        for (Model.Exclusion e : Model.sortedExclusions(p)) {
            s.put(r, 1, Cell.text("Pengecualian", st.cell()));
            for (String side : Logic.expandSides(e.side)) {
                s.put(r, 2, Cell.text(Logic.sideLabel(side), st.center()));
                s.put(r, 3, Cell.text(e.reason, st.cell()));
                s.put(r, 4, Cell.text(Model.exclusionScopeLabel(p, e), st.cell()));
                putStaPair(s, st, r, e.start, e.end);
                s.put(r, 9, Cell.text(e.note, st.cell()));
                r++;
            }
        }
        int snapLast = r - 1;
        if (r == 4) {
            s.put(r, 1, Cell.text("Tidak ada sisa/pengecualian saat ekspor.", st.note()));
            s.merge(r, 1, r, 9);
            snapLast = r;
            r++;
        }
        // Baris catatan manual kosong berumus (kuning isi, hijau hasil).
        int manHead = r + 1;
        s.put(manHead, 1, Cell.text("Catatan manual tambahan (isi sel kuning; "
                + "panjang + rentang STA terhitung rumus)", st.label()));
        s.merge(manHead, 1, manHead, 9);
        int manFirst = manHead + 1;
        int manRows = 10;
        for (int i = 0; i < manRows; i++) {
            int mr = manFirst + i;
            s.put(mr, 1, Cell.blank(st.input()));
            s.put(mr, 2, Cell.blank(st.input()));
            s.put(mr, 3, Cell.blank(st.input()));
            s.put(mr, 4, Cell.blank(st.input()));
            s.put(mr, 5, Cell.blank(st.inputNum()));
            s.put(mr, 6, Cell.blank(st.inputNum()));
            s.put(mr, 7, Cell.formula(
                    "IF(OR(E" + mr + "=\"\",F" + mr + "=\"\"),0,MAX(0,F" + mr + "-E" + mr + "))",
                    0, st.formulaHideZero()));
            s.put(mr, 8, Cell.formulaText(
                    "IF(OR(E" + mr + "=\"\",F" + mr + "=\"\"),\"\",\"STA \"&" + staExpr("E" + mr)
                            + "&\" - STA \"&" + staExpr("F" + mr)
                            + "&\" (\"&TEXT(G" + mr + ",\"#,##0.##\")&\" m)\")",
                    "", st.formulaText()));
            s.put(mr, 9, Cell.blank(st.input()));
        }
        int manLast = manFirst + manRows - 1;
        s.validations.add(new String[]{"A" + manFirst + ":A" + manLast,
                "\"Belum dikerjakan,Belum diisi / cek,Pengecualian\""});
        s.validations.add(new String[]{"B" + manFirst + ":B" + manLast,
                "\"Kiri,Kanan\""});
        StringBuilder sisaTypes = new StringBuilder("\"");
        for (int i = 0; i < p.types.size(); i++) {
            if (i > 0) sisaTypes.append(",");
            sisaTypes.append(p.types.get(i).name.replace("\"", ""));
        }
        sisaTypes.append("\"");
        s.validations.add(new String[]{"C" + manFirst + ":C" + manLast,
                sisaTypes.toString()});
        int totRow = manLast + 2;
        double sisaTotal = 0;
        for (String side : new String[]{Logic.SIDE_LEFT, Logic.SIDE_RIGHT})
            for (Model.WorkType t : p.types)
                for (Logic.Interval gap : Logic.gaps(p.staStart, p.staEnd,
                        p.segmentIntervals(side, t.id), p.exclusionIntervals(side, t.id)))
                    sisaTotal += Math.max(0, gap.end - gap.start);
        s.put(totRow, 1, Cell.text("Total panjang sisa/celah di daftar ini (rumus)",
                st.label()));
        s.merge(totRow, 1, totRow, 6);
        s.put(totRow, 7, Cell.formula(
                "SUMIF(A$4:A$" + manLast + ",\"Belum*\",G$4:G$" + manLast + ")",
                sisaTotal, st.formula()));
        s.put(totRow, 8, Cell.text("m (catatan daftar; sisa resmi per jenis di Rekap)",
                st.note()));
        s.merge(totRow, 8, totRow, 9);
        s.autoFilter = "A3:I" + snapLast;
        return s;
    }

    private static void putStaPair(Sheet s, Styles st, int r, double start, double end) {
        // Snapshot ekspor (bukan input): putih; hasil panjang/rentang hijau rumus.
        s.put(r, 5, Cell.num(start, st.center()));
        s.put(r, 6, Cell.num(end, st.center()));
        s.put(r, 7, Cell.formula("MAX(0,F" + r + "-E" + r + ")",
                Math.max(0, end - start), st.formula()));
        // Rentang lengkap: STA awal – STA akhir (jarak m)
        String range = "\"STA \"&" + staExpr("E" + r) + "&\" - STA \"&" + staExpr("F" + r)
                + "&\" (\"&TEXT(G" + r + ",\"#,##0.##\")&\" m)\"";
        s.put(r, 8, Cell.formulaText(range,
                Logic.formatStaRangeFull(start, end), st.formulaText()));
    }

    private static String staExpr(String ref) {
        String a = "ABS(" + ref + ")";
        return "(IF(" + ref + "<0,\"-\",\"\")&INT(" + a + "/1000)&\"+\""
                + "&TEXT(INT(MOD(" + a + ",1000)),\"000\")"
                + "&IF(ROUND(MOD(" + a + ",1),3)=0,\"\",\",\""
                + "&SUBSTITUTE(TEXT(ROUND(MOD(" + a + ",1),3),\"0.###\"),\"0.\",\"\")))";
    }

    // ---------- Sheet Legenda & Warna ----------
    private static Sheet sheetLegenda(Model.Project p, Styles st) {
        Sheet s = new Sheet(sheetName("Legenda & Warna"));
        s.colWidths = new double[]{14, 34, 16, 58};
        s.freezeRow = 4;
        titleBlock(s, st, "LEGENDA & WARNA",
                "Referensi warna strip map. Nama jenis HIJAU berumus dari Rekap "
                        + "(ganti nama di Rekap + Segmen + Pengecualian + Volume agar "
                        + "tetap sama). Warna/hex hanya bisa diganti di aplikasi.", 4);
        headerRow(s, st, 3, "Warna", "Jenis / Status", "Kode hex", "Keterangan");
        int r = 4;
        for (int ti = 0; ti < p.types.size(); ti++) {
            Model.WorkType t = p.types.get(ti);
            s.put(r, 1, Cell.blank(st.swatch(t.color)));
            // Baris jenis tabel Total m Lari di Rekap mulai baris 7.
            s.put(r, 2, Cell.formulaText(sheetRef("Rekap") + "!B" + (7 + ti), t.name,
                    st.formulaText()));
            s.put(r, 3, Cell.text(Logic.toHexColor(t.color), st.center()));
            s.put(r, 4, Cell.text("Jenis pekerjaan; warna bisa diganti di aplikasi "
                    + "(Pengaturan Warna).", st.cell()));
            s.rowHeights.put(r, 20.0);
            r++;
        }
        String[][] status = {
                {"Belum dikerjakan", Logic.toHexColor(p.colorUnfinished),
                        "Celah yang ditandai belum dikerjakan (arsir merah)."},
                {"Pengecualian (jalan umum dll)", Logic.toHexColor(p.colorExclusion),
                        "Bukan pekerjaan; hanya pada jenis yang dicentang."},
                {"Belum diisi", Logic.toHexColor(p.colorUnfilled),
                        "Celah yang belum dikonfirmasi (putih garis putus-putus)."},
        };
        int[] statusColors = {p.colorUnfinished, p.colorExclusion, p.colorUnfilled};
        int[] statusAlphas = {60, Model.EXCLUSION_FILL_ALPHA, 0};
        for (int i = 0; i < status.length; i++) {
            s.put(r, 1, Cell.blank(statusAlphas[i] == 0
                    ? st.swatch(0xFFFFFFFF)
                    : st.swatchTint(statusColors[i], statusAlphas[i])));
            s.put(r, 2, Cell.text(status[i][0], st.cell()));
            s.put(r, 3, Cell.text(status[i][1], st.center()));
            s.put(r, 4, Cell.text(status[i][2], st.cell()));
            s.rowHeights.put(r, 20.0);
            r++;
        }
        s.put(r + 1, 1, Cell.text("Jumlah jenis pekerjaan (rumus)", st.label()));
        s.merge(r + 1, 1, r + 1, 2);
        s.put(r + 1, 3, Cell.formula("COUNTA(B$4:B$" + (3 + p.types.size()) + ")",
                p.types.size(), st.formula()));
        return s;
    }

    // ---------- Sheet Petunjuk ----------
    private static Sheet sheetPetunjuk(Model.Project p, Styles st) {
        Sheet s = new Sheet(sheetName("Petunjuk"));
        s.colWidths = new double[]{110};
        titleBlock(s, st, "PETUNJUK EDIT MANUAL DI EXCEL",
                "File ini dibuat otomatis dari aplikasi Monitoring Pekerjaan Irigasi Tersier dan bisa "
                        + "dilanjutkan manual di Excel/WPS bila HP mati.", 1);
        String[] lines = {
                "1. Sel KUNING = isian manual, tinggal isi menyesuaikan lapangan. "
                        + "Sel HIJAU = rumus hidup, berubah otomatis — JANGAN DITIMPA. "
                        + "Semua sheet (Lokasi, Segmen, Pengecualian, Strip Map, Rekap, Volume, "
                        + "Sisa & Celah, Legenda) mengikuti aturan ini; baris kosong "
                        + "berumus sudah disiapkan untuk tambah data.",
                "2. Sheet Lokasi: ubah CPCL (m) dan STA awal (m) di sel kuning. STA akhir, "
                        + "target kiri/kanan, dan total m lari terhitung rumus. "
                        + "CPCL = panjang saluran satu sisi; total m lari = 2 × CPCL.",
                "3. Sheet Segmen: tambah/ubah baris segmen (Sisi, Jenis, STA awal (m), "
                        + "STA akhir (m), Tanggal Update, Catatan). Panjang dan teks STA "
                        + "terhitung rumus. Baris kosong berumus sudah disiapkan di bawah; "
                        + "Sisi/Jenis bisa dipilih dari daftar turun.",
                "4. STA ditulis meter mutlak: STA 0+000 = 0, STA 0+075 = 75, "
                        + "STA 0+010,5 = 10.5, STA 1+250 = 1250. Kolom teks STA menampilkan "
                        + "bentuk 0+075 secara otomatis.",
                "5. Sheet Pengecualian: jalan umum/eksisting lama/dll. Kolom "
                        + "\"Berlaku untuk jenis\" isi \"Semua jenis pekerjaan\" atau nama jenis "
                        + "dipisah titik koma (mis. Galian Tanah; Pasangan Batu). Kolom penanda "
                        + "\"Kena: ...\" di kanan terhitung rumus dan dipakai Rekap.",
                "6. Sheet Strip Map: pita berwarna per 5 m untuk Kiri/Kanan tiap jenis. "
                        + "Warnanya langsung terlihat dan berumus dari Segmen/Pengecualian; "
                        + "ubah STA segmen/pengecualian, warna ikut berubah. Merah = celah "
                        + "di antara segmen, abu gelap = pengecualian, abu terang = belum diisi.",
                "7. Sheet Rekap: semua angka rumus hidup. Selesai = SUMIFS panjang segmen "
                        + "per sisi+jenis (Keduanya masuk kiri dan kanan). Pengecualian = "
                        + "SUMPRODUCT panjang pengecualian yang mengenai jenis itu. "
                        + "Target bersih = 2 × CPCL − pengecualian kiri − kanan. "
                        + "Sisa = target bersih − selesai. Progres = selesai ÷ target bersih.",
                "8. PENTING — beda Excel vs aplikasi: rumus Excel menjumlah panjang segmen, "
                        + "jadi segmen TUMPANG TINDIH sisi+jenis sama terhitung dobel di Excel, "
                        + "sedangkan di aplikasi digabung (tidak dobel). Kolom Peringatan di "
                        + "sheet Segmen menandai tumpang tindih. Bagian segmen di luar rentang "
                        + "STA dan bagian yang menabrak pengecualian juga tidak dipotong rumus "
                        + "Excel; di aplikasi dipotong dari rekap. Samakan datanya agar angka "
                        + "Excel dan aplikasi sama.",
                "9. Sheet Sisa & Celah: daftar celah saat ekspor adalah catatan "
                        + "(rumus Excel tidak membentuk ulang daftar celah dari Segmen); "
                        + "panjang/rentang/total daftar berumus, dan baris kuning kosong "
                        + "siap catatan manual. Total sisa per sisi+jenis yang hidup ada "
                        + "di Rekap. Perbarui daftar dari aplikasi bila pekerjaan berubah.",
                "10. Mode strip map Per Tanggal Update / Keseluruhan (kumulatif) ada di "
                        + "sheet Lokasi. Kumulatif hanya menggabungkan gambar segmen yang "
                        + "nyambung di aplikasi; data segmen di Excel tetap per segmen asli "
                        + "beserta tanggal updatenya.",
                "11. Sheet Volume: titik ukur STA diisi di sel kuning (kolom B cukup "
                        + "angka STA mis. 0+025, kolom L menampilkan STA otomatis "
                        + "berumus, kolom M label tahap Pasangan Batu/Plesteran/Acian "
                        + "keterangan saja, "
                        + "tanggal, a1/a2 lebar atas pasangan, b1/b2 lebar bawah pasangan, "
                        + "H, t, B1 bukaan atas saluran dan B2 dasar saluran tercatat "
                        + "opsional). Baris kosong "
                        + "berumus siap untuk titik berikutnya. Rata-rata AVERAGE dari "
                        + "semua titik, panjang otomatis dari Rekap (override manual per "
                        + "sisi bila mau), volume kiri/kanan/total, dan material terpakai "
                        + "semua rumus hidup — edit dimensi, hasil langsung berubah. "
                        + "Tinggi plesteran/acian dipilih terpisah: H saja / H + t / Manual. "
                        + "Lebar atas plester/acian selalu rata a1/a2; B1/B2 tidak dipakai "
                        + "hitungan volume, plesteran, acian, maupun material.",
                "12. Volume hanya volume terpasang (tanpa material masuk/sisa). "
                        + "Koefisien material sel KUNING di sheet Volume bisa diedit dan "
                        + "material langsung berubah; " + Volume.SOURCE,
                "13. Ganti nama jenis pekerjaan harus sama persis di Rekap, Segmen, "
                        + "Pengecualian (Berlaku untuk jenis), dan Pengaturan Volume, "
                        + "karena rumus mencocokkan nama. Pilihan Sisi/Jenis/tinggi "
                        + "plester-acian (H saja / H + t / Manual) tersedia sebagai "
                        + "daftar turun di sel kuningnya.",
                "14. Cetak: tiap sheet sudah landscape, fit-to-page, judul berulang, "
                        + "dan nomor halaman di kaki. Simpan salinan sebelum mengedit besar.",
        };
        int r = 4;
        for (String line : lines) {
            s.put(r, 1, Cell.text(line, st.cell()));
            s.rowHeights.put(r, 42.0);
            r++;
        }
        return s;
    }
}
