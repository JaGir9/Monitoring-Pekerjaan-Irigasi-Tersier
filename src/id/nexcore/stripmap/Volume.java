package id.nexcore.stripmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Volume terpasang (v2.3), logika murni tanpa Android.
 *
 * Titik ukur STA ditambah bertahap dan DIGABUNG dengan titik lama:
 * rata-rata tiap dimensi dihitung dari SEMUA titik yang ada, jadi
 * menambah/mengedit/menghapus titik langsung mengubah rata-rata dan
 * volume. Hanya volume terpasang yang dihitung — tanpa material
 * masuk / sisa stok.
 *
 * Pasangan batu (m3): kiri = (rata a1 + rata b1)/2 x (rata H + rata t)
 * x panjang pasangan kiri; kanan memakai a2/b2. Panjang otomatis dari
 * segmen jenis Pasangan Batu per sisi (digabung, pengecualian yang
 * mengenai jenis itu mengurangi, dipotong rentang STA seperti rekap),
 * bisa dioverride manual per sisi.
 *
 * Plesteran & acian (m2, hanya dalam + atas): lebar sisi = tinggi
 * terpilih + lebar atas pasangan rata-rata sisi itu, selalu rata a1
 * (kiri) / rata a2 (kanan). Tinggi dipilih terpisah untuk plesteran
 * dan acian: H saja (default), H + t, atau manual.
 * B1 (lebar bukaan atas saluran) dan B2 (lebar dasar saluran) hanya
 * dimensi tercatat opsional: tersimpan, dirata-rata, dan ditampilkan,
 * TIDAK dipakai hitungan volume/plesteran/acian/material.
 *
 * Material terpakai dari koefisien AHSP Kementerian PUPR / SNI:
 * pasangan batu 1:4 per m3, plesteran 1:3 tebal 1,5 cm per m2,
 * acian per m2.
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
    public static final double KOEF_BATU_PER_M3 = 1.200;        // m3 batu / m3 pasangan 1:4
    public static final double KOEF_SEMEN_PASANGAN = 163.0;     // kg / m3 pasangan 1:4
    public static final double KOEF_PASIR_PASANGAN = 0.520;     // m3 / m3 pasangan 1:4
    public static final double KOEF_SEMEN_PLESTER = 7.776;      // kg / m2 plester 1:3, 1,5 cm
    public static final double KOEF_PASIR_PLESTER = 0.023;      // m3 / m2 plester 1:3, 1,5 cm
    public static final double KOEF_SEMEN_ACIAN = 3.25;         // kg / m2 acian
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
        public double pasanganLeft, pasanganRight, pasanganTotal;   // m3
        public double plesterLeft, plesterRight, plesterTotal;      // m2
        public double acianLeft, acianRight, acianTotal;            // m2
        // Material terpakai.
        public double batu;              // m3
        public double pasirPasangan;     // m3
        public double pasirPlester;      // m3
        public double pasirTotal;        // m3
        public double semenPasangan;     // kg
        public double semenPlester;      // kg
        public double semenAcian;        // kg
        public double semenTotalKg;      // kg
        public double semenTotalZak;     // zak 50 kg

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
        return r;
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
                    "(?i)^(?:STA\\s*)?(\\d+\\+\\d+(?:[.,]\\d+)?)$");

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
     * menjadi "STA 0+000"; sudah ada "STA" tidak dobel; nama bebas
     * apa adanya; kosong -> "Titik N".
     */
    public static String displayPointName(String name, int index) {
        String s = name == null ? "" : name.trim();
        if (s.isEmpty()) return "Titik " + (index + 1);
        java.util.regex.Matcher m = STA_PATTERN.matcher(s);
        if (m.matches()) return "STA " + m.group(1);
        return s;
    }

    /** Isian form saat edit: awalan STA dilepas agar tidak dobel. */
    public static String editPointName(String name) {
        String s = name == null ? "" : name.trim();
        java.util.regex.Matcher m = STA_PATTERN.matcher(s);
        return m.matches() ? m.group(1) : s;
    }

    public static String pointLine(Model.MeasurePoint pt, int index) {
        StringBuilder sb = new StringBuilder();
        sb.append(index + 1).append(". ");
        sb.append(displayPointName(pt.name, index));
        sb.append(" • Tahap: ").append(stageLabel(pt.stage));
        sb.append(" • ").append(pt.date == null || pt.date.isEmpty()
                ? "tanggal belum diisi" : Logic.formatDateId(pt.date));
        sb.append("\n   a1 ").append(fmt(pt.a1)).append(" • a2 ").append(fmt(pt.a2))
                .append(" • b1 ").append(fmt(pt.b1)).append(" • b2 ").append(fmt(pt.b2))
                .append(" • H ").append(fmt(pt.h)).append(" • t ").append(fmt(pt.t));
        if (pt.capB1 != null || pt.capB2 != null)
            sb.append(" • B1 ").append(pt.capB1 == null ? "-" : fmt(pt.capB1))
                    .append(" • B2 ").append(pt.capB2 == null ? "-" : fmt(pt.capB2));
        sb.append(" m");
        return sb.toString();
    }

    public static String averageLine(Result r) {
        StringBuilder sb = new StringBuilder();
        sb.append("Rata-rata dari ").append(r.pointCount).append(" titik ukur: ")
                .append("a1 ").append(fmt(r.avgA1))
                .append(" • a2 ").append(fmt(r.avgA2))
                .append(" • b1 ").append(fmt(r.avgB1))
                .append(" • b2 ").append(fmt(r.avgB2))
                .append(" • H ").append(fmt(r.avgH))
                .append(" • t ").append(fmt(r.avgT));
        if (r.avgCapB1 != null || r.avgCapB2 != null)
            sb.append(" • B1 ").append(r.avgCapB1 == null ? "-" : fmt(r.avgCapB1))
                    .append(" • B2 ").append(r.avgCapB2 == null ? "-" : fmt(r.avgCapB2));
        sb.append(" m");
        return sb.toString();
    }

    private static String lengthNote(double used, double auto, Double override) {
        return fmt(used) + " m" + (override != null
                ? " (manual; otomatis " + fmt(auto) + " m)" : " (otomatis)");
    }

    /** Baris hasil volume + material (tanpa daftar titik). */
    public static List<String> resultLines(Model.Project p, Result r) {
        Model.VolumeSettings s = p.volume == null
                ? new Model.VolumeSettings() : p.volume;
        List<String> out = new ArrayList<>();
        if (!r.hasPoints()) {
            out.add("Belum ada titik ukur STA. Ketuk + Titik Ukur STA untuk "
                    + "menambah titik pertama; volume terpasang masih 0.");
            return out;
        }
        out.add(averageLine(r));
        out.add("Lebar atas pasangan rata: kiri " + fmt(r.topLeft)
                + " m (dari a1) • kanan " + fmt(r.topRight) + " m (dari a2)"
                + " • B1/B2 tercatat saja, tidak dipakai hitungan");
        out.add("Pasangan Batu: panjang kiri "
                + lengthNote(r.pasanganLenLeft, r.pasanganLenLeftAuto, s.pasanganLeftOverride)
                + " • kanan "
                + lengthNote(r.pasanganLenRight, r.pasanganLenRightAuto, s.pasanganRightOverride));
        out.add("Volume Pasangan Batu: kiri " + fmt(r.pasanganLeft)
                + " m3 • kanan " + fmt(r.pasanganRight)
                + " m3 • total " + fmt(r.pasanganTotal) + " m3");
        out.add("Plesteran (tinggi " + heightModeLabel(s.plesterHeightMode)
                + " = " + fmt(r.plesterHeight) + " m): panjang kiri "
                + lengthNote(r.plesterLenLeft, r.plesterLenLeftAuto, s.plesterLeftOverride)
                + " • kanan "
                + lengthNote(r.plesterLenRight, r.plesterLenRightAuto, s.plesterRightOverride));
        out.add("Luas Plesteran (dalam + atas): kiri " + fmt(r.plesterLeft)
                + " m2 • kanan " + fmt(r.plesterRight)
                + " m2 • total " + fmt(r.plesterTotal) + " m2");
        out.add("Acian (tinggi " + heightModeLabel(s.acianHeightMode)
                + " = " + fmt(r.acianHeight) + " m): panjang kiri "
                + lengthNote(r.acianLenLeft, r.acianLenLeftAuto, s.acianLeftOverride)
                + " • kanan "
                + lengthNote(r.acianLenRight, r.acianLenRightAuto, s.acianRightOverride));
        out.add("Luas Acian (dalam + atas): kiri " + fmt(r.acianLeft)
                + " m2 • kanan " + fmt(r.acianRight)
                + " m2 • total " + fmt(r.acianTotal) + " m2");
        if (r.pasanganType == null || r.plesterType == null || r.acianType == null)
            out.add("Catatan: ada jenis Pasangan Batu/Plesteran/Acian yang "
                    + "tidak ditemukan, panjang otomatisnya 0 (pakai override manual).");
        out.add("Material terpakai (volume terpasang saja):");
        out.add("- Batu: " + fmt(r.batu) + " m3");
        out.add("- Pasir: pasangan " + fmt(r.pasirPasangan) + " m3 + plesteran "
                + fmt(r.pasirPlester) + " m3 = total " + fmt(r.pasirTotal) + " m3");
        out.add("- Semen: pasangan " + fmt(r.semenPasangan) + " kg + plesteran "
                + fmt(r.semenPlester) + " kg + acian " + fmt(r.semenAcian)
                + " kg = total " + fmt(r.semenTotalKg) + " kg ("
                + fmt(r.semenTotalZak) + " zak 50 kg)");
        return out;
    }

    /** Rumus ringkas + koefisien + sumber, sama di UI dan semua ekspor. */
    public static List<String> formulaLines() {
        List<String> out = new ArrayList<>();
        out.add("Rumus: rata-rata tiap dimensi dari semua titik ukur STA.");
        out.add("Pasangan kiri (m3) = (rata a1 + rata b1) / 2 x (rata H + rata t) "
                + "x panjang pasangan kiri; kanan memakai a2/b2.");
        out.add("Plesteran/Acian (m2, dalam + atas) = (tinggi terpilih + "
                + "lebar atas pasangan rata sisi) x panjang sisi itu; kiri "
                + "memakai rata a1, kanan rata a2. Tinggi: H saja / H + t / "
                + "manual, dipilih terpisah.");
        out.add("B1 = lebar bukaan atas saluran, B2 = lebar dasar saluran: "
                + "dimensi tercatat opsional saja, tidak dipakai hitungan "
                + "volume, plesteran, acian, maupun material.");
        out.add("Panjang otomatis = segmen jenis itu per sisi (digabung, "
                + "pengecualian yang mengenai jenis itu mengurangi); "
                + "bisa dioverride manual per sisi.");
        out.add("Koefisien material terpakai: pasangan batu 1:4 per m3 = batu "
                + "1,200 m3, semen 163 kg, pasir 0,520 m3; plesteran 1:3 "
                + "tebal 1,5 cm per m2 = semen 7,776 kg, pasir 0,023 m3; "
                + "acian per m2 = semen 3,25 kg. Zak semen = 50 kg.");
        out.add(SOURCE);
        out.add("Hanya volume terpasang; material masuk / sisa stok tidak dihitung.");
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
        for (String line : formulaLines()) sb.append(line).append("\n");
        return sb.toString();
    }
}
