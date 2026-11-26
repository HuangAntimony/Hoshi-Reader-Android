package moe.antimony.hoshi.features.bookshelf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TitleSeriesGroupingTest {
    private fun classify(vararg titles: String): Map<String, String> =
        discoverSeries(titles.map { DiscoveryBook(it, it, "同一著者") })

    @Test
    fun keepsUnnumberedTitlePatternsAndTheirFinalParticles() {
        val titles = arrayOf("月世界の憂鬱", "月世界の溜息", "月世界の退屈")
        assertEquals(titles.associateWith { "月世界の" }, classify(*titles))
    }

    @Test
    fun waitsForThreeIndependentHeadsBeforeUsingShortSuffix() {
        assertEquals(emptyMap<String, String>(), classify("化物語", "傷物語"))
        assertEquals(emptyMap<String, String>(), classify("化物語", "化物語", "傷物語"))
        val titles = arrayOf("化物語", "傷物語", "鳥物語")
        assertEquals(titles.associateWith { "物語" }, classify(*titles))
    }

    @Test
    fun favorsTheSupportedBranchButNotAnAccidentalCommonDigit() {
        val groups = classify("太陽の王国！ 1", "太陽の王国！ 10", "太陽の王国！ 11", "太陽の王国！ 外歩き！",
            "太陽の王国！ 外歩き２回目！", "太陽の王国！ 外歩き３回目！")
        assertEquals(3, groups.values.count { it == "太陽の王国!" })
        assertEquals(3, groups.values.count { it.endsWith("外歩き") })
    }

    @Test
    fun takesRepeatedNumberedTailAndPropagatesItsShortTitlePattern() {
        val titles = arrayOf("研究部の一日 碧色大学観察記1", "研究部の二夜 碧色大学観察記2", "研究部の三月")
        assertEquals(titles.associateWith { "碧色大学観察記" }, classify(*titles))
    }

    @Test
    fun acceptsWrappedSeriesAtTheEndDespiteMissingOrCombinedCredits() {
        val books = listOf(DiscoveryBook("1", "冬の実験。 -大学研究部の記録１-", null),
            DiscoveryBook("2", "待ち遠しい春。 -大学研究部の記録２-", "甲、乙"),
            DiscoveryBook("3", "夏至と秋分。 -大学研究部の記録３-", "甲"))
        assertEquals(books.associate { it.id to "大学研究部の記録" }, discoverSeries(books))
        assertEquals(discoverSeries(books), discoverSeries(books.reversed()))
    }

    @Test
    fun aBonusCannotValidateItsOnlySource() {
        val work = "架空の冒険"
        val bonus = "『架空の冒険』BOOK☆WALKER限定書き下ろしショートストーリー"
        assertNull(classify(work, bonus)[work])
        assertEquals(work, classify(work, bonus, "架空の冒険２")[bonus])
    }

    @Test
    fun fullTitleShapeCanOutweighConflictingOrUnreadableCredits() {
        val titles = listOf("南天観測の春", "南天観測の夏", "南天観測の冬")
        val credits = listOf(null, "甲乙", "別の人")
        val books = titles.zip(credits) { title, author -> DiscoveryBook(title, title, author) }
        assertEquals(titles.associateWith { "南天観測の" }, discoverSeries(books))
    }

    @Test
    fun aStoreBonusIncludedWithAVolumeIsStillARegularBook() {
        val titles = arrayOf("夜空観測会 2", "夜空観測会 3 少女は『星』を見る【電子特典付き】")
        assertEquals(titles.associateWith { "夜空観測会" }, classify(*titles))
    }

    @Test
    fun editionsMovingTheSubtitleInFrontOfTheVolumeStayTogether() {
        val titles = arrayOf("青色の世界: 2 ~庭園の記録~", "青色の世界: 3 ~庭園の記録~",
            "青色の世界 ~庭園の記録~", "青色の世界 ~庭園の記録~ 小冊子付特装版: 4",
            "青色の世界 ~庭園の記録~ 小冊子付特装版: 5")
        assertEquals(titles.associateWith { "青色の世界" }, classify(*titles))
    }

    @Test
    fun sharedStandaloneTailWorksWithOrWithoutOrdinalEvidence() {
        val books = listOf(DiscoveryBook("1", "夏の話 -デルタ大学ノート-", null),
            DiscoveryBook("2", "冬の日 -デルタ大学ノート-", "甲"))
        assertEquals(mapOf("1" to "デルタ大学ノート", "2" to "デルタ大学ノート"), discoverSeries(books))
    }

    @Test
    fun recognizesAnExactMiddleSeriesNameWithIndependentTitlesAndConflictingCredits() {
        val books = listOf(
            DiscoveryBook("1", "冬の実験 【風待ち観測所】 春風", null),
            DiscoveryBook("2", "夏の庭 【風待ち観測所】 夕立", "別の人"),
            DiscoveryBook("3", "夏至の日 風待ち観測所 土砂降り", "甲、乙"),
            DiscoveryBook("4", "星色の唄 【改訂増補版】 午後", "別の人"),
            DiscoveryBook("5", "届かなかった手紙 【改訂増補版】 朝", "別の人"),
        )
        assertEquals(books.take(3).associate { it.id to "風待ち観測所" }, discoverSeries(books))
    }
}
