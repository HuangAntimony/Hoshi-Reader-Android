package moe.antimony.hoshi.features.bookshelf

import org.junit.Assert.assertEquals
import org.junit.Test

class GroupVolumeDiscoveryTest {
    private fun volumes(group: String?, vararg titles: String): List<String?> {
        val books = titles.mapIndexed { index, title -> DiscoveryBook(index.toString(), title, null) }
        val groups = if (group == null) emptyMap() else books.associate { it.id to group }
        val result = discoverVolumes(books, groups)
        return books.map { result[it.id] }
    }

    @Test fun positionsCanBelongToDifferentTitleFragments() {
        assertEquals(listOf("4", "5", "6", "10", null), volumes("学園議事録",
            "委員会の四章 学園議事録4", "委員会の五彩", "委員会の六花",
            "委員会の十代 学園議事録10", "『委員会の五彩』BOOK☆WALKER限定ショートストーリー"))
        assertEquals(listOf("1", "2", "3"), volumes("寄り道",
            "本編 寄り道！", "本編 寄り道２回目！", "本編 寄り道３回目！"))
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
        val name = "ふつつかな悪女ではございますが"
        assertEquals(listOf("1", "2", "9", "12"), volumes(name,
            "$name　～雛宮蝶鼠とりかえ伝～【特典SS付】", "$name: 2　雛宮蝶鼠とりかえ伝【特典SS付】",
            "$name　～雛宮蝶鼠とりかえ伝～ 小冊子付特装版: 9【特典SS付】",
            "$name　～雛宮蝶鼠とりかえ伝～ 小冊子付特装版: 12【特典SS付】"))
        assertEquals(listOf("3", "4", null, null, null), volumes(null,
            "本の題. 3", "本の題 / 4", "資料 https://example.jp/2", "資料 https://example.jp/?page=4",
            "作品 ver.1.2.3"))
    }

    private fun firstVolume(vararg authors: String?): List<String?> {
        val titles = listOf("主題！ あぁ、女神さま", "主題！ 別題", "主題！2 続き", "主題！3 旅",
            "主題！4 空", "主題！5 雨")
        val books = titles.zip(authors.asList()).mapIndexed { i, (title, author) -> DiscoveryBook("$i", title, author) }
        val result = discoverVolumes(books, books.associate { it.id to "主題！" })
        return books.take(2).map { result[it.id] }
    }

    @Test fun recurringContributorsCanDistinguishOtherwiseAmbiguousFirstVolume() {
        assertEquals(listOf("1", null), firstVolume("暁 なつめ", "昼熊", "暁　なつめ、絵描", "暁 なつめ"))
        assertEquals(listOf("1", null), firstVolume("暁 なつめ", "昼熊、絵描",
            "暁　なつめ（著）、絵描（イラスト）", "著者：暁なつめ／イラスト：絵描"))
        assertEquals(listOf(null, null), firstVolume("暁 なつめ", null, "暁 なつめ", "暁 なつめ"))
        assertEquals(listOf(null, null), firstVolume("暁 なつめ", "暁 なつめ／絵描", "暁 なつめ", "暁 なつめ"))
        assertEquals(listOf(null, null), firstVolume("暁 なつめ", "昼熊", "暁 なつめ", "昼熊"))
        assertEquals(listOf(null, null), firstVolume("暁 なつめ", "昼熊", "暁 なつめ", "暁 なつめ", "昼熊", "昼熊"))
    }

    @Test fun uniqueUnnumberedSubtitleRequiresAnObservedVolumePosition() {
        assertEquals(listOf(null, "2", "3"), volumes("星の物語",
            "星の物語 雨", "星の物語 青空篇2", "星の物語 青空篇3"))
    }
}
