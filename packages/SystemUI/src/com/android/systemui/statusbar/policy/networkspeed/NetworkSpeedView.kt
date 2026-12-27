/*
 * SPDX-FileCopyrightText: AxionOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.statusbar.policy.networkspeed

import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import com.android.systemui.plugins.DarkIconDispatcher
import com.android.systemui.res.R
import com.android.systemui.statusbar.StatusBarIconView
import com.android.systemui.statusbar.StatusIconDisplayable
import com.android.systemui.statusbar.policy.NetworkSpeedController

class NetworkSpeedView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs), StatusIconDisplayable {

    companion object {
        fun fromContext(
            context: Context,
            slot: String,
            blocked: Boolean = false,
            controller: NetworkSpeedController? = null
        ): NetworkSpeedView {
            val view = LayoutInflater.from(context)
                .inflate(R.layout.network_speed_view, null) as NetworkSpeedView
            view.setSlot(slot)
            view.initDotView()
            view.isBlocked = blocked
            view.networkSpeedController = controller
            return view
        }
    }

    private var networkSpeedController: NetworkSpeedController? = null
    private var isBlocked: Boolean = false
    private val indicator = SpeedIndicatorView(context)
    private lateinit var dotView: StatusBarIconView
    private var slot: String = ""
    private var iconTint: Int = -1
    private var isStaticDrawableColor: Boolean = false
    private var visibleState: Int = StatusBarIconView.STATE_ICON
    private var darkIntensity: Float = 0f
    private var tintArea: MutableList<Rect> = mutableListOf()
    private var state: NetworkSpeedIconState? = null

    init {
        addView(
            indicator,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.CENTER_VERTICAL),
        )
    }

    private fun initDotView() {
        dotView = StatusBarIconView(context, slot, null)
        dotView.visibleState = StatusBarIconView.STATE_ICON
        dotView.visibility = View.GONE

        val size = context.resources.getDimensionPixelSize(R.dimen.status_bar_icon_size)
        val layoutParams = LayoutParams(size, size).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }
        addView(dotView, layoutParams)
    }

    fun setSlot(slot: String) {
        this.slot = slot
    }

    override fun getSlot(): String = slot

    override fun setVisibleState(state: Int, animate: Boolean) {
        if (this.visibleState == state) return

        this.visibleState = state
        when (state) {
            StatusBarIconView.STATE_ICON -> {
                indicator.visibility = View.VISIBLE
                dotView.visibility = View.GONE
            }
            StatusBarIconView.STATE_DOT -> {
                indicator.visibility = View.INVISIBLE
                dotView.visibility = View.VISIBLE
            }
            else -> {
                indicator.visibility = View.INVISIBLE
                dotView.visibility = View.INVISIBLE
            }
        }
    }

    override fun getVisibleState(): Int = visibleState

    override fun isIconVisible(): Boolean = state?.isVisible() ?: false

    override fun setDecorColor(color: Int) {
        dotView.setDecorColor(color)
    }

    fun setIconTint(tint: Int) {
        indicator.setInk(tint)
    }

    override fun setStaticDrawableColor(color: Int) {
        isStaticDrawableColor = true
        setIconTint(color)
        dotView.setDecorColor(color)
    }

    override fun onDarkChanged(area: ArrayList<Rect>, darkIntensity: Float, tint: Int) {
        if (isStaticDrawableColor) return

        tintArea.clear()
        tintArea.addAll(area)
        iconTint = tint
        this.darkIntensity = darkIntensity

        val appliedTint = DarkIconDispatcher.getTint(area, this, tint)
        setIconTint(appliedTint)
        dotView.setDecorColor(tint)
        dotView.setIconColor(tint, false)
    }

    fun applyNetworkState(newState: NetworkSpeedIconState?) {
        if (newState == null) {
            visibility = View.GONE
            state = null
            return
        }

        state = newState.copy()
        visibility = if (newState.isVisible()) View.VISIBLE else View.GONE

        if (newState.isVisible()) {
            indicator.show(newState.traffic, newState.look)
        }
    }

    override fun isIconBlocked(): Boolean {
        return isBlocked && !(networkSpeedController?.isSwitchOn() ?: false)
    }
}
