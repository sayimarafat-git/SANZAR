package com.sanzar.app.core

import com.sanzar.app.data.model.DictionaryEntry
import java.text.Normalizer
import java.util.Locale

enum class WritingStudioKind { LATIN, HANZI, BANGLA }

data class DictionaryLanguageMeta(
    val code: String,
    val dbCode: String,
    val label: String,
    val nativeLabel: String,
    val short: String,
    val levelLabel: String,
    val levels: List<String>,
    val ttsLocale: Locale,
    val writingStudio: WritingStudioKind,
    val alwaysVisible: Boolean
)

object SanzarLanguages {
    val BIPA_CEFR_LEVELS: List<String> = listOf(
        "BIPA 1 / A1",
        "BIPA 2 / A2",
        "BIPA 3 / B1",
        "BIPA 4 / B2",
        "BIPA 5 / C1"
    )

    val HSK_LEVELS: List<String> = listOf(
        "HSK 1", "HSK 2", "HSK 3", "HSK 4", "HSK 5", "HSK 6"
    )

    val CEFR_LEVELS: List<String> = listOf("A1", "A2", "B1", "B2", "C1")

    val ALL_LEVEL_OPTIONS: List<String> = listOf("") + HSK_LEVELS + CEFR_LEVELS + BIPA_CEFR_LEVELS

    val UI_LANGUAGES: List<Pair<String, String>> = listOf(
        "bn" to "বাংলা",
        "en" to "English",
        "zh" to "中文",
        "id" to "Bahasa Indonesia"
    )

    val DICTIONARY_LANGUAGES: List<DictionaryLanguageMeta> = listOf(
        DictionaryLanguageMeta(
            code = "en",
            dbCode = "en",
            label = "English",
            nativeLabel = "English",
            short = "EN",
            levelLabel = "CEFR Level",
            levels = CEFR_LEVELS,
            ttsLocale = Locale.US,
            writingStudio = WritingStudioKind.LATIN,
            alwaysVisible = true
        ),
        DictionaryLanguageMeta(
            code = "zh-Hans",
            dbCode = "zh",
            label = "Chinese",
            nativeLabel = "简体中文",
            short = "中文",
            levelLabel = "HSK Level",
            levels = HSK_LEVELS,
            ttsLocale = Locale.SIMPLIFIED_CHINESE,
            writingStudio = WritingStudioKind.HANZI,
            alwaysVisible = true
        ),
        DictionaryLanguageMeta(
            code = "bn",
            dbCode = "bn",
            label = "Bangla",
            nativeLabel = "বাংলা",
            short = "BN",
            levelLabel = "CEFR Level",
            levels = CEFR_LEVELS,
            ttsLocale = Locale("bn", "BD"),
            writingStudio = WritingStudioKind.BANGLA,
            alwaysVisible = false
        ),
        DictionaryLanguageMeta(
            code = "id",
            dbCode = "id",
            label = "Indonesian",
            nativeLabel = "Bahasa Indonesia",
            short = "ID",
            levelLabel = "BIPA / CEFR Level",
            levels = BIPA_CEFR_LEVELS,
            ttsLocale = Locale("id", "ID"),
            writingStudio = WritingStudioKind.LATIN,
            alwaysVisible = false
        )
    )

    fun getLanguage(codeOrDbCode: String): DictionaryLanguageMeta? {
        val norm = codeOrDbCode.trim().lowercase()
        return DICTIONARY_LANGUAGES.firstOrNull {
            it.code.lowercase() == norm || it.dbCode.lowercase() == norm
        }
    }

    fun shortLabel(code: String): String = getLanguage(code)?.short ?: "EN"

    fun fullLabel(code: String): String = getLanguage(code)?.nativeLabel ?: "English"

    fun canonicalCode(code: String): String = getLanguage(code)?.code ?: "en"

    fun ttsLocale(code: String): Locale = getLanguage(code)?.ttsLocale ?: Locale.US

    fun levelsForFilter(langFilter: String): List<String> {
        if (langFilter == "all") return ALL_LEVEL_OPTIONS
        val meta = getLanguage(langFilter) ?: return ALL_LEVEL_OPTIONS
        return listOf("") + meta.levels
    }

    fun getEntryMeaning(entry: DictionaryEntry, code: String): String {
        val dbCode = if (code == "zh-Hans") "zh" else code
        val fromMap = entry.meanings[dbCode]?.ifBlank { null } ?: entry.meanings[code]?.ifBlank { null }
        if (fromMap != null) return fromMap
        return when (code) {
            "en" -> entry.meaningEn
            "zh-Hans", "zh" -> entry.meaningZh
            "bn" -> entry.meaningBn
            "id" -> entry.meaningId
            else -> ""
        }
    }

    /**
     * Mirrors apps/web/src/lib/languages.ts:
     * EN + ZH always visible when non-empty; regional languages (BN, ID) shown only when
     * matching UI/profile locale, explicit translation target, active filter, or search query (>= 2 chars).
     */
    fun getVisibleMeaningLanguages(
        entry: DictionaryEntry,
        uiLang: String,
        profileLocale: String? = null,
        selectedTargetLang: String? = null,
        langFilter: String = "all",
        searchQuery: String = ""
    ): List<DictionaryLanguageMeta> {
        val trimmed = searchQuery.trim().lowercase()
        return DICTIONARY_LANGUAGES.filter { lang ->
            val meaning = getEntryMeaning(entry, lang.code).trim()
            if (meaning.isEmpty()) return@filter false
            if (lang.alwaysVisible) return@filter true

            val matchesNative = uiLang == lang.dbCode || uiLang == lang.code ||
                profileLocale == lang.dbCode || profileLocale == lang.code
            val matchesTarget = selectedTargetLang == lang.code || selectedTargetLang == lang.dbCode
            val matchesFilter = langFilter == lang.code || langFilter == lang.dbCode
            val matchesSearch = trimmed.length >= 2 && meaning.lowercase().contains(trimmed)

            matchesNative || matchesTarget || matchesFilter || matchesSearch
        }
    }

    fun getDefaultTargetLang(uiLang: String): String = when (uiLang) {
        "bn" -> "bn"
        "id" -> "id"
        "zh" -> "zh-Hans"
        else -> "en"
    }

    private val PINYIN_SYLLABLES = setOf(
        "a","ai","an","ang","ao","ba","bai","ban","bang","bao","bei","ben","beng","bi","bian","biao","bie","bin","bing","bo","bu",
        "ca","cai","can","cang","cao","ce","cen","ceng","cha","chai","chan","chang","chao","che","chen","cheng","chi","chong","chou","chu","chua","chuai","chuan","chuang","chui","chun","chuo","ci","cong","cou","cu","cuan","cui","cun","cuo",
        "da","dai","dan","dang","dao","de","dei","den","deng","di","dia","dian","diao","die","ding","diu","dong","dou","du","duan","dui","dun","duo",
        "e","ei","en","eng","er","fa","fan","fang","fei","fen","feng","fo","fou","fu",
        "ga","gai","gan","gang","gao","ge","gei","gen","geng","gong","gou","gu","gua","guai","guan","guang","gui","gun","guo",
        "ha","hai","han","hang","hao","he","hei","hen","heng","hong","hou","hu","hua","huai","huan","huang","hui","hun","huo",
        "ji","jia","jian","jiang","jiao","jie","jin","jing","jiong","jiu","ju","juan","jue","jun",
        "ka","kai","kan","kang","kao","ke","kei","ken","keng","kong","kou","ku","kua","kuai","kuan","kuang","kui","kun","kuo",
        "la","lai","lan","lang","lao","le","lei","leng","li","lia","lian","liang","liao","lie","lin","ling","liu","lo","long","lou","lu","luan","lue","lun","luo","lv","lve",
        "ma","mai","man","mang","mao","me","mei","men","meng","mi","mian","miao","mie","min","ming","miu","mo","mou","mu",
        "na","nai","nan","nang","nao","ne","nei","nen","neng","ni","nian","niang","niao","nie","nin","ning","niu","nong","nou","nu","nuan","nue","nuo","nv","nve",
        "o","ou","pa","pai","pan","pang","pao","pei","pen","peng","pi","pian","piao","pie","pin","ping","po","pou","pu",
        "qi","qia","qian","qiang","qiao","qie","qin","qing","qiong","qiu","qu","quan","que","qun",
        "ran","rang","rao","re","ren","reng","ri","rong","rou","ru","rua","ruan","rui","run","ruo",
        "sa","sai","san","sang","sao","se","sen","seng","sha","shai","shan","shang","shao","she","shei","shen","sheng","shi","shou","shu","shua","shuai","shuan","shuang","shui","shun","shuo","si","song","sou","su","suan","sui","sun","suo",
        "ta","tai","tan","tang","tao","te","tei","teng","ti","tian","tiao","tie","ting","tong","tou","tu","tuan","tui","tun","tuo",
        "wa","wai","wan","wang","wei","wen","weng","wo","wu",
        "xi","xia","xian","xiang","xiao","xie","xin","xing","xiong","xiu","xu","xuan","xue","xun",
        "ya","yan","yang","yao","ye","yi","yin","ying","yo","yong","you","yu","yuan","yue","yun",
        "za","zai","zan","zang","zao","ze","zei","zen","zeng","zha","zhai","zhan","zhang","zhao","zhe","zhei","zhen","zheng","zhi","zhong","zhou","zhu","zhua","zhuai","zhuan","zhuang","zhui","zhun","zhuo","zi","zong","zou","zu","zuan","zui","zun","zuo"
    )

    private val COMMON_EN_ID_WORDS = setOf(
        "a","an","am","as","at","be","by","do","go","he","hi","in","is","it","me","my","no","of","on","or","so","to","up","us","we",
        "hello","world","good","morning","night","thank","thanks","please","sorry","water","food","book","time","love","home","work",
        "name","study","learn","school","teacher","student","friend","family","happy","today","tomorrow","terima","kasih","selamat",
        "pagi","malam","saya","kamu","apa","kabar","tidak","bagus","buku","belajar","rumah"
    )

    private fun segmentPinyinCount(token: String): Int {
        val clean = Normalizer.normalize(token.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("[\\u0300-\\u036f]"), "")
            .replace(Regex("[1-5]"), "")
        if (clean.isEmpty() || !clean.all { it in 'a'..'z' }) return 0
        val n = clean.length
        val dp = IntArray(n + 1)
        dp[0] = 1
        for (i in 0 until n) {
            if (dp[i] == 0) continue
            for (len in 1..6) {
                if (i + len > n) break
                if (PINYIN_SYLLABLES.contains(clean.substring(i, i + len))) {
                    val next = dp[i] + 1
                    if (dp[i + len] == 0 || next < dp[i + len]) dp[i + len] = next
                }
            }
        }
        return if (dp[n] > 0) dp[n] - 1 else 0
    }

    fun isLikelyPinyin(text: String): Boolean {
        val s = text.trim()
        if (s.isEmpty()) return false
        if (Regex("[āáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜü]").containsMatchIn(s)) return true
        if (!Regex("^[a-zA-Z0-9'\\s-]+$").matches(s)) return false
        val tokens = s.lowercase().split(Regex("[\\s'-]+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty() || tokens.size > 12) return false
        if (tokens.any { Regex("^[a-z]+[1-4]$").matches(it) && segmentPinyinCount(it) > 0 }) return true
        var total = 0
        var distinctive = false
        for (tok in tokens) {
            if (COMMON_EN_ID_WORDS.contains(tok)) return false
            val c = segmentPinyinCount(tok)
            if (c == 0) return false
            total += c
            if (Regex("^(zh|ch|sh|q|x)").containsMatchIn(tok) ||
                Regex("(zh|ch|sh|ao|uo|iu|ui|iang|iong|uang|uan|ue|ng)$").containsMatchIn(tok) ||
                c >= 2
            ) {
                distinctive = true
            }
        }
        return total >= 2 || (total == 1 && distinctive)
    }

    fun detectClientScript(text: String): String? {
        val s = text.trim()
        if (s.isEmpty()) return null
        var bn = 0
        var zh = 0
        var latin = 0
        for (ch in s) {
            val cp = ch.code
            when {
                cp in 0x0980..0x09FF -> bn++
                cp in 0x4E00..0x9FFF || cp in 0x3400..0x4DBF -> zh++
                cp in 0x0041..0x005A || cp in 0x0061..0x007A -> latin++
            }
        }
        if (bn == 0 && zh == 0 && latin == 0) return null
        return when {
            bn >= zh && bn >= latin && bn > 0 -> "bn"
            zh >= bn && zh >= latin && zh > 0 -> "zh-Hans"
            isLikelyPinyin(s) -> "zh-Hans"
            else -> "en"
        }
    }
}
