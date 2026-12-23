package app.pool.money

/**
 * Local semantic search for category icons.
 * All icons remain in the result; matching only changes their order.
 */
internal object CategoryIconCatalog {
    private val words = mapOf(
        "utensils" to "غذا خوراکی رستوران آشپزی غذاخوری",
        "coffee" to "قهوه کافی کافه اسپرسو کاپوچینو نسکافه لاته نوشیدنی",
        "sandwich" to "ساندویچ لقمه ساندویچ سرد",
        "bread" to "نان نانوایی باگت لواش سنگک بربری تافتون تست",
        "tomato" to "گوجه گوجه فرنگی سبزی صیفی",
        "sausage" to "سوسیس کالباس هات داگ ژامبون",
        "cookie" to "بیسکوییت بیسکویت کلوچه شیرینی شکلات ویفر",
        "soda" to "نوشابه دلستر نوشیدنی گازدار",
        "bottle" to "آب آبمعدنی بطری آب معدنی",
        "apple" to "سیب میوه",
        "banana" to "موز میوه",
        "carrot" to "هویج سبزیجات",
        "fish" to "ماهی میگو غذا دریایی",
        "egg" to "تخم مرغ تخممرغ نیمرو املت صبحانه",
        "cheese" to "پنیر لبنیات صبحانه",
        "cake" to "کیک شیرینی تولد دسر",
        "ice-cream" to "بستنی دسر فالوده",
        "burger" to "برگر همبرگر فست فود",
        "pizza" to "پیتزا فستفود فست فود",
        "fries" to "سیب زمینی سرخ کرده خلال",
        "milk" to "شیر لبنیات ماست دوغ",
        "tea" to "چای دمنوش نوشیدنی",
        "basket" to "سبد خرید سوپرمارکت میوه سبزی",
        "garlic" to "سیر",
        "onion" to "پیاز",
        "pepper" to "فلفل دلمه فلفل سبزیجات",
        "cucumber" to "خیار خیارشور",
        "grapes" to "انگور کشمش",
        "strawberry" to "توت فرنگی توتفرنگی توت",
        "watermelon" to "هندوانه یلدا",
        "orange" to "پرتقال نارنگی مرکبات",
        "lemon" to "لیمو لیموترش لیمو ترش",
        "avocado" to "آووکادو",
        "chicken" to "مرغ جوجه کباب",
        "steak" to "گوشت استیک کباب گوشت قرمز",
        "shrimp" to "میگو غذا دریایی",
        "rice" to "برنج پلو چلو کته",
        "pasta" to "ماکارونی پاستا اسپاگتی",
        "soup" to "سوپ آش آبگوشت",
        "honey" to "عسل مربا",
        "donut" to "دونات پیراشکی شیرینی",
        "cupcake" to "کاپ کیک مافین شیرینی",
        "popcorn" to "پاپ کورن ذرت سینما تنقلات",
        "juice" to "آبمیوه آب میوه شربت نوشیدنی",
        "yogurt" to "ماست لبنیات دوغ",
        "butter" to "کره لبنیات",
        "car-front" to "ماشین خودرو اتومبیل تاکسی اسنپ تپسی حمل و نقل",
        "bus" to "اتوبوس مینی بوس حمل و نقل",
        "train-front" to "قطار مترو راه آهن حمل و نقل",
        "plane" to "هواپیما پرواز بلیط سفر",
        "bike" to "دوچرخه دوچرخه سواری",
        "motorcycle" to "موتور موتورسیکلت پیک",
        "fuel" to "بنزین سوخت گازوئیل پمپ بنزین",
        "house" to "خانه منزل مسکن اجاره",
        "sofa" to "مبلمان مبل دکوراسیون",
        "lamp" to "چراغ روشنایی لامپ",
        "washing-machine" to "لباسشویی ماشین لباسشویی شستشو",
        "lightbulb" to "برق روشنایی قبض",
        "receipt" to "قبض فاکتور رسید",
        "wifi" to "اینترنت وای فای شارژ تلفن",
        "shopping-bag" to "خرید فروشگاه پوشاک کیف",
        "shopping-cart" to "خرید سوپرمارکت فروشگاه سبد",
        "shirt" to "لباس پوشاک پیراهن",
        "footprints" to "کفش پیاده روی",
        "watch" to "ساعت اکسسوری",
        "gift" to "هدیه کادو تولد",
        "heart-pulse" to "سلامت پزشکی درمان",
        "pill" to "دارو داروخانه قرص",
        "stethoscope" to "پزشک دکتر درمانگاه",
        "dumbbell" to "ورزش باشگاه بدنسازی وزنه",
        "gamepad-2" to "بازی گیم سرگرمی تفریح پلی استیشن",
        "ticket" to "بلیط سینما کنسرت تفریح",
        "music" to "موسیقی آهنگ کنسرت",
        "book-open" to "کتاب مطالعه کتابفروشی",
        "graduation-cap" to "آموزش دانشگاه مدرسه شهریه",
        "laptop" to "لپتاپ کامپیوتر رایانه",
        "smartphone" to "موبایل گوشی تلفن",
        "briefcase-business" to "کار شغل کسب و کار",
        "wallet" to "حقوق درآمد پول",
        "banknote" to "پول نقد اسکناس",
        "coins" to "سکه پس انداز پول",
        "credit-card" to "کارت بانکی پرداخت",
        "hand-coins" to "درآمد دستمزد پول",
        "chart-no-axes-combined" to "نمودار آمار گزارش",
        "baby" to "کودک بچه نوزاد",
        "paw-print" to "حیوانات پت حیوان خانگی دامپزشکی",
        "scissors" to "آرایشگاه خیاطی اصلاح",
        "wrench" to "تعمیرات ابزار فنی",
        "hammer" to "ساختمان تعمیرات ابزار",
        "sprout" to "گیاه گل باغبانی طبیعت",
        "flower-2" to "گل هدیه گل فروشی",
        "sun" to "آب و هوا تابستان",
        "cloud" to "هواشناسی آب و هوا",
        "umbrella" to "باران چتر",
        "map-pin" to "مکان مسیر آدرس",
        "globe" to "جهان سفر خارجی",
        "calendar-days" to "تقویم تاریخ",
        "clock" to "زمان ساعت",
        "package" to "بسته پست ارسال",
        "boxes" to "انبار وسایل",
        "shapes" to "سایر متفرقه",
        "sparkles" to "زیبایی آرایش مراقبت",
        "ellipsis" to "سایر متفرقه",
        "bed" to "تخت خواب تشک خواب",
        "tv" to "تلویزیون تیوی نمایشگر",
        "fridge" to "یخچال فریزر",
        "microwave" to "مایکروفر مایکروویو",
        "door" to "در درب ورودی",
        "key" to "کلید قفل",
        "fan" to "پنکه کولر تهویه",
        "camera" to "دوربین عکاسی عکس",
        "film" to "فیلم سینما سریال",
        "headphones" to "هدفون هندزفری موسیقی",
        "guitar" to "گیتار ساز موسیقی",
        "ball" to "توپ فوتبال والیبال بسکتبال ورزش",
        "mountain" to "کوه طبیعت کوهنوردی",
        "tent" to "چادر کمپینگ طبیعت",
        "piggy-bank" to "قلک پس انداز پس‌انداز",
        "calculator" to "ماشین حساب حسابداری محاسبه",
        "landmark" to "بانک بانکداری شعبه"
    )

    private val categoryAliases = mapOf(
        "خوراکی" to "utensils sandwich bread tomato sausage cookie soda bottle apple banana carrot fish egg cheese cake ice-cream burger pizza fries milk tea coffee basket garlic onion pepper cucumber grapes strawberry watermelon orange lemon avocado chicken steak shrimp rice pasta soup honey donut cupcake popcorn juice yogurt butter",
        "غذا" to "utensils sandwich bread tomato sausage cookie burger pizza fries chicken steak fish shrimp rice pasta soup",
        "تفریح" to "coffee gamepad-2 ticket music dumbbell ice-cream cake popcorn film headphones guitar ball camera",
        "حمل و نقل" to "car-front bus train-front plane bike motorcycle fuel",
        "خانه" to "house sofa lamp washing-machine lightbulb bed tv fridge microwave door key fan",
        "خرید" to "shopping-bag shopping-cart basket package",
        "سلامت" to "heart-pulse pill stethoscope",
        "آموزش" to "graduation-cap book-open laptop",
        "سفر" to "plane train-front car-front map-pin globe mountain tent",
        "پوشاک" to "shirt shopping-bag watch footprints",
        "قبض" to "receipt wifi lightbulb smartphone",
        "درآمد" to "wallet banknote coins hand-coins credit-card piggy-bank",
        "حقوق" to "wallet banknote hand-coins",
        "پس انداز" to "piggy-bank coins wallet banknote",
        "لوازم خانگی" to "house sofa lamp washing-machine bed tv fridge microwave fan",
        "حیوانات" to "paw-print baby"
    )

    private fun normalize(value: String): String = value.lowercase()
        .replace("ي", "ی").replace("ك", "ک")
        .replace("‌", " ").replace("ـ", "")
        .replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
        .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
        .replace(Regex("\\s+"), " ").trim()

    private fun tokens(value: String): List<String> =
        normalize(value).split(" ").filter { it.length >= 2 }.distinct()

    private fun near(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.length < 4 || b.length < 4 || kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) { i++; j++ }
            else {
                edits++
                if (edits > 1) return false
                if (a.length > b.length) i++ else if (b.length > a.length) j++ else { i++; j++ }
            }
        }
        if (i < a.length || j < b.length) edits++
        return edits <= 1
    }

    fun rank(
        query: String,
        context: String = "",
        all: List<String> = TransactionCategoryRepo.availableIconKeys
    ): List<String> {
        val queryTokens = tokens(query)
        val contextText = normalize(context)
        val categoryContext = normalize(context + " " + query)
        val categoryWords = categoryAliases.entries
            .firstOrNull { (name, _) -> categoryContext.contains(normalize(name)) }
            ?.value.orEmpty().split(" ").filter { it.isNotBlank() }

        return all.withIndex().sortedWith(
            compareByDescending<IndexedValue<String>> { item ->
                val key = item.value
                val iconTokens = tokens((words[key].orEmpty()) + " " + key.replace("-", " "))
                var score = if (categoryWords.contains(key)) 5 else 0
                queryTokens.forEach { q ->
                    when {
                        iconTokens.any { it == q } -> score += 30
                        iconTokens.any { it.startsWith(q) || q.startsWith(it) && it.length >= 3 } -> score += 16
                        iconTokens.any { near(it, q) } -> score += 9
                    }
                }
                if (queryTokens.size > 1) {
                    val fullQuery = queryTokens.joinToString(" ")
                    if (normalize(words[key].orEmpty()).contains(fullQuery)) score += 18
                }
                score
            }.thenBy { item -> item.index }
        ).map { it.value }
    }
}
