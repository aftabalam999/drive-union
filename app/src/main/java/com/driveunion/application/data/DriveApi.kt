package com.driveunion.application.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import com.driveunion.application.core.Quota
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class DriveItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val size: Long?,
    val modifiedTime: String,
    val webViewLink: String?,
    val account: String,
) {
    val isFolder get() = mimeType == FOLDER_MIME
}

const val FOLDER_MIME = "application/vnd.google-apps.folder"

class DriveException(val code: Int, message: String) : IOException(message)

/** Google Drive REST v3. Blocking calls: run them on Dispatchers.IO. */
class DriveApi(private val auth: GoogleAuth) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()
    private val json = "application/json; charset=utf-8".toMediaType()

    suspend fun quota(email: String): Quota {
        val o = getJson(email, "$BASE/about?fields=storageQuota(limit,usage)").getJSONObject("storageQuota")
        return Quota(
            email,
            if (o.has("limit")) o.getString("limit").toLong() else null,
            o.optString("usage", "0").toLong(),
        )
    }

    /** Children of [folderId] ("root" for My Drive), or every file whose name contains [search]. */
    suspend fun list(email: String, folderId: String, search: String? = null): List<DriveItem> {
        val q = if (search.isNullOrBlank()) "'$folderId' in parents and trashed = false"
        else "name contains '${search.replace("\\", "\\\\").replace("'", "\\'")}' and trashed = false"
        val items = mutableListOf<DriveItem>()
        var page: String? = null
        var pages = 0
        do {
            val url = "$BASE/files?pageSize=200&orderBy=folder,name_natural&q=${enc(q)}" +
                "&fields=" + enc("nextPageToken,files(id,name,mimeType,size,modifiedTime,webViewLink)") +
                (page?.let { "&pageToken=${enc(it)}" } ?: "")
            val o = getJson(email, url)
            val files = o.optJSONArray("files")
            for (i in 0 until (files?.length() ?: 0)) {
                val f = files!!.getJSONObject(i)
                items += DriveItem(
                    id = f.getString("id"),
                    name = f.optString("name"),
                    mimeType = f.optString("mimeType"),
                    size = f.optString("size").toLongOrNull(),
                    modifiedTime = f.optString("modifiedTime"),
                    webViewLink = f.optString("webViewLink").ifBlank { null },
                    account = email,
                )
            }
            page = o.optString("nextPageToken").ifBlank { null }
        } while (page != null && ++pages < MAX_PAGES)
        return items
    }

    suspend fun trash(email: String, fileId: String) {
        val body = """{"trashed":true}""".toRequestBody(json)
        call(email) { Request.Builder().url("$BASE/files/$fileId").patch(body) }.close()
    }

    suspend fun createFolder(email: String, name: String, parentId: String) {
        val meta = JSONObject().put("name", name).put("mimeType", FOLDER_MIME)
            .put("parents", org.json.JSONArray().put(parentId))
        call(email) { Request.Builder().url("$BASE/files").post(meta.toString().toRequestBody(json)) }.close()
    }

    /**
     * Resumable upload in 8 MB pieces, so a large file never sits in memory and a token that
     * expires half way is simply replaced for the next piece. [size] may be -1 when unknown.
     */
    suspend fun upload(
        email: String,
        name: String,
        mimeType: String,
        size: Long,
        parentId: String,
        input: InputStream,
        onProgress: (Long) -> Unit,
    ) {
        val meta = JSONObject().put("name", name).put("parents", org.json.JSONArray().put(parentId))
        val session = call(email) {
            Request.Builder().url("$UPLOAD/files?uploadType=resumable")
                .header("X-Upload-Content-Type", mimeType)
                .post(meta.toString().toRequestBody(json))
        }.use { it.header("Location") ?: throw IOException("Drive did not start the upload") }

        var current = ByteArray(CHUNK)
        var ahead = ByteArray(CHUNK)
        var count = readFully(input, current)
        var offset = 0L
        while (true) {
            // Read one piece ahead: the last piece must carry the total size.
            val aheadCount = if (count == CHUNK) readFully(input, ahead) else 0
            val last = aheadCount == 0
            val total = if (last) (offset + count).toString() else if (size >= 0) size.toString() else "*"
            val range = if (count == 0) "bytes */$total" else "bytes $offset-${offset + count - 1}/$total"
            val body: RequestBody = current.toRequestBody(null, 0, count)
            val code = call(email, okCodes = setOf(200, 201, 308)) {
                Request.Builder().url(session).header("Content-Range", range).put(body)
            }.use { it.code }
            offset += count
            onProgress(offset)
            if (last) {
                if (code == 308) throw IOException("Drive did not finish the upload")
                return
            }
            val swap = current; current = ahead; ahead = swap
            count = aheadCount
        }
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var read = 0
        while (read < buffer.size) {
            val n = input.read(buffer, read, buffer.size - read)
            if (n < 0) break
            read += n
        }
        return read
    }

    private suspend fun getJson(email: String, url: String): JSONObject =
        call(email) { Request.Builder().url(url) }.use { JSONObject(it.body?.string().orEmpty()) }

    /** Runs a request with the account's token; a rejected token is dropped and tried once more. */
    private suspend fun call(
        email: String,
        okCodes: Set<Int>? = null,
        build: () -> Request.Builder,
    ): Response {
        var token = auth.token(email)
        var response = http.newCall(build().header("Authorization", "Bearer $token").build()).execute()
        if (response.code == 401) {
            response.close()
            auth.clear(token)
            token = auth.token(email)
            response = http.newCall(build().header("Authorization", "Bearer $token").build()).execute()
        }
        val ok = okCodes?.contains(response.code) ?: response.isSuccessful
        if (!ok) {
            val text = response.body?.string().orEmpty()
            response.close()
            val reason = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrNull()
            throw DriveException(response.code, reason ?: "Google Drive error ${response.code}")
        }
        return response
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private companion object {
        const val BASE = "https://www.googleapis.com/drive/v3"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
        const val CHUNK = 8 * 1024 * 1024
        const val MAX_PAGES = 5
    }
}
