package com.mohammedsamir.halaqati.ui.screens

import java.time.LocalDate

internal enum class ContributionQuoteKind { QURAN, HADITH }

internal data class ContributionQuote(
    val kind: ContributionQuoteKind,
    val text: String,
    val source: String,
    val focus: String,
)

/**
 * Curated offline collection of verified authentic Quranic verses and Hadiths
 * about charity (صدقة), sponsoring Quran learning, and encouraging good deeds.
 * Rotates deterministically by day/week without network calls.
 */
internal object ContributionQuotes {
    val all: List<ContributionQuote> = listOf(
        ContributionQuote(
            kind = ContributionQuoteKind.QURAN,
            text = "مَثَلُ الَّذِينَ يُنفِقُونَ أَمْوَالَهُمْ فِي سَبِيلِ اللَّهِ كَمَثَلِ حَبَّةٍ أَنبَتَتْ سَبْعَ سَنَابِلَ فِي كُلِّ سُنبُلَةٍ مِائَةُ حَبَّةٍ ۗ وَاللَّهُ يُضَاعِفُ لِمَن يَشَاءُ ۗ وَاللَّهُ وَاسِعٌ عَلِيمٌ",
            source = "سورة البقرة · ٢٦١",
            focus = "charity",
        ),
        ContributionQuote(
            kind = ContributionQuoteKind.HADITH,
            text = "«خَيْرُكُمْ مَنْ تَعَلَّمَ الْقُرْآنَ وَعَلَّمَهُ»",
            source = "صحيح البخاري · ٥٠٢٧",
            focus = "contests",
        ),
        ContributionQuote(
            kind = ContributionQuoteKind.QURAN,
            text = "لَن تَنَالُوا الْبِرَّ حَتَّىٰ تُنفِقُوا مِمَّا تُحِبُّونَ ۚ وَمَا تُنفِقُوا مِن شَيْءٍ فَإِنَّ اللَّهَ بِهِ عَلِيمٌ",
            source = "سورة آل عمران · ٩٢",
            focus = "charity",
        ),
        ContributionQuote(
            kind = ContributionQuoteKind.HADITH,
            text = "«إِذَا مَاتَ الإِنْسَانُ انْقَطَعَ عَنْهُ عَمَلُهُ إِلَّا مِنْ ثَلَاثَةٍ: إِلَّا مِنْ صَدَقَةٍ جَارِيَةٍ، أَوْ عِلْمٍ يُنْتَفَعُ بِهِ، أَوْ وَلَدٍ صَالِحٍ يَدْعُو لَهُ»",
            source = "صحيح مسلم · ١٦٣١",
            focus = "charity",
        ),
        ContributionQuote(
            kind = ContributionQuoteKind.QURAN,
            text = "وَمَا أَنفَقْتُم مِّن شَيْءٍ فَهُوَ يُخْلِفُهُ ۖ وَهُوَ خَيْرُ الرَّازِقِينَ",
            source = "سورة سبأ · ٣٩",
            focus = "charity",
        ),
        ContributionQuote(
            kind = ContributionQuoteKind.HADITH,
            text = "«مَنْ دَلَّ عَلَى خَيْرٍ فَلَهُ مِثْلُ أَجْرِ فَاعِلِهِ»",
            source = "صحيح مسلم · ١٨٩٣",
            focus = "contests",
        ),
        ContributionQuote(
            kind = ContributionQuoteKind.QURAN,
            text = "وَتَعَاوَنُوا عَلَى الْبِرِّ وَالتَّقْوَىٰ ۖ وَلَا تَعَاوَنُوا عَلَى الْإِثْمِ وَالْعُدْوَانِ",
            source = "سورة المائدة · ٢",
            focus = "all",
        ),
        ContributionQuote(
            kind = ContributionQuoteKind.HADITH,
            text = "«مَا نَقَصَتْ صَدَقَةٌ مِنْ مَالٍ»",
            source = "صحيح مسلم · ٢٥٨٨",
            focus = "charity",
        ),
        ContributionQuote(
            kind = ContributionQuoteKind.QURAN,
            text = "الَّذِينَ يُنفِقُونَ أَمْوَالَهُم بِاللَّيْلِ وَالنَّهَارِ سِرًّا وَعَلَانِيَةً فَلَهُمْ أَجْرُهُمْ عِندَ رَبِّهِمْ وَلَا خَوْفٌ عَلَيْهِمْ وَلَا هُمْ يَحْزَنُونَ",
            source = "سورة البقرة · ٢٧٤",
            focus = "charity",
        ),
        ContributionQuote(
            kind = ContributionQuoteKind.HADITH,
            text = "«مَا مِنْ يَوْمٍ يُصْبِحُ الْعِبَادُ فِيهِ إِلَّا مَلَكَانِ يَنْزِلَانِ، فَيَقُولُ أَحَدُهُمَا: اللَّهُمَّ أَعْطِ مُنْفِقًا خَلَفًا، وَيَقُولُ الْآخَرُ: اللَّهُمَّ أَعْطِ مُمْسِكًا تَلَفًا»",
            source = "متفق عليه · البخاري ١٤٤٢ · مسلم ١٠١٠",
            focus = "charity",
        ),
        ContributionQuote(
            kind = ContributionQuoteKind.QURAN,
            text = "إِنَّ الْمُصَّدِّقِينَ وَالْمُصَّدِّقَاتِ وَأَقْرَضُوا اللَّهَ قَرْضًا حَسَنًا يُضَاعَفُ لَهُمْ وَلَهُمْ أَجْرٌ كَرِيمٌ",
            source = "سورة الحديد · ١٨",
            focus = "charity",
        ),
        ContributionQuote(
            kind = ContributionQuoteKind.HADITH,
            text = "«اتَّقُوا النَّارَ وَلَوْ بِشِقِّ تَمْرَةٍ»",
            source = "متفق عليه · البخاري ١٤١٧ · مسلم ١٠١٦",
            focus = "charity",
        ),
        ContributionQuote(
            kind = ContributionQuoteKind.QURAN,
            text = "مَّن ذَا الَّذِي يُقْرِضُ اللَّهَ قَرْضًا حَسَنًا فَيُضَاعِفَهُ لَهُ أَضْعَافًا كَثِيرَةً ۚ وَاللَّهُ يَقْبِضُ وَيَبْسُطُ وَإِلَيْهِ تُرْجَعُونَ",
            source = "سورة البقرة · ٢٤٥",
            focus = "charity",
        ),
        ContributionQuote(
            kind = ContributionQuoteKind.HADITH,
            text = "«الصَّدَقَةُ بُرْهَانٌ»",
            source = "صحيح مسلم · ٢٢٣",
            focus = "charity",
        ),
    )

    fun daily(date: LocalDate = LocalDate.now()): ContributionQuote {
        val index = Math.floorMod(date.toEpochDay(), all.size.toLong()).toInt()
        return all[index]
    }

    fun weekly(date: LocalDate = LocalDate.now()): ContributionQuote {
        val index = Math.floorMod(date.toEpochDay() / 7L, all.size.toLong()).toInt()
        return all[index]
    }

    fun forReminder(focus: String, date: LocalDate = LocalDate.now()): ContributionQuote {
        val pool = when (focus) {
            "charity" -> all.filter { it.focus == "charity" }
            "contests" -> all.filter { it.focus == "contests" || it.focus == "all" }
            else -> all
        }.ifEmpty { all }
        val index = Math.floorMod(date.toEpochDay(), pool.size.toLong()).toInt()
        return pool[index]
    }
}
