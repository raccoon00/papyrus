package io.github.raccoon00.papyrus.metadata

import io.github.raccoon00.papyrus.core.db.PaperReferenceEntity
import java.net.URLEncoder
import java.util.Collections
import java.util.HashMap
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

data class ReferenceOnlineResult(
    val title: String?,
    val doi: String?,
    val arxivId: String?,
    val landingUrl: String?,
    val pdfUrl: String?,
    val source: String,
)

@Singleton
class ReferenceSearch @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json,
) {
    // synchronizedMap, unlike ConcurrentHashMap, permits caching a negative
    // (null) result. ReferenceOnlineResult? is intentional: "not found" is a
    // cacheable answer.
    private val cache = Collections.synchronizedMap(
        HashMap<String, ReferenceOnlineResult?>(),
    )
    private val mutex = Mutex()
    private var lastRequestAt = 0L

    suspend fun find(reference: PaperReferenceEntity): ReferenceOnlineResult? =
        withContext(Dispatchers.IO) {
            val key = "${reference.id}:${reference.doi}:${reference.arxivId}:${reference.title}"
            if (cache.containsKey(key)) return@withContext cache[key]

            val result = runCatching { search(reference) }.getOrNull()
            cache[key] = result
            result
        }

    private suspend fun search(reference: PaperReferenceEntity): ReferenceOnlineResult? {
        reference.arxivId?.takeIf { it.isNotBlank() }?.let { arxiv ->
            val id = arxiv.trim()
            return ReferenceOnlineResult(
                title = reference.title ?: "arXiv $id",
                doi = reference.doi,
                arxivId = id,
                landingUrl = "https://arxiv.org/abs/$id",
                pdfUrl = "https://arxiv.org/pdf/$id",
                source = "arxiv",
            )
        }

        val doi = reference.doi?.removePrefix("https://doi.org/")?.trim()
        if (!doi.isNullOrBlank()) {
            openAlexByDoi(doi)?.let { result ->
                if (result.pdfUrl != null) return result
            }
            unpaywall(doi)?.let { url ->
                return ReferenceOnlineResult(
                    title = reference.title,
                    doi = doi,
                    arxivId = null,
                    landingUrl = "https://doi.org/$doi",
                    pdfUrl = url,
                    source = "unpaywall",
                )
            }
            crossrefByDoi(doi)?.let { title ->
                return ReferenceOnlineResult(
                    title = title,
                    doi = doi,
                    arxivId = null,
                    landingUrl = "https://doi.org/$doi",
                    pdfUrl = null,
                    source = "crossref",
                )
            }
            return ReferenceOnlineResult(
                title = reference.title,
                doi = doi,
                arxivId = null,
                landingUrl = "https://doi.org/$doi",
                pdfUrl = null,
                source = "doi",
            )
        }

        val query = reference.title?.takeIf { it.isNotBlank() }
            ?: reference.rawText.take(220)
        val discoveredDoi = crossrefFindDoi(query) ?: openAlexFindDoi(query)
        if (!discoveredDoi.isNullOrBlank()) {
            openAlexByDoi(discoveredDoi)?.let { result ->
                if (result.pdfUrl != null) return result
            }
            unpaywall(discoveredDoi)?.let { url ->
                return ReferenceOnlineResult(
                    title = reference.title,
                    doi = discoveredDoi,
                    arxivId = null,
                    landingUrl = "https://doi.org/$discoveredDoi",
                    pdfUrl = url,
                    source = "unpaywall",
                )
            }
            return ReferenceOnlineResult(
                title = reference.title,
                doi = discoveredDoi,
                arxivId = null,
                landingUrl = "https://doi.org/$discoveredDoi",
                pdfUrl = null,
                source = "crossref",
            )
        }
        return null
    }

    private suspend fun get(url: String): String? = mutex.withLock {
        val wait = 1_000L - (System.currentTimeMillis() - lastRequestAt)
        if (wait > 0) delay(wait)
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json, */*")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withLock null
                response.body?.string()
            }
        } finally {
            lastRequestAt = System.currentTimeMillis()
        }
    }

    private suspend fun openAlexByDoi(doi: String): ReferenceOnlineResult? {
        val body = get("https://api.openalex.org/works/doi:${doiPath(doi)}?mailto=$MAILTO")
            ?: return null
        val work = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return null
        return openAlexResult(work, doi)
    }

    private suspend fun openAlexFindDoi(query: String): String? {
        val body = get(
            "https://api.openalex.org/works?search=${encode(query)}&per-page=5&mailto=$MAILTO",
        ) ?: return null
        val items = runCatching {
            json.parseToJsonElement(body).jsonObject["results"]?.jsonArray
        }.getOrNull() ?: return null
        val target = normalizedTitle(query)
        return items.mapNotNull { element ->
            val work = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val title = work["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val score = similarity(target, normalizedTitle(title))
            if (score < 0.55) null else score to work["doi"]?.jsonPrimitive?.contentOrNull
        }.maxByOrNull { it.first }?.second?.removePrefix("https://doi.org/")
    }

    private fun openAlexResult(work: JsonObject, requestedDoi: String?): ReferenceOnlineResult {
        val title = work["title"]?.jsonPrimitive?.contentOrNull
        val doi = work["doi"]?.jsonPrimitive?.contentOrNull?.removePrefix("https://doi.org/")
            ?: requestedDoi
        val locations = ArrayList<JsonObject>()
        work["best_oa_location"]?.let { runCatching { it.jsonObject }.getOrNull() }?.let(locations::add)
        work["primary_location"]?.let { runCatching { it.jsonObject }.getOrNull() }?.let(locations::add)
        work["locations"]?.let { element ->
            runCatching { element.jsonArray }.getOrNull()?.forEach { location ->
                runCatching { location.jsonObject }.getOrNull()?.let(locations::add)
            }
        }
        val pdf = locations.firstNotNullOfOrNull { location ->
            location["pdf_url"]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.startsWith("https://", ignoreCase = true) }
        }
        val landing = locations.firstNotNullOfOrNull { location ->
            location["landing_page_url"]?.jsonPrimitive?.contentOrNull
        } ?: doi?.let { "https://doi.org/$it" }
        return ReferenceOnlineResult(
            title = title,
            doi = doi,
            arxivId = null,
            landingUrl = landing,
            pdfUrl = pdf,
            source = "openalex",
        )
    }

    private suspend fun unpaywall(doi: String): String? {
        val body = get("https://api.unpaywall.org/v2/${doiPath(doi)}?email=$MAILTO")
            ?: return null
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return null
        return root["best_oa_location"]?.let { location ->
            runCatching { location.jsonObject }.getOrNull()
                ?.get("url_for_pdf")?.jsonPrimitive?.contentOrNull
        }?.takeIf { it.startsWith("https://", ignoreCase = true) }
    }

    private suspend fun crossrefByDoi(doi: String): String? {
        val body = get("https://api.crossref.org/works/${doiPath(doi)}?mailto=$MAILTO")
            ?: return null
        val message = runCatching {
            json.parseToJsonElement(body).jsonObject["message"]?.jsonObject
        }.getOrNull() ?: return null
        return message["title"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull
    }

    private suspend fun crossrefFindDoi(query: String): String? {
        val body = get(
            "https://api.crossref.org/works?query.bibliographic=${encode(query)}&rows=5" +
                "&select=DOI,title&mailto=$MAILTO",
        ) ?: return null
        val items = runCatching {
            json.parseToJsonElement(body).jsonObject["message"]?.jsonObject
                ?.get("items")?.jsonArray
        }.getOrNull() ?: return null
        val target = normalizedTitle(query)
        return items.mapNotNull { element ->
            val item = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val title = item["title"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            val score = similarity(target, normalizedTitle(title))
            if (score < 0.55) null else score to item["DOI"]?.jsonPrimitive?.contentOrNull
        }.maxByOrNull { it.first }?.second
    }

    private fun normalizedTitle(value: String): String =
        value.lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9 ]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun similarity(a: String, b: String): Double {
        val left = a.split(' ').filter { it.length > 2 }.toSet()
        val right = b.split(' ').filter { it.length > 2 }.toSet()
        if (left.isEmpty() || right.isEmpty()) return 0.0
        return left.intersect(right).size.toDouble() / left.union(right).size
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun doiPath(doi: String): String =
        doi.split('/').joinToString("/") { encode(it) }

    companion object {
        private const val MAILTO = "raccoon00@users.noreply.github.com"
        private const val USER_AGENT = "Papyrus/0.1 (Android; mailto:$MAILTO)"
    }
}
