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
 * bila HP mati: sheet Lokasi / Segmen / Pengecualian / Rekap /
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
            "Lokasi", "Segmen", "Pengecualian", "Rekap",
            "Sisa & Celah", "Legenda & Warna", "Petunjuk"};

    private static final int SEG_HEADER_ROW = 3;
    private static final int SEG_FIRST_ROW = 4;
    private static final int SEG_EXTRA_ROWS = 30;
    private static final int EXC_HEADER_ROW = 3;
    private static final int EXC_FIRST_ROW = 4;
    private static final int EXC_EXTRA_ROWS = 20;
    private static final int LOK_CPCL_ROW = 9;
    private static final int LOK_STA_AWAL_ROW = 10;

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
        String autoFilter = null;
        int printTitleRows = 0;     // ulangi baris 1..n saat cetak
        final List<String[]> validations = new ArrayList<>(); // range, formula1
        final List<String> dataBars = new ArrayList<>();      // range persen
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
        return "IF(" + cellRef + "=\"\",\"\",INT(" + cellRef + "/1000)&\"+\"&TEXT(INT(MOD("
                + cellRef + ",1000)),\"000\")&IF(ROUND(MOD(" + cellRef
                + ",1),3)=0,\"\",\",\"&SUBSTITUTE(TEXT(ROUND(MOD(" + cellRef
                + ",1),3),\"0.###\"),\"0.\",\"\")))";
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
    public static byte[] build(Model.Project p, String label, boolean cumulative)
            throws IOException {
        Styles st = new Styles();
        List<Sheet> sheets = new ArrayList<>();
        sheets.add(sheetLokasi(p, Model.exportTitle(p), cumulative, st));
        sheets.add(sheetSegmen(p, st));
        sheets.add(sheetPengecualian(p, st));
        sheets.add(sheetRekap(p, Model.exportTitle(p), st));
        sheets.add(sheetSisa(p, st));
        sheets.add(sheetLegenda(p, st));
        sheets.add(sheetPetunjuk(p, st));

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
        if (s.freezeRow > 1)
            sb.append("<pane ySplit=\"").append(s.freezeRow - 1)
                    .append("\" topLeftCell=\"A").append(s.freezeRow)
                    .append("\" activePane=\"bottomLeft\" state=\"frozen\"/>")
                    .append("<selection pane=\"bottomLeft\" activeCell=\"A")
                    .append(s.freezeRow).append("\" sqref=\"A").append(s.freezeRow)
                    .append("\"/>");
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
        Sheet s = new Sheet("Lokasi");
        s.colWidths = new double[]{24, 42, 62};
        s.freezeRow = 3;
        titleBlock(s, st, "LOKASI PEKERJAAN — " + label,
                "Sel kuning pucat = isian manual. Sel hijau pucat = rumus, berubah otomatis. "
                        + "Ubah CPCL di sini, rekap ikut berubah.", 3);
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
        s.put(mode + 1, 1, Cell.text("Sumber data", st.label()));
        s.put(mode + 1, 2, Cell.text("Ekspor dari aplikasi Monitoring Pekerjaan Irigasi Tersier. "
                + "File ini bisa diedit dan dilanjutkan manual di Excel.", st.note()));
        s.merge(mode + 1, 2, mode + 1, 3);
        return s;
    }

    // ---------- Sheet Segmen ----------
    private static Sheet sheetSegmen(Model.Project p, Styles st) {
        Sheet s = new Sheet("Segmen");
        s.colWidths = new double[]{6, 12, 20, 15, 15, 14, 15, 34, 14, 14, 30};
        s.freezeRow = SEG_FIRST_ROW;
        s.printTitleRows = SEG_HEADER_ROW;
        titleBlock(s, st, "SEGMEN PEKERJAAN",
                "Isi/ubah Sisi, Jenis, STA awal (m), STA akhir (m), Tanggal, Catatan. "
                        + "Panjang terhitung rumus. Baris kosong di bawah siap diisi manual. "
                        + "STA dalam meter mutlak (0+075 = 75).", 11);
        headerRow(s, st, SEG_HEADER_ROW, "No", "Sisi", "Jenis",
                "STA awal (m)", "STA akhir (m)", "Panjang (m)\n(rumus)",
                "Tanggal Update", "Catatan", "STA awal\n(rumus)", "STA akhir\n(rumus)",
                "Peringatan");
        int lastRow = SEG_FIRST_ROW + p.segments.size() + SEG_EXTRA_ROWS - 1;
        for (int i = 0; i < p.segments.size() + SEG_EXTRA_ROWS; i++) {
            int r = SEG_FIRST_ROW + i;
            Model.Segment seg = i < p.segments.size() ? p.segments.get(i) : null;
            int rowStyle = i % 2 == 0 ? st.cell() : st.cellAlt();
            s.put(r, 1, Cell.num(i + 1, st.center()));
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
                    s.put(r, c, Cell.blank(c == 4 || c == 5 ? st.inputNum() : st.input()));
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
            if (seg == null) s.put(r, 1, Cell.blank(st.center()));
            else s.rows.get(r).put(1, Cell.num(i + 1, st.center()));
            // Gaya baris bergantian untuk sel non-input kosong.
            if (seg == null) s.put(r, 1, Cell.blank(rowStyle));
        }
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
        Sheet s = new Sheet("Pengecualian");
        int flagFirstCol = 12; // L (K = Rentang STA rumus)
        double[] widths = new double[flagFirstCol - 1 + p.types.size()];
        double[] base = {6, 24, 12, 34, 15, 15, 14, 34, 14, 14, 32};
        System.arraycopy(base, 0, widths, 0, base.length);
        for (int i = base.length; i < widths.length; i++) widths[i] = 15;
        s.colWidths = widths;
        s.freezeRow = EXC_FIRST_ROW;
        s.printTitleRows = EXC_HEADER_ROW;
        titleBlock(s, st, "PENGECUALIAN (BUKAN PEKERJAAN)",
                "Jalan umum / eksisting lama / dll. Kolom \"Berlaku untuk jenis\" diisi "
                        + "\"Semua jenis pekerjaan\" atau nama jenis dipisah titik koma, "
                        + "mis. Galian Tanah; Pasangan Batu. Kolom penanda per jenis di kanan "
                        + "terhitung rumus dari kolom itu dan dipakai Rekap.", widths.length);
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
            if (e != null) {
                s.put(r, 1, Cell.num(i + 1, st.center()));
                s.put(r, 2, Cell.text(e.reason, st.input()));
                s.put(r, 3, Cell.text(Logic.sideLabel(e.side), st.input()));
                s.put(r, 4, Cell.text(scopeText(p, e), st.input()));
                s.put(r, 5, Cell.num(e.start, st.inputNum()));
                s.put(r, 6, Cell.num(e.end, st.inputNum()));
                s.put(r, 8, Cell.text(e.note, st.input()));
            } else {
                s.put(r, 1, Cell.num(i + 1, st.center()));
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
        return s;
    }

    private static String scopeText(Model.Project p, Model.Exclusion e) {
        if (e.appliesToAll(p)) return "Semua jenis pekerjaan";
        List<String> names = new ArrayList<>();
        for (Model.WorkType t : p.types) if (e.typeIds.contains(t.id)) names.add(t.name);
        return names.isEmpty() ? "Semua jenis pekerjaan" : String.join("; ", names);
    }

    // ---------- Sheet Rekap ----------
    private static Sheet sheetRekap(Model.Project p, String label, Styles st) {
        Sheet s = new Sheet("Rekap");
        s.colWidths = new double[]{9, 22, 16, 16, 17, 17, 17, 18, 15, 13};
        s.freezeRow = 3;
        s.printTitleRows = 2;
        double cpcl = p.effectiveCpcl();
        titleBlock(s, st, "REKAP — " + label,
                Model.locationHeader(p).trim().replace("\n", "  ")
                        + "  |  Semua angka di sheet ini rumus hidup dari sheet Lokasi, "
                        + "Segmen, dan Pengecualian.", 10);
        int excLast = EXC_FIRST_ROW + p.exclusions.size() + EXC_EXTRA_ROWS - 1;
        int flagFirstCol = 12;

        // Tabel Total m Lari
        int r = 4;
        s.put(r, 1, Cell.text("Total m Lari (Kiri + Kanan)", st.label()));
        s.merge(r, 1, r, 10);
        s.put(r + 1, 1, Cell.text("CPCL " + Logic.formatMeters(cpcl)
                + " • target kiri " + Logic.formatMeters(cpcl)
                + " • target kanan " + Logic.formatMeters(cpcl)
                + " • Total target kotor " + Logic.formatNumberId(p.totalMLari())
                + " m lari", st.note()));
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
            s.put(row, 8, Cell.formula("MAX(0,2*Lokasi!$B$" + LOK_CPCL_ROW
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
                s.put(row, 6, Cell.formula("MAX(0,Lokasi!$B$" + LOK_CPCL_ROW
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
        return "SUMIFS(Segmen!$F:$F,Segmen!$C:$C,$B" + row + ",Segmen!$B:$B,\"" + side
                + "\")+SUMIFS(Segmen!$F:$F,Segmen!$C:$C,$B" + row
                + ",Segmen!$B:$B,\"Keduanya\")";
    }

    private static String excFormula(String flagCol, int excLast, String side) {
        return "SUMPRODUCT((((Pengecualian!$C$" + EXC_FIRST_ROW + ":$C$" + excLast
                + "=\"" + side + "\")+(Pengecualian!$C$" + EXC_FIRST_ROW + ":$C$" + excLast
                + "=\"Keduanya\"))>0)*Pengecualian!" + flagCol + "$" + EXC_FIRST_ROW
                + ":" + flagCol + "$" + excLast + "*Pengecualian!$G$" + EXC_FIRST_ROW
                + ":$G$" + excLast + ")";
    }

    // ---------- Sheet Sisa & Celah ----------
    private static Sheet sheetSisa(Model.Project p, Styles st) {
        Sheet s = new Sheet("Sisa & Celah");
        s.colWidths = new double[]{22, 12, 24, 30, 15, 15, 14, 26, 34};
        s.freezeRow = 4;
        s.printTitleRows = 3;
        titleBlock(s, st, "SISA / CELAH & PENGECUALIAN",
                "Daftar dari aplikasi saat ekspor. Panjang terhitung rumus dari STA (m). "
                        + "Baris ini catatan; mengubahnya tidak mengubah Rekap "
                        + "(Rekap hidup dari sheet Segmen + Pengecualian).", 9);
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
        if (r == 4) {
            s.put(r, 1, Cell.text("Tidak ada sisa/pengecualian.", st.note()));
            s.merge(r, 1, r, 9);
        } else {
            s.autoFilter = "A3:I" + (r - 1);
        }
        return s;
    }

    private static void putStaPair(Sheet s, Styles st, int r, double start, double end) {
        s.put(r, 5, Cell.num(start, st.inputNum()));
        s.put(r, 6, Cell.num(end, st.inputNum()));
        s.put(r, 7, Cell.formula("MAX(0,F" + r + "-E" + r + ")",
                Math.max(0, end - start), st.formula()));
        // Rentang lengkap: STA awal – STA akhir (jarak m)
        String range = "\"STA \"&" + staExpr("E" + r) + "&\" - STA \"&" + staExpr("F" + r)
                + "&\" (\"&TEXT(G" + r + ",\"#,##0.##\")&\" m)\"";
        s.put(r, 8, Cell.formulaText(range,
                Logic.formatStaRangeFull(start, end), st.formulaText()));
    }

    private static String staExpr(String ref) {
        return "(INT(" + ref + "/1000)&\"+\"&TEXT(INT(MOD(" + ref
                + ",1000)),\"000\")&IF(ROUND(MOD(" + ref
                + ",1),3)=0,\"\",\",\"&SUBSTITUTE(TEXT(ROUND(MOD(" + ref
                + ",1),3),\"0.###\"),\"0.\",\"\")))";
    }

    // ---------- Sheet Legenda & Warna ----------
    private static Sheet sheetLegenda(Model.Project p, Styles st) {
        Sheet s = new Sheet("Legenda & Warna");
        s.colWidths = new double[]{14, 34, 16, 58};
        s.freezeRow = 4;
        titleBlock(s, st, "LEGENDA & WARNA",
                "Warna tiap jenis pekerjaan dan status, sama seperti strip map di aplikasi.", 4);
        headerRow(s, st, 3, "Warna", "Jenis / Status", "Kode hex", "Keterangan");
        int r = 4;
        for (Model.WorkType t : p.types) {
            s.put(r, 1, Cell.blank(st.swatch(t.color)));
            s.put(r, 2, Cell.text(t.name, st.typeName(t.color)));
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
        for (int i = 0; i < status.length; i++) {
            s.put(r, 1, Cell.blank(st.swatch(statusColors[i])));
            s.put(r, 2, Cell.text(status[i][0], st.cell()));
            s.put(r, 3, Cell.text(status[i][1], st.center()));
            s.put(r, 4, Cell.text(status[i][2], st.cell()));
            s.rowHeights.put(r, 20.0);
            r++;
        }
        return s;
    }

    // ---------- Sheet Petunjuk ----------
    private static Sheet sheetPetunjuk(Model.Project p, Styles st) {
        Sheet s = new Sheet("Petunjuk");
        s.colWidths = new double[]{110};
        titleBlock(s, st, "PETUNJUK EDIT MANUAL DI EXCEL",
                "File ini dibuat otomatis dari aplikasi Monitoring Pekerjaan Irigasi Tersier dan bisa "
                        + "dilanjutkan manual di Excel/WPS bila HP mati.", 1);
        String[] lines = {
                "1. Sel KUNING PUCAT = isian manual. Sel HIJAU PUCAT = rumus, berubah "
                        + "otomatis — jangan ditimpa kecuali memang mau mengunci angka manual.",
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
                "6. Sheet Rekap: semua angka rumus hidup. Selesai = SUMIFS panjang segmen "
                        + "per sisi+jenis (Keduanya masuk kiri dan kanan). Pengecualian = "
                        + "SUMPRODUCT panjang pengecualian yang mengenai jenis itu. "
                        + "Target bersih = 2 × CPCL − pengecualian kiri − kanan. "
                        + "Sisa = target bersih − selesai. Progres = selesai ÷ target bersih.",
                "7. PENTING — beda Excel vs aplikasi: rumus Excel menjumlah panjang segmen, "
                        + "jadi segmen TUMPANG TINDIH sisi+jenis sama terhitung dobel di Excel, "
                        + "sedangkan di aplikasi digabung (tidak dobel). Kolom Peringatan di "
                        + "sheet Segmen menandai tumpang tindih. Bagian segmen di luar rentang "
                        + "STA dan bagian yang menabrak pengecualian juga tidak dipotong rumus "
                        + "Excel; di aplikasi dipotong dari rekap. Samakan datanya agar angka "
                        + "Excel dan aplikasi sama.",
                "8. Sheet Sisa & Celah: daftar belum dikerjakan/belum diisi dan "
                        + "pengecualian saat ekspor. Ini catatan; mengubahnya tidak mengubah "
                        + "Rekap. Perbarui dari aplikasi bila pekerjaan berubah.",
                "9. Mode strip map Per Tanggal Update / Keseluruhan (kumulatif) ada di "
                        + "sheet Lokasi. Kumulatif hanya menggabungkan gambar segmen yang "
                        + "nyambung di aplikasi; data segmen di Excel tetap per segmen asli "
                        + "beserta tanggal updatenya.",
                "10. Cetak: tiap sheet sudah landscape, fit-to-page, judul berulang, "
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
