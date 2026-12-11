package com.example.data.telecom

data class TelecomLocationInfo(
    val province: String,
    val city: String,
    val operatorName: String,
    val networkType: String,
    val defaultLat: Double,
    val defaultLng: Double,
    val confidence: String
)

object TelecomPrefixLookup {

    fun lookupNumber(rawNumber: String): TelecomLocationInfo {
        val cleanNumber = rawNumber.replace("[^0-9+]".toRegex(), "")

        // Normalize standard Iranian prefixes: 0098 -> 0, +98 -> 0
        val normalized = when {
            cleanNumber.startsWith("+98") -> "0" + cleanNumber.substring(3)
            cleanNumber.startsWith("0098") -> "0" + cleanNumber.substring(4)
            cleanNumber.startsWith("98") && cleanNumber.length >= 10 -> "0" + cleanNumber.substring(2)
            else -> cleanNumber
        }

        // Mobile Numbers in Iran
        if (normalized.startsWith("09")) {
            return resolveIranianMobile(normalized)
        }

        // Landline Numbers in Iran
        if (normalized.startsWith("0")) {
            return resolveIranianLandline(normalized)
        }

        // International Calls
        if (cleanNumber.startsWith("+") || cleanNumber.startsWith("00")) {
            return resolveInternational(cleanNumber)
        }

        return TelecomLocationInfo(
            province = "نامشخص",
            city = "موقعیت محلی دستگاه",
            operatorName = "شبکه ناشناخته",
            networkType = "ناشناس",
            defaultLat = 35.6892,
            defaultLng = 51.3890,
            confidence = "تقریبی"
        )
    }

    private fun resolveIranianMobile(number: String): TelecomLocationInfo {
        if (number.length < 4) {
            return TelecomLocationInfo("ایران", "شبکه همراه", "اپراتور همراه", "سلولار", 35.6892, 51.3890, "ملی")
        }
        val prefix4 = number.substring(0, 4)
        val prefix3 = number.substring(0, 3)

        return when (prefix4) {
            "0912" -> TelecomLocationInfo("تهران و البرز", "تهران / کرج", "همراه اول (دائمی)", "4G/5G همراه", 35.6892, 51.3890, "بالا")
            "0910" -> TelecomLocationInfo("سراسری", "مرکز ارتباطات", "همراه اول (کشوری)", "4G/5G همراه", 35.6892, 51.3890, "کشوری")
            "0919" -> TelecomLocationInfo("تهران و البرز", "تهران و سمنان", "همراه اول (اعتباری)", "4G/5G همراه", 35.7000, 51.4000, "استانی")
            "0911" -> TelecomLocationInfo("مازندران و گیلان", "ساری / رشت / گرگان", "همراه اول (شمال)", "4G/5G همراه", 36.5659, 53.0586, "منطقه‌ای")
            "0913" -> TelecomLocationInfo("اصفهان و یزد", "اصفهان / یزد / کرمان", "همراه اول (مرکز)", "4G/5G همراه", 32.6546, 51.6680, "منطقه‌ای")
            "0914" -> TelecomLocationInfo("آذربایجان شرقی و غربی", "تبریز / ارومیه / اردبیل", "همراه اول (شمال غرب)", "4G/5G همراه", 38.0800, 46.2919, "منطقه‌ای")
            "0915" -> TelecomLocationInfo("خراسان رضوی", "مشهد / بیرجند / بجنورد", "همراه اول (شرق)", "4G/5G همراه", 36.2972, 59.6067, "منطقه‌ای")
            "0916" -> TelecomLocationInfo("خوزستان و لرستان", "اهواز / خرم‌آباد / ایلام", "همراه اول (جنوب غرب)", "4G/5G همراه", 31.3183, 48.6706, "منطقه‌ای")
            "0917" -> TelecomLocationInfo("فارس و بوشهر", "شیراز / بندرعباس / بوشهر", "همراه اول (جنوب)", "4G/5G همراه", 29.5918, 52.5837, "منطقه‌ای")
            "0918" -> TelecomLocationInfo("کرمانشاه و همدان", "کرمانشاه / همدان / سنندج", "همراه اول (غرب)", "4G/5G همراه", 34.3277, 47.0778, "منطقه‌ای")
            "0920", "0921", "0922", "0923" -> TelecomLocationInfo("سراسری", "پوشش ملی", "رایتل (Rightel)", "4G/LTE", 35.6892, 51.3890, "کشوری")
            "0998" -> TelecomLocationInfo("سراسری", "داده همراه", "شاتل موبایل", "4G/LTE", 35.6892, 51.3890, "کشوری")
            "0999" -> TelecomLocationInfo("سراسری", "شبکه سازمانی", "سامانتل / آپادانا", "MVNO", 35.6892, 51.3890, "کشوری")
            else -> {
                if (prefix3 in listOf("093", "090")) {
                    TelecomLocationInfo("سراسری", "شبکه ملی", "ایرانسل (MTN Irancell)", "4G/5G همراه", 35.6892, 51.3890, "کشوری")
                } else {
                    TelecomLocationInfo("ایران", "شبکه سیار", "اپراتور تلفن همراه", "سلولار", 35.6892, 51.3890, "کشوری")
                }
            }
        }
    }

    private fun resolveIranianLandline(number: String): TelecomLocationInfo {
        if (number.length < 3) {
            return TelecomLocationInfo("ایران", "تلفن ثابت", "شرکت مخابرات ایران", "PSTN ثابت", 35.6892, 51.3890, "استانی")
        }
        val code3 = number.substring(0, 3)

        return when (code3) {
            "021" -> TelecomLocationInfo("تهران", "تهران", "مخابرات استان تهران", "تلفن ثابت", 35.6892, 51.3890, "دقیق (شهری)")
            "026" -> TelecomLocationInfo("البرز", "کرج", "مخابرات استان البرز", "تلفن ثابت", 35.8327, 50.9915, "دقیق (شهری)")
            "031" -> TelecomLocationInfo("اصفهان", "اصفهان", "مخابرات استان اصفهان", "تلفن ثابت", 32.6546, 51.6680, "دقیق (شهری)")
            "051" -> TelecomLocationInfo("خراسان رضوی", "مشهد", "مخابرات استان خراسان رضوی", "تلفن ثابت", 36.2972, 59.6067, "دقیق (شهری)")
            "071" -> TelecomLocationInfo("فارس", "شیراز", "مخابرات استان فارس", "تلفن ثابت", 29.5918, 52.5837, "دقیق (شهری)")
            "041" -> TelecomLocationInfo("آذربایجان شرقی", "تبریز", "مخابرات آذربایجان شرقی", "تلفن ثابت", 38.0800, 46.2919, "دقیق (شهری)")
            "013" -> TelecomLocationInfo("گیلان", "رشت", "مخابرات استان گیلان", "تلفن ثابت", 37.2809, 49.5924, "دقیق (شهری)")
            "011" -> TelecomLocationInfo("مازندران", "ساری / بابل", "مخابرات استان مازندران", "تلفن ثابت", 36.5659, 53.0586, "دقیق (شهری)")
            "061" -> TelecomLocationInfo("خوزستان", "اهواز", "مخابرات استان خوزستان", "تلفن ثابت", 31.3183, 48.6706, "دقیق (شهری)")
            "081" -> TelecomLocationInfo("همدان", "همدان", "مخابرات استان همدان", "تلفن ثابت", 34.7989, 48.5150, "دقیق (شهری)")
            "083" -> TelecomLocationInfo("کرمانشاه", "کرمانشاه", "مخابرات استان کرمانشاه", "تلفن ثابت", 34.3277, 47.0778, "دقیق (شهری)")
            "034" -> TelecomLocationInfo("کرمان", "کرمان", "مخابرات استان کرمان", "تلفن ثابت", 30.2839, 57.0834, "دقیق (شهری)")
            "035" -> TelecomLocationInfo("یزد", "یزد", "مخابرات استان یزد", "تلفن ثابت", 31.8974, 54.3569, "دقیق (شهری)")
            "076" -> TelecomLocationInfo("هرمزگان", "بندرعباس", "مخابرات استان هرمزگان", "تلفن ثابت", 27.1832, 56.2666, "دقیق (شهری)")
            "077" -> TelecomLocationInfo("بوشهر", "بوشهر", "مخابرات استان بوشهر", "تلفن ثابت", 28.9234, 50.8203, "دقیق (شهری)")
            "044" -> TelecomLocationInfo("آذربایجان غربی", "ارومیه", "مخابرات آذربایجان غربی", "تلفن ثابت", 37.5527, 45.0761, "دقیق (شهری)")
            "045" -> TelecomLocationInfo("اردبیل", "اردبیل", "مخابرات استان اردبیل", "تلفن ثابت", 38.2498, 48.2933, "دقیق (شهری)")
            "024" -> TelecomLocationInfo("زنجان", "زنجان", "مخابرات استان زنجان", "تلفن ثابت", 36.6736, 48.4787, "دقیق (شهری)")
            "028" -> TelecomLocationInfo("قزوین", "قزوین", "مخابرات استان قزوین", "تلفن ثابت", 36.2688, 50.0041, "دقیق (شهری)")
            "025" -> TelecomLocationInfo("قم", "قم", "مخابرات استان قم", "تلفن ثابت", 34.6401, 50.8764, "دقیق (شهری)")
            "023" -> TelecomLocationInfo("سمنان", "سمنان", "مخابرات استان سمنان", "تلفن ثابت", 35.5769, 53.3971, "دقیق (شهری)")
            "054" -> TelecomLocationInfo("سیستان و بلوچستان", "زاهدان", "مخابرات سیستان و بلوچستان", "تلفن ثابت", 29.4963, 60.8629, "دقیق (شهری)")
            "056" -> TelecomLocationInfo("خراسان جنوبی", "بیرجند", "مخابرات خراسان جنوبی", "تلفن ثابت", 32.8663, 59.2211, "دقیق (شهری)")
            "058" -> TelecomLocationInfo("خراسان شمالی", "بجنورد", "مخابرات خراسان شمالی", "تلفن ثابت", 37.4747, 57.3290, "دقیق (شهری)")
            "017" -> TelecomLocationInfo("گلستان", "گرگان", "مخابرات استان گلستان", "تلفن ثابت", 36.8427, 54.4439, "دقیق (شهری)")
            "066" -> TelecomLocationInfo("لرستان", "خرم‌آباد", "مخابرات استان لرستان", "تلفن ثابت", 33.4647, 48.3390, "دقیق (شهری)")
            "084" -> TelecomLocationInfo("ایلام", "ایلام", "مخابرات استان ایلام", "تلفن ثابت", 33.6374, 46.4227, "دقیق (شهری)")
            "087" -> TelecomLocationInfo("کردستان", "سنندج", "مخابرات استان کردستان", "تلفن ثابت", 35.3144, 46.9961, "دقیق (شهری)")
            "086" -> TelecomLocationInfo("مرکزی", "اراک", "مخابرات استان مرکزی", "تلفن ثابت", 34.0954, 49.7013, "دقیق (شهری)")
            "038" -> TelecomLocationInfo("چهارمحال و بختیاری", "شهرکرد", "مخابرات چهارمحال", "تلفن ثابت", 32.3256, 50.8644, "دقیق (شهری)")
            "074" -> TelecomLocationInfo("کهگیلویه و بویراحمد", "یاسوج", "مخابرات کهگیلویه", "تلفن ثابت", 30.6684, 51.5876, "دقیق (شهری)")
            else -> TelecomLocationInfo("ایران", "نامشخص", "تلفن ثابت کشوری", "PSTN", 35.6892, 51.3890, "تقریبی")
        }
    }

    private fun resolveInternational(number: String): TelecomLocationInfo {
        val clean = number.removePrefix("+").removePrefix("00")
        return when {
            clean.startsWith("1") -> TelecomLocationInfo("آمریکا و کانادا", "ایالات متحده / کانادا", "North American Telecom", "بین‌المللی", 37.0902, -95.7129, "بین‌المللی")
            clean.startsWith("44") -> TelecomLocationInfo("انگلستان", "لندن و بریتانیا", "BT / Vodafone UK", "بین‌المللی", 51.5074, -0.1278, "بین‌المللی")
            clean.startsWith("49") -> TelecomLocationInfo("آلمان", "برلین و آلمان", "Deutsche Telekom", "بین‌المللی", 52.5200, 13.4050, "بین‌المللی")
            clean.startsWith("971") -> TelecomLocationInfo("امارات متحده عربی", "دبی / ابوظبی", "Etisalat / du", "بین‌المللی", 25.2048, 55.2708, "بین‌المللی")
            clean.startsWith("90") -> TelecomLocationInfo("ترکیه", "استانبول / آنکارا", "Turkcell / Turk Telekom", "بین‌المللی", 41.0082, 28.9784, "بین‌المللی")
            clean.startsWith("33") -> TelecomLocationInfo("فرانسه", "پاریس", "Orange France", "بین‌المللی", 48.8566, 2.3522, "بین‌المللی")
            else -> TelecomLocationInfo("خارج از کشور", "تماس بین‌الملل", "اپراتور بین‌المللی", "International", 25.0, 45.0, "بین‌المللی")
        }
    }
}
