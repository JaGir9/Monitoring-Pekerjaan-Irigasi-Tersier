package id.nexcore.stripmap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Logika murni strip map STA: parsing, interval, rekap, warna. Tanpa Android. */
public final class Logic {
    private Logic() {}

    public static final double EPS = 1e-9;

    // ---------- STA ----------
    /** Menerima "0+000", "0+125", "125", "0+125,5", "1+250", dan STA
     *  minus/ke belakang "-0+120", "-1+250", "-120". Ketat: menolak
     *  hex/eksponen/suffix dan bagian meter >=1000 sesudah '+'. */
    public static double parseSta(String raw) {
        if (raw == null) throw new IllegalArgumentException("STA kosong");
        String s = raw.trim().replace(" ", "");
        if (s.isEmpty()) throw new IllegalArgumentException("STA kosong");
        boolean negative = s.startsWith("-");
        if (negative) s = s.substring(1);
        if (s.isEmpty()) throw new IllegalArgumentException("Format STA tidak valid: " + raw);
        double value;
        int plus = s.indexOf('+');
        if (plus >= 0) {
            String kmPart = s.substring(0, plus);
            String mPart = s.substring(plus + 1);
            if (!kmPart.matches("\\d+") || !mPart.matches("\\d+([.,]\\d+)?"))
                throw new IllegalArgumentException("Format STA tidak valid: " + raw);
            double m = Double.parseDouble(mPart.replace(',', '.'));
            if (m >= 1000)
                throw new IllegalArgumentException(
                        "Bagian meter STA harus di bawah 1000: " + raw);
            value = Long.parseLong(kmPart) * 1000.0 + m;
        } else {
            if (!s.matches("\\d+([.,]\\d+)?"))
                throw new IllegalArgumentException("Format STA tidak valid: " + raw);
            value = Double.parseDouble(s.replace(',', '.'));
        }
        if (Double.isNaN(value) || Double.isInfinite(value) || value > 1_000_000)
            throw new IllegalArgumentException("Format STA tidak valid: " + raw);
        return negative ? -value : value;
    }

    /** 125 -> "0+125", -120 -> "-0+120", -1250 -> "-1+250".
     *  Presisi sampai 3 desimal, carry km benar. */
    public static String formatSta(double meters) {
        double rounded = Math.round(meters * 1000.0) / 1000.0;
        if (rounded < 0) return "-" + formatSta(-rounded);
        long km = (long) Math.floor(rounded / 1000.0);
        double rest = rounded - km * 1000.0;
        long whole = (long) Math.floor(rest + 1e-9);
        double frac = rest - whole;
        String base = km + "+" + String.format(Locale.US, "%03d", whole);
        if (frac < 0.0005) return base;
        String f = String.format(Locale.US, "%.3f", frac).substring(2)
                .replaceAll("0+$", "");
        return base + "," + f;
    }

    /** Angka meter gaya Indonesia: 1440 -> "1.440", 720,25 -> "720,25". */
    public static String formatNumberId(double m) {
        boolean neg = m < 0;
        double a = Math.round(Math.abs(m) * 1000.0) / 1000.0;
        long whole = (long) Math.floor(a + 1e-9);
        double frac = a - whole;
        String digits = String.valueOf(whole);
        StringBuilder sb = new StringBuilder();
        if (neg) sb.append('-');
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && (digits.length() - i) % 3 == 0) sb.append('.');
            sb.append(digits.charAt(i));
        }
        if (frac >= 0.0005) {
            String f = String.format(Locale.US, "%.3f", frac).substring(2)
                    .replaceAll("0+$", "");
            if (!f.isEmpty()) sb.append(',').append(f);
        }
        return sb.toString();
    }

    public static String formatMeters(double m) {
        return formatNumberId(m) + " m";
    }

    /**
     * Rentang STA selalu disertai jaraknya, format Indonesia tanpa nol
     * berlebih: "0+000 \u2013 0+007 (7 m)", "0+072 \u2013 0+077,2 (5,2 m)".
     */
    public static String formatStaRange(double start, double end) {
        return formatSta(start) + " \u2013 " + formatSta(end)
                + " (" + formatMeters(Math.max(0, end - start)) + ")";
    }

    /** Format lengkap penjelasan pengecualian: "STA 0+000 - STA 0+010 (10 m)". */
    public static String formatStaRangeFull(double start, double end) {
        return "STA " + formatSta(start) + " - STA " + formatSta(end)
                + " (" + formatMeters(Math.max(0, end - start)) + ")";
    }

    // ---------- CPCL / m lari ----------
    /**
     * CPCL = panjang saluran (satu sisi). Kiri = CPCL, kanan = CPCL,
     * total m lari = 2 x CPCL. Menerima "720", "720,5", "720.5", "720 m".
     */
    public static double parseCpcl(String raw) {
        if (raw == null) throw new IllegalArgumentException("CPCL kosong");
        String s = raw.trim().toLowerCase(Locale.US).replace(" ", "");
        if (s.endsWith("m")) s = s.substring(0, s.length() - 1);
        if (s.isEmpty()) throw new IllegalArgumentException("CPCL kosong");
        double value;
        if (s.matches("\\d{1,3}(\\.\\d{3})+(,\\d+)?")) {
            // Format ribuan Indonesia: 1.440 = 1440 m, bukan 1,44 m.
            value = Double.parseDouble(s.replace(".", "").replace(',', '.'));
        } else if (s.matches("\\d+([.,]\\d+)?")) {
            value = Double.parseDouble(s.replace(',', '.'));
        } else {
            throw new IllegalArgumentException("CPCL tidak valid: " + raw
                    + " (isi angka meter, mis. 720)");
        }
        if (Double.isNaN(value) || Double.isInfinite(value) || value > 1_000_000)
            throw new IllegalArgumentException("CPCL tidak valid: " + raw);
        if (value <= 0)
            throw new IllegalArgumentException("CPCL harus lebih dari 0 m. "
                    + "Kosongkan CPCL bila mau memakai STA akhir manual.");
        return value;
    }

    /** Total m lari kiri + kanan dari CPCL. CPCL 10 -> 20, CPCL 720 -> 1440. */
    public static double totalMLari(double cpcl) {
        return cpcl <= 0 ? 0 : cpcl * 2.0;
    }

    /** STA akhir otomatis dari STA awal + CPCL. */
    public static double staEndFromCpcl(double staStart, double cpcl) {
        if (cpcl <= 0) throw new IllegalArgumentException("CPCL harus lebih dari 0 m");
        return staStart + cpcl;
    }

    public static String formatPercent(double pct) {
        return String.format(Locale.US, "%.1f", pct).replace('.', ',') + "%";
    }

    public static double endFromLength(double start, double length) {
        if (length <= 0) throw new IllegalArgumentException("Panjang harus lebih dari 0");
        return start + length;
    }

    /** null bila valid, pesan kesalahan bila tidak. */
    public static String validateRange(double start, double end) {
        if (Double.isNaN(start) || Double.isNaN(end)) return "STA tidak valid";
        if (end <= start + EPS) return "STA akhir harus lebih besar dari STA awal";
        return null;
    }

    // ---------- Interval ----------
    public static final class Interval {
        public final double start, end;
        public Interval(double start, double end) { this.start = start; this.end = end; }
        public double length() { return Math.max(0, end - start); }
        public boolean overlaps(Interval o) { return start < o.end - EPS && o.start < end - EPS; }
        @Override public String toString() { return formatStaRange(start, end); }
    }

    public static Interval clip(Interval in, double lo, double hi) {
        double s = Math.max(in.start, lo), e = Math.min(in.end, hi);
        return e > s + EPS ? new Interval(s, e) : null;
    }

    /** Gabungkan interval tumpang tindih/bersentuhan agar tidak dobel hitung. */
    public static List<Interval> merge(List<Interval> input) {
        List<Interval> list = new ArrayList<>();
        for (Interval in : input) if (in != null && in.end > in.start + EPS) list.add(in);
        Collections.sort(list, Comparator.comparingDouble(a -> a.start));
        List<Interval> out = new ArrayList<>();
        for (Interval in : list) {
            if (!out.isEmpty() && in.start <= out.get(out.size() - 1).end + EPS) {
                Interval last = out.remove(out.size() - 1);
                out.add(new Interval(last.start, Math.max(last.end, in.end)));
            } else {
                out.add(in);
            }
        }
        return out;
    }

    public static double totalLength(List<Interval> input) {
        double t = 0;
        for (Interval in : merge(input)) t += in.length();
        return t;
    }

    /** base dikurangi semua cuts. */
    public static List<Interval> subtract(List<Interval> base, List<Interval> cuts) {
        List<Interval> result = merge(base);
        for (Interval cut : merge(cuts)) {
            List<Interval> next = new ArrayList<>();
            for (Interval in : result) {
                if (!in.overlaps(cut)) { next.add(in); continue; }
                if (cut.start > in.start + EPS) next.add(new Interval(in.start, cut.start));
                if (cut.end < in.end - EPS) next.add(new Interval(cut.end, in.end));
            }
            result = next;
        }
        return result;
    }

    /** Celah di dalam [lo,hi] yang tidak tertutup occupied maupun exclusions. */
    public static List<Interval> gaps(double lo, double hi,
                                      List<Interval> occupied, List<Interval> exclusions) {
        List<Interval> all = new ArrayList<>();
        all.addAll(occupied);
        all.addAll(exclusions);
        List<Interval> clipped = new ArrayList<>();
        for (Interval in : all) {
            Interval c = clip(in, lo, hi);
            if (c != null) clipped.add(c);
        }
        return subtract(Collections.singletonList(new Interval(lo, hi)), clipped);
    }

    public static boolean anyOverlap(List<Interval> a, List<Interval> b) {
        for (Interval x : a) for (Interval y : b) if (x.overlaps(y)) return true;
        return false;
    }

    // ---------- Rekap ----------
    public static final class Recap {
        public double projectLength, exclusionLength, targetBersih, selesai, belum, persen;
    }

    public static Recap recap(double projStart, double projEnd,
                              List<Interval> segments, List<Interval> exclusions) {
        Recap r = new Recap();
        r.projectLength = Math.max(0, projEnd - projStart);
        List<Interval> exClipped = new ArrayList<>();
        for (Interval in : exclusions) {
            Interval c = clip(in, projStart, projEnd);
            if (c != null) exClipped.add(c);
        }
        r.exclusionLength = totalLength(exClipped);
        r.targetBersih = Math.max(0, r.projectLength - r.exclusionLength);
        List<Interval> segClipped = new ArrayList<>();
        for (Interval in : segments) {
            Interval c = clip(in, projStart, projEnd);
            if (c != null) segClipped.add(c);
        }
        // Selesai = segmen tergabung dikurangi pengecualian (tidak dobel, tidak > target).
        r.selesai = totalLength(subtract(segClipped, exClipped));
        r.belum = Math.max(0, r.targetBersih - r.selesai);
        r.persen = r.targetBersih <= EPS ? 0.0 : (r.selesai / r.targetBersih) * 100.0;
        return r;
    }

    /** Rekap total m lari kiri + kanan untuk satu jenis pekerjaan. */
    public static final class RecapTotal {
        public double cpcl;
        public double targetKiriKotor, targetKananKotor, totalKotor;
        public double pengecualianKiri, pengecualianKanan;
        public double targetBersihKiri, targetBersihKanan, totalBersih;
        public double selesaiKiri, selesaiKanan, selesaiTotal;
        public double sisaTotal, persenTotal;
        public boolean adaPengecualian() {
            return pengecualianKiri > EPS || pengecualianKanan > EPS;
        }
    }

    /**
     * CPCL adalah target kotor tiap sisi; pengecualian per sisi mengurangi
     * target bersih sisi itu dan total bersih m lari. Selesai/sisa/persen
     * dihitung dari target bersih (pengecualian tidak dihitung belum selesai).
     */
    public static RecapTotal recapTotal(double cpcl, double projStart, double projEnd,
                                        List<Interval> segLeft, List<Interval> segRight,
                                        List<Interval> exclLeft, List<Interval> exclRight) {
        Recap left = recap(projStart, projEnd, segLeft, exclLeft);
        Recap right = recap(projStart, projEnd, segRight, exclRight);
        RecapTotal t = new RecapTotal();
        t.cpcl = cpcl > 0 ? cpcl : Math.max(0, projEnd - projStart);
        t.targetKiriKotor = t.cpcl;
        t.targetKananKotor = t.cpcl;
        t.totalKotor = totalMLari(t.cpcl);
        t.pengecualianKiri = left.exclusionLength;
        t.pengecualianKanan = right.exclusionLength;
        t.targetBersihKiri = left.targetBersih;
        t.targetBersihKanan = right.targetBersih;
        t.totalBersih = t.targetBersihKiri + t.targetBersihKanan;
        t.selesaiKiri = left.selesai;
        t.selesaiKanan = right.selesai;
        t.selesaiTotal = t.selesaiKiri + t.selesaiKanan;
        t.sisaTotal = Math.max(0, t.totalBersih - t.selesaiTotal);
        t.persenTotal = t.totalBersih <= EPS ? 0.0
                : (t.selesaiTotal / t.totalBersih) * 100.0;
        return t;
    }

    // ---------- Sisi ----------
    public static final String SIDE_LEFT = "LEFT";
    public static final String SIDE_RIGHT = "RIGHT";
    public static final String SIDE_BOTH = "BOTH";

    public static List<String> expandSides(String side) {
        List<String> out = new ArrayList<>();
        if (SIDE_BOTH.equals(side)) { out.add(SIDE_LEFT); out.add(SIDE_RIGHT); }
        else out.add(side);
        return out;
    }

    public static String sideLabel(String side) {
        if (SIDE_LEFT.equals(side)) return "Kiri";
        if (SIDE_RIGHT.equals(side)) return "Kanan";
        return "Keduanya";
    }

    public static String oppositeSide(String side) {
        if (SIDE_LEFT.equals(side)) return SIDE_RIGHT;
        if (SIDE_RIGHT.equals(side)) return SIDE_LEFT;
        return SIDE_BOTH;
    }

    // ---------- Label di dalam pita/segmen (auto-fit, tidak meluber) ----------
    /**
     * Hasil penataan label yang dijamin muat di dalam kotak pita/segmen.
     * lines disusun bertumpuk ke bawah memanfaatkan tinggi kotak;
     * vertical=true berarti teks diputar -90 derajat di dalam kotak
     * (hanya untuk pita sempit tetapi tinggi). full=true berarti isi
     * lengkap nama + STA + jarak tampil.
     */
    public static final class LabelLayout {
        public final List<String> lines;
        public final double textSize;
        public final boolean vertical;
        public final boolean full;
        public LabelLayout(List<String> lines, double textSize, boolean vertical, boolean full) {
            this.lines = lines; this.textSize = textSize;
            this.vertical = vertical; this.full = full;
        }
        /** Lebar terlebar baris pada ukuran terpilih (estimasi konservatif). */
        public double estWidth() {
            double w = 0;
            for (String s : lines) w = Math.max(w, estTextWidth(s, textSize));
            return w;
        }
        /** Tinggi total tumpukan baris pada ukuran terpilih. */
        public double estHeight() { return lines.size() * textSize * 1.18; }
        /** Benar bila seluruh label berada di dalam kotak (dengan padding). */
        public boolean fitsInside(double boxW, double boxH, double pad) {
            double availW = vertical ? boxH : boxW;
            double availH = vertical ? boxW : boxH;
            return estWidth() <= availW - 2 * pad + 1e-6
                    && estHeight() <= availH - 2 * pad + 1e-6;
        }
    }

    /** Estimasi lebar teks konservatif (huruf kapital/digit lebar). */
    public static double estTextWidth(String s, double textSize) {
        double units = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == ' ') units += 0.34;
            else if (Character.isUpperCase(ch) || Character.isDigit(ch)) units += 0.72;
            else if ("+-\u2013()•,.:/".indexOf(ch) >= 0) units += 0.42;
            else if (ch == 'm' || ch == 'w') units += 0.88;
            else units += 0.58;
        }
        return units * textSize;
    }

    private static double fitSizeFor(List<String> lines, double availW, double availH,
                                     double baseSize) {
        double maxUnits = 0;
        for (String s : lines) maxUnits = Math.max(maxUnits, estTextWidth(s, 1.0));
        double byWidth = maxUnits <= 0 ? baseSize : availW / maxUnits;
        double byHeight = availH / (lines.size() * 1.18);
        return Math.min(baseSize, Math.min(byWidth, byHeight));
    }

    /**
     * Pilih susunan label terbaik yang muat DI DALAM kotak boxW x boxH.
     * Varian lengkap (fullVariants) didahulukan; di antaranya dipilih yang
     * ukuran hurufnya terbesar (paling terbaca), seri -> baris lebih sedikit.
     * Bila tidak ada varian lengkap yang mencapai minSize, varian parsial
     * (mis. jarak saja) dipakai, tetap di dalam kotak. Bila kotak sangat
     * sempit tetapi tinggi, varian vertikal dipertimbangkan. Mengembalikan
     * null hanya bila kotak terlalu kecil untuk teks apa pun.
     */
    public static LabelLayout fitLabel(List<List<String>> fullVariants,
                                       List<List<String>> partialVariants,
                                       List<List<String>> verticalVariants,
                                       double boxW, double boxH,
                                       double baseSize, double minSize) {
        double pad = Math.max(2.0, baseSize * 0.28);
        double availW = boxW - 2 * pad, availH = boxH - 2 * pad;
        if (availW <= 2 || availH <= 2) return null;
        LabelLayout bestFull = bestOf(fullVariants, availW, availH, baseSize, false, true);
        // Pita sempit-tinggi: teks vertikal di dalam pita boleh menang
        // bila jauh lebih terbaca daripada susunan horizontal lengkap.
        if (verticalVariants != null && boxH > boxW * 1.4) {
            LabelLayout bestVert = bestOf(verticalVariants, availH, availW, baseSize, true, true);
            if (bestVert != null && bestVert.textSize >= minSize
                    && (bestFull == null || bestVert.textSize > bestFull.textSize * 1.25))
                return bestVert;
        }
        if (bestFull != null && bestFull.textSize >= minSize) return bestFull;
        LabelLayout bestPartial = bestOf(partialVariants, availW, availH, baseSize, false, false);
        if (bestPartial != null && bestPartial.textSize >= minSize) return bestPartial;
        // Terakhir: yang terbesar di antara lengkap/parsial, dikecilkan
        // sampai benar-benar muat di dalam kotak (tidak pernah meluber).
        LabelLayout best = bestFull;
        if (bestPartial != null && (best == null || bestPartial.textSize > best.textSize))
            best = bestPartial;
        if (best == null || best.textSize < baseSize * 0.32) return null;
        return best;
    }

    private static LabelLayout bestOf(List<List<String>> variants, double availW, double availH,
                                      double baseSize, boolean vertical, boolean full) {
        if (variants == null) return null;
        LabelLayout best = null;
        for (List<String> lines : variants) {
            if (lines == null || lines.isEmpty()) continue;
            double size = fitSizeFor(lines, availW, availH, baseSize);
            if (best == null || size > best.textSize + 1e-9
                    || (Math.abs(size - best.textSize) <= 1e-9
                            && lines.size() < best.lines.size()))
                best = new LabelLayout(new ArrayList<>(lines), size, vertical, full);
        }
        return best;
    }

    private static List<List<String>> nameVariants(String name) {
        List<List<String>> out = new ArrayList<>();
        out.add(Collections.singletonList(name));
        String[] words = name.trim().split("\\s+");
        if (words.length > 1) {
            List<String> perWord = new ArrayList<>();
            Collections.addAll(perWord, words);
            out.add(perWord);
            // Belah dua kelompok kata (mis. "BANGUNAN" / "LAMA BANGET").
            for (int k = 1; k < words.length; k++) {
                List<String> two = new ArrayList<>();
                two.add(joinWords(words, 0, k));
                two.add(joinWords(words, k, words.length));
                if (!out.contains(two)) out.add(two);
            }
        }
        return out;
    }

    private static String joinWords(String[] words, int from, int to) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < to; i++) {
            if (i > from) sb.append(' ');
            sb.append(words[i]);
        }
        return sb.toString();
    }

    /**
     * Varian label pengecualian lengkap: nama + STA + jarak, disusun
     * bertumpuk ke bawah. Contoh pita 2 baris:
     * BANGUNAN / LAMA / STA 0+010 \u2013 / 0+015 / (5 m).
     */
    public static List<List<String>> exclusionFullVariants(String reason, double start, double end) {
        String name = reason == null ? "" : reason.trim().toUpperCase(Locale.US);
        String staA = formatSta(start), staB = formatSta(end);
        String dist = "(" + formatMeters(Math.max(0, end - start)) + ")";
        List<List<String>> staVariants = new ArrayList<>();
        staVariants.add(Arrays.asList("STA " + staA + " \u2013 " + staB, dist));
        staVariants.add(Arrays.asList("STA " + staA + " \u2013", staB, dist));
        staVariants.add(Arrays.asList("STA " + staA, "\u2013 " + staB, dist));
        staVariants.add(Collections.singletonList(
                "STA " + staA + " \u2013 " + staB + " " + dist));
        List<List<String>> out = new ArrayList<>();
        for (List<String> nameLines : nameVariants(name))
            for (List<String> staLines : staVariants) {
                List<String> lines = new ArrayList<>(nameLines);
                lines.addAll(staLines);
                out.add(lines);
            }
        return out;
    }

    /** Varian parsial pengecualian untuk pita sangat kecil: tetap di dalam. */
    public static List<List<String>> exclusionPartialVariants(String reason, double start, double end) {
        String name = reason == null ? "" : reason.trim().toUpperCase(Locale.US);
        String dist = "(" + formatMeters(Math.max(0, end - start)) + ")";
        List<List<String>> out = new ArrayList<>();
        for (List<String> nameLines : nameVariants(name)) {
            List<String> lines = new ArrayList<>(nameLines);
            lines.add(dist);
            out.add(lines);
        }
        out.add(Collections.singletonList(dist));
        out.add(Collections.singletonList(name));
        return out;
    }

    /** Varian vertikal (diputar) untuk pita sempit tetapi tinggi. */
    public static List<List<String>> exclusionVerticalVariants(String reason, double start, double end) {
        String name = reason == null ? "" : reason.trim().toUpperCase(Locale.US);
        String dist = "(" + formatMeters(Math.max(0, end - start)) + ")";
        List<List<String>> out = new ArrayList<>();
        out.add(Collections.singletonList(name + " \u2022 STA " + formatSta(start)
                + " \u2013 " + formatSta(end) + " " + dist));
        out.add(Collections.singletonList(name + " " + dist));
        return out;
    }

    /** Label pengecualian auto-fit di dalam pita boxW x boxH. */
    public static LabelLayout fitExclusionLabel(String reason, double start, double end,
                                                double boxW, double boxH, double baseSize) {
        return fitLabel(exclusionFullVariants(reason, start, end),
                exclusionPartialVariants(reason, start, end),
                exclusionVerticalVariants(reason, start, end),
                boxW, boxH, baseSize, baseSize * 0.52);
    }

    /** Label segmen auto-fit di dalam segmen: STA+jarak, sempit jarak saja. */
    public static LabelLayout fitSegmentLabel(double start, double end,
                                              double boxW, double boxH, double baseSize) {
        return fitSegmentLabel(start, end, "", boxW, boxH, baseSize);
    }

    /** Label segmen per tanggal update: STA+jarak+tanggal bila muat. */
    public static LabelLayout fitSegmentLabel(double start, double end, String dateIso,
                                              double boxW, double boxH, double baseSize) {
        List<List<String>> full = new ArrayList<>();
        String date = formatDateId(dateIso);
        if (!date.isEmpty()) {
            // Tanggal didahulukan bila muat terbaca, walau hurufnya
            // sedikit lebih kecil daripada label tanpa tanggal.
            List<List<String>> withDate = new ArrayList<>();
            withDate.add(Arrays.asList(formatStaRange(start, end), date));
            withDate.add(Arrays.asList(formatSta(start) + " \u2013 " + formatSta(end),
                    "(" + formatMeters(Math.max(0, end - start)) + ")", date));
            LabelLayout dated = fitLabel(withDate, null, null,
                    boxW, boxH, baseSize, baseSize * 0.52);
            if (dated != null && dated.full) return dated;
        }
        full.add(Collections.singletonList(formatStaRange(start, end)));
        full.add(Arrays.asList(formatSta(start) + " \u2013 " + formatSta(end),
                "(" + formatMeters(Math.max(0, end - start)) + ")"));
        // Segmen pendek di halaman detail: STA tetap lengkap bertumpuk,
        // tidak disingkat hanya menjadi jaraknya.
        full.add(Arrays.asList(formatSta(start) + " \u2013", formatSta(end),
                "(" + formatMeters(Math.max(0, end - start)) + ")"));
        full.add(Arrays.asList(formatSta(start), "\u2013 " + formatSta(end),
                "(" + formatMeters(Math.max(0, end - start)) + ")"));
        List<List<String>> partial = new ArrayList<>();
        partial.add(Collections.singletonList(formatMeters(Math.max(0, end - start))));
        return fitLabel(full, partial, null, boxW, boxH, baseSize, baseSize * 0.52);
    }

    // ---------- Warna ----------
    public static int parseHexColor(String hex) {
        if (hex == null) throw new IllegalArgumentException("Warna kosong");
        String s = hex.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() != 6) throw new IllegalArgumentException("Warna hex harus 6 digit, mis. #1E88E5");
        try {
            return 0xFF000000 | Integer.parseInt(s, 16);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Warna hex tidak valid: " + hex);
        }
    }

    public static String toHexColor(int color) {
        return String.format(Locale.US, "#%06X", color & 0xFFFFFF);
    }

    /** Jarak warna RGB 0..441. */
    public static double colorDistance(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF);
        int dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF);
        int db = (a & 0xFF) - (b & 0xFF);
        return Math.sqrt(dr * dr + dg * dg + db * db);
    }

    public static final double SIMILAR_THRESHOLD = 60.0;

    public static boolean isSimilarColor(int a, int b) {
        return colorDistance(a, b) < SIMILAR_THRESHOLD;
    }

    public static final int[] EXTRA_PALETTE = {
        0xFF8E24AA, 0xFF00897B, 0xFFD81B60, 0xFF3949AB, 0xFF7CB342,
        0xFFFB8C00, 0xFF00ACC1, 0xFF5E35B1, 0xFFC0CA33, 0xFF6D4C41
    };

    /** Warna pertama dari palet ekstra yang belum dipakai / tidak mirip. */
    public static int nextUnusedColor(List<Integer> used) {
        for (int c : EXTRA_PALETTE) {
            boolean ok = true;
            for (int u : used) if (isSimilarColor(c, u)) { ok = false; break; }
            if (ok) return c;
        }
        return EXTRA_PALETTE[used.size() % EXTRA_PALETTE.length];
    }
    // ---------- Responsif (v1.5) ----------
    /** Lebar efektif setelah memperhitungkan skala font sistem. */
    public static double effectiveWidthDp(double widthDp, double fontScale) {
        double fs = fontScale <= 0 ? 1.0 : Math.max(0.7, Math.min(2.0, fontScale));
        return Math.max(0, widthDp) / fs;
    }

    /**
     * Kolom grid tombol aksi menyesuaikan lebar + font:
     * HP portrait (~360dp) 2, landscape (~700dp) 4, tablet 4,
     * sangat sempit / font sangat besar 1.
     */
    public static int actionColumns(double widthDp, double fontScale) {
        double eff = effectiveWidthDp(widthDp, fontScale);
        if (eff < 300) return 1;
        if (eff < 500) return 2;
        if (eff < 660) return 3;
        return 4;
    }

    /** Kolom legenda warna: 1 sempit, 2 HP, 3-4 lebar/tablet. */
    public static int legendColumns(double widthDp, double fontScale) {
        double eff = effectiveWidthDp(widthDp, fontScale);
        if (eff < 300) return 1;
        if (eff < 540) return 2;
        if (eff < 760) return 3;
        return 4;
    }

    /** Kolom palet warna di dialog: 4 sempit, 6 normal, 9 lebar. */
    public static int paletteColumns(double widthDp, double fontScale) {
        double eff = effectiveWidthDp(widthDp, fontScale);
        if (eff < 320) return 4;
        if (eff < 620) return 6;
        return 9;
    }

    /** Lebar kolom label baris strip map (dp): proporsional, dibatasi. */
    public static int labelColumnWidthDp(double widthDp) {
        double w = Math.max(0, widthDp) * 0.30;
        return (int) Math.round(Math.max(82, Math.min(150, w)));
    }

    /** Lebar dialog (dp): hampir selebar layar di HP, dibatasi di tablet. */
    public static int dialogWidthDp(double widthDp) {
        double w = Math.max(0, widthDp);
        return (int) Math.round(Math.max(160, Math.min(w - 24, 560)));
    }

    /** Maksimal baris pekerjaan yang terlihat di dropdown (v1.6). */
    public static final int DROPDOWN_MAX_VISIBLE_ROWS = 5;

    /**
     * Tinggi maksimum daftar dropdown pekerjaan: maks ~50% tinggi layar
     * yang tersedia (v1.6). Tanpa lantai buatan agar batas 50% selalu
     * benar, termasuk landscape dan font besar.
     */
    public static int dropdownMaxHeightDp(double heightDp) {
        return (int) Math.round(Math.max(0, heightDp) * 0.50);
    }

    /**
     * Tinggi area daftar yang terlihat (dp): min(tinggi 5 baris pertama,
     * 50% layar). Pekerjaan &lt;=5 tampil semua; lebih dari itu sisanya
     * di-scroll di dalam daftar. Tinggi baris sudah termasuk jarak antar
     * baris; padding kotak daftar ditambahkan pemanggil ke tiap ujung
     * lewat {@code extraDp}.
     */
    public static double dropdownVisibleHeightDp(List<Double> rowHeightsDp,
                                                 double extraDp,
                                                 double screenHeightDp) {
        if (rowHeightsDp == null || rowHeightsDp.isEmpty()) return 0;
        double sum = Math.max(0, extraDp);
        int n = Math.min(DROPDOWN_MAX_VISIBLE_ROWS, rowHeightsDp.size());
        for (int i = 0; i < n; i++) sum += Math.max(0, rowHeightsDp.get(i));
        return Math.min(sum, dropdownMaxHeightDp(screenHeightDp));
    }

    /** Total tinggi semua baris + padding kotak (dp). */
    public static double dropdownTotalHeightDp(List<Double> rowHeightsDp, double extraDp) {
        if (rowHeightsDp == null || rowHeightsDp.isEmpty()) return 0;
        double sum = Math.max(0, extraDp);
        for (double h : rowHeightsDp) sum += Math.max(0, h);
        return sum;
    }

    /** Daftar perlu di-scroll bila total isi melebihi area terlihat. */
    public static boolean dropdownNeedsScroll(double totalHeightDp, double visibleHeightDp) {
        return totalHeightDp > visibleHeightDp + 0.5;
    }

    /**
     * Posisi scroll awal (dp) agar pekerjaan aktif terlihat penuh saat
     * daftar dibuka, dengan gerakan seminimal mungkin dari atas.
     * Aktif yang sudah terlihat -> 0; aktif di bawah -> geser secukupnya;
     * tidak pernah melewati ujung bawah daftar.
     */
    public static double dropdownInitialScrollDp(List<Double> rowHeightsDp,
                                                 double extraTopDp,
                                                 int activeIndex,
                                                 double visibleHeightDp) {
        if (rowHeightsDp == null || rowHeightsDp.isEmpty() || visibleHeightDp <= 0) return 0;
        int idx = Math.max(0, Math.min(activeIndex, rowHeightsDp.size() - 1));
        double top = Math.max(0, extraTopDp);
        for (int i = 0; i < idx; i++) top += Math.max(0, rowHeightsDp.get(i));
        double bottom = top + Math.max(0, rowHeightsDp.get(idx));
        if (bottom <= visibleHeightDp) return 0;
        double total = dropdownTotalHeightDp(rowHeightsDp, extraTopDp);
        double maxScroll = Math.max(0, total - visibleHeightDp);
        return Math.min(bottom - visibleHeightDp, maxScroll);
    }

    /**
     * Tinggi daftar pekerjaan di dialog pemilih (v1.8): tetap maks
     * 5 baris / ~50% layar, dan dibatasi lagi agar judul + kolom cari
     * + tombol dialog selalu muat (landscape/keyboard). Daftar di
     * dialog terpisah: tidak ada nested scroll dengan halaman utama,
     * jadi gesture scroll tidak bisa macet oleh induk halaman.
     */
    public static double jobPickerDialogListHeightDp(List<Double> rowHeightsDp,
                                                     double extraDp,
                                                     double availableHeightDp) {
        double visible = dropdownVisibleHeightDp(
                rowHeightsDp, extraDp, availableHeightDp);
        if (visible <= 0) return 0;
        double fitCap = Math.max(72, availableHeightDp - 170);
        return Math.min(visible, fitCap);
    }

    /**
     * Indikator tepi: [ada isi tersembunyi di atas, ada di bawah].
     * Di ujung atas/bawah indikator sisi itu hilang.
     */
    public static boolean[] dropdownEdgeIndicators(double scrollYDp,
                                                   double visibleHeightDp,
                                                   double totalHeightDp) {
        boolean top = scrollYDp > 0.5;
        boolean bottom = scrollYDp + visibleHeightDp < totalHeightDp - 0.5;
        return new boolean[]{top, bottom};
    }

    /** Padding horizontal konten: tablet dibatasi lebar bacanya. */
    public static int contentPaddingDp(double widthDp) {
        double w = Math.max(0, widthDp);
        if (w < 340) return 10;
        if (w <= 900) return 14;
        return (int) Math.round((w - 900) / 2.0 + 14);
    }

    /** Ukuran huruf dasar menyesuaikan lebar; sp tetap mengikuti font sistem. */
    public static float responsiveTextSize(float base, double widthDp) {
        if (widthDp < 340) return Math.max(11f, base - 1.5f);
        if (widthDp > 700) return base + 1f;
        return base;
    }

    /** Baris-baris tombol: jumlah baris untuk n tombol dan kolom tertentu. */
    public static int gridRows(int count, int columns) {
        if (count <= 0) return 0;
        int cols = Math.max(1, columns);
        return (count + cols - 1) / cols;
    }

    // ---------- Pemilih pekerjaan dropdown (v1.5) ----------
    /** Keadaan dropdown: tertutup tampil 1 aktif, ketuk membuka ke bawah. */
    public static final class JobPickerState {
        public boolean open = false;
        public void open() { open = true; }
        public void toggle() { open = !open; }
        public void close() { open = false; }
        /** Memilih pekerjaan selalu menutup daftar. */
        public long select(long id) { open = false; return id; }
    }

    /**
     * Kumulatif keseluruhan (v1.6): gabung interval yang nyambung
     * (bersentuhan di ujung / tumpang tindih), lalu potong oleh
     * pengecualian sehingga yang terpotong tetap batang terpisah.
     * Celah kosong juga tidak digabung melompatinya.
     */
    public static List<Interval> cumulativeIntervals(List<Interval> segments,
                                                     List<Interval> exclusions) {
        List<Interval> merged = merge(segments == null
                ? new ArrayList<>() : segments);
        if (exclusions == null || exclusions.isEmpty()) return merged;
        return subtract(merged, exclusions);
    }

    /** Tanggal ISO yyyy-MM-dd -> tampilan Indonesia dd-MM-yyyy. Kosong tetap kosong. */
    public static String formatDateId(String iso) {
        if (iso == null || iso.trim().isEmpty()) return "";
        String[] p = iso.trim().split("-");
        if (p.length != 3) return iso.trim();
        return p[2] + "-" + p[1] + "-" + p[0];
    }

    /**
     * Parse tanggal isian Indonesia dd-MM-yyyy / dd/MM/yyyy (atau ISO)
     * menjadi ISO yyyy-MM-dd. Kosong -> "" (tanggal belum diisi).
     * Tanggal kalender tidak valid ditolak.
     */
    public static String parseDateId(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        String s = raw.trim().replace('/', '-');
        String[] p = s.split("-");
        if (p.length != 3) throw new IllegalArgumentException(
                "Format tanggal tidak valid: " + raw + " (mis. 26-12-2026)");
        int d, m, y;
        try {
            if (p[0].length() == 4) { y = Integer.parseInt(p[0]); m = Integer.parseInt(p[1]); d = Integer.parseInt(p[2]); }
            else { d = Integer.parseInt(p[0]); m = Integer.parseInt(p[1]); y = Integer.parseInt(p[2]); }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "Format tanggal tidak valid: " + raw + " (mis. 26-12-2026)");
        }
        if (y < 1900 || y > 2200 || m < 1 || m > 12 || d < 1 || d > 31)
            throw new IllegalArgumentException("Tanggal tidak valid: " + raw);
        int[] days = {31, isLeap(y) ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};
        if (d > days[m - 1])
            throw new IllegalArgumentException("Tanggal tidak valid: " + raw);
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d);
    }

    private static boolean isLeap(int y) {
        return (y % 4 == 0 && y % 100 != 0) || y % 400 == 0;
    }

    /**
     * Pencarian pekerjaan (v1.6): kata kunci cocok bila muncul di salah
     * satu field (nama/label, pekerjaan, kabupaten, kecamatan, desa,
     * D.I., PokTan, CPCL), tidak peka huruf besar/kecil. Kata kunci
     * kosong cocok semua. Beberapa kata: semua kata harus ketemu
     * (boleh di field berbeda), mis. "contoh 100".
     */
    public static boolean jobMatchesSearch(String query, String... fields) {
        if (query == null || query.trim().isEmpty()) return true;
        StringBuilder hay = new StringBuilder();
        if (fields != null) for (String f : fields)
            if (f != null) hay.append(' ').append(f.toLowerCase(Locale.ROOT));
        String h = hay.toString();
        for (String word : query.trim().toLowerCase(Locale.ROOT).split("\\s+"))
            if (!h.contains(word)) return false;
        return true;
    }

    /** Teks ringkasan 1 pekerjaan untuk pemilih/daftar (membungkus, tak terpotong). */
    public static String jobSummaryText(String label, String locationShort,
                                        double cpcl, double totalMLari,
                                        double staStart, double staEnd, boolean active) {
        StringBuilder sb = new StringBuilder();
        if (active) sb.append("\u25cf ");
        sb.append(label == null ? "" : label);
        if (locationShort != null && !locationShort.trim().isEmpty())
            sb.append("\n").append(locationShort.trim());
        sb.append("\nCPCL ").append(formatMeters(cpcl))
                .append(" \u2022 ").append(formatNumberId(totalMLari)).append(" m lari")
                .append(" \u2022 STA ").append(formatSta(staStart))
                .append("\u2013").append(formatSta(staEnd));
        return sb.toString();
    }

}
