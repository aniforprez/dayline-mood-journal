package com.dayline.app.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The only spacing steps: paddings and gaps are one of these. Sizes such as the 48 dp touch target are not spacing. */
object Spacing {
    /** Time above its text, icon above its label. */
    val Xs: Dp = 4.dp

    /** Between chips, and between rows of a group. */
    val Sm: Dp = 8.dp

    /** Screen edges, and between sections. */
    val Md: Dp = 16.dp

    /** Before a new group, such as a day in Search. */
    val Lg: Dp = 24.dp

    /** The timeline gutter. */
    val Xl: Dp = 32.dp

    val steps: List<Dp> = listOf(Xs, Sm, Md, Lg, Xl)
}
