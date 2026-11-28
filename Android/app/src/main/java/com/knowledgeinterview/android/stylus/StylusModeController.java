package com.knowledgeinterview.android.stylus;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.knowledgeinterview.android.MotionHelper;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 手写笔模式协调控制器：
 * - 衔接 MainActivity、StylusCanvasView 与 StylusToolbarView；
 * - 持久化笔刷/颜色/粗细/底板/笔指分离等用户偏好（SharedPreferences）；
 * - 负责返回键策略、首次提笔感知轻提示以及草稿 PNG 导出相册。
 */
public final class StylusModeController implements StylusToolbarView.Listener {

    private static final String PREFS_NAME = "stylus_mode_prefs";
    private static final String KEY_TOOL = "tool";
    private static final String KEY_PEN_COLOR = "pen_color";
    private static final String KEY_HIGHLIGHTER_COLOR = "highlighter_color";
    private static final String KEY_THICKNESS = "thickness_level";
    private static final String KEY_STYLUS_ONLY = "stylus_only";
    private static final String KEY_INPUT_MODE = "input_mode";
    private static final String KEY_BACKGROUND = "background_mode";
    private static final String KEY_HINT_DISMISSED = "stylus_hint_dismissed";
    private static final long HINT_AUTO_DISMISS_MS = 5500L;

    private final Activity activity;
    private final SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final StylusCanvasView canvasView;
    private final StylusToolbarView toolbarView;

    private FrameLayout rootContainer;
    private WebView webView;
    private View stylusHintBanner;
    private boolean enabled;
    private Stroke.InputMode lastDrawMode = Stroke.InputMode.STYLUS_ONLY;
    private boolean hintShownThisSession;
    private final Runnable dismissHintRunnable = this::dismissStylusHint;

    public StylusModeController(Activity activity) {
        this.activity = activity;
        this.prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.canvasView = new StylusCanvasView(activity);
        this.toolbarView = new StylusToolbarView(activity);
        this.toolbarView.setListener(this);
        this.canvasView.setOnCanvasStateChangedListener((canUndo, canRedo, strokeCount) -> syncToolbar());
        restorePreferences();
    }

    /** 将手写画布与悬浮工具栏按层级接入 MainActivity 根容器。 */
    public void attach(FrameLayout root, WebView webView) {
        this.rootContainer = root;
        this.webView = webView;
        if (webView != null) {
            canvasView.setWebScroll(webView.getScrollX(), webView.getScrollY());
            webView.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> canvasView.setWebScroll(scrollX, scrollY));
        }
        root.addView(canvasView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(toolbarView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int w = right - left;
            int h = bottom - top;
            if (w != (oldRight - oldLeft) || h != (oldBottom - oldTop)) {
                toolbarView.onParentSizeChanged(w, h);
            }
        });
        syncToolbar();
    }

    public void toggle() {
        setEnabled(!enabled);
    }

    public void setEnabled(boolean enable) {
        if (this.enabled == enable) return;
        this.enabled = enable;
        dismissStylusHint();
        if (enable && webView != null) {
            canvasView.setWebScroll(webView.getScrollX(), webView.getScrollY());
        }
        canvasView.setStylusModeEnabled(enable);
        if (enable) {
            syncToolbar();
            toolbarView.showToolbar();
        } else {
            toolbarView.hideToolbar();
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 返回键策略：
     * - 处于草稿白板模式（米白/点阵）时，按返回键优先退回透明批注模式；
     * - 处于透明批注模式时放行给 WebView 正常后退，避免误关手写工具条。
     */
    public boolean handleBackPressed() {
        if (!enabled) return false;
        if (canvasView.getBackgroundMode() != Stroke.CanvasBackground.TRANSPARENT) {
            canvasView.setBackgroundMode(Stroke.CanvasBackground.TRANSPARENT);
            savePreferences();
            syncToolbar();
            Toast.makeText(activity, "已切换回透明批注模式", Toast.LENGTH_SHORT).show();
            return true;
        }
        return false;
    }

    /** 提笔感知：未开启手写模式且首次检测到主动手写笔落笔时，弹出轻量底部提示。 */
    public void onDispatchTouchEvent(MotionEvent event) {
        if (enabled || hintShownThisSession || event == null || rootContainer == null) return;
        if (event.getActionMasked() != MotionEvent.ACTION_DOWN) return;
        if (event.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS) return;
        if (prefs.getBoolean(KEY_HINT_DISMISSED, false)) return;
        hintShownThisSession = true;
        showStylusHint();
    }

    public void destroy() {
        mainHandler.removeCallbacks(dismissHintRunnable);
        dismissStylusHint();
        canvasView.release();
    }

    @Override
    public void onToolSelected(Stroke.Tool tool) {
        canvasView.setCurrentTool(tool);
        if (canvasView.getInputMode() == Stroke.InputMode.PASS_THROUGH) {
            canvasView.setInputMode(lastDrawMode);
        }
        savePreferences();
        syncToolbar();
    }

    @Override
    public void onColorSelected(int color) {
        if (canvasView.getCurrentTool() == Stroke.Tool.ERASER) {
            canvasView.setCurrentTool(Stroke.Tool.PEN);
        }
        canvasView.setActiveColor(color);
        savePreferences();
        syncToolbar();
    }

    @Override
    public void onThicknessSelected(int level) {
        canvasView.setThicknessLevel(level);
        savePreferences();
        syncToolbar();
    }

    @Override
    public void onBackgroundCycleClicked() {
        Stroke.CanvasBackground cur = canvasView.getBackgroundMode();
        Stroke.CanvasBackground next;
        if (cur == Stroke.CanvasBackground.TRANSPARENT) {
            next = Stroke.CanvasBackground.PAPER;
        } else if (cur == Stroke.CanvasBackground.PAPER) {
            next = Stroke.CanvasBackground.DOT_GRID;
        } else {
            next = Stroke.CanvasBackground.TRANSPARENT;
        }
        canvasView.setBackgroundMode(next);
        savePreferences();
        syncToolbar();
    }

    @Override
    public void onInputModeCycleClicked() {
        Stroke.InputMode cur = canvasView.getInputMode();
        Stroke.InputMode next;
        String tip;
        if (cur == Stroke.InputMode.STYLUS_ONLY) {
            next = Stroke.InputMode.STYLUS_AND_TOUCH;
            lastDrawMode = next;
            tip = "笔+指模式：手写笔与手指均可书写";
        } else if (cur == Stroke.InputMode.STYLUS_AND_TOUCH) {
            next = Stroke.InputMode.PASS_THROUGH;
            tip = "操控模式：手写笔与手指均可直接操作页面";
        } else {
            next = Stroke.InputMode.STYLUS_ONLY;
            lastDrawMode = next;
            tip = "仅笔模式：手写笔书写，手指滚动页面";
        }
        canvasView.setInputMode(next);
        savePreferences();
        syncToolbar();
        Toast.makeText(activity, tip, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onUndoClicked() {
        canvasView.undo();
    }

    @Override
    public void onRedoClicked() {
        canvasView.redo();
    }

    @Override
    public void onClearClicked() {
        canvasView.clearAll();
    }

    @Override
    public void onExportClicked() {
        exportCanvasToGallery();
    }

    @Override
    public void onCloseClicked() {
        setEnabled(false);
    }

    private void syncToolbar() {
        toolbarView.syncState(
                canvasView.getCurrentTool(),
                canvasView.getActiveColor(),
                canvasView.getThicknessLevel(),
                canvasView.getBackgroundMode(),
                canvasView.getInputMode(),
                canvasView.canUndo(),
                canvasView.canRedo(),
                canvasView.getStrokeCount()
        );
    }

    private void restorePreferences() {
        String toolName = prefs.getString(KEY_TOOL, Stroke.Tool.PEN.name());
        Stroke.Tool tool = Stroke.Tool.PEN;
        try { tool = Stroke.Tool.valueOf(toolName); } catch (IllegalArgumentException ignored) { }
        canvasView.setCurrentTool(tool);
        canvasView.setPenColor(prefs.getInt(KEY_PEN_COLOR, StylusCanvasView.COLOR_INK));
        canvasView.setHighlighterColor(prefs.getInt(KEY_HIGHLIGHTER_COLOR, StylusCanvasView.COLOR_YELLOW));
        canvasView.setThicknessLevel(prefs.getInt(KEY_THICKNESS, 1));
        String modeName = prefs.getString(KEY_INPUT_MODE, null);
        Stroke.InputMode inputMode;
        if (modeName != null) {
            try { inputMode = Stroke.InputMode.valueOf(modeName); } catch (IllegalArgumentException ignored) { inputMode = Stroke.InputMode.STYLUS_ONLY; }
        } else {
            inputMode = prefs.getBoolean(KEY_STYLUS_ONLY, true) ? Stroke.InputMode.STYLUS_ONLY : Stroke.InputMode.STYLUS_AND_TOUCH;
        }
        if (inputMode != Stroke.InputMode.PASS_THROUGH) { lastDrawMode = inputMode; }
        canvasView.setInputMode(inputMode);

        String bgName = prefs.getString(KEY_BACKGROUND, Stroke.CanvasBackground.TRANSPARENT.name());
        Stroke.CanvasBackground bg = Stroke.CanvasBackground.TRANSPARENT;
        try { bg = Stroke.CanvasBackground.valueOf(bgName); } catch (IllegalArgumentException ignored) { }
        canvasView.setBackgroundMode(bg);
    }

    private void savePreferences() {
        prefs.edit()
                .putString(KEY_TOOL, canvasView.getCurrentTool().name())
                .putInt(KEY_PEN_COLOR, canvasView.getPenColor())
                .putInt(KEY_HIGHLIGHTER_COLOR, canvasView.getHighlighterColor())
                .putInt(KEY_THICKNESS, canvasView.getThicknessLevel())
                .putString(KEY_INPUT_MODE, canvasView.getInputMode().name())
                .putString(KEY_BACKGROUND, canvasView.getBackgroundMode().name())
                .apply();
    }

    private void showStylusHint() {
        if (rootContainer == null || stylusHintBanner != null) return;
        float density = activity.getResources().getDisplayMetrics().density;
        int dp12 = Math.round(12 * density);
        int dp16 = Math.round(16 * density);

        LinearLayout pill = new LinearLayout(activity);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp16, Math.round(10 * density), dp12, Math.round(10 * density));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFFFFFFF);
        bg.setCornerRadius(Math.round(20 * density));
        bg.setStroke(Math.round(density), 0xFFE2E8F0);
        pill.setBackground(bg);
        pill.setElevation(Math.round(8 * density));

        TextView msg = new TextView(activity);
        msg.setText("检测到手写笔，点击开启手写模式");
        msg.setTextColor(0xFF1E293B);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        pill.addView(msg);

        TextView openBtn = new TextView(activity);
        openBtn.setText("开启");
        openBtn.setTextColor(0xFFFFFFFF);
        openBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        openBtn.setPadding(dp12, Math.round(6 * density), dp12, Math.round(6 * density));
        GradientDrawable openBg = new GradientDrawable();
        openBg.setColor(0xFF2563EB);
        openBg.setCornerRadius(Math.round(12 * density));
        openBtn.setBackground(MotionHelper.ripple(0x33FFFFFF, openBg));
        LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        openLp.leftMargin = dp12;
        openBtn.setLayoutParams(openLp);
        openBtn.setOnClickListener(v -> setEnabled(true));
        MotionHelper.attachPressScale(openBtn);
        pill.addView(openBtn);

        TextView muteBtn = new TextView(activity);
        muteBtn.setText("不再提示");
        muteBtn.setTextColor(0xFF64748B);
        muteBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        muteBtn.setPadding(Math.round(8 * density), Math.round(6 * density), Math.round(8 * density), Math.round(6 * density));
        LinearLayout.LayoutParams muteLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        muteLp.leftMargin = Math.round(4 * density);
        muteBtn.setLayoutParams(muteLp);
        muteBtn.setOnClickListener(v -> {
            prefs.edit().putBoolean(KEY_HINT_DISMISSED, true).apply();
            dismissStylusHint();
        });
        pill.addView(muteBtn);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Math.round(28 * density);
        stylusHintBanner = pill;
        rootContainer.addView(pill, lp);
        MotionHelper.animatePanelEnter(pill);
        mainHandler.removeCallbacks(dismissHintRunnable);
        mainHandler.postDelayed(dismissHintRunnable, HINT_AUTO_DISMISS_MS);
    }

    private void dismissStylusHint() {
        mainHandler.removeCallbacks(dismissHintRunnable);
        if (stylusHintBanner != null && rootContainer != null) {
            rootContainer.removeView(stylusHintBanner);
        }
        stylusHintBanner = null;
    }

    private void exportCanvasToGallery() {
        Bitmap bitmap = canvasView.exportToBitmap(webView);
        if (bitmap == null) {
            Toast.makeText(activity, "画布尚未就绪，无法保存", Toast.LENGTH_SHORT).show();
            return;
        }
        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String fileName = "KnowledgeNote_" + timestamp + ".png";
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = activity.getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/KnowledgeInterview");
                values.put(MediaStore.Images.Media.IS_PENDING, 1);
                Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                if (uri == null) {
                    throw new IOException("无法创建相册文件");
                }
                try (OutputStream os = resolver.openOutputStream(uri)) {
                    if (os == null || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, os)) {
                        throw new IOException("写入图片失败");
                    }
                }
                values.clear();
                values.put(MediaStore.Images.Media.IS_PENDING, 0);
                resolver.update(uri, values, null, null);
                Toast.makeText(activity, "草稿已保存至相册 Pictures/KnowledgeInterview", Toast.LENGTH_SHORT).show();
            } else {
                File dir = activity.getExternalFilesDir(Environment.DIRECTORY_PICTURES);
                if (dir == null) dir = activity.getFilesDir();
                if (!dir.exists()) dir.mkdirs();
                File outFile = new File(dir, fileName);
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                        throw new IOException("写入图片失败");
                    }
                }
                Toast.makeText(activity, "草稿已保存：" + outFile.getName(), Toast.LENGTH_SHORT).show();
            }
        } catch (IOException | RuntimeException e) {
            Toast.makeText(activity, "保存草稿失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
        } finally {
            bitmap.recycle();
        }
    }
}