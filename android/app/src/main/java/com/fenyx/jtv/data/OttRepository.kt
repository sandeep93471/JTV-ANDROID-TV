package com.fenyx.jtv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Jio's premium-partner ("OTT") catalog: the providers bundled with the user's plan (Discovery+,
 * Zee5, Lionsgate…), each provider's content catalog, and per-title metadata (seasons / episodes).
 *
 * These are the same tv.media.jio.com / content-jiotv.media.jio.com endpoints the official app
 * uses; playback itself still goes through JioApiClient.geturl (stream_type=provider / vod), so a
 * catalog item plays exactly like a premium channel — Widevine DASH with the same license headers.
 *
 * Auth headers follow JioApiClient: these endpoints are header-picky, so plain HttpURLConnection
 * (OkHttp would lowercase header names over HTTP/2).
 */
object OttRepository {

    private const val TAG = "OttRepository"
    private const val PLANS_URL = "https://tv.media.jio.com/apis/v2.1/plans/get?langId=6"
    private const val CATALOG_BASE = "https://content-jiotv.media.jio.com/apis/browse/provider/"
    private const val METADATA_BASE = "https://content-jiotv.media.jio.com/metadata/apis/v1/"
    private const val FILTER_BASE = "https://api-jiotv.media.jio.com/cnf/provider?providerId="
    private const val SEARCH_BASE = "https://tv.media.jio.com/apis/v2.1/search/search?query="
    private const val IMAGE_BASE = "https://img.media.jio.com/"
    private const val SEARCH_IMAGE_BASE = "https://jiotvimages.cdn.jio.com/"
    private const val CATALOG_PAGE_LIMIT = 48

    data class Provider(val id: String, val name: String, val logoUrl: String)

    /** One browsable item inside a provider's catalog (a movie, show, or playable asset). */
    data class CatalogItem(
        val id: String,
        val title: String,
        val subtitle: String,
        val posterUrl: String,
        val streamType: String,          // "provider" | "vod"
        val playableId: String,          // channel_id for provider streams, contentId for vod
        val providerId: String,
        val contentId: String,
        val subCategoryId: String,
    )

    data class Episode(
        val contentId: String,
        val title: String,
        val episodeNo: Int,
        val thumbnail: String,
        val durationSec: Int,
        val description: String,
    )

    data class Season(val number: Int, val episodes: List<Episode>)

    data class VodDetail(
        val contentId: String,
        val title: String,
        val subtitle: String,
        val description: String,
        val posterUrl: String,
        val backdropUrl: String,
        val contentType: String,         // "Movie" | "Show" | "Clip" …
        val providerId: String,
        val language: String,
        val maturity: String,
        val durationSec: Int,
        val seasons: List<Season>,       // empty for a directly-playable item (movie/clip)
    ) {
        /** Single playable items (movies/clips) play contentId itself; shows play episodes. */
        val selfPlayable: Boolean get() = seasons.isEmpty()
    }

    /** Jio's image CDN prefix for relative artwork paths (absolute URLs pass through). */
    private fun absoluteImage(path: String): String {
        val p = path.trim()
        if (p.isEmpty()) return ""
        if (p.startsWith("http://") || p.startsWith("https://")) return p
        return IMAGE_BASE + p.trimStart('/')
    }

    private fun readBody(conn: HttpURLConnection, error: Boolean): String {
        val isGzip = "gzip".equals(conn.contentEncoding, ignoreCase = true)
        val raw = if (error) (conn.errorStream ?: conn.inputStream) else conn.inputStream
        val stream = if (isGzip && raw != null) java.util.zip.GZIPInputStream(raw) else raw
        return stream?.bufferedReader()?.use { it.readText() } ?: ""
    }

    /** GET [url] with Jio's app headers. Returns the parsed JSON body, or null on failure. */
    private suspend fun jioGet(
        url: String,
        authData: JioApiClient.AuthData,
        extraHeaders: Map<String, String> = emptyMap(),
    ): JSONObject? =
        withContext(Dispatchers.IO) {
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 10000
                conn.readTimeout = 15000
                conn.setRequestProperty("User-agent", "okhttp/4.12.0")
                conn.setRequestProperty("appName", "RJIL_JioTV")
                conn.setRequestProperty("x-platform", "android")
                conn.setRequestProperty("os", "android")
                conn.setRequestProperty("devicetype", "phone")
                conn.setRequestProperty("osVersion", "13")
                conn.setRequestProperty("versionCode", "422")
                conn.setRequestProperty("usergroup", "tvYR7NSNn7rymo3F")
                conn.setRequestProperty("ssoToken", authData.ssoToken)
                conn.setRequestProperty("accesstoken", authData.authToken)
                conn.setRequestProperty("userId", authData.userId)
                conn.setRequestProperty("uniqueId", authData.uniqueId)
                conn.setRequestProperty("crmid", authData.crmid)
                conn.setRequestProperty("deviceid", authData.deviceId)
                conn.setRequestProperty("subscriberId", authData.crmid)
                conn.setRequestProperty("Accept-Encoding", "gzip, deflate")
                extraHeaders.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                if (conn.responseCode !in 200..299) {
                    android.util.Log.w(TAG, "GET $url -> ${conn.responseCode}")
                    return@withContext null
                }
                JSONObject(readBody(conn, error = false))
            } catch (e: Exception) {
                android.util.Log.w(TAG, "GET $url failed: ${e.message}")
                null
            }
        }

    // ───────────────────────── Providers ─────────────────────────

    /**
     * The providers the signed-in plan actually includes. Reads `result.plans[].providers[]` and
     * `PackageInfo[].packageDetail.providers[]` — the API only lists entitled providers, so no local
     * filtering. Deduped by provider id.
     */
    suspend fun providers(authData: JioApiClient.AuthData): Result<List<Provider>> =
        withContext(Dispatchers.IO) {
            val json = jioGet(PLANS_URL, authData)
                ?: return@withContext Result.failure(Exception("Couldn't load providers"))
            try {
                val out = LinkedHashMap<String, Provider>()
                fun collect(arr: JSONArray?) {
                    if (arr == null) return
                    for (i in 0 until arr.length()) {
                        val p = arr.optJSONObject(i) ?: continue
                        val id = p.optString("providerId").ifEmpty { p.optString("id") }.trim()
                        val name = p.optString("providerName").ifEmpty { p.optString("name") }.trim()
                        if (id.isEmpty() || name.isEmpty()) continue
                        val logo = absoluteImage(
                            p.optString("image").ifEmpty { p.optString("logoUrl") }
                        )
                        out.putIfAbsent(id.uppercase(), Provider(id, name, logo))
                    }
                }
                json.optJSONObject("result")?.optJSONArray("plans")?.let { plans ->
                    for (i in 0 until plans.length()) {
                        collect(plans.optJSONObject(i)?.optJSONArray("providers"))
                    }
                }
                json.optJSONArray("PackageInfo")?.let { infos ->
                    for (i in 0 until infos.length()) {
                        collect(infos.optJSONObject(i)?.optJSONObject("packageDetail")?.optJSONArray("providers"))
                    }
                }
                if (out.isEmpty()) Result.failure(Exception("No providers in plan"))
                else Result.success(out.values.toList())
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    // ───────────────────────── Catalog ─────────────────────────

    private fun firstString(obj: JSONObject, vararg keys: String): String {
        for (k in keys) {
            val v = obj.optString(k, "")
            if (v.isNotEmpty()) return v
        }
        return ""
    }

    private fun nested(obj: JSONObject, vararg path: String): JSONObject? {
        var cur: JSONObject? = obj
        for (p in path) {
            cur = cur?.optJSONObject(p) ?: return null
        }
        return cur
    }

    /** One filter value the provider exposes server-side (e.g. language "telugu" → "Telugu"). */
    data class FilterValue(val key: String, val label: String)

    /** One filter group a provider's browse endpoint accepts (filterName goes on the query string). */
    data class Filter(val name: String, val values: List<FilterValue>)

    /**
     * The provider's own server-side filters (`/cnf/provider?providerId=`): the browse API accepts
     * these as query params, so "language" gives exactly the keys Jio honours — telugu, hindi,
     * assamese… — and nothing else. Filters differ per provider; only what Jio offers is shown.
     */
    suspend fun filters(providerId: String, authData: JioApiClient.AuthData): Result<List<Filter>> =
        withContext(Dispatchers.IO) {
            // The config API authenticates with X-AccessToken + X-VersionCode, unlike catalog calls.
            val headers = mapOf(
                "X-AccessToken" to authData.authToken,
                "X-VersionCode" to "4.0",
                "X-Platform" to "android",
            )
            val json = jioGet(FILTER_BASE + java.net.URLEncoder.encode(providerId, "UTF-8"), authData, headers)
                ?: return@withContext Result.failure(Exception("Couldn't load filters"))
            try {
                val providers = json.optJSONObject("data")?.optJSONArray("provider")
                    ?: return@withContext Result.success(emptyList())
                val out = ArrayList<Filter>()
                for (p in 0 until providers.length()) {
                    val filters = providers.optJSONObject(p)?.optJSONArray("filters") ?: continue
                    for (f in 0 until filters.length()) {
                        val fo = filters.optJSONObject(f) ?: continue
                        val name = fo.optString("filterName").trim()
                        if (name.isEmpty()) continue
                        val values = ArrayList<FilterValue>()
                        fo.optJSONArray("values")?.let { arr ->
                            for (v in 0 until arr.length()) {
                                val vo = arr.optJSONObject(v) ?: continue
                                val key = vo.optString("key").trim()
                                if (key.isEmpty()) continue
                                values += FilterValue(key, vo.optString("value").trim().ifEmpty { key })
                            }
                        }
                        if (values.size > 1) out += Filter(name.lowercase(), values)
                    }
                }
                Result.success(out)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * One page of a provider's catalog (`/apis/browse/provider/{id}`). Mirrors the field-walking the
     * JioTV-Go server does: ids live at top level OR under metadata.channel / metadata.content, and
     * provider-scoped entries (channel_id == providerId) are keyed + played by content_id instead.
     * [query] carries the provider's own filter keys (e.g. language=telugu, genre=action).
     */
    suspend fun catalog(
        providerId: String,
        page: Int,
        authData: JioApiClient.AuthData,
        query: Map<String, String> = emptyMap(),
    ): Result<List<CatalogItem>> =
        withContext(Dispatchers.IO) {
            var url = "$CATALOG_BASE$providerId?page=$page&limit=$CATALOG_PAGE_LIMIT"
            query.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) {
                    url += "&" + java.net.URLEncoder.encode(k, "UTF-8") + "=" + java.net.URLEncoder.encode(v, "UTF-8")
                }
            }
            val json = jioGet(url, authData)
                ?: return@withContext Result.failure(Exception("Couldn't load catalog"))
            try {
                val data = json.optJSONArray("Data") ?: json.optJSONArray("data")
                    ?: return@withContext Result.failure(Exception("Empty catalog"))
                val normId = providerId.uppercase()
                val seen = HashSet<String>()
                val items = ArrayList<CatalogItem>(data.length())
                for (i in 0 until data.length()) {
                    val raw = data.optJSONObject(i) ?: continue
                    val metaChannel = nested(raw, "metadata", "channel") ?: JSONObject()
                    val metaContent = nested(raw, "metadata", "content") ?: JSONObject()
                    var channelId = firstString(raw, "channel_id", "channelId")
                        .ifEmpty { firstString(metaChannel, "channel_id", "channelId") }
                    val contentId = firstString(raw, "content_id", "contentId")
                        .ifEmpty { firstString(metaContent, "content_id", "contentId") }
                    val subCategoryId = firstString(raw, "sub_category_id", "subCategoryId")
                        .ifEmpty { firstString(metaContent, "sub_category_id", "subCategoryId") }
                    var streamType = firstString(raw, "stream_type", "streamType").lowercase()
                    val businessType = firstString(raw, "business_type", "businessType").lowercase()

                    // Provider-scoped channel: channel_id IS the provider id on every item, so the
                    // playable id is the content_id and the stream posts stream_type=provider.
                    val isProviderScoped = channelId.isNotEmpty() &&
                        channelId.equals(normId, ignoreCase = true)
                    if (contentId.isNotEmpty() && subCategoryId.isEmpty() &&
                        (businessType == "svod" || businessType == "avod" || isProviderScoped)) {
                        channelId = contentId
                        streamType = "provider"
                    }
                    if (streamType.isEmpty()) {
                        streamType = if (channelId.isNotEmpty()) "provider" else if (contentId.isNotEmpty()) "vod" else ""
                    }
                    if (streamType != "provider" && streamType != "vod") continue
                    if (channelId.isEmpty() && contentId.isEmpty()) continue

                    val itemId = firstString(raw, "id", "ID", "content_id", "contentId", "channel_id", "channelId")
                        .ifEmpty { if (streamType == "provider") channelId else contentId }
                    if (itemId.isEmpty() || !seen.add("$streamType:$itemId")) continue

                    val title = firstString(raw, "content_title", "name", "title", "display_name", "show_name", "channel_name")
                        .ifEmpty { firstString(metaContent, "name", "title") }
                        .ifEmpty { "Premium stream" }
                    val subtitle = firstString(raw, "genre", "category", "language", "type")
                        .ifEmpty { firstString(metaContent, "genre") }
                    val poster = absoluteImage(
                        firstString(raw, "logoUrl", "logo", "thumbnail", "poster", "poster_url")
                            .ifEmpty { nested(raw, "image", "portrait")?.let { "" } ?: "" }
                            .ifEmpty {
                                // image is sometimes an object: try common shape keys
                                val img = raw.optJSONObject("image")
                                img?.optString("portrait")?.ifEmpty { img.optString("list") }
                                    ?.ifEmpty { img.optString("square") }?.ifEmpty { img.optString("cover") } ?: ""
                            }
                            .ifEmpty { firstString(metaChannel, "logoUrl") }
                            .ifEmpty { firstString(metaContent, "thumbnail", "poster") }
                    )
                    items += CatalogItem(
                        id = itemId,
                        title = title,
                        subtitle = subtitle,
                        posterUrl = poster,
                        streamType = streamType,
                        playableId = if (streamType == "provider") channelId.ifEmpty { contentId } else contentId,
                        providerId = normId,
                        contentId = contentId,
                        subCategoryId = subCategoryId,
                    )
                }
                Result.success(items)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    // ───────────────────────── Title detail ─────────────────────────

    /**
     * Title metadata (`/metadata/apis/v1/{contentId}`): for Shows it carries `seasonList` and the
     * `episodes` roll; for Movies / single assets the entry describes the playable item itself.
     */
    suspend fun detail(contentId: String, authData: JioApiClient.AuthData): Result<VodDetail> =
        withContext(Dispatchers.IO) {
            val json = jioGet(METADATA_BASE + contentId, authData)
                ?: return@withContext Result.failure(Exception("Couldn't load title"))
            try {
                val epsBySeason = sortedMapOf<Int, MutableList<Episode>>()
                json.optJSONArray("episodes")?.let { eps ->
                    for (i in 0 until eps.length()) {
                        val e = eps.optJSONObject(i) ?: continue
                        val season = e.optInt("season", 0)
                        val ep = Episode(
                            contentId = e.optString("contentId"),
                            title = e.optString("name").ifEmpty { "Episode ${e.optInt("episodeNo")}" },
                            episodeNo = e.optInt("episodeNo"),
                            thumbnail = absoluteImage(e.optString("image")),
                            durationSec = e.optInt("totalDuration"),
                            description = e.optString("description"),
                        )
                        if (ep.contentId.isNotEmpty()) epsBySeason.getOrPut(season) { mutableListOf() }.add(ep)
                    }
                }
                val seasons = epsBySeason.map { (no, list) ->
                    Season(no, list.sortedBy { it.episodeNo })
                }
                Result.success(
                    VodDetail(
                        contentId = json.optString("contentId").ifEmpty { contentId },
                        title = json.optString("name").ifEmpty { "Untitled" },
                        subtitle = json.optString("subtitle"),
                        description = json.optString("description"),
                        posterUrl = absoluteImage(json.optString("image")),
                        backdropUrl = absoluteImage(json.optString("banner").ifEmpty { json.optString("image") }),
                        contentType = json.optString("contentType"),
                        providerId = json.optString("providerId").ifEmpty { json.optString("provider") },
                        language = json.optString("language"),
                        maturity = json.optString("maturityRating"),
                        durationSec = json.optInt("totalDuration"),
                        seasons = seasons,
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    // ───────────────────────── Search ─────────────────────────

    /** One On Demand search hit: enough to open the title's detail page. */
    data class SearchItem(
        val contentId: String,
        val title: String,
        val subtitle: String,
        val imageUrl: String,
        val providerId: String,
    )

    /**
     * Jio's real app search (`v2.1/search/search`) — the same endpoint the official app's
     * Videos/Movies/Shows tabs use, so Discovery+/Zee5 titles come back with playable contentIds.
     * Only the VOD buckets are used; live/catchup results are covered by channel search already.
     */
    suspend fun search(query: String, authData: JioApiClient.AuthData): Result<List<SearchItem>> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isEmpty()) return@withContext Result.success(emptyList())
            val url = SEARCH_BASE + java.net.URLEncoder.encode(q, "UTF-8") + "&type="
            val json = jioGet(url, authData)
                ?: return@withContext Result.failure(Exception("Couldn't search"))
            try {
                val data = json.optJSONObject("data") ?: return@withContext Result.success(emptyList())
                val out = ArrayList<SearchItem>()
                val seen = HashSet<String>()
                for (bucket in listOf("shows", "movies", "videos")) {
                    val arr = data.optJSONArray(bucket) ?: continue
                    for (i in 0 until arr.length()) {
                        val raw = arr.optJSONObject(i) ?: continue
                        val contentId = firstString(raw, "contentId", "content_id")
                        if (contentId.isEmpty() || !seen.add(contentId)) continue
                        val title = firstString(raw, "showname", "showName", "clip_name", "title", "name")
                        val provider = firstString(raw, "provider", "vendor")
                        val contentType = firstString(raw, "contentType")
                        val image = run {
                            val poster = firstString(raw, "episodePoster", "episodeThumbnail")
                            if (poster.isNotEmpty()) {
                                if (poster.startsWith("http")) poster
                                else SEARCH_IMAGE_BASE + "dare_images/shows/" + poster
                            } else {
                                val thumb = firstString(raw, "clip_thumbnail", "logoUrl")
                                if (thumb.isEmpty()) ""
                                else if (thumb.startsWith("http")) thumb
                                else SEARCH_IMAGE_BASE + thumb.trimStart('/')
                            }
                        }
                        out += SearchItem(
                            contentId = contentId,
                            title = title.ifEmpty { "Premium title" },
                            subtitle = listOf(provider, contentType).filter { it.isNotEmpty() }.joinToString(" · "),
                            imageUrl = image,
                            providerId = provider,
                        )
                    }
                }
                Result.success(out)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    // ───────────────────────── Playback ─────────────────────────

    /** Builds the VodParams for a catalog item (provider-scoped items key on contentId). */
    fun vodParams(item: CatalogItem): JioApiClient.VodParams = JioApiClient.VodParams(
        playableId = item.playableId,
        streamType = item.streamType,
        providerId = item.providerId,
        contentId = item.contentId,
        subCategoryId = item.subCategoryId,
    )

    /** A detail page's episode or self-playable movie resolves as a provider stream. */
    fun vodParamsForEpisode(contentId: String, providerId: String): JioApiClient.VodParams =
        JioApiClient.VodParams(
            playableId = contentId,
            streamType = "provider",
            providerId = providerId,
            contentId = contentId,
        )

    /**
     * Resolves a playable stream (mpd + Widevine key, or plain HLS) for a premium item — same
     * geturl response shape as live, so the result drops straight into the existing player path.
     */
    suspend fun playUrl(
        context: android.content.Context,
        vod: JioApiClient.VodParams,
        authData: JioApiClient.AuthData,
    ): Result<JioApiClient.StreamData> =
        JioApiClient.getStreamUrl(
            context, channelId = vod.playableId, authData = authData,
            catchup = null, vod = vod,
        )
}
