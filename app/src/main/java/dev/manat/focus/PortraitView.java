package dev.manat.focus;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;
import android.view.View;

/** Keep print pixels at native size or smaller. Draw the gilt surround at screen resolution. */
public final class PortraitView extends View {
    private final Bitmap print;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds = new RectF();
    private final Path mask = new Path();
    private final Path vine = new Path();
    private final Path star = new Path();
    private final float dp;

    public PortraitView(Context context, AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        print = LiveUpdatePlugin.poster(context);
        // One corner in a 100-unit square, mirrored around the frame.
        vine.moveTo(0, 100);
        vine.cubicTo(0, 38, 38, 0, 100, 0);
        vine.moveTo(0, 64);
        vine.cubicTo(1, 31, 27, 30, 27, 5);
        vine.cubicTo(6, 9, 8, 27, 16, 24);
        vine.moveTo(64, 0);
        vine.cubicTo(31, 1, 30, 27, 5, 27);
        vine.cubicTo(9, 6, 27, 8, 24, 16);
        star.moveTo(0, -1);
        star.quadTo(.12f, -.1f, .8f, 0);
        star.quadTo(.12f, .1f, 0, 1);
        star.quadTo(-.12f, .1f, -.8f, 0);
        star.quadTo(-.12f, -.1f, 0, -1);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        if (print == null || w == 0 || h == 0) return;
        float inset = Math.min(24 * dp, Math.min(w, h) * .07f);
        float width = Math.min(print.getWidth(), w - 2 * inset);
        float height = Math.min(print.getHeight(), h - 2 * inset);
        float scale = Math.max(width / print.getWidth(), height / print.getHeight());
        int left = Math.round((w - width) / 2);
        int top = Math.round((h - height) / 2);
        bounds.set(left, top, w - left, h - top);
        mask.reset();
        mask.addRoundRect(bounds, radius(), radius(), Path.Direction.CW);
        float x = left + (bounds.width() - print.getWidth() * scale) * .56f;
        float y = top + (bounds.height() - print.getHeight() * scale) * .26f;
        var matrix = new Matrix();
        matrix.setScale(scale, scale);
        matrix.postTranslate(Math.round(x), Math.round(y));
        var shader = new BitmapShader(print, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setLocalMatrix(matrix);
        paint.setShader(shader);
    }

    private float radius() { return Math.min(bounds.width(), bounds.height()) * .17f; }

    private final Paint gold = new Paint(Paint.ANTI_ALIAS_FLAG);

    @Override protected void onDraw(Canvas canvas) {
        if (bounds.isEmpty()) return;
        canvas.drawPath(mask, paint);
        gold.setColor(getContext().getColor(R.color.poster_gold));
        gold.setStyle(Paint.Style.STROKE);
        gold.setStrokeWidth(dp * .85f);
        canvas.drawPath(mask, gold);
        float gap = Math.min(5 * dp, radius() / 6);
        float r = radius() + gap;
        canvas.drawRoundRect(bounds.left - gap, bounds.top - gap, bounds.right + gap,
                bounds.bottom + gap, r, r, gold);
        for (int i = 0; i < 4; i++) {
            boolean left = (i & 1) == 0, top = i < 2;
            canvas.save();
            canvas.translate(left ? bounds.left - gap : bounds.right + gap,
                    top ? bounds.top - gap : bounds.bottom + gap);
            canvas.scale((left ? 1 : -1) * r / 100, (top ? 1 : -1) * r / 100);
            gold.setStrokeWidth(1.2f);
            gold.setStyle(Paint.Style.STROKE);
            canvas.drawPath(vine, gold);
            gold.setStyle(Paint.Style.FILL);
            canvas.translate(2, 2);
            canvas.scale(9, 9);
            canvas.drawPath(star, gold);
            canvas.restore();
        }
    }
}
