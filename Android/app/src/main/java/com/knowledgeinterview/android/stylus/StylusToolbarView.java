package com.knowledgeinterview.android.stylus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.knowledgeinterview.android.MotionHelper;

/**
 * 悬浮手写工具栏：
 * - 极简浅色风格（#FFFFFF 白底、1dp #E2E8F0 边框、18dp 圆角、柔和阴影）；
 * - 笔刷（钢笔/荧光笔/橡皮擦）、5 色、3 档粗细、底板切换（透明/米白/点阵）、笔指开关与临时浏览开关；
 * - 撤销/重做/清空/导出 PNG/折叠为 44dp 悬浮圆钮/关闭；
 * - 支持拖拽移动、松手边缘吸附以及横竖屏/分屏尺寸变化时自动钳制在安全区内。
 */
public final class StylusToolbarView extends FrameLayout {

    public interface Listener {
        void onToolSelected(Stroke.Tool tool);
        void onColorSelected(int color);
        void onThicknessSelected(int level);
        void onBackgroundCycleClicked();
        void onStylusOnlyToggled();
        void onBrowsePassthroughToggled();
        void onUndoClicked();
        void onRedoClicked();
        void onClearClicked();
        void onExportClicked();
        void onCloseClicked();
    }

    private enum IconType {
        GRIP, PEN, HIGHLIGHTER, ERASER, UNDO, REDO, CLEAR, EXPORT, COLLAPSE, CLOSE
    }

    private static final int COLOR_SURFACE = 0xFFFFFFFF;
    private static final int COLOR_BORDER = 0xFFE2E8F0;
    private static final int COLOR_ACTIVE_BG = 0xFFEFF6FF;
    private static final int COLOR_ACTIVE_FG = 0xFF2563EB;
    private static final int COLOR_ICON_DEFAULT = 0xFF334155;
    private static final int COLOR_ICON_DISABLED = 0xFFCBD5E1;
    private static final int COLOR_DIVIDER = 0xFFE2E8F0;
    private static final int COLOR_RIPPLE = 0x1A2563EB;

    private final float density;
    private final int touchSlop;
    private Listener listener;

    private final LinearLayout expandedCard;
    private final FrameLayout collapsedBubble;
    private final IconButton penBtn;
    private final IconButton highlighterBtn;
    private final IconButton eraserBtn;
    private final ColorDotView[] colorDots = new ColorDotView[StylusCanvasView.PALETTE_COLORS.length];
    private final ThicknessDotView[] thicknessDots = new ThicknessDotView[3];
    private final TextView bgChip;
    private final TextView inputModeChip;
    private final TextView browseChip;
    private final IconButton undoBtn;
    private final IconButton redoBtn;
    private final IconButton clearBtn;
    private final IconButton exportBtn;

    private boolean collapsed;
    private boolean positionInitialized;
    private int safeLeft;
    private int safeTop;
    private int safeRight;
    private int safeBottom;

    public StylusToolbarView(Context context) {
        super(context);
        this.density = context.getResources().getDisplayMetrics().density;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setVisibility(GONE);
        setClipToPadding(false);
        setClipChildren(false);

        expandedCard = new LinearLayout(context);
        expandedCard.setOrientation(LinearLayout.HORIZONTAL);
        expandedCard.setGravity(Gravity.CENTER_VERTICAL);
        expandedCard.setPadding(dp(6), dp(6), dp(6), dp(6));
        expandedCard.setBackground(createCardBackground(dp(18)));
        expandedCard.setElevation(dp(8));

        IconButton dragHandle = new IconButton(context, IconType.GRIP, "拖动工具栏");
        dragHandle.setLayoutParams(new LinearLayout.LayoutParams(dp(26), dp(34)));
        attachDragBehavior(dragHandle, false);
        expandedCard.addView(dragHandle);

        HorizontalScrollView scrollView = new HorizontalScrollView(context);
        scrollView.setHorizontalScrollBarEnabled(false);
        scrollView.setOverScrollMode(OVER_SCROLL_NEVER);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        scrollView.setLayoutParams(scrollLp);

        LinearLayout contentRow = new LinearLayout(context);
        contentRow.setOrientation(LinearLayout.HORIZONTAL);
        contentRow.setGravity(Gravity.CENTER_VERTICAL);

        penBtn = createToolButton(context, IconType.PEN, "钢笔", () -> {
            if (listener != null) listener.onToolSelected(Stroke.Tool.PEN);
        });
        highlighterBtn = createToolButton(context, IconType.HIGHLIGHTER, "荧光笔", () -> {
            if (listener != null) listener.onToolSelected(Stroke.Tool.HIGHLIGHTER);
        });
        eraserBtn = createToolButton(context, IconType.ERASER, "橡皮擦", () -> {
            if (listener != null) listener.onToolSelected(Stroke.Tool.ERASER);
        });
        contentRow.addView(penBtn);
        contentRow.addView(highlighterBtn);
        contentRow.addView(eraserBtn);
        contentRow.addView(createDivider(context));

        for (int i = 0; i < StylusCanvasView.PALETTE_COLORS.length; i++) {
            final int c = StylusCanvasView.PALETTE_COLORS[i];
            ColorDotView dot = new ColorDotView(context, c);
            dot.setOnClickListener(v -> {
                MotionHelper.animateBounce(v);
                if (listener != null) listener.onColorSelected(c);
            });
            MotionHelper.attachPressScale(dot);
            colorDots[i] = dot;
            contentRow.addView(dot);
        }
        contentRow.addView(createDivider(context));

        float[] dotRadiiDp = new float[] { 3.2f, 5.0f, 7.0f };
        String[] thicknessLabels = new String[] { "细笔迹", "中笔迹", "粗笔迹" };
        for (int i = 0; i < 3; i++) {
            final int level = i;
            ThicknessDotView td = new ThicknessDotView(context, dotRadiiDp[i] * density);
            td.setContentDescription(thicknessLabels[i]);
            td.setOnClickListener(v -> {
                MotionHelper.animateBounce(v);
                if (listener != null) listener.onThicknessSelected(level);
            });
            MotionHelper.attachPressScale(td);
            thicknessDots[i] = td;
            contentRow.addView(td);
        }
        contentRow.addView(createDivider(context));

        bgChip = createPillChip(context, "透明", "切换画布底板", () -> {
            if (listener != null) listener.onBackgroundCycleClicked();
        });
        inputModeChip = createPillChip(context, "仅笔", "切换仅手写笔或笔指同绘", () -> {
            if (listener != null) listener.onStylusOnlyToggled();
        });
        browseChip = createPillChip(context, "绘制中", "切换绘制或临时浏览滚动页面", () -> {
            if (listener != null) listener.onBrowsePassthroughToggled();
        });
        browseChip.setVisibility(GONE);
        contentRow.addView(bgChip);
        contentRow.addView(inputModeChip);
        contentRow.addView(browseChip);
        contentRow.addView(createDivider(context));

        undoBtn = createToolButton(context, IconType.UNDO, "撤销", () -> {
            if (listener != null) listener.onUndoClicked();
        });
        redoBtn = createToolButton(context, IconType.REDO, "重做", () -> {
            if (listener != null) listener.onRedoClicked();
        });
        clearBtn = createToolButton(context, IconType.CLEAR, "清空画布", () -> {
            if (listener != null) listener.onClearClicked();
        });
        exportBtn = createToolButton(context, IconType.EXPORT, "保存草稿到相册", () -> {
            if (listener != null) listener.onExportClicked();
        });
        IconButton collapseBtn = createToolButton(context, IconType.COLLAPSE, "折叠工具栏", () -> setCollapsed(true));
        IconButton closeBtn = createToolButton(context, IconType.CLOSE, "关闭手写模式", () -> {
            if (listener != null) listener.onCloseClicked();
        });
        contentRow.addView(undoBtn);
        contentRow.addView(redoBtn);
        contentRow.addView(clearBtn);
        contentRow.addView(exportBtn);
        contentRow.addView(collapseBtn);
        contentRow.addView(closeBtn);

        scrollView.addView(contentRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        expandedCard.addView(scrollView);
        addView(expandedCard, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        collapsedBubble = new FrameLayout(context);
        collapsedBubble.setBackground(createCircleBackground());
        collapsedBubble.setElevation(dp(8));
        collapsedBubble.setContentDescription("展开手写工具栏");
        IconButton bubbleIcon = new IconButton(context, IconType.PEN, "展开手写工具栏");
        bubbleIcon.setIconTint(COLOR_ACTIVE_FG);
        bubbleIcon.setClickable(false);
        collapsedBubble.addView(bubbleIcon, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        attachDragBehavior(collapsedBubble, true);
        collapsedBubble.setVisibility(GONE);
        addView(collapsedBubble, new FrameLayout.LayoutParams(dp(44), dp(44)));
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void showToolbar() {
        setVisibility(VISIBLE);
        post(() -> {
            ensureInitialPosition();
            clampToSafeBounds(false);
            MotionHelper.animatePanelEnter(this);
        });
    }

    public void hideToolbar() {
        animate().cancel();
        setVisibility(GONE);
    }

    public void setCollapsed(boolean collapsed) {
        if (this.collapsed == collapsed) return;
        this.collapsed = collapsed;
        expandedCard.setVisibility(collapsed ? GONE : VISIBLE);
        collapsedBubble.setVisibility(collapsed ? VISIBLE : GONE);
        post(() -> {
            clampToSafeBounds(true);
            MotionHelper.animateBounce(collapsed ? collapsedBubble : expandedCard);
        });
    }

    public boolean isCollapsed() {
        return collapsed;
    }

    public void syncState(
            Stroke.Tool tool,
            int activeColor,
            int thicknessLevel,
            Stroke.CanvasBackground bg,
            boolean stylusOnly,
            boolean browsePassthrough,
            boolean canUndo,
            boolean canRedo,
            int strokeCount
    ) {
        penBtn.setSelectedState(tool == Stroke.Tool.PEN);
        highlighterBtn.setSelectedState(tool == Stroke.Tool.HIGHLIGHTER);
        eraserBtn.setSelectedState(tool == Stroke.Tool.ERASER);

        for (int i = 0; i < colorDots.length; i++) {
            colorDots[i].setSelectedDot(StylusCanvasView.PALETTE_COLORS[i] == activeColor);
        }
        for (int i = 0; i < thicknessDots.length; i++) {
            thicknessDots[i].setSelectedDot(i == thicknessLevel);
        }

        if (bg == Stroke.CanvasBackground.TRANSPARENT) {
            bgChip.setText("透明");
            styleChip(bgChip, false);
        } else if (bg == Stroke.CanvasBackground.PAPER) {
            bgChip.setText("米白");
            styleChip(bgChip, true);
        } else {
            bgChip.setText("点阵");
            styleChip(bgChip, true);
        }

        inputModeChip.setText(stylusOnly ? "仅笔" : "笔+指");
        styleChip(inputModeChip, stylusOnly);

        if (stylusOnly) {
            browseChip.setVisibility(GONE);
        } else {
            browseChip.setVisibility(VISIBLE);
            browseChip.setText(browsePassthrough ? "浏览中" : "绘制中");
            styleChip(browseChip, browsePassthrough);
        }

        undoBtn.setEnabledState(canUndo);
        redoBtn.setEnabledState(canRedo);
        clearBtn.setEnabledState(strokeCount > 0);
        exportBtn.setEnabledState(true);

        if (getVisibility() == VISIBLE) {
            post(() -> clampToSafeBounds(false));
        }
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        safeLeft = insets.getSystemWindowInsetLeft();
        safeTop = insets.getSystemWindowInsetTop();
        safeRight = insets.getSystemWindowInsetRight();
        safeBottom = insets.getSystemWindowInsetBottom();
        post(() -> clampToSafeBounds(false));
        return super.onApplyWindowInsets(insets);
    }

    public void onParentSizeChanged(int parentW, int parentH) {
        if (parentW <= 0 || parentH <= 0) return;
        requestLayout();
        post(() -> {
            if (!positionInitialized) {
                ensureInitialPosition();
            }
            clampToSafeBounds(false);
        });
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        View parent = (View) getParent();
        if (parent != null && parent.getWidth() > 0 && !collapsed) {
            int maxW = Math.max(dp(180), parent.getWidth() - safeLeft - safeRight - dp(24));
            int constrainedW = MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST);
            super.onMeasure(constrainedW, heightMeasureSpec);
            return;
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    private void ensureInitialPosition() {
        View parent = (View) getParent();
        if (parent == null || parent.getWidth() <= 0 || parent.getHeight() <= 0 || positionInitialized) return;
        int w = getWidth() > 0 ? getWidth() : getMeasuredWidth();
        int h = getHeight() > 0 ? getHeight() : getMeasuredHeight();
        int margin = dp(16);
        float initX = Math.max(safeLeft + margin, (parent.getWidth() - w) * 0.5f);
        float initY = Math.max(safeTop + margin, parent.getHeight() - safeBottom - h - dp(22));
        setX(initX);
        setY(initY);
        positionInitialized = true;
    }

    private void clampToSafeBounds(boolean animate) {
        View parent = (View) getParent();
        if (parent == null || parent.getWidth() <= 0 || parent.getHeight() <= 0) return;
        int w = getWidth() > 0 ? getWidth() : getMeasuredWidth();
        int h = getHeight() > 0 ? getHeight() : getMeasuredHeight();
        int margin = dp(12);
        float minX = safeLeft + margin;
        float maxX = Math.max(minX, parent.getWidth() - safeRight - w - margin);
        float minY = safeTop + margin;
        float maxY = Math.max(minY, parent.getHeight() - safeBottom - h - margin);
        float targetX = Math.max(minX, Math.min(maxX, getX()));
        float targetY = Math.max(minY, Math.min(maxY, getY()));
        if (animate && MotionHelper.isAnimationsEnabled(getContext())) {
            animate().x(targetX).y(targetY).setDuration(180).setInterpolator(MotionHelper.STANDARD_INTERPOLATOR).start();
        } else {
            setX(targetX);
            setY(targetY);
        }
    }

    private void snapToNearestEdge() {
        View parent = (View) getParent();
        if (parent == null || parent.getWidth() <= 0 || parent.getHeight() <= 0) return;
        int w = getWidth() > 0 ? getWidth() : getMeasuredWidth();
        int h = getHeight() > 0 ? getHeight() : getMeasuredHeight();
        int margin = dp(12);
        float minX = safeLeft + margin;
        float maxX = Math.max(minX, parent.getWidth() - safeRight - w - margin);
        float minY = safeTop + margin;
        float maxY = Math.max(minY, parent.getHeight() - safeBottom - h - margin);

        float curX = Math.max(minX, Math.min(maxX, getX()));
        float curY = Math.max(minY, Math.min(maxY, getY()));

        float distLeft = curX - minX;
        float distRight = maxX - curX;
        float distTop = curY - minY;
        float distBottom = maxY - curY;

        float targetX = curX;
        float targetY = curY;

        if (collapsed) {
            targetX = (distLeft <= distRight) ? minX : maxX;
        } else {
            float minDist = Math.min(Math.min(distLeft, distRight), Math.min(distTop, distBottom));
            if (minDist == distTop) {
                targetY = minY;
            } else if (minDist == distBottom) {
                targetY = maxY;
            } else if (minDist == distLeft) {
                targetX = minX;
            } else {
                targetX = maxX;
            }
        }

        if (MotionHelper.isAnimationsEnabled(getContext())) {
            animate().x(targetX).y(targetY).setDuration(220).setInterpolator(MotionHelper.ENTER_INTERPOLATOR).start();
        } else {
            setX(targetX);
            setY(targetY);
        }
    }

    private void attachDragBehavior(View handle, boolean tapToExpand) {
        handle.setOnTouchListener(new OnTouchListener() {
            private float downRawX;
            private float downRawY;
            private float startX;
            private float startY;
            private boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    animate().cancel();
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    startX = getX();
                    startY = getY();
                    dragging = false;
                    return true;
                }
                if (action == MotionEvent.ACTION_MOVE) {
                    float dx = event.getRawX() - downRawX;
                    float dy = event.getRawY() - downRawY;
                    if (!dragging && (dx * dx + dy * dy) > touchSlop * touchSlop) {
                        dragging = true;
                    }
                    if (dragging) {
                        setX(startX + dx);
                        setY(startY + dy);
                    }
                    return true;
                }
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    if (dragging) {
                        snapToNearestEdge();
                    } else if (tapToExpand && action == MotionEvent.ACTION_UP) {
                        setCollapsed(false);
                    }
                    dragging = false;
                    return true;
                }
                return false;
            }
        });
    }

    private IconButton createToolButton(Context context, IconType type, String desc, Runnable onClick) {
        IconButton btn = new IconButton(context, type, desc);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34));
        lp.leftMargin = dp(2);
        lp.rightMargin = dp(2);
        btn.setLayoutParams(lp);
        btn.setOnClickListener(v -> {
            if (v.isEnabled()) {
                MotionHelper.animateBounce(v);
                onClick.run();
            }
        });
        MotionHelper.attachPressScale(btn);
        return btn;
    }

    private TextView createPillChip(Context context, String label, String desc, Runnable onClick) {
        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setContentDescription(desc);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(9), dp(5), dp(9), dp(5));
        tv.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        lp.leftMargin = dp(3);
        lp.rightMargin = dp(3);
        tv.setLayoutParams(lp);
        styleChip(tv, false);
        tv.setOnClickListener(v -> {
            MotionHelper.animateBounce(v);
            onClick.run();
        });
        MotionHelper.attachPressScale(tv);
        return tv;
    }

    private void styleChip(TextView tv, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(active ? COLOR_ACTIVE_BG : 0xFFF8FAFC);
        bg.setStroke(dp(1), active ? 0xFFBFDBFE : COLOR_BORDER);
        tv.setBackground(MotionHelper.ripple(COLOR_RIPPLE, bg));
        tv.setTextColor(active ? COLOR_ACTIVE_FG : COLOR_ICON_DEFAULT);
    }

    private View createDivider(Context context) {
        View divider = new View(context);
        divider.setBackgroundColor(COLOR_DIVIDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(1), dp(20));
        lp.leftMargin = dp(5);
        lp.rightMargin = dp(5);
        divider.setLayoutParams(lp);
        return divider;
    }

    private GradientDrawable createCardBackground(int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(COLOR_SURFACE);
        d.setCornerRadius(radiusPx);
        d.setStroke(dp(1), COLOR_BORDER);
        return d;
    }

    private GradientDrawable createCircleBackground() {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(COLOR_SURFACE);
        d.setStroke(dp(1), COLOR_BORDER);
        return d;
    }

    private int dp(float value) {
        return Math.round(value * density);
    }

    private final class ColorDotView extends View {
        private final int dotColor;
        private boolean selectedDot;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        ColorDotView(Context context, int color) {
            super(context);
            this.dotColor = color;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(28), dp(28));
            lp.leftMargin = dp(1);
            lp.rightMargin = dp(1);
            setLayoutParams(lp);
            setClickable(true);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(color);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(2f * density);
        }

        void setSelectedDot(boolean selected) {
            if (this.selectedDot != selected) {
                this.selectedDot = selected;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f;
            float r = dp(7.5f);
            if (selectedDot) {
                ringPaint.setColor(COLOR_ACTIVE_FG);
                ringPaint.setStrokeWidth(2f * density);
                canvas.drawCircle(cx, cy, dp(11), ringPaint);
            } else {
                ringPaint.setColor(0x33000000);
                ringPaint.setStrokeWidth(1f * density);
                canvas.drawCircle(cx, cy, r + 0.5f * density, ringPaint);
            }
            canvas.drawCircle(cx, cy, r, fillPaint);
        }
    }

    private final class ThicknessDotView extends View {
        private final float radiusPx;
        private boolean selectedDot;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        ThicknessDotView(Context context, float radiusPx) {
            super(context);
            this.radiusPx = radiusPx;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(28), dp(28));
            lp.leftMargin = dp(1);
            lp.rightMargin = dp(1);
            setLayoutParams(lp);
            setClickable(true);
        }

        void setSelectedDot(boolean selected) {
            if (this.selectedDot != selected) {
                this.selectedDot = selected;
                if (selected) {
                    GradientDrawable bg = new GradientDrawable();
                    bg.setCornerRadius(dp(10));
                    bg.setColor(COLOR_ACTIVE_BG);
                    setBackground(bg);
                } else {
                    setBackground(null);
                }
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(selectedDot ? COLOR_ACTIVE_FG : COLOR_ICON_DEFAULT);
            canvas.drawCircle(getWidth() * 0.5f, getHeight() * 0.5f, radiusPx, paint);
        }
    }

    private final class IconButton extends View {
        private final IconType type;
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path iconPath = new Path();
        private boolean selectedState;
        private boolean enabledState = true;
        private int customTint = 0;

        IconButton(Context context, IconType type, String desc) {
            super(context);
            this.type = type;
            setContentDescription(desc);
            setClickable(true);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setStrokeWidth(1.8f * density);
            fillPaint.setStyle(Paint.Style.FILL);
            updateVisualBg();
        }

        void setIconTint(int tint) {
            this.customTint = tint;
            invalidate();
        }

        void setSelectedState(boolean selected) {
            if (this.selectedState != selected) {
                this.selectedState = selected;
                updateVisualBg();
                invalidate();
            }
        }

        void setEnabledState(boolean enabled) {
            this.enabledState = enabled;
            setEnabled(enabled);
            invalidate();
        }

        private void updateVisualBg() {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(10));
            bg.setColor(selectedState ? COLOR_ACTIVE_BG : Color.TRANSPARENT);
            setBackground(MotionHelper.ripple(COLOR_RIPPLE, bg));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int fg = customTint != 0 ? customTint : (!enabledState ? COLOR_ICON_DISABLED : (selectedState ? COLOR_ACTIVE_FG : COLOR_ICON_DEFAULT));
            strokePaint.setColor(fg);
            fillPaint.setColor(fg);

            float w = getWidth();
            float h = getHeight();
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float u = Math.min(w, h) / 24f;
            iconPath.reset();

            switch (type) {
                case GRIP: {
                    float r = 1.4f * density;
                    for (int row = -1; row <= 1; row++) {
                        canvas.drawCircle(cx - 2.6f * density, cy + row * 4.5f * density, r, fillPaint);
                        canvas.drawCircle(cx + 2.6f * density, cy + row * 4.5f * density, r, fillPaint);
                    }
                    break;
                }
                case PEN: {
                    iconPath.moveTo(cx - 6f * u, cy + 6f * u);
                    iconPath.lineTo(cx - 4.5f * u, cy + 1.5f * u);
                    iconPath.lineTo(cx + 3.5f * u, cy - 6.5f * u);
                    iconPath.lineTo(cx + 6.5f * u, cy - 3.5f * u);
                    iconPath.lineTo(cx - 1.5f * u, cy + 4.5f * u);
                    iconPath.close();
                    canvas.drawPath(iconPath, strokePaint);
                    break;
                }
                case HIGHLIGHTER: {
                    iconPath.moveTo(cx - 5f * u, cy + 2f * u);
                    iconPath.lineTo(cx + 2.5f * u, cy - 5.5f * u);
                    iconPath.lineTo(cx + 6f * u, cy - 2f * u);
                    iconPath.lineTo(cx - 1.5f * u, cy + 5.5f * u);
                    iconPath.close();
                    canvas.drawPath(iconPath, strokePaint);
                    canvas.drawLine(cx - 6.5f * u, cy + 6.5f * u, cx + 6.5f * u, cy + 6.5f * u, strokePaint);
                    break;
                }
                case ERASER: {
                    iconPath.moveTo(cx - 6f * u, cy + 2f * u);
                    iconPath.lineTo(cx + 1f * u, cy - 5f * u);
                    iconPath.lineTo(cx + 6f * u, cy);
                    iconPath.lineTo(cx, cy + 6f * u);
                    iconPath.lineTo(cx - 4f * u, cy + 6f * u);
                    iconPath.close();
                    canvas.drawPath(iconPath, strokePaint);
                    canvas.drawLine(cx - 1.5f * u, cy + 6f * u, cx + 6.5f * u, cy + 6.5f * u, strokePaint);
                    break;
                }
                case UNDO: {
                    iconPath.moveTo(cx - 5.5f * u, cy - 2f * u);
                    iconPath.lineTo(cx + 1.5f * u, cy - 2f * u);
                    iconPath.cubicTo(cx + 6.5f * u, cy - 2f * u, cx + 6.5f * u, cy + 5f * u, cx + 1.5f * u, cy + 5f * u);
                    iconPath.lineTo(cx - 1.5f * u, cy + 5f * u);
                    canvas.drawPath(iconPath, strokePaint);
                    canvas.drawLine(cx - 5.5f * u, cy - 2f * u, cx - 2.5f * u, cy - 5f * u, strokePaint);
                    canvas.drawLine(cx - 5.5f * u, cy - 2f * u, cx - 2.5f * u, cy + 1f * u, strokePaint);
                    break;
                }
                case REDO: {
                    iconPath.moveTo(cx + 5.5f * u, cy - 2f * u);
                    iconPath.lineTo(cx - 1.5f * u, cy - 2f * u);
                    iconPath.cubicTo(cx - 6.5f * u, cy - 2f * u, cx - 6.5f * u, cy + 5f * u, cx - 1.5f * u, cy + 5f * u);
                    iconPath.lineTo(cx + 1.5f * u, cy + 5f * u);
                    canvas.drawPath(iconPath, strokePaint);
                    canvas.drawLine(cx + 5.5f * u, cy - 2f * u, cx + 2.5f * u, cy - 5f * u, strokePaint);
                    canvas.drawLine(cx + 5.5f * u, cy - 2f * u, cx + 2.5f * u, cy + 1f * u, strokePaint);
                    break;
                }
                case CLEAR: {
                    canvas.drawLine(cx - 6f * u, cy - 4f * u, cx + 6f * u, cy - 4f * u, strokePaint);
                    canvas.drawLine(cx - 2.5f * u, cy - 6.5f * u, cx + 2.5f * u, cy - 6.5f * u, strokePaint);
                    iconPath.moveTo(cx - 4.5f * u, cy - 4f * u);
                    iconPath.lineTo(cx - 3.5f * u, cy + 6f * u);
                    iconPath.lineTo(cx + 3.5f * u, cy + 6f * u);
                    iconPath.lineTo(cx + 4.5f * u, cy - 4f * u);
                    canvas.drawPath(iconPath, strokePaint);
                    break;
                }
                case EXPORT: {
                    canvas.drawLine(cx, cy - 6f * u, cx, cy + 2f * u, strokePaint);
                    canvas.drawLine(cx - 3.5f * u, cy - 1f * u, cx, cy + 2.5f * u, strokePaint);
                    canvas.drawLine(cx + 3.5f * u, cy - 1f * u, cx, cy + 2.5f * u, strokePaint);
                    iconPath.moveTo(cx - 6f * u, cy + 2.5f * u);
                    iconPath.lineTo(cx - 6f * u, cy + 6f * u);
                    iconPath.lineTo(cx + 6f * u, cy + 6f * u);
                    iconPath.lineTo(cx + 6f * u, cy + 2.5f * u);
                    canvas.drawPath(iconPath, strokePaint);
                    break;
                }
                case COLLAPSE: {
                    canvas.drawLine(cx - 5f * u, cy, cx + 5f * u, cy, strokePaint);
                    break;
                }
                case CLOSE: {
                    canvas.drawLine(cx - 5f * u, cy - 5f * u, cx + 5f * u, cy + 5f * u, strokePaint);
                    canvas.drawLine(cx + 5f * u, cy - 5f * u, cx - 5f * u, cy + 5f * u, strokePaint);
                    break;
                }
            }
        }
    }
}