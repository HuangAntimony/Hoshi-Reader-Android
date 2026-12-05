package moe.antimony.hoshi.features.bookshelf

import org.junit.Assert.assertEquals
import org.junit.Test

class GroupVolumeDiscoveryTest {
    private fun volumes(group: String?, vararg titles: String): List<String?> {
        val books = titles.mapIndexed { index, title -> DiscoveryBook(index.toString(), title, null) }
        val groups = if (group == null) emptyMap() else books.associate { it.id to DiscoverySeries(group) }
        val result = discoverVolumes(books, groups)
        return books.map { result[it.id] }
    }

    @Test fun positionsCanBelongToDifferentTitleFragments() {
        assertEquals(listOf("4", "5", "6", "10", null), volumes("学園議事録",
            "委員会の四章 学園議事録4", "委員会の五彩", "委員会の六花",
            "委員会の十代 学園議事録10", "『委員会の五彩』BOOK☆WALKER限定ショートストーリー"))
        assertEquals(listOf("1", "2", "3"), volumes("野外観測",
            "野外観測！", "野外観測２回目！", "野外観測３回目！"))
        assertEquals(listOf("2", "4"), volumes("研究ノート",
            "各巻の題 -研究ノート２-", "別題 -研究ノート４-"))
    }

    @Test fun staticNumbersAndUnnumberedTitlesAreNotAnOrder() {
        assertEquals(listOf("1", "3"), volumes("ある物語90", "ある物語90", "ある物語90　その３"))
        assertEquals(listOf("1", "3"), volumes("ある物語3.5", "ある物語3.5", "ある物語3.5　その３"))
        assertEquals(listOf(null, null, null), volumes("夢の物語は",
            "夢の物語はバニーの夢", "夢の物語は少女の夢", "夢の物語は先輩の夢"))
        assertEquals(listOf("1", "2", "7"), volumes("異世界へ！",
            "異世界へ！ あぁ、女神さま", "異世界へ！2 中二病", "異世界へ！　7　億千万の花嫁"))
    }

    @Test fun groupNamesCanContainSideStoryMarkersAndSubtitlesCanContainPartNumbers() {
        assertEquals(listOf("1", "2"), volumes("物語 外伝 空の旅",
            "物語 外伝 空の旅", "物語 外伝 空の旅2"))
        assertEquals(listOf("1", "2", "1"), volumes("星の物語",
            "星の物語 第一部 王子の旅Ⅰ", "星の物語 第一部 王子の旅Ⅱ", "星の物語 第二部 王女の旅Ⅰ"))
    }

    @Test fun standaloneAndCompositeLabels() {
        assertEquals(listOf("12", "3", "1–3", "上", "4 下", null), volumes(null,
            "作品 第拾弐巻", "作品 Ⅲ", "作品 １〜３巻合本版", "小説〈上〉 副題",
            "作品4（下）", "『作品8』BOOK☆WALKER限定特典SS"))
        assertEquals(listOf("1", "5", null), volumes("A Memory",
            "A Memory I 青い影", "A Memory V 銀の月", "A Memory Extra 特別編"))
    }

    @Test fun titleSeparatorsAllowVolumesButUrlsAndVersionComponentsDoNot() {
        val name = "遥かな山脈"
        assertEquals(listOf("1", "2", "9", "12"), volumes(name,
            "$name 【通常版】", "$name: 2 峡谷", "$name: 9 湖水【特典SS付】", "$name: 12 滝【特装版】"))
        assertEquals(listOf("3", "4", null, null, null), volumes(null,
            "本の題. 3", "本の題 / 4", "資料 https://example.jp/2", "資料 https://example.jp/?page=4",
            "作品 ver.1.2.3"))
    }

    @Test fun recurringAuthorsDistinguishTwoOtherwisePlausibleFirstVolumes() {
        val titles = listOf("石橋観察所 川の旅", "石橋観察所 雪の旅", "石橋観察所2 湖", "石橋観察所3 運河")
        fun firstVolumes(vararg authors: String?, numberedTitles: List<String> = titles): List<String?> {
            val books = numberedTitles.mapIndexed { i, title -> DiscoveryBook("$i", title, authors[i]) }
            val labels = discoverVolumes(books, books.associate { it.id to DiscoverySeries("石橋観察所") })
            return books.take(2).map { labels[it.id] }
        }
        assertEquals(listOf("1", null), firstVolumes("共 通", "別名／イラスト：画家", "著者：共通、画家（イラスト）", "共　通"))
        assertEquals(listOf(null, null), firstVolumes("共通", null, "共通", "共通"))
        assertEquals(listOf(null, null), firstVolumes("共通", "共通", "共通", "共通"))
        assertEquals(listOf(null, null), firstVolumes("共通", "別名", "共通", "別名"))
        assertEquals(listOf(null, null), firstVolumes("共通", "別名", "共通", "共通",
            numberedTitles = titles.take(3) + "石橋観察所2 湖【特装版】"))
    }

    @Test fun subtitledFirstVolumeUsesTheNumberedSeriesHeading() {
        val name = "夜の観測所"
        assertEquals(listOf("1", "2", null, null), volumes(name,
            "$name 雨の街【電子特別版】", "$name 第2巻 星空", "『$name 雨の街』購入特典", "$name 画集"))
        assertEquals(listOf(null, "1", "2"), volumes(name,
            "$name 雨の街", "$name 第1巻 風", "$name 第2巻 星空"))
        assertEquals(listOf(null, "2", "3"), volumes(name,
            "$name 第4巻 第5巻", "$name 第2巻 星空", "$name 第3巻 月"))
    }

    @Test fun anExplicitVolumeEditReplacesItsEvidenceForTheRestOfTheSeries() {
        val titles = listOf("夜の観測所 雨の街", "夜の観測所 2 星空", "夜の観測所 3 月")
        val books = titles.mapIndexed { i, title -> DiscoveryBook(i.toString(), title, null) }
        val groups = books.associate { it.id to DiscoverySeries("夜の観測所") }
        fun labels(vararg edits: Pair<String, String>): List<String?> {
            val volumes = discoverVolumes(books, groups, edits.toMap())
            return books.map { volumes[it.id] }
        }
        assertEquals(listOf("1", "2", "3"), labels())
        assertEquals(listOf(null, "１-３", "3"), labels("1" to "１-３"))
        assertEquals(listOf(null, null, "序章"), labels("1" to "", "2" to "序章"))
        assertEquals(listOf(null, "2", "3"), labels("0" to ""))
    }

    @Test fun standardNumeralsAndConflictingVolumeMarkersAreIndependentOfBookVocabulary() {
        assertEquals(listOf("74", "2001", null), volumes(null,
            "Starfield Vol. LXXIV", "古卷 第2001巻", "流域 第2巻 第3巻"))
        assertEquals(listOf("1", "2", "3"), volumes("水上観測所",
            "水上観測所 月の旅", "水上観測所 2 月の旅", "水上観測所 3 火の旅"))
    }

    @Test fun uniqueUnnumberedSubtitleRequiresAnObservedVolumePosition() {
        assertEquals(listOf(null, "2", "3"), volumes("星の物語",
            "星の物語 雨", "星の物語 青空篇2", "星の物語 青空篇3"))
    }

    @Test fun inferredFirstVolumeDoesNotDependOnHowTheSequelsWriteTheirNumbers() {
        for ((four, six) in listOf("四" to "六", "4" to "6", "Ⅳ" to "Ⅵ")) {
            assertEquals(listOf("1", "4", "6"), volumes("街の",
                "街の風景", "街の${four}季", "街の${six}景"))
        }
    }

    @Test fun ordinaryWordsAndPublicationDatesAreNotExplicitOrdinals() {
        assertEquals(listOf(null, null, null, null, null, "1002"), volumes(null,
            "Vitamin C", "第2次探検隊", "年代記 1990–2001", "資料 https://example.org/1-3", "朝の支度2回目", "資料 第千二巻"))
    }

    @Test fun recurrentSubdivisionsCanBeBookOrdinalsWhenNoSeparateOrdinalExists() {
        assertEquals(listOf("4", "6"), volumes("丘の郵便局", "丘の郵便局 第四章 砂の丘", "丘の郵便局 第六章 雨の島"))
        assertEquals(listOf(null, null), volumes(null, "鉄道日誌 MC ～夜行便～", "Second Avenue 第2次調査"))
        assertEquals(listOf("1", "2"), volumes("雨の町", "雨の町 第一章 砂 I", "雨の町 第二章 空 II"))
    }
}
