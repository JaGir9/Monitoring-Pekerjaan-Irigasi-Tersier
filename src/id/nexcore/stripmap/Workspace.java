package id.nexcore.stripmap;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Banyak pekerjaan/lokasi dalam satu penyimpanan lokal.
 * Logika murni tanpa Android agar migrasi dan isolasi data bisa dites di JVM.
 *
 * Format JSON v4: satu entri Pekerjaan/PokTan dapat berisi banyak
 * lokasi (Lokasi A, B, C, ...), masing-masing proyek/strip map sendiri.
 * Format v3/v2/v1 otomatis dimigrasi menjadi Lokasi A.
 * Format v1 (satu proyek datar) otomatis dimigrasi menjadi "Pekerjaan 1",
 * format v2 (banyak pekerjaan tanpa field lokasi/CPCL) terbawa utuh:
 * Field lokasi kosong, dan CPCL
 * diturunkan dari panjang STA lama (STA akhir - STA awal).
 */
public final class Workspace {

    /** Satu titik/lokasi di dalam satu Pekerjaan/PokTan (v3.5). */
    public static class Location {
        public long id;
        public String label;
        public Model.Project project;
        public Location(long id, String label, Model.Project project) {
            this.id = id; this.label = label; this.project = project;
        }
    }

    public static class Entry {
        public long id;
        public String label;
        /** Proyek lokasi aktif; selalu menunjuk salah satu locations. */
        public Model.Project project;
        public final List<Location> locations = new ArrayList<>();
        public long activeLocationId = 1;
        public long nextLocationId = 2;
        /** Tampilan SEMUA: total gabungan + kartu semua lokasi. */
        public boolean showAll = false;

        public Entry(long id, String label, Model.Project project) {
            this.id = id; this.label = label; this.project = project;
            locations.add(new Location(1, "Lokasi A", project));
            activeLocationId = 1;
            nextLocationId = 2;
        }

        public Location activeLocation() {
            ensureLocations();
            for (Location loc : locations)
                if (loc.id == activeLocationId) { project = loc.project; return loc; }
            Location first = locations.get(0);
            activeLocationId = first.id;
            project = first.project;
            return first;
        }

        public void ensureLocations() {
            if (locations.isEmpty()) {
                if (project == null) project = Model.emptyProject();
                locations.add(new Location(1, "Lokasi A", project));
                activeLocationId = 1;
                nextLocationId = Math.max(nextLocationId, 2);
            }
            long max = 0;
            for (Location loc : locations) max = Math.max(max, loc.id);
            nextLocationId = Math.max(nextLocationId, max + 1);
            boolean found = false;
            for (Location loc : locations) if (loc.id == activeLocationId) found = true;
            if (!found) activeLocationId = locations.get(0).id;
            for (Location loc : locations)
                if (loc.id == activeLocationId) project = loc.project;
            if (locations.size() <= 1) showAll = false;
        }

        public boolean setActiveLocation(long locationId) {
            ensureLocations();
            for (Location loc : locations) {
                if (loc.id == locationId) {
                    activeLocationId = locationId;
                    project = loc.project;
                    showAll = false;
                    return true;
                }
            }
            return false;
        }

        public String nextLocationLabel() {
            ensureLocations();
            for (int i = 0; ; i++) {
                String candidate = "Lokasi " + locationLetters(i);
                boolean used = false;
                for (Location loc : locations)
                    if (candidate.equalsIgnoreCase(loc.label.trim())) used = true;
                if (!used) return candidate;
            }
        }

        public static String locationLetters(int index) {
            StringBuilder sb = new StringBuilder();
            int n = index;
            do {
                sb.insert(0, (char) ('A' + (n % 26)));
                n = n / 26 - 1;
            } while (n >= 0);
            return sb.toString();
        }

        /** Tambah lokasi baru di PokTan yang sama dan jadikan aktif. */
        public Location addLocation(String label, double cpcl, double staStart) {
            ensureLocations();
            Model.Project src = activeLocation().project;
            Model.Project p = Model.emptyProject();
            p.name = src.name; p.kabupaten = src.kabupaten;
            p.kecamatan = src.kecamatan; p.desa = src.desa;
            p.di = src.di; p.poktan = src.poktan;
            p.cpcl = cpcl; p.staStart = staStart;
            p.syncStaEndFromCpcl();
            p.types = new ArrayList<>();
            for (Model.WorkType t : src.types) {
                Model.WorkType copy = new Model.WorkType(t.id, t.name, t.color);
                copy.defaultColor = t.defaultColor;
                p.types.add(copy);
            }
            p.colorUnfinished = src.colorUnfinished;
            p.colorExclusion = src.colorExclusion;
            p.colorUnfilled = src.colorUnfilled;
            p.nextId = Math.max(100, src.nextId);
            String clean = label == null || label.trim().isEmpty()
                    ? nextLocationLabel() : label.trim();
            Location loc = new Location(nextLocationId++, clean, p);
            locations.add(loc);
            activeLocationId = loc.id;
            project = p;
            showAll = false;
            return loc;
        }

        public boolean deleteLocation(long locationId) {
            ensureLocations();
            if (locations.size() <= 1) return false;
            Location found = null;
            for (Location loc : locations) if (loc.id == locationId) found = loc;
            if (found == null) return false;
            int idx = locations.indexOf(found);
            locations.remove(idx);
            if (activeLocationId == locationId) {
                Location next = locations.get(Math.min(idx, locations.size() - 1));
                activeLocationId = next.id;
                project = next.project;
            }
            if (locations.size() <= 1) showAll = false;
            return true;
        }

        public double totalCpcl() {
            ensureLocations();
            double total = 0;
            for (Location loc : locations) total += loc.project.effectiveCpcl();
            return total;
        }

        /** Samakan metadata PokTan + nama/warna jenis ke semua lokasi. */
        public void syncSharedFieldsFromActive() {
            ensureLocations();
            Model.Project src = activeLocation().project;
            for (Location loc : locations) {
                Model.Project p = loc.project;
                if (p == src) continue;
                p.name = src.name; p.kabupaten = src.kabupaten;
                p.kecamatan = src.kecamatan; p.desa = src.desa;
                p.di = src.di; p.poktan = src.poktan;
                p.colorUnfinished = src.colorUnfinished;
                p.colorExclusion = src.colorExclusion;
                p.colorUnfilled = src.colorUnfilled;
                for (Model.WorkType st : src.types) {
                    Model.WorkType found = null;
                    for (Model.WorkType t : p.types) if (t.id == st.id) found = t;
                    if (found == null) {
                        Model.WorkType copy = new Model.WorkType(st.id, st.name, st.color);
                        copy.defaultColor = st.defaultColor;
                        p.types.add(copy);
                    } else {
                        found.name = st.name;
                        found.color = st.color;
                        found.defaultColor = st.defaultColor;
                    }
                }
            }
        }
    }

    public final List<Entry> entries = new ArrayList<>();
    public long activeId = 1;
    public long nextEntryId = 2;

    public Entry activeEntry() {
        for (Entry e : entries) if (e.id == activeId) return e;
        return entries.isEmpty() ? null : entries.get(0);
    }

    public Model.Project activeProject() {
        Entry e = activeEntry();
        return e == null ? null : e.activeLocation().project;
    }

    public Entry entryById(long id) {
        for (Entry e : entries) if (e.id == id) return e;
        return null;
    }

    public boolean setActive(long id) {
        if (entryById(id) == null) return false;
        activeId = id;
        return true;
    }

    /** Nama default terkecil "Pekerjaan N" yang belum dipakai. */
    public String nextDefaultLabel() {
        for (int n = 1; ; n++) {
            String candidate = "Pekerjaan " + n;
            if (!labelUsed(candidate)) return candidate;
        }
    }

    private boolean labelUsed(String label) {
        for (Entry e : entries)
            if (e.label != null && e.label.trim().equalsIgnoreCase(label.trim())) return true;
        return false;
    }

    /** Tambah pekerjaan kosong baru dan langsung jadikan aktif. Tanpa batas buatan. */
    public Entry addNew() {
        Entry e = new Entry(nextEntryId++, nextDefaultLabel(), Model.emptyProject());
        entries.add(e);
        activeId = e.id;
        return e;
    }

    /** Duplikat mendalam: mengubah salinan tidak mengubah aslinya. */
    public Entry duplicate(long id) {
        Entry src = entryById(id);
        if (src == null) return null;
        String base = src.label + " (salinan)";
        String label = base;
        for (int n = 2; labelUsed(label); n++) label = base + " " + n;
        src.ensureLocations();
        Entry copy = new Entry(nextEntryId++, label,
                deepCopy(src.locations.get(0).project));
        copy.locations.clear();
        for (Location loc : src.locations)
            copy.locations.add(new Location(loc.id, loc.label, deepCopy(loc.project)));
        copy.activeLocationId = src.activeLocationId;
        copy.nextLocationId = src.nextLocationId;
        copy.showAll = src.showAll;
        copy.ensureLocations();
        entries.add(entries.indexOf(src) + 1, copy);
        activeId = copy.id;
        return copy;
    }

    /** Hapus pekerjaan. Pekerjaan terakhir tidak boleh dihapus. */
    public boolean delete(long id) {
        if (entries.size() <= 1) return false;
        Entry e = entryById(id);
        if (e == null) return false;
        int idx = entries.indexOf(e);
        entries.remove(idx);
        if (activeId == id) {
            Entry next = entries.get(Math.min(idx, entries.size() - 1));
            activeId = next.id;
        }
        return true;
    }

    public boolean rename(long id, String label) {
        Entry e = entryById(id);
        if (e == null || label == null || label.trim().isEmpty()) return false;
        e.label = label.trim();
        return true;
    }

    /** Ganti isi pekerjaan aktif saja (reset/kosongkan). */
    public void replaceActiveProject(Model.Project p) {
        Entry e = activeEntry();
        if (e != null) {
            Location loc = e.activeLocation();
            loc.project = p;
            e.project = p;
        }
    }

    /** Total gabungan semua lokasi dalam satu Pekerjaan/PokTan. */
    public static final class Combined {
        public double cpclTotal;
        public double totalMLari;
        public final java.util.Map<Long, Logic.RecapTotal> recapByType =
                new LinkedHashMap<>();
        public double pasanganTotal, plesterTotal, acianTotal;
        public double batu, pasir, semenKg;
        public long semenZakBulat;
    }

    public static Combined combined(Entry entry) {
        Combined c = new Combined();
        if (entry == null) return c;
        entry.ensureLocations();
        c.cpclTotal = entry.totalCpcl();
        c.totalMLari = Logic.totalMLari(c.cpclTotal);
        // Jenis dari lokasi pertama; lokasi lain disinkronkan id/namanya.
        for (Model.WorkType type : entry.locations.get(0).project.types) {
            Logic.RecapTotal total = new Logic.RecapTotal();
            for (Location loc : entry.locations) {
                Model.Project p = loc.project;
                Model.WorkType found = null;
                for (Model.WorkType t : p.types) if (t.id == type.id) found = t;
                if (found == null) continue;
                Logic.RecapTotal r = Logic.recapTotal(p.effectiveCpcl(),
                        p.staStart, p.staEnd,
                        p.segmentIntervals(Logic.SIDE_LEFT, found.id),
                        p.segmentIntervals(Logic.SIDE_RIGHT, found.id),
                        p.exclusionIntervals(Logic.SIDE_LEFT, found.id),
                        p.exclusionIntervals(Logic.SIDE_RIGHT, found.id));
                total.cpcl += r.cpcl;
                total.targetKiriKotor += r.targetKiriKotor;
                total.targetKananKotor += r.targetKananKotor;
                total.totalKotor += r.totalKotor;
                total.pengecualianKiri += r.pengecualianKiri;
                total.pengecualianKanan += r.pengecualianKanan;
                total.targetBersihKiri += r.targetBersihKiri;
                total.targetBersihKanan += r.targetBersihKanan;
                total.totalBersih += r.totalBersih;
                total.selesaiKiri += r.selesaiKiri;
                total.selesaiKanan += r.selesaiKanan;
                total.selesaiTotal += r.selesaiTotal;
            }
            total.sisaTotal = Math.max(0, total.totalBersih - total.selesaiTotal);
            total.persenTotal = total.totalBersih <= Logic.EPS ? 0
                    : total.selesaiTotal / total.totalBersih * 100.0;
            c.recapByType.put(type.id, total);
        }
        for (Location loc : entry.locations) {
            Volume.Result r = Volume.compute(loc.project);
            c.pasanganTotal += r.pasanganTotal;
            c.plesterTotal += r.plesterTotal;
            c.acianTotal += r.acianTotal;
            c.batu += r.batu;
            c.pasir += r.pasirTotal;
            c.semenKg += r.semenTotalKg;
        }
        c.semenZakBulat = Volume.zakBulat(c.semenKg);
        return c;
    }

    public static Model.Project deepCopy(Model.Project p) {
        return projectFromMap(projectToMap(p));
    }

    /** Nama dasar file ekspor dari pekerjaan aktif agar tidak tertukar antar lokasi. */
    public String exportBaseName() {
        Entry e = activeEntry();
        String label = e == null ? "" : e.label;
        Model.Project p = e == null ? null : e.project;
        // Utamakan PokTan/D.I. (pendek, khas lokasi), lalu nama pekerjaan.
        String khas = "";
        if (p != null) {
            if (!p.poktan.trim().isEmpty()) khas = p.poktan;
            else if (!p.di.trim().isEmpty()) khas = p.di;
            else if (!p.desa.trim().isEmpty()) khas = p.desa;
            else khas = p.name;
        }
        String base = sanitize(label);
        String proj = sanitize(khas);
        if (!base.isEmpty() && !proj.isEmpty()
                && !proj.equalsIgnoreCase(base)
                && !proj.equalsIgnoreCase("Pekerjaan-Irigasi")
                && !proj.equalsIgnoreCase("Contoh-Pekerjaan-Irigasi")) {
            base = base + "-" + proj;
        }
        if (base.isEmpty()) base = proj;
        if (base.isEmpty()) base = "Monitoring-Pekerjaan-Irigasi-Tersier";
        if (e != null) {
            e.ensureLocations();
            if (e.locations.size() > 1)
                base += e.showAll ? "-Semua-Lokasi"
                        : "-" + sanitize(e.activeLocation().label);
        }
        return base;
    }

    static String sanitize(String s) {
        if (s == null) return "";
        return s.trim().replaceAll("[^A-Za-z0-9 _-]", "").replace(' ', '-')
                .replaceAll("-+", "-").replaceAll("^-|-$", "");
    }

    public static Workspace initial() {
        Workspace w = new Workspace();
        w.entries.add(new Entry(1, "Pekerjaan 1", Model.emptyProject()));
        w.activeId = 1;
        w.nextEntryId = 2;
        return w;
    }

    // ---------- Serialisasi ----------
    public String toJson() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("version", 4);
        root.put("activeId", activeId);
        root.put("nextEntryId", nextEntryId);
        List<Object> arr = new ArrayList<>();
        for (Entry e : entries) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", e.id);
            x.put("label", e.label);
            e.ensureLocations();
            // "project" dipertahankan sebagai lokasi aktif untuk pembaca lama.
            x.put("project", projectToMap(e.activeLocation().project));
            x.put("activeLocationId", e.activeLocationId);
            x.put("nextLocationId", e.nextLocationId);
            x.put("showAll", e.showAll);
            List<Object> locs = new ArrayList<>();
            for (Location loc : e.locations) {
                Map<String, Object> lx = new LinkedHashMap<>();
                lx.put("id", loc.id);
                lx.put("label", loc.label);
                lx.put("project", projectToMap(loc.project));
                locs.add(lx);
            }
            x.put("locations", locs);
            arr.add(x);
        }
        root.put("projects", arr);
        return Json.write(root);
    }

    /** Seperti fromJson tetapi null bila JSON rusak (agar pemanggil bisa
     *  mencadangkan data asli, tidak menimpanya diam-diam). */
    public static Workspace tryFromJson(String json) {
        try {
            Object parsed = Json.parse(json);
            if (!(parsed instanceof Map)) return null;
            @SuppressWarnings("unchecked")
            Map<String, Object> root = (Map<String, Object>) parsed;
            if (!(root.get("projects") instanceof List)
                    && !root.containsKey("segments") && !root.containsKey("types")
                    && !root.containsKey("name")) return null;
        } catch (Exception e) {
            return null;
        }
        return fromJson(json);
    }

    /** Terima JSON v2, atau JSON v1 datar (dimigrasi jadi Pekerjaan 1). */
    public static Workspace fromJson(String json) {
        try {
            Object parsed = Json.parse(json);
            if (!(parsed instanceof Map)) return initial();
            @SuppressWarnings("unchecked")
            Map<String, Object> root = (Map<String, Object>) parsed;
            Object projects = root.get("projects");
            if (projects instanceof List) {
                Workspace w = new Workspace();
                long maxId = 0;
                for (Object item : (List<?>) projects) {
                    if (!(item instanceof Map)) continue;
                    @SuppressWarnings("unchecked")
                    Map<String, Object> x = (Map<String, Object>) item;
                    long id = (long) num(x.get("id"), w.entries.size() + 1);
                    String label = str(x.get("label"), "Pekerjaan " + (w.entries.size() + 1));
                    Object proj = x.get("project");
                    @SuppressWarnings("unchecked")
                    Model.Project p = proj instanceof Map
                            ? projectFromMap((Map<String, Object>) proj)
                            : Model.emptyProject();
                    Entry entry = new Entry(id, label, p);
                    Object locs = x.get("locations");
                    if (locs instanceof List && !((List<?>) locs).isEmpty()) {
                        entry.locations.clear();
                        for (Object locItem : (List<?>) locs) {
                            if (!(locItem instanceof Map)) continue;
                            @SuppressWarnings("unchecked")
                            Map<String, Object> lx = (Map<String, Object>) locItem;
                            long locId = (long) num(lx.get("id"),
                                    entry.locations.size() + 1);
                            String locLabel = str(lx.get("label"),
                                    "Lokasi " + Entry.locationLetters(entry.locations.size()));
                            Object locProj = lx.get("project");
                            @SuppressWarnings("unchecked")
                            Model.Project lp = locProj instanceof Map
                                    ? projectFromMap((Map<String, Object>) locProj)
                                    : Model.emptyProject();
                            entry.locations.add(new Location(locId, locLabel, lp));
                        }
                        if (entry.locations.isEmpty())
                            entry.locations.add(new Location(1, "Lokasi A", p));
                    }
                    entry.activeLocationId = (long) num(x.get("activeLocationId"), 1);
                    entry.nextLocationId = (long) num(x.get("nextLocationId"), 2);
                    entry.showAll = Boolean.TRUE.equals(x.get("showAll"));
                    entry.ensureLocations();
                    w.entries.add(entry);
                    maxId = Math.max(maxId, id);
                }
                if (w.entries.isEmpty()) return initial();
                w.activeId = (long) num(root.get("activeId"), w.entries.get(0).id);
                if (w.entryById(w.activeId) == null) w.activeId = w.entries.get(0).id;
                w.nextEntryId = Math.max((long) num(root.get("nextEntryId"), maxId + 1), maxId + 1);
                return w;
            }
            // v1: satu proyek datar -> Pekerjaan 1, data utuh terbawa.
            if (root.containsKey("segments") || root.containsKey("types")
                    || root.containsKey("name")) {
                Workspace w = new Workspace();
                w.entries.add(new Entry(1, "Pekerjaan 1", projectFromMap(root)));
                w.activeId = 1;
                w.nextEntryId = 2;
                return w;
            }
            return initial();
        } catch (Exception e) {
            return initial();
        }
    }

    public static String projectToJsonString(Model.Project p) {
        return Json.write(projectToMap(p));
    }

    public static Model.Project projectFromJsonString(String json) {
        try {
            Object parsed = Json.parse(json);
            if (parsed instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> map = (Map<String, Object>) parsed;
                return projectFromMap(map);
            }
        } catch (Exception ignored) { }
        return Model.emptyProject();
    }

    static Map<String, Object> projectToMap(Model.Project p) {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("version", 2);
        o.put("name", p.name);
        o.put("kabupaten", p.kabupaten); o.put("kecamatan", p.kecamatan);
        o.put("desa", p.desa); o.put("di", p.di); o.put("poktan", p.poktan);
        o.put("cpcl", p.cpcl);
        o.put("staStart", p.staStart); o.put("staEnd", p.staEnd);
        o.put("nextId", p.nextId);
        o.put("colorUnfinished", p.colorUnfinished);
        o.put("colorExclusion", p.colorExclusion);
        o.put("colorUnfilled", p.colorUnfilled);
        List<Object> types = new ArrayList<>();
        for (Model.WorkType t : p.types) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", t.id); x.put("name", t.name);
            x.put("color", t.color); x.put("defaultColor", t.defaultColor);
            types.add(x);
        }
        o.put("types", types);
        List<Object> segs = new ArrayList<>();
        for (Model.Segment s : p.segments) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", s.id); x.put("side", s.side); x.put("typeId", s.typeId);
            x.put("start", s.start); x.put("end", s.end); x.put("note", s.note);
            x.put("date", s.date == null ? "" : s.date);
            segs.add(x);
        }
        o.put("segments", segs);
        List<Object> exs = new ArrayList<>();
        for (Model.Exclusion e : p.exclusions) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", e.id); x.put("side", e.side);
            x.put("start", e.start); x.put("end", e.end);
            x.put("reason", e.reason); x.put("note", e.note);
            List<Object> tids = new ArrayList<>();
            if (e.typeIds != null) for (Long tid : e.typeIds) tids.add(tid);
            x.put("typeIds", tids);
            exs.add(x);
        }
        o.put("exclusions", exs);
        List<Object> gaps = new ArrayList<>();
        for (Model.MarkedGap g : p.markedGaps) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("side", g.side); x.put("typeId", g.typeId);
            x.put("start", g.start); x.put("end", g.end);
            gaps.add(x);
        }
        o.put("markedGaps", gaps);
        // Titik ukur STA + pengaturan volume terpasang (v2.3).
        List<Object> pts = new ArrayList<>();
        if (p.points != null) for (Model.MeasurePoint pt : p.points) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", pt.id);
            x.put("name", pt.name == null ? "" : pt.name);
            x.put("stage", Volume.STAGE_PASANGAN); // legacy, default tersembunyi
            x.put("date", pt.date == null ? "" : pt.date);
            x.put("a1", pt.a1); x.put("a2", pt.a2);
            x.put("b1", pt.b1); x.put("b2", pt.b2);
            x.put("h", pt.h); x.put("t", pt.t);
            x.put("capB1", pt.capB1); x.put("capB2", pt.capB2);
            pts.add(x);
        }
        o.put("points", pts);
        Model.VolumeSettings vs = p.volume == null
                ? new Model.VolumeSettings() : p.volume;
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("plesterHeightMode", vs.plesterHeightMode);
        v.put("acianHeightMode", vs.acianHeightMode);
        v.put("plesterManualHeight", vs.plesterManualHeight);
        v.put("acianManualHeight", vs.acianManualHeight);
        v.put("pasanganLeftOverride", vs.pasanganLeftOverride);
        v.put("pasanganRightOverride", vs.pasanganRightOverride);
        v.put("plesterLeftOverride", vs.plesterLeftOverride);
        v.put("plesterRightOverride", vs.plesterRightOverride);
        v.put("acianLeftOverride", vs.acianLeftOverride);
        v.put("acianRightOverride", vs.acianRightOverride);
        o.put("volume", v);
        return o;
    }

    static Model.Project projectFromMap(Map<String, Object> o) {
        Model.Project p = new Model.Project();
        p.name = str(o.get("name"), "");
        // Data lama (v1.0/v1.1) belum punya field lokasi: Kabupaten default
        // Field lokasi kosong, CPCL diturunkan dari panjang STA.
        p.kabupaten = o.containsKey("kabupaten") ? str(o.get("kabupaten"), "") : "";
        p.kecamatan = str(o.get("kecamatan"), "");
        p.desa = str(o.get("desa"), "");
        p.di = str(o.get("di"), "");
        p.poktan = str(o.get("poktan"), "");
        p.staStart = num(o.get("staStart"), 0);
        p.staEnd = num(o.get("staEnd"), 200);
        if (o.containsKey("cpcl")) {
            // Format baru: CPCL 0 berarti mode STA akhir manual, pertahankan.
            p.cpcl = Math.max(0, num(o.get("cpcl"), 0));
            if (p.cpcl > 0) p.syncStaEndFromCpcl();
        } else if (p.staEnd > p.staStart) {
            // Migrasi data lama: CPCL = panjang STA lama agar total m lari
            // langsung benar tanpa mengubah STA/segmen yang sudah ada.
            p.cpcl = p.staEnd - p.staStart;
        } else {
            p.cpcl = 0;
        }
        p.nextId = (long) num(o.get("nextId"), 100);
        p.colorUnfinished = (int) num(o.get("colorUnfinished"), Model.COLOR_UNFINISHED);
        p.colorExclusion = (int) num(o.get("colorExclusion"), Model.COLOR_EXCLUSION);
        p.colorUnfilled = (int) num(o.get("colorUnfilled"), Model.COLOR_UNFILLED);
        for (Object item : list(o.get("types"))) {
            if (!(item instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> x = (Map<String, Object>) item;
            Model.WorkType wt = new Model.WorkType(
                    (long) num(x.get("id"), p.types.size() + 1),
                    str(x.get("name"), "Pekerjaan"),
                    (int) num(x.get("color"), 0xFF607D8B));
            wt.defaultColor = (int) num(x.get("defaultColor"), wt.color);
            p.types.add(wt);
        }
        if (p.types.isEmpty()) p.types = Model.defaultTypes();
        for (Object item : list(o.get("segments"))) {
            if (!(item instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> x = (Map<String, Object>) item;
            Model.Segment s = new Model.Segment();
            s.id = (long) num(x.get("id"), p.newId());
            s.side = str(x.get("side"), Logic.SIDE_LEFT);
            s.typeId = (long) num(x.get("typeId"), 1);
            s.start = num(x.get("start"), 0);
            s.end = num(x.get("end"), 0);
            s.note = str(x.get("note"), "");
            s.date = str(x.get("date"), ""); // data lama: kosong = sebelumnya
            if (s.end > s.start) p.segments.add(s);
        }
        for (Object item : list(o.get("exclusions"))) {
            if (!(item instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> x = (Map<String, Object>) item;
            Model.Exclusion e = new Model.Exclusion();
            e.id = (long) num(x.get("id"), p.newId());
            e.side = str(x.get("side"), Logic.SIDE_BOTH);
            e.start = num(x.get("start"), 0);
            e.end = num(x.get("end"), 0);
            e.reason = str(x.get("reason"), "Lainnya");
            e.note = str(x.get("note"), "");
            // Data lama tanpa "typeIds" -> kosong = semua jenis (perilaku lama,
            // angka pengguna tidak berubah diam-diam).
            e.typeIds = new ArrayList<>();
            for (Object tid : list(x.get("typeIds")))
                if (tid instanceof Number) e.typeIds.add(((Number) tid).longValue());
            if (e.end > e.start) p.exclusions.add(e);
        }
        for (Object item : list(o.get("markedGaps"))) {
            if (!(item instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> x = (Map<String, Object>) item;
            Model.MarkedGap g = new Model.MarkedGap();
            g.side = str(x.get("side"), Logic.SIDE_LEFT);
            g.typeId = (long) num(x.get("typeId"), 1);
            g.start = num(x.get("start"), 0);
            g.end = num(x.get("end"), 0);
            if (g.end > g.start) p.markedGaps.add(g);
        }
        // Titik ukur volume (v2.3). Data lama tanpa "points" -> kosong,
        // tanpa "volume" -> pengaturan default (H saja, otomatis).
        for (Object item : list(o.get("points"))) {
            if (!(item instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> x = (Map<String, Object>) item;
            Model.MeasurePoint pt = new Model.MeasurePoint();
            pt.id = (long) num(x.get("id"), p.newId());
            pt.name = str(x.get("name"), "");
            // Tahap lama/default selalu Pasangan Batu dan tidak ditampilkan.
            pt.stage = Volume.STAGE_PASANGAN;
            pt.date = str(x.get("date"), "");
            pt.a1 = num(x.get("a1"), 0); pt.a2 = num(x.get("a2"), 0);
            pt.b1 = num(x.get("b1"), 0); pt.b2 = num(x.get("b2"), 0);
            pt.h = num(x.get("h"), 0); pt.t = num(x.get("t"), 0);
            pt.capB1 = x.get("capB1") instanceof Number
                    ? ((Number) x.get("capB1")).doubleValue() : null;
            pt.capB2 = x.get("capB2") instanceof Number
                    ? ((Number) x.get("capB2")).doubleValue() : null;
            p.points.add(pt);
        }
        Object vol = o.get("volume");
        if (vol instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> v = (Map<String, Object>) vol;
            Model.VolumeSettings vs = new Model.VolumeSettings();
            vs.plesterHeightMode = heightMode(str(v.get("plesterHeightMode"), ""));
            vs.acianHeightMode = heightMode(str(v.get("acianHeightMode"), ""));
            vs.plesterManualHeight = Math.max(0, num(v.get("plesterManualHeight"), 0));
            vs.acianManualHeight = Math.max(0, num(v.get("acianManualHeight"), 0));
            vs.pasanganLeftOverride = nullableNum(v.get("pasanganLeftOverride"));
            vs.pasanganRightOverride = nullableNum(v.get("pasanganRightOverride"));
            vs.plesterLeftOverride = nullableNum(v.get("plesterLeftOverride"));
            vs.plesterRightOverride = nullableNum(v.get("plesterRightOverride"));
            vs.acianLeftOverride = nullableNum(v.get("acianLeftOverride"));
            vs.acianRightOverride = nullableNum(v.get("acianRightOverride"));
            p.volume = vs;
        }
        return p;
    }

    private static String heightMode(String s) {
        if (Model.VolumeSettings.HEIGHT_HT.equals(s)
                || Model.VolumeSettings.HEIGHT_MANUAL.equals(s)) return s;
        return Model.VolumeSettings.HEIGHT_H;
    }

    private static Double nullableNum(Object v) {
        return v instanceof Number ? ((Number) v).doubleValue() : null;
    }

    private static String str(Object v, String fallback) {
        return v instanceof String ? (String) v : fallback;
    }

    private static double num(Object v, double fallback) {
        return v instanceof Number ? ((Number) v).doubleValue() : fallback;
    }

    private static List<?> list(Object v) {
        return v instanceof List ? (List<?>) v : new ArrayList<>();
    }

    /** JSON minimal: objek, array, string, angka, boolean, null. */
    static final class Json {
        static String write(Object v) {
            StringBuilder sb = new StringBuilder();
            writeValue(sb, v);
            return sb.toString();
        }

        private static void writeValue(StringBuilder sb, Object v) {
            if (v == null) { sb.append("null"); return; }
            if (v instanceof String) { writeString(sb, (String) v); return; }
            if (v instanceof Boolean) { sb.append(v); return; }
            if (v instanceof Number) {
                double d = ((Number) v).doubleValue();
                if (Double.isNaN(d) || Double.isInfinite(d)) sb.append(0);
                else if (d == Math.rint(d) && Math.abs(d) < 1e15) sb.append((long) d);
                else sb.append(d);
                return;
            }
            if (v instanceof Map) {
                sb.append('{');
                boolean first = true;
                for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                    if (!first) sb.append(',');
                    first = false;
                    writeString(sb, String.valueOf(e.getKey()));
                    sb.append(':');
                    writeValue(sb, e.getValue());
                }
                sb.append('}');
                return;
            }
            if (v instanceof List) {
                sb.append('[');
                boolean first = true;
                for (Object item : (List<?>) v) {
                    if (!first) sb.append(',');
                    first = false;
                    writeValue(sb, item);
                }
                sb.append(']');
                return;
            }
            writeString(sb, String.valueOf(v));
        }

        private static void writeString(StringBuilder sb, String s) {
            sb.append('"');
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                switch (c) {
                    case '"': sb.append("\\\""); break;
                    case '\\': sb.append("\\\\"); break;
                    case '\n': sb.append("\\n"); break;
                    case '\r': sb.append("\\r"); break;
                    case '\t': sb.append("\\t"); break;
                    default:
                        if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                        else sb.append(c);
                }
            }
            sb.append('"');
        }

        static Object parse(String s) {
            if (s == null) throw new IllegalArgumentException("JSON kosong");
            int[] pos = {0};
            Object v = parseValue(s, pos);
            skipWs(s, pos);
            if (pos[0] != s.length()) throw new IllegalArgumentException("JSON sisa");
            return v;
        }

        private static void skipWs(String s, int[] pos) {
            while (pos[0] < s.length() && Character.isWhitespace(s.charAt(pos[0]))) pos[0]++;
        }

        private static Object parseValue(String s, int[] pos) {
            skipWs(s, pos);
            if (pos[0] >= s.length()) throw new IllegalArgumentException("JSON terpotong");
            char c = s.charAt(pos[0]);
            if (c == '{') {
                pos[0]++;
                Map<String, Object> map = new LinkedHashMap<>();
                skipWs(s, pos);
                if (pos[0] < s.length() && s.charAt(pos[0]) == '}') { pos[0]++; return map; }
                while (true) {
                    String key = parseString(s, pos);
                    skipWs(s, pos);
                    expect(s, pos, ':');
                    map.put(key, parseValue(s, pos));
                    skipWs(s, pos);
                    if (pos[0] < s.length() && s.charAt(pos[0]) == ',') { pos[0]++; continue; }
                    expect(s, pos, '}');
                    return map;
                }
            }
            if (c == '[') {
                pos[0]++;
                List<Object> list = new ArrayList<>();
                skipWs(s, pos);
                if (pos[0] < s.length() && s.charAt(pos[0]) == ']') { pos[0]++; return list; }
                while (true) {
                    list.add(parseValue(s, pos));
                    skipWs(s, pos);
                    if (pos[0] < s.length() && s.charAt(pos[0]) == ',') { pos[0]++; continue; }
                    expect(s, pos, ']');
                    return list;
                }
            }
            if (c == '"') return parseString(s, pos);
            if (s.startsWith("true", pos[0])) { pos[0] += 4; return Boolean.TRUE; }
            if (s.startsWith("false", pos[0])) { pos[0] += 5; return Boolean.FALSE; }
            if (s.startsWith("null", pos[0])) { pos[0] += 4; return null; }
            int start = pos[0];
            while (pos[0] < s.length() && "-+0123456789.eE".indexOf(s.charAt(pos[0])) >= 0) pos[0]++;
            if (start == pos[0]) throw new IllegalArgumentException("JSON tidak valid di " + pos[0]);
            return Double.parseDouble(s.substring(start, pos[0]));
        }

        private static void expect(String s, int[] pos, char c) {
            skipWs(s, pos);
            if (pos[0] >= s.length() || s.charAt(pos[0]) != c)
                throw new IllegalArgumentException("JSON mengharapkan " + c);
            pos[0]++;
        }

        private static String parseString(String s, int[] pos) {
            skipWs(s, pos);
            expect(s, pos, '"');
            StringBuilder sb = new StringBuilder();
            while (pos[0] < s.length()) {
                char c = s.charAt(pos[0]++);
                if (c == '"') return sb.toString();
                if (c == '\\' && pos[0] < s.length()) {
                    char e = s.charAt(pos[0]++);
                    switch (e) {
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'u':
                            sb.append((char) Integer.parseInt(s.substring(pos[0], pos[0] + 4), 16));
                            pos[0] += 4;
                            break;
                        default: sb.append(e);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("String JSON tidak ditutup");
        }
    }
}
