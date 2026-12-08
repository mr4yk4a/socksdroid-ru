package net.typeblog.socks;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.Button;

import static net.typeblog.socks.util.Constants.*;

public final class ConnectionOrb extends View {
    private static final int PURPLE = 0xFFAE87FF;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private RadialGradient glow, surface;
    private ValueAnimator animation;
    private float progress;
    private int state = VPN_IDLE;

    public ConnectionOrb(Context context, AttributeSet attributes) {
        super(context, attributes);
        setFocusable(true);
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return Button.class.getName();
    }

    void setConnectionState(int newState) {
        if (state == newState) {
            return;
        }
        state = newState;
        updateAnimation();
    }

    private void updateAnimation() {
        stopAnimation();
        progress = 0;
        if (isAttachedToWindow()) {
            if (state == VPN_CONNECTING) {
                animateProgress(1100, ValueAnimator.INFINITE);
            } else if (state == VPN_DISCONNECTING || state == VPN_CONNECTED) {
                animateProgress(440, 0);
            }
        }
        invalidate();
    }

    private void animateProgress(long duration, int repetitions) {
        animation = ValueAnimator.ofFloat(0, 1);
        animation.setDuration(duration);
        animation.setRepeatCount(repetitions);
        animation.setInterpolator(new LinearInterpolator());
        animation.addUpdateListener(value -> {
            progress = (float) value.getAnimatedValue();
            invalidate();
        });
        animation.start();
    }

    private void stopAnimation() {
        if (animation != null) {
            animation.cancel();
            animation = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnimation();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        float size = Math.min(width, height);
        if (size <= 0) {
            return;
        }
        glow = new RadialGradient(width / 2f, height / 2f, size / 2f,
                new int[]{0x009E65FF, 0x009E65FF, 0xAA9E65FF, 0x009E65FF},
                new float[]{0f, 0.57f, 0.74f, 1f}, Shader.TileMode.CLAMP);
        surface = new RadialGradient(width * 0.42f, height * 0.36f, size * 0.58f,
                0xFF33234F, 0xFF171125, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (surface == null) {
            return;
        }
        float side = Math.min(getWidth(), getHeight());
        float x = getWidth() / 2f;
        float y = getHeight() / 2f;
        float radius = side * 0.37f;
        boolean connecting = state == VPN_CONNECTING;
        boolean disconnecting = state == VPN_DISCONNECTING;
        boolean connected = state == VPN_CONNECTED;
        float light = connecting ? 0.50f : connected ? 0.72f + 0.28f * progress
                : disconnecting ? 0.9f * (1 - progress) : 0.16f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setAlpha((int) (255 * light));
        paint.setShader(glow);
        canvas.drawCircle(x, y, side / 2f, paint);
        paint.setAlpha(255);
        paint.setShader(surface);
        canvas.drawCircle(x, y, radius, paint);
        paint.setShader(null);
        paint.setColor(isPressed() ? 0x229E65FF : 0x009E65FF);
        canvas.drawCircle(x, y, radius, paint);

        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStyle(Paint.Style.STROKE);
        if (isFocused()) {
            paint.setColor(0xFFEBD7FF);
            paint.setStrokeWidth(side * 0.019f);
            canvas.drawCircle(x, y, radius + side * 0.035f, paint);
        }
        paint.setStrokeWidth(side * 0.012f);
        paint.setColor(connected ? PURPLE : 0xFF624B82);
        canvas.drawCircle(x, y, radius, paint);
        if (connecting || disconnecting) {
            bounds.set(x - radius, y - radius, x + radius, y + radius);
            paint.setColor(PURPLE);
            canvas.drawArc(bounds, connecting ? -90 + 360 * progress : -90,
                    connecting ? 108 : 360 * (1 - progress), false, paint);
        }

        float icon = radius * 0.29f;
        paint.setStrokeWidth(side * 0.014f);
        paint.setColor(connected || connecting ? 0xFFF6EFFF : 0xFFD6C5EE);
        bounds.set(x - icon, y - icon, x + icon, y + icon);
        canvas.drawArc(bounds, -48, 276, false, paint);
        canvas.drawLine(x, y - icon * 1.22f, x, y + icon * 0.04f, paint);
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }
}
