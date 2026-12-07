package io.github.raccoon00.papyrus.metadata

import io.github.raccoon00.papyrus.core.util.collapseWhitespace
import io.github.raccoon00.papyrus.core.util.normalizedTitleKey
import io.github.raccoon00.papyrus.core.util.splitAuthorText
import io.github.raccoon00.papyrus.core.util.splitKeywordText
import java.net.URLEncoder
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import android.util.Xml

data class EnrichedMetadata(
    val title: String? = null,
    val authors: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val abstractText: String? = null,
    val doi: String? = null,
    val arxivId: String? = null,
    val sources: List<String> = emptyList(),
)

class MetadataNetworkException(message: String, cause: Throwable? = null) : Exception(message, cause)

@Singleton
class MetadataApi @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json,
) {
    private val arxivMutex = Mutex()
    private var lastArxivAt = 0L
    private val webMutex = Mutex()
    private var lastWebAt = 0L

    suspend fun lookupArxiv(id: String): EnrichedMetadata? {
        val body = arxivMutex.withLock {
            val wait = 3_100L - (System.currentTimeMillis() - lastArxivAt)
            if (wait > 0) delay(wait)
            val result = runCatching {
                getWithRetry("https://export.arxiv.org/api/query?id_list=${encode(id)}&max_results=1")
            }.getOrElse {
                lastArxivAt = System.currentTimeMillis()
                throw it
            }
            lastArxivAt = System.currentTimeMillis()
            result
        } ?: return null
        return parseArxiv(body)
    }

    suspend fun lookupCrossrefByDoi(doi: String): EnrichedMetadata? {
        val url = "https://api.crossref.org/works/${doi.split('/').joinToString("/") { encode(it) }}?mailto=$MAILTO"
        val body = getWeb(url) ?: return null
        val message = runCatching {
            json.parseToJsonElement(body).jsonObject["message"]?.jsonObject
        }.getOrNull() ?: return null
        return fromCrossref(message)
    }

    suspend fun searchCrossref(query: String): EnrichedMetadata? {
        if (query.isBlank()) return null
        val url = "https://api.crossref.org/works?query.bibliographic=${encode(query)}&rows=5" +
            "&select=DOI,title,author,issued,subject,container-title,type&mailto=$MAILTO"
        val body = getWeb(url) ?: return null
        val items = runCatching {
            json.parseToJsonElement(body).jsonObject["message"]?.jsonObject
                ?.get("items")?.jsonArray
        }.getOrNull() ?: return null
        val targetKey = query.normalizedTitleKey()
        val best = items.mapNotNull { element ->
            val item = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val title = crossrefTitle(item) ?: return@mapNotNull null
            Triple(title, item, titleSimilarity(targetKey, title.normalizedTitleKey()))
        }.maxByOrNull { it.third }
        if (best == null || best.third < 0.62) return null
        return fromCrossref(best.second)
    }

    suspend fun lookupOpenAlex(doi: String?, query: String?): EnrichedMetadata? {
        val url = when {
            !doi.isNullOrBlank() -> "https://api.openalex.org/works/doi:$doi?mailto=$MAILTO"
            !query.isNullOrBlank() -> "https://api.openalex.org/works?search=${encode(query)}&per-page=3&mailto=$MAILTO"
            else -> return null
        }
        val body = getWeb(url) ?: return null
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val work = if (root.containsKey("results")) {
            root["results"]?.jsonArray?.firstOrNull()?.jsonObject
        } else {
            root
        } ?: return null
        val title = work["title"]?.jsonPrimitive?.contentOrNull?.collapseWhitespace()
        val authors = work["authorships"]?.jsonArray?.mapNotNull { element ->
            element.jsonObject["author"]?.jsonObject?.get("display_name")?.jsonPrimitive?.contentOrNull
        }.orEmpty()
        val topicKeywords = work["keywords"]?.jsonArray?.mapNotNull { element ->
            element.jsonObject["display_name"]?.jsonPrimitive?.contentOrNull
        }.orEmpty()
        val topicNames = work["topics"]?.jsonArray?.mapNotNull { element ->
            element.jsonObject["display_name"]?.jsonPrimitive?.contentOrNull
        }.orEmpty()
        val workDoi = work["doi"]?.jsonPrimitive?.contentOrNull?.removePrefix("https://doi.org/")
        if (doi.isNullOrBlank() && query != null && title != null) {
            if (titleSimilarity(query.normalizedTitleKey(), title.normalizedTitleKey()) < 0.55) return null
        }
        return EnrichedMetadata(
            title = title,
            authors = authors,
            keywords = (topicKeywords + topicNames).distinctBy { it.lowercase(Locale.ROOT) }.take(12),
            doi = workDoi,
            sources = listOf("openalex"),
        )
    }

    private fun fromCrossref(message: JsonObject): EnrichedMetadata {
        val authors = message["author"]?.jsonArray?.mapNotNull { element ->
            val author = element.jsonObject
            val given = author["given"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val family = author["family"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val name = author["name"]?.jsonPrimitive?.contentOrNull
            name ?: listOf(given, family).filter { it.isNotBlank() }.joinToString(" ").takeIf { it.isNotBlank() }
        }.orEmpty()
        return EnrichedMetadata(
            title = crossrefTitle(message),
            authors = authors,
            keywords = message["subject"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
            doi = message["DOI"]?.jsonPrimitive?.contentOrNull,
            sources = listOf("crossref"),
        )
    }

    private fun crossrefTitle(message: JsonObject): String? =
        message["title"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull
            ?.collapseWhitespace()

    private fun parseArxiv(body: String): EnrichedMetadata? {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(body.reader())
        var inEntry = false
        var tag = ""
        val authors = ArrayList<String>()
        val categories = ArrayList<String>()
        var title: String? = null
        var abstract: String? = null
        var doi: String? = null
        var arxivId: String? = null
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    tag = parser.name.substringAfter(':')
                    when (tag) {
                        "entry" -> inEntry = true
                        "category" -> if (inEntry) {
                            parser.getAttributeValue(null, "term")?.let { categories += it }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inEntry) {
                        when (tag) {
                            "id" -> if (arxivId == null) {
                                arxivId = Regex("""(\d{4}\.\d{4,5})""").find(parser.text)?.groupValues?.get(1)
                            }
                            "title" -> if (title == null) title = parser.text.collapseWhitespace()
                            "summary" -> if (abstract == null) abstract = parser.text.collapseWhitespace()
                            "name" -> parser.text.collapseWhitespace().takeIf { it.isNotBlank() }?.let { authors += it }
                            "doi" -> doi = parser.text.trim()
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.substringAfter(':') == "entry") inEntry = false
                    tag = ""
                }
            }
            parser.next()
        }
        if (title.isNullOrBlank()) return null
        return EnrichedMetadata(
            title = title,
            authors = authors,
            keywords = categories,
            abstractText = abstract,
            doi = doi,
            arxivId = arxivId,
            sources = listOf("arxiv"),
        )
    }

    private suspend fun getWeb(url: String): String? = webMutex.withLock {
        val wait = 1_100L - (System.currentTimeMillis() - lastWebAt)
        if (wait > 0) delay(wait)
        try {
            getWithRetry(url)
        } finally {
            lastWebAt = System.currentTimeMillis()
        }
    }

    private fun getWithRetry(url: String): String? {
        var lastError: Throwable? = null
        repeat(3) { attempt ->
            try {
                return getOnce(url)
            } catch (t: MetadataNetworkException) {
                lastError = t
                if (t.message?.contains("HTTP 429") == true || t.message?.contains("HTTP 503") == true) {
                    Thread.sleep(2_500L * (attempt + 1))
                } else {
                    throw t
                }
            }
        }
        throw lastError ?: MetadataNetworkException("Request failed")
    }

    private fun getOnce(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, application/atom+xml, */*")
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw MetadataNetworkException("HTTP ${response.code} for ${request.url.host}")
            }
            response.body?.string() ?: ""
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    fun titleSimilarity(a: String, b: String): Double {
        val left = a.split(' ').filter { it.length > 2 }.toSet()
        val right = b.split(' ').filter { it.length > 2 }.toSet()
        if (left.isEmpty() || right.isEmpty()) return 0.0
        val intersection = left.intersect(right).size
        val union = left.union(right).size
        return intersection.toDouble() / union
    }

    companion object {
        private const val MAILTO = "raccoon00@users.noreply.github.com"
        private const val USER_AGENT = "Papyrus/0.1 (Android; mailto:$MAILTO)"
    }
}
