package com.maestro.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.maestro.app.R

@OptIn(ExperimentalTextApi::class)
private fun variable(font: Int, weight: Int) =
    Font(font, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

private val Besley = FontFamily(variable(R.font.besley, 800))
private val Hanken = FontFamily(
    variable(R.font.hanken_grotesk, 400), variable(R.font.hanken_grotesk, 500),
    variable(R.font.hanken_grotesk, 600), variable(R.font.hanken_grotesk, 700)
)

private fun heading(size: Int, line: Int) =
    TextStyle(fontFamily = Besley, fontWeight = FontWeight(800), fontSize = size.sp, lineHeight = line.sp, letterSpacing = (-0.015).em)

private fun text(size: Int, line: Int, weight: Int = 400) =
    TextStyle(fontFamily = Hanken, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp)

// Sizes run a step larger than Material's: the app is read from a music stand, not from the hand.
val AmadeusTypography = Typography(
    displayLarge = heading(56, 60),
    displayMedium = heading(44, 48),
    displaySmall = heading(36, 40),
    headlineLarge = heading(32, 38),
    headlineMedium = heading(28, 34),
    headlineSmall = heading(24, 30),
    titleLarge = heading(22, 28),
    titleMedium = text(18, 24, 600),
    titleSmall = text(16, 22, 600),
    bodyLarge = text(18, 26),
    bodyMedium = text(16, 23),
    bodySmall = text(14, 20),
    labelLarge = text(16, 20, 600),
    labelMedium = text(14, 18, 600),
    labelSmall = text(13, 16, 600)
)
