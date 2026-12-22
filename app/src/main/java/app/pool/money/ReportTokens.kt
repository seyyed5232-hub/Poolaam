package app.pool.money

import android.graphics.Color
import android.view.animation.PathInterpolator

object ReportTokens {

    // ===== رنگ‌ها =====
    val bg = Color.parseColor("#0B0B0B")
    val card = Color.parseColor("#131313")
    val chip = Color.parseColor("#101010")
    val text = Color.parseColor("#F2F2F2")
    val muted = Color.parseColor("#7A7A7A")
    val dim = Color.parseColor("#4A4A4A")
    val red = Color.parseColor("#E5202A")
    val lineTrack = Color.parseColor("#141414")
    val lineGrayFiltered = Color.parseColor("#2A2A2A")
    val divider = Color.parseColor("#1C1C1C")
    val sheetBg = Color.parseColor("#121212")
    val compareTick = Color.parseColor("#9A9A9A")
    val handle = Color.parseColor("#333333")

    // رنگ دسته‌ها بر اساس رتبه (پرخرج‌ترین اول)
    val catColors = intArrayOf(
        Color.parseColor("#F2F2F2"),
        Color.parseColor("#9A9A9A"),
        Color.parseColor("#5E5E5E"),
        Color.parseColor("#363636")
    )

    // ===== اندازه‌ها (dp) =====
    const val pagePadH = 18
    const val headerHeight = 40
    const val filterBtnSize = 40
    const val filterBtnRadius = 14
    const val filterIconSize = 20
    const val filterDotSize = 6
    const val filterDotOffset = 8

    const val periodRowTopMargin = 14
    const val periodTabHeight = 38
    const val periodIndicatorW = 14
    const val periodIndicatorH = 3

    const val heroTopMargin = 12
    const val stripTopMargin = 20
    const val stripHeightNormal = 12
    const val stripHeightSelected = 20
    const val stripGap = 3
    const val stripCorner = 2
    const val stripHintTopMargin = 10
    const val legendTopMargin = 12
    const val legendItemPadH = 9
    const val legendItemPadV = 5
    const val legendSwatch = 7

    const val chipsTopMargin = 22
    const val chipPadH = 11
    const val chipPadV = 6
    const val chipRadius = 10

    const val rowTopMargin = 15
    const val rowLabelW = 58
    const val rowAmountW = 74
    const val rowLineH = 3
    const val rowLineRadius = 2
    const val rowTickH = 9
    const val rowTickW = 1.5f
    const val rowTickOffset = 3

    const val txPadStart = 68
    const val txDotSize = 6
    const val txTopMargin = 10
    const val txRowPaddingBottom = 4

    const val sheetRadius = 24
    const val sheetPadH = 20
    const val sheetPadTop = 12
    const val sheetPadBottom = 30
    const val sheetHandleW = 36
    const val sheetHandleH = 3
    const val sheetRowPadV = 14
    const val sheetCheckbox = 9
    const val sheetCheckboxStroke = 1.5f

    const val bottomPadExtra = 16

    // ===== اندازه‌های متن (sp) =====
    const val titleSize = PoolTypography.FEATURE
    const val subtitleSize = PoolTypography.CAPTION
    const val periodRangeSize = PoolTypography.BODY
    const val periodTabSize = PoolTypography.BODY
    const val heroLabelSize = PoolTypography.BODY
    const val heroBigSize = PoolTypography.HERO
    const val heroSubSize = PoolTypography.CAPTION
    const val stripHintSize = PoolTypography.CAPTION
    const val legendSize = PoolTypography.CAPTION
    const val legendPctSize = PoolTypography.CAPTION
    const val chipSize = PoolTypography.CAPTION
    const val rowLabelSize = 12.5f
    const val rowAmountSize = PoolTypography.CAPTION
    const val txTitleSize = 12.5f
    const val txAmountSize = PoolTypography.CAPTION
    const val sheetTitleSize = PoolTypography.BODY
    const val sheetRowSize = PoolTypography.CARD

    const val heroLetterSpacing = -0.02f
    const val heroLineHeightMult = 1.1f

    // ===== زمان‌ها (ms) =====
    const val filterDotIn = 400
    const val periodIndicatorMove = 500
    const val stripGrow = 900
    const val stripSelectHeight = 400
    const val heroCount = 800
    const val rowGrow = 900
    const val rowDelay = 40
    const val rowReorder = 700
    const val rowExpand = 500
    const val rowTickFade = 400
    const val contentFadeIn = 600
    const val contentSlideIn = 8 // dp
    const val legendToggle = 300
    const val hintFade = 250
    const val sheetOpen = 550
    const val sheetClose = 400
    const val sheetBackdrop = 400
    const val hapticMinMoveDp = 6

    // ===== منحنی‌ها =====
    val curve: PathInterpolator = PathInterpolator(0.18f, 0.88f, 0.24f, 1f)
    val easeOutCubic: PathInterpolator = PathInterpolator(0.33f, 1f, 0.68f, 1f)
}
