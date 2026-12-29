package id.nexcore.stripmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Volume terpasang (v2.6 HASIL AKHIR material: batu, pasir, semen zak
 * dibulatkan ke atas, plesteran, acian; hitungan sama sejak v2.3), logika murni tanpa Android.
 *
 * Titik ukur STA ditambah bertahap dan DIGABUNG dengan titik lama:
 * rata-rata tiap dimensi dihitung dari SEMUA titik yang ada, jadi
 * menambah/mengedit/menghapus titik langsung mengubah rata-rata dan
 * volume. Hanya volume terpasang yang dihitung — tanpa material
 * masuk / sisa stok.
 *
 * Pasangan batu (m³): kiri = (rata a1 + rata b1)/2 x (rata H + rata t)
 * x panjang pasangan kiri; kanan memakai a2/b2. Panjang otomatis dari
 * segmen jenis Pasangan Batu per sisi (digabung, pengecualian yang
 * mengenai jenis itu mengurangi, dipotong rentang STA seperti rekap),
 * bisa dioverride manual per sisi.
 *
 * Plesteran & acian (m², hanya dalam + atas): lebar sisi = tinggi
 * terpilih + lebar atas pasangan rata-rata sisi itu, selalu rata a1
 * (kiri) / rata a2 (kanan). Tinggi dipilih terpisah untuk plesteran
 * dan acian: H saja (default), H + t, atau manual.
 * B1 (lebar bukaan atas saluran) dan B2 (lebar dasar saluran) hanya
 * dimensi tercatat opsional: tersimpan, dirata-rata, dan ditampilkan,
 * TIDAK dipakai hitungan volume/plesteran/acian/material.
 *
 * Material terpakai dari koefisien AHSP Kementerian PUPR / SNI:
 * pasangan batu 1:4 per m³, plesteran 1:3 tebal 1,5 cm per m²,
 * acian per m².
 */
public final class Volume {
    private Volume() {}

    // Jenis bawaan yang dicari untuk panjang otomatis.
    public static final long TYPE_PASANGAN_ID = 2;
    public static final long TYPE_PLESTER_ID = 3;
    public static final long TYPE_ACIAN_ID = 4;
    public static final String TYPE_PASANGAN_NAME = "Pasangan Batu";
    public static final String TYPE_PLESTER_NAME = "Plesteran";
    public static final String TYPE_ACIAN_NAME = "Acian";

    // Koefisien material terpakai (AHSP Kementerian PUPR / SNI).
    public static final double KOEF_BATU_PER_M3 = 1.200;        // m³ batu / m³ pasangan 1:4
    public static final double KOEF_SEMEN_PASANGAN = 163.0;     // kg / m³ pasangan 1:4
    public static final double KOEF_PASIR_PASANGAN = 0.520;     // m³ / m³ pasangan 1:4
    public static final double KOEF_SEMEN_PLESTER = 7.776;      // kg / m² plester 1:3, 1,5 cm
    public static final double KOEF_PASIR_PLESTER = 0.023;      // m³ / m² plester 1:3, 1,5 cm
    public static final double KOEF_SEMEN_ACIAN = 3.25;         // kg / m² acian
    public static final double KG_PER_ZAK = 50.0;

    public static final String SOURCE =
            "Sumber koefisien: AHSP Kementerian PUPR / SNI "
            + "(pasangan batu 1:4, plesteran 1:3 tebal 1,5 cm, acian).";

    public static final class Result {
        public int pointCount;
        // Rata-rata dimensi dari semua titik (0 bila belum ada titik).
        public double avgA1, avgA2, avgB1, avgB2, avgH, avgT;
        /** Rata B1/B2 tercatat dari titik yang mengisinya; null bila tidak ada. */
        public Double avgCapB1, avgCapB2;
        public int capB1Count, capB2Count;
        /** Lebar atas pasangan rata plester/acian: selalu rata a1/a2. */
        public double topLeft, topRight;
        // Jenis yang ketemu untuk panjang otomatis (null = tidak ada).
        public Model.WorkType pasanganType, plesterType, acianType;
        // Panjang otomatis dari segmen dan panjang yang dipakai.
        public double pasanganLenLeftAuto, pasanganLenRightAuto;
        public double plesterLenLeftAuto, plesterLenRightAuto;
        public double acianLenLeftAuto, acianLenRightAuto;
        public double pasanganLenLeft, pasanganLenRight;
        public double plesterLenLeft, plesterLenRight;
        public double acianLenLeft, acianLenRight;
        // Tinggi terpilih plesteran/acian.
        public double plesterHeight, acianHeight;
        // Hasil volume terpasang.
        public double pasanganLeft, pasanganRight, pasanganTotal;   // m³
        public double plesterLeft, plesterRight, plesterTotal;      // m²
        public double acianLeft, acianRight, acianTotal;            // m²
        // Material terpakai.
        public double batu;              // m³
        public double pasirPasangan;     // m³
        public double pasirPlester;      // m³
        public double pasirTotal;        // m³
        public double semenPasangan;     // kg
        public double semenPlester;      // kg
        public double semenAcian;        // kg
        public double semenTotalKg;      // kg
        public double semenTotalZak;     // zak 50 kg persis (kg/50)
        public long semenZakBulat;       // zak utuh dibulatkan ke atas

        public boolean hasPoints() { return pointCount > 0; }
    }

    /**
     * Cari jenis pekerjaan: id bawaan lebih dulu (tahan rename),
     * bila id itu sudah tidak ada baru cari nama bawaan persis.
     */
    public static Model.WorkType findType(Model.Project p, long defaultId,
                                          String defaultName) {
        if (p == null) return null;
        for (Model.WorkType t : p.types) if (t.id == defaultId) return t;
        for (Model.WorkType t : p.types)
            if (t.name != null && t.name.trim().equalsIgnoreCase(defaultName))
                return t;
        return null;
    }

    /** Panjang selesai otomatis satu sisi+jenis, sama seperti rekap. */
    public static double autoLength(Model.Project p, String side,
                                    Model.WorkType type) {
        if (p == null || type == null) return 0;
        return Logic.recap(p.staStart, p.staEnd,
                p.segmentIntervals(side, type.id),
                p.exclusionIntervals(side, type.id)).selesai;
    }

    private static double usedLength(double auto, Double override) {
        return override == null ? auto : Math.max(0, override);
    }

    /** Tinggi terpilih dari mode H / H+t / Manual. */
    public static double chosenHeight(String mode, double manual,
                                      double avgH, double avgT) {
        if (Model.VolumeSettings.HEIGHT_HT.equals(mode)) return avgH + avgT;
        if (Model.VolumeSettings.HEIGHT_MANUAL.equals(mode))
            return Math.max(0, manual);
        return avgH;
    }

    public static String heightModeLabel(String mode) {
        if (Model.VolumeSettings.HEIGHT_HT.equals(mode)) return "H + t";
        if (Model.VolumeSettings.HEIGHT_MANUAL.equals(mode)) return "Manual";
        return "H saja";
    }

    /** Hitung volume terpasang dari semua titik + segmen + pengaturan. */
    public static Result compute(Model.Project p) {
        Result r = new Result();
        Model.VolumeSettings s = p.volume == null
                ? new Model.VolumeSettings() : p.volume;
        r.pointCount = p.points == null ? 0 : p.points.size();
        if (r.pointCount > 0) {
            double sa1 = 0, sa2 = 0, sb1 = 0, sb2 = 0, sh = 0, st = 0;
            double sc1 = 0, sc2 = 0;
            for (Model.MeasurePoint pt : p.points) {
                sa1 += pt.a1; sa2 += pt.a2; sb1 += pt.b1; sb2 += pt.b2;
                sh += pt.h; st += pt.t;
                if (pt.capB1 != null) { sc1 += pt.capB1; r.capB1Count++; }
                if (pt.capB2 != null) { sc2 += pt.capB2; r.capB2Count++; }
            }
            int n = r.pointCount;
            r.avgA1 = sa1 / n; r.avgA2 = sa2 / n;
            r.avgB1 = sb1 / n; r.avgB2 = sb2 / n;
            r.avgH = sh / n; r.avgT = st / n;
            r.avgCapB1 = r.capB1Count > 0 ? sc1 / r.capB1Count : null;
            r.avgCapB2 = r.capB2Count > 0 ? sc2 / r.capB2Count : null;
        }
        // Lebar atas pasangan selalu a1/a2; B1/B2 tidak pernah dipakai.
        r.topLeft = r.avgA1;
        r.topRight = r.avgA2;

        r.pasanganType = findType(p, TYPE_PASANGAN_ID, TYPE_PASANGAN_NAME);
        r.plesterType = findType(p, TYPE_PLESTER_ID, TYPE_PLESTER_NAME);
        r.acianType = findType(p, TYPE_ACIAN_ID, TYPE_ACIAN_NAME);
        r.pasanganLenLeftAuto = autoLength(p, Logic.SIDE_LEFT, r.pasanganType);
        r.pasanganLenRightAuto = autoLength(p, Logic.SIDE_RIGHT, r.pasanganType);
        r.plesterLenLeftAuto = autoLength(p, Logic.SIDE_LEFT, r.plesterType);
        r.plesterLenRightAuto = autoLength(p, Logic.SIDE_RIGHT, r.plesterType);
        r.acianLenLeftAuto = autoLength(p, Logic.SIDE_LEFT, r.acianType);
        r.acianLenRightAuto = autoLength(p, Logic.SIDE_RIGHT, r.acianType);
        r.pasanganLenLeft = usedLength(r.pasanganLenLeftAuto, s.pasanganLeftOverride);
        r.pasanganLenRight = usedLength(r.pasanganLenRightAuto, s.pasanganRightOverride);
        r.plesterLenLeft = usedLength(r.plesterLenLeftAuto, s.plesterLeftOverride);
        r.plesterLenRight = usedLength(r.plesterLenRightAuto, s.plesterRightOverride);
        r.acianLenLeft = usedLength(r.acianLenLeftAuto, s.acianLeftOverride);
        r.acianLenRight = usedLength(r.acianLenRightAuto, s.acianRightOverride);

        r.plesterHeight = chosenHeight(s.plesterHeightMode,
                s.plesterManualHeight, r.avgH, r.avgT);
        r.acianHeight = chosenHeight(s.acianHeightMode,
                s.acianManualHeight, r.avgH, r.avgT);

        if (r.hasPoints()) {
            double tinggiPasangan = r.avgH + r.avgT;
            r.pasanganLeft = (r.avgA1 + r.avgB1) / 2.0 * tinggiPasangan
                    * r.pasanganLenLeft;
            r.pasanganRight = (r.avgA2 + r.avgB2) / 2.0 * tinggiPasangan
                    * r.pasanganLenRight;
            r.pasanganTotal = r.pasanganLeft + r.pasanganRight;

            r.plesterLeft = (r.plesterHeight + r.topLeft) * r.plesterLenLeft;
            r.plesterRight = (r.plesterHeight + r.topRight) * r.plesterLenRight;
            r.plesterTotal = r.plesterLeft + r.plesterRight;

            r.acianLeft = (r.acianHeight + r.topLeft) * r.acianLenLeft;
            r.acianRight = (r.acianHeight + r.topRight) * r.acianLenRight;
            r.acianTotal = r.acianLeft + r.acianRight;
        }
        // Tanpa titik semua volume/material tetap 0, tidak error.

        r.batu = r.pasanganTotal * KOEF_BATU_PER_M3;
        r.pasirPasangan = r.pasanganTotal * KOEF_PASIR_PASANGAN;
        r.pasirPlester = r.plesterTotal * KOEF_PASIR_PLESTER;
        r.pasirTotal = r.pasirPasangan + r.pasirPlester;
        r.semenPasangan = r.pasanganTotal * KOEF_SEMEN_PASANGAN;
        r.semenPlester = r.plesterTotal * KOEF_SEMEN_PLESTER;
        r.semenAcian = r.acianTotal * KOEF_SEMEN_ACIAN;
        r.semenTotalKg = r.semenPasangan + r.semenPlester + r.semenAcian;
        r.semenTotalZak = r.semenTotalKg / KG_PER_ZAK;
        r.semenZakBulat = zakBulat(r.semenTotalKg);
        return r;
    }

    /** Zak utuh dibulatkan KE ATAS: 14,09/14,1/14,7 -> 15; tepat 15 -> 15; 0 -> 0. */
    public static long zakBulat(double semenKg) {
        if (!(semenKg > 0)) return 0;
        return (long) Math.ceil(semenKg / KG_PER_ZAK - 1e-9);
    }

    // ---------- Parsing dimensi ----------
    /**
     * Parse dimensi meter koma desimal, mis. "0,308". Wajib diisi
     * kecuali optional (B1/B2 tercatat boleh kosong -> null).
     * Wajar: lebih dari 0 dan maksimal 5 m.
     */
    public static Double parseDimension(String raw, String label,
                                        boolean optional) {
        String s = raw == null ? "" : raw.trim().replace(" ", "");
        if (s.toLowerCase(Locale.US).endsWith("m"))
            s = s.substring(0, s.length() - 1);
        if (s.isEmpty()) {
            if (optional) return null;
            throw new IllegalArgumentException(label + " belum diisi (meter, mis. 0,308)");
        }
        if (!s.matches("\\d+([.,]\\d+)?"))
            throw new IllegalArgumentException(label + " tidak valid: " + raw
                    + " (isi meter koma desimal, mis. 0,308)");
        double v = Double.parseDouble(s.replace(',', '.'));
        if (!(v > 0) || v > 5)
            throw new IllegalArgumentException(label + " harus lebih dari 0 "
                    + "dan maksimal 5 m: " + raw);
        return v;
    }

    /** Parse override panjang manual: kosong = otomatis (null). */
    public static Double parseOverrideLength(String raw, String label) {
        String s = raw == null ? "" : raw.trim().replace(" ", "");
        if (s.toLowerCase(Locale.US).endsWith("m"))
            s = s.substring(0, s.length() - 1);
        if (s.isEmpty()) return null;
        if (!s.matches("\\d+([.,]\\d+)?"))
            throw new IllegalArgumentException(label + " tidak valid: " + raw
                    + " (kosongkan untuk otomatis, atau isi meter mis. 59,5)");
        double v = Double.parseDouble(s.replace(',', '.'));
        if (v < 0 || v > 1_000_000)
            throw new IllegalArgumentException(label + " tidak wajar: " + raw);
        return v;
    }

    // ---------- Format & teks ----------
    /** Angka desimal Indonesia sampai 3 desimal, mis. 0,308 / 12,441. */
    public static String fmt(double v) {
        return Logic.formatNumberId(v);
    }

    /**
     * Angka Indonesia dengan desimal tetap rapi sejajar di tabel:
     * fmtDec(47255.415, 1) = "47.255,4", fmtDec(160, 2) = "160,00".
     */
    public static String fmtDec(double v, int decimals) {
        double scale = Math.pow(10, decimals);
        double rounded = Math.round(Math.abs(v) * scale) / scale;
        long whole = (long) Math.floor(rounded + 1e-9);
        String digits = String.valueOf(whole);
        StringBuilder sb = new StringBuilder();
        if (v < 0 && rounded > 0) sb.append('-');
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && (digits.length() - i) % 3 == 0) sb.append('.');
            sb.append(digits.charAt(i));
        }
        if (decimals > 0) {
            String frac = String.format(Locale.US, "%." + decimals + "f",
                    rounded - whole).substring(2);
            sb.append(',').append(frac);
        }
        return sb.toString();
    }

    /** Volume m³: 3 desimal. Luas m²: 2. Panjang m: 2. Dimensi: 3. */
    public static String fmtVol(double v) { return fmtDec(v, 3); }
    public static String fmtArea(double v) { return fmtDec(v, 2); }
    public static String fmtLen(double v) { return fmtDec(v, 2); }
    public static String fmtDim(double v) { return fmtDec(v, 3); }
    /** Semen kg 1 desimal, zak 3 desimal. */
    public static String fmtKg(double v) { return fmtDec(v, 1); }
    public static String fmtZak(double v) { return fmtDec(v, 3); }

    /** Dimensi isian untuk form: 0.308 -> "0,308", null -> "". */
    public static String dimText(Double v) {
        return v == null ? "" : fmt(v);
    }

    // ---------- STA otomatis + label tahap titik (v2.4) ----------
    public static final String STAGE_PASANGAN = "Pasangan Batu";
    public static final String STAGE_PLESTER = "Plesteran";
    public static final String STAGE_ACIAN = "Acian";
    public static final String[] STAGES = {STAGE_PASANGAN, STAGE_PLESTER, STAGE_ACIAN};

    private static final java.util.regex.Pattern STA_PATTERN =
            java.util.regex.Pattern.compile(
                    "(?i)^(?:STA\\s*)?(-?\\d+\\+\\d+(?:[.,]\\d+)?)$");

    /** Label tahap ternormalisasi; kosong/asing -> Pasangan Batu. */
    public static String stageLabel(String stage) {
        if (stage != null) {
            String s = stage.trim();
            for (String known : STAGES)
                if (known.equalsIgnoreCase(s)) return known;
        }
        return STAGE_PASANGAN;
    }

    public static int stageIndex(String stage) {
        String label = stageLabel(stage);
        for (int i = 0; i < STAGES.length; i++)
            if (STAGES[i].equals(label)) return i;
        return 0;
    }

    /**
     * Nama titik untuk ditampilkan: isian angka STA "0+000" otomatis
     * menjadi "STA 0+000" ternormalisasi; sudah ada "STA" tidak dobel;
     * nama lama apa adanya; kosong -> "Titik N".
     */
    public static String displayPointName(String name, int index) {
        String s = name == null ? "" : name.trim();
        if (s.isEmpty()) return "Titik " + (index + 1);
        java.util.regex.Matcher m = STA_PATTERN.matcher(s);
        if (m.matches()) {
            String[] parts = staParts(s);
            return "STA " + composeSta(parts[0], parts[1]);
        }
        return s;
    }

    /**
     * Gabung kotak angka depan + belakang form titik ukur. Tanda +
     * default di tengah; kosong/0/00/000 semuanya nol; belakang 50
     * menjadi 050 dan 69,8 menjadi 069,8. Belakang >= 1000 naik ke
     * angka depan (0 + 1250 -> 1+250).
     */
    public static String composeSta(String front, String back) {
        String f = front == null ? "" : front.trim().replace(" ", "");
        String b = back == null ? "" : back.trim().replace(" ", "");
        if (!f.isEmpty() && !f.matches("-?\\d+"))
            throw new IllegalArgumentException(
                    "Angka depan STA hanya boleh angka, mis. 0, 1, atau -0 untuk ke belakang");
        if (!b.isEmpty() && !b.matches("\\d+([.,]\\d+)?"))
            throw new IllegalArgumentException(
                    "Angka belakang STA hanya boleh angka, mis. 050 atau 69,8");
        boolean negative = f.startsWith("-");
        String frontDigits = negative ? f.substring(1) : f;
        double magnitude = (frontDigits.isEmpty() ? 0 : Long.parseLong(frontDigits)) * 1000.0
                + (b.isEmpty() ? 0 : Double.parseDouble(b.replace(',', '.')));
        if (Double.isNaN(magnitude) || Double.isInfinite(magnitude) || magnitude > 1_000_000)
            throw new IllegalArgumentException("STA titik terlalu besar");
        return Logic.formatSta(negative ? -magnitude : magnitude);
    }

    /** Pecah STA tersimpan untuk dua kotak form; nama lama -> 0 + 000. */
    public static String[] staParts(String name) {
        String s = name == null ? "" : name.trim();
        java.util.regex.Matcher m = STA_PATTERN.matcher(s);
        if (m.matches()) {
            String[] raw = m.group(1).split("\\+", 2);
            return composeSta(raw[0], raw[1]).split("\\+", 2);
        }
        if (s.matches("-?\\d+([.,]\\d+)?")) {
            boolean negative = s.startsWith("-");
            String magnitude = negative ? s.substring(1) : s;
            return composeSta(negative ? "-0" : "", magnitude).split("\\+", 2);
        }
        return new String[]{"0", "000"};
    }

    /** Isian form saat edit: awalan STA dilepas agar tidak dobel. */
    public static String editPointName(String name) {
        String s = name == null ? "" : name.trim();
        java.util.regex.Matcher m = STA_PATTERN.matcher(s);
        return m.matches() ? m.group(1) : s;
    }

    /** Judul satu titik: "1. STA 0+000 • 26-12-2026" (tahap default tersembunyi). */
    public static String pointTitle(Model.MeasurePoint pt, int index) {
        return (index + 1) + ". " + displayPointName(pt.name, index)
                + " \u2022 " + (pt.date == null || pt.date.isEmpty()
                        ? "tanggal belum diisi" : Logic.formatDateId(pt.date));
    }

    /** Dimensi satu titik satu baris kecil: "a1 0,300 \u2022 a2 0,300 \u2022 ... m". */
    public static String pointDims(Model.MeasurePoint pt) {
        StringBuilder sb = new StringBuilder();
        sb.append("a1 ").append(fmtDim(pt.a1)).append(" \u2022 a2 ").append(fmtDim(pt.a2))
                .append(" \u2022 b1 ").append(fmtDim(pt.b1))
                .append(" \u2022 b2 ").append(fmtDim(pt.b2))
                .append(" \u2022 H ").append(fmtDim(pt.h))
                .append(" \u2022 t ").append(fmtDim(pt.t));
        if (pt.capB1 != null || pt.capB2 != null)
            sb.append(" \u2022 B1 ").append(pt.capB1 == null ? "-" : fmtDim(pt.capB1))
                    .append(" \u2022 B2 ").append(pt.capB2 == null ? "-" : fmtDim(pt.capB2));
        sb.append(" m");
        return sb.toString();
    }

    public static String pointLine(Model.MeasurePoint pt, int index) {
        return pointTitle(pt, index) + "\n   " + pointDims(pt);
    }

    /** Kotak rata-rata: baris label + baris nilai (a1 a2 b1 b2 H t [+B1 B2]). */
    public static String[][] averageCells(Result r) {
        boolean cap = r.avgCapB1 != null || r.avgCapB2 != null;
        String[] labels = cap
                ? new String[]{"a1", "a2", "b1", "b2", "H", "t", "B1*", "B2*"}
                : new String[]{"a1", "a2", "b1", "b2", "H", "t"};
        String[] values = cap
                ? new String[]{fmtDim(r.avgA1), fmtDim(r.avgA2), fmtDim(r.avgB1),
                        fmtDim(r.avgB2), fmtDim(r.avgH), fmtDim(r.avgT),
                        r.avgCapB1 == null ? "-" : fmtDim(r.avgCapB1),
                        r.avgCapB2 == null ? "-" : fmtDim(r.avgCapB2)}
                : new String[]{fmtDim(r.avgA1), fmtDim(r.avgA2), fmtDim(r.avgB1),
                        fmtDim(r.avgB2), fmtDim(r.avgH), fmtDim(r.avgT)};
        return new String[][]{labels, values};
    }

    /** Teks nilai label sket dari input mentah; kosong tetap kosong. */
    public static String sketchValueText(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        try {
            Double v = parseDimension(raw, "dimensi", true);
            return v == null ? "" : fmtDim(v);
        } catch (IllegalArgumentException e) {
            return raw.trim();
        }
    }

    /** Nilai label sket rata-rata hasil akhir: a1,a2,b1,b2,H,t,B1,B2. */
    public static String[] averageSketchValues(Result r) {
        return new String[]{fmtDim(r.avgA1), fmtDim(r.avgA2),
                fmtDim(r.avgB1), fmtDim(r.avgB2), fmtDim(r.avgH),
                fmtDim(r.avgT),
                r.avgCapB1 == null ? "-" : fmtDim(r.avgCapB1),
                r.avgCapB2 == null ? "-" : fmtDim(r.avgCapB2)};
    }

    public static String averageLine(Result r) {
        String[][] c = averageCells(r);
        StringBuilder sb = new StringBuilder("Rata-rata dari ")
                .append(r.pointCount).append(" titik ukur: ");
        for (int i = 0; i < c[0].length; i++) {
            if (i > 0) sb.append(" \u2022 ");
            sb.append(c[0][i]).append(' ').append(c[1][i]);
        }
        return sb.append(" m").toString();
    }

    private static String lenCell(double used, Double override) {
        return fmtLen(used) + (override != null ? " (manual)" : "");
    }

    /**
     * Tabel hasil rapi kolom Hasil | Kiri | Kanan | Total.
     * Baris pertama kepala tabel. Angka sejajar kanan saat digambar.
     */
    public static List<String[]> tableRows(Model.Project p, Result r) {
        Model.VolumeSettings s = p.volume == null
                ? new Model.VolumeSettings() : p.volume;
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"Hasil", "Kiri", "Kanan", "Total"});
        rows.add(new String[]{"Pasangan Batu \u2014 panjang (m)",
                lenCell(r.pasanganLenLeft, s.pasanganLeftOverride),
                lenCell(r.pasanganLenRight, s.pasanganRightOverride),
                fmtLen(r.pasanganLenLeft + r.pasanganLenRight)});
        rows.add(new String[]{"Volume Pasangan Batu",
                fmtVol(r.pasanganLeft) + " m³", fmtVol(r.pasanganRight) + " m³",
                fmtVol(r.pasanganTotal) + " m³"});
        rows.add(new String[]{"Plesteran \u2014 panjang (m), tinggi "
                        + heightModeLabel(s.plesterHeightMode) + " "
                        + fmtDim(r.plesterHeight) + " m",
                lenCell(r.plesterLenLeft, s.plesterLeftOverride),
                lenCell(r.plesterLenRight, s.plesterRightOverride),
                fmtLen(r.plesterLenLeft + r.plesterLenRight)});
        rows.add(new String[]{"Luas Plesteran dalam + atas",
                fmtArea(r.plesterLeft) + " m²", fmtArea(r.plesterRight) + " m²",
                fmtArea(r.plesterTotal) + " m²"});
        rows.add(new String[]{"Acian \u2014 panjang (m), tinggi "
                        + heightModeLabel(s.acianHeightMode) + " "
                        + fmtDim(r.acianHeight) + " m",
                lenCell(r.acianLenLeft, s.acianLeftOverride),
                lenCell(r.acianLenRight, s.acianRightOverride),
                fmtLen(r.acianLenLeft + r.acianLenRight)});
        rows.add(new String[]{"Luas Acian dalam + atas",
                fmtArea(r.acianLeft) + " m²", fmtArea(r.acianRight) + " m²",
                fmtArea(r.acianTotal) + " m²"});
        return rows;
    }

    /**
     * Kotak kesimpulan HASIL AKHIR (v2.6): TANPA Volume Pasangan Batu
     * (itu rincian di tabel Kiri/Kanan/Total di atas). Urutan Ryan:
     * Volume Batu, Volume Pasir, Volume Semen, Volume Plesteran,
     * Volume Acian, rincian terpakai terpisah jelas per komponen.
     * Semen zak utuh dibulatkan ke atas; detail persisnya baris
     * terakhir Rumus & Koefisien.
     */
    public static List<String[]> conclusionRows(Result r) {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"Volume Batu",
                fmtVol(r.batu) + " m³",
                "dari pasangan batu " + fmtVol(r.pasanganTotal) + " m³ x 1,200"});
        rows.add(new String[]{"Volume Pasir",
                fmtVol(r.pasirTotal) + " m³",
                "pasangan " + fmtVol(r.pasirPasangan) + " + plesteran "
                        + fmtVol(r.pasirPlester) + " m³ (acian tanpa pasir)"});
        rows.add(new String[]{"Volume Semen",
                fmtKg(r.semenTotalKg) + " kg = " + r.semenZakBulat + " zak",
                "pasangan " + fmtKg(r.semenPasangan) + " + plesteran "
                        + fmtKg(r.semenPlester) + " + acian "
                        + fmtKg(r.semenAcian) + " kg"});
        rows.add(new String[]{"Volume Plesteran",
                fmtArea(r.plesterTotal) + " m²",
                "kiri " + fmtArea(r.plesterLeft) + " + kanan "
                        + fmtArea(r.plesterRight) + " m²"});
        rows.add(new String[]{"Volume Acian",
                fmtArea(r.acianTotal) + " m²",
                "kiri " + fmtArea(r.acianLeft) + " + kanan "
                        + fmtArea(r.acianRight) + " m²"});
        return rows;
    }

    /** Baris hasil untuk teks/CSV: tabel ringkas + HASIL AKHIR. */
    public static List<String> resultLines(Model.Project p, Result r) {
        List<String> out = new ArrayList<>();
        if (!r.hasPoints()) {
            out.add("Belum ada titik ukur STA. Ketuk + Titik Ukur STA untuk "
                    + "menambah titik pertama; volume terpasang masih 0.");
            return out;
        }
        out.add(averageLine(r));
        for (String[] row : tableRows(p, r))
            out.add(row[0] + " | Kiri " + row[1] + " | Kanan " + row[2]
                    + " | Total " + row[3]);
        if (r.pasanganType == null || r.plesterType == null || r.acianType == null)
            out.add("Catatan: ada jenis Pasangan Batu/Plesteran/Acian yang "
                    + "tidak ditemukan, panjang otomatisnya 0 (pakai override manual).");
        out.add("HASIL AKHIR");
        for (String[] row : conclusionRows(r))
            out.add(row[0] + ": " + row[1] + " (" + row[2] + ")");
        out.add("Material terpakai di atas hanya dari volume terpasang.");
        return out;
    }

    /** Detail pembulatan semen, baris PALING BAWAH Rumus & Koefisien. */
    public static String semenRoundingLine(Result r) {
        return "Pembulatan semen: " + fmtKg(r.semenTotalKg) + " kg / 50 kg = "
                + fmtZak(r.semenTotalZak) + " zak, dibulatkan ke atas menjadi "
                + r.semenZakBulat + " zak.";
    }

    /** Satu bagian detail hitungan numerik (v2.9). */
    public static final class CalcSection {
        public final String title;
        public final List<String> lines = new ArrayList<>();
        public CalcSection(String title) { this.title = title; }
    }

    private static String lenSource(Double override) {
        return override != null ? "manual" : "otomatis strip map";
    }

    /**
     * Detail rumus + koefisien dengan angka aslinya (v2.9), sama seperti
     * contoh laporan yang disetujui: pasangan batu, plesteran, acian,
     * lalu total material. Panjang mengikuti strip map per sisi kecuali
     * override manual, dan sumber panjangnya ditulis eksplisit.
     */
    public static List<CalcSection> detailedSections(Model.Project p, Result r) {
        Model.VolumeSettings s = p.volume == null
                ? new Model.VolumeSettings() : p.volume;
        List<CalcSection> out = new ArrayList<>();

        CalcSection pas = new CalcSection("1. PASANGAN BATU 1:4");
        pas.lines.add("Kiri = (rata a1 + rata b1) / 2 x (rata H + rata t) x panjang kiri ("
                + lenSource(s.pasanganLeftOverride) + ")");
        pas.lines.add("= (" + fmtDim(r.avgA1) + " + " + fmtDim(r.avgB1) + ") / 2 x ("
                + fmtDim(r.avgH) + " + " + fmtDim(r.avgT) + ") x "
                + fmtDec(r.pasanganLenLeft, 1) + " m = " + fmtVol(r.pasanganLeft) + " m³");
        pas.lines.add("Kanan = (rata a2 + rata b2) / 2 x (rata H + rata t) x panjang kanan ("
                + lenSource(s.pasanganRightOverride) + ")");
        pas.lines.add("= (" + fmtDim(r.avgA2) + " + " + fmtDim(r.avgB2) + ") / 2 x ("
                + fmtDim(r.avgH) + " + " + fmtDim(r.avgT) + ") x "
                + fmtDec(r.pasanganLenRight, 1) + " m = " + fmtVol(r.pasanganRight) + " m³");
        pas.lines.add("Total volume pasangan = " + fmtVol(r.pasanganLeft) + " + "
                + fmtVol(r.pasanganRight) + " = " + fmtVol(r.pasanganTotal) + " m³");
        pas.lines.add("Koefisien per 1 m³: batu 1,200 m³ • semen 163 kg • pasir 0,520 m³");
        pas.lines.add("Batu = " + fmtVol(r.pasanganTotal) + " x 1,200 = "
                + fmtVol(r.batu) + " m³");
        pas.lines.add("Semen = " + fmtVol(r.pasanganTotal) + " x 163 = "
                + fmtDec(r.semenPasangan, 2) + " kg");
        pas.lines.add("Pasir = " + fmtVol(r.pasanganTotal) + " x 0,520 = "
                + fmtVol(r.pasirPasangan) + " m³");
        out.add(pas);

        CalcSection ples = new CalcSection("2. PLESTERAN 1:3, TEBAL 1,5 cm (dalam + atas)");
        ples.lines.add("Kiri = (tinggi plesteran terpilih (" + heightModeLabel(s.plesterHeightMode)
                + ") " + fmtDim(r.plesterHeight) + " + rata a1 " + fmtDim(r.avgA1)
                + ") x panjang plesteran kiri (" + lenSource(s.plesterLeftOverride) + ") "
                + fmtDec(r.plesterLenLeft, 1) + " m = " + fmtArea(r.plesterLeft) + " m²");
        ples.lines.add("Kanan = (tinggi plesteran terpilih (" + heightModeLabel(s.plesterHeightMode)
                + ") " + fmtDim(r.plesterHeight) + " + rata a2 " + fmtDim(r.avgA2)
                + ") x panjang plesteran kanan (" + lenSource(s.plesterRightOverride) + ") "
                + fmtDec(r.plesterLenRight, 1) + " m = " + fmtArea(r.plesterRight) + " m²");
        ples.lines.add("Total luas plesteran = " + fmtArea(r.plesterLeft) + " + "
                + fmtArea(r.plesterRight) + " = " + fmtArea(r.plesterTotal) + " m²");
        ples.lines.add("Koefisien per 1 m²: semen 7,776 kg • pasir 0,023 m³");
        ples.lines.add("Semen = " + fmtArea(r.plesterTotal) + " x 7,776 = "
                + fmtDec(r.semenPlester, 2) + " kg");
        ples.lines.add("Pasir = " + fmtArea(r.plesterTotal) + " x 0,023 = "
                + fmtVol(r.pasirPlester) + " m³");
        out.add(ples);

        CalcSection ac = new CalcSection("3. ACIAN (dalam + atas)");
        ac.lines.add("Kiri = (tinggi acian terpilih (" + heightModeLabel(s.acianHeightMode)
                + ") " + fmtDim(r.acianHeight) + " + rata a1 " + fmtDim(r.avgA1)
                + ") x panjang acian kiri (" + lenSource(s.acianLeftOverride) + ") "
                + fmtDec(r.acianLenLeft, 1) + " m = " + fmtArea(r.acianLeft) + " m²");
        ac.lines.add("Kanan = (tinggi acian terpilih (" + heightModeLabel(s.acianHeightMode)
                + ") " + fmtDim(r.acianHeight) + " + rata a2 " + fmtDim(r.avgA2)
                + ") x panjang acian kanan (" + lenSource(s.acianRightOverride) + ") "
                + fmtDec(r.acianLenRight, 1) + " m = " + fmtArea(r.acianRight) + " m²");
        ac.lines.add("Total luas acian = " + fmtArea(r.acianLeft) + " + "
                + fmtArea(r.acianRight) + " = " + fmtArea(r.acianTotal) + " m²");
        ac.lines.add("Koefisien per 1 m²: semen 3,25 kg");
        ac.lines.add("Semen = " + fmtArea(r.acianTotal) + " x 3,25 = "
                + fmtDec(r.semenAcian, 2) + " kg");
        out.add(ac);

        CalcSection total = new CalcSection("TOTAL MATERIAL TERPAKAI");
        total.lines.add("Batu " + fmtVol(r.batu) + " m³ • Pasir "
                + fmtVol(r.pasirPasangan) + " + " + fmtVol(r.pasirPlester)
                + " = " + fmtVol(r.pasirTotal) + " m³");
        total.lines.add("Semen " + fmtDec(r.semenPasangan, 2) + " + "
                + fmtDec(r.semenPlester, 2) + " + " + fmtDec(r.semenAcian, 2)
                + " = " + fmtDec(r.semenTotalKg, 2) + " kg / 50 = "
                + fmtDec(r.semenTotalZak, 2) + " zak, dibulatkan ke atas menjadi "
                + r.semenZakBulat + " zak utuh");
        out.add(total);
        return out;
    }

    /** Catatan penutup detail hitungan, pembulatan semen paling bawah. */
    public static List<String> detailedNotes(Result r) {
        List<String> out = new ArrayList<>();
        out.add("B1 = lebar bukaan atas saluran, B2 = lebar dasar saluran: "
                + "tercatat opsional saja (B1*/B2*), tidak dipakai hitungan volume, "
                + "plesteran, acian, maupun material.");
        out.add(SOURCE + " Hanya volume terpasang; material masuk / sisa stok "
                + "tidak dihitung.");
        out.add(semenRoundingLine(r));
        return out;
    }

    /** Detail hitungan numerik diratakan untuk teks/CSV. */
    public static List<String> detailedLines(Model.Project p, Result r) {
        List<String> out = new ArrayList<>();
        for (CalcSection section : detailedSections(p, r)) {
            out.add(section.title);
            out.addAll(section.lines);
        }
        out.addAll(detailedNotes(r));
        return out;
    }

    /** Rumus + koefisien + sumber ringkas, sama di UI dan semua ekspor. */
    public static List<String> formulaLines() {
        return formulaLines(null);
    }

    /** Sama, ditambah detail pembulatan semen sebagai baris terakhir. */
    public static List<String> formulaLines(Result r) {
        List<String> out = new ArrayList<>();
        out.add("Rumus: rata-rata tiap dimensi dari semua titik ukur STA. "
                + "Pasangan kiri (m³) = (rata a1 + rata b1) / 2 x (rata H + rata t) "
                + "x panjang kiri; kanan memakai a2/b2.");
        out.add("Plesteran/Acian (m², dalam + atas) = (tinggi terpilih + rata a1 "
                + "kiri / rata a2 kanan) x panjang sisi. Tinggi: H saja / H + t / "
                + "manual, dipilih terpisah. Panjang otomatis dari segmen per sisi "
                + "(pengecualian mengurangi), bisa dioverride manual.");
        out.add("Koefisien: pasangan batu 1:4 per m³ = batu 1,200 m³, semen "
                + "163 kg, pasir 0,520 m³; plesteran 1:3 tebal 1,5 cm per m² = "
                + "semen 7,776 kg, pasir 0,023 m³; acian per m² = semen 3,25 kg. "
                + "Zak = 50 kg.");
        out.add("B1 = lebar bukaan atas saluran, B2 = lebar dasar saluran: "
                + "tercatat opsional saja (B1*/B2*), tidak dipakai hitungan volume, "
                + "plesteran, acian, maupun material.");
        out.add(SOURCE + " Hanya volume terpasang; material masuk / sisa stok "
                + "tidak dihitung.");
        if (r != null) out.add(semenRoundingLine(r));
        return out;
    }

    /** Teks detail volume lengkap untuk bagikan teks / CSV / ekspor. */
    public static String detailText(Model.Project p) {
        Result r = compute(p);
        StringBuilder sb = new StringBuilder();
        sb.append("Volume Terpasang\n");
        if (p.points == null || p.points.isEmpty()) {
            sb.append("Belum ada titik ukur STA; volume terpasang 0.\n");
        } else {
            sb.append("Titik ukur STA (").append(r.pointCount)
                    .append(" titik, digabung rata-rata):\n");
            for (int i = 0; i < p.points.size(); i++)
                sb.append(pointLine(p.points.get(i), i)).append("\n");
        }
        for (String line : resultLines(p, r)) sb.append(line).append("\n");
        sb.append("Detail Rumus & Koefisien\n");
        for (String line : detailedLines(p, r)) sb.append(line).append("\n");
        return sb.toString();
    }
}
