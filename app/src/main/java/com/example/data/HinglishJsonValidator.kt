package com.example.data

import com.example.model.FindingSeverity
import com.example.model.ValidationFinding
import com.example.model.ValidationReport
import org.json.JSONException
import org.json.JSONObject

/**
 * Pure-Kotlin port of `json_validator.py` so users can validate OCR / translated.json
 * against exact structural and Hinglish anime-dub rules directly on Android.
 */
object HinglishJsonValidator {

    private val allowedTypes = setOf("dialogue", "narration", "sign", "sfx")

    private val forbiddenPronounRegex = Regex(
        """\b(TU|TUJHE|TUJHSE|TUJHKO|TUJHPE|TUJHME|TERE|TERA|TERI)\b"""
    )

    private val nonRomanScriptRegex = Regex(
        """[\u0900-\u097F\u3040-\u30FF\u4E00-\u9FFF\uAC00-\uD7AF\u1100-\u11FF\u3130-\u318F]"""
    )

    private val tokenRegex = Regex("""[A-Z]+(?:'[A-Z]+)?""")

    private val englishStopwords = setOf(
        "THE", "YOU", "YOUR", "YOURS", "YOU'RE", "ARE", "WERE", "WAS", "HAVE", "HAS",
        "HAD", "WILL", "WOULD", "COULD", "SHOULD", "SHALL", "WHAT", "WHY", "WHERE",
        "WHEN", "WHO", "WHOM", "WHICH", "THIS", "THAT", "THESE", "THOSE", "THEY",
        "THEIR", "THEM", "THERE", "HERE", "WITH", "FROM", "ABOUT", "INTO", "OVER",
        "UNDER", "BECAUSE", "BEFORE", "AFTER", "GOING", "WANT", "WANTED", "KNOW",
        "KNEW", "THINK", "THOUGHT", "NEVER", "ALWAYS", "DON'T", "DIDN'T", "DOESN'T",
        "WON'T", "CAN'T", "COULDN'T", "WOULDN'T", "ISN'T", "AREN'T", "I'M", "I'VE",
        "I'LL", "WE'RE", "WE'LL", "THEY'RE", "IT'S", "THAT'S", "JUST", "VERY", "ONLY",
        "SOME", "MUCH", "MORE", "MOST", "ALSO", "HOW", "BEEN", "DOING", "BEING",
        "COME", "CAME", "TAKE", "TOOK", "MAKE", "MADE", "SAID", "TELL", "TOLD",
        "HEAR", "HEARD", "LOOK", "EVEN", "STILL", "AGAIN", "STUPID", "NEED", "DOES",
        "FOR", "NOT", "BUT", "AND", "SHE", "HIS", "HER", "OUR", "ITS", "CAN", "MAY",
    )

    private val hindiMarkers = setOf(
        "HAI", "HAIN", "HO", "HUN", "THA", "THI", "THE", "NAHI", "NAH", "NA", "MAT",
        "KYA", "KYUN", "KYU", "KAUN", "KAHAN", "KAHA", "KAB", "KAISE", "KAISA",
        "KAISI", "KITNA", "KITNE", "MAIN", "MEIN", "MERA", "MERI", "MERE", "MUJHE",
        "MUJHSE", "HUM", "HAMARA", "HAMARE", "HAMARI", "HUME", "TUM", "TUMHE",
        "TUMHARE", "TUMHARA", "TUMHARI", "TUMSE", "AAP", "APNA", "APNE", "APNI",
        "YEH", "YE", "WOH", "WO", "USKA", "USKE", "USKI", "UNKA", "UNKE", "UNKI",
        "ISKA", "ISKE", "ISKI", "KO", "KA", "KI", "KE", "SE", "PAR", "PE", "TAK",
        "TOH", "BHI", "HI", "AB", "ABHI", "PHIR", "YAHA", "WAHA", "WAHIN", "YAHIN",
        "KAR", "KARO", "KARNA", "KARTE", "KARTA", "KARTI", "KIYA", "HOGA", "HOGI",
        "HONGE", "HUA", "HUI", "HUE", "RAHA", "RAHE", "RAHI", "GAYA", "GAYE", "GAYI",
        "JAO", "AAO", "CHALO", "RUKO", "SUNO", "DEKHO", "BOLO", "BATAO", "SOCHO",
        "SAKO", "SAKTA", "SAKTE", "SAKTI", "CHAHIYE", "LAGTA", "LAGTI", "PATA",
        "BAAT", "WAQT", "SHAYAD", "BILKUL", "ZARUR", "ZAROOR", "LEKIN", "MAGAR",
        "AGAR", "KYUNKI", "ISLIYE", "SIRF", "SAB", "KOI", "KUCH", "BAHUT", "ZYADA",
        "THODA", "EK", "DO", "TEEN", "YAAR", "BHAI", "ARRE", "ARE", "OYE",
        "BAKWAS", "PAGAL", "KHATAM", "ZINDA", "MAR", "MAAR", "BACH", "BACHAO",
        "TAKAT", "HIMMAT", "DHOKA", "WAADA", "DUSHMAN", "DOST", "DUNIYA", "RAJA",
        "SACH", "JHOOT", "THEEK", "ACHA", "ACCHA", "BURA", "JALDI", "DER", "SAATH",
        "PAAS", "DOOR", "AAGE", "PEECHE", "UPAR", "NEECHE", "ANDAR", "BAHAR",
    )

    fun validate(rawJson: String): ValidationReport {
        val findings = mutableListOf<ValidationFinding>()
        if (rawJson.isBlank()) {
            findings += ValidationFinding(
                FindingSeverity.ERROR,
                "EMPTY_INPUT",
                "Paste a translated.json document to validate.",
            )
            return ValidationReport(isValid = false, pageCount = 0, bubbleCount = 0, findings = findings)
        }

        val root = try {
            JSONObject(rawJson)
        } catch (e: JSONException) {
            findings += ValidationFinding(
                FindingSeverity.ERROR,
                "INVALID_JSON_SYNTAX",
                e.message ?: "Malformed JSON syntax.",
            )
            return ValidationReport(isValid = false, pageCount = 0, bubbleCount = 0, findings = findings)
        }

        for (requiredKey in listOf("chapter_id", "total_pages", "pages")) {
            if (!root.has(requiredKey)) {
                findings += ValidationFinding(
                    FindingSeverity.ERROR,
                    "MISSING_KEY",
                    "Missing required root key '$requiredKey'.",
                )
            }
        }

        if (root.optString("chapter_id").isBlank()) {
            findings += ValidationFinding(
                FindingSeverity.ERROR,
                "INVALID_CHAPTER_ID",
                "'chapter_id' must be a non-empty string.",
            )
        }

        val pages = root.optJSONArray("pages")
        if (pages == null) {
            findings += ValidationFinding(
                FindingSeverity.ERROR,
                "INVALID_PAGES",
                "'pages' must be a JSON array.",
            )
            return ValidationReport(isValid = false, pageCount = 0, bubbleCount = 0, findings = findings)
        }

        val totalPagesDeclared = root.optInt("total_pages", -1)
        if (totalPagesDeclared != pages.length()) {
            findings += ValidationFinding(
                FindingSeverity.ERROR,
                "PAGE_COUNT_MISMATCH",
                "'total_pages' ($totalPagesDeclared) does not match pages length (${pages.length()}).",
            )
        }

        val seenPages = mutableSetOf<Int>()
        val seenIds = mutableSetOf<String>()
        var prevPageNum = 0
        var bubbleCount = 0

        for (i in 0 until pages.length()) {
            val page = pages.optJSONObject(i)
            if (page == null) {
                findings += ValidationFinding(
                    FindingSeverity.ERROR,
                    "INVALID_PAGE_ENTRY",
                    "pages[$i] must be a JSON object.",
                )
                continue
            }

            val pageNum = page.optInt("page_number", -1)
            if (pageNum < 1) {
                findings += ValidationFinding(
                    FindingSeverity.ERROR,
                    "INVALID_PAGE_NUMBER",
                    "pages[$i].page_number must be >= 1.",
                )
                continue
            }
            if (!seenPages.add(pageNum)) {
                findings += ValidationFinding(
                    FindingSeverity.ERROR,
                    "DUPLICATE_PAGE",
                    "Duplicate page_number $pageNum.",
                )
            }
            if (pageNum < prevPageNum) {
                findings += ValidationFinding(
                    FindingSeverity.ERROR,
                    "PAGE_ORDER",
                    "Page $pageNum is out of ascending order (after $prevPageNum).",
                )
            }
            prevPageNum = pageNum

            if (page.optString("image_file").isBlank()) {
                findings += ValidationFinding(
                    FindingSeverity.ERROR,
                    "MISSING_IMAGE_FILE",
                    "Page $pageNum is missing 'image_file'.",
                )
            }

            val items = page.optJSONArray("items")
            if (items == null) {
                findings += ValidationFinding(
                    FindingSeverity.ERROR,
                    "INVALID_ITEMS",
                    "Page $pageNum 'items' must be an array.",
                )
                continue
            }

            var prevOrder = -1
            for (j in 0 until items.length()) {
                val item = items.optJSONObject(j)
                if (item == null) {
                    findings += ValidationFinding(
                        FindingSeverity.ERROR,
                        "INVALID_ITEM",
                        "Page $pageNum items[$j] must be an object.",
                    )
                    continue
                }
                bubbleCount++

                val itemId = item.optString("id").trim()
                if (itemId.isBlank()) {
                    findings += ValidationFinding(
                        FindingSeverity.ERROR,
                        "INVALID_ITEM_ID",
                        "Page $pageNum items[$j] is missing 'id'.",
                    )
                    continue
                }
                if (!seenIds.add(itemId)) {
                    findings += ValidationFinding(
                        FindingSeverity.ERROR,
                        "DUPLICATE_ITEM_ID",
                        "Duplicate text ID '$itemId'.",
                        itemId = itemId,
                    )
                }

                val itemType = item.optString("type").trim()
                if (itemType !in allowedTypes) {
                    findings += ValidationFinding(
                        FindingSeverity.ERROR,
                        "INVALID_ITEM_TYPE",
                        "Invalid type '$itemType'. Allowed: dialogue, narration, sign, sfx.",
                        itemId = itemId,
                    )
                }

                val readingOrder = item.optInt("reading_order", -1)
                if (readingOrder < 1) {
                    findings += ValidationFinding(
                        FindingSeverity.ERROR,
                        "INVALID_READING_ORDER",
                        "'reading_order' must be >= 1.",
                        itemId = itemId,
                    )
                } else if (readingOrder < prevOrder) {
                    findings += ValidationFinding(
                        FindingSeverity.WARNING,
                        "READING_ORDER_NON_ASC",
                        "reading_order $readingOrder is smaller than previous $prevOrder.",
                        itemId = itemId,
                    )
                } else {
                    prevOrder = readingOrder
                }

                val text = item.optString("text")
                validateHinglishRules(text, itemType, itemId, findings)
            }
        }

        val hasErrors = findings.any { it.severity == FindingSeverity.ERROR }
        return ValidationReport(
            isValid = !hasErrors,
            pageCount = pages.length(),
            bubbleCount = bubbleCount,
            findings = findings,
        )
    }

    private fun validateHinglishRules(
        text: String,
        itemType: String,
        itemId: String,
        findings: MutableList<ValidationFinding>,
    ) {
        if (text.isBlank()) {
            findings += ValidationFinding(
                FindingSeverity.ERROR,
                "EMPTY_TEXT",
                "Translated text is empty.",
                itemId = itemId,
            )
            return
        }

        if (text.any { it.isLowerCase() }) {
            findings += ValidationFinding(
                FindingSeverity.ERROR,
                "NOT_UPPERCASE",
                "Output must be strictly UPPERCASE.",
                itemId = itemId,
            )
        }

        if (nonRomanScriptRegex.containsMatchIn(text)) {
            findings += ValidationFinding(
                FindingSeverity.ERROR,
                "NON_ROMAN_SCRIPT",
                "Use Roman Hindi only (no Devanagari, CJK, or Hangul).",
                itemId = itemId,
            )
        }

        val upper = text.uppercase()
        val pronounMatch = forbiddenPronounRegex.find(upper)
        if (pronounMatch != null) {
            findings += ValidationFinding(
                FindingSeverity.ERROR,
                "FORBIDDEN_PRONOUN",
                "Forbidden pronoun '${pronounMatch.value}'. Use TUM / TUMHE / TUMHARE instead.",
                itemId = itemId,
            )
        }

        if (itemType == "dialogue" || itemType == "narration") {
            val tokens = tokenRegex.findAll(upper).map { it.value }.toList()
            if (tokens.size >= 4) {
                val stopwordHits = tokens.count { it in englishStopwords }
                val hindiHits = tokens.count { it in hindiMarkers }
                if (hindiHits == 0 && stopwordHits >= 2) {
                    findings += ValidationFinding(
                        FindingSeverity.ERROR,
                        "LIKELY_UNTRANSLATED_ENGLISH",
                        "Line appears untranslated in English. Write natural Hinglish.",
                        itemId = itemId,
                    )
                }
            }
        }
    }
}
