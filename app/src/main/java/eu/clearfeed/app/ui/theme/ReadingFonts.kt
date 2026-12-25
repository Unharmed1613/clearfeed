package eu.clearfeed.app.ui.theme

import androidx.annotation.FontRes
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import eu.clearfeed.app.R
import eu.clearfeed.app.data.FontChoice

/** What the user reads: [headline] and [heading] in an article, its text, and the headlines in the lists. Everything else stays in Inter. */
class ReadingStyles(val headline: TextStyle, val heading: TextStyle, val body: TextStyle, val rowTitle: TextStyle)

fun readingStyles(choice: FontChoice): ReadingStyles = styles.getValue(choice)

val LocalReading = staticCompositionLocalOf { readingStyles(FontChoice.INTER) }

/** Names are the same in every language. */
val FontChoice.label: String
    get() = when (this) {
        FontChoice.INTER -> "Inter"
        FontChoice.ROBOTO -> "Roboto"
        FontChoice.OPEN_SANS -> "Open Sans"
        FontChoice.LEXEND_DECA -> "Lexend Deca"
        FontChoice.ATKINSON -> "Atkinson Hyperlegible"
        FontChoice.LORA -> "Lora"
        FontChoice.MERRIWEATHER -> "Merriweather"
        FontChoice.SOURCE_SERIF -> "Source Serif"
        FontChoice.LITERATA -> "Literata"
        FontChoice.JETBRAINS_MONO -> "JetBrains Mono"
    }

/** One file for all weights. Without [italic] the phone slants the upright letters. [opticalSize] only for typefaces that have it. [semiBold] is the weight in the file that looks semi-bold. */
@OptIn(ExperimentalTextApi::class)
private fun variable(@FontRes upright: Int, @FontRes italic: Int?, opticalSize: Float? = null, semiBold: Int = 600) = FontFamily(
    listOf(FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold).flatMap { weight ->
        val settings = listOfNotNull(FontVariation.weight(if (weight == FontWeight.SemiBold) semiBold else weight.weight), opticalSize?.let { FontVariation.Setting("opsz", it) })
        listOfNotNull(upright to FontStyle.Normal, italic?.let { it to FontStyle.Italic }).map { (file, style) ->
            Font(file, weight, style, variationSettings = FontVariation.Settings(*settings.toTypedArray()))
        }
    },
)

private fun roboto() = FontFamily(
    Font(R.font.roboto, FontWeight.Normal), Font(R.font.roboto_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.roboto_medium, FontWeight.SemiBold), Font(R.font.roboto_medium_italic, FontWeight.SemiBold, FontStyle.Italic),
    Font(R.font.roboto_bold, FontWeight.Bold), Font(R.font.roboto_bold_italic, FontWeight.Bold, FontStyle.Italic),
)

private fun stylesOf(choice: FontChoice): ReadingStyles {
    fun same(family: FontFamily) = family to family
    /** Drawn for the size of a text and for that of a headline. */
    fun optical(@FontRes upright: Int, @FontRes italic: Int, text: Float = 16f, semiBold: Int = 600) = variable(upright, italic, text, semiBold) to variable(upright, italic, 32f, semiBold)
    val (text, large) = when (choice) {
        FontChoice.INTER -> optical(R.font.inter, R.font.inter_italic, text = 14f)
        FontChoice.ROBOTO -> same(roboto())
        FontChoice.OPEN_SANS -> same(variable(R.font.open_sans, R.font.open_sans_italic))
        FontChoice.LEXEND_DECA -> same(variable(R.font.lexend_deca, italic = null))
        FontChoice.ATKINSON -> same(variable(R.font.atkinson, R.font.atkinson_italic))
        FontChoice.LORA -> same(variable(R.font.lora, R.font.lora_italic))
        // Its 600 is hardly darker than its 400.
        FontChoice.MERRIWEATHER -> optical(R.font.merriweather, R.font.merriweather_italic, text = 18f, semiBold = 700)
        FontChoice.SOURCE_SERIF -> optical(R.font.source_serif4, R.font.source_serif4_italic)
        FontChoice.LITERATA -> optical(R.font.literata, R.font.literata_italic)
        FontChoice.JETBRAINS_MONO -> same(variable(R.font.jetbrains_mono, R.font.jetbrains_mono_italic))
    }
    val tight = when (choice) {
        FontChoice.LORA, FontChoice.MERRIWEATHER -> (-0.015).em
        FontChoice.JETBRAINS_MONO -> (-0.03).em
        else -> null
    }
    // These two run wide.
    val (size, line) = when (choice) {
        FontChoice.MERRIWEATHER -> 15.5.sp to 1.6.em
        FontChoice.JETBRAINS_MONO -> 15.sp to 1.55.em
        else -> 16.sp to 1.65.em
    }
    return ReadingStyles(
        headline = TextStyle(fontFamily = large, fontSize = 26.sp, lineHeight = if (choice == FontChoice.LORA || choice == FontChoice.MERRIWEATHER) 33.sp else 31.sp, fontWeight = FontWeight.Bold, letterSpacing = tight ?: (-0.025).em),
        heading = TextStyle(fontFamily = large, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = tight ?: (-0.02).em),
        body = TextStyle(fontFamily = text, fontSize = size, lineHeight = line),
        rowTitle = TextStyle(fontFamily = text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em),
    )
}

/** For the name of a typeface in the list of all: loaded aside, because all ten at once would hold up the screen. */
val FontChoice.nameFamily: FontFamily get() = nameFamilies.getValue(this)

@OptIn(ExperimentalTextApi::class)
private val nameFamilies = FontChoice.entries.associateWith {
    val file = when (it) {
        FontChoice.INTER -> R.font.inter
        FontChoice.ROBOTO -> R.font.roboto
        FontChoice.OPEN_SANS -> R.font.open_sans
        FontChoice.LEXEND_DECA -> R.font.lexend_deca
        FontChoice.ATKINSON -> R.font.atkinson
        FontChoice.LORA -> R.font.lora
        FontChoice.MERRIWEATHER -> R.font.merriweather
        FontChoice.SOURCE_SERIF -> R.font.source_serif4
        FontChoice.LITERATA -> R.font.literata
        FontChoice.JETBRAINS_MONO -> R.font.jetbrains_mono
    }
    FontFamily(Font(file, FontWeight.Normal, FontStyle.Normal, FontLoadingStrategy.Async, FontVariation.Settings(FontVariation.weight(400))))
}

private val styles = FontChoice.entries.associateWith(::stylesOf)
