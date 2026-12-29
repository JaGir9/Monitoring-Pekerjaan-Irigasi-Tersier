package id.nexcore.stripmap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Tes logika JVM bernama. Setiap kasus dihitung satu. */
public class LogicTest {
    static int passed = 0, failed = 0;

    static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("LULUS  " + name); }
        else { failed++; System.out.println("GAGAL  " + name); }
    }

    static boolean close(double a, double b) { return Math.abs(a - b) < 1e-6; }

    static Logic.Interval iv(double s, double e) { return new Logic.Interval(s, e); }

    public static void main(String[] args) {
        // Parse STA
        check("parse 0+000 = 0", close(Logic.parseSta("0+000"), 0));
        check("parse 0+125 = 125", close(Logic.parseSta("0+125"), 125));
        check("parse 125 polos = 125", close(Logic.parseSta("125"), 125));
        check("parse 0+125.5 titik desimal", close(Logic.parseSta("0+125.5"), 125.5));
        check("parse 0+125,5 koma desimal", close(Logic.parseSta("0+125,5"), 125.5));
        check("parse 1+250 = 1250", close(Logic.parseSta("1+250"), 1250));
        check("parse STA invalid ditolak", throwsParse("abc"));
        check("parse STA negatif polos -5 = -5", close(Logic.parseSta("-5"), -5));

        // Format STA
        check("format 125 -> 0+125", Logic.formatSta(125).equals("0+125"));
        check("format 125.5 -> 0+125,5", Logic.formatSta(125.5).equals("0+125,5"));
        check("format 1250 -> 1+250", Logic.formatSta(1250).equals("1+250"));
        check("format 0 -> 0+000", Logic.formatSta(0).equals("0+000"));

        // Panjang segmen
        check("panjang dari STA 0+060-0+080 = 20",
                close(iv(Logic.parseSta("0+060"), Logic.parseSta("0+080")).length(), 20));
        check("STA akhir dari awal+panjang 50+50=100",
                close(Logic.endFromLength(50, 50), 100));
        check("panjang nol ditolak", throwsLength());

        // Validasi
        check("validasi STA akhir<=awal ditolak", Logic.validateRange(80, 80) != null);
        check("validasi STA akhir<awal ditolak", Logic.validateRange(80, 60) != null);
        check("validasi rentang benar diterima", Logic.validateRange(60, 80) == null);

        // Gabung interval tumpang tindih
        List<Logic.Interval> merged = Logic.merge(Arrays.asList(iv(0, 60), iv(40, 100), iv(150, 200)));
        check("gabung tumpang tindih jadi 2 interval", merged.size() == 2);
        check("total gabungan tidak dobel hitung = 150",
                close(Logic.totalLength(Arrays.asList(iv(0, 60), iv(40, 100), iv(150, 200))), 150));
        check("interval bersentuhan tergabung",
                Logic.merge(Arrays.asList(iv(0, 50), iv(50, 100))).size() == 1);

        // Deteksi celah tengah
        List<Logic.Interval> gaps = Logic.gaps(0, 200,
                Arrays.asList(iv(0, 60), iv(88, 200)), Arrays.asList(iv(80, 88)));
        check("celah tengah terdeteksi 1", gaps.size() == 1);
        check("celah tengah 0+060-0+080 = 20 m",
                gaps.size() == 1 && close(gaps.get(0).start, 60) && close(gaps.get(0).end, 80)
                        && close(gaps.get(0).length(), 20));
        check("tanpa segmen celah = seluruh rentang",
                Logic.gaps(0, 200, new ArrayList<>(), new ArrayList<>()).size() == 1);

        // Contoh utama: plesteran kiri + jalan umum
        Logic.Recap r = Logic.recap(0, 200,
                Arrays.asList(iv(0, 60), iv(88, 200)), Arrays.asList(iv(80, 88)));
        check("contoh target bersih 192", close(r.targetBersih, 192));
        check("contoh selesai 172", close(r.selesai, 172));
        check("contoh belum 20", close(r.belum, 20));
        check("contoh pengecualian 8", close(r.exclusionLength, 8));
        check("contoh progres 89,6%", Logic.formatPercent(r.persen).equals("89,6%"));

        // Pengecualian mengurangi target, bukan menambah belum
        Logic.Recap r2 = Logic.recap(0, 200, Arrays.asList(iv(0, 192)), Arrays.asList(iv(80, 88)));
        check("segmen menabrak pengecualian tidak dobel: selesai 184", close(r2.selesai, 184));
        check("belum sesudah pengecualian = 8", close(r2.belum, 8));

        // Sisi Keduanya
        check("Keduanya masuk kiri+kanan", Logic.expandSides(Logic.SIDE_BOTH).size() == 2
                && Logic.expandSides(Logic.SIDE_BOTH).contains(Logic.SIDE_LEFT)
                && Logic.expandSides(Logic.SIDE_BOTH).contains(Logic.SIDE_RIGHT));
        check("Kiri hanya kiri", Logic.expandSides(Logic.SIDE_LEFT).size() == 1);
        check("sisi lawan kiri adalah kanan",
                Logic.oppositeSide(Logic.SIDE_LEFT).equals(Logic.SIDE_RIGHT));

        // Warna
        int biru = Logic.parseHexColor("#1E88E5");
        check("parse hex warna", (biru & 0xFFFFFF) == 0x1E88E5);
        check("format hex warna", Logic.toHexColor(biru).equals("#1E88E5"));
        check("warna sama terdeteksi mirip", Logic.isSimilarColor(biru, biru));
        check("warna hampir sama terdeteksi mirip",
                Logic.isSimilarColor(biru, Logic.parseHexColor("#1E88E0")));
        check("biru vs hijau default tidak mirip",
                !Logic.isSimilarColor(biru, Logic.parseHexColor("#43A047")));
        check("cokelat vs oranye default tidak mirip",
                !Logic.isSimilarColor(Logic.parseHexColor("#8D5A2B"), Logic.parseHexColor("#F28C28")));
        int baru = Logic.nextUnusedColor(Arrays.asList(
                Logic.parseHexColor("#8D5A2B"), Logic.parseHexColor("#F28C28"),
                biru, Logic.parseHexColor("#43A047")));
        check("jenis baru dapat warna belum dipakai/mirip",
                !Logic.isSimilarColor(baru, biru)
                        && !Logic.isSimilarColor(baru, Logic.parseHexColor("#43A047")));

        // Tumpang tindih
        check("deteksi tumpang tindih segmen vs pengecualian",
                Logic.anyOverlap(Arrays.asList(iv(0, 100)), Arrays.asList(iv(80, 88))));
        check("tidak tumpang tindih bila bersentuhan di ujung",
                !Logic.anyOverlap(Arrays.asList(iv(0, 80)), Arrays.asList(iv(80, 88))));


        // ---------- Multi pekerjaan / lokasi (v1.1) ----------
        String v1json = "{\"version\":1,\"name\":\"Saluran Contoh\",\"di\":\"D.I. Contoh\","
                + "\"poktan\":\"PokTan Contoh\",\"staStart\":0,\"staEnd\":250,\"nextId\":120,"
                + "\"colorUnfinished\":-1431658,\"colorExclusion\":-13158644,\"colorUnfilled\":-4342338,"
                + "\"types\":[{\"id\":3,\"name\":\"Plesteran\",\"color\":-14776027,\"defaultColor\":-14776027}],"
                + "\"segments\":[{\"id\":101,\"side\":\"LEFT\",\"typeId\":3,\"start\":0,\"end\":60,\"note\":\"lama\"}],"
                + "\"exclusions\":[{\"id\":102,\"side\":\"BOTH\",\"start\":80,\"end\":88,\"reason\":\"Jalan Umum\",\"note\":\"\"}],"
                + "\"markedGaps\":[{\"side\":\"LEFT\",\"typeId\":3,\"start\":60,\"end\":80}]}";
        Workspace mig = Workspace.fromJson(v1json);
        check("migrasi v1 jadi satu Pekerjaan 1",
                mig.entries.size() == 1 && mig.activeEntry().label.equals("Pekerjaan 1"));
        check("migrasi v1 data proyek terbawa utuh",
                mig.activeProject().name.equals("Saluran Contoh")
                        && mig.activeProject().poktan.equals("PokTan Contoh")
                        && close(mig.activeProject().staEnd, 250)
                        && mig.activeProject().segments.size() == 1
                        && mig.activeProject().exclusions.size() == 1
                        && mig.activeProject().markedGaps.size() == 1);
        check("migrasi v1 warna terbawa", mig.activeProject().types.get(0).color == -14776027);

        Workspace w = Workspace.fromJson(v1json);
        Workspace.Entry kedua = w.addNew();
        check("pekerjaan baru bernama Pekerjaan 2 dan aktif",
                kedua.label.equals("Pekerjaan 2") && w.activeEntry() == kedua
                        && w.entries.size() == 2);
        check("pekerjaan baru kosong dengan jenis default",
                kedua.project.segments.isEmpty() && kedua.project.types.size() == 4);
        kedua.project.name = "Saluran Contoh Dua";
        kedua.project.staEnd = 600;
        Model.Segment segBaru = new Model.Segment();
        segBaru.id = kedua.project.newId(); segBaru.side = Logic.SIDE_RIGHT;
        segBaru.typeId = 4; segBaru.start = 0; segBaru.end = 40; segBaru.note = "";
        kedua.project.segments.add(segBaru);
        w.setActive(w.entries.get(0).id);
        check("pindah pekerjaan tidak mencampur data",
                w.activeProject().name.equals("Saluran Contoh")
                        && w.activeProject().segments.size() == 1
                        && close(w.activeProject().staEnd, 250));
        check("nama ekspor memakai pekerjaan aktif",
                w.exportBaseName().startsWith("Pekerjaan-1"));
        w.setActive(kedua.id);
        check("nama ekspor berubah mengikuti pekerjaan aktif",
                w.exportBaseName().startsWith("Pekerjaan-2"));

        Workspace.Entry salinan = w.duplicate(kedua.id);
        check("duplikat jadi aktif dengan label salinan unik",
                salinan.label.equals("Pekerjaan 2 (salinan)") && w.activeEntry() == salinan);
        salinan.project.segments.get(0).end = 99;
        salinan.project.types.get(0).color = 0xFF000000;
        check("ubah salinan tidak mengubah aslinya",
                close(kedua.project.segments.get(0).end, 40)
                        && kedua.project.types.get(0).color != 0xFF000000);
        Workspace.Entry salinan2 = w.duplicate(kedua.id);
        check("duplikat kedua labelnya tidak bentrok",
                salinan2.label.equals("Pekerjaan 2 (salinan) 2"));

        check("ganti nama kosong ditolak", !w.rename(kedua.id, "  "));
        check("ganti nama lokasi diterima", w.rename(kedua.id, "PokTan Contoh Dua")
                && kedua.label.equals("PokTan Contoh Dua"));
        Workspace.Entry ketiga = w.addNew();
        check("nama default tidak bentrok sesudah ganti nama",
                ketiga.label.equals("Pekerjaan 2") || ketiga.label.equals("Pekerjaan 3"));

        String v2json = w.toJson();
        Workspace pulih = Workspace.fromJson(v2json);
        check("roundtrip v2 jumlah pekerjaan dan aktif terbawa",
                pulih.entries.size() == w.entries.size()
                        && pulih.activeEntry().label.equals(w.activeEntry().label));
        check("roundtrip v2 isi tiap pekerjaan terpisah",
                pulih.entries.get(0).project.name.equals("Saluran Contoh")
                        && pulih.entryById(kedua.id).project.name.equals("Saluran Contoh Dua"));

        Workspace satu = Workspace.initial();
        check("hapus pekerjaan terakhir dicegah",
                !satu.delete(satu.activeId) && satu.entries.size() == 1);
        check("instalasi baru Pekerjaan 1 kosong/0",
                satu.activeEntry().label.equals("Pekerjaan 1")
                        && satu.activeProject().name.isEmpty()
                        && satu.activeProject().kabupaten.isEmpty()
                        && satu.activeProject().kecamatan.isEmpty()
                        && satu.activeProject().desa.isEmpty()
                        && satu.activeProject().di.isEmpty()
                        && satu.activeProject().poktan.isEmpty()
                        && close(satu.activeProject().cpcl, 0)
                        && close(satu.activeProject().staStart, 0)
                        && close(satu.activeProject().staEnd, 0)
                        && close(satu.activeProject().totalMLari(), 0)
                        && satu.activeProject().segments.isEmpty()
                        && satu.activeProject().exclusions.isEmpty()
                        && satu.activeProject().markedGaps.isEmpty());
        Logic.RecapTotal rekapKosong = Logic.recapTotal(0, 0, 0,
                new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        check("rekap instalasi baru semua 0",
                close(rekapKosong.selesaiTotal, 0) && close(rekapKosong.sisaTotal, 0)
                        && close(rekapKosong.totalBersih, 0)
                        && Logic.formatPercent(rekapKosong.persenTotal).equals("0,0%"));
        Workspace hapus = Workspace.fromJson(v1json);
        Workspace.Entry h2 = hapus.addNew();
        check("hapus pekerjaan aktif pindah ke tetangga",
                hapus.delete(h2.id) && hapus.entries.size() == 1
                        && hapus.activeEntry().label.equals("Pekerjaan 1"));
        check("JSON rusak jatuh ke Pekerjaan 1 kosong",
                Workspace.fromJson("{rusak").entries.size() == 1);
        Workspace reset = Workspace.fromJson(v1json);
        reset.addNew();
        reset.replaceActiveProject(Model.emptyProject());
        check("reset hanya mengosongkan pekerjaan aktif",
                reset.activeProject().segments.isEmpty()
                        && reset.entries.get(0).project.segments.size() == 1);

        // ---------- Lokasi + CPCL m lari (v1.2) ----------
        check("CPCL 10 -> total 20 m lari", close(Logic.totalMLari(10), 20));
        check("CPCL 720 -> total 1.440 m lari", close(Logic.totalMLari(720), 1440));
        check("format 1440 -> 1.440", Logic.formatNumberId(1440).equals("1.440"));
        check("format CPCL 720 m", Logic.formatMeters(720).equals("720 m"));
        check("parse CPCL 720", close(Logic.parseCpcl("720"), 720));
        check("parse CPCL koma desimal 720,5", close(Logic.parseCpcl("720,5"), 720.5));
        check("parse CPCL dengan satuan m", close(Logic.parseCpcl("720 m"), 720));
        check("CPCL nol ditolak", throwsCpcl("0"));
        check("CPCL negatif ditolak", throwsCpcl("-10"));
        check("CPCL bukan angka ditolak", throwsCpcl("abc"));
        check("STA akhir otomatis 0+000 + CPCL 720 = 0+720",
                Logic.formatSta(Logic.staEndFromCpcl(0, 720)).equals("0+720"));
        check("STA akhir otomatis dari 0+100 + CPCL 720 = 0+820",
                Logic.formatSta(Logic.staEndFromCpcl(100, 720)).equals("0+820"));

        // Rekap total: CPCL 720, jalan umum keduanya 620-640 (20 m/sisi)
        Logic.RecapTotal rt = Logic.recapTotal(720, 0, 720,
                Arrays.asList(iv(0, 600), iv(640, 720)),
                Arrays.asList(iv(0, 360)),
                Arrays.asList(iv(620, 640)), Arrays.asList(iv(620, 640)));
        check("rekap total target kotor 1.440 m lari", close(rt.totalKotor, 1440));
        check("rekap total target kiri/kanan masing-masing 720",
                close(rt.targetKiriKotor, 720) && close(rt.targetKananKotor, 720));
        check("pengecualian mengurangi total bersih jadi 1.400",
                close(rt.totalBersih, 1400) && close(rt.pengecualianKiri, 20)
                        && close(rt.pengecualianKanan, 20));
        check("selesai total kiri 680 + kanan 360 = 1.040 m lari",
                close(rt.selesaiKiri, 680) && close(rt.selesaiKanan, 360)
                        && close(rt.selesaiTotal, 1040));
        check("sisa total 360 m lari", close(rt.sisaTotal, 360));
        check("persen total 1040/1400 = 74,3%",
                Logic.formatPercent(rt.persenTotal).equals("74,3%"));
        Logic.RecapTotal rt10 = Logic.recapTotal(10, 0, 10,
                Arrays.asList(iv(0, 10)), Arrays.asList(iv(0, 10)),
                new ArrayList<>(), new ArrayList<>());
        check("CPCL 10 selesai penuh 20/20 m lari 100%",
                close(rt10.selesaiTotal, 20) && close(rt10.totalBersih, 20)
                        && Logic.formatPercent(rt10.persenTotal).equals("100,0%"));

        // Migrasi v1.1 (v2 JSON tanpa field lokasi/CPCL)
        String v11json = "{\"version\":2,\"activeId\":1,\"nextEntryId\":2,\"projects\":[{"
                + "\"id\":1,\"label\":\"Pekerjaan 1\",\"project\":{\"version\":1,"
                + "\"name\":\"Saluran Lama\",\"di\":\"D.I. Contoh\",\"poktan\":\"PokTan Contoh\","
                + "\"staStart\":0,\"staEnd\":250,\"nextId\":120,"
                + "\"types\":[{\"id\":3,\"name\":\"Plesteran\",\"color\":-14776027,\"defaultColor\":-14776027}],"
                + "\"segments\":[{\"id\":101,\"side\":\"LEFT\",\"typeId\":3,\"start\":0,\"end\":60,\"note\":\"\"}],"
                + "\"exclusions\":[],\"markedGaps\":[]}}]}";
        Workspace mig11 = Workspace.fromJson(v11json);
        check("migrasi v1.1 kabupaten kosong bila tidak ada di data lama",
                mig11.activeProject().kabupaten.isEmpty());
        check("migrasi v1.1 kecamatan/desa kosong",
                mig11.activeProject().kecamatan.isEmpty() && mig11.activeProject().desa.isEmpty());
        check("migrasi v1.1 CPCL diturunkan dari STA lama 250",
                close(mig11.activeProject().cpcl, 250)
                        && close(mig11.activeProject().totalMLari(), 500));
        check("migrasi v1.1 data lama utuh",
                mig11.activeProject().segments.size() == 1
                        && mig11.activeProject().di.equals("D.I. Contoh")
                        && close(mig11.activeProject().staEnd, 250));
        check("migrasi v1.0 CPCL diturunkan 250 dan kabupaten kosong",
                close(mig.activeProject().cpcl, 250)
                        && mig.activeProject().kabupaten.isEmpty());

        // Kepala lokasi dari isian pengguna (data contoh umum)
        Model.Project contoh = Model.emptyProject();
        contoh.name = "Rehabilitasi Jaringan Tersier";
        contoh.kabupaten = "Kabupaten Contoh"; contoh.kecamatan = "Kecamatan Contoh";
        contoh.desa = "Desa Contoh"; contoh.di = "Contoh"; contoh.poktan = "Contoh";
        contoh.cpcl = 100; contoh.staStart = 0; contoh.syncStaEndFromCpcl();
        String header = Model.locationHeader(contoh);
        check("kepala lokasi berisi format lengkap",
                header.contains("LOKASI PEKERJAAN")
                        && header.contains("• Nama Pekerjaan : Rehabilitasi Jaringan Tersier")
                        && header.contains("• Kabupaten : Kabupaten Contoh")
                        && header.contains("• Kecamatan : Kecamatan Contoh")
                        && header.contains("• Desa : Desa Contoh")
                        && header.contains("• D.I. : Contoh")
                        && header.contains("• PokTan : Contoh")
                        && header.contains("• CPCL : 100 m (kiri 100 m + kanan 100 m = 200 m lari)")
                        && header.contains("• STA : 0+000 – 0+100"));
        Model.Project kosong = Model.emptyProject();
        check("kepala lokasi kosong hanya judul dan STA 0",
                !Model.locationHeader(kosong).contains("Kecamatan")
                        && !Model.locationHeader(kosong).contains("Kabupaten")
                        && Model.locationHeader(kosong).contains("STA : 0+000 – 0+000"));
        check("ringkasan chip lokasi PokTan + D.I.",
                contoh.locationShort().equals("PokTan Contoh • D.I. Contoh"));

        // Roundtrip format baru + mode manual CPCL kosong dipertahankan
        Workspace wBaru = Workspace.initial();
        wBaru.activeProject().kecamatan = "Kecamatan Contoh";
        wBaru.activeProject().poktan = "Contoh";
        wBaru.activeProject().cpcl = 100; wBaru.activeProject().syncStaEndFromCpcl();
        Workspace pulihBaru = Workspace.fromJson(wBaru.toJson());
        check("roundtrip v3 field lokasi dan CPCL terbawa",
                pulihBaru.activeProject().kecamatan.equals("Kecamatan Contoh")
                        && close(pulihBaru.activeProject().cpcl, 100)
                        && close(pulihBaru.activeProject().staEnd, 100));
        check("nama ekspor memakai PokTan isian pengguna",
                wBaru.exportBaseName().equals("Pekerjaan-1-Contoh"));
        check("data lama termigrasi utuh tidak dikosongkan",
                mig.entries.size() == 1 && mig.activeProject().segments.size() == 1
                        && mig.activeProject().exclusions.size() == 1
                        && close(mig.activeProject().staEnd, 250));
        Model.Project manual = Model.emptyProject();
        manual.cpcl = 0; manual.staStart = 0; manual.staEnd = 333;
        Workspace wManual = new Workspace();
        wManual.entries.add(new Workspace.Entry(1, "Pekerjaan 1", manual));
        Workspace pulihManual = Workspace.fromJson(wManual.toJson());
        check("mode STA akhir manual (CPCL kosong) dipertahankan",
                close(pulihManual.activeProject().cpcl, 0)
                        && close(pulihManual.activeProject().staEnd, 333)
                        && close(pulihManual.activeProject().effectiveCpcl(), 333));


        // ---------- Pengecualian per jenis pekerjaan (v1.3) ----------
        // Skenario contoh umum: CPCL 200, Eksisting Lama kanan 5,2 m.
        Model.Project contohP = Model.emptyProject();
        contohP.cpcl = 200; contohP.staStart = 0; contohP.syncStaEndFromCpcl();
        Model.Exclusion eks = new Model.Exclusion();
        eks.id = contohP.newId(); eks.side = Logic.SIDE_RIGHT;
        eks.start = 72; eks.end = 77.2; eks.reason = "Eksisting Lama";
        eks.typeIds = new ArrayList<>(Arrays.asList(3L)); // Plesteran saja
        contohP.exclusions.add(eks);
        check("cakupan satu jenis: hanya Plesteran yang terkena",
                eks.appliesTo(3) && !eks.appliesTo(1) && !eks.appliesTo(2) && !eks.appliesTo(4));
        check("label cakupan satu jenis 'Plesteran saja'",
                Model.exclusionScopeLabel(contohP, eks).equals("Plesteran saja"));
        check("baris pengecualian menyebut cakupan dan STA",
                Model.exclusionLine(contohP, eks).equals(
                        "Eksisting Lama \u2022 Kanan \u2022 Plesteran \u2022 STA 0+072 - STA 0+077,2 (5,2 m)"));
        Logic.Recap plesterKanan = Logic.recap(0, 200,
                contohP.segmentIntervals(Logic.SIDE_RIGHT, 3),
                contohP.exclusionIntervals(Logic.SIDE_RIGHT, 3));
        check("target bersih Plesteran kanan 200-5,2 = 194,8",
                close(plesterKanan.targetBersih, 194.8) && close(plesterKanan.exclusionLength, 5.2));
        for (long tid : new long[]{1, 2, 4}) {
            Logic.Recap rr = Logic.recap(0, 200,
                    contohP.segmentIntervals(Logic.SIDE_RIGHT, tid),
                    contohP.exclusionIntervals(Logic.SIDE_RIGHT, tid));
            check("target bersih jenis " + tid + " kanan tetap penuh 200",
                    close(rr.targetBersih, 200) && close(rr.exclusionLength, 0));
        }
        Logic.RecapTotal rtPlester = Logic.recapTotal(200, 0, 200,
                contohP.segmentIntervals(Logic.SIDE_LEFT, 3),
                contohP.segmentIntervals(Logic.SIDE_RIGHT, 3),
                contohP.exclusionIntervals(Logic.SIDE_LEFT, 3),
                contohP.exclusionIntervals(Logic.SIDE_RIGHT, 3));
        check("total bersih m lari Plesteran 394,8 dari kotor 400",
                close(rtPlester.totalKotor, 400) && close(rtPlester.totalBersih, 394.8)
                        && close(rtPlester.pengecualianKanan, 5.2)
                        && close(rtPlester.pengecualianKiri, 0));
        Logic.RecapTotal rtGalian = Logic.recapTotal(200, 0, 200,
                contohP.segmentIntervals(Logic.SIDE_LEFT, 1),
                contohP.segmentIntervals(Logic.SIDE_RIGHT, 1),
                contohP.exclusionIntervals(Logic.SIDE_LEFT, 1),
                contohP.exclusionIntervals(Logic.SIDE_RIGHT, 1));
        check("total bersih m lari Galian tetap 400",
                close(rtGalian.totalBersih, 400) && !rtGalian.adaPengecualian());

        // Celah hanya hilang pada jenis tercakup
        List<Logic.Interval> gapPlester = Logic.gaps(0, 200,
                Arrays.asList(iv(0, 72), iv(77.2, 200)),
                contohP.exclusionIntervals(Logic.SIDE_RIGHT, 3));
        check("celah Plesteran tertutup pengecualian: tidak ada sisa",
                gapPlester.isEmpty());
        List<Logic.Interval> gapGalian = Logic.gaps(0, 200,
                Arrays.asList(iv(0, 72), iv(77.2, 200)),
                contohP.exclusionIntervals(Logic.SIDE_RIGHT, 1));
        check("celah Galian di STA sama tetap sisa 5,2 m",
                gapGalian.size() == 1 && close(gapGalian.get(0).length(), 5.2));

        // Cakupan dua jenis (sampai pekerjaan ke-2)
        Model.Exclusion dua = new Model.Exclusion();
        dua.side = Logic.SIDE_BOTH; dua.start = 10; dua.end = 20;
        dua.reason = "Bangunan"; dua.typeIds = new ArrayList<>(Arrays.asList(1L, 2L));
        check("cakupan dua jenis Galian+Pasangan saja",
                dua.appliesTo(1) && dua.appliesTo(2) && !dua.appliesTo(3) && !dua.appliesTo(4)
                        && Model.exclusionScopeLabel(contohP, dua)
                                .equals("Galian Tanah + Pasangan Batu"));

        // Cakupan semua jenis eksplisit
        Model.Exclusion semua = new Model.Exclusion();
        semua.side = Logic.SIDE_BOTH; semua.start = 10; semua.end = 20;
        semua.reason = "Jalan Umum";
        semua.typeIds = new ArrayList<>(Arrays.asList(1L, 2L, 3L, 4L));
        check("cakupan semua jenis tercentang = semua jenis pekerjaan",
                semua.appliesToAll(contohP)
                        && Model.exclusionScopeLabel(contohP, semua)
                                .equals("Semua jenis pekerjaan"));

        // Migrasi data lama tanpa typeIds = semua jenis, angka tidak berubah
        String lamaJson = "{\"version\":3,\"activeId\":1,\"nextEntryId\":2,\"projects\":[{"
                + "\"id\":1,\"label\":\"Pekerjaan 1\",\"project\":{\"version\":2,"
                + "\"name\":\"\",\"kabupaten\":\"Kabupaten Contoh\",\"cpcl\":200,"
                + "\"staStart\":0,\"staEnd\":200,\"nextId\":120,"
                + "\"types\":[{\"id\":1,\"name\":\"Galian Tanah\",\"color\":-1,\"defaultColor\":-1},"
                + "{\"id\":3,\"name\":\"Plesteran\",\"color\":-2,\"defaultColor\":-2}],"
                + "\"segments\":[],"
                + "\"exclusions\":[{\"id\":110,\"side\":\"RIGHT\",\"start\":72,\"end\":77.2,"
                + "\"reason\":\"Eksisting Lama\",\"note\":\"\"}],\"markedGaps\":[]}}]}";
        Workspace lama = Workspace.fromJson(lamaJson);
        Model.Exclusion eksLama = lama.activeProject().exclusions.get(0);
        check("migrasi pengecualian lama tanpa cakupan = semua jenis",
                eksLama.typeIds.isEmpty() && eksLama.appliesTo(1) && eksLama.appliesTo(3)
                        && eksLama.appliesToAll(lama.activeProject()));
        check("migrasi data lama utuh: CPCL 200, eksisting kanan 5,2 m",
                close(lama.activeProject().cpcl, 200)
                        && Logic.SIDE_RIGHT.equals(eksLama.side)
                        && close(eksLama.end - eksLama.start, 5.2));
        Logic.Recap galianLama = Logic.recap(0, 200, new ArrayList<>(),
                lama.activeProject().exclusionIntervals(Logic.SIDE_RIGHT, 1));
        check("angka lama tidak berubah: Galian kanan bersih 194,8 sebelum diedit",
                close(galianLama.targetBersih, 194.8));

        // Roundtrip cakupan tersimpan
        Workspace w13 = new Workspace();
        w13.entries.add(new Workspace.Entry(1, "Pekerjaan 1", contohP));
        Workspace pulih13 = Workspace.fromJson(w13.toJson());
        Model.Exclusion eksPulih = pulih13.activeProject().exclusions.get(0);
        check("roundtrip cakupan Plesteran saja terbawa",
                eksPulih.typeIds.size() == 1 && eksPulih.typeIds.get(0) == 3L
                        && Model.exclusionScopeLabel(pulih13.activeProject(), eksPulih)
                                .equals("Plesteran saja"));
        Workspace salin13 = Workspace.fromJson(w13.toJson());
        salin13.duplicate(1);
        salin13.activeProject().exclusions.get(0).typeIds.clear();
        check("duplikat cakupan mendalam: aslinya tidak ikut berubah",
                contohP.exclusions.get(0).typeIds.size() == 1);


        // ---------- Jarak pada rentang STA ----------
        check("rentang 0+000-0+007 tampil (7 m)",
                Logic.formatStaRange(0, 7).equals("0+000 \u2013 0+007 (7 m)"));
        check("rentang eksisting 0+072-0+077,2 tampil (5,2 m)",
                Logic.formatStaRange(72, 77.2).equals("0+072 \u2013 0+077,2 (5,2 m)"));
        check("rentang 1.440 m format ribuan Indonesia",
                Logic.formatStaRange(0, 1440).equals("0+000 \u2013 1+440 (1.440 m)"));
        check("jarak tanpa nol berlebih 5 m dan desimal koma 5,2 m",
                Logic.formatMeters(5).equals("5 m")
                        && Logic.formatMeters(5.2).equals("5,2 m")
                        && Logic.formatMeters(7.0).equals("7 m"));
        check("interval toString ikut jarak",
                iv(0, 7).toString().equals("0+000 \u2013 0+007 (7 m)"));

        // ---------- Label pengecualian di dalam pita (auto-fit) ----------
        // Skenario contoh umum: EKSISTING LAMA kanan Galian+Pasangan (2 baris),
        // STA 0+069-0+074,2 (5,2 m), zoom besar. Kotak ~82x72 dp, huruf dasar 11.
        Logic.LabelLayout contohLabel = Logic.fitExclusionLabel("Eksisting Lama", 69, 74.2, 82, 72, 11);
        check("label pengguna 2 baris: lengkap nama+STA+jarak",
                contohLabel != null && contohLabel.full
                        && String.join(" ", contohLabel.lines).contains("EKSISTING")
                        && String.join(" ", contohLabel.lines).contains("0+069")
                        && String.join(" ", contohLabel.lines).contains("0+074,2")
                        && String.join(" ", contohLabel.lines).contains("(5,2 m)"));
        check("label pengguna 2 baris: bertumpuk ke bawah memanfaatkan tinggi",
                contohLabel != null && contohLabel.lines.size() >= 3 && !contohLabel.vertical);
        check("label pengguna 2 baris: seluruhnya di dalam pita",
                contohLabel != null && contohLabel.fitsInside(82, 72, Math.max(2, 11 * 0.28)));
        check("label auto-fit tidak melebihi ukuran dasar",
                contohLabel != null && contohLabel.textSize <= 11 && contohLabel.textSize >= 5.5);

        Logic.LabelLayout satuBarisLebar = Logic.fitExclusionLabel("Jalan Umum", 80, 88, 240, 36, 11);
        check("label 1 baris lebar: lengkap dan di dalam pita",
                satuBarisLebar != null && satuBarisLebar.full
                        && satuBarisLebar.fitsInside(240, 36, Math.max(2, 11 * 0.28)));

        Logic.LabelLayout satuBarisSempit = Logic.fitExclusionLabel("Eksisting Lama", 69, 74.2, 34, 36, 11);
        check("label 1 baris sempit: tetap di dalam pita (jarak/nama singkat)",
                satuBarisSempit != null
                        && satuBarisSempit.fitsInside(34, 36, Math.max(2, 11 * 0.28)));

        Logic.LabelLayout empatBaris = Logic.fitExclusionLabel("Jalan Umum", 80, 88, 44, 144, 11);
        check("label 4 baris sempit-tinggi: lengkap dan di dalam pita",
                empatBaris != null && empatBaris.full
                        && empatBaris.fitsInside(44, 144, Math.max(2, 11 * 0.28)));

        Logic.LabelLayout keduaSisi = Logic.fitExclusionLabel("Jembatan", 100, 112, 52, 288, 11);
        check("label kedua sisi 8 baris: lengkap dan di dalam pita",
                keduaSisi != null && keduaSisi.full
                        && keduaSisi.fitsInside(52, 288, Math.max(2, 11 * 0.28)));

        Logic.LabelLayout vertikal = Logic.fitExclusionLabel("Eksisting Lama", 69, 74.2, 20, 220, 11);
        check("label pita sangat sempit-tinggi: vertikal di dalam pita",
                vertikal != null && vertikal.vertical
                        && vertikal.fitsInside(20, 220, Math.max(2, 11 * 0.28)));

        Logic.LabelLayout namaPanjang = Logic.fitExclusionLabel(
                "Bangunan Eksisting Lama Sekali", 10, 25, 86, 72, 11);
        check("label nama panjang terbungkus dan di dalam pita",
                namaPanjang != null
                        && namaPanjang.fitsInside(86, 72, Math.max(2, 11 * 0.28)));

        boolean semuaDiDalam = true;
        double[][] kotak = {{20,36},{30,36},{50,36},{80,36},{150,36},{30,72},{60,72},
                {82,72},{120,72},{26,144},{44,144},{90,144},{40,288},{200,288},{16,200}};
        for (double[] k : kotak) {
            Logic.LabelLayout l = Logic.fitExclusionLabel("Eksisting Lama", 69, 74.2, k[0], k[1], 11);
            if (l != null && !l.fitsInside(k[0], k[1], Math.max(2, 11 * 0.28)))
                semuaDiDalam = false;
        }
        check("label pengecualian tidak pernah meluber pada semua ukuran kotak", semuaDiDalam);

        // Label segmen di dalam segmen
        Logic.LabelLayout segLebar = Logic.fitSegmentLabel(0, 75, 220, 26, 11);
        check("label segmen lebar: STA+jarak lengkap di dalam segmen",
                segLebar != null && segLebar.full
                        && String.join(" ", segLebar.lines).contains("(75 m)")
                        && segLebar.fitsInside(220, 26, Math.max(2, 11 * 0.28)));
        Logic.LabelLayout segSempit = Logic.fitSegmentLabel(69, 74.2, 40, 26, 11);
        check("label segmen sempit: jarak saja di dalam segmen",
                segSempit != null
                        && segSempit.fitsInside(40, 26, Math.max(2, 11 * 0.28)));
        Logic.LabelLayout segMini = Logic.fitSegmentLabel(69, 74.2, 9, 26, 11);
        check("label segmen sangat kecil: kosong atau tetap di dalam",
                segMini == null || segMini.fitsInside(9, 26, Math.max(2, 11 * 0.28)));


        // ---- v1.5 dropdown pekerjaan + responsif ----
        Logic.JobPickerState picker = new Logic.JobPickerState();
        check("dropdown awal tertutup (tampil 1 aktif)", !picker.open);
        picker.toggle();
        check("dropdown ketuk pemilih membuka ke bawah", picker.open);
        picker.toggle();
        check("dropdown ketuk lagi menutup", !picker.open);
        picker.toggle();
        check("dropdown pilih pekerjaan menutup daftar",
                picker.select(3) == 3 && !picker.open);
        String ringkas = Logic.jobSummaryText("Pekerjaan 1",
                "PokTan Contoh \u2022 D.I. D.I. Contoh", 200, 400, 0, 200, true);
        check("ringkasan pemilih aktif ada tanda + lokasi + CPCL + m lari + STA",
                ringkas.contains("\u25cf Pekerjaan 1")
                        && ringkas.contains("Contoh")
                        && ringkas.contains("CPCL 200 m")
                        && ringkas.contains("400 m lari")
                        && ringkas.contains("STA 0+000\u20130+200"));
        check("ringkasan tanpa lokasi tetap lengkap CPCL/STA",
                Logic.jobSummaryText("Pekerjaan 6", "", 720, 1440, 0, 720, false)
                        .contains("1.440 m lari"));
        check("grid aksi HP portrait 360dp = 2 kolom",
                Logic.actionColumns(360, 1.0) == 2);
        check("grid aksi HP contoh 412dp = 2 kolom",
                Logic.actionColumns(412, 1.0) == 2);
        check("grid aksi landscape 800dp = 4 kolom",
                Logic.actionColumns(800, 1.0) == 4);
        check("grid aksi tablet 1000dp = 4 kolom",
                Logic.actionColumns(1000, 1.0) == 4);
        check("grid aksi layar sangat sempit 280dp = 1 kolom",
                Logic.actionColumns(280, 1.0) == 1);
        check("grid aksi font sangat besar mengurangi kolom",
                Logic.actionColumns(412, 1.5) == 1);
        check("grid 8 tombol 2 kolom = 4 baris, 4 kolom = 2 baris",
                Logic.gridRows(8, 2) == 4 && Logic.gridRows(8, 4) == 2);
        check("legenda HP 2 kolom, landscape/tablet lebih banyak, sempit 1",
                Logic.legendColumns(360, 1.0) == 2
                        && Logic.legendColumns(800, 1.0) == 4
                        && Logic.legendColumns(280, 1.0) == 1);
        check("label baris strip map proporsional dan dibatasi",
                Logic.labelColumnWidthDp(320) >= 82
                        && Logic.labelColumnWidthDp(412) > Logic.labelColumnWidthDp(320)
                        && Logic.labelColumnWidthDp(1200) == 150);
        check("lebar dialog HP hampir selebar layar, tablet dibatasi",
                Logic.dialogWidthDp(360) == 336 && Logic.dialogWidthDp(1200) == 560);
        check("tinggi dropdown maks ~50% layar (v1.6)",
                Logic.dropdownMaxHeightDp(800) == 400
                        && Logic.dropdownMaxHeightDp(400) == 200);
        check("padding konten tablet membatasi lebar baca",
                Logic.contentPaddingDp(360) == 14
                        && Logic.contentPaddingDp(320) == 10
                        && Logic.contentPaddingDp(1200) == 164);
        check("palet warna sempit 4, normal 6, lebar 9",
                Logic.paletteColumns(300, 1.0) == 4
                        && Logic.paletteColumns(412, 1.0) == 6
                        && Logic.paletteColumns(800, 1.0) == 9);
        check("ukuran huruf responsif kecil/normal/lebar",
                Logic.responsiveTextSize(14, 320) < 14
                        && Logic.responsiveTextSize(14, 412) == 14
                        && Logic.responsiveTextSize(14, 800) == 15);

        // ---- v1.6 batas dropdown maks 5 baris / 50% layar ----
        java.util.List<Double> rows3 = java.util.Arrays.asList(76.0, 76.0, 76.0);
        check("dropdown 3 pekerjaan tampil semua tanpa scroll paksa",
                Logic.dropdownVisibleHeightDp(rows3, 8, 800) == 236
                        && !Logic.dropdownNeedsScroll(
                                Logic.dropdownTotalHeightDp(rows3, 8), 236));
        java.util.List<Double> rows6 = new java.util.ArrayList<>();
        for (int i = 0; i < 6; i++) rows6.add(76.0);
        check("dropdown 6 pekerjaan contoh tampil maks 5 baris",
                Logic.dropdownVisibleHeightDp(rows6, 8, 900) == 388
                        && Logic.dropdownNeedsScroll(
                                Logic.dropdownTotalHeightDp(rows6, 8), 388));
        java.util.List<Double> rows20 = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) rows20.add(76.0);
        check("dropdown 20 pekerjaan tetap tampil 5, sisanya scroll",
                Logic.dropdownVisibleHeightDp(rows20, 8, 900) == 388);
        check("dropdown 5 pekerjaan pas tampil semua",
                Logic.dropdownVisibleHeightDp(rows6.subList(0, 5), 8, 900) == 388
                        && !Logic.dropdownNeedsScroll(
                                Logic.dropdownTotalHeightDp(rows6.subList(0, 5), 8), 388));
        check("dropdown landscape 50% layar membatasi kurang dari 5 baris",
                Logic.dropdownVisibleHeightDp(rows6, 8, 360) == 180);
        java.util.List<Double> rowsFontBesar = new java.util.ArrayList<>();
        for (int i = 0; i < 6; i++) rowsFontBesar.add(120.0);
        check("dropdown font besar baris tinggi tetap <=50% layar",
                Logic.dropdownVisibleHeightDp(rowsFontBesar, 8, 800) == 400);
        check("dropdown scroll awal aktif terlihat tidak bergeser",
                Logic.dropdownInitialScrollDp(rows6, 6, 0, 388) == 0
                        && Logic.dropdownInitialScrollDp(rows6, 6, 4, 388) == 0);
        check("dropdown scroll awal ke aktif terakhir pengguna (5 dari 6)",
                Logic.dropdownInitialScrollDp(rows6, 6, 5, 388) == 74);
        check("dropdown scroll awal aktif terakhir dari 20 tidak melewati ujung",
                Logic.dropdownInitialScrollDp(rows20, 6, 19, 388)
                        == Logic.dropdownTotalHeightDp(rows20, 6) - 388);
        boolean[] tepiAtas = Logic.dropdownEdgeIndicators(0, 388, 464);
        boolean[] tepiTengah = Logic.dropdownEdgeIndicators(38, 388, 464);
        boolean[] tepiBawah = Logic.dropdownEdgeIndicators(76, 388, 464);
        check("indikator tepi dropdown atas/tengah/bawah",
                !tepiAtas[0] && tepiAtas[1]
                        && tepiTengah[0] && tepiTengah[1]
                        && tepiBawah[0] && !tepiBawah[1]);
        check("dropdown kosong tinggi nol",
                Logic.dropdownVisibleHeightDp(new java.util.ArrayList<>(), 8, 800) == 0);
        java.util.List<Double> rows10 = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) rows10.add(76.0);
        check("simulasi 10 pekerjaan: tampil 5, scroll sampai ke-10",
                Logic.dropdownVisibleHeightDp(rows10, 8, 900) == 388
                        && Logic.dropdownNeedsScroll(
                                Logic.dropdownTotalHeightDp(rows10, 8), 388)
                        && Logic.dropdownInitialScrollDp(rows10, 6, 9, 388)
                                == Logic.dropdownTotalHeightDp(rows10, 6) - 388);
        // Pencarian pekerjaan
        check("cari Contoh ketemu PokTan tidak peka huruf",
                Logic.jobMatchesSearch("contoh", "Pekerjaan 5", "Rehabilitasi",
                        "Kabupaten Contoh", "Kecamatan Contoh", "Desa Contoh", "D.I. Contoh", "Contoh", "270 m"));
        check("cari Contoh ketemu D.I./PokTan",
                Logic.jobMatchesSearch("CONTOH", "Pekerjaan 2", "", "Kabupaten Contoh",
                        "Kecamatan Contoh", "Desa Contoh", "Contoh", "Contoh", "720 m"));
        check("cari CPCL 720 ketemu",
                Logic.jobMatchesSearch("720", "Pekerjaan 2", "", "", "", "",
                        "Contoh", "Contoh", "720 m", "720"));
        check("cari dua kata beda field: contoh 270",
                Logic.jobMatchesSearch("contoh 270", "Pekerjaan 5", "", "",
                        "Kecamatan Contoh", "", "D.I. Contoh", "Contoh", "270 m"));
        check("cari kosong cocok semua",
                Logic.jobMatchesSearch("", "Pekerjaan 1")
                        && Logic.jobMatchesSearch("  ", "Pekerjaan 1"));
        check("cari tanpa hasil tidak cocok",
                !Logic.jobMatchesSearch("bandung", "Pekerjaan 5", "",
                        "Kabupaten Contoh", "Kecamatan Contoh", "", "D.I. Contoh", "Contoh", "270 m"));

        // ---- v1.6 kumulatif + tanggal + audit ----
        java.util.List<Logic.Interval> kum = Logic.cumulativeIntervals(
                java.util.Arrays.asList(new Logic.Interval(50, 75),
                        new Logic.Interval(75, 200)), new java.util.ArrayList<>());
        check("kumulatif nyambung 25+125 jadi 0+050-0+200 (150 m)",
                kum.size() == 1 && kum.get(0).start == 50 && kum.get(0).end == 200
                        && Logic.formatStaRange(kum.get(0).start, kum.get(0).end)
                                .contains("(150 m)"));
        check("kumulatif tumpang tindih digabung",
                Logic.cumulativeIntervals(java.util.Arrays.asList(
                        new Logic.Interval(0, 100), new Logic.Interval(80, 150)),
                        new java.util.ArrayList<>()).size() == 1);
        check("kumulatif celah terlewat tidak digabung",
                Logic.cumulativeIntervals(java.util.Arrays.asList(
                        new Logic.Interval(0, 60), new Logic.Interval(80, 200)),
                        new java.util.ArrayList<>()).size() == 2);
        java.util.List<Logic.Interval> potong = Logic.cumulativeIntervals(
                java.util.Arrays.asList(new Logic.Interval(0, 200)),
                java.util.Arrays.asList(new Logic.Interval(80, 88)));
        check("kumulatif terpotong pengecualian tetap terpisah 0-80 dan 88-200",
                potong.size() == 2 && potong.get(0).end == 80
                        && potong.get(1).start == 88 && potong.get(1).end == 200);
        check("tanggal 01-01-2026 parse dan tampil Indonesia",
                Logic.parseDateId("01-01-2026").equals("2026-01-01")
                        && Logic.formatDateId("2026-01-01").equals("01-01-2026")
                        && Logic.parseDateId("01/01/2026").equals("2026-01-01"));
        check("tanggal kosong = sebelumnya, tidak mengarang",
                Logic.parseDateId("").isEmpty() && Logic.formatDateId("").isEmpty());
        boolean tglInvalid = false;
        try { Logic.parseDateId("31-02-2026"); } catch (IllegalArgumentException e) {
            tglInvalid = true;
        }
        check("tanggal 31-02 ditolak", tglInvalid);
        check("format STA carry dan presisi: 999,96 dan 5,25",
                Logic.formatSta(999.96).equals("0+999,96")
                        && Logic.formatSta(1000).equals("1+000")
                        && Logic.formatSta(5.25).equals("0+005,25")
                        && Logic.parseSta(Logic.formatSta(5.25)) == 5.25);
        boolean staHex = false, staKm = false;
        try { Logic.parseSta("0x1p4"); } catch (IllegalArgumentException e) { staHex = true; }
        try { Logic.parseSta("0+1500"); } catch (IllegalArgumentException e) { staKm = true; }
        check("STA hex dan meter>=1000 ditolak", staHex && staKm);
        check("CPCL ribuan Indonesia 1.440 = 1440",
                Logic.parseCpcl("1.440") == 1440);
        check("label segmen per tanggal memuat tanggal bila muat",
                Logic.fitSegmentLabel(0, 200, "2026-01-01", 420, 44, 14) != null
                        && String.join(" ", Logic.fitSegmentLabel(
                                0, 200, "2026-01-01", 420, 44, 14).lines)
                                .contains("01-01-2026"));


        // ---------- v1.7: ekspor Excel .xlsx berumus + rekap visual ----------
        Model.Project contoh17 = contohProject();
        String xlsxAll = "";
        java.util.Map<String, String> xlsxParts = new java.util.HashMap<>();
        try {
            byte[] xlsx = XlsxExport.build(contoh17, "Pekerjaan 1", false);
            check("xlsx terbuat dan berawalan zip PK",
                    xlsx.length > 4000 && xlsx[0] == 'P' && xlsx[1] == 'K');
            try (java.util.zip.ZipInputStream zin = new java.util.zip.ZipInputStream(
                    new java.io.ByteArrayInputStream(xlsx))) {
                java.util.zip.ZipEntry e;
                while ((e = zin.getNextEntry()) != null) {
                    String content = new String(zin.readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8);
                    xlsxParts.put(e.getName(), content);
                    xlsxAll += content + "\n";
                }
            }
        } catch (Exception e) {
            check("xlsx terbuat tanpa exception (" + e + ")", false);
        }
        check("xlsx punya 9 sheet lengkap termasuk Strip Map dan Volume",
                xlsxParts.containsKey("xl/worksheets/sheet9.xml")
                        && xlsxAll.contains("Volume")
                        && xlsxAll.contains("Lokasi") && xlsxAll.contains("Segmen")
                        && xlsxAll.contains("Pengecualian") && xlsxAll.contains("Strip Map") && xlsxAll.contains("Rekap")
                        && xlsxAll.contains("Sisa &amp; Celah")
                        && xlsxAll.contains("Legenda &amp; Warna")
                        && xlsxAll.contains("Petunjuk"));
        check("xlsx rumus panjang segmen dari STA",
                xlsxAll.contains("MAX(0,E4-D4)"));
        check("xlsx rumus selesai SUMIFS kiri+kanan termasuk Keduanya",
                xlsxAll.contains("SUMIFS(Segmen!$F:$F,Segmen!$C:$C,$B")
                        && xlsxAll.contains("&quot;Keduanya&quot;"));
        check("xlsx rumus pengecualian SUMPRODUCT penanda jenis",
                xlsxAll.contains("SUMPRODUCT((((Pengecualian!$C$")
                        && xlsxAll.contains("ISNUMBER(SEARCH(&quot;; Galian Tanah;&quot;"));
        check("xlsx rumus target bersih dari CPCL Lokasi",
                xlsxAll.contains("MAX(0,2*Lokasi!$B$9-"));
        check("xlsx rumus persen progres",
                xlsxAll.contains("IF(H") && xlsxAll.contains("/H"));
        check("xlsx nilai cache Galian 494 dan Pasangan 394",
                xlsxAll.contains("<v>494</v>") || xlsxAll.contains("<v>494.0</v>"));
        check("xlsx nilai cache Pasangan 394",
                xlsxAll.contains("<v>394</v>") || xlsxAll.contains("<v>394.0</v>"));
        check("xlsx nilai cache pengecualian kanan 6",
                xlsxAll.contains("<v>6</v>") || xlsxAll.contains("<v>6.0</v>"));
        check("xlsx baris kosong segmen berumus siap isi manual",
                xlsxAll.contains("MAX(0,E" + (4 + contoh17.segments.size()) + "-D"
                        + (4 + contoh17.segments.size()) + ")"));
        check("xlsx peringatan tumpang tindih dan catatan dobel hitung",
                xlsxAll.contains("Tumpang tindih") && xlsxAll.contains("terhitung dobel"));
        check("xlsx freeze panes, filter, validasi daftar, fit cetak",
                xlsxAll.contains("state=\"frozen\"") && xlsxAll.contains("<autoFilter")
                        && xlsxAll.contains("<dataValidation")
                        && xlsxAll.contains("fitToWidth=\"1\"")
                        && xlsxAll.contains("orientation=\"landscape\""));
        check("v3.8 xlsx sheet Strip Map per 5 m berwarna langsung + rumus hidup",
                xlsxAll.contains("Strip Map per 5 m")
                        && xlsxAll.contains("conditionalFormatting")
                        && xlsxAll.contains("dxfs")
                        && xlsxAll.contains("SEARCH(&quot;; Galian Tanah;&quot;")
                        && xlsxAll.contains("FF8D5A2B")
                        && xlsxAll.contains("FFE53935"));
        check("xlsx serial tanggal 01-01-2026 benar",
                close(XlsxExport.excelSerial("2026-01-01"), 46023));
        // Rekap visual PDF: blok kartu + pagination tidak meluber
        java.util.List<ExportPlan.Block> blocks = ExportPlan.recapBlocks(contoh17);
        check("blok rekap memuat kartu Total/Sisi Kiri/Sisi Kanan",
                blocks.stream().anyMatch(b -> b.title.startsWith("Total m Lari"))
                        && blocks.stream().anyMatch(b -> b.title.equals("Sisi Kiri"))
                        && blocks.stream().anyMatch(b -> b.title.equals("Sisi Kanan")));
        check("blok rekap Galian 494 100% dan Pasangan 394 79,8%",
                blocks.stream().anyMatch(b -> String.join(" ", b.lines)
                                .contains("494") && b.persen > 99.9)
                        && blocks.stream().anyMatch(b -> String.join(" ", b.lines)
                                .contains("394") && b.persen > 79.6 && b.persen < 79.9));
        java.util.List<java.util.List<ExportPlan.Placed>> pages =
                ExportPlan.paginate(blocks);
        boolean fits = true;
        for (java.util.List<ExportPlan.Placed> page : pages)
            for (ExportPlan.Placed pl : page)
                if (pl.y + pl.block.height > ExportPlan.recapContentHeight() + 0.01)
                    fits = false;
        check("pagination PDF rekap tidak meluber (" + pages.size() + " halaman rekap)",
                fits && pages.size() >= 1);
        check("PDF total = strip map + rekap + volume + detail per 5 m",
                ExportPlan.pdfPageCount(contoh17)
                        == 1 + pages.size() + ExportPlan.pdfVolumePages(contoh17)
                                + ExportPlan.pdfDetailPages(contoh17));
        int[] png = ExportPlan.pngSize(contoh17);
        check("PNG ekspor 1800 lebar dan cukup tinggi untuk ringkasan rekap",
                png[0] == 1800 && png[1] > 900 && png[1] < 2600);
        check("wrap teks rekap tidak melebihi lebar",
                ExportPlan.wrap("Galian Tanah: selesai 494 m lari (kiri 250 m + kanan "
                        + "244 m) sisa 0 m lari 100,0%", 696, 10.5f).stream()
                        .allMatch(l -> Logic.estTextWidth(l, 10.5) <= 696));


        // ---- v1.8 dialog pemilih anti macet (tanpa nested scroll) ----
        Logic.JobPickerState picker18 = new Logic.JobPickerState();
        boolean siklusOk = true;
        for (int i = 0; i < 3; i++) {
            picker18.open();
            siklusOk &= picker18.open;
            picker18.close();
            siklusOk &= !picker18.open;
        }
        check("dialog pemilih buka-tutup berulang 3x tanpa klik aktif dulu", siklusOk);
        picker18.open();
        check("dialog pemilih pilih pekerjaan menutup dialog",
                picker18.select(5) == 5 && !picker18.open);
        check("dialog pemilih 6 pekerjaan contoh maks 5 baris terlihat",
                Logic.jobPickerDialogListHeightDp(rows6, 8, 800) == 388
                        && Logic.dropdownNeedsScroll(
                                Logic.dropdownTotalHeightDp(rows6, 8), 388));
        check("dialog pemilih 10 pekerjaan maks 5, scroll sampai terakhir",
                Logic.jobPickerDialogListHeightDp(rows10, 8, 800) == 388
                        && Logic.dropdownInitialScrollDp(rows10, 8, 9, 388)
                                == Logic.dropdownTotalHeightDp(rows10, 8) - 388);
        check("dialog pemilih 20 pekerjaan tetap maks 5 baris",
                Logic.jobPickerDialogListHeightDp(rows20, 8, 800) == 388);
        check("dialog pemilih landscape muat judul+cari+tombol",
                Logic.jobPickerDialogListHeightDp(rows6, 8, 360) == 180
                        && Logic.jobPickerDialogListHeightDp(rows6, 8, 360) + 170 <= 360);
        check("dialog pemilih 3 pekerjaan tampil semua",
                Logic.jobPickerDialogListHeightDp(rows3, 8, 800) == 236
                        && !Logic.dropdownNeedsScroll(
                                Logic.dropdownTotalHeightDp(rows3, 8), 236));
        check("dialog pemilih cari Contoh lalu daftar hasil 1 baris",
                Logic.jobMatchesSearch("Contoh", "Pekerjaan 5", "", "",
                        "Kecamatan Contoh", "", "D.I. Contoh", "Contoh", "270 m")
                        && Logic.jobPickerDialogListHeightDp(
                                java.util.Arrays.asList(76.0), 8, 800) == 84);

        // ---- v1.9 penjelasan pengecualian di bawah strip map ekspor ----
        check("format rentang penuh STA 0+000 - STA 0+010 (10 m)",
                Logic.formatStaRangeFull(0, 10).equals("STA 0+000 - STA 0+010 (10 m)"));
        java.util.List<String> exclLines = ExportPlan.exclusionLines(contoh17);
        check("penjelasan pengecualian ekspor satu baris bernomor 1 lengkap cakupan+STA+jarak",
                exclLines.size() == 1 && exclLines.get(0).equals(
                        "1. Eksisting Lama \u2022 Kanan \u2022 Galian Tanah + Pasangan Batu"
                        + " \u2022 STA 0+060 - STA 0+066 (6 m)"));
        Model.Project tanpaExcl = Model.emptyProject();
        check("tanpa pengecualian tertulis Pengecualian: tidak ada",
                ExportPlan.exclusionLines(tanpaExcl)
                        .equals(java.util.Collections.singletonList("Pengecualian: tidak ada")));
        Model.Project banyakExcl = contohProject();
        for (int i = 0; i < 7; i++) {
            Model.Exclusion ex = new Model.Exclusion();
            ex.id = banyakExcl.newId(); ex.side = Logic.SIDE_LEFT;
            ex.start = i * 20; ex.end = i * 20 + 10;
            ex.reason = "Jalan Umum " + (i + 1);
            banyakExcl.exclusions.add(ex);
        }
        check("banyak pengecualian semua masuk daftar ekspor bernomor + total (9 baris)",
                ExportPlan.exclusionLines(banyakExcl).size() == 9
                        && ExportPlan.exclusionLines(banyakExcl).get(7)
                                .contains("8. Jalan Umum 7")
                        && ExportPlan.exclusionLines(banyakExcl).get(7)
                                .contains("STA 0+120 - STA 0+130 (10 m)")
                        && ExportPlan.exclusionLines(banyakExcl).get(8)
                                .startsWith("Total pengecualian:"));
        check("PDF pengecualian >3 jadi 2 kolom, halaman pertama maks 8 baris + lanjutan",
                ExportPlan.pdfExclusionColumns(banyakExcl) == 2
                        && ExportPlan.pdfExclusionFirstPageLines(banyakExcl) == 8
                        && ExportPlan.pdfExclusionContinuationPages(banyakExcl) == 1
                        && ExportPlan.pdfExclusionHeight(banyakExcl)
                                == 36f + 4 * 14f + 4f + 14f
                        && ExportPlan.pdfExclusionColumns(contoh17) == 1);
        int[] png19 = ExportPlan.pngSize(contoh17);
        int[] pngTanpa = ExportPlan.pngSize(tanpaExcl);
        check("PNG memanjang untuk penjelasan pengecualian, tidak terpotong",
                png19[0] == 1800 && png19[1] > 1766 && pngTanpa[1] > 0);
        check("blok penjelasan pengecualian berjudul + swatch arsir",
                ExportPlan.exclusionBlocks(contoh17, 1728, 2.2f).get(0).title
                                .equals("Penjelasan Pengecualian")
                        && ExportPlan.exclusionBlocks(contoh17, 1728, 2.2f).get(1).hatch);
        Model.Project namaKosong = contohProject();
        namaKosong.exclusions.get(0).reason = "  ";
        check("nama pengecualian kosong jatuh ke label Pengecualian di awal baris",
                ExportPlan.exclusionLines(namaKosong).get(0).startsWith(
                        "1. Pengecualian \u2022 Kanan"));
        check("xlsx sheet Pengecualian ada kolom Rentang STA rumus format penuh",
                xlsxAll.contains("Rentang STA")
                        && xlsxAll.contains("STA 0+060 - STA 0+066 (6 m)"));


        // ---- v2.0 penjelasan pengecualian bernomor otomatis urut STA ----
        check("v2.0 satu pengecualian nomor 1 tanpa total",
                ExportPlan.exclusionLines(contoh17).size() == 1
                        && ExportPlan.exclusionLines(contoh17).get(0).startsWith("1. "));
        Model.Project duaEks = Model.emptyProject();
        duaEks.exclusions.add(buatExcl(duaEks, Logic.SIDE_RIGHT, 110, 116,
                "Eksisting Lama", 1L));
        duaEks.exclusions.add(buatExcl(duaEks, Logic.SIDE_RIGHT, 10, 15,
                "Eksisting Lama", 1L));
        java.util.List<String> duaLines = ExportPlan.exclusionLines(duaEks);
        check("v2.0 dua Eksisting Lama terpisah bernomor urut STA tidak digabung",
                duaLines.size() == 3
                        && duaLines.get(0).equals("1. Eksisting Lama \u2022 Kanan "
                                + "\u2022 Galian Tanah \u2022 STA 0+010 - STA 0+015 (5 m)")
                        && duaLines.get(1).equals("2. Eksisting Lama \u2022 Kanan "
                                + "\u2022 Galian Tanah \u2022 STA 0+110 - STA 0+116 (6 m)"));
        check("v2.0 total ringkasan dua pengecualian 11 m",
                duaLines.get(2).equals("Total pengecualian: 11 m"));
        check("v2.0 urutan input acak jadi urut STA (sortedExclusions)",
                Model.sortedExclusions(duaEks).get(0).start == 10
                        && Model.sortedExclusions(duaEks).get(1).start == 110
                        && duaEks.exclusions.get(0).start == 110);
        Model.Project limaEks = Model.emptyProject();
        int[] staLima = {80, 0, 40, 20, 60};
        for (int st : staLima)
            limaEks.exclusions.add(buatExcl(limaEks, Logic.SIDE_LEFT, st, st + 5,
                    "Eksisting Lama", 1L));
        java.util.List<String> limaLines = ExportPlan.exclusionLines(limaEks);
        boolean limaOk = limaLines.size() == 6;
        String[] staLimaTxt = {"0+000", "0+020", "0+040", "0+060", "0+080"};
        for (int i = 0; i < 5; i++)
            limaOk &= limaLines.get(i).startsWith((i + 1) + ". Eksisting Lama")
                    && limaLines.get(i).contains("STA " + staLimaTxt[i] + " - ");
        check("v2.0 lima pengecualian nomor 1-5 urut STA + total 25 m",
                limaOk && limaLines.get(5).equals("Total pengecualian: 25 m"));
        Model.Project duaBelas = Model.emptyProject();
        for (int i = 11; i >= 0; i--)
            duaBelas.exclusions.add(buatExcl(duaBelas, Logic.SIDE_RIGHT,
                    i * 15, i * 15 + 5, "Eksisting Lama", 1L));
        java.util.List<String> dbLines = ExportPlan.exclusionLines(duaBelas);
        check("v2.0 dua belas pengecualian nomor 1-12 urut STA + total 60 m",
                dbLines.size() == 13
                        && dbLines.get(0).startsWith("1. Eksisting Lama")
                        && dbLines.get(11).startsWith("12. Eksisting Lama")
                        && dbLines.get(11).contains("STA 0+165 - STA 0+170 (5 m)")
                        && dbLines.get(12).equals("Total pengecualian: 60 m"));
        check("v2.0 PNG 12 pengecualian lebih tinggi dari 5, tidak terpotong",
                ExportPlan.pngSize(duaBelas)[1] > ExportPlan.pngSize(limaEks)[1]);
        check("v2.0 PDF 12 pengecualian halaman pertama 8 baris + 1 lanjutan",
                ExportPlan.pdfExclusionFirstPageLines(duaBelas) == 8
                        && ExportPlan.pdfExclusionContinuationPages(duaBelas) == 1
                        && ExportPlan.pdfPageCount(duaBelas)
                                == 1 + 1 + ExportPlan.paginate(
                                        ExportPlan.recapBlocks(duaBelas)).size()
                                        + ExportPlan.pdfVolumePages(duaBelas)
                                        + ExportPlan.pdfDetailPages(duaBelas));
        Model.Project tujuhPuluh = Model.emptyProject();
        for (int i = 0; i < 70; i++)
            tujuhPuluh.exclusions.add(buatExcl(tujuhPuluh, Logic.SIDE_LEFT,
                    i * 10, i * 10 + 5, "Eksisting Lama", 1L));
        check("v2.0 tujuh puluh pengecualian nomor sampai 70 + 2 halaman lanjutan PDF",
                ExportPlan.exclusionLines(tujuhPuluh).size() == 71
                        && ExportPlan.exclusionLines(tujuhPuluh).get(69)
                                .startsWith("70. Eksisting Lama")
                        && ExportPlan.pdfExclusionContinuationPages(tujuhPuluh) == 2);
        String xlsxDua = "";
        try {
            byte[] xb = XlsxExport.build(duaEks, "Pekerjaan 1", true);
            try (java.util.zip.ZipInputStream zin = new java.util.zip.ZipInputStream(
                    new java.io.ByteArrayInputStream(xb))) {
                java.util.zip.ZipEntry ze;
                while ((ze = zin.getNextEntry()) != null)
                    if (ze.getName().equals("xl/worksheets/sheet3.xml"))
                        xlsxDua = new String(zin.readAllBytes(),
                                java.nio.charset.StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            check("v2.0 xlsx dua pengecualian terbuat (" + e + ")", false);
        }
        check("v2.0 xlsx sheet Pengecualian urut STA (10 sebelum 110) bernomor",
                xlsxDua.indexOf("STA 0+010 - STA 0+015 (5 m)") >= 0
                        && xlsxDua.indexOf("STA 0+010 - STA 0+015 (5 m)")
                                < xlsxDua.indexOf("STA 0+110 - STA 0+116 (6 m)"));
        check("v2.0 blok rekap PDF memuat penjelasan bernomor terpisah",
                ExportPlan.recapBlocks(duaEks).stream()
                        .anyMatch(b -> String.join(" ", b.lines)
                                .startsWith("1. Eksisting Lama"))
                        && ExportPlan.recapBlocks(duaEks).stream()
                                .anyMatch(b -> String.join(" ", b.lines)
                                        .startsWith("2. Eksisting Lama")));

        // ---------- Judul ekspor nama pekerjaan saja (v2.1) ----------
        check("v2.1 judul ekspor = nama pekerjaan saja",
                Model.exportTitle(contohProject())
                        .equals("Rehabilitasi Jaringan Irigasi Tersier"));
        Model.Project tanpaNama = contohProject();
        tanpaNama.name = "  ";
        check("v2.1 judul ekspor nama kosong -> judul sopan",
                Model.exportTitle(tanpaNama).equals("Strip Map Pekerjaan Irigasi"));
        check("v2.1 judul ekspor null -> judul sopan",
                Model.exportTitle(null).equals("Strip Map Pekerjaan Irigasi"));
        String judulContoh = Model.exportTitle(contohProject());
        check("v2.1 nama daftar kerja/CPCL tidak ikut judul ekspor",
                !judulContoh.contains("Contoh") && !judulContoh.contains("CPCL")
                        && !judulContoh.contains("100"));
        String xlsxJudul = "";
        try {
            byte[] xb = XlsxExport.build(contohProject(), "Contoh CPCL 100", true);
            StringBuilder all = new StringBuilder();
            try (java.util.zip.ZipInputStream zin = new java.util.zip.ZipInputStream(
                    new java.io.ByteArrayInputStream(xb))) {
                java.util.zip.ZipEntry ze;
                while ((ze = zin.getNextEntry()) != null)
                    all.append(new String(zin.readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8));
            }
            xlsxJudul = all.toString();
        } catch (Exception e) {
            check("v2.1 xlsx judul terbuat (" + e + ")", false);
        }
        check("v2.1 xlsx judul sheet/metadata nama pekerjaan, tanpa nama daftar kerja",
                xlsxJudul.contains("Rehabilitasi Jaringan Irigasi Tersier")
                        && !xlsxJudul.contains("Contoh CPCL 100"));

        // ---------- Volume terpasang (v2.3) ----------
        // Rata-rata gabungan: tambah 5 titik, lalu 3, lalu 4 (total 12).
        Model.Project volGabung = proyekVolume();
        for (int i = 1; i <= 5; i++)
            volGabung.points.add(buatTitik(volGabung, "STA 0+0" + i + "0",
                    0.1 * i, 0.30, 0.40, 0.40, 0.40, 0.20));
        check("v2.3 rata-rata 5 titik pertama a1 = 0,30",
                close(Volume.compute(volGabung).avgA1, 0.30));
        for (int i = 6; i <= 8; i++)
            volGabung.points.add(buatTitik(volGabung, "STA 0+0" + i + "0",
                    0.1 * i, 0.30, 0.40, 0.40, 0.40, 0.20));
        check("v2.3 titik baru digabung lama 5+3 rata-rata a1 = 0,45",
                close(Volume.compute(volGabung).avgA1, 0.45)
                        && Volume.compute(volGabung).pointCount == 8);
        for (int i = 9; i <= 12; i++)
            volGabung.points.add(buatTitik(volGabung, "STA 0+" + i + "0",
                    0.1 * i, 0.30, 0.40, 0.40, 0.40, 0.20));
        check("v2.3 rata-rata gabungan 5+3+4=12 titik a1 = 0,65",
                close(Volume.compute(volGabung).avgA1, 0.65)
                        && Volume.compute(volGabung).pointCount == 12);
        // Edit + hapus titik mengubah rata-rata.
        volGabung.points.get(0).a1 = 1.30;
        check("v2.3 edit titik mengubah rata-rata a1 jadi 0,75",
                close(Volume.compute(volGabung).avgA1, 0.75));
        volGabung.points.remove(0);
        check("v2.3 hapus titik mengubah rata-rata a1 dari 11 titik",
                close(Volume.compute(volGabung).avgA1, 7.7 / 11)
                        && Volume.compute(volGabung).pointCount == 11);

        // Volume pasangan kiri 59 m / kanan 30 m, dimensi contoh.
        Model.Project volPas = proyekVolume();
        volPas.points.add(buatTitik(volPas, "STA 0+025",
                0.308, 0.313, 0.402, 0.407, 0.394, 0.20));
        addSeg(volPas, Logic.SIDE_LEFT, 2, 0, 59);
        addSeg(volPas, Logic.SIDE_RIGHT, 2, 0, 30);
        Volume.Result rp = Volume.compute(volPas);
        check("v2.3 panjang pasangan otomatis kiri 59 kanan 30",
                close(rp.pasanganLenLeft, 59) && close(rp.pasanganLenRight, 30));
        check("v2.3 volume pasangan kiri (0,308+0,402)/2x0,594x59 = 12,441 m³",
                close(rp.pasanganLeft, 12.44133));
        check("v2.3 volume pasangan kanan (0,313+0,407)/2x0,594x30 = 6,415 m³",
                close(rp.pasanganRight, 6.4152));
        check("v2.3 volume pasangan total kiri+kanan",
                close(rp.pasanganTotal, 12.44133 + 6.4152));

        // Panjang pasangan 75 vs plesteran 65: tiap jenis panjang sendiri.
        Model.Project volBeda = proyekVolume();
        volBeda.points.add(buatTitik(volBeda, "STA 0+010",
                0.308, 0.313, 0.402, 0.407, 0.394, 0.20));
        addSeg(volBeda, Logic.SIDE_LEFT, 2, 0, 75);
        addSeg(volBeda, Logic.SIDE_LEFT, 3, 0, 65);
        addSeg(volBeda, Logic.SIDE_LEFT, 4, 0, 65);
        Volume.Result rb = Volume.compute(volBeda);
        check("v2.3 panjang pasangan 75 vs plesteran 65 terpisah",
                close(rb.pasanganLenLeft, 75) && close(rb.plesterLenLeft, 65)
                        && close(rb.acianLenLeft, 65));
        check("v2.3 plesteran tinggi H saja (H+a1)=(0,394+0,308)x65 = 45,63 m²",
                close(rb.plesterLeft, 45.63) && close(rb.plesterHeight, 0.394)
                        && close(rb.topLeft, 0.308) && close(rb.topRight, 0.313));
        volBeda.volume.plesterHeightMode = Model.VolumeSettings.HEIGHT_HT;
        check("v2.3 plesteran tinggi H+t (0,594+a1 0,308)x65 = 58,63 m²",
                close(Volume.compute(volBeda).plesterLeft, 58.63));
        volBeda.volume.plesterHeightMode = Model.VolumeSettings.HEIGHT_MANUAL;
        volBeda.volume.plesterManualHeight = 0.50;
        check("v2.3 plesteran tinggi manual 0,50 (0,50+a1 0,308)x65 = 52,52 m²",
                close(Volume.compute(volBeda).plesterLeft, 52.52));
        check("v2.3 acian tinggi terpisah tetap H saja (H+a1)x65 saat plester manual",
                close(Volume.compute(volBeda).acianLeft, 45.63));
        volBeda.volume.acianHeightMode = Model.VolumeSettings.HEIGHT_HT;
        check("v2.3 acian tinggi H+t (0,594+a1)x65 terpisah dari plesteran manual",
                close(Volume.compute(volBeda).acianLeft, 58.63)
                        && close(Volume.compute(volBeda).plesterLeft, 52.52));

        // Koefisien material terpakai.
        Volume.Result rm = Volume.compute(volPas);
        check("v2.3 material batu 1,200 m³ per m³ pasangan",
                close(rm.batu, rm.pasanganTotal * 1.200));
        check("v2.3 material semen pasangan 163 kg per m³",
                close(rm.semenPasangan, rm.pasanganTotal * 163));
        check("v2.3 material pasir pasangan 0,520 m³ per m³",
                close(rm.pasirPasangan, rm.pasanganTotal * 0.520));
        Model.Project volMat = proyekVolume();
        volMat.points.add(buatTitik(volMat, "STA 0+010",
                0.308, 0.313, 0.402, 0.407, 0.394, 0.20));
        addSeg(volMat, Logic.SIDE_LEFT, 3, 0, 65);
        addSeg(volMat, Logic.SIDE_LEFT, 4, 0, 65);
        Volume.Result rmat = Volume.compute(volMat);
        check("v2.3 material plesteran semen 7,776 kg + pasir 0,023 m³ per m²",
                close(rmat.semenPlester, 45.63 * 7.776)
                        && close(rmat.pasirPlester, 45.63 * 0.023));
        check("v2.3 material acian semen 3,25 kg per m²",
                close(rmat.semenAcian, 45.63 * 3.25));
        check("v2.3 total semen kg dan zak 50 kg",
                close(rmat.semenTotalKg,
                        rmat.semenPasangan + rmat.semenPlester + rmat.semenAcian)
                        && close(rmat.semenTotalZak, rmat.semenTotalKg / 50));
        check("v2.3 teks volume memuat rumus koefisien dan sumber AHSP/SNI",
                Volume.detailText(volMat).contains("7,776")
                        && Volume.detailText(volMat).contains("AHSP Kementerian PUPR")
                        && Volume.detailText(volMat).contains("SNI")
                        && Volume.detailText(volMat).contains("Material terpakai"));

        // Tanpa titik: volume 0, sopan, tidak error.
        Model.Project volKosong = proyekVolume();
        addSeg(volKosong, Logic.SIDE_LEFT, 2, 0, 100);
        Volume.Result rk = Volume.compute(volKosong);
        check("v2.3 tanpa titik volume dan material semua 0",
                rk.pointCount == 0 && close(rk.pasanganTotal, 0)
                        && close(rk.plesterTotal, 0) && close(rk.semenTotalKg, 0));
        check("v2.3 tanpa titik teks sopan belum ada titik ukur",
                Volume.detailText(volKosong).contains("Belum ada titik ukur STA"));

        // B1 = bukaan atas saluran, B2 = dasar saluran: tercatat saja.
        // Lebar atas plester/acian selalu a1 (kiri) / a2 (kanan).
        Model.Project volB = proyekVolume();
        Model.MeasurePoint bp1 = buatTitik(volB, "STA 0+010",
                0.30, 0.32, 0.40, 0.42, 0.40, 0.20);
        bp1.capB1 = 1.20; bp1.capB2 = 0.60;
        volB.points.add(bp1);
        Model.MeasurePoint bp2 = buatTitik(volB, "STA 0+020",
                0.30, 0.32, 0.40, 0.42, 0.40, 0.20);
        bp2.capB1 = 1.40; bp2.capB2 = 0.80;
        volB.points.add(bp2);
        addSeg(volB, Logic.SIDE_LEFT, 2, 0, 10);
        addSeg(volB, Logic.SIDE_RIGHT, 2, 0, 10);
        addSeg(volB, Logic.SIDE_LEFT, 3, 0, 65);
        addSeg(volB, Logic.SIDE_RIGHT, 3, 0, 30);
        addSeg(volB, Logic.SIDE_LEFT, 4, 0, 65);
        addSeg(volB, Logic.SIDE_RIGHT, 4, 0, 30);
        Volume.Result rbb = Volume.compute(volB);
        check("v2.3 B1/B2 tercatat dirata-rata, lebar atas tetap a1/a2",
                rbb.avgCapB1 != null && close(rbb.avgCapB1, 1.30)
                        && rbb.avgCapB2 != null && close(rbb.avgCapB2, 0.70)
                        && close(rbb.topLeft, 0.30) && close(rbb.topRight, 0.32));
        check("v2.3 B1/B2 terisi luas plester/acian (H+a1/a2)xpanjang",
                close(rbb.plesterLeft, (0.40 + 0.30) * 65)
                        && close(rbb.plesterRight, (0.40 + 0.32) * 30)
                        && close(rbb.acianLeft, (0.40 + 0.30) * 65)
                        && close(rbb.acianRight, (0.40 + 0.32) * 30));
        bp1.capB1 = null; bp1.capB2 = null;
        bp2.capB1 = null; bp2.capB2 = null;
        Volume.Result rTanpaB = Volume.compute(volB);
        check("v2.3 B1/B2 terisi tidak mengubah plester/acian/pasangan/material",
                close(rbb.plesterTotal, rTanpaB.plesterTotal)
                        && close(rbb.acianTotal, rTanpaB.acianTotal)
                        && close(rbb.pasanganTotal, rTanpaB.pasanganTotal)
                        && close(rbb.semenTotalKg, rTanpaB.semenTotalKg)
                        && close(rbb.pasirTotal, rTanpaB.pasirTotal)
                        && close(rbb.batu, rTanpaB.batu));
        bp1.capB1 = 1.20; bp1.capB2 = 0.60;
        check("v2.3 teks rumus B1 bukaan atas B2 dasar tidak dipakai hitungan",
                Volume.detailText(volB).contains("B1 = lebar bukaan atas saluran")
                        && Volume.detailText(volB).contains("B2 = lebar dasar saluran")
                        && Volume.detailText(volB).contains("tidak dipakai hitungan")
                        && Volume.detailText(volB).contains("rata a1"));

        // Pengecualian tercakup mengurangi panjang otomatis; override manual.
        Model.Project volEx = proyekVolume();
        volEx.points.add(buatTitik(volEx, "STA 0+010",
                0.308, 0.313, 0.402, 0.407, 0.394, 0.20));
        addSeg(volEx, Logic.SIDE_LEFT, 2, 0, 100);
        volEx.exclusions.add(buatExcl(volEx, Logic.SIDE_LEFT, 40, 50,
                "Eksisting Lama", 2));
        check("v2.3 pengecualian pasangan mengurangi panjang otomatis 100-10=90",
                close(Volume.compute(volEx).pasanganLenLeftAuto, 90));
        volEx.volume.pasanganLeftOverride = 59.0;
        check("v2.3 override panjang manual mengganti otomatis",
                close(Volume.compute(volEx).pasanganLenLeft, 59)
                        && close(Volume.compute(volEx).pasanganLenLeftAuto, 90));

        // Jenis tahan rename (id) dan fallback nama bila id hilang.
        Model.Project volRename = proyekVolume();
        volRename.types.get(1).name = "Pasangan Dinding";
        check("v2.3 jenis pasangan ketemu walau diganti nama (id 2)",
                Volume.findType(volRename, 2, "Pasangan Batu") != null
                        && Volume.findType(volRename, 2, "Pasangan Batu").id == 2);
        volRename.types.remove(1);
        volRename.types.add(new Model.WorkType(99, "Pasangan Batu", 0xFF000000));
        check("v2.3 jenis pasangan fallback nama bila id 2 hilang",
                Volume.findType(volRename, 2, "Pasangan Batu") != null
                        && Volume.findType(volRename, 2, "Pasangan Batu").id == 99);

        // Parsing dimensi.
        check("v2.3 parse dimensi koma desimal 0,308",
                close(Volume.parseDimension("0,308", "a1", false), 0.308));
        check("v2.3 parse dimensi B kosong opsional jadi null",
                Volume.parseDimension("", "B1", true) == null);
        check("v2.3 dimensi wajib kosong ditolak",
                throwsDim("", false));
        check("v2.3 dimensi nol dan lebih dari 5 m ditolak",
                throwsDim("0", false) && throwsDim("5,5", false)
                        && throwsDim("abc", false));
        check("v2.3 override kosong otomatis dan koma desimal diterima",
                Volume.parseOverrideLength("", "Panjang") == null
                        && close(Volume.parseOverrideLength("59,5", "Panjang"), 59.5));

        // Migrasi JSON lama tanpa points/volume.
        String jsonLama = "{\"version\":3,\"activeId\":1,\"nextEntryId\":2,"
                + "\"projects\":[{\"id\":1,\"label\":\"Pekerjaan 1\",\"project\":{"
                + "\"name\":\"Rehabilitasi Jaringan Irigasi Tersier\",\"cpcl\":200,"
                + "\"staStart\":0,\"staEnd\":200,\"nextId\":120,"
                + "\"types\":[{\"id\":2,\"name\":\"Pasangan Batu\",\"color\":-819200,"
                + "\"defaultColor\":-819200}],"
                + "\"segments\":[{\"id\":101,\"side\":\"LEFT\",\"typeId\":2,"
                + "\"start\":0,\"end\":59,\"note\":\"\",\"date\":\"2026-01-01\"}],"
                + "\"exclusions\":[],\"markedGaps\":[]}}]}";
        Workspace wLama = Workspace.fromJson(jsonLama);
        check("v2.3 migrasi JSON lama titik kosong pengaturan default data utuh",
                wLama.activeProject().points.isEmpty()
                        && wLama.activeProject().volume.plesterHeightMode
                                .equals(Model.VolumeSettings.HEIGHT_H)
                        && wLama.activeProject().segments.size() == 1
                        && close(Volume.compute(wLama.activeProject()).pasanganTotal, 0));

        // Roundtrip + duplikat menyalin titik/pengaturan, salinan mandiri.
        Workspace wVol = Workspace.initial();
        Model.Project pv = wVol.activeProject();
        pv.cpcl = 200; pv.staStart = 0; pv.syncStaEndFromCpcl();
        pv.points.add(buatTitik(pv, "STA 0+025",
                0.308, 0.313, 0.402, 0.407, 0.394, 0.20));
        pv.volume.plesterHeightMode = Model.VolumeSettings.HEIGHT_HT;
        pv.volume.pasanganLeftOverride = 59.0;
        Workspace wVol2 = Workspace.fromJson(wVol.toJson());
        check("v2.3 roundtrip JSON titik dan pengaturan volume terbawa",
                wVol2.activeProject().points.size() == 1
                        && close(wVol2.activeProject().points.get(0).a1, 0.308)
                        && wVol2.activeProject().volume.plesterHeightMode
                                .equals(Model.VolumeSettings.HEIGHT_HT)
                        && wVol2.activeProject().volume.pasanganLeftOverride != null
                        && close(wVol2.activeProject().volume.pasanganLeftOverride, 59));
        Workspace.Entry salinanVol = wVol.duplicate(wVol.entries.get(0).id);
        salinanVol.project.points.get(0).a1 = 0.999;
        salinanVol.project.volume.pasanganLeftOverride = 1.0;
        check("v2.3 duplikat menyalin titik+pengaturan dan mandiri dari asli",
                salinanVol.project.points.size() == 1
                        && close(wVol.entries.get(0).project.points.get(0).a1, 0.308)
                        && close(wVol.entries.get(0).project.volume.pasanganLeftOverride, 59));
        check("v2.3 hapus pekerjaan menghapus titiknya bersamanya",
                wVol.delete(salinanVol.id) && wVol.entries.size() == 1);
        // Reset volume mengosongkan titik + override, lokasi/segmen tetap.
        pv.resetVolume();
        check("v2.3 reset volume titik dan override kosong",
                pv.points.isEmpty() && pv.volume.pasanganLeftOverride == null
                        && pv.volume.plesterHeightMode
                                .equals(Model.VolumeSettings.HEIGHT_H));
        check("v2.3 instalasi baru titik volume kosong/0",
                Model.emptyProject().points.isEmpty()
                        && close(Volume.compute(Model.emptyProject()).pasanganTotal, 0));

        // PNG pilihan Monitoring/Volume/Lengkap + blok volume.
        int[] pngMon = ExportPlan.pngSize(volPas, ExportPlan.PNG_MONITORING);
        int[] pngVol = ExportPlan.pngSize(volPas, ExportPlan.PNG_VOLUME);
        int[] pngLengkap = ExportPlan.pngSize(volPas, ExportPlan.PNG_LENGKAP);
        check("v2.3 PNG Volume dan Lengkap lebih tinggi dari Monitoring",
                pngVol[0] == 1800 && pngLengkap[1] > pngMon[1]
                        && pngLengkap[1] > pngVol[1] && pngVol[1] > 700);
        String blokVol = "";
        for (ExportPlan.Block b : ExportPlan.volumeBlocks(volPas, ExportPlan.CONTENT_W, 1f)) {
            blokVol += b.title + " " + b.subtitle + " "
                    + String.join(" ", b.lines) + "\n";
            for (String[] row : b.rows)
                blokVol += String.join(" ", row) + "\n";
        }
        check("v2.3 blok volume memuat titik rata-rata volume material rumus sumber",
                blokVol.contains("Volume Terpasang") && blokVol.contains("0+025")
                        && blokVol.contains("Rata-rata")
                        && blokVol.contains("HASIL AKHIR")
                        && blokVol.contains("Volume Pasir")
                        && blokVol.contains("AHSP Kementerian PUPR"));
        // PDF halaman volume, titik banyak lanjut halaman, tidak meluber.
        Model.Project volBanyak = proyekVolume();
        for (int i = 0; i < 60; i++)
            volBanyak.points.add(buatTitik(volBanyak, "STA 0+" + (100 + i),
                    0.308, 0.313, 0.402, 0.407, 0.394, 0.20));
        java.util.List<java.util.List<ExportPlan.Placed>> volPages =
                ExportPlan.paginate(ExportPlan.volumeBlocks(
                        volBanyak, ExportPlan.CONTENT_W, 1f));
        boolean volFits = true;
        for (java.util.List<ExportPlan.Placed> page : volPages)
            for (ExportPlan.Placed pl : page)
                if (pl.y + pl.block.height > ExportPlan.recapContentHeight() + 0.01)
                    volFits = false;
        check("v2.3 PDF volume 60 titik lanjut halaman dan tidak meluber",
                volPages.size() > 1 && volFits
                        && ExportPlan.pdfVolumePages(volBanyak) == volPages.size());

        // Excel sheet Volume berumus.
        String xlsxVol = "";
        try {
            byte[] xb = XlsxExport.build(volPas, "Pekerjaan 1", true);
            StringBuilder all = new StringBuilder();
            try (java.util.zip.ZipInputStream zin = new java.util.zip.ZipInputStream(
                    new java.io.ByteArrayInputStream(xb))) {
                java.util.zip.ZipEntry ze;
                while ((ze = zin.getNextEntry()) != null)
                    all.append(new String(zin.readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8)).append("\n");
            }
            xlsxVol = all.toString();
        } catch (Exception e) {
            check("v2.3 xlsx volume terbuat (" + e + ")", false);
        }
        check("v2.3 xlsx sheet Volume AVERAGE titik dan baris kosong siap isi",
                xlsxVol.contains("VOLUME TERPASANG") && xlsxVol.contains("AVERAGE(D$")
                        && xlsxVol.contains("Titik Ukur STA"));
        check("v2.3 xlsx volume rumus panjang Rekap override dan volume pasangan",
                xlsxVol.contains("INDEX(Rekap!") && xlsxVol.contains("MATCH($D$")
                        && xlsxVol.contains("Override"));
        check("v2.3 xlsx lebar atas selalu rata a1/a2 B1/B2 tercatat saja",
                xlsxVol.contains("Selalu dari rata a1")
                        && xlsxVol.contains("Selalu dari rata a2")
                        && xlsxVol.contains("B1 bukaan atas")
                        && !xlsxVol.contains("Dari rata B1")
                        && !xlsxVol.contains("Dari rata B2"));
        check("v2.3 xlsx semua sheet kuning input hijau rumus jangan ditimpa",
                xlsxVol.contains("JANGAN DITIMPA")
                        && xlsxVol.contains("tinggal isi menyesuaikan lapangan")
                        && xlsxVol.contains("dataValidation"));
        check("v2.3 xlsx dropdown tinggi plester-acian H H+t Manual berumus IF",
                xlsxVol.contains("H saja,H + t,Manual")
                        && xlsxVol.contains("H + t"));
        check("v2.3 xlsx rekap CPCL dan m lari rumus dari Lokasi SUMIFS",
                xlsxVol.contains("TEXT(Lokasi!$B$")
                        && xlsxVol.contains("SUMIFS(Segmen!")
                        && xlsxVol.contains("SUMPRODUCT"));
        check("v2.3 xlsx nomor urut dan ringkasan segmen pengecualian berumus",
                xlsxVol.contains("ROW()-")
                        && xlsxVol.contains("Jumlah segmen terisi (rumus)")
                        && xlsxVol.contains("Jumlah pengecualian terisi (rumus)"));
        check("v2.3 xlsx sisa celah total SUMIF dan legenda nama dari Rekap",
                xlsxVol.contains("SUMIF(A$4:A$")
                        && xlsxVol.contains("Rekap!B7")
                        && xlsxVol.contains("COUNTA(B$4:B$"));
        check("v2.3 xlsx volume koefisien material dan sumber AHSP/SNI",
                xlsxVol.contains("7.776") && xlsxVol.contains("AHSP Kementerian PUPR")
                        && xlsxVol.contains("Material Terpakai"));

        // v2.4 STA titik otomatis + label tahap.
        check("v2.4 isi 0+000 tampil STA 0+000",
                Volume.displayPointName("0+000", 0).equals("STA 0+000"));
        check("v2.4 isi 1+250,5 tampil STA 1+250,5",
                Volume.displayPointName("1+250,5", 0).equals("STA 1+250,5"));
        check("v2.4 sudah STA 0+025 tidak dobel",
                Volume.displayPointName("STA 0+025", 0).equals("STA 0+025")
                        && Volume.displayPointName("sta 0+025", 0).equals("STA 0+025"));
        check("v2.4 nama bebas Titik A apa adanya",
                Volume.displayPointName("Titik A", 0).equals("Titik A"));
        check("v2.4 nama kosong label sopan Titik N",
                Volume.displayPointName("", 2).equals("Titik 3")
                        && Volume.displayPointName(null, 0).equals("Titik 1"));
        check("v2.4 edit titik STA dilepas tidak dobel",
                Volume.editPointName("STA 0+025").equals("0+025")
                        && Volume.editPointName("0+025").equals("0+025")
                        && Volume.editPointName("Titik A").equals("Titik A"));
        Model.Project volTahap = proyekVolume();
        Model.MeasurePoint tp1 = buatTitik(volTahap, "0+010",
                0.30, 0.30, 0.40, 0.40, 0.40, 0.20);
        tp1.stage = Volume.STAGE_PLESTER;
        Model.MeasurePoint tp2 = buatTitik(volTahap, "0+020",
                0.32, 0.32, 0.42, 0.42, 0.42, 0.20);
        tp2.stage = Volume.STAGE_ACIAN;
        volTahap.points.add(tp1); volTahap.points.add(tp2);
        check("v2.9 label tahap tidak tampil di baris titik dan STA otomatis",
                Volume.pointLine(tp1, 0).contains("STA 0+010")
                        && !Volume.pointLine(tp1, 0).contains("Plesteran")
                        && !Volume.pointLine(tp2, 1).contains("Acian"));
        check("v2.4 rata-rata tetap gabung semua tahap",
                close(Volume.compute(volTahap).avgA1, 0.31)
                        && Volume.compute(volTahap).pointCount == 2);
        Workspace wTahap = Workspace.initial();
        wTahap.activeProject().points.add(tp1);
        Workspace wTahap2 = Workspace.fromJson(wTahap.toJson());
        check("v2.9 tahap lama dinormalisasi default Pasangan Batu roundtrip JSON",
                wTahap2.activeProject().points.get(0).stage.equals("Pasangan Batu")
                        && wTahap2.activeProject().points.get(0).name.equals("0+010"));
        String jsonV23 = "{\"version\":3,\"projects\":[{\"id\":1,\"label\":\"Pekerjaan 1\","
                + "\"project\":{\"name\":\"X\",\"cpcl\":200,\"staStart\":0,\"staEnd\":200,"
                + "\"points\":[{\"id\":101,\"name\":\"0+000\",\"date\":\"2026-01-01\","
                + "\"a1\":0.3,\"a2\":0.3,\"b1\":0.4,\"b2\":0.4,\"h\":0.4,\"t\":0.2}]}}]}";
        Workspace wV23 = Workspace.fromJson(jsonV23);
        check("v2.4 migrasi v2.3 tanpa stage default Pasangan Batu STA tampil benar",
                wV23.activeProject().points.get(0).stage.equals("Pasangan Batu")
                        && Volume.pointLine(wV23.activeProject().points.get(0), 0)
                                .contains("STA 0+000"));
        check("v2.9 xlsx STA otomatis berumus tanpa kolom tahap",
                xlsxVol.contains("STA otomatis") && xlsxVol.contains("SEARCH(&quot;+&quot;,B")
                        && !xlsxVol.contains("Tahap titik"));
        check("v2.9 teks detail volume STA otomatis tanpa label tahap titik",
                Volume.detailText(volTahap).contains("1. STA 0+010")
                        && !Volume.detailText(volTahap).contains("STA 0+010 • 01-01-2026 • Plesteran"));

        // v2.5 tampilan volume rapi: format, tabel, HASIL AKHIR.
        check("v2.5 format angka Indonesia desimal tetap sejajar",
                Volume.fmtDec(47255.415, 1).equals("47.255,4")
                        && Volume.fmtArea(160).equals("160,00")
                        && Volume.fmtVol(279.885).equals("279,885")
                        && Volume.fmtZak(945.108).equals("945,108")
                        && Volume.fmtDim(0.3).equals("0,300"));
        Volume.Result rRapi = Volume.compute(volPas);
        java.util.List<String[]> tabel = Volume.tableRows(volPas, rRapi);
        check("v2.5 tabel hasil kepala Kiri Kanan Total dan 6 baris hasil",
                tabel.size() == 7 && tabel.get(0)[1].equals("Kiri")
                        && tabel.get(0)[2].equals("Kanan")
                        && tabel.get(0)[3].equals("Total")
                        && tabel.get(2)[0].contains("Volume Pasangan Batu"));
        check("v2.5 tabel volume pasangan kiri+kanan=total tampil",
                tabel.get(2)[3].equals(Volume.fmtVol(rRapi.pasanganTotal) + " m³")
                        && close(rRapi.pasanganLeft + rRapi.pasanganRight,
                                rRapi.pasanganTotal));
        java.util.List<String[]> akhir = Volume.conclusionRows(rRapi);
        check("v2.6 HASIL AKHIR tanpa pasangan batu urutan batu pasir semen plester acian",
                akhir.size() == 5
                        && akhir.get(0)[0].equals("Volume Batu")
                        && akhir.get(1)[0].equals("Volume Pasir")
                        && akhir.get(2)[0].equals("Volume Semen")
                        && akhir.get(3)[0].equals("Volume Plesteran")
                        && akhir.get(4)[0].equals("Volume Acian")
                        && akhir.stream().noneMatch(row -> row[0].equals("Volume Pasangan Batu")));
        check("v2.6 rincian batu pasir semen plester acian terpisah jumlah total",
                akhir.get(0)[2].contains("dari pasangan batu")
                        && akhir.get(0)[2].contains("x 1,200")
                        && close(rRapi.pasirPasangan + rRapi.pasirPlester, rRapi.pasirTotal)
                        && akhir.get(1)[1].equals(Volume.fmtVol(rRapi.pasirTotal) + " m³")
                        && akhir.get(1)[2].contains("pasangan") && akhir.get(1)[2].contains("plesteran")
                        && akhir.get(1)[2].contains("acian tanpa pasir")
                        && close(rRapi.semenPasangan + rRapi.semenPlester
                                + rRapi.semenAcian, rRapi.semenTotalKg)
                        && akhir.get(2)[2].contains("pasangan") && akhir.get(2)[2].contains("plesteran")
                        && akhir.get(2)[2].contains("acian")
                        && akhir.get(3)[2].contains("kiri") && akhir.get(4)[2].contains("kanan"));
        check("v2.6 semen zak dibulatkan ke atas contoh Ryan tepat utuh dan nol",
                Volume.zakBulat(14.09 * 50) == 15 && Volume.zakBulat(14.1 * 50) == 15
                        && Volume.zakBulat(14.7 * 50) == 15
                        && Volume.zakBulat(15.0 * 50) == 15
                        && Volume.zakBulat(0) == 0
                        && Volume.zakBulat(14156.2) == 284
                        && akhir.get(2)[1].equals(Volume.fmtKg(rRapi.semenTotalKg)
                                + " kg = " + rRapi.semenZakBulat + " zak"));
        java.util.List<String> rumus26 = Volume.formulaLines(rRapi);
        check("v2.6 detail pembulatan semen baris paling bawah rumus koefisien",
                rumus26.get(rumus26.size() - 1).startsWith("Pembulatan semen: ")
                        && rumus26.get(rumus26.size() - 1).contains("/ 50 kg = ")
                        && rumus26.get(rumus26.size() - 1).contains("dibulatkan ke atas menjadi "
                                + rRapi.semenZakBulat + " zak.")
                        && Volume.detailText(volPas).trim().endsWith(rumus26.get(rumus26.size() - 1)));
        String detailRapi = Volume.detailText(volPas);
        check("v2.5 teks detail HASIL AKHIR sebelum Rumus dan Koefisien ringkas",
                detailRapi.indexOf("HASIL AKHIR") > 0
                        && detailRapi.indexOf("HASIL AKHIR")
                                < detailRapi.indexOf("Rumus & Koefisien")
                        && detailRapi.contains("Volume Pasir:")
                        && detailRapi.contains("Volume Semen:"));
        boolean adaTabel = false, adaAkhir = false, adaRata = false;
        int idxTabel = -1, idxAkhir = -1, idxRumus = -1, bi = 0;
        for (ExportPlan.Block b : ExportPlan.volumeBlocks(
                volPas, ExportPlan.CONTENT_W, 1f)) {
            if (b.kind == ExportPlan.KIND_TABLE) { adaTabel = true; idxTabel = bi; }
            if (b.kind == ExportPlan.KIND_CONCLUSION) { adaAkhir = true; idxAkhir = bi; }
            if (b.kind == ExportPlan.KIND_POINT_TABLE || b.kind == ExportPlan.KIND_SKETCH) adaRata = true;
            if (b.kind == ExportPlan.KIND_SUBHEAD) idxRumus = bi;
            bi++;
        }
        check("v2.5 blok ekspor rata-rata tabel kesimpulan rumus berurutan",
                adaRata && adaTabel && adaAkhir && idxTabel < idxAkhir
                        && idxAkhir < idxRumus);
        check("v2.6 xlsx HASIL AKHIR material zak ROUNDUP detail pembulatan",
                xlsxVol.contains("HASIL AKHIR")
                        && xlsxVol.contains("Volume Batu (m³)")
                        && xlsxVol.contains("Volume Pasir (m³)")
                        && xlsxVol.contains("Volume Semen (zak, dibulatkan ke atas)")
                        && xlsxVol.contains("ROUNDUP(")
                        && xlsxVol.contains("Pembulatan semen: "));
        // v2.7 satuan superscript rapi + warna pengecualian satu.
        check("v2.7 label tabel tanpa satuan dobel angka hasil m³ m²",
                tabel.get(2)[0].equals("Volume Pasangan Batu")
                        && tabel.get(4)[0].equals("Luas Plesteran dalam + atas")
                        && tabel.get(6)[0].equals("Luas Acian dalam + atas")
                        && tabel.get(2)[1].endsWith(" m³")
                        && tabel.get(4)[3].endsWith(" m²")
                        && tabel.get(6)[3].endsWith(" m²"));
        String semuaSatuan = Volume.detailText(volPas) + xlsxVol;
        check("v2.7 tidak ada satuan polos m3 m2 tersisa di teks dan xlsx",
                !semuaSatuan.contains(" m3") && !semuaSatuan.contains("(m3)")
                        && !semuaSatuan.contains(" m2") && !semuaSatuan.contains("(m2)")
                        && semuaSatuan.contains("m³") && semuaSatuan.contains("m²"));
        check("v2.7 warna pengecualian satu abu kebiruan alpha isian sama",
                Model.COLOR_EXCLUSION == 0xFF37474F
                        && Model.EXCLUSION_FILL_ALPHA == 110
                        && contohProject().colorExclusion == Model.COLOR_EXCLUSION);
        check("v2.5 hitungan tidak berubah dari v2.4",
                close(rRapi.pasanganTotal, rp.pasanganTotal)
                        && close(rRapi.pasirTotal, rp.pasirTotal)
                        && close(rRapi.semenTotalKg, rp.semenTotalKg));

        // v2.8 Detail Strip Map Per 5 m di paling akhir PDF.
        Model.Project balingbing28 = proyekVolume();
        java.util.List<double[]> detail28 = ExportPlan.detailRanges(balingbing28);
        check("v2.8 CPCL 200 detail 4 halaman per 50 m",
                detail28.size() == 4
                        && detail28.get(0)[0] == 0 && detail28.get(0)[1] == 50
                        && detail28.get(1)[0] == 50 && detail28.get(1)[1] == 100
                        && detail28.get(2)[0] == 100 && detail28.get(2)[1] == 150
                        && detail28.get(3)[0] == 150 && detail28.get(3)[1] == 200
                        && ExportPlan.DETAIL_PAGE_SPAN == 50
                        && ExportPlan.DETAIL_TICK_STEP == 5);
        Model.Project offset28 = proyekVolume();
        offset28.staStart = 25; offset28.cpcl = 120; offset28.syncStaEndFromCpcl();
        java.util.List<double[]> detailOffset = ExportPlan.detailRanges(offset28);
        check("v2.8 detail mengikuti STA awal dan potongan terakhir boleh <50 m",
                detailOffset.size() == 3
                        && detailOffset.get(0)[0] == 25 && detailOffset.get(0)[1] == 75
                        && detailOffset.get(2)[0] == 125 && detailOffset.get(2)[1] == 145);
        check("v2.8 halaman detail ikut dihitung paling akhir PDF",
                ExportPlan.pdfDetailPages(balingbing28) == 4
                        && ExportPlan.pdfPageCount(balingbing28)
                                == 1 + ExportPlan.pdfExclusionContinuationPages(balingbing28)
                                        + ExportPlan.paginate(ExportPlan.recapBlocks(balingbing28)).size()
                                        + ExportPlan.pdfVolumePages(balingbing28) + 4);
        Logic.LabelLayout eks28 = Logic.fitExclusionLabel(
                "Eksisting Lama", 69.8, 75, 62, 84, 10.5);
        check("v2.8 label Eksisting Lama 69,8-75 lengkap muat di pita detail",
                eks28 != null && eks28.full && eks28.fitsInside(62, 84, 2.9)
                        && String.join(" ", eks28.lines).contains("0+069,8")
                        && String.join(" ", eks28.lines).contains("0+075")
                        && String.join(" ", eks28.lines).contains("5,2 m"));
        Logic.LabelLayout seg28 = Logic.fitSegmentLabel(
                50, 69.8, 236, 32, 10.5);
        check("v2.8 label segmen detail lengkap STA potongan + 19,8 m",
                seg28 != null && seg28.full
                        && String.join(" ", seg28.lines).contains("0+050")
                        && String.join(" ", seg28.lines).contains("0+069,8")
                        && String.join(" ", seg28.lines).contains("19,8 m"));

        Logic.LabelLayout segPendek28 = Logic.fitSegmentLabel(
                96, 100, 47, 28, 10.5);
        check("v2.8 segmen pendek detail label STA lengkap bertumpuk",
                segPendek28 != null && segPendek28.full
                        && String.join(" ", segPendek28.lines).contains("0+096")
                        && String.join(" ", segPendek28.lines).contains("0+100")
                        && String.join(" ", segPendek28.lines).contains("4 m"));

        // v2.9 tahap default tersembunyi + detail rumus/koefisien numerik.
        Model.Project balingbing29 = proyekVolume();
        addSeg(balingbing29, Logic.SIDE_LEFT, 2, 50, 200);
        addSeg(balingbing29, Logic.SIDE_RIGHT, 2, 50, 69.8);
        addSeg(balingbing29, Logic.SIDE_RIGHT, 2, 75, 200);
        addSeg(balingbing29, Logic.SIDE_LEFT, 3, 50, 175);
        addSeg(balingbing29, Logic.SIDE_RIGHT, 3, 50, 100);
        addSeg(balingbing29, Logic.SIDE_RIGHT, 3, 150, 175);
        addSeg(balingbing29, Logic.SIDE_LEFT, 4, 75, 175);
        addSeg(balingbing29, Logic.SIDE_RIGHT, 4, 75, 100);
        addSeg(balingbing29, Logic.SIDE_RIGHT, 4, 150, 175);
        balingbing29.points.add(buatTitik(balingbing29, "0+025", .300,.310,.400,.410,.500,.200));
        balingbing29.points.add(buatTitik(balingbing29, "0+050", .310,.300,.410,.400,.510,.190));
        balingbing29.points.add(buatTitik(balingbing29, "0+075", .290,.300,.390,.400,.490,.210));
        balingbing29.points.add(buatTitik(balingbing29, "0+100", .300,.290,.400,.390,.500,.200));
        balingbing29.points.add(buatTitik(balingbing29, "0+125", .300,.300,.400,.400,.500,.200));
        Volume.Result r29 = Volume.compute(balingbing29);
        String detail29 = String.join("\n", Volume.detailedLines(balingbing29, r29));
        // v3.0 STA dua kotak depan+belakang, plus default, tanpa nama bebas.
        check("v3.0 STA kosong 0 00 000 semuanya nol",
                Volume.composeSta("", "").equals("0+000")
                        && Volume.composeSta("0", "0").equals("0+000")
                        && Volume.composeSta("00", "00").equals("0+000")
                        && Volume.composeSta("0", "000").equals("0+000")
                        && Volume.composeSta("", "50").equals("0+050")
                        && Volume.composeSta("1", "").equals("1+000"));
        check("v3.0 STA belakang 50 dan 69,8 ternormalisasi",
                Volume.composeSta("0", "50").equals("0+050")
                        && Volume.composeSta("0", "5").equals("0+005")
                        && Volume.composeSta("0", "69,8").equals("0+069,8")
                        && Volume.composeSta("1", "250,5").equals("1+250,5")
                        && Volume.composeSta("0", "1250").equals("1+250"));
        check("v3.0 STA tersimpan dipecah dua kotak form",
                java.util.Arrays.equals(Volume.staParts("0+050"),
                        new String[]{"0", "050"})
                        && java.util.Arrays.equals(Volume.staParts("STA 1+250,5"),
                                new String[]{"1", "250,5"})
                        && java.util.Arrays.equals(Volume.staParts("50"),
                                new String[]{"0", "050"})
                        && java.util.Arrays.equals(Volume.staParts("Titik A"),
                                new String[]{"0", "000"})
                        && Volume.displayPointName("0+50", 0).equals("STA 0+050"));
        boolean staDepanInvalid = false, staBelakangInvalid = false;
        try { Volume.composeSta("A", "050"); }
        catch (IllegalArgumentException e) { staDepanInvalid = true; }
        try { Volume.composeSta("0", "50A"); }
        catch (IllegalArgumentException e) { staBelakangInvalid = true; }
        check("v3.0 STA kotak bukan angka ditolak",
                staDepanInvalid && staBelakangInvalid);
        check("v2.9 detail pasangan numerik persis contoh Balingbing",
                detail29.contains("1. PASANGAN BATU 1:4")
                        && detail29.contains("(0,300 + 0,400) / 2 x (0,500 + 0,200) x 150,0 m = 36,750 m³")
                        && detail29.contains("x 144,8 m = 35,476 m³")
                        && detail29.contains("Total volume pasangan = 36,750 + 35,476 = 72,226 m³")
                        && detail29.contains("Batu = 72,226 x 1,200 = 86,671 m³"));
        check("v2.9 detail plesteran acian koefisien dan total material",
                detail29.contains("2. PLESTERAN 1:3, TEBAL 1,5 cm")
                        && detail29.contains("Total luas plesteran = 100,00 + 60,00 = 160,00 m²")
                        && detail29.contains("Semen = 160,00 x 7,776 = 1.244,16 kg")
                        && detail29.contains("3. ACIAN (dalam + atas)")
                        && detail29.contains("Total luas acian = 80,00 + 40,00 = 120,00 m²")
                        && detail29.contains("Semen = 120,00 x 3,25 = 390,00 kg")
                        && detail29.contains("TOTAL MATERIAL TERPAKAI")
                        && detail29.contains("13.407,00 kg / 50 = 268,14 zak"));
        boolean detailPageBreak29 = false;
        for (ExportPlan.Block b : ExportPlan.volumeBlocks(
                balingbing29, ExportPlan.CONTENT_W, 1f))
            if (b.title.equals("Detail Rumus & Koefisien") && b.pageBreakBefore)
                detailPageBreak29 = true;
        check("v3.4 PDF volume tabel+sket, hasil, detail rumus 3 halaman",
                detailPageBreak29 && ExportPlan.pdfVolumePages(balingbing29) == 3
                        && ExportPlan.pdfPageCount(balingbing29) >= 10);
        // v3.4 tabel titik STA + sket ekspor rata-rata/warna mengikuti.
        balingbing29.types.get(2).color = 0xFF8E24AA;
        balingbing29.types.get(3).color = 0xFFFB8C00;
        ExportPlan.Block tabel34 = null, sket34 = null;
        for (ExportPlan.Block b : ExportPlan.volumeBlocks(
                balingbing29, ExportPlan.CONTENT_W, 1f)) {
            if (b.kind == ExportPlan.KIND_POINT_TABLE) tabel34 = b;
            if (b.kind == ExportPlan.KIND_SKETCH) sket34 = b;
        }
        check("v3.4 tabel titik kolom STA baris dimensi + rata-rata",
                tabel34 != null && tabel34.rows.size() == 9
                        && tabel34.rows.get(0)[1].equals("0+025")
                        && tabel34.rows.get(0)[6].equals("Rata-rata")
                        && tabel34.rows.get(1)[0].equals("a1")
                        && tabel34.rows.get(1)[6].equals("0,300")
                        && tabel34.rows.get(7)[6].equals("-"));
        check("v3.4 sket label rata-rata dan warna mengikuti strip map",
                sket34 != null && sket34.plesterColor == 0xFF8E24AA
                        && sket34.acianColor == 0xFFFB8C00
                        && sket34.rows.get(0)[1].equals("0,300")
                        && sket34.rows.get(2)[1].equals("-"));
        Model.Project satu34 = proyekVolume();
        satu34.points.add(buatTitik(satu34, "0+010", .312,.303,.413,.389,.500,.129));
        Model.Project tiga34 = proyekVolume();
        tiga34.points.add(buatTitik(tiga34, "0+010", .300,.300,.400,.400,.500,.100));
        tiga34.points.add(buatTitik(tiga34, "0+020", .330,.300,.430,.400,.500,.130));
        tiga34.points.add(buatTitik(tiga34, "0+030", .360,.300,.460,.400,.500,.160));
        String avgSatu34 = "", avgTiga34 = "";
        for (ExportPlan.Block b : ExportPlan.volumeBlocks(satu34, ExportPlan.CONTENT_W, 1f))
            if (b.kind == ExportPlan.KIND_SKETCH) avgSatu34 = b.rows.get(0)[1];
        for (ExportPlan.Block b : ExportPlan.volumeBlocks(tiga34, ExportPlan.CONTENT_W, 1f))
            if (b.kind == ExportPlan.KIND_SKETCH) avgTiga34 = b.rows.get(0)[1];
        check("v3.4 sket 1 titik isi sendiri, 3 titik rata-rata 3",
                avgSatu34.equals("0,312") && avgTiga34.equals("0,330"));
        Model.Project banyak34 = proyekVolume();
        for (int i = 0; i < 11; i++)
            banyak34.points.add(buatTitik(banyak34, "0+" + (i * 10),
                    .300,.300,.400,.400,.500,.100));
        int tabelBanyak34 = 0;
        boolean avgTerakhir34 = false;
        for (ExportPlan.Block b : ExportPlan.volumeBlocks(banyak34, ExportPlan.CONTENT_W, 1f)) {
            if (b.kind == ExportPlan.KIND_POINT_TABLE) {
                tabelBanyak34++;
                avgTerakhir34 = "Rata-rata".equals(
                        b.rows.get(0)[b.rows.get(0).length - 1]);
            }
        }
        check("v3.4 tabel 11 titik lanjut 2 tabel, rata-rata di tabel terakhir",
                tabelBanyak34 == 2 && avgTerakhir34);
        String xlsx29 = "";
        try {
            byte[] xb = XlsxExport.build(balingbing29, "Balingbing", true);
            StringBuilder all = new StringBuilder();
            try (java.util.zip.ZipInputStream zin = new java.util.zip.ZipInputStream(
                    new java.io.ByteArrayInputStream(xb))) {
                java.util.zip.ZipEntry ze;
                while ((ze = zin.getNextEntry()) != null)
                    all.append(new String(zin.readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8)).append("\n");
            }
            xlsx29 = all.toString();
        } catch (Exception e) {
            check("v2.9 xlsx detail terbuat (" + e + ")", false);
        }
        check("v2.9 xlsx detail rumus hidup tanpa tahap titik",
                xlsx29.contains("Detail Rumus &amp; Koefisien (rumus hidup)")
                        && xlsx29.contains("Total volume pasangan =")
                        && xlsx29.contains("TEXT(")
                        && !xlsx29.contains("Tahap titik"));

        // v3.5 STA minus/ke belakang + multi-lokasi satu PokTan.
        check("v3.5 parse -0+120 = -120", close(Logic.parseSta("-0+120"), -120));
        check("v3.5 parse -1+250 = -1250", close(Logic.parseSta("-1+250"), -1250));
        check("v3.5 format -120 -> -0+120", Logic.formatSta(-120).equals("-0+120"));
        check("v3.5 format -1250 -> -1+250", Logic.formatSta(-1250).equals("-1+250"));
        check("v3.5 rentang -0+120 sampai 0+720 = 840 m",
                Logic.formatStaRange(-120, 720).equals("-0+120 \u2013 0+720 (840 m)"));
        check("v3.5 tambah ke belakang -0+100 sampai 0+200 = CPCL 300",
                close(Logic.staEndFromCpcl(-100, 300), 200)
                        && Logic.formatSta(-100).equals("-0+100"));
        check("v3.5 titik -0+050 dari kotak -0 dan 050",
                Volume.composeSta("-0", "050").equals("-0+050")
                        && Volume.displayPointName("-0+050", 0).equals("STA -0+050")
                        && Volume.staParts("-0+050")[0].equals("-0"));
        Model.Project minus35 = proyekVolume();
        minus35.cpcl = 840; minus35.staStart = -120; minus35.syncStaEndFromCpcl();
        addSeg(minus35, Logic.SIDE_LEFT, 2, -120, 0);
        addSeg(minus35, Logic.SIDE_RIGHT, 2, -120, 720);
        minus35.points.add(buatTitik(minus35, "-0+050", .3,.3,.4,.4,.5,.1));
        check("v3.5 segmen minus volume panjang kiri 120 kanan 840",
                close(Volume.compute(minus35).pasanganLenLeft, 120)
                        && close(Volume.compute(minus35).pasanganLenRight, 840));
        check("v3.5 detail per 50 m melewati nol",
                ExportPlan.detailRanges(minus35).size() == 17
                        && close(ExportPlan.detailRanges(minus35).get(2)[0], -20)
                        && close(ExportPlan.detailRanges(minus35).get(2)[1], 30));

        Workspace ws35 = Workspace.initial();
        Workspace.Entry entry35 = ws35.activeEntry();
        entry35.project.name = "Rehabilitasi Jaringan Irigasi Tersier";
        entry35.project.poktan = "Balingbing";
        entry35.project.cpcl = 100; entry35.project.staStart = 0;
        entry35.project.syncStaEndFromCpcl();
        addSeg(entry35.project, Logic.SIDE_LEFT, 1, 0, 100);
        addSeg(entry35.project, Logic.SIDE_RIGHT, 1, 0, 100);
        addSeg(entry35.project, Logic.SIDE_LEFT, 2, 0, 80);
        addSeg(entry35.project, Logic.SIDE_RIGHT, 2, 0, 75);
        entry35.project.points.add(buatTitik(entry35.project, "0+050",
                .3,.3,.4,.4,.5,.1));
        Workspace.Location locB35 = entry35.addLocation("", 125, 0);
        addSeg(locB35.project, Logic.SIDE_LEFT, 1, 0, 125);
        addSeg(locB35.project, Logic.SIDE_RIGHT, 1, 0, 110);
        addSeg(locB35.project, Logic.SIDE_LEFT, 2, 25, 125);
        addSeg(locB35.project, Logic.SIDE_RIGHT, 2, 20, 110);
        locB35.project.points.add(buatTitik(locB35.project, "0+050",
                .34,.32,.43,.40,.55,.14));
        Workspace.Location locC35 = entry35.addLocation("", 840, -120);
        check("v3.5 tambah lokasi A B C tanpa ganti PokTan",
                entry35.locations.size() == 3
                        && locB35.label.equals("Lokasi B")
                        && locC35.label.equals("Lokasi C")
                        && close(locC35.project.staEnd, 720)
                        && entry35.activeLocation() == locC35);
        entry35.deleteLocation(locC35.id);
        Workspace.Combined combined35 = Workspace.combined(entry35);
        check("v3.5 gabungan A100+B125 CPCL 225 dan 450 m lari",
                close(combined35.cpclTotal, 225) && close(combined35.totalMLari, 450));
        check("v3.5 persen gabungan tertimbang dari total selesai/target",
                close(combined35.recapByType.get(1L).selesaiTotal, 435)
                        && close(combined35.recapByType.get(1L).persenTotal, 435.0 / 450 * 100));
        double semenPerLokasi35 = Volume.compute(entry35.locations.get(0).project).semenTotalKg
                + Volume.compute(entry35.locations.get(1).project).semenTotalKg;
        check("v3.5 material gabungan jumlah per lokasi, zak dari total kg",
                close(combined35.semenKg, semenPerLokasi35)
                        && combined35.semenZakBulat == Volume.zakBulat(semenPerLokasi35));
        String json35 = ws35.toJson();
        Workspace restored35 = Workspace.fromJson(json35);
        check("v3.5 JSON multi-lokasi pulih utuh",
                restored35.activeEntry().locations.size() == 2
                        && restored35.activeEntry().locations.get(1).label.equals("Lokasi B")
                        && close(restored35.activeEntry().totalCpcl(), 225));
        check("v3.5 satu lokasi tanpa halaman gabungan",
                ExportPlan.pdfCombinedPages(Workspace.initial().activeEntry()) == 0);
        check("v3.5 PDF gabungan di depan lalu detail lokasi",
                ExportPlan.pdfCombinedPages(entry35) == 2
                        && ExportPlan.pdfPageCount(entry35) == 2
                        + ExportPlan.pdfPageCount(entry35.locations.get(0).project)
                        + ExportPlan.pdfPageCount(entry35.locations.get(1).project));
        String xlsx35 = "";
        try {
            byte[] xb = XlsxExport.build(entry35, true);
            StringBuilder all = new StringBuilder();
            try (java.util.zip.ZipInputStream zin = new java.util.zip.ZipInputStream(
                    new java.io.ByteArrayInputStream(xb))) {
                java.util.zip.ZipEntry ze;
                while ((ze = zin.getNextEntry()) != null)
                    all.append(new String(zin.readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8)).append("\n");
            }
            xlsx35 = all.toString();
        } catch (Exception e) {
            check("v3.5 xlsx multi-lokasi terbuat (" + e + ")", false);
        }
        check("v3.5 xlsx sheet Gabungan + A/B berumus",
                xlsx35.contains("Gabungan") && xlsx35.contains("A Lokasi")
                        && xlsx35.contains("B Lokasi")
                        && xlsx35.contains("TOTAL POKTAN")
                        && xlsx35.contains("SUM(B"));

        check("v3.6 label sket b1 input 0.527 tampil 0,527",
                "0,527".equals(Volume.sketchValueText("0.527")));
        check("v3.6 label sket kosong tetap kosong",
                Volume.sketchValueText("").isEmpty());
        Volume.Result avgSketch = new Volume.Result();
        avgSketch.avgA1 = 0.312; avgSketch.avgA2 = 0.303;
        avgSketch.avgB1 = 0.413; avgSketch.avgB2 = 0.389;
        avgSketch.avgH = 0.500; avgSketch.avgT = 0.129;
        avgSketch.avgCapB1 = 0.655; avgSketch.avgCapB2 = 0.481;
        String[] sketchVals = Volume.averageSketchValues(avgSketch);
        check("v3.6 sket rata-rata hasil akhir terisi a1 b1 H B1",
                "0,312".equals(sketchVals[0]) && "0,413".equals(sketchVals[2])
                        && "0,500".equals(sketchVals[4])
                        && "0,655".equals(sketchVals[6]));

        System.out.println("Tes logika: " + passed + " lulus, " + failed + " gagal");
        if (failed > 0) System.exit(1);
    }


    /** Data contoh umum untuk tes ekspor: CPCL 250, pengecualian kanan 6 m. */
    static Model.Project contohProject() {
        Model.Project p = new Model.Project();
        p.name = "Rehabilitasi Jaringan Irigasi Tersier";
        p.kabupaten = "Kabupaten Contoh";
        p.kecamatan = "Kecamatan Contoh";
        p.desa = "Desa Contoh";
        p.di = "D.I. Contoh";
        p.poktan = "PokTan Contoh";
        p.cpcl = 250;
        p.staStart = 0;
        p.syncStaEndFromCpcl();
        p.types = Model.defaultTypes();
        addSeg(p, Logic.SIDE_LEFT, 1, 0, 250);
        addSeg(p, Logic.SIDE_RIGHT, 1, 0, 60);
        addSeg(p, Logic.SIDE_RIGHT, 1, 66, 250);
        addSeg(p, Logic.SIDE_LEFT, 2, 50, 250);
        addSeg(p, Logic.SIDE_RIGHT, 2, 50, 60);
        addSeg(p, Logic.SIDE_RIGHT, 2, 66, 250);
        Model.Exclusion e = new Model.Exclusion();
        e.id = p.newId();
        e.side = Logic.SIDE_RIGHT;
        e.start = 60;
        e.end = 66;
        e.reason = "Eksisting Lama";
        e.typeIds.add(1L);
        e.typeIds.add(2L);
        p.exclusions.add(e);
        return p;
    }

    private static void addSeg(Model.Project p, String side, long typeId,
                               double start, double end) {
        Model.Segment s = new Model.Segment();
        s.id = p.newId();
        s.side = side;
        s.typeId = typeId;
        s.start = start;
        s.end = end;
        s.date = "2026-01-01";
        p.segments.add(s);
    }


    private static Model.Exclusion buatExcl(Model.Project p, String side,
                                            double start, double end,
                                            String reason, long... typeIds) {
        Model.Exclusion e = new Model.Exclusion();
        e.id = p.newId(); e.side = side; e.start = start; e.end = end;
        e.reason = reason;
        for (long t : typeIds) e.typeIds.add(t);
        return e;
    }

    private static Model.Project proyekVolume() {
        Model.Project p = new Model.Project();
        p.name = "Rehabilitasi Jaringan Irigasi Tersier";
        p.cpcl = 200;
        p.staStart = 0;
        p.syncStaEndFromCpcl();
        p.types = Model.defaultTypes();
        return p;
    }

    private static Model.MeasurePoint buatTitik(Model.Project p, String name,
                                                double a1, double a2,
                                                double b1, double b2,
                                                double h, double t) {
        Model.MeasurePoint pt = new Model.MeasurePoint();
        pt.id = p.newId();
        pt.name = name;
        pt.date = "2026-01-01";
        pt.a1 = a1; pt.a2 = a2; pt.b1 = b1; pt.b2 = b2;
        pt.h = h; pt.t = t;
        return pt;
    }

    static boolean throwsDim(String s, boolean optional) {
        try { Volume.parseDimension(s, "a1", optional); return false; }
        catch (IllegalArgumentException e) { return true; }
    }

    static boolean throwsParse(String s) {
        try { Logic.parseSta(s); return false; }
        catch (IllegalArgumentException e) { return true; }
    }

    static boolean throwsCpcl(String s) {
        try { Logic.parseCpcl(s); return false; }
        catch (IllegalArgumentException e) { return true; }
    }

    static boolean throwsLength() {
        try { Logic.endFromLength(50, 0); return false; }
        catch (IllegalArgumentException e) { return true; }
    }
}
