package id.nexcore.stripmap;

import android.graphics.Canvas;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Harness pratinjau ekspor di JVM (stub android.graphics di atas AWT):
 * menggambar contoh data lama persis seperti ExportRenderer di aplikasi,
 * lalu menyimpan PNG ekspor, gambar tiap halaman PDF, PDF contoh
 * (halaman gambar), dan XLSX contoh untuk diperiksa visual/rumusnya.
 * Bukan bagian APK.
 */
public class PreviewExport {
    public static void main(String[] args) throws Exception {
        File outDir = new File(args.length > 0 ? args[0] : "build/contoh-v17");
        outDir.mkdirs();
        Model.Project p = contohProject();
        String label = "Contoh CPCL 300"; // nama daftar kerja: tidak boleh ikut judul ekspor

        int[] pngSize = ExportRenderer.pngSize(p);
        BufferedImage pngImg = new BufferedImage(pngSize[0], pngSize[1],
                BufferedImage.TYPE_INT_ARGB);
        Canvas pngCanvas = new Canvas(pngImg, 1.0);
        ExportRenderer.drawPng(pngCanvas, p, label, true);
        ImageIO.write(pngCanvas.image(), "png", new File(outDir, "contoh-ekspor.png"));
        // PNG Volume saja + Lengkap (v2.3).
        for (int mode : new int[]{ExportPlan.PNG_VOLUME, ExportPlan.PNG_LENGKAP}) {
            int[] size = ExportRenderer.pngSize(p, mode);
            BufferedImage img = new BufferedImage(size[0], size[1],
                    BufferedImage.TYPE_INT_ARGB);
            Canvas c = new Canvas(img, 1.0);
            ExportRenderer.drawPng(c, p, label, true, mode);
            ImageIO.write(c.image(), "png", new File(outDir,
                    mode == ExportPlan.PNG_VOLUME
                            ? "contoh-ekspor-volume.png" : "contoh-ekspor-lengkap.png"));
            System.out.println("PNG mode " + mode + ": " + size[0] + "x" + size[1]);
        }

        int pages = ExportRenderer.pdfPageCount(p);
        List<byte[]> pageJpegs = new ArrayList<>();
        for (int i = 0; i < pages; i++) {
            double scale = 2.0;
            BufferedImage img = new BufferedImage(
                    (int) (ExportPlan.PAGE_W * scale), (int) (ExportPlan.PAGE_H * scale),
                    BufferedImage.TYPE_INT_RGB);
            Canvas c = new Canvas(img, scale);
            ExportRenderer.drawPdfPage(c, p, label, true, i);
            BufferedImage done = c.image();
            ImageIO.write(done, "png", new File(outDir, "contoh-pdf-halaman-" + (i + 1) + ".png"));
            ByteArrayOutputStream jpg = new ByteArrayOutputStream();
            ImageIO.write(done, "jpg", jpg);
            pageJpegs.add(jpg.toByteArray());
        }
        Files.write(new File(outDir, "contoh-ekspor.pdf").toPath(),
                imagePdf(pageJpegs, (int) ExportPlan.PAGE_W, (int) ExportPlan.PAGE_H));

        Files.write(new File(outDir, "contoh-ekspor.xlsx").toPath(),
                XlsxExport.build(p, label, true));
        System.out.println("Contoh ekspor di " + outDir
                + " (PDF " + pages + " halaman, PNG " + pngSize[0] + "x" + pngSize[1] + ")");
    }

    /** PDF sederhana berisi gambar tiap halaman (khusus contoh pratinjau). */
    private static byte[] imagePdf(List<byte[]> jpegs, int pageW, int pageH)
            throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        write(out, "%PDF-1.4\n");
        int pagesId = 2;
        int firstPageId = 3;
        // 1 catalog, 2 pages, lalu per halaman: page, content, image.
        offsets.add(0); // dummy objek 0
        offsets.add(out.size());
        write(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < jpegs.size(); i++)
            kids.append(firstPageId + i * 3).append(" 0 R ");
        offsets.add(out.size());
        write(out, "2 0 obj\n<< /Type /Pages /Kids [" + kids + "] /Count "
                + jpegs.size() + " >>\nendobj\n");
        for (int i = 0; i < jpegs.size(); i++) {
            int pageId = firstPageId + i * 3;
            int contentId = pageId + 1;
            int imageId = pageId + 2;
            offsets.add(out.size());
            write(out, pageId + " 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 "
                    + pageW + " " + pageH + "] /Resources << /XObject << /Im" + i
                    + " " + imageId + " 0 R >> >> /Contents " + contentId
                    + " 0 R >>\nendobj\n");
            String content = "q " + pageW + " 0 0 " + pageH + " 0 0 cm /Im" + i + " Do Q\n";
            offsets.add(out.size());
            write(out, contentId + " 0 obj\n<< /Length " + content.length()
                    + " >>\nstream\n" + content + "endstream\nendobj\n");
            offsets.add(out.size());
            write(out, imageId + " 0 obj\n<< /Type /XObject /Subtype /Image /Width "
                    + pageW * 2 + " /Height " + pageH * 2
                    + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length "
                    + jpegs.get(i).length + " >>\nstream\n");
            out.write(jpegs.get(i));
            write(out, "\nendstream\nendobj\n");
        }
        int xref = out.size();
        int count = offsets.size();
        StringBuilder sb = new StringBuilder();
        sb.append("xref\n0 ").append(count).append("\n0000000000 65535 f \n");
        for (int i = 1; i < count; i++)
            sb.append(String.format("%010d 00000 n \n", offsets.get(i)));
        sb.append("trailer\n<< /Size ").append(count)
                .append(" /Root 1 0 R >>\nstartxref\n").append(xref).append("\n%%EOF\n");
        write(out, sb.toString());
        return out.toByteArray();
    }

    private static void write(ByteArrayOutputStream out, String s) throws Exception {
        out.write(s.getBytes(StandardCharsets.US_ASCII));
    }

    /** Data contoh umum: CPCL 300, dua pengecualian terpisah. */
    static Model.Project contohProject() {
        Model.Project p = new Model.Project();
        p.name = "Rehabilitasi Jaringan Irigasi Tersier";
        p.kabupaten = "Kabupaten Contoh";
        p.kecamatan = "Kecamatan Contoh";
        p.desa = "Desa Contoh";
        p.di = "D.I. Contoh";
        p.poktan = "PokTan Contoh";
        p.cpcl = 300;
        p.staStart = 0;
        p.syncStaEndFromCpcl();
        p.types = Model.defaultTypes();
        addSeg(p, Logic.SIDE_LEFT, 1, 0, 300);
        addSeg(p, Logic.SIDE_RIGHT, 1, 0, 90);
        addSeg(p, Logic.SIDE_RIGHT, 1, 96, 300);
        addSeg(p, Logic.SIDE_LEFT, 2, 60, 300);
        addSeg(p, Logic.SIDE_RIGHT, 2, 60, 90);
        addSeg(p, Logic.SIDE_RIGHT, 2, 96, 300);
        addSeg(p, Logic.SIDE_LEFT, 3, 60, 240);
        addSeg(p, Logic.SIDE_LEFT, 4, 90, 240);
        Model.Exclusion e = new Model.Exclusion();
        e.id = p.newId(); e.side = Logic.SIDE_RIGHT;
        e.start = 90; e.end = 96; e.reason = "Eksisting Lama";
        e.typeIds.add(1L); e.typeIds.add(2L);
        p.exclusions.add(e);
        Model.Exclusion e2 = new Model.Exclusion();
        e2.id = p.newId(); e2.side = Logic.SIDE_RIGHT;
        e2.start = 150; e2.end = 156; e2.reason = "Eksisting Lama";
        e2.typeIds.add(1L);
        p.exclusions.add(e2);
        // Titik ukur volume contoh (v2.3), digabung rata-rata.
        addPoint(p, "STA 0+025", 0.308, 0.313, 0.402, 0.407, 0.394, 0.20, 1.20, 0.60);
        addPoint(p, "STA 0+125", 0.312, 0.310, 0.398, 0.405, 0.400, 0.20, 1.25, 0.62);
        addPoint(p, "STA 0+225", 0.305, 0.315, 0.405, 0.410, 0.390, 0.21, 1.22, 0.61);
        return p;
    }

    private static void addPoint(Model.Project p, String name,
                                 double a1, double a2, double b1, double b2,
                                 double h, double t, Double capB1, Double capB2) {
        Model.MeasurePoint pt = new Model.MeasurePoint();
        pt.id = p.newId();
        pt.name = name;
        pt.date = "2026-01-01";
        pt.a1 = a1; pt.a2 = a2; pt.b1 = b1; pt.b2 = b2;
        pt.h = h; pt.t = t;
        pt.capB1 = capB1; pt.capB2 = capB2;
        p.points.add(pt);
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
}
