package eu.clearfeed.app.backup.cloud

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** [id] is how the service calls it. */
data class CloudFile(val id: String, val name: String)

/** The folder of clearfeed at one service. Everything throws [CloudException]. */
interface CloudFiles {
    /** Empty as long as there is no folder. */
    suspend fun list(): List<CloudFile>
    /** Creates the folder if needed. Never replaces a file. */
    suspend fun upload(name: String, bytes: ByteArray)
    suspend fun download(file: CloudFile): ByteArray
    suspend fun delete(file: CloudFile)
}

private const val FOLDER = "clearfeed"
private val JSON = "application/json".toMediaType()
private val BYTES = "application/octet-stream".toMediaType()
private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)
private fun HttpUrl.at(path: String, vararg query: Pair<String, String>) =
    newBuilder().addPathSegments(path).apply { for ((name, value) in query) addQueryParameter(name, value) }

/** A visible folder "clearfeed": Koofr has none that belongs to one app alone. */
class KoofrFiles(client: OkHttpClient, tokens: Tokens, private val host: HttpUrl = "https://app.koofr.net/".toHttpUrl()) : CloudFiles {
    private val web = SignedIn(client, tokens)
    private var place: String? = null

    private suspend fun files(action: String): String {
        val id = place ?: web.send(Request.Builder().url(host.at("api/v2.1/places").build()).build()).json.optJSONArray("places").objects()
            .firstOrNull { it.optBoolean("isPrimary") }?.optString("id")?.takeIf { it.matches(Regex("[\\w-]+")) } ?: throw CloudException(CloudProblem.OTHER, 404)
        place = id
        return "api/v2.1/mounts/$id/files/$action"
    }

    override suspend fun list(): List<CloudFile> {
        val reply = web.send(Request.Builder().url(host.at(files("list"), "path" to "/$FOLDER").build()).build()) { it.status == 404 }
        return reply.json.optJSONArray("files").objects().filter { it.optString("type") == "file" }.map { CloudFile("/$FOLDER/${it.getString("name")}", it.getString("name")) }
    }

    override suspend fun upload(name: String, bytes: ByteArray) {
        val url = host.at("content/" + files("put"), "path" to "/$FOLDER", "filename" to name, "info" to "true", "autorename" to "false", "overwrite" to "false").build()
        val request = Request.Builder().url(url).post(MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("file", name, bytes.toRequestBody(JSON)).build()).build()
        if (web.send(request) { it.status == 404 }.ok) return
        val folder = Request.Builder().url(host.at(files("folder"), "path" to "/").build()).post(JSONObject().put("name", FOLDER).toString().toRequestBody(JSON)).build()
        web.send(folder) { it.status == 409 }
        web.send(request)
    }

    override suspend fun download(file: CloudFile): ByteArray =
        web.send(Request.Builder().url(host.at("content/" + files("get")).addPathSegment(file.name).addQueryParameter("path", file.id).build()).build()).bytes

    override suspend fun delete(file: CloudFile) {
        web.send(Request.Builder().url(host.at(files("remove"), "path" to file.id).build()).delete().build()) { it.status == 404 }
    }
}

/** The folder below "Apps" that Dropbox gives the app. It sees nothing else. */
class DropboxFiles(client: OkHttpClient, tokens: Tokens, private val api: HttpUrl = "https://api.dropboxapi.com/".toHttpUrl(), private val content: HttpUrl = "https://content.dropboxapi.com/".toHttpUrl()) : CloudFiles {
    private val web = SignedIn(client, tokens)
    private fun ask(path: String, body: JSONObject) = Request.Builder().url(api.at("2/files/$path").build()).post(body.toString().toRequestBody(JSON)).build()

    override suspend fun list(): List<CloudFile> {
        val all = mutableListOf<CloudFile>()
        var page = web.send(ask("list_folder", JSONObject().put("path", ""))).json
        while (true) {
            all += page.optJSONArray("entries").objects().filter { it.optString(".tag") == "file" }.map { CloudFile(it.getString("id"), it.getString("name")) }
            if (!page.optBoolean("has_more")) return all
            page = web.send(ask("list_folder/continue", JSONObject().put("cursor", page.getString("cursor")))).json
        }
    }

    /** Names and ids are plain ASCII, as a header needs it. */
    private fun move(path: String, what: JSONObject, body: ByteArray) =
        Request.Builder().url(content.at("2/files/$path").build()).header("Dropbox-API-Arg", what.toString()).post(body.toRequestBody(if (body.isEmpty()) null else BYTES)).build()

    override suspend fun upload(name: String, bytes: ByteArray) {
        web.send(move("upload", JSONObject().put("path", "/$name").put("mode", "add").put("autorename", false).put("mute", true), bytes))
    }
    override suspend fun download(file: CloudFile): ByteArray = web.send(move("download", JSONObject().put("path", file.id), ByteArray(0))).bytes
    override suspend fun delete(file: CloudFile) { web.send(ask("delete_v2", JSONObject().put("path", file.id))) { it.status == 409 } }
}

/** A visible folder "clearfeed". With the right "drive.file" the app sees only what it created itself. */
class DriveFiles(client: OkHttpClient, tokens: Tokens, private val host: HttpUrl = "https://www.googleapis.com/".toHttpUrl()) : CloudFiles {
    private val web = SignedIn(client, tokens)

    private suspend fun find(query: String): List<CloudFile> {
        val all = mutableListOf<CloudFile>()
        var next = ""
        do {
            val url = host.at("drive/v3/files", "q" to "$query and trashed = false", "fields" to "nextPageToken,files(id,name)", "orderBy" to "createdTime", "pageSize" to "100")
            if (next.isNotEmpty()) url.addQueryParameter("pageToken", next)
            val page = web.send(Request.Builder().url(url.build()).build()).json
            all += page.optJSONArray("files").objects().map { CloudFile(it.getString("id"), it.getString("name")) }
            next = page.optString("nextPageToken")
        } while (next.isNotEmpty())
        return all
    }

    private suspend fun folder() = find("name = '$FOLDER' and mimeType = '$FOLDER_TYPE'").firstOrNull()?.id

    override suspend fun list(): List<CloudFile> = folder()?.let { find("'$it' in parents") }.orEmpty()

    override suspend fun upload(name: String, bytes: ByteArray) {
        val folder = folder() ?: web.send(
            Request.Builder().url(host.at("drive/v3/files", "fields" to "id").build()).post(JSONObject().put("name", FOLDER).put("mimeType", FOLDER_TYPE).toString().toRequestBody(JSON)).build(),
        ).json.optString("id")
        val about = JSONObject().put("name", name).put("parents", JSONArray(listOf(folder))).toString()
        val body = MultipartBody.Builder().setType("multipart/related".toMediaType()).addPart(about.toRequestBody(JSON)).addPart(bytes.toRequestBody(JSON)).build()
        web.send(Request.Builder().url(host.at("upload/drive/v3/files", "uploadType" to "multipart", "fields" to "id").build()).post(body).build())
    }

    override suspend fun download(file: CloudFile): ByteArray =
        web.send(Request.Builder().url(host.at("drive/v3/files").addPathSegment(file.id).addQueryParameter("alt", "media").build()).build()).bytes

    override suspend fun delete(file: CloudFile) {
        web.send(Request.Builder().url(host.at("drive/v3/files").addPathSegment(file.id).build()).delete().build()) { it.status == 404 }
    }

    /** Needed to ask for the same account again without a question. */
    suspend fun account(): String = web.send(Request.Builder().url(host.at("drive/v3/about", "fields" to "user(emailAddress)").build()).build())
        .json.optJSONObject("user")?.optString("emailAddress").orEmpty()

    private companion object { const val FOLDER_TYPE = "application/vnd.google-apps.folder" }
}
