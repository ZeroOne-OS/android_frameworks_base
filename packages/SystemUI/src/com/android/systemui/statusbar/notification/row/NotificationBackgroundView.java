/*
 * Copyright (C) 2014 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License
 */

package com.android.systemui.statusbar.notification.row;

import static com.android.systemui.Flags.lockscreenBlurForNotifications;
import static com.android.systemui.Flags.notificationRowTransparency;
import static com.android.systemui.util.ColorUtilKt.hexColorString;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;
import androidx.annotation.VisibleForTesting;

import com.android.internal.graphics.drawable.BackgroundBlurDrawable;
import com.android.internal.util.ContrastColorUtil;
import com.android.systemui.Dumpable;
import com.android.systemui.common.shared.colors.SurfaceEffectColors;
import com.android.systemui.res.R;
import com.android.systemui.statusbar.notification.shared.NotificationAddXOnHoverToDismiss;
import com.android.systemui.util.Assert;
import com.android.systemui.util.DrawableDumpKt;

import java.io.PrintWriter;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A view that can be used for both the dimmed and normal background of an notification.
 */
public class NotificationBackgroundView extends View implements Dumpable,
        ExpandableNotificationRow.DismissButtonTargetVisibilityListener {

    public static final String KEY_NOTIF_SHADE_STYLE = "zeroone_notif_shade_style";
    public static final int STYLE_M3_EXPRESSIVE = 0;
    public static final int STYLE_FROSTED_GLASS = 1;
    public static final int STYLE_HYPEROS_CLEAN = 2;
    public static final int STYLE_MONET_OUTLINE = 3;
    public static final int STYLE_LIQUID_ACRYLIC = 4;

    private static final Set<NotificationBackgroundView> sAttachedViews =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static int sNotifShadeStyle = STYLE_M3_EXPRESSIVE;
    private static boolean sStyleObserverRegistered = false;

    private static void ensureStyleObserver(Context context) {
        if (sStyleObserverRegistered) return;
        sStyleObserverRegistered = true;
        final Context appCtx = context.getApplicationContext();
        sNotifShadeStyle = readStyleSetting(appCtx);
        try {
            appCtx.getContentResolver().registerContentObserver(
                    Settings.Secure.getUriFor(KEY_NOTIF_SHADE_STYLE),
                    false,
                    new ContentObserver(new Handler(Looper.getMainLooper())) {
                        @Override
                        public void onChange(boolean selfChange) {
                            final int next = readStyleSetting(appCtx);
                            if (next != sNotifShadeStyle) {
                                sNotifShadeStyle = next;
                                for (NotificationBackgroundView v : sAttachedViews) {
                                    if (v != null) {
                                        v.onNotifShadeStyleChanged();
                                    }
                                }
                            }
                        }
                    },
                    UserHandle.USER_ALL);
        } catch (Exception ignored) {
            // Ignore in headless/unit test environments without ContentResolver backing
        }
    }

    private static int readStyleSetting(Context context) {
        try {
            int val = Settings.Secure.getIntForUser(
                    context.getContentResolver(),
                    KEY_NOTIF_SHADE_STYLE,
                    STYLE_M3_EXPRESSIVE,
                    UserHandle.USER_CURRENT);
            return (val >= STYLE_M3_EXPRESSIVE && val <= STYLE_LIQUID_ACRYLIC)
                    ? val : STYLE_M3_EXPRESSIVE;
        } catch (Exception ignored) {
            return STYLE_M3_EXPRESSIVE;
        }
    }

    private final boolean mDontModifyCorners;
    private Drawable mBackground;
    private int mClipTopAmount;
    private int mTopOverlap;
    private int mBottomOverlap;
    private int mClipBottomAmount;
    private int mTintColor;
    private int mRawTintColor;
    private final Paint mStyleBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mStyleBorderPath = new Path();
    private final RectF mStyleBorderRect = new RectF();
    private final Rect mStyleDrawBounds = new Rect();
    @Nullable private Shader mCachedBorderShader;
    private int mCachedBorderStyle = -1;
    private int mCachedBorderHeight = -1;
    private boolean mCachedBorderDark = false;
    @Nullable private Integer mRippleColor;
    private final float[] mCornerRadii = new float[8];
    private final float[] mFocusOverlayCornerRadii = new float[8];
    private float mFocusOverlayStroke = 0;
    private boolean mBottomIsRounded;
    private boolean mBottomAmountClips = true;
    private int mActualHeight = -1;
    private int mActualWidth = -1;
    private boolean mExpandAnimationRunning;
    private int mExpandAnimationWidth = -1;
    private int mExpandAnimationHeight = -1;
    private int mDrawableAlpha = 255;
    // The row's own alpha, times its group parent's: the blur region goes straight to
    // SurfaceFlinger and does not fade with the views above it; see setBlurAlphaScale
    private float mBlurAlphaScale = 1f;
    private final ColorStateList mLightColoredStatefulColors;
    private final ColorStateList mDarkColoredStatefulColors;
    private int mNormalColor;
    private final int convexR = 9;
    private final int concaveR = 22;
    private BackgroundBlurDrawable mBackgroundBlurDrawable;
    private int mCustomBlurRadiusPx = -1;
    // When true, the blur region is forced to alpha 0 (dropped from the aggregator) but kept around.
    private boolean mBlurRegionSuppressed;
    @VisibleForTesting
    protected View.OnAttachStateChangeListener mOnAttachStateChangeListener;

    // True only if the dismiss button is visible.
    private boolean mDrawDismissButtonCutout = false;
    private boolean mOnKeyguard = true;

    public NotificationBackgroundView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDontModifyCorners = getResources().getBoolean(R.bool.config_clipNotificationsToOutline);
        mLightColoredStatefulColors = getResources().getColorStateList(
                R.color.notification_state_color_light);
        mDarkColoredStatefulColors = getResources().getColorStateList(
                R.color.notification_state_color_dark);
        if (notificationRowTransparency()) {
            mNormalColor = SurfaceEffectColors.surfaceEffect1(getContext());
        } else  {
            mNormalColor = mContext.getColor(
                    com.android.internal.R.color.materialColorSurfaceContainerHigh);
        }
        mFocusOverlayStroke = getResources().getDimension(R.dimen.notification_focus_stroke_width);
        mStyleBorderPaint.setStyle(Paint.Style.STROKE);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ensureStyleObserver(getContext());
        sAttachedViews.add(this);
        onNotifShadeStyleChanged();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        sAttachedViews.remove(this);
    }

    private void onNotifShadeStyleChanged() {
        mCachedBorderStyle = -1;
        mCachedBorderShader = null;
        if (mBackground != null) {
            applyEffectiveTint(mRawTintColor != 0 ? mRawTintColor : mNormalColor);
        }
        invalidate();
    }

    private boolean isNightMode() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private int resolveStyledTint(int rawTint) {
        final int style = sNotifShadeStyle;
        if (style == STYLE_M3_EXPRESSIVE || rawTint == 0) {
            return rawTint;
        }
        final boolean dark = isNightMode();
        final int baseAlpha = Color.alpha(rawTint);
        final int targetAlpha;
        switch (style) {
            case STYLE_FROSTED_GLASS:
                targetAlpha = dark ? 182 : 206;
                break;
            case STYLE_HYPEROS_CLEAN:
                targetAlpha = dark ? 168 : 214;
                break;
            case STYLE_MONET_OUTLINE:
                targetAlpha = dark ? 142 : 188;
                break;
            case STYLE_LIQUID_ACRYLIC:
                // ColorOS 17 Living Flow: airy frosted acrylic allowing soft wallpaper tint bleed
                targetAlpha = dark ? 152 : 196;
                break;
            default:
                return rawTint;
        }
        final int effectiveAlpha = Math.min(baseAlpha, targetAlpha);
        return (rawTint & 0x00FFFFFF) | (effectiveAlpha << 24);
    }

    private void drawStyleBorder(Canvas canvas, Rect bounds) {
        final int style = sNotifShadeStyle;
        if (style != STYLE_FROSTED_GLASS && style != STYLE_MONET_OUTLINE
                && style != STYLE_LIQUID_ACRYLIC) {
            return;
        }
        if ((mBackground == null && !shouldDrawBlur())
                || bounds == null || bounds.width() <= 0 || bounds.height() <= 0
                || mDrawableAlpha <= 0) {
            return;
        }
        final float density = getResources().getDisplayMetrics().density;
        final float strokePx = (style == STYLE_FROSTED_GLASS ? 0.95f : 1.15f) * density;
        final float halfStroke = strokePx * 0.5f;
        final boolean dark = isNightMode();
        final int h = bounds.height();

        mStyleBorderPaint.setStrokeWidth(strokePx);
        if (style == STYLE_FROSTED_GLASS) {
            if (mCachedBorderStyle != style || mCachedBorderHeight != h
                    || mCachedBorderDark != dark || mCachedBorderShader == null) {
                final int topColor = dark ? 0x4CFFFFFF : 0xDCFFFFFF;
                final int bottomColor = dark ? 0x14FFFFFF : 0x18000000;
                mCachedBorderShader = new LinearGradient(
                        0f, bounds.top, 0f, bounds.bottom,
                        topColor, bottomColor, Shader.TileMode.CLAMP);
                mCachedBorderStyle = style;
                mCachedBorderHeight = h;
                mCachedBorderDark = dark;
            }
            mStyleBorderPaint.setShader(mCachedBorderShader);
            mStyleBorderPaint.setColor(Color.WHITE);
        } else if (style == STYLE_LIQUID_ACRYLIC) {
            // ColorOS 17 Contour Glow: 3-stop luminous specular rim (bright top, airy mid, soft bottom glow)
            if (mCachedBorderStyle != style || mCachedBorderHeight != h
                    || mCachedBorderDark != dark || mCachedBorderShader == null) {
                final int[] colors = dark
                        ? new int[] { 0x7AFFFFFF, 0x20FFFFFF, 0x48FFFFFF }
                        : new int[] { 0xF4FFFFFF, 0x4AFFFFFF, 0x8AFFFFFF };
                final float[] stops = new float[] { 0f, 0.52f, 1f };
                mCachedBorderShader = new LinearGradient(
                        0f, bounds.top, 0f, bounds.bottom,
                        colors, stops, Shader.TileMode.CLAMP);
                mCachedBorderStyle = style;
                mCachedBorderHeight = h;
                mCachedBorderDark = dark;
            }
            mStyleBorderPaint.setShader(mCachedBorderShader);
            mStyleBorderPaint.setColor(Color.WHITE);
        } else {
            mStyleBorderPaint.setShader(null);
            final int accent = mContext.getColor(
                    com.android.internal.R.color.materialColorPrimary);
            final int alpha = dark ? 148 : 122;
            mStyleBorderPaint.setColor((accent & 0x00FFFFFF) | (alpha << 24));
        }
        mStyleBorderPaint.setAlpha(
                Math.round(Color.alpha(mStyleBorderPaint.getColor()) * (mDrawableAlpha / 255f)));

        mStyleBorderRect.set(
                bounds.left + halfStroke,
                bounds.top + halfStroke,
                bounds.right - halfStroke,
                bounds.bottom - halfStroke);
        mStyleBorderPath.reset();
        mStyleBorderPath.addRoundRect(mStyleBorderRect, mCornerRadii, Path.Direction.CW);
        canvas.drawPath(mStyleBorderPath, mStyleBorderPaint);
    }

    @Override
    public void onTargetVisibilityChanged(boolean targetVisible) {
        if (NotificationAddXOnHoverToDismiss.isUnexpectedlyInLegacyMode()) {
            return;
        }

        if (mDrawDismissButtonCutout != targetVisible) {
            mDrawDismissButtonCutout = targetVisible;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float clipTop = Math.max(mClipTopAmount, mTopOverlap);
        int clipBottomAmount = Math.max(mClipBottomAmount, mBottomOverlap);
        if (clipTop + clipBottomAmount < getActualHeight() || mExpandAnimationRunning) {
            canvas.save();
            if (!mExpandAnimationRunning) {
                canvas.clipRect(0, clipTop, getWidth(),
                        getActualHeight() - clipBottomAmount);
            }

            if (!NotificationAddXOnHoverToDismiss.isEnabled()) {
                // A suppressed blur drawable is kept alive at alpha 0 and would
                // replace the solid fill, so the row draws fully transparent.
                if (shouldDrawBlur()) {
                    draw(canvas, mBackgroundBlurDrawable);
                } else {
                    draw(canvas, mBackground);
                }
                if ((mBackground != null || shouldDrawBlur())
                        && (sNotifShadeStyle == STYLE_FROSTED_GLASS
                                || sNotifShadeStyle == STYLE_MONET_OUTLINE)) {
                    computeLegacyDrawBounds(mStyleDrawBounds);
                    drawStyleBorder(canvas, mStyleDrawBounds);
                }
                canvas.restore();
                return;
            }

            Rect backgroundBounds = null;
            if (mBackground != null || mBackgroundBlurDrawable != null
                    || mDrawDismissButtonCutout) {
                backgroundBounds = calculateBackgroundBounds();
            }

            if (mDrawDismissButtonCutout) {
                canvas.clipPath(calculateDismissButtonCutoutPath(backgroundBounds));
            }
            if (shouldDrawBlur()) {
                mBackgroundBlurDrawable.setBounds(backgroundBounds);
                mBackgroundBlurDrawable.draw(canvas);
            } else if (mBackground != null) {
                mBackground.setBounds(backgroundBounds);
                mBackground.draw(canvas);
            }
            if (backgroundBounds != null && (mBackground != null || shouldDrawBlur())) {
                drawStyleBorder(canvas, backgroundBounds);
            }

            canvas.restore();
        }
    }

    private Path calculateDismissButtonCutoutPath(Rect backgroundBounds) {
        // TODO(b/365585705): Adapt to RTL after the UX design is finalized.

        NotificationAddXOnHoverToDismiss.isUnexpectedlyInLegacyMode();

        Path path = new Path();

        final int left = backgroundBounds.left;
        final int right = backgroundBounds.right;
        final int top = backgroundBounds.top;
        final int bottom = backgroundBounds.bottom;

        // Generate the path clockwise from the left-top corner.
        path.moveTo(left, top);
        path.lineTo(right - 2 * convexR - concaveR, top);
        path.quadTo(right - convexR - concaveR, top, right - convexR - concaveR,
                top + convexR);
        path.quadTo(right - convexR - concaveR, top + convexR + concaveR, right - convexR,
                top + convexR + concaveR);
        path.quadTo(right, top + convexR + concaveR, right, top + 2 * convexR + concaveR);
        path.lineTo(right, bottom);
        path.lineTo(left, bottom);
        path.lineTo(left, top);

        return path;
    }

    private Rect calculateBackgroundBounds() {
        NotificationAddXOnHoverToDismiss.isUnexpectedlyInLegacyMode();

        int top = 0;
        int bottom = getActualHeight();
        if (mBottomIsRounded
                && mBottomAmountClips
                && !mExpandAnimationRunning) {
            bottom -= Math.max(mClipBottomAmount, mBottomOverlap);
        }
        final boolean alignedToRight = isAlignedToRight();
        final int width = getWidth();
        final int actualWidth = getActualWidth();

        int left = alignedToRight ? width - actualWidth : 0;
        int right = alignedToRight ? width : actualWidth;

        if (mExpandAnimationRunning) {
            // Horizontally center this background view inside of the container
            left = (int) ((width - actualWidth) / 2.0f);
            right = (int) (left + actualWidth);
        }

        return new Rect(left, top, right, bottom);
    }

    /**
     * @return Whether the background view should be right-aligned. This only matters if the
     * actualWidth is different than the full (measured) width. In other words, this is used to
     * define the short-shelf alignment.
     */
    protected boolean isAlignedToRight() {
        return isLayoutRtl();
    }

    private void computeLegacyDrawBounds(Rect out) {
        int top = 0;
        int bottom = getActualHeight();
        if (mBottomIsRounded
                && mBottomAmountClips
                && !mExpandAnimationRunning) {
            bottom -= Math.max(mClipBottomAmount, mBottomOverlap);
        }
        final boolean alignedToRight = isAlignedToRight();
        final int width = getWidth();
        final int actualWidth = getActualWidth();
        int left = alignedToRight ? width - actualWidth : 0;
        int right = alignedToRight ? width : actualWidth;
        if (mExpandAnimationRunning) {
            left = (int) ((width - actualWidth) / 2.0f);
            right = (int) (left + actualWidth);
        }
        out.set(left, top, right, bottom);
    }

    private void draw(Canvas canvas, Drawable drawable) {
        NotificationAddXOnHoverToDismiss.assertInLegacyMode();

        if (drawable != null) {
            int top = 0;
            int bottom = getActualHeight();
            if (mBottomIsRounded
                    && mBottomAmountClips
                    && !mExpandAnimationRunning) {
                bottom -= Math.max(mClipBottomAmount, mBottomOverlap);
            }

            final boolean alignedToRight = isAlignedToRight();
            final int width = getWidth();
            final int actualWidth = getActualWidth();

            int left = alignedToRight ? width - actualWidth : 0;
            int right = alignedToRight ? width : actualWidth;

            if (mExpandAnimationRunning) {
                // Horizontally center this background view inside of the container
                left = (int) ((width - actualWidth) / 2.0f);
                right = (int) (left + actualWidth);
            }
            drawable.setBounds(left, top, right, bottom);
            drawable.draw(canvas);
        }
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return super.verifyDrawable(who) || who == mBackground;
    }

    @Override
    protected void drawableStateChanged() {
        setState(getDrawableState());
    }

    @Override
    public void drawableHotspotChanged(float x, float y) {
        if (mBackground != null) {
            mBackground.setHotspot(x, y);
        }
    }

    /**
     * Update the view on whether the device is currently on the keyguard.
     */
    public void setOnKeyguard(boolean onKeyguard) {
        if (onKeyguard == mOnKeyguard) {
            return;
        }

        // TODO: (b/445495701) - Determine why this value is opposite of expected, then use in #draw
        // to restrict the blurred background to the keyguard only.
        mOnKeyguard = onKeyguard;
    }

    /**
     * Stateful colors are colors that will overlay on the notification original color when one of
     * hover states, pressed states or other similar states is activated.
     */
    private void setStatefulColors() {
        Drawable statefulLayer = getStatefulBackgroundLayer();
        if (statefulLayer == null) {
            return;
        }
        if (mTintColor != mNormalColor) {
            ColorStateList newColor = ContrastColorUtil.isColorDark(mTintColor)
                    ? mDarkColoredStatefulColors : mLightColoredStatefulColors;
            ((GradientDrawable) statefulLayer.mutate()).setColor(newColor);
        }
    }

    /**
     * Sets a background drawable. As we need to change our bounds independently of layout, we need
     * the notion of a background independently of the regular View background..
     */
    public void setCustomBackground(Drawable background) {
        if (mBackground != null) {
            mBackground.setCallback(null);
            unscheduleDrawable(mBackground);
        }
        mBackground = background;
        mRippleColor = null;
        mBackground.mutate();
        if (mBackground != null) {
            mBackground.setCallback(this);
            setTint(mTintColor);
        }
        if (mBackground instanceof RippleDrawable) {
            ((RippleDrawable) mBackground).setForceSoftware(true);
        }
        updateBackgroundRadii();
        invalidate();
    }

    public void setCustomBackground(int drawableResId) {
        final Drawable d = mContext.getDrawable(drawableResId);
        setCustomBackground(d);
    }

    /**
     * Update whether this view should allow a blurred background or not.
     *
     * @param enabled - If true, queues creation of a {BackgroundBlurDrawable}. If false, removes
     *     any reference to a blurred drawable.
     */
    @UiThread
    public void setBlurBackgroundEnabled(boolean enabled) {
        if (!lockscreenBlurForNotifications() && !HeadsUpBlurSetting.isEnabled()
                && mBackgroundBlurDrawable == null) {
            return;
        }
        // Async row inflation runs onFinishInflate off the main thread before the view has a
        // ViewRootImpl. Creating or tearing down a BackgroundBlurDrawable is UI-thread work, so
        // only assert once we are attached or already holding a drawable.
        if (isAttachedToWindow() || mBackgroundBlurDrawable != null) {
            Assert.isMainThread();
        }

        if (enabled && mBackgroundBlurDrawable == null) {
            if (mOnAttachStateChangeListener != null) {
                removeOnAttachStateChangeListener(mOnAttachStateChangeListener);
            }
            mOnAttachStateChangeListener =
                    new OnAttachStateChangeListener() {
                        @Override
                        public void onViewAttachedToWindow(View view) {
                            Assert.isMainThread();
                            if (mBackgroundBlurDrawable == null) {
                                mBackgroundBlurDrawable =
                                        view.getViewRootImpl().createBackgroundBlurDrawable();
                                mBackgroundBlurDrawable.setBlurRadius(effectiveBlurRadiusPx());
                                mBackgroundBlurDrawable.setXfermode(null);
                                mBackgroundBlurDrawable.setCallback(
                                        NotificationBackgroundView.this);
                                mBackgroundBlurDrawable.setColor(
                                        mTintColor != 0 ? mTintColor : mNormalColor);
                                mBackgroundBlurDrawable.setAlpha(blurAlpha());

                                updateBackgroundRadii();
                                invalidate();
                            }
                            NotificationBackgroundView.this.removeOnAttachStateChangeListener(this);
                            mOnAttachStateChangeListener = null;
                        }

                        @Override
                        public void onViewDetachedFromWindow(View view) {}
                    };
            addOnAttachStateChangeListener(mOnAttachStateChangeListener);

            if (isAttachedToWindow()) {
                mOnAttachStateChangeListener.onViewAttachedToWindow(this);
            }
        } else if (!enabled) {
            if (mOnAttachStateChangeListener != null) {
                removeOnAttachStateChangeListener(mOnAttachStateChangeListener);
                mOnAttachStateChangeListener = null;
            }
            if (mBackgroundBlurDrawable != null) {
                mBackgroundBlurDrawable.setCallback(null);
            }
            mBackgroundBlurDrawable = null;
        }
    }

    public Drawable getBaseBackgroundLayer() {
        return ((LayerDrawable) mBackground).getDrawable(0);
    }

    private Drawable getStatefulBackgroundLayer() {
        return ((LayerDrawable) mBackground).getDrawable(1);
    }

    public void setTint(int tintColor) {
        mRawTintColor = tintColor;
        applyEffectiveTint(tintColor);
    }

    private void applyEffectiveTint(int rawTintColor) {
        final int effectiveTint = resolveStyledTint(rawTintColor);
        Drawable baseLayer = getBaseBackgroundLayer();
        if (notificationRowTransparency()) {
            ((GradientDrawable) baseLayer.mutate()).setColor(effectiveTint);
        } else {
            baseLayer.mutate().setTintMode(PorterDuff.Mode.SRC_ATOP);
            baseLayer.setTint(effectiveTint);
        }
        if (mBackgroundBlurDrawable != null) {
            mBackgroundBlurDrawable.setColor(effectiveTint);
        }
        mTintColor = effectiveTint;
        setStatefulColors();
        invalidate();
    }

    public void setActualHeight(int actualHeight) {
        if (mExpandAnimationRunning) {
            return;
        }
        mActualHeight = actualHeight;
        invalidate();
    }

    private int getActualHeight() {
        if (mExpandAnimationRunning && mExpandAnimationHeight > -1) {
            return mExpandAnimationHeight;
        } else if (mActualHeight > -1) {
            return mActualHeight;
        }
        return getHeight();
    }

    public void setActualWidth(int actualWidth) {
        mActualWidth = actualWidth;
    }

    private int getActualWidth() {
        if (mExpandAnimationRunning && mExpandAnimationWidth > -1) {
            return mExpandAnimationWidth;
        } else if (mActualWidth > -1) {
            return mActualWidth;
        }
        return getWidth();
    }

    public void setClipTopAmount(int clipTopAmount) {
        mClipTopAmount = clipTopAmount;
        invalidate();
    }

    /**
     * Sets the overlap on the top of the view with other views. As a result we should clip the
     * background and content such that no overlap is visible anymore.
     * This is related to setClipTopAmount, however it is a separate way to clip which is usually
     * then combined with the clipTopAmount to take the maximum.
     */
    public void setTopOverlap(int topOverlap) {
        mTopOverlap = topOverlap;
        invalidate();
    }

    /**
     * Sets the overlap on the bottom of the view with other views. As a result we should clip the
     * background and content such that no overlap is visible anymore.
     * This is related to setClipBottomAmount, however it is a separate way to clip which is usually
     * then combined with the clipBottomAmount to take the maximum.
     */
    public void setBottomOverlap(int bottomOverlap) {
        mBottomOverlap = bottomOverlap;
        invalidate();
    }

    public void setClipBottomAmount(int clipBottomAmount) {
        mClipBottomAmount = clipBottomAmount;
        invalidate();
    }

    @Override
    public boolean hasOverlappingRendering() {

        // Prevents this view from creating a layer when alpha is animating.
        return false;
    }

    public void setState(int[] drawableState) {
        if (mBackground != null && mBackground.isStateful()) {
            mBackground.setState(drawableState);
        }
    }

    public void setRippleColor(int color) {
        if (mBackground instanceof RippleDrawable) {
            RippleDrawable ripple = (RippleDrawable) mBackground;
            ripple.setColor(ColorStateList.valueOf(color));
            mRippleColor = color;
        } else {
            mRippleColor = null;
        }
    }

    public void setDrawableAlpha(int drawableAlpha) {
        mDrawableAlpha = drawableAlpha;
        if (mExpandAnimationRunning) {
            return;
        }
        mBackground.setAlpha(drawableAlpha);
        if (mBackgroundBlurDrawable != null) {
            mBackgroundBlurDrawable.setAlpha(blurAlpha());
        }
    }

    private int effectiveBlurRadiusPx() {
        if (mCustomBlurRadiusPx >= 0) {
            return mCustomBlurRadiusPx;
        }
        return getResources().getDimensionPixelSize(R.dimen.notification_background_blur_radius);
    }

    /** Overrides this background's blur radius in pixels, or -1 to restore the default dimen. */
    public void setBlurRadiusPx(int radiusPx) {
        if (mCustomBlurRadiusPx == radiusPx) {
            return;
        }
        mCustomBlurRadiusPx = radiusPx;
        if (mBackgroundBlurDrawable != null) {
            mBackgroundBlurDrawable.setBlurRadius(effectiveBlurRadiusPx());
            invalidate();
        }
    }

    private int blurAlpha() {
        return mBlurRegionSuppressed ? 0 : Math.round(mDrawableAlpha * mBlurAlphaScale);
    }

    /**
     * Fades the blur region with the row. A row fades by its view alpha (the shade opening and
     * closing, a swipe, a heads-up going away), which the region ignores: without this a row
     * still transparent showed as a dark blurred pill, and one swiped away left its blur behind.
     * At 0 the region is dropped.
     */
    public void setBlurAlphaScale(float scale) {
        scale = Math.max(0f, Math.min(1f, scale));
        if (mBlurAlphaScale == scale) {
            return;
        }
        mBlurAlphaScale = scale;
        if (mBackgroundBlurDrawable != null && !mExpandAnimationRunning) {
            mBackgroundBlurDrawable.setAlpha(blurAlpha());
            invalidate();
        }
    }

    /** Drops the blur region without tearing down the drawable; blur regions ignore ancestor alpha. */
    public void setBlurRegionSuppressed(boolean suppressed) {
        if (mBlurRegionSuppressed == suppressed) {
            return;
        }
        mBlurRegionSuppressed = suppressed;
        if (mBackgroundBlurDrawable != null) {
            mBackgroundBlurDrawable.setAlpha(blurAlpha());
            invalidate();
        }
    }

    /**
     * Sets the current top and bottom radius for this background.
     */
    public void setRadius(float topRoundness, float bottomRoundness) {
        if (topRoundness == mCornerRadii[0] && bottomRoundness == mCornerRadii[4]) {
            return;
        }
        mBottomIsRounded = bottomRoundness != 0.0f;
        mCornerRadii[0] = topRoundness;
        mCornerRadii[1] = topRoundness;
        mCornerRadii[2] = topRoundness;
        mCornerRadii[3] = topRoundness;
        mCornerRadii[4] = bottomRoundness;
        mCornerRadii[5] = bottomRoundness;
        mCornerRadii[6] = bottomRoundness;
        mCornerRadii[7] = bottomRoundness;
        updateBackgroundRadii();
    }

    public void setBottomAmountClips(boolean clips) {
        if (clips != mBottomAmountClips) {
            mBottomAmountClips = clips;
            invalidate();
        }
    }

    @VisibleForTesting
    protected boolean isBlurEnabled() {
        return mBackgroundBlurDrawable != null;
    }

    /** Blur regions ignore ancestor alpha, so a suppressed one must not replace the fill. */
    private boolean shouldDrawBlur() {
        return mBackgroundBlurDrawable != null && !mBlurRegionSuppressed;
    }

    private void updateBackgroundRadii() {
        if (mDontModifyCorners) {
            return;
        }
        if (mBackground instanceof LayerDrawable layerDrawable) {
            int numberOfLayers = layerDrawable.getNumberOfLayers();
            for (int i = 0; i < numberOfLayers; i++) {
                GradientDrawable gradientDrawable = (GradientDrawable) layerDrawable.getDrawable(i);
                gradientDrawable.setCornerRadii(mCornerRadii);
            }
            updateFocusOverlayRadii(layerDrawable);
        }
        if (mBackgroundBlurDrawable != null) {
            mBackgroundBlurDrawable.setCornerRadius(mCornerRadii[0], mCornerRadii[1],
                    mCornerRadii[2], mCornerRadii[3], mCornerRadii[4], mCornerRadii[5],
                    mCornerRadii[6], mCornerRadii[7]);
        }
    }

    private void updateFocusOverlayRadii(LayerDrawable background) {
        GradientDrawable overlay =
                (GradientDrawable) background.findDrawableByLayerId(
                        R.id.notification_focus_overlay);
        if (overlay == null) {
            return;
        }
        for (int i = 0; i < mCornerRadii.length; i++) {
            // in theory subtracting mFocusOverlayStroke/2 should be enough but notification
            // background is still peeking a bit from below - probably due to antialiasing or
            // overlay uneven scaling. So let's subtract full mFocusOverlayStroke to make sure the
            // radius is a bit smaller and covers background corners fully
            mFocusOverlayCornerRadii[i] = Math.max(0, mCornerRadii[i] - mFocusOverlayStroke);
        }
        overlay.setCornerRadii(mFocusOverlayCornerRadii);
    }

    /** Set the current expand animation size. */
    public void setExpandAnimationSize(int width, int height) {
        mExpandAnimationHeight = height;
        mExpandAnimationWidth = width;
        invalidate();
    }

    public void setExpandAnimationRunning(boolean running) {
        mExpandAnimationRunning = running;
        if (mBackground instanceof LayerDrawable) {
            GradientDrawable gradientDrawable =
                    (GradientDrawable) ((LayerDrawable) mBackground).getDrawable(0);
            // Speed optimization: disable AA if transfer mode is not SRC_OVER. AA is not easy to
            // spot during animation anyways.
            gradientDrawable.setAntiAlias(!running);
        }
        if (!mExpandAnimationRunning) {
            setDrawableAlpha(mDrawableAlpha);
        }
        invalidate();
    }

    @Override
    public void dump(PrintWriter pw, @NonNull String[] args) {
        pw.println("mDontModifyCorners: " + mDontModifyCorners);
        pw.println("mClipTopAmount: " + mClipTopAmount);
        pw.println("mClipBottomAmount: " + mClipBottomAmount);
        pw.println("mTopOverlap: " + mTopOverlap);
        pw.println("mBottomOverlap: " + mBottomOverlap);
        pw.println("mCornerRadii: " + Arrays.toString(mCornerRadii));
        pw.println("mBottomIsRounded: " + mBottomIsRounded);
        pw.println("mBottomAmountClips: " + mBottomAmountClips);
        pw.println("mActualWidth: " + mActualWidth);
        pw.println("mActualHeight: " + mActualHeight);
        pw.println("mTintColor: " + hexColorString(mTintColor));
        pw.println("mRippleColor: " + hexColorString(mRippleColor));
        pw.println("mBackground: " + DrawableDumpKt.dumpToString(mBackground));
        pw.println("mBackgroundBlurDrawable: "
                + DrawableDumpKt.dumpToString(mBackgroundBlurDrawable));
    }

    /** create a concise dump of this view's colors */
    public String toDumpString() {
        return "<NotificationBackgroundView"
                + " tintColor=" + hexColorString(mTintColor)
                + " rippleColor=" + hexColorString(mRippleColor)
                + " bgColor=" + DrawableDumpKt.getSolidColor(mBackground)
                + " blurEnabled=" + (mBackgroundBlurDrawable != null)
                + ">";

    }
}
