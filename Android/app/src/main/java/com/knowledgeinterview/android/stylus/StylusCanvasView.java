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
 * - 支持仅手写笔模式（手指与手掌事件直接返回 false 透传底层 WebView）与笔+指模式；
 * - 自动识别笔尾橡皮（TOOL_TYPE_ERASER）与笔身侧键（BUTTON_STYLUS_PRIMARY）；
 * - 历史点采集 + 二阶贝塞尔平滑 + 轻压感笔锋 + 双缓冲离屏 Bitmap 缓存；
 * - 按笔画擦除、>=50 步撤销/重做（含清空可撤销）以及透明/护眼米白/点阵底板。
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

    private final float density;
    private final float eraserTolerancePx;
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint eraserRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint eraserFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dirtyRect = new RectF();
    private final RectF unionDirtyRect = new RectF();

    private final List<Stroke> strokes = new ArrayList<>();
    private final Deque<CanvasAction> undoStack = new ArrayDeque<>();
    private final Deque<CanvasAction> redoStack = new ArrayDeque<>();

    private Bitmap cacheBitmap;
    private Canvas cacheCanvas;

    private boolean stylusModeEnabled;
    private boolean stylusOnly = true;
    private boolean browsePassthrough;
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

    public void setStylusModeEnabled(boolean enabled) {
        if (this.stylusModeEnabled == enabled) return;
        this.stylusModeEnabled = enabled;
        cancelActiveGesture();
        setVisibility(enabled ? VISIBLE : GONE);
        invalidate();
    }

    public boolean isStylusModeEnabled() {
        return stylusModeEnabled;
    }

    public void setStylusOnly(boolean stylusOnly) {
        this.stylusOnly = stylusOnly;
        if (stylusOnly) { this.browsePassthrough = false; }
    }

    public boolean isStylusOnly() {
        return stylusOnly;
    }

    public void setBrowsePassthrough(boolean browsePassthrough) {
        this.browsePassthrough = browsePassthrough;
    }

    public boolean isBrowsePassthrough() {
        return browsePassthrough;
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
        this.backgroundMode = next;
        invalidate();
    }

    public Stroke.CanvasBackground getBackgroundMode() {
        return backgroundMode;
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public int getStrokeCount() {
        return strokes.size();
    }

    public void undo() {
        if (undoStack.isEmpty()) return;
        cancelActiveGesture();
        CanvasAction action = undoStack.pop();
        switch (action.type) {
            case ADD_STROKE:
                strokes.remove(action.addedStroke);
                break;
            case ERASE_STROKES:
                List<IndexedStroke> sortedAsc = new ArrayList<>(action.erasedStrokes);
                Collections.sort(sortedAsc, Comparator.comparingInt(item -> item.index));
                for (IndexedStroke item : sortedAsc) {
                    int targetIdx = Math.max(0, Math.min(item.index, strokes.size()));
                    strokes.add(targetIdx, item.stroke);
                }
                break;
            case CLEAR_ALL:
                strokes.clear();
                strokes.addAll(action.clearedSnapshot);
                break;
        }
        redoStack.push(action);
        rebuildCache();
        invalidate();
        notifyStateChanged();
    }

    public void redo() {
        if (redoStack.isEmpty()) return;
        cancelActiveGesture();
        CanvasAction action = redoStack.pop();
        switch (action.type) {
            case ADD_STROKE:
                strokes.add(action.addedStroke);
                break;
            case ERASE_STROKES:
                for (IndexedStroke item : action.erasedStrokes) {
                    strokes.remove(item.stroke);
                }
                break;
            case CLEAR_ALL:
                strokes.clear();
                break;
        }
        undoStack.push(action);
        rebuildCache();
        invalidate();
        notifyStateChanged();
    }

    /** 一键清空当前画布，清空操作本身入撤销栈支持一键恢复。 */
    public void clearAll() {
        if (strokes.isEmpty()) return;
        cancelActiveGesture();
        List<Stroke> snapshot = new ArrayList<>(strokes);
        strokes.clear();
        pushUndoAction(CanvasAction.clear(snapshot));
        clearCacheBitmap();
        invalidate();
        notifyStateChanged();
    }

    /** 导出当前画布（透明模式下自动合成底层 WebView 题面，白板模式下仅导出草稿）。 */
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
        if (cacheBitmap != null && !cacheBitmap.isRecycled()) {
            c.drawBitmap(cacheBitmap, 0f, 0f, null);
        } else {
            for (Stroke s : strokes) {
                s.draw(c, strokePaint);
            }
        }
        return out;
    }

    public void release() {
        if (cacheBitmap != null && !cacheBitmap.isRecycled()) {
            cacheBitmap.recycle();
        }
        cacheBitmap = null;
        cacheCanvas = null;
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
        drawCanvasBackground(canvas, getWidth(), getHeight());
        if (cacheBitmap != null && !cacheBitmap.isRecycled()) {
            canvas.drawBitmap(cacheBitmap, 0f, 0f, null);
        }
        if (activeStroke != null) {
            activeStroke.draw(canvas, strokePaint);
        }
        if (showEraserCursor) {
            float r = eraserTolerancePx;
            canvas.drawCircle(eraserCursorX, eraserCursorY, r, eraserFillPaint);
            canvas.drawCircle(eraserCursorX, eraserCursorY, r, eraserRingPaint);
        }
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
        if (!stylusModeEnabled) return false;
        int action = event.getActionMasked();

        if (action == MotionEvent.ACTION_DOWN) {
            int toolType = event.getToolType(0);
            boolean isStylus = toolType == MotionEvent.TOOL_TYPE_STYLUS;
            boolean isHardwareEraser = toolType == MotionEvent.TOOL_TYPE_ERASER;

            if (!isStylus && !isHardwareEraser) {
                // 仅手写笔模式或笔+指模式下的临时浏览状态：手指/手掌事件直接返回 false 透传底层 WebView
                if (stylusOnly || browsePassthrough) {
                    return false;
                }
            }

            activePointerId = event.getPointerId(0);
            boolean sideButtonEraser = isStylus && (event.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0;
            Stroke.Tool effectiveTool = (isHardwareEraser || sideButtonEraser) ? Stroke.Tool.ERASER : currentTool;

            float x = event.getX(0);
            float y = event.getY(0);
            float p = event.getPressure(0);

            if (effectiveTool == Stroke.Tool.ERASER) {
                activeEraserGesture = true;
                activeStroke = null;
                currentErasedBatch.clear();
                eraserCursorX = x;
                eraserCursorY = y;
                showEraserCursor = true;
                if (eraseAt(x, y)) {
                    rebuildCache();
                }
                invalidate();
            } else {
                activeEraserGesture = false;
                showEraserCursor = false;
                float widthPx = resolveStrokeWidthPx(effectiveTool);
                int color = effectiveTool == Stroke.Tool.HIGHLIGHTER ? highlighterColor : penColor;
                activeStroke = new Stroke(effectiveTool, color, widthPx);
                activeStroke.addPoint(x, y, p, dirtyRect);
                invalidateRect(dirtyRect);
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

        switch (action) {
            case MotionEvent.ACTION_MOVE: {
                int historySize = event.getHistorySize();
                if (activeEraserGesture) {
                    boolean erasedAny = false;
                    for (int h = 0; h < historySize; h++) {
                        float hx = event.getHistoricalX(pointerIndex, h);
                        float hy = event.getHistoricalY(pointerIndex, h);
                        if (eraseAt(hx, hy)) erasedAny = true;
                    }
                    float x = event.getX(pointerIndex);
                    float y = event.getY(pointerIndex);
                    eraserCursorX = x;
                    eraserCursorY = y;
                    if (eraseAt(x, y)) erasedAny = true;
                    if (erasedAny) {
                        rebuildCache();
                    }
                    invalidate();
                } else if (activeStroke != null) {
                    unionDirtyRect.setEmpty();
                    for (int h = 0; h < historySize; h++) {
                        float hx = event.getHistoricalX(pointerIndex, h);
                        float hy = event.getHistoricalY(pointerIndex, h);
                        float hp = event.getHistoricalPressure(pointerIndex, h);
                        activeStroke.addPoint(hx, hy, hp, dirtyRect);
                        unionDirtyRect.union(dirtyRect);
                    }
                    activeStroke.addPoint(event.getX(pointerIndex), event.getY(pointerIndex), event.getPressure(pointerIndex), dirtyRect);
                    unionDirtyRect.union(dirtyRect);
                    invalidateRect(unionDirtyRect);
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
                    activeStroke.addPoint(event.getX(pointerIndex), event.getY(pointerIndex), event.getPressure(pointerIndex), null);
                }
                finishActiveGesture();
                return true;
            }
            default:
                return true;
        }
    }

    private float resolveStrokeWidthPx(Stroke.Tool tool) {
        int idx = Math.max(0, Math.min(2, thicknessLevel));
        float dpWidth = (tool == Stroke.Tool.HIGHLIGHTER) ? HIGHLIGHTER_WIDTHS_DP[idx] : PEN_WIDTHS_DP[idx];
        return dpWidth * density;
    }

    private boolean eraseAt(float x, float y) {
        boolean removed = false;
        for (int i = strokes.size() - 1; i >= 0; i--) {
            Stroke candidate = strokes.get(i);
            if (candidate.hitsPoint(x, y, eraserTolerancePx)) {
                strokes.remove(i);
                currentErasedBatch.add(new IndexedStroke(i, candidate));
                removed = true;
            }
        }
        return removed;
    }

    private void finishActiveGesture() {
        if (activeEraserGesture) {
            showEraserCursor = false;
            activeEraserGesture = false;
            if (!currentErasedBatch.isEmpty()) {
                pushUndoAction(CanvasAction.erase(new ArrayList<>(currentErasedBatch)));
                currentErasedBatch.clear();
                notifyStateChanged();
            }
            invalidate();
        } else if (activeStroke != null) {
            activeStroke.finish();
            if (!activeStroke.isEmpty()) {
                strokes.add(activeStroke);
                if (cacheCanvas != null) {
                    activeStroke.draw(cacheCanvas, strokePaint);
                }
                pushUndoAction(CanvasAction.add(activeStroke));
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

    private void pushUndoAction(CanvasAction action) {
        undoStack.push(action);
        while (undoStack.size() > MAX_UNDO_STEPS) {
            undoStack.removeLast();
        }
        redoStack.clear();
    }

    private void clearCacheBitmap() {
        if (cacheCanvas != null) {
            cacheCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
        }
    }

    private void rebuildCache() {
        if (cacheCanvas == null) return;
        clearCacheBitmap();
        for (Stroke stroke : strokes) {
            stroke.draw(cacheCanvas, strokePaint);
        }
    }

    private void invalidateRect(RectF rect) {
        if (rect == null || rect.isEmpty()) {
            invalidate();
            return;
        }
        invalidate((int) Math.floor(rect.left), (int) Math.floor(rect.top),
                (int) Math.ceil(rect.right), (int) Math.ceil(rect.bottom));
    }

    private void notifyStateChanged() {
        if (stateListener != null) {
            stateListener.onCanvasStateChanged(canUndo(), canRedo(), strokes.size());
        }
    }
}