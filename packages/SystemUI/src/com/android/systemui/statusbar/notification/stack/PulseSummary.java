/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.notification.stack;

import static android.util.TypedValue.COMPLEX_UNIT_DIP;
import static android.util.TypedValue.COMPLEX_UNIT_SP;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.Notification;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.View;

import com.android.internal.statusbar.StatusBarIcon;
import com.android.systemui.statusbar.StatusBarIconView;
import com.android.systemui.statusbar.notification.icon.IconPack;
import com.android.systemui.statusbar.notification.row.ExpandableNotificationRow;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Draws the notifications that pulse together with the first one on the ambient display: at most
 * {@link #MAX_ROWS} single lines below it, then the icons and the number of the others. The screen
 * is on for a few seconds only, too short to read several whole notifications.
 *
 * It is drawn by the stack itself instead of being a child of it, so it never takes part in the
 * layout, scrolling or swiping of the notifications.
 */
class PulseSummary {
    private static final int MAX_ROWS = 2;
    private static final int MAX_MORE_ICONS = 3;
    private static final long FADE_OUT_MS = 250;

    /** What is drawn for one notification. */
    private static final class Line {
        final String mKey;
        final StatusBarNotification mSbn;
        final boolean mRedacted;
        @Nullable Drawable mIcon;
        CharSequence mText = "";
        @Nullable StaticLayout mLayout;

        Line(String key, StatusBarNotification sbn, boolean redacted) {
            mKey = key;
            mSbn = sbn;
            mRedacted = redacted;
        }

        boolean isSameAs(Line other) {
            return mSbn == other.mSbn && mRedacted == other.mRedacted
                    && Objects.equals(mKey, other.mKey);
        }
    }

    private final View mHost;
    private final TextPaint mTextPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private List<Line> mLines = new ArrayList<>();
    @Nullable private ExpandableNotificationRow mAnchor;
    private float mLeft;
    private float mBottom;
    private int mWidth;
    private int mBackgroundColor;
    private float mAnchorAlpha = 1f;
    private float mFade = 1f;
    @Nullable private ValueAnimator mFadeOut;

    PulseSummary(@NonNull View host) {
        mHost = host;
    }

    boolean isActive() {
        return !mLines.isEmpty();
    }

    /**
     * @param anchor        the notification that is shown completely
     * @param others        the other pulsing notifications, most important first
     * @param hideSensitive whether private content must not be shown at the moment
     */
    void update(@Nullable ExpandableNotificationRow anchor,
            @NonNull List<ExpandableNotificationRow> others, boolean hideSensitive) {
        if (anchor == null || others.isEmpty()) {
            if (isActive() && mFadeOut == null) {
                startFadeOut();
            }
            return;
        }
        cancelFadeOut();
        mAnchor = anchor;

        final List<Line> lines = new ArrayList<>(others.size());
        for (ExpandableNotificationRow row : others) {
            final StatusBarNotification sbn = row.getContentSbn();
            if (sbn == null) continue;
            lines.add(new Line(row.getKey(), sbn, row.isContentRedacted(hideSensitive)));
        }
        if (!isSame(lines)) {
            updatePaint();
            for (int i = 0; i < lines.size(); i++) {
                bind(lines.get(i), others);
            }
            mLines = lines;
        }
        mHost.invalidate();
    }

    private boolean isSame(List<Line> lines) {
        if (lines.size() != mLines.size()) return false;
        for (int i = 0; i < lines.size(); i++) {
            if (!lines.get(i).isSameAs(mLines.get(i))) return false;
        }
        return true;
    }

    private void updatePaint() {
        mTextPaint.setTypeface(Typeface.create(Typeface.DEFAULT, 400, false /* italic */));
        mTextPaint.setTextSize(px(COMPLEX_UNIT_SP, 14));
    }

    private int getTextColor() {
        return mHost.getContext().getColor(com.android.internal.R.color.materialColorOnSurface);
    }

    private void bind(Line line, List<ExpandableNotificationRow> rows) {
        ExpandableNotificationRow row = null;
        for (ExpandableNotificationRow candidate : rows) {
            if (Objects.equals(candidate.getKey(), line.mKey)) {
                row = candidate;
                break;
            }
        }
        if (row == null) return;
        line.mIcon = loadIcon(row);

        final String appName = row.getAppName() != null ? row.getAppName() : "";
        final Bundle extras = line.mSbn.getNotification().extras;
        CharSequence title = null;
        CharSequence text = null;
        if (!line.mRedacted && extras != null) {
            title = extras.getCharSequence(Notification.EXTRA_TITLE);
            text = extras.getCharSequence(Notification.EXTRA_TEXT);
        }
        if (TextUtils.isEmpty(title)) {
            title = appName;
        }
        final SpannableStringBuilder builder = new SpannableStringBuilder(singleLine(title));
        builder.setSpan(new StyleSpan(Typeface.BOLD), 0, builder.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (!TextUtils.isEmpty(text)) {
            builder.append("  ").append(singleLine(text));
        }
        line.mText = builder;
    }

    private static String singleLine(CharSequence text) {
        // Long enough for every screen, so that a huge text is not laid out
        final String string = text.length() > 200
                ? text.subSequence(0, 200).toString() : text.toString();
        return string.replace('\n', ' ').trim();
    }

    @Nullable
    private Drawable loadIcon(ExpandableNotificationRow row) {
        if (row.getEntryAdapter() == null) return null;
        final IconPack icons = row.getEntryAdapter().getIcons();
        final StatusBarIconView view = icons != null ? icons.getStatusBarIcon() : null;
        final Drawable source = view != null ? view.getDrawable() : null;
        if (source == null || source.getConstantState() == null) return null;
        final Drawable icon =
                source.getConstantState().newDrawable(mHost.getResources()).mutate();
        final StatusBarIcon statusBarIcon = view.getStatusBarIcon();
        if (statusBarIcon == null || statusBarIcon.type == StatusBarIcon.Type.NotifSmallIcon) {
            icon.setTint(getTextColor());
        }
        return icon;
    }

    /** @param cutoff nothing may be drawn below this position, or 0 when there is no limit */
    void draw(@NonNull Canvas canvas, float cutoff) {
        if (!isActive()) return;
        if (mFadeOut == null && mAnchor != null) {
            mLeft = mAnchor.getX();
            mBottom = mAnchor.getY() + mAnchor.getActualHeight();
            mWidth = mAnchor.getWidth();
            mAnchorAlpha = mAnchor.getAlpha();
            final int tint = mAnchor.getCurrentBackgroundTint();
            mBackgroundColor = tint != 0 ? tint : mAnchor.calculateBgColor();
        }
        final float alpha = mFade * mAnchorAlpha;
        if (mWidth <= 0 || alpha <= 0f) return;

        final float gap = px(COMPLEX_UNIT_DIP, 6);
        final float textHeight = mTextPaint.getFontMetrics().bottom - mTextPaint.getFontMetrics().top;
        final float rowHeight = Math.max(px(COMPLEX_UNIT_DIP, 38), textHeight
                + px(COMPLEX_UNIT_DIP, 16));
        float y = mBottom + gap;
        int shown = 0;
        while (shown < Math.min(MAX_ROWS, mLines.size())
                && (cutoff <= 0f || y + rowHeight <= cutoff)) {
            drawRow(canvas, mLines.get(shown), y, rowHeight, alpha);
            y += rowHeight + gap;
            shown++;
        }
        if (mLines.size() > shown && (cutoff <= 0f || y + textHeight <= cutoff)) {
            drawMore(canvas, shown, y, textHeight, alpha);
        }
    }

    private void drawRow(Canvas canvas, Line line, float top, float height, float alpha) {
        final boolean rtl = mHost.isLayoutRtl();
        final float radius = Math.min(height / 2f, px(COMPLEX_UNIT_DIP, 18));
        final float padding = px(COMPLEX_UNIT_DIP, 14);
        final int iconSize = Math.round(px(COMPLEX_UNIT_DIP, 18));

        mBackgroundPaint.setColor(mBackgroundColor);
        mBackgroundPaint.setAlpha(Math.round(Color.alpha(mBackgroundColor) * alpha));
        canvas.drawRoundRect(mLeft, top, mLeft + mWidth, top + height, radius, radius,
                mBackgroundPaint);

        float textStart = padding;
        if (line.mIcon != null) {
            final float iconLeft = rtl ? mLeft + mWidth - padding - iconSize : mLeft + padding;
            drawIcon(canvas, line.mIcon, iconLeft, top + (height - iconSize) / 2f, iconSize, alpha);
            textStart += iconSize + px(COMPLEX_UNIT_DIP, 10);
        }

        final int textWidth = Math.round(mWidth - textStart - padding);
        if (textWidth <= 0) return;
        if (line.mLayout == null || line.mLayout.getWidth() != textWidth) {
            line.mLayout = StaticLayout.Builder
                    .obtain(line.mText, 0, line.mText.length(), mTextPaint, textWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setTextDirection(rtl ? TextDirectionHeuristics.FIRSTSTRONG_RTL
                            : TextDirectionHeuristics.FIRSTSTRONG_LTR)
                    .setMaxLines(1)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .build();
        }
        setTextAlpha(alpha);
        canvas.save();
        canvas.translate(rtl ? mLeft + padding : mLeft + textStart,
                top + (height - line.mLayout.getHeight()) / 2f);
        line.mLayout.draw(canvas);
        canvas.restore();
    }

    private void drawMore(Canvas canvas, int from, float top, float height, float alpha) {
        final int count = mLines.size() - from;
        final String text = "+" + count;
        final float iconSize = px(COMPLEX_UNIT_DIP, 16);
        final float space = px(COMPLEX_UNIT_DIP, 6);
        int icons = 0;
        for (int i = from; i < mLines.size() && icons < MAX_MORE_ICONS; i++) {
            if (mLines.get(i).mIcon != null) icons++;
        }
        final float width = icons * (iconSize + space) + mTextPaint.measureText(text);
        float x = mLeft + (mWidth - width) / 2f;
        int drawn = 0;
        for (int i = from; i < mLines.size() && drawn < icons; i++) {
            final Drawable icon = mLines.get(i).mIcon;
            if (icon == null) continue;
            drawIcon(canvas, icon, x, top + (height - iconSize) / 2f, Math.round(iconSize), alpha);
            x += iconSize + space;
            drawn++;
        }
        setTextAlpha(alpha);
        canvas.drawText(text, x, top - mTextPaint.getFontMetrics().top, mTextPaint);
    }

    private void drawIcon(Canvas canvas, Drawable icon, float left, float top, int size,
            float alpha) {
        canvas.save();
        canvas.translate(left, top);
        icon.setBounds(0, 0, size, size);
        icon.setAlpha(Math.round(255 * alpha));
        icon.draw(canvas);
        canvas.restore();
    }

    private void setTextAlpha(float alpha) {
        final int color = getTextColor();
        mTextPaint.setColor(color);
        mTextPaint.setAlpha(Math.round(Color.alpha(color) * alpha));
    }

    private void startFadeOut() {
        mAnchor = null;
        mFadeOut = ValueAnimator.ofFloat(1f, 0f);
        mFadeOut.setDuration(FADE_OUT_MS);
        mFadeOut.addUpdateListener(animation -> {
            mFade = (float) animation.getAnimatedValue();
            mHost.invalidate();
        });
        mFadeOut.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (mFadeOut != animation) return;
                mFadeOut = null;
                mFade = 1f;
                mLines = new ArrayList<>();
                mHost.invalidate();
            }
        });
        mFadeOut.start();
    }

    private void cancelFadeOut() {
        if (mFadeOut == null) return;
        final ValueAnimator fadeOut = mFadeOut;
        mFadeOut = null;
        fadeOut.cancel();
        mFade = 1f;
    }

    private float px(int unit, float value) {
        final Context context = mHost.getContext();
        return TypedValue.applyDimension(unit, value, context.getResources().getDisplayMetrics());
    }
}
