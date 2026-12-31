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

import java.util.WeakHashMap;
import java.util.Set;
import java.util.Collections;
import android.provider.Settings;
import android.os.UserHandle;
import android.os.Looper;
import android.os.Handler;
import android.graphics.Shader;
import android.graphics.RectF;
import android.graphics.Paint;
import android.graphics.LinearGradient;
import android.graphics.Color;
import android.content.res.Configuration;
import android.database.ContentObserver;
import static com.android.systemui.util.ColorUtilKt.hexColorString;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.android.internal.graphics.drawable.BackgroundBlurDrawable;
import com.android.internal.util.ContrastColorUtil;
import com.android.systemui.Dumpable;
import com.android.systemui.common.shared.colors.SurfaceEffectColors;
import com.android.systemui.res.R;
import com.android.systemui.statusbar.notification.shared.AlphaPropagationHelper;
import com.android.systemui.statusbar.notification.shared.ParentAlphaListener;
import com.android.systemui.statusbar.notification.shared.NotificationAddXOnHoverToDismiss;
import com.android.systemui.util.DrawableDumpKt;

import com.google.android.material.focus.FocusRingDrawable;

import java.io.PrintWriter;
import java.util.Arrays;
import java.util.Objects;

/**
 * A view that can be used for both the dimmed and normal background of an notification.
 */
public class NotificationBackgroundView extends View implements Dumpable,
        ExpandableNotificationRow.DismissButtonTargetVisibilityListener, ParentAlphaListener {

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
    private boolean mBottomIsRounded;
    private boolean mBottomAmountClips = true;
    private int mActualHeight = -1;
    private int mActualWidth = -1;
    private boolean mExpandAnimationRunning;
    private int mExpandAnimationWidth = -1;
    private int mExpandAnimationHeight = -1;
    private int mDrawableAlpha = 255;
    private final ColorStateList mLightColoredStatefulColors;
    private final ColorStateList mDarkColoredStatefulColors;
    private int mNormalColor;
    private final int convexR = 9;
    private final int concaveR = 22;

    // True only if the dismiss button is visible.
    private boolean mDrawDismissButtonCutout = false;

    // For rendering lockscreen notification blur
    private final int mBlurRadius;
    private int mCustomBlurRadiusPx = -1;
    private BackgroundBlurDrawable mBlurDrawable;
    private boolean mShouldBlurBehind;
    // The part of this view that is there while the row grows in or shrinks away, null otherwise.
    @Nullable private Rect mBlurClip;
    private boolean mFocused;
    private int mBlurDrawableAlpha = 255;
    private final AlphaPropagationHelper mAlphaPropagationHelper = new AlphaPropagationHelper(
            combinedAlpha -> {
                mBlurDrawableAlpha = (int) (255 * combinedAlpha);

                if (mBlurDrawable != null) {
                    boolean needsToRefresh = mBlurDrawableAlpha > 0
                            && mBlurDrawable.getAlpha() == 0;

                    mBlurDrawable.setAlpha(mBlurDrawableAlpha);

                    // Force invalidate so that BackgroundBlurDrawable can get its dummy
                    // RenderNode to redraw and then trigger its internal position update
                    // listener to get the render node bounds to send to SF. Without this,
                    // the position update listener stops listening when alpha is set to 0.
                    // Without any redraw that involves a position update, the internal bounds
                    // don't get updated.
                    if (needsToRefresh) {
                        invalidate();
                    }
                }
            });

    public NotificationBackgroundView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDontModifyCorners = getResources().getBoolean(R.bool.config_clipNotificationsToOutline);
        mLightColoredStatefulColors = getResources().getColorStateList(
                R.color.notification_state_color_light);
        mDarkColoredStatefulColors = getResources().getColorStateList(
                R.color.notification_state_color_dark);
        mNormalColor = SurfaceEffectColors.surfaceEffect1(getContext());
        mBlurRadius = getResources().getDimensionPixelSize(
                R.dimen.notification_background_blur_radius);
        mStyleBorderPaint.setStyle(Paint.Style.STROKE);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();

        createBlurDrawableIfNull();
        updateBlurDrawableVisibility();

        ensureStyleObserver(getContext());
        sAttachedViews.add(this);
        onNotifShadeStyleChanged();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mBlurDrawable != null) {
            // Setting the blur drawable to invisible so that BackgroundBlurDrawable.Aggregator
            // stops holding a reference to this drawable in order to be garbage collected.
            mBlurDrawable.setVisible(false /* visible */, false /* restart */);
        }
        mBlurDrawable = null;
        sAttachedViews.remove(this);

        super.onDetachedFromWindow();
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
        if (mBackground == null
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
                if (mBackground != null) {
                    Rect bounds = calculateBackgroundBoundsInLegacyMode();
                    if (mBlurDrawable != null && mShouldBlurBehind) {
                        setBlurDrawableBounds(bounds);
                        updateBlurDrawableCornerRadii();
                        mBlurDrawable.draw(canvas);
                    }

                    mBackground.setBounds(bounds);
                    mBackground.draw(canvas);
                    drawStyleBorder(canvas, bounds);
                }
                canvas.restore();
                return;
            }

            Rect backgroundBounds = null;
            if (mBackground != null || mDrawDismissButtonCutout) {
                backgroundBounds = calculateBackgroundBounds();
            }

            if (mDrawDismissButtonCutout) {
                canvas.clipPath(calculateDismissButtonCutoutPath(backgroundBounds));
            }
            if (mBlurDrawable != null && mShouldBlurBehind) {
                setBlurDrawableBounds(backgroundBounds);
                updateBlurDrawableCornerRadii();
                mBlurDrawable.draw(canvas);
            }
            if (mBackground != null) {
                mBackground.setBounds(backgroundBounds);
                mBackground.draw(canvas);
                drawStyleBorder(canvas, backgroundBounds);
            }

            canvas.restore();
        }
    }

    @Override
    public void onParentAlphaChanged(float alpha) {
        mAlphaPropagationHelper.setParentAlpha(alpha);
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

    private Rect calculateBackgroundBoundsInLegacyMode() {
        NotificationAddXOnHoverToDismiss.assertInLegacyMode();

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

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return super.verifyDrawable(who) || who == mBackground;
    }

    @Override
    protected void drawableStateChanged() {
        setState(getDrawableState());
        // Force a redraw to clear the focus ring when focus is lost.
        invalidate();
    }

    @Override
    public void drawableHotspotChanged(float x, float y) {
        if (mBackground != null) {
            mBackground.setHotspot(x, y);
        }
    }

    public void setShouldBlurBehind(boolean shouldBlurBehind) {
        if (mShouldBlurBehind == shouldBlurBehind) {
            return;
        }

        mShouldBlurBehind = shouldBlurBehind;

        if (isAttachedToWindow()) {
            createBlurDrawableIfNull();
            updateBlurDrawableVisibility();
        }
    }

    /**
     * Keeps the blur inside {@code clip} while the row animates in or out, or lets it fill the
     * background again with null. SurfaceFlinger draws the blur, so clipping the canvas to the
     * outline of the row leaves it at its full size.
     */
    public void setBlurClip(@Nullable Rect clip) {
        if (Objects.equals(mBlurClip, clip)) {
            return;
        }
        mBlurClip = clip == null ? null : new Rect(clip);
        if (mShouldBlurBehind) {
            invalidate();
        }
    }

    private void setBlurDrawableBounds(Rect background) {
        int left = background.left;
        int top = background.top;
        int right = background.right;
        int bottom = background.bottom;
        if (mBlurClip != null) {
            left = Math.max(left, mBlurClip.left);
            top = Math.max(top, mBlurClip.top);
            right = Math.max(left, Math.min(right, mBlurClip.right));
            bottom = Math.max(top, Math.min(bottom, mBlurClip.bottom));
        }
        mBlurDrawable.setBounds(left, top, right, bottom);
    }

    private int effectiveBlurRadiusPx() {
        return mCustomBlurRadiusPx >= 0 ? mCustomBlurRadiusPx : mBlurRadius;
    }

    /** Overrides this background's blur radius in pixels, or -1 to restore the default dimen. */
    public void setBlurRadiusPx(int radiusPx) {
        if (mCustomBlurRadiusPx == radiusPx) {
            return;
        }
        mCustomBlurRadiusPx = radiusPx;
        if (mBlurDrawable != null) {
            mBlurDrawable.setBlurRadius(effectiveBlurRadiusPx());
            invalidate();
        }
    }

    private void createBlurDrawableIfNull() {
        if (mShouldBlurBehind && mBlurDrawable == null) {
            mBlurDrawable = getViewRootImpl().createBackgroundBlurDrawable();
            mBlurDrawable.setBlurRadius(effectiveBlurRadiusPx());
            mBlurDrawable.setXfermode(null);
            updateBackgroundRadii();
            mBlurDrawable.setVisible(false, false);
            mBlurDrawable.setAlpha(mBlurDrawableAlpha);
        }
    }

    private void updateBlurDrawableVisibility() {
        if (mBlurDrawable != null) {
            // If we don't need to render blur, making the drawable invisible will stop ViewRootImpl
            // from dispatching its bounds to SF.
            mBlurDrawable.setVisible(mShouldBlurBehind, false);
            if (!mShouldBlurBehind) {
                mBlurDrawable.setBounds(0, 0, 0, 0);
            } else {
                // TODO(b/549753760): Best thing we can do right now to fetch the blur drawable
                // bounds to send to SF when it becomes visible. BackgroundBlurDrawble stops
                // tracking its position when it's made invisible. We should change that logic in
                // the future to continue tracking, while only dispatching when it's visible, but
                // for now this is the best we can do.
                invalidate();
            }
        }
    }

    private void updateFocusRingAppearanceIfFocused(@Nullable FocusRingDrawable focusRingDrawable) {
        if (focusRingDrawable != null && mFocused) {
            focusRingDrawable.updateFocusRingShapeAppearanceFromWrappedDrawable();
        }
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

    public Drawable getBaseBackgroundLayer() {
        return ((LayerDrawable) mBackground).getDrawable(0);
    }

    private Drawable getStatefulBackgroundLayer() {
        Drawable layer = ((LayerDrawable) mBackground).getDrawable(1);
        if (layer instanceof DrawableWrapper wrapper) {
            return wrapper.getDrawable();
        }
        return layer;
    }

    public void setTint(int tintColor) {
        mRawTintColor = tintColor;
        applyEffectiveTint(tintColor);
    }

    private void applyEffectiveTint(int rawTintColor) {
        final int tintColor = resolveStyledTint(rawTintColor);
        Drawable baseLayer = getBaseBackgroundLayer();
        ((GradientDrawable) baseLayer.mutate()).setColor(tintColor);
        mTintColor = tintColor;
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

    private boolean isFocused(int[] drawableState) {
        if (drawableState != null) {
            for (int state : drawableState) {
                if (state == android.R.attr.state_focused) {
                    return true;
                }
            }
        }
        return false;
    }

    public void setState(int[] drawableState) {
        if (mBackground != null && mBackground.isStateful()) {
            mBackground.setState(drawableState);
        }
        boolean focused = isFocused(drawableState);
        if (mFocused != focused) {
            mFocused = focused;
            updateFocusRingAppearanceIfFocused(FocusRingDrawable.find(mBackground));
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
        mAlphaPropagationHelper.setSelfAlpha(drawableAlpha / 255.0f);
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
        return mBlurDrawable != null;
    }

    private void updateBackgroundRadii() {
        if (mDontModifyCorners) {
            return;
        }
        if (mBackground instanceof LayerDrawable layerDrawable) {
            int numberOfLayers = layerDrawable.getNumberOfLayers();
            for (int i = 0; i < numberOfLayers; i++) {
                Drawable layer = layerDrawable.getDrawable(i);
                Drawable drawable =
                        layer instanceof DrawableWrapper
                                ? ((DrawableWrapper) layer).getDrawable()
                                : layer;
                if (drawable instanceof GradientDrawable gradient) {
                    gradient.setCornerRadii(mCornerRadii);
                    if (layer instanceof FocusRingDrawable focusRingDrawable) {
                        updateFocusRingAppearanceIfFocused(focusRingDrawable);
                    }
                }
            }
        }
        updateBlurDrawableCornerRadii();
    }

    private void updateBlurDrawableCornerRadii() {
        if (mBlurDrawable != null && mShouldBlurBehind) {
            mBlurDrawable.setCornerRadius(mCornerRadii[0], mCornerRadii[1],
                    mCornerRadii[2], mCornerRadii[3], mCornerRadii[4], mCornerRadii[5],
                    mCornerRadii[6], mCornerRadii[7]);
        }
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
        pw.println("mBlurDrawable: " + DrawableDumpKt.dumpToString(mBlurDrawable));
    }

    /** create a concise dump of this view's colors */
    public String toDumpString() {
        return "<NotificationBackgroundView"
                + " tintColor=" + hexColorString(mTintColor)
                + " rippleColor=" + hexColorString(mRippleColor)
                + " bgColor=" + DrawableDumpKt.getSolidColor(mBackground)
                + " blurEnabled=" + (mBlurDrawable != null)
                + ">";

    }
}
