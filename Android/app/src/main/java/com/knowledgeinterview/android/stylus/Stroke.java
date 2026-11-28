package com.knowledgeinterview.android.stylus;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import java.util.ArrayList;
import java.util.List;

/**
 * 矢量笔画数据模型：记录笔刷类型、颜色、基础线宽、历史采样点（含平滑压感倍率）、
 * 二阶贝塞尔路径及包围盒，用于流畅渲染、荧光笔单次成膜与按笔画橡皮擦命中检测。
 */
public final class Stroke {

    public enum Tool {
        PEN,
        HIGHLIGHTER,
        ERASER
    }

    public enum CanvasBackground {
        TRANSPARENT,
        PAPER,
        DOT_GRID
    }

    public enum InputMode {
        STYLUS_ONLY,
        STYLUS_AND_TOUCH,
        PASS_THROUGH
    }

    public static final class SamplePoint {
        public final float x;
        public final float y;
        public final float pressure;
        public final float widthMultiplier;

        public SamplePoint(float x, float y, float pressure, float widthMultiplier) {
            this.x = x;
            this.y = y;
            this.pressure = pressure;
            this.widthMultiplier = widthMultiplier;
        }
    }

    private static final int HIGHLIGHTER_ALPHA = 82; // 约 32% 透明度
    private static final float MIN_WIDTH_MULT = 0.75f;
    private static final float MAX_WIDTH_MULT = 1.35f;
    private static final float PRESSURE_VARIATION_THRESHOLD = 0.04f;

    private final Tool tool;
    private final int color;
    private final float baseWidthPx;
    private final List<SamplePoint> points = new ArrayList<>();
    private final RectF bounds = new RectF();
    private final Path path = new Path();
    private final Path segmentPath = new Path();

    private float minPressure = Float.MAX_VALUE;
    private float maxPressure = -Float.MAX_VALUE;
    private boolean hasVariablePressure;
    private float smoothedMultiplier = 1.0f;

    public Stroke(Tool tool, int color, float baseWidthPx) {
        this.tool = tool == Tool.HIGHLIGHTER ? Tool.HIGHLIGHTER : Tool.PEN;
        this.color = color;
        this.baseWidthPx = Math.max(1f, baseWidthPx);
    }

    public Tool getTool() {
        return tool;
    }

    public int getColor() {
        return color;
    }

    public float getBaseWidthPx() {
        return baseWidthPx;
    }

    public boolean isEmpty() {
        return points.isEmpty();
    }

    /** 判断笔画包围盒（含线宽余量）是否与当前可视视口相交，用于滚动时快速剔除不可见笔画。 */
    public boolean intersectsViewport(float left, float top, float right, float bottom) {
        if (points.isEmpty()) return false;
        float pad = baseWidthPx * MAX_WIDTH_MULT + 4f;
        return bounds.right + pad >= left && bounds.left - pad <= right
                && bounds.bottom + pad >= top && bounds.top - pad <= bottom;
    }

    /**
     * 追加一个采样点并增量更新贝塞尔曲线与包围盒。
     * 若提供 dirtyOut，则会写入本次增量对应的局部重绘区域。
     */
    public void addPoint(float x, float y, float rawPressure, RectF dirtyOut) {
        float p = (Float.isNaN(rawPressure) || Float.isInfinite(rawPressure)) ? 0f : Math.max(0f, Math.min(1f, rawPressure));
        if (p < minPressure) minPressure = p;
        if (p > maxPressure) maxPressure = p;
        if (points.size() >= 1 && (maxPressure - minPressure) > PRESSURE_VARIATION_THRESHOLD) {
            hasVariablePressure = true;
        }
        float targetMult = MIN_WIDTH_MULT + (MAX_WIDTH_MULT - MIN_WIDTH_MULT) * p;
        if (points.isEmpty()) {
            smoothedMultiplier = targetMult;
        } else {
            smoothedMultiplier = smoothedMultiplier * 0.65f + targetMult * 0.35f;
        }

        SamplePoint next = new SamplePoint(x, y, p, smoothedMultiplier);
        float pad = baseWidthPx * MAX_WIDTH_MULT + 4f;
        if (points.isEmpty()) {
            bounds.set(x, y, x, y);
            path.moveTo(x, y);
            if (dirtyOut != null) {
                dirtyOut.set(x - pad, y - pad, x + pad, y + pad);
            }
        } else {
            SamplePoint last = points.get(points.size() - 1);
            float dx = x - last.x;
            float dy = y - last.y;
            // 过滤完全重合的重复点，避免零长度路径开销
            if (dx * dx + dy * dy < 0.25f) {
                return;
            }
            bounds.union(x, y);
            float midX = (last.x + x) * 0.5f;
            float midY = (last.y + y) * 0.5f;
            path.quadTo(last.x, last.y, midX, midY);
            if (dirtyOut != null) {
                float minX = Math.min(last.x, x);
                float maxX = Math.max(last.x, x);
                float minY = Math.min(last.y, y);
                float maxY = Math.max(last.y, y);
                if (points.size() >= 2) {
                    SamplePoint prev = points.get(points.size() - 2);
                    minX = Math.min(minX, prev.x);
                    maxX = Math.max(maxX, prev.x);
                    minY = Math.min(minY, prev.y);
                    maxY = Math.max(maxY, prev.y);
                }
                dirtyOut.set(minX - pad, minY - pad, maxX + pad, maxY + pad);
            }
        }
        points.add(next);
    }

    /** 抬笔时补齐最后一段端点，确保落点精准到达手指/笔尖最终位置。 */
    public void finish() {
        int size = points.size();
        if (size >= 2) {
            SamplePoint last = points.get(size - 1);
            path.lineTo(last.x, last.y);
        }
    }

    /** 将当前笔画渲染到指定 Canvas。 */
    public void draw(Canvas canvas, Paint paint) {
        int size = points.size();
        if (size == 0) return;
        paint.setAntiAlias(true);
        paint.setDither(true);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(color);

        if (tool == Tool.HIGHLIGHTER) {
            paint.setAlpha(HIGHLIGHTER_ALPHA);
            if (size == 1) {
                SamplePoint p0 = points.get(0);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(p0.x, p0.y, baseWidthPx * 0.5f, paint);
            } else {
                // 荧光笔以完整 Path 单次绘制，避免半透明分段叠加变脏
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(baseWidthPx);
                canvas.drawPath(path, paint);
            }
            return;
        }

        paint.setAlpha(255);
        if (size == 1) {
            SamplePoint p0 = points.get(0);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(p0.x, p0.y, baseWidthPx * 0.5f, paint);
            return;
        }

        paint.setStyle(Paint.Style.STROKE);
        if (!hasVariablePressure || size <= 2) {
            paint.setStrokeWidth(baseWidthPx);
            canvas.drawPath(path, paint);
            return;
        }

        // 压感设备：按平滑二阶贝塞尔分段绘制自然笔锋
        for (int i = 1; i < size; i++) {
            SamplePoint prev = points.get(i - 1);
            SamplePoint curr = points.get(i);
            float startX = (i == 1) ? prev.x : (points.get(i - 2).x + prev.x) * 0.5f;
            float startY = (i == 1) ? prev.y : (points.get(i - 2).y + prev.y) * 0.5f;
            float endX = (i == size - 1) ? curr.x : (prev.x + curr.x) * 0.5f;
            float endY = (i == size - 1) ? curr.y : (prev.y + curr.y) * 0.5f;
            segmentPath.rewind();
            segmentPath.moveTo(startX, startY);
            segmentPath.quadTo(prev.x, prev.y, endX, endY);
            float mult = (prev.widthMultiplier + curr.widthMultiplier) * 0.5f;
            paint.setStrokeWidth(baseWidthPx * mult);
            canvas.drawPath(segmentPath, paint);
        }
    }

    /**
     * 按笔画橡皮擦命中检测：先以包围盒（含外扩容差）粗筛，再计算点到各相邻采样点线段的最小距离。
     */
    public boolean hitsPoint(float x, float y, float tolerancePx) {
        int size = points.size();
        if (size == 0) return false;
        float radius = tolerancePx + baseWidthPx * 0.5f;
        if (x < bounds.left - radius || x > bounds.right + radius
                || y < bounds.top - radius || y > bounds.bottom + radius) {
            return false;
        }
        float radiusSq = radius * radius;
        if (size == 1) {
            SamplePoint p0 = points.get(0);
            float dx = x - p0.x;
            float dy = y - p0.y;
            return dx * dx + dy * dy <= radiusSq;
        }
        for (int i = 1; i < size; i++) {
            SamplePoint a = points.get(i - 1);
            SamplePoint b = points.get(i);
            if (distanceSquaredToSegment(x, y, a.x, a.y, b.x, b.y) <= radiusSq) {
                return true;
            }
        }
        return false;
    }

    private static float distanceSquaredToSegment(float px, float py, float ax, float ay, float bx, float by) {
        float abx = bx - ax;
        float aby = by - ay;
        float apx = px - ax;
        float apy = py - ay;
        float abLenSq = abx * abx + aby * aby;
        if (abLenSq <= 1e-4f) {
            return apx * apx + apy * apy;
        }
        float t = Math.max(0f, Math.min(1f, (apx * abx + apy * aby) / abLenSq));
        float cx = ax + t * abx;
        float cy = ay + t * aby;
        float dx = px - cx;
        float dy = py - cy;
        return dx * dx + dy * dy;
    }
}