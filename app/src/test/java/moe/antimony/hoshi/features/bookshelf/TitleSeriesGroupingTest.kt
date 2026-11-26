package moe.antimony.hoshi.features.bookshelf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TitleSeriesGroupingTest {
    private fun classify(vararg titles: String): Map<String, String> =
        discoverSeries(titles.map { DiscoveryBook(it, it, "同一著者") }).mapValues { it.value.name }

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
    fun anUnprintedSeriesNameCannotBePropagatedFromOtherBooks() {
        for (title in listOf("海辺の石", "海辺の　石")) {
            val matches = classify("海辺の雨 夜明け通信1", "海辺の霧 夜明け通信2", title, "海辺の風")
            assertEquals("夜明け通信", matches["海辺の雨 夜明け通信1"])
            assertEquals("海辺の", matches[title])
        }
    }

    @Test
    fun acceptsWrappedSeriesAtTheEndDespiteMissingOrCombinedCredits() {
        val books = listOf(DiscoveryBook("1", "冬の実験。 -大学研究部の記録１-", null),
            DiscoveryBook("2", "待ち遠しい春。 -大学研究部の記録２-", "甲、乙"),
            DiscoveryBook("3", "夏至と秋分。 -大学研究部の記録３-", "甲"))
        assertEquals(books.associate { it.id to "大学研究部の記録" }, discoverSeries(books).mapValues { it.value.name })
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
        assertEquals(titles.associateWith { "南天観測の" }, discoverSeries(books).mapValues { it.value.name })
    }

    @Test
    fun aStoreBonusIncludedWithAVolumeIsStillARegularBook() {
        val titles = arrayOf("夜空観測会 2", "夜空観測会 3 少女は『星』を見る【電子特典付き】")
        assertEquals(titles.associateWith { "夜空観測会" }, classify(*titles))
    }

    @Test
    fun differentEditionsOfOneTitleAreNotTwoWorks() {
        assertEquals(emptyMap<String, String>(), classify("海を歩く【通常版】", "海を歩く【特装版】"))
        assertEquals(emptyMap<String, String>(), classify("浅瀬の旅【復刻記念版】", "鳥の方角【復刻記念版】"))
    }

    @Test
    fun aCompleteNumberedTitleOutweighsOneOfItsRepeatedFragments() {
        val name = "銀河港 ~折り紙の国~"
        val titles = arrayOf("$name 1", "$name 2", "$name 10")
        assertEquals(titles.associateWith { name }, classify(*titles))
        val names = classify("夜の公園1", "夜の公園2", "夜の公園 ABC", "夜の公園 ABC2", "夜の公園 ABC3")
        assertEquals("夜の公園 ABC", names["夜の公園 ABC2"])
    }

    @Test
    fun aNumberOnSomeOtherWorkCannotOverrideACloserMatchOnThisOne() {
        val groups = classify("琥珀街1", "琥珀街2", "琥珀街 研究室 朝霧", "琥珀街 研究室 春風")
        assertEquals("琥珀街 研究室", groups["琥珀街 研究室 春風"])
    }

    @Test
    fun anEstablishedBranchWinsEvenWhenANewSubtitleTouchesItsClosingPunctuation() {
        for (separator in listOf("-", "~", "—")) {
            val parent = "Paper Atlas"
            val branch = "$parent ${separator}Far North$separator"
            val books = arrayOf("$parent I", "$parent II", "${branch}I", "${branch}II",
                "${branch}Companion East", "${branch}Companion 西風")
            val groups = classify(*books)
            assertEquals(books.take(2).associateWith { parent } + books.drop(2).associateWith { branch }, groups)
        }
    }

    @Test
    fun aQuotedSupplementFollowsItsIdentifiableSourceDespiteFormattingDifferences() {
        val series = "天球儀通信"
        val source = "薄明の港。 -${series}4-"
        val bonus = "『薄明の港。-${series}４-』限定書き下ろしショートストーリー"
        val titles = arrayOf(source, "雪の道。 -${series}5-", bonus)
        assertEquals(titles.associateWith { series }, classify(*titles))
        assertEquals(emptyMap<String, String>(), classify(source, bonus))
    }

    @Test
    fun numberedTitlesAndTheirDecimalVolumesDoNotMakeNestedSeries() {
        val name = "硝子の広場"
        val titles = arrayOf("$name 2", "$name 2.5", "$name 3", "$name 3.5", "$name 4")
        assertEquals(titles.associateWith { name }, classify(*titles))
    }

    @Test
    fun aLongerPhraseThatMerelyContainsASharedSubtitleIsNotItsBranch() {
        val name = "渡り鳥通信"
        val titles = arrayOf("薄暮の町 -$name-", "遅い春 -$name-", "遠き森 -$name-",
            "小さな庭 -$name- 別装: 2", "小さな庭 -$name- 別装: 4")
        assertEquals(titles.associateWith { name }, classify(*titles))
    }

    @Test
    fun internalBracketPairsRemainPartOfTheTitleWithOrWithoutANumber() {
        val name = "今日の便り(春の号)"
        val titles = arrayOf(name, "$name 2", "$name 3", "$name 附録", "$name 雑録")
        assertEquals(titles.associateWith { name }, classify(*titles))
    }

    @Test
    fun sharedStandaloneTailWorksWithOrWithoutOrdinalEvidence() {
        val books = listOf(DiscoveryBook("1", "夏の話 -雨上がり通信-", null),
            DiscoveryBook("2", "冬の日 -雨上がり通信-", "甲"))
        assertEquals(mapOf("1" to "雨上がり通信", "2" to "雨上がり通信"), discoverSeries(books).mapValues { it.value.name })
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
        assertEquals(books.take(3).associate { it.id to "風待ち観測所" }, discoverSeries(books).mapValues { it.value.name })
    }

    @Test
    fun aCompleteTitleCanMatchTheSamePhraseInADifferentPosition() {
        for (name in listOf("渡り鳥通信", "The Copper Orrery", "星际航行日志")) {
            val books = listOf(DiscoveryBook("1", name, null),
                DiscoveryBook("2", "Other Words 〈$name〉 Appendix", "Else"),
                DiscoveryBook("3", "Otherworldly", null))
            assertEquals(mapOf("1" to name, "2" to name), discoverSeries(books).mapValues { it.value.name })
        }
    }

    @Test
    fun aWeakEndingCanIdentifySeparateSeriesWithTheSameDisplayName() {
        val books = listOf("砂通信", "霧通信", "風通信", "雪通信", "花通信", "山通信").mapIndexed { i, name ->
            DiscoveryBook("$i", name, if (i < 3) "甲" else "乙")
        }
        val groups = discoverSeries(books)
        assertEquals(6, groups.size)
        assertEquals(2, groups.values.distinct().size)
        assertEquals(setOf("通信"), groups.values.map { it.name }.toSet())
    }

    @Test
    fun unrelatedLatinTitlesSharingAnArticleOrPartialWordRemainIndependent() {
        assertEquals(emptyMap<String, String>(), classify("The Ashes", "The Embers", "Astronomer", "Astronaut"))
    }

    @Test
    fun neitherAnOrdinalNorDuplicatePartsEstablishAWeakSeries() {
        assertEquals(emptyMap<String, String>(), classify("百年の夢 【第2巻】 照葉", "緑の部屋 【第2巻】 枝"))
        val groups = classify("砂通信 上", "砂通信 下", "雨通信")
        assertNull(groups["雨通信"])
    }

    @Test
    fun theSameEvidenceWorksWithDifferentNamesAndBookOrders() {
        val books = mutableListOf<DiscoveryBook>()
        val expected = mutableMapOf<String, String>()
        val left = listOf("Flint", "Copper", "Indigo", "Amber")
        val right = listOf("River", "Observatory", "Tower", "Garden")
        for (color in left) for (place in right) {
            val name = "$color $place"
            for ((i, title) in listOf(name, "Atlas of Clouds 〈$name〉", "$name Vol. 7").withIndex()) {
                val id = "$name-$i"
                books.add(DiscoveryBook(id, title, if (i == 0) null else "Contributor $i"))
                expected[id] = name
            }
        }
        val shuffled = books.shuffled(kotlin.random.Random(19))
        assertEquals(expected, discoverSeries(shuffled).mapValues { it.value.name })
    }
}
