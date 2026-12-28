/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package android.animation;

import android.annotation.Hide;

/**
 * Lets animations be drawn from start to end when frames come late.
 *
 * <p>Animations follow the clock. After a frame that took 150 ms, one of 300 ms goes on at its
 * half, and what lies between is never seen. This gives them a time of their own: a late frame
 * moves it on by one frame at 60 Hz, or by a part of the delay when that is more. So the jumps get
 * small, and an animation takes at most {@link #MAX_SLOWDOWN} times as long.
 *
 * <p>Off unless a process turns it on for itself, which only makes sense for one that animates
 * what the user does, such as the launcher. An app may use animators as timers.
 */
@Hide
public final class AnimationPacer {
    /** A frame at 60 Hz: up to here a frame is in time, at any refresh rate from there on. */
    private static final long MAX_STEP_MS = 17;

    /**
     * How many times longer an animation may take. With a frame every 110 ms, one of 500 ms then
     * moves on by 7 % each time instead of 22 %, and ends after 1.5 s.
     */
    private static final int MAX_SLOWDOWN = 3;

    private static final long NOT_RUNNING = -1;

    private static volatile boolean sEnabled = false;

    private long mLastFrameTime = NOT_RUNNING;
    /** How far the time of the animations is behind the one of the frames. */
    private long mBehind = 0;
    private float mSlowdown = 1f;

    /** Turns this on or off for the animations of this process. */
    public static void setEnabled(boolean enabled) {
        sEnabled = enabled;
    }

    /** Whether the animations of this process are paced. */
    public static boolean isEnabled() {
        return sEnabled;
    }

    /**
     * Has to be called once for every frame while animations are running.
     *
     * @param frameTime the time of the frame in milliseconds
     * @return the time the animations have to use in it
     */
    public long onFrame(long frameTime) {
        mSlowdown = 1f;
        if (mLastFrameTime != NOT_RUNNING) {
            final long elapsed = Math.max(0, frameTime - mLastFrameTime);
            final long step = stepFor(elapsed);
            if (step < elapsed) {
                mBehind += elapsed - step;
                mSlowdown = (float) elapsed / step;
            }
        }
        mLastFrameTime = frameTime;
        return frameTime - mBehind;
    }

    /** How many times less than the clock the animations moved on in the last frame, 1 or more. */
    public float getSlowdown() {
        return mSlowdown;
    }

    /** Converts a time of the clock to the one that {@link #onFrame} would give at it. */
    public long toAnimationTime(long time) {
        if (mLastFrameTime == NOT_RUNNING || time <= mLastFrameTime) {
            return time - mBehind;
        }
        return mLastFrameTime - mBehind + stepFor(time - mLastFrameTime);
    }

    /** Has to be called when no animation is running any more: the next one starts by the clock. */
    public void reset() {
        mLastFrameTime = NOT_RUNNING;
        mBehind = 0;
        mSlowdown = 1f;
    }

    private static long stepFor(long elapsed) {
        if (!sEnabled || elapsed <= MAX_STEP_MS) {
            return elapsed;
        }
        return Math.max(MAX_STEP_MS, elapsed / MAX_SLOWDOWN);
    }
}
