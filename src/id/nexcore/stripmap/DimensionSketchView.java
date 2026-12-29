package id.nexcore.stripmap;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/**
 * Sket tipikal penampang pasangan batu sebagai patokan posisi dimensi
 * a1/a2/b1/b2/H/t/B1/B2 di form titik ukur.
 *
 * Garis plesteran dan acian digambar menyambung dari permukaan atas
 * a1/a2 membelok ke dinding dalam setinggi H sampai dasar saluran.
 * Warnanya mengikuti warna jenis Plesteran/Acian pada pekerjaan aktif
 * (default biru #1E88E5 dan hijau #43A047), jadi bila pengguna
 * mengganti warna jenisnya di strip map, sket ini ikut berubah.
 */
public class DimensionSketchView extends View {
    private final int plesterColor;
    private final int acianColor;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    // Nilai tampil di label: a1,a2,b1,b2,H,t,B1,B2 (boleh kosong).
    private final String[] values = new String[8];

    public DimensionSketchView(Context context, int plesterColor, int acianColor) {
        super(context);
        this.plesterColor = plesterColor;
        this.acianColor = acianColor;
        setBackgroundColor(Color.WHITE);
        setContentDescription("Sket patokan dimensi penampang: a1 dan a2 lebar atas, "
                + "B1 bukaan atas, b1 dan b2 lebar bawah, B2 dasar saluran, "
                + "H tinggi dinding, t tinggi pondasi. Garis plesteran dan acian "
                + "menyambung dari atas ke dinding dalam.");
    }

    /** Isi label sket mengikuti input form / rata-rata hasil akhir. */
    public void setValues(String a1, String a2, String b1, String b2,
                          String h, String t, String capB1, String capB2) {
        values[0] = a1; values[1] = a2; values[2] = b1; values[3] = b2;
        values[4] = h; values[5] = t; values[6] = capB1; values[7] = capB2;
        invalidate();
    }

    private float density() { return getResources().getDisplayMetrics().density; }
    private float dp(float v) { return v * density(); }
    private float fontScale() {
        float fs = getResources().getConfiguration().fontScale;
        return Math.max(1f, Math.min(1.3f, fs));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        if (width <= 0) width = Math.round(dp(320));
        int desired = Math.round(Math.max(dp(340),
                Math.min(dp(500), width * 1.08f)));
        setMeasuredDimension(width,
                resolveSize(desired, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        // Bingkai sket.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        canvas.drawRect(0, 0, w, h, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.2f));
        paint.setColor(0xFFB0BEC5);
        canvas.drawRect(dp(1), dp(1), w - dp(1), h - dp(1), paint);

        // Geometri penampang (fraksi lebar/tinggi agar responsif).
        // Memanjang ke atas seperti referensi: dinding sempit + tinggi,
        // bukan persegi.
        float lxOuter = w * 0.20f;
        float lxInnerBottom = w * 0.395f;
        float rxInnerBottom = w * 0.545f;
        float rxOuter = w * 0.74f;
        float lxInnerTop = w * 0.345f;
        float rxInnerTop = w * 0.595f;
        float yTop = h * 0.19f;
        float yFoundation = h * 0.72f;
        float yBottom = h * 0.845f;

        Path leftWall = new Path();
        leftWall.moveTo(lxOuter, yTop);
        leftWall.lineTo(lxInnerTop, yTop);
        leftWall.lineTo(lxInnerBottom, yFoundation);
        leftWall.lineTo(lxInnerBottom, yBottom);
        leftWall.lineTo(lxOuter, yBottom);
        leftWall.close();

        Path rightWall = new Path();
        rightWall.moveTo(rxInnerTop, yTop);
        rightWall.lineTo(rxOuter, yTop);
        rightWall.lineTo(rxOuter, yBottom);
        rightWall.lineTo(rxInnerBottom, yBottom);
        rightWall.lineTo(rxInnerBottom, yFoundation);
        rightWall.close();

        drawWall(canvas, leftWall);
        drawWall(canvas, rightWall);

        // Dasar saluran.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2f));
        paint.setColor(0xFF263238);
        canvas.drawLine(lxInnerBottom, yFoundation, rxInnerBottom, yFoundation, paint);
        paint.setStrokeWidth(dp(1.2f));
        float tri = dp(7);
        for (float x = lxInnerBottom + dp(8); x < rxInnerBottom - dp(8); x += dp(18)) {
            Path p = new Path();
            p.moveTo(x, yFoundation);
            p.lineTo(x + tri, yFoundation);
            p.lineTo(x + tri / 2f, yFoundation + tri);
            p.close();
            canvas.drawPath(p, paint);
        }

        // Garis permukaan plesteran (dekat permukaan) dan acian
        // (lapisan berikutnya), masing-masing SATU garis menyambung:
        // atas a1/a2 -> membelok -> dinding dalam H -> dasar saluran.
        float off1 = dp(5);
        float off2 = dp(11);
        drawSurfaceLine(canvas, plesterColor,
                lxOuter, yTop - off1, lxInnerTop + off1, yTop - off1,
                lxInnerBottom + off1, yFoundation);
        drawSurfaceLine(canvas, acianColor,
                lxOuter, yTop - off2, lxInnerTop + off2, yTop - off2,
                lxInnerBottom + off2, yFoundation);
        drawSurfaceLine(canvas, plesterColor,
                rxOuter, yTop - off1, rxInnerTop - off1, yTop - off1,
                rxInnerBottom - off1, yFoundation);
        drawSurfaceLine(canvas, acianColor,
                rxOuter, yTop - off2, rxInnerTop - off2, yTop - off2,
                rxInnerBottom - off2, yFoundation);

        // Dimensi atas: a1 | B1 | a2.
        float yDimTop = h * 0.125f;
        dimensionH(canvas, lxOuter, lxInnerTop, yDimTop, yTop);
        dimensionH(canvas, lxInnerTop, rxInnerTop, yDimTop, yTop);
        dimensionH(canvas, rxInnerTop, rxOuter, yDimTop, yTop);
        label(canvas, (lxOuter + lxInnerTop) / 2f, h * 0.065f, "a1", values[0]);
        label(canvas, (lxInnerTop + rxInnerTop) / 2f, h * 0.065f, "B1", values[6]);
        label(canvas, (rxInnerTop + rxOuter) / 2f, h * 0.065f, "a2", values[1]);

        // Dimensi bawah: b1 | B2 | b2.
        float yDimBottom = h * 0.885f;
        dimensionH(canvas, lxOuter, lxInnerBottom, yDimBottom, yBottom);
        dimensionH(canvas, lxInnerBottom, rxInnerBottom, yDimBottom, yBottom);
        dimensionH(canvas, rxInnerBottom, rxOuter, yDimBottom, yBottom);
        label(canvas, (lxOuter + lxInnerBottom) / 2f, h * 0.945f, "b1", values[2]);
        label(canvas, (lxInnerBottom + rxInnerBottom) / 2f, h * 0.945f, "B2", values[7]);
        label(canvas, (rxInnerBottom + rxOuter) / 2f, h * 0.945f, "b2", values[3]);

        // Dimensi tegak kanan: H lalu t.
        float xDim = w * 0.885f;
        dimensionV(canvas, xDim, yTop, yFoundation, rxOuter);
        dimensionV(canvas, xDim, yFoundation, yBottom, rxOuter);
        label(canvas, w * 0.79f, (yTop + yFoundation) / 2f, "H", values[4]);
        label(canvas, w * 0.79f, (yFoundation + yBottom) / 2f, "t", values[5]);

    }

    private void drawWall(Canvas canvas, Path wall) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFAFAFA);
        canvas.drawPath(wall, paint);

        // Titik-titik pasangan batu, terpotong mengikuti bentuk dinding.
        canvas.save();
        canvas.clipPath(wall);
        paint.setColor(0xFF263238);
        float step = dp(13);
        float r = dp(1.6f);
        int row = 0;
        for (float y = dp(8); y < getHeight(); y += step, row++) {
            float offset = (row % 2 == 0) ? 0 : step / 2f;
            for (float x = dp(8) + offset; x < getWidth(); x += step)
                canvas.drawCircle(x, y, r, paint);
        }
        canvas.restore();

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2.2f));
        paint.setColor(0xFF263238);
        canvas.drawPath(wall, paint);
    }

    private void drawSurfaceLine(Canvas canvas, int color,
                                 float x1, float y1, float x2, float y2,
                                 float x3, float y3) {
        Path p = new Path();
        p.moveTo(x1, y1);
        p.lineTo(x2, y2);
        p.lineTo(x3, y3);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(4.5f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(color);
        canvas.drawPath(p, paint);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStrokeJoin(Paint.Join.MITER);
    }

    private void dimensionH(Canvas canvas, float x1, float x2, float y, float guideToY) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.2f));
        paint.setColor(0xFF37474F);
        float guideFromY = y < guideToY ? y - dp(7) : y + dp(7);
        canvas.drawLine(x1, guideFromY, x1, guideToY, paint);
        canvas.drawLine(x2, guideFromY, x2, guideToY, paint);
        canvas.drawLine(x1, y, x2, y, paint);
        arrow(canvas, x1, y, 1, 0);
        arrow(canvas, x2, y, -1, 0);
    }

    private void dimensionV(Canvas canvas, float x, float y1, float y2, float guideFromX) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.2f));
        paint.setColor(0xFF37474F);
        canvas.drawLine(guideFromX + dp(5), y1, x + dp(7), y1, paint);
        canvas.drawLine(guideFromX + dp(5), y2, x + dp(7), y2, paint);
        canvas.drawLine(x, y1, x, y2, paint);
        arrow(canvas, x, y1, 0, 1);
        arrow(canvas, x, y2, 0, -1);
    }

    private void arrow(Canvas canvas, float x, float y, int dirX, int dirY) {
        float len = dp(8);
        float half = dp(3.5f);
        Path p = new Path();
        p.moveTo(x, y);
        if (dirX != 0) {
            p.lineTo(x + dirX * len, y - half);
            p.lineTo(x + dirX * len, y + half);
        } else {
            p.lineTo(x - half, y + dirY * len);
            p.lineTo(x + half, y + dirY * len);
        }
        p.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF37474F);
        canvas.drawPath(p, paint);
    }

    private void label(Canvas canvas, float cx, float cy, String key,
                       String value) {
        String shown = value == null ? "" : value.trim();
        boolean hasValue = !shown.isEmpty();
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(dp(13) * fontScale());
        float tw = text.measureText(key);
        if (hasValue) {
            text.setTextSize(dp(12) * fontScale());
            tw = Math.max(tw, text.measureText(shown));
        }
        float halfH = dp(hasValue ? 20 : 11) * fontScale();
        RectF box = new RectF(cx - tw / 2f - dp(6), cy - halfH,
                cx + tw / 2f + dp(6), cy + halfH);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        canvas.drawRoundRect(box, dp(5), dp(5), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.2f));
        paint.setColor(0xFF37474F);
        canvas.drawRoundRect(box, dp(5), dp(5), paint);
        text.setColor(0xFF263238);
        if (!hasValue) {
            text.setTextSize(dp(14) * fontScale());
            Paint.FontMetrics fm = text.getFontMetrics();
            canvas.drawText(key, cx, cy - (fm.ascent + fm.descent) / 2f, text);
        } else {
            text.setTextSize(dp(12) * fontScale());
            canvas.drawText(key, cx, cy - dp(2) * fontScale(), text);
            text.setColor(0xFF1B5E20);
            canvas.drawText(shown, cx, cy + dp(13) * fontScale(), text);
        }
        text.setTypeface(Typeface.DEFAULT);
    }

}
