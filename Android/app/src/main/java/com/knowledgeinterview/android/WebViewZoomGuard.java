package com.knowledgeinterview.android;

import android.annotation.SuppressLint;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;

/**
 * 彻底禁用安卓 WebView 的双指捏合缩放与双击放大：
 * 1. WebSettings 层关闭内置缩放；
 * 2. 原生触摸层拦截多指手势（pointerCount > 1），阻止 Chromium 触发捏合缩放；
 * 3. 页面加载完成后强制锁定 viewport 与 CSS touch-action，阻止双击放大。
 */
final class WebViewZoomGuard {

    private static final String LOCK_VIEWPORT_JS =
            "(function(){"
            + "try{"
            + "var m=document.querySelector('meta[name=viewport]');"
            + "if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}"
            + "m.setAttribute('content','width=device-width, initial-scale=1.0, maximum-scale=1.0, minimum-scale=1.0, user-scalable=no');"
            + "if(document.documentElement){document.documentElement.style.touchAction='pan-x pan-y';}"
            + "if(document.body){document.body.style.touchAction='pan-x pan-y';}"
            + "}catch(e){}"
            + "})();";

    private WebViewZoomGuard() { }

    @SuppressLint("ClickableViewAccessibility")
    static void apply(WebView webView) {
        if (webView == null) return;
        WebSettings settings = webView.getSettings();
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        webView.setOnTouchListener(new View.OnTouchListener() {
            private boolean blockingMultiTouch;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    blockingMultiTouch = false;
                    return false;
                }
                if (event.getPointerCount() > 1) {
                    if (!blockingMultiTouch) {
                        blockingMultiTouch = true;
                        MotionEvent cancel = MotionEvent.obtain(event);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        v.onTouchEvent(cancel);
                        cancel.recycle();
                    }
                    return true;
                }
                if (blockingMultiTouch) {
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        blockingMultiTouch = false;
                    }
                    return true;
                }
                return false;
            }
        });
    }

    static void lockPageViewport(WebView webView) {
        if (webView == null) return;
        webView.evaluateJavascript(LOCK_VIEWPORT_JS, null);
    }
}