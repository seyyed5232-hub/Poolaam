package app.pool.money

/** Persian-aware, local relevance ordering for category icon choices. */
internal object CategoryIconCatalog {
    private val keywords = mapOf(
        "utensils" to "خوراکی غذا رستوران آشپزی", "coffee" to "قهوه کافی کافه نوشیدنی اسپرسو",
        "sandwich" to "ساندویچ لقمه", "bread" to "نان نانوایی باگت لواش سنگک",
        "tomato" to "گوجه گوجه فرنگی سبزیجات", "sausage" to "سوسیس کالباس هات داگ",
        "cookie" to "بیسکوییت کلوچه شیرینی شکلات", "soda" to "نوشابه نوشیدنی آبمیوه",
        "bottle" to "آب آب معدنی بطری نوشیدنی", "apple" to "سیب میوه",
        "banana" to "موز میوه", "carrot" to "هویج سبزیجات", "fish" to "ماهی غذا دریایی",
        "egg" to "تخم مرغ نیمرو صبحانه", "cheese" to "پنیر لبنیات شیر",
        "cake" to "کیک شیرینی تولد دسر", "ice-cream" to "بستنی دسر",
        "burger" to "برگر همبرگر فست فود", "pizza" to "پیتزا فست فود",
        "fries" to "سیب زمینی سرخ کرده", "milk" to "شیر لبنیات ماست دوغ",
        "tea" to "چای دمنوش نوشیدنی", "basket" to "سوپرمارکت خرید سبد میوه سبزی",
        "car-front" to "ماشین خودرو تاکسی اسنپ حمل و نقل", "bus" to "اتوبوس حمل و نقل",
        "train-front" to "قطار مترو حمل و نقل", "plane" to "هواپیما پرواز سفر",
        "bike" to "دوچرخه ورزش", "motorcycle" to "موتور موتورسیکلت پیک",
        "fuel" to "بنزین سوخت پمپ بنزین", "house" to "خانه منزل مسکن اجاره",
        "sofa" to "مبلمان مبل خانه", "lamp" to "چراغ روشنایی",
        "washing-machine" to "لباسشویی شستشو", "lightbulb" to "برق روشنایی قبض",
        "receipt" to "قبض فاکتور رسید", "wifi" to "اینترنت وای فای شارژ",
        "shopping-bag" to "خرید فروشگاه پوشاک", "shopping-cart" to "خرید سوپرمارکت فروشگاه",
        "shirt" to "لباس پوشاک پیراهن", "footprints" to "کفش پیاده روی",
        "watch" to "ساعت اکسسوری", "gift" to "هدیه کادو تولد",
        "heart-pulse" to "سلامت پزشکی درمان", "pill" to "دارو داروخانه قرص",
        "stethoscope" to "پزشک دکتر درمانگاه", "dumbbell" to "ورزش باشگاه بدنسازی",
        "gamepad-2" to "بازی گیم سرگرمی تفریح", "ticket" to "بلیط سینما کنسرت تفریح",
        "music" to "موسیقی آهنگ کنسرت", "book-open" to "کتاب مطالعه کتابفروشی",
        "graduation-cap" to "آموزش دانشگاه مدرسه شهریه", "laptop" to "لپتاپ کامپیوتر",
        "smartphone" to "موبایل گوشی تلفن", "briefcase-business" to "کار شغل کسب و کار",
        "wallet" to "حقوق درآمد پول", "banknote" to "پول نقد اسکناس",
        "coins" to "سکه پس انداز پول", "credit-card" to "کارت بانکی پرداخت",
        "hand-coins" to "درآمد دستمزد پول", "baby" to "کودک بچه نوزاد",
        "paw-print" to "حیوانات پت دامپزشکی", "scissors" to "آرایشگاه خیاطی اصلاح",
        "wrench" to "تعمیرات ابزار فنی", "hammer" to "ساختمان تعمیرات ابزار",
        "sprout" to "گیاه گل باغبانی طبیعت", "flower-2" to "گل هدیه گل فروشی",
        "sun" to "آب و هوا تابستان", "cloud" to "هواشناسی آب و هوا",
        "umbrella" to "باران چتر", "map-pin" to "مکان مسیر آدرس",
        "globe" to "جهان سفر خارجی", "calendar-days" to "تقویم تاریخ",
        "clock" to "زمان ساعت", "package" to "بسته پست ارسال",
        "boxes" to "انبار وسایل", "shapes" to "سایر متفرقه", "sparkles" to "زیبایی آرایش مراقبت",
        "ellipsis" to "سایر متفرقه"
    )
    private val categoryHints = mapOf(
        "خوراکی" to "utensils sandwich bread tomato sausage cookie soda bottle apple banana carrot fish egg cheese cake ice-cream burger pizza fries milk tea coffee basket",
        "تفریح" to "coffee gamepad-2 ticket music dumbbell ice-cream cake",
        "حمل" to "car-front bus train-front plane bike motorcycle fuel",
        "خانه" to "house sofa lamp washing-machine lightbulb wrench hammer",
        "خرید" to "shopping-bag shopping-cart basket package",
        "سلامت" to "heart-pulse pill stethoscope",
        "آموزش" to "graduation-cap book-open laptop",
        "سفر" to "plane train-front car-front map-pin globe",
        "پوشاک" to "shirt shopping-bag watch footprints",
        "قبض" to "receipt wifi lightbulb smartphone",
        "درآمد" to "wallet banknote coins hand-coins credit-card",
        "حقوق" to "wallet banknote hand-coins"
    )
    private fun norm(s: String) = s.lowercase().replace("ي", "ی").replace("ك", "ک")
        .replace(Regex("[^\\p{L}\\p{N}\\- ]"), " ").trim()
    fun rank(query: String, context: String = "", all: List<String> = TransactionCategoryRepo.availableIconKeys): List<String> {
        val q = norm(query); val c = norm(context)
        val words = (q.split(Regex("\\s+")) + c.split(Regex("\\s+"))).filter { it.length >= 2 }.distinct()
        val hints = categoryHints.entries.firstOrNull { (name, _) -> c.contains(norm(name)) || q.contains(norm(name)) }?.value.orEmpty().split(" ")
        return all.withIndex().sortedWith(compareByDescending<IndexedValue<String>> { item ->
            val terms = norm(keywords[item.value].orEmpty() + " " + item.value).split(Regex("\\s+"))
            var score = if (hints.contains(item.value)) 4 else 0
            words.forEach { word -> if (terms.contains(word)) score += 12 else if (terms.any { it.startsWith(word) || (word.startsWith(it) && it.length >= 3) }) score += 5 }
            if (q.isNotBlank() && norm(item.value).contains(q)) score += 10
            score
        }.thenBy { it.index }).map { it.value }
    }
}