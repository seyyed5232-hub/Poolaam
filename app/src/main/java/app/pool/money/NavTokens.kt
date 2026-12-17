package app.pool.money

object NavTokens {
    // ابعاد
    const val navPaddingH = 16
    const val navPaddingTop = 12
    const val navPaddingBottom = 16
    const val rowHeight = 72
    const val tabGap = 8
    const val inactiveWidth = 46
    const val activeRadius = 18

    // داخل تب فعال
    const val innerPadH = 6
    const val iconBoxW = 40
    const val iconBoxH = 36
    const val widgetW = 26
    const val widgetH = 28
    const val iconSize = 24

    // خط آیکون (در واحد ۲۴×۲۴)
    const val strokeActive = 1.4f
    const val strokeInactive = 1.5f

    // اندازه آیکون تب غیرفعال
    const val inactiveIconSize = 24

    // حداکثر عرض چیپ (dp)
    const val chipMaxWidth = 52

    // زمان‌ها (ms)
    const val expandDuration = 600
    const val idleFade = 250
    const val contentInDelay = 350
    const val contentInDur = 500
    const val contentOutDur = 150
    const val msgHoldMs = 3600L
    const val msgFadeMs = 650L
    const val msgStartDelay = 600L
    const val progressDur = 3600
    const val progressStartDelay = 600
    const val ringCycle = 4500
    const val dotPatternPeriod = 16000

    // متن‌ها
    const val msgMaxChars = 24
    const val shortMaxChars = 16
    const val nameMaxChars = 6
    const val chipMaxChars = 8
    const val maxMessages = 3
    const val maxAttention = 2

    // رنگ‌ها
    val bg = android.graphics.Color.parseColor("#000000")
    val offSurf = android.graphics.Color.parseColor("#0F0F0F")
    val onSurf = android.graphics.Color.parseColor("#151515")
    val divider = android.graphics.Color.parseColor("#1F1F1F")
    val text = android.graphics.Color.parseColor("#F2F2F2")
    val muted = android.graphics.Color.parseColor("#7A7A7A")
    val iconOff = android.graphics.Color.parseColor("#4A4A4A")
    val red = android.graphics.Color.parseColor("#E5202A")
    val redSoft = android.graphics.Color.argb(36, 229, 32, 42)
}
