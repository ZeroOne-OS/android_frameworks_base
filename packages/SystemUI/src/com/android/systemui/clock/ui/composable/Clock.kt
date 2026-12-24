/*
 * Copyright (C) 2025 The Android Open Source Project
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
 * limitations under the License.
 */

package com.android.systemui.clock.ui.composable

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import com.android.systemui.clock.domain.interactor.FormattedStatusBarDate
import com.android.systemui.clock.ui.viewmodel.ClockTexts
import com.android.systemui.clock.ui.viewmodel.ClockViewModel

private const val SMALL_AM_PM_SCALE = 0.7f
private const val SMALL_DATE_SCALE = 0.7f

/** Composable for the clock UI that is shown on the top left of the status bar and the shade. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Clock(
    clockViewModel: ClockViewModel,
    textColor: Color,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.bodyMediumEmphasized,
    showDate: Boolean = false,
) {
    val date = if (showDate) clockViewModel.statusBarDate else null
    Text(
        text = clockViewModel.clockTexts.toAnnotatedString().withDate(date),
        color = textColor,
        style =
            textStyle.merge(
                fontWeight = if (clockViewModel.useBoldClock) FontWeight.Bold else null,
                fontFeatureSettings = if (clockViewModel.showSeconds) "tnum" else null,
            ),
        // A tight width (shared-element interpolation, a wide last glyph) must not wrap or clip
        // the final digit. Visible lets the glyph paint into the padding beside the text.
        softWrap = false,
        maxLines = 1,
        overflow = TextOverflow.Visible,
        modifier = modifier,
    )
}

private fun AnnotatedString.withDate(date: FormattedStatusBarDate?): AnnotatedString {
    if (date == null) {
        return this
    }
    val time = this
    return buildAnnotatedString {
        if (date.isAfterTime) {
            append(time)
            append(' ')
        }
        withStyle(if (date.isSmall) SpanStyle(fontSize = SMALL_DATE_SCALE.em) else SpanStyle()) {
            append(date.text)
        }
        if (!date.isAfterTime) {
            append(' ')
            append(time)
        }
    }
}

private fun ClockTexts.toAnnotatedString(): AnnotatedString {
    if (smallSuffixLength == 0) {
        return AnnotatedString(clockText)
    }
    val smallStart = clockText.length - smallSuffixLength
    return buildAnnotatedString {
        append(clockText.substring(0, smallStart))
        withStyle(SpanStyle(fontSize = SMALL_AM_PM_SCALE.em)) {
            append(clockText.substring(smallStart))
        }
    }
}
