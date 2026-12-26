package id.nexcore.stripmap;

import java.util.ArrayList;
import java.util.List;

/** Model data proyek strip map + serialisasi JSON lokal. */
public final class Model {
    private Model() {}

    public static final int COLOR_GALIAN = 0xFF8D5A2B;
    public static final int COLOR_PASANGAN = 0xFFF28C28;
    public static final int COLOR_PLESTERAN = 0xFF1E88E5;
    public static final int COLOR_ACIAN = 0xFF43A047;
    public static final int COLOR_UNFINISHED = 0xFFE53935;
    public static final int COLOR_EXCLUSION = 0xFF37474F;
    /** Alpha isian pita/swatch pengecualian: SATU nilai untuk strip map,
     * legenda, swatch penjelasan, daftar sisa, dan ekspor, agar warnanya
     * sama persis di semua tempat (bukan hitam pekat). */
    public static final int EXCLUSION_FILL_ALPHA = 110;
    public static final int COLOR_UNFILLED = 0xFFBDBDBD;

    public static class WorkType {
        public long id;
        public String name;
        public int color;
        public int defaultColor;
        public WorkType(long id, String name, int color) {
            this.id = id; this.name = name; this.color = color; this.defaultColor = color;
        }
    }

    public static class Segment {
        public long id;
        public String side; // LEFT / RIGHT / BOTH
        public long typeId;
        public double start, end;
        public String note = "";
        /** Tanggal update ISO yyyy-MM-dd; kosong = data lama/sebelumnya. */
        public String date = "";
    }

    public static class Exclusion {
        public long id;
        public String side;
        public double start, end;
        public String reason = "Jalan Umum";
        public String note = "";
        /**
         * Cakupan jenis pekerjaan yang terkena pengecualian ini.
         * Kosong = berlaku untuk SEMUA jenis (data lama sebelum v1.3,
         * perilakunya tidak berubah). Isi = hanya jenis-jenis itu saja.
         */
        public List<Long> typeIds = new ArrayList<>();

        public boolean appliesTo(long typeId) {
            return typeIds == null || typeIds.isEmpty() || typeIds.contains(typeId);
        }

        /** True bila cakupannya semua jenis yang ada di proyek. */
        public boolean appliesToAll(Project p) {
            if (typeIds == null || typeIds.isEmpty()) return true;
            for (WorkType t : p.types) if (!typeIds.contains(t.id)) return false;
            return true;
        }
    }

    /** Label cakupan, mis. "Plesteran saja" / "Galian Tanah + Pasangan Batu" / "Semua jenis pekerjaan". */
    public static String exclusionScopeLabel(Project p, Exclusion e) {
        if (e.appliesToAll(p)) return "Semua jenis pekerjaan";
        List<String> names = new ArrayList<>();
        for (WorkType t : p.types) if (e.typeIds.contains(t.id)) names.add(t.name);
        if (names.isEmpty()) return "Semua jenis pekerjaan";
        if (names.size() == 1) return names.get(0) + " saja";
        return String.join(" + ", names);
    }

    /** Satu baris keterangan pengecualian lengkap dengan cakupannya. */
    public static String exclusionLine(Project p, Exclusion e) {
        // Nama/alasan persis isian pengguna di awal baris, mis. "Eksisting Lama";
        // kosong (data lama) jatuh ke label umum agar baris tetap terbaca.
        String nama = e.reason == null || e.reason.trim().isEmpty()
                ? "Pengecualian" : e.reason.trim();
        // Cakupan satu jenis ditulis nama jenisnya saja (tanpa "saja") agar
        // baris bernomor persis: "1. Eksisting Lama • Kanan • Galian Tanah
        // • STA 0+010 - STA 0+015 (5 m)".
        String scope = exclusionScopeLabel(p, e);
        if (scope.endsWith(" saja")) scope = scope.substring(0, scope.length() - 5);
        return nama + " • " + Logic.sideLabel(e.side)
                + " • " + scope
                + " • " + Logic.formatStaRangeFull(e.start, e.end);
    }

    private static int sideRank(String side) {
        if (Logic.SIDE_LEFT.equals(side)) return 0;
        if (Logic.SIDE_RIGHT.equals(side)) return 1;
        return 2; // Keduanya
    }

    /**
     * Pengecualian urut STA awal menaik (lalu sisi, nama, STA akhir).
     * Pengecualian nama sama di STA berbeda tetap entri terpisah,
     * tidak pernah digabung.
     */
    public static List<Exclusion> sortedExclusions(Project p) {
        List<Exclusion> out = new ArrayList<>(p.exclusions);
        out.sort((a, b) -> {
            int c = Double.compare(a.start, b.start);
            if (c != 0) return c;
            c = Integer.compare(sideRank(a.side), sideRank(b.side));
            if (c != 0) return c;
            String na = a.reason == null ? "" : a.reason.trim();
            String nb = b.reason == null ? "" : b.reason.trim();
            c = na.compareToIgnoreCase(nb);
            if (c != 0) return c;
            return Double.compare(a.end, b.end);
        });
        return out;
    }

    /**
     * Daftar penjelasan pengecualian bernomor otomatis menyesuaikan jumlah:
     * 1 pengecualian -> nomor 1; 2,3,4,5,... -> nomor berurutan urut STA
     * tanpa batas, pengguna tidak mengatur nomor. Tiap lokasi STA satu
     * baris sendiri; bila lebih dari satu, baris terakhir ringkasan total
     * panjang tercatat. Kosong -> "Pengecualian: tidak ada".
     */
    public static List<String> numberedExclusionLines(Project p) {
        List<String> out = new ArrayList<>();
        List<Exclusion> sorted = sortedExclusions(p);
        double total = 0;
        for (int i = 0; i < sorted.size(); i++) {
            Exclusion e = sorted.get(i);
            total += Math.max(0, e.end - e.start);
            out.add((i + 1) + ". " + exclusionLine(p, e)
                    + (e.note == null || e.note.isEmpty() ? "" : " • " + e.note));
        }
        if (out.isEmpty()) out.add("Pengecualian: tidak ada");
        else if (sorted.size() > 1)
            out.add("Total pengecualian: " + Logic.formatMeters(total));
        return out;
    }

    public static class MarkedGap {
        public String side; // LEFT / RIGHT
        public long typeId;
        public double start, end;
    }

    /**
     * Titik ukur STA untuk hitungan volume terpasang (v2.3).
     * Dimensi penampang dalam meter:
     * a1/a2 = lebar atas pasangan kiri/kanan, b1/b2 = lebar bawah
     * pasangan kiri/kanan, H = tinggi dinding, t = tebal/tinggi
     * tambahan di atas H. B1 = lebar bukaan atas saluran dan
     * B2 = lebar dasar saluran: dimensi tercatat opsional saja,
     * tersimpan/dirata-rata/ditampilkan, TIDAK dipakai hitungan
     * volume, plesteran, acian, maupun material.
     * Semua titik digabung: rata-rata tiap dimensi dari semua titik.
     */
    public static class MeasurePoint {
        public long id;
        /** Isian pengguna: cukup angka STA mis. "0+025" (tampil
         *  otomatis "STA 0+025"), atau nama bebas mis. "Titik A". */
        public String name = "";
        /** Label tahap saat titik diukur (v2.4): Pasangan Batu /
         *  Plesteran / Acian. Hanya keterangan; rata-rata dan volume
         *  tetap digabung dari semua titik. Data lama default ini. */
        public String stage = "Pasangan Batu";
        /** Tanggal ukur ISO yyyy-MM-dd. */
        public String date = "";
        public double a1, a2, b1, b2, h, t;
        /** B1 bukaan atas / B2 dasar saluran, tercatat saja; null = kosong. */
        public Double capB1, capB2;
    }

    /**
     * Pengaturan volume terpasang per pekerjaan (v2.3): pilihan tinggi
     * plesteran/acian (H saja / H+t / Manual) dan override panjang
     * manual per sisi (null = otomatis dari segmen).
     */
    public static class VolumeSettings {
        public static final String HEIGHT_H = "H";
        public static final String HEIGHT_HT = "HT";
        public static final String HEIGHT_MANUAL = "MANUAL";
        public String plesterHeightMode = HEIGHT_H;
        public String acianHeightMode = HEIGHT_H;
        public double plesterManualHeight = 0;
        public double acianManualHeight = 0;
        public Double pasanganLeftOverride, pasanganRightOverride;
        public Double plesterLeftOverride, plesterRightOverride;
        public Double acianLeftOverride, acianRightOverride;
    }

    public static class Project {
        /** Nama pekerjaan, mis. "Rehabilitasi Jaringan Tersier". */
        public String name = "";
        public String kabupaten = "";
        public String kecamatan = "";
        public String desa = "";
        public String di = "";
        public String poktan = "";
        /** CPCL meter (panjang saluran satu sisi); 0 = belum diisi/manual STA. */
        public double cpcl = 0;
        public double staStart = 0;
        public double staEnd = 0;
        public List<WorkType> types = new ArrayList<>();
        public List<Segment> segments = new ArrayList<>();
        public List<Exclusion> exclusions = new ArrayList<>();
        public List<MarkedGap> markedGaps = new ArrayList<>();
        /** Titik ukur STA volume terpasang (v2.3); data lama kosong. */
        public List<MeasurePoint> points = new ArrayList<>();
        /** Pengaturan volume terpasang (v2.3); data lama default. */
        public VolumeSettings volume = new VolumeSettings();
        public int colorUnfinished = COLOR_UNFINISHED;
        public int colorExclusion = COLOR_EXCLUSION;
        public int colorUnfilled = COLOR_UNFILLED;
        public long nextId = 100;

        public long newId() { return nextId++; }

        /** Reset volume: kosongkan titik ukur + pengaturan/override. */
        public void resetVolume() {
            points.clear();
            volume = new VolumeSettings();
        }

        /** CPCL efektif: isian CPCL, atau panjang STA lama bila CPCL kosong. */
        public double effectiveCpcl() {
            return cpcl > 0 ? cpcl : Math.max(0, staEnd - staStart);
        }

        /** Total m lari kiri + kanan = 2 x CPCL efektif. */
        public double totalMLari() {
            return Logic.totalMLari(effectiveCpcl());
        }

        /** Samakan STA akhir dengan STA awal + CPCL bila CPCL terisi. */
        public void syncStaEndFromCpcl() {
            if (cpcl > 0) staEnd = Logic.staEndFromCpcl(staStart, cpcl);
        }

        /** Ringkasan lokasi singkat untuk chip daftar pekerjaan. */
        public String locationShort() {
            StringBuilder sb = new StringBuilder();
            if (!poktan.trim().isEmpty()) sb.append("PokTan ").append(poktan.trim());
            if (!di.trim().isEmpty()) {
                if (sb.length() > 0) sb.append(" • ");
                sb.append("D.I. ").append(di.trim());
            }
            if (sb.length() == 0 && !desa.trim().isEmpty())
                sb.append("Desa ").append(desa.trim());
            if (sb.length() == 0 && !name.trim().isEmpty()) sb.append(name.trim());
            return sb.toString();
        }

        public WorkType typeById(long id) {
            for (WorkType t : types) if (t.id == id) return t;
            return types.isEmpty() ? null : types.get(0);
        }

        public List<Logic.Interval> segmentIntervals(String side, long typeId) {
            List<Logic.Interval> out = new ArrayList<>();
            for (Segment s : segments) {
                if (s.typeId != typeId) continue;
                if (Logic.expandSides(s.side).contains(side))
                    out.add(new Logic.Interval(s.start, s.end));
            }
            return out;
        }

        /** Pengecualian pada sisi itu untuk SEMUA jenis (tanpa saring cakupan). */
        public List<Logic.Interval> exclusionIntervals(String side) {
            List<Logic.Interval> out = new ArrayList<>();
            for (Exclusion e : exclusions) {
                if (Logic.expandSides(e.side).contains(side))
                    out.add(new Logic.Interval(e.start, e.end));
            }
            return out;
        }

        /** Pengecualian yang benar-benar mengenai jenis pekerjaan ini di sisi itu. */
        public List<Logic.Interval> exclusionIntervals(String side, long typeId) {
            List<Logic.Interval> out = new ArrayList<>();
            for (Exclusion e : exclusions) {
                if (e.appliesTo(typeId) && Logic.expandSides(e.side).contains(side))
                    out.add(new Logic.Interval(e.start, e.end));
            }
            return out;
        }

        public boolean isGapMarked(String side, long typeId, Logic.Interval gap) {
            for (MarkedGap g : markedGaps) {
                if (g.side.equals(side) && g.typeId == typeId
                        && g.start < gap.end - Logic.EPS && gap.start < g.end - Logic.EPS)
                    return true;
            }
            return false;
        }
    }

    public static List<WorkType> defaultTypes() {
        List<WorkType> t = new ArrayList<>();
        t.add(new WorkType(1, "Galian Tanah", COLOR_GALIAN));
        t.add(new WorkType(2, "Pasangan Batu", COLOR_PASANGAN));
        t.add(new WorkType(3, "Plesteran", COLOR_PLESTERAN));
        t.add(new WorkType(4, "Acian", COLOR_ACIAN));
        return t;
    }

    /** Pekerjaan kosong/0 untuk instalasi baru: pengguna mengisi sendiri. */
    public static Project emptyProject() {
        Project p = new Project();
        p.name = "";
        p.kabupaten = "";
        p.kecamatan = ""; p.desa = "";
        p.di = ""; p.poktan = "";
        p.cpcl = 0;
        p.staStart = 0; p.staEnd = 0;
        p.types = defaultTypes();
        return p;
    }

    /**
     * Judul ekspor: HANYA nama pekerjaan (field lokasi), mis.
     * "Rehabilitasi Jaringan Irigasi Tersier". Nama penamaan daftar
     * kerja (nama penamaan daftar) TIDAK ikut judul karena
     * lokasi/CPCL sudah jelas di kepala LOKASI PEKERJAAN bawahnya.
     * Nama pekerjaan kosong -> judul sopan, bukan nama daftar kerja.
     */
    public static String exportTitle(Project p) {
        String name = p == null || p.name == null ? "" : p.name.trim();
        return name.isEmpty() ? "Strip Map Pekerjaan Irigasi" : name;
    }

    /**
     * Kepala lokasi pekerjaan; field kosong dilewati.
     * Dipakai layar utama, rekap teks, CSV, PNG, dan PDF.
     */
    public static String locationHeader(Project p) {
        StringBuilder sb = new StringBuilder();
        sb.append("LOKASI PEKERJAAN\n");
        appendField(sb, "Nama Pekerjaan", p.name);
        appendField(sb, "Kabupaten", p.kabupaten);
        appendField(sb, "Kecamatan", p.kecamatan);
        appendField(sb, "Desa", p.desa);
        appendField(sb, "D.I.", p.di);
        appendField(sb, "PokTan", p.poktan);
        double cpcl = p.effectiveCpcl();
        if (cpcl > 0) {
            sb.append("• CPCL : ").append(Logic.formatMeters(cpcl))
                    .append(" (kiri ").append(Logic.formatMeters(cpcl))
                    .append(" + kanan ").append(Logic.formatMeters(cpcl))
                    .append(" = ").append(Logic.formatNumberId(p.totalMLari()))
                    .append(" m lari)\n");
        }
        sb.append("• STA : ").append(Logic.formatSta(p.staStart))
                .append(" – ").append(Logic.formatSta(p.staEnd)).append("\n");
        return sb.toString();
    }

    private static void appendField(StringBuilder sb, String label, String value) {
        if (value != null && !value.trim().isEmpty())
            sb.append("• ").append(label).append(" : ").append(value.trim()).append("\n");
    }

    // ---------- JSON (delegasi ke Workspace, logika murni) ----------
    public static String toJson(Project p) {
        return Workspace.projectToJsonString(p);
    }

    public static Project fromJson(String json) {
        return Workspace.projectFromJsonString(json);
    }
}
