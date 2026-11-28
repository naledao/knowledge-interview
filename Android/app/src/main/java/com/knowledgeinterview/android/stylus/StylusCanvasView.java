package com.knowledgeinterview.android.stylus;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/**
 * 安卓平板手写笔核心画布视图：
 * - 透明批注层（TRANSPARENT）采用文档坐标系，随底层 WebView 实时同步滚动，圈画批注始终锚定在对应文字上；
 * - 草稿白板层（PAPER/DOT_GRID）独立存储，不随网页滚动，适合跨题持续演算；
 * - 支持仅笔 / 笔+指 / 操控三态输入模式，自动识别笔尾橡皮与笔身侧键；
 * - 历史点采集 + 二阶贝塞尔平滑 + 轻压感笔锋 + 双缓冲离屏 Bitmap 缓存 + 50 步撤销/重做。
 */
public final class StylusCanvasView extends View {

    public static final int COLOR_INK = 0xFF1E293B;
    public static final int COLOR_RED = 0xFFDC2626;
    public static final int COLOR_BLUE = 0xFF2563EB;
    public static final int COLOR_GREEN = 0xFF059669;
    public static final int COLOR_YELLOW = 0xFFFACC15;

    public static final int[] PALETTE_COLORS = new int[] {
            COLOR_INK, COLOR_RED, COLOR_BLUE, COLOR_GREEN, COLOR_YELLOW
    };

    private static final int PAPER_BG_COLOR = 0xFFFDFCF8;
    private static final int DOT_GRID_COLOR = 0xFFCBD5E1;
    private static final float[] PEN_WIDTHS_DP = new float[] { 2.0f, 3.5f, 6.0f };
    private static final float[] HIGHLIGHTER_WIDTHS_DP = new float[] { 12.0f, 18.0f, 26.0f };
    private static final int MAX_UNDO_STEPS = 50;
    private static final long SCROLL_CACHE_SYNC_DELAY_MS = 120L;

    public interface OnCanvasStateChangedListener {
        void onCanvasStateChanged(boolean canUndo, boolean canRedo, int strokeCount);
    }

    private static final class IndexedStroke {
        final int index;
        final Stroke stroke;

        IndexedStroke(int index, Stroke stroke) {
            this.index = index;
            this.stroke = stroke;
        }
    }

    private static final class CanvasAction {
        enum Type { ADD_STROKE, ERASE_STROKES, CLEAR_ALL }

        final Type type;
        final Stroke addedStroke;
        final List<IndexedStroke> erasedStrokes;
        final List<Stroke> clearedSnapshot;

        private CanvasAction(Type type, Stroke addedStroke, List<IndexedStroke> erasedStrokes, List<Stroke> clearedSnapshot) {
            this.type = type;
            this.addedStroke = addedStroke;
            this.erasedStrokes = erasedStrokes;
            this.clearedSnapshot = clearedSnapshot;
        }

        static CanvasAction add(Stroke stroke) {
            return new CanvasAction(Type.ADD_STROKE, stroke, null, null);
        }

        static CanvasAction erase(List<IndexedStroke> erased) {
            return new CanvasAction(Type.ERASE_STROKES, null, erased, null);
        }

        static CanvasAction clear(List<Stroke> snapshot) {
            return new CanvasAction(Type.CLEAR_ALL, null, null, snapshot);
        }
    }

    private static final class CanvasLayer {
        final List<Stroke> strokes = new ArrayList<>();
        final Deque<CanvasAction> undoStack = new ArrayDeque<>();
        final Deque<CanvasAction> redoStack = new ArrayDeque<>();
    }

    private final float density;
    private final float eraserTolerancePx;
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint eraserRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint eraserFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dirtyRect = new RectF();
    private final RectF unionDirtyRect = new RectF();

    private final CanvasLayer annotationLayer = new CanvasLayer();
    private final CanvasLayer whiteboardLayer = new CanvasLayer();

    private Bitmap cacheBitmap;
    private Canvas cacheCanvas;
    private boolean cacheSynced;
    private int webScrollX;
    private int webScrollY;
    private final Runnable syncCacheRunnable = () -> {
        rebuildCache();
        invalidate();
    };

    private boolean stylusModeEnabled;
    private Stroke.InputMode inputMode = Stroke.InputMode.STYLUS_ONLY;
    private Stroke.Tool currentTool = Stroke.Tool.PEN;
    private int penColor = COLOR_INK;
    private int highlighterColor = COLOR_YELLOW;
    private int thicknessLevel = 1;
    private Stroke.CanvasBackground backgroundMode = Stroke.CanvasBackground.TRANSPARENT;

    private Stroke activeStroke;
    private boolean activeEraserGesture;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private final List<IndexedStroke> currentErasedBatch = new ArrayList<>();
    private float eraserCursorX;
    private float eraserCursorY;
    private boolean showEraserCursor;

    private OnCanvasStateChangedListener stateListener;

    public StylusCanvasView(Context context) {
        super(context);
        this.density = context.getResources().getDisplayMetrics().density;
        this.eraserTolerancePx = 12f * density;
        setWillNotDraw(false);
        setVisibility(GONE);

        dotPaint.setColor(DOT_GRID_COLOR);
        dotPaint.setStyle(Paint.Style.FILL);

        eraserRingPaint.setColor(0xFF64748B);
        eraserRingPaint.setStyle(Paint.Style.STROKE);
        eraserRingPaint.setStrokeWidth(1.5f * density);

        eraserFillPaint.setColor(0x2264748B);
        eraserFillPaint.setStyle(Paint.Style.FILL);
    }

    public void setOnCanvasStateChangedListener(OnCanvasStateChangedListener listener) {
        this.stateListener = listener;
        notifyStateChanged();
    }

    /** 同步底层 WebView 的实时滚动偏移，透明批注层随之 1:1 滚动。 */
    public void setWebScroll(int scrollX, int scrollY) {
        if (this.webScrollX == scrollX && this.webScrollY == scrollY) return;
        this.webScrollX = scrollX;
        this.webScrollY = scrollY;
        if (backgroundMode == Stroke.CanvasBackground.TRANSPARENT) {
            cacheSynced = false;
            removeCallbacks(syncCacheRunnable);
            if (stylusModeEnabled && !annotationLayer.strokes.isEmpty()) {
                invalidate();
                postDelayed(syncCacheRunnable, SCROLL_CACHE_SYNC_DELAY_MS);
            }
        }
    }

    public void setStylusModeEnabled(boolean enabled) {
        if (this.stylusModeEnabled == enabled) return;
        this.stylusModeEnabled = enabled;
        cancelActiveGesture();
        setVisibility(enabled ? VISIBLE : GONE);
        if (enabled) {
            rebuildCache();
        }
        invalidate();
    }

    public boolean isStylusModeEnabled() {
        return stylusModeEnabled;
    }

    public void setInputMode(Stroke.InputMode mode) {
        Stroke.InputMode next = mode == null ? Stroke.InputMode.STYLUS_ONLY : mode;
        if (this.inputMode == next) return;
        this.inputMode = next;
        if (next == Stroke.InputMode.PASS_THROUGH) {
            cancelActiveGesture();
            invalidate();
        }
    }

    public Stroke.InputMode getInputMode() {
        return inputMode;
    }

    public void setCurrentTool(Stroke.Tool tool) {
        this.currentTool = tool == null ? Stroke.Tool.PEN : tool;
    }

    public Stroke.Tool getCurrentTool() {
        return currentTool;
    }

    public void setActiveColor(int color) {
        if (currentTool == Stroke.Tool.HIGHLIGHTER) {
            highlighterColor = color;
        } else {
            penColor = color;
        }
    }

    public int getActiveColor() {
        return currentTool == Stroke.Tool.HIGHLIGHTER ? highlighterColor : penColor;
    }

    public void setPenColor(int color) {
        this.penColor = color;
    }

    public int getPenColor() {
        return penColor;
    }

    public void setHighlighterColor(int color) {
        this.highlighterColor = color;
    }

    public int getHighlighterColor() {
        return highlighterColor;
    }

    public void setThicknessLevel(int level) {
        this.thicknessLevel = Math.max(0, Math.min(2, level));
    }

    public int getThicknessLevel() {
        return thicknessLevel;
    }

    public void setBackgroundMode(Stroke.CanvasBackground mode) {
        Stroke.CanvasBackground next = mode == null ? Stroke.CanvasBackground.TRANSPARENT : mode;
        if (this.backgroundMode == next) return;
        boolean layerSwitched = (this.backgroundMode == Stroke.CanvasBackground.TRANSPARENT)
                != (next == Stroke.CanvasBackground.TRANSPARENT);
        this.backgroundMode = next;
        if (layerSwitched) {
            cancelActiveGesture();
            rebuildCache();
            notifyStateChanged();
        }
        invalidate();
    }

    public Stroke.CanvasBackground getBackgroundMode() {
        return backgroundMode;
    }

    public boolean canUndo() {
        return !activeLayer().undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !activeLayer().redoStack.isEmpty();
    }

    public int getStrokeCount() {
        return activeLayer().strokes.size();
    }

    public void undo() {
        CanvasLayer layer = activeLayer();
        if (layer.undoStack.isEmpty()) return;
        cancelActiveGesture();
        CanvasAction action = layer.undoStack.pop();
        switch (action.type) {
            case ADD_STROKE:
                layer.strokes.remove(action.addedStroke);
                break;
            case ERASE_STROKES:
                List<IndexedStroke> sortedAsc = new ArrayList<>(action.erasedStrokes);
                Collections.sort(sortedAsc, Comparator.comparingInt(item -> item.index));
                for (IndexedStroke item : sortedAsc) {
                    int targetIdx = Math.max(0, Math.min(item.index, layer.strokes.size()));
                    layer.strokes.add(targetIdx, item.stroke);
                }
                break;
            case CLEAR_ALL:
                layer.strokes.clear();
                layer.strokes.addAll(action.clearedSnapshot);
                break;
        }
        layer.redoStack.push(action);
        rebuildCache();
        invalidate();
        notifyStateChanged();
    }

    public void redo() {
        CanvasLayer layer = activeLayer();
        if (layer.redoStack.isEmpty()) return;
        cancelActiveGesture();
        CanvasAction action = layer.redoStack.pop();
        switch (action.type) {
            case ADD_STROKE:
                layer.strokes.add(action.addedStroke);
                break;
            case ERASE_STROKES:
                for (IndexedStroke item : action.erasedStrokes) {
                    layer.strokes.remove(item.stroke);
                }
                break;
            case CLEAR_ALL:
                layer.strokes.clear();
                break;
        }
        layer.undoStack.push(action);
        rebuildCache();
        invalidate();
        notifyStateChanged();
    }

    /** 一键清空当前图层（透明批注层或白板层），清空操作本身入撤销栈支持一键恢复。 */
    public void clearAll() {
        CanvasLayer layer = activeLayer();
        if (layer.strokes.isEmpty()) return;
        cancelActiveGesture();
        List<Stroke> snapshot = new ArrayList<>(layer.strokes);
        layer.strokes.clear();
        pushUndoAction(layer, CanvasAction.clear(snapshot));
        clearCacheBitmap();
        cacheSynced = true;
        invalidate();
        notifyStateChanged();
    }

    /** 导出当前可视画面（透明模式下合成底层 WebView 题面与对应滚动位置的批注，白板模式下仅导出草稿）。 */
    public Bitmap exportToBitmap(View underlyingView) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return null;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        if (backgroundMode == Stroke.CanvasBackground.TRANSPARENT) {
            c.drawColor(Color.WHITE);
            if (underlyingView != null && underlyingView.getWidth() > 0 && underlyingView.getHeight() > 0) {
                underlyingView.draw(c);
            }
        } else {
            drawCanvasBackground(c, w, h);
        }
        drawVisibleStrokes(c, w, h);
        return out;
    }

    public void release() {
        removeCallbacks(syncCacheRunnable);
        if (cacheBitmap != null && !cacheBitmap.isRecycled()) {
            cacheBitmap.recycle();
        }
        cacheBitmap = null;
        cacheCanvas = null;
        cacheSynced = false;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        if (cacheBitmap != null && !cacheBitmap.isRecycled()) {
            cacheBitmap.recycle();
        }
        cacheBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        cacheCanvas = new Canvas(cacheBitmap);
        rebuildCache();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!stylusModeEnabled) return;
        int w = getWidth();
        int h = getHeight();
        drawCanvasBackground(canvas, w, h);
        if (cacheSynced && cacheBitmap != null && !cacheBitmap.isRecycled()) {
            canvas.drawBitmap(cacheBitmap, 0f, 0f, null);
        } else {
            drawVisibleStrokes(canvas, w, h);
        }
        if (activeStroke != null) {
            int ox = currentOffsetX();
            int oy = currentOffsetY();
            canvas.save();
            canvas.translate(-ox, -oy);
            activeStroke.draw(canvas, strokePaint);
            canvas.restore();
        }
        if (showEraserCursor) {
            float r = eraserTolerancePx;
            canvas.drawCircle(eraserCursorX, eraserCursorY, r, eraserFillPaint);
            canvas.drawCircle(eraserCursorX, eraserCursorY, r, eraserRingPaint);
        }
    }

    private void drawVisibleStrokes(Canvas canvas, int viewW, int viewH) {
        CanvasLayer layer = activeLayer();
        if (layer.strokes.isEmpty()) return;
        int ox = currentOffsetX();
        int oy = currentOffsetY();
        float left = ox;
        float top = oy;
        float right = ox + viewW;
        float bottom = oy + viewH;
        canvas.save();
        canvas.translate(-ox, -oy);
        for (Stroke stroke : layer.strokes) {
            if (stroke.intersectsViewport(left, top, right, bottom)) {
                stroke.draw(canvas, strokePaint);
            }
        }
        canvas.restore();
    }

    private void drawCanvasBackground(Canvas canvas, int w, int h) {
        if (backgroundMode == Stroke.CanvasBackground.TRANSPARENT) return;
        canvas.drawColor(PAPER_BG_COLOR);
        if (backgroundMode == Stroke.CanvasBackground.DOT_GRID) {
            float spacing = 20f * density;
            float dotRadius = 1.25f * density;
            float startX = spacing * 0.5f;
            float startY = spacing * 0.5f;
            for (float y = startY; y < h; y += spacing) {
                for (float x = startX; x < w; x += spacing) {
                    canvas.drawCircle(x, y, dotRadius, dotPaint);
                }
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!stylusModeEnabled || inputMode == Stroke.InputMode.PASS_THROUGH) return false;
        int action = event.getActionMasked();

        if (action == MotionEvent.ACTION_DOWN) {
            int toolType = event.getToolType(0);
            boolean isStylus = toolType == MotionEvent.TOOL_TYPE_STYLUS;
            boolean isHardwareEraser = toolType == MotionEvent.TOOL_TYPE_ERASER;

            if (!isStylus && !isHardwareEraser) {
                if (inputMode == Stroke.InputMode.STYLUS_ONLY) {
                    return false;
                }
            }

            // 开始书写/擦除前确保离屏缓存已对齐当前滚动位置
            if (!cacheSynced) {
                removeCallbacks(syncCacheRunnable);
                rebuildCache();
            }

            activePointerId = event.getPointerId(0);
            boolean sideButtonEraser = isStylus && (event.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0;
            Stroke.Tool effectiveTool = (isHardwareEraser || sideButtonEraser) ? Stroke.Tool.ERASER : currentTool;

            float sx = event.getX(0);
            float sy = event.getY(0);
            float dx = sx + currentOffsetX();
            float dy = sy + currentOffsetY();
            float p = event.getPressure(0);

            if (effectiveTool == Stroke.Tool.ERASER) {
                activeEraserGesture = true;
                activeStroke = null;
                currentErasedBatch.clear();
                eraserCursorX = sx;
                eraserCursorY = sy;
                showEraserCursor = true;
                if (eraseAt(dx, dy)) {
                    rebuildCache();
                }
                invalidate();
            } else {
                activeEraserGesture = false;
                showEraserCursor = false;
                float widthPx = resolveStrokeWidthPx(effectiveTool);
                int color = effectiveTool == Stroke.Tool.HIGHLIGHTER ? highlighterColor : penColor;
                activeStroke = new Stroke(effectiveTool, color, widthPx);
                activeStroke.addPoint(dx, dy, p, dirtyRect);
                invalidateDocumentRect(dirtyRect);
            }
            return true;
        }

        if (activePointerId == MotionEvent.INVALID_POINTER_ID) {
            return false;
        }

        int pointerIndex = event.findPointerIndex(activePointerId);
        if (pointerIndex < 0) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                finishActiveGesture();
            }
            return true;
        }

        int ox = currentOffsetX();
        int oy = currentOffsetY();

        switch (action) {
            case MotionEvent.ACTION_MOVE: {
                int historySize = event.getHistorySize();
                if (activeEraserGesture) {
                    boolean erasedAny = false;
                    for (int h = 0; h < historySize; h++) {
                        float hx = event.getHistoricalX(pointerIndex, h) + ox;
                        float hy = event.getHistoricalY(pointerIndex, h) + oy;
                        if (eraseAt(hx, hy)) erasedAny = true;
                    }
                    float sx = event.getX(pointerIndex);
                    float sy = event.getY(pointerIndex);
                    eraserCursorX = sx;
                    eraserCursorY = sy;
                    if (eraseAt(sx + ox, sy + oy)) erasedAny = true;
                    if (erasedAny) {
                        rebuildCache();
                    }
                    invalidate();
                } else if (activeStroke != null) {
                    unionDirtyRect.setEmpty();
                    for (int h = 0; h < historySize; h++) {
                        float hx = event.getHistoricalX(pointerIndex, h) + ox;
                        float hy = event.getHistoricalY(pointerIndex, h) + oy;
                        float hp = event.getHistoricalPressure(pointerIndex, h);
                        activeStroke.addPoint(hx, hy, hp, dirtyRect);
                        unionDirtyRect.union(dirtyRect);
                    }
                    activeStroke.addPoint(event.getX(pointerIndex) + ox, event.getY(pointerIndex) + oy, event.getPressure(pointerIndex), dirtyRect);
                    unionDirtyRect.union(dirtyRect);
                    invalidateDocumentRect(unionDirtyRect);
                }
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                int upPointerId = event.getPointerId(event.getActionIndex());
                if (upPointerId == activePointerId) {
                    finishActiveGesture();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (action == MotionEvent.ACTION_UP && activeStroke != null) {
                    activeStroke.addPoint(event.getX(pointerIndex) + ox, event.getY(pointerIndex) + oy, event.getPressure(pointerIndex), null);
                }
                finishActiveGesture();
                return true;
            }
            default:
                return true;
        }
    }

    private CanvasLayer activeLayer() {
        return backgroundMode == Stroke.CanvasBackground.TRANSPARENT ? annotationLayer : whiteboardLayer;
    }

    private int currentOffsetX() {
        return backgroundMode == Stroke.CanvasBackground.TRANSPARENT ? webScrollX : 0;
    }

    private int currentOffsetY() {
        return backgroundMode == Stroke.CanvasBackground.TRANSPARENT ? webScrollY : 0;
    }

    private float resolveStrokeWidthPx(Stroke.Tool tool) {
        int idx = Math.max(0, Math.min(2, thicknessLevel));
        float dpWidth = (tool == Stroke.Tool.HIGHLIGHTER) ? HIGHLIGHTER_WIDTHS_DP[idx] : PEN_WIDTHS_DP[idx];
        return dpWidth * density;
    }

    private boolean eraseAt(float docX, float docY) {
        CanvasLayer layer = activeLayer();
        boolean removed = false;
        for (int i = layer.strokes.size() - 1; i >= 0; i--) {
            Stroke candidate = layer.strokes.get(i);
            if (candidate.hitsPoint(docX, docY, eraserTolerancePx)) {
                layer.strokes.remove(i);
                currentErasedBatch.add(new IndexedStroke(i, candidate));
                removed = true;
            }
        }
        return removed;
    }

    private void finishActiveGesture() {
        CanvasLayer layer = activeLayer();
        if (activeEraserGesture) {
            showEraserCursor = false;
            activeEraserGesture = false;
            if (!currentErasedBatch.isEmpty()) {
                pushUndoAction(layer, CanvasAction.erase(new ArrayList<>(currentErasedBatch)));
                currentErasedBatch.clear();
                notifyStateChanged();
            }
            invalidate();
        } else if (activeStroke != null) {
            activeStroke.finish();
            if (!activeStroke.isEmpty()) {
                layer.strokes.add(activeStroke);
                if (cacheCanvas != null && cacheSynced) {
                    int ox = currentOffsetX();
                    int oy = currentOffsetY();
                    cacheCanvas.save();
                    cacheCanvas.translate(-ox, -oy);
                    activeStroke.draw(cacheCanvas, strokePaint);
                    cacheCanvas.restore();
                }
                pushUndoAction(layer, CanvasAction.add(activeStroke));
                notifyStateChanged();
            }
            activeStroke = null;
            invalidate();
        }
        activePointerId = MotionEvent.INVALID_POINTER_ID;
    }

    private void cancelActiveGesture() {
        activeStroke = null;
        activeEraserGesture = false;
        showEraserCursor = false;
        currentErasedBatch.clear();
        activePointerId = MotionEvent.INVALID_POINTER_ID;
    }

    private void pushUndoAction(CanvasLayer layer, CanvasAction action) {
        layer.undoStack.push(action);
        while (layer.undoStack.size() > MAX_UNDO_STEPS) {
            layer.undoStack.removeLast();
        }
        layer.redoStack.clear();
    }

    private void clearCacheBitmap() {
        if (cacheCanvas != null) {
            cacheCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
        }
    }

    private void rebuildCache() {
        if (cacheCanvas == null) {
            cacheSynced = false;
            return;
        }
        clearCacheBitmap();
        drawVisibleStrokes(cacheCanvas, getWidth(), getHeight());
        cacheSynced = true;
    }

    private void invalidateDocumentRect(RectF docRect) {
        if (docRect == null || docRect.isEmpty()) {
            invalidate();
            return;
        }
        int ox = currentOffsetX();
        int oy = currentOffsetY();
        invalidate((int) Math.floor(docRect.left - ox), (int) Math.floor(docRect.top - oy),
                (int) Math.ceil(docRect.right - ox), (int) Math.ceil(docRect.bottom - oy));
    }

    private void notifyStateChanged() {
        if (stateListener != null) {
            stateListener.onCanvasStateChanged(canUndo(), canRedo(), getStrokeCount());
        }
    }
}