package com.teleport.so2;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.View;

/** Compact static emblem used in the auth screen and in-app headers. */
public class CyberEmblemView extends View {
    public CyberEmblemView(Context context) {
        super(context);
        init();
    }

    public CyberEmblemView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public CyberEmblemView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float r = Math.min(w, h) * 0.385f;
        CyberBrand.drawEmblem(canvas, cx, cy, r, -42f, 0.45f, 1f);
    }
}
