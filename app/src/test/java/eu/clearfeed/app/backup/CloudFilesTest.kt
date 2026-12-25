package eu.clearfeed.app.backup

import eu.clearfeed.app.backup.cloud.BrowserSignIn
import eu.clearfeed.app.backup.cloud.CloudException
import eu.clearfeed.app.backup.cloud.CloudFile
import eu.clearfeed.app.backup.cloud.CloudFiles
import eu.clearfeed.app.backup.cloud.CloudProblem
import eu.clearfeed.app.backup.cloud.CloudService
import eu.clearfeed.app.backup.cloud.DriveFiles
import eu.clearfeed.app.backup.cloud.DropboxFiles
import eu.clearfeed.app.backup.cloud.KoofrFiles
import eu.clearfeed.app.backup.cloud.ServiceKeys
import eu.clearfeed.app.backup.cloud.Tokens
import eu.clearfeed.app.backup.cloud.Vault
import eu.clearfeed.app.net.TestWeb
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MapVault : Vault {
    val values = mutableMapOf<String, String>()
    override fun get(key: String) = values[key]
    override fun put(vararg values: Pair<String, String?>) { for ((k, v) in values) if (v == null) this.values -= k else this.values[k] = v }
}

class CloudFilesTest {
    private val web = TestWeb()
    private val host = web.url("cloud").toHttpUrl()
    private var renewals = 0
    private val tokens = object : Tokens {
        override suspend fun access() = "t0"
        override suspend fun renewed(refused: String) = "t${++renewals}"
    }
    private val bytes = "{\"ä\":1}".toByteArray()
    @After fun close() = web.close()

    private fun ok(body: String = "{}") = MockResponse(body = body)
    private val RecordedRequest.path get() = url.encodedPath
    private fun problem(action: suspend () -> Unit): CloudProblem = runBlocking { try { action(); null } catch (e: CloudException) { e.problem } } ?: run { fail("worked"); error("") }

    @Test fun koofrCreatesItsFolderOnlyWhenMissing() = runBlocking {
        var folder = false
        web.answer = { r ->
            when {
                r.path == "/api/v2.1/places" -> ok("""{"places":[{"id":"other","isPrimary":false},{"id":"m-1","isPrimary":true}]}""")
                r.path.endsWith("/files/folder") -> { folder = true; ok() }
                !folder -> MockResponse(code = 404)
                r.path.endsWith("/files/list") -> ok("""{"files":[{"name":"a.json","type":"file"},{"name":"d","type":"dir"}]}""")
                r.path.contains("/files/get/") -> ok("content")
                else -> ok()
            }
        }
        val files = KoofrFiles(web.client, tokens, host)
        assertEquals(emptyList<CloudFile>(), files.list())
        files.upload("a.json", bytes)
        files.upload("b.json", bytes)
        assertEquals(1, web.requests.count { it.path.endsWith("/files/folder") })
        val put = web.requests.last()
        assertEquals("/content/api/v2.1/mounts/m-1/files/put", put.path)
        assertEquals(listOf("/clearfeed", "b.json", "false"), listOf("path", "filename", "overwrite").map(put.url::queryParameter))
        assertTrue(put.body!!.utf8().contains("{\"ä\":1}"))
        assertEquals("Bearer t0", put.headers["Authorization"])
        val file = files.list().single()
        assertEquals("content", String(files.download(file)))
        assertEquals("/clearfeed/a.json", web.requests.last().url.queryParameter("path"))
        files.delete(file)
        assertEquals("DELETE", web.requests.last().method)
    }

    @Test fun dropboxReadsAllPagesAndSendsTheFile() = runBlocking {
        web.answer = { r ->
            when (r.path) {
                "/2/files/list_folder" -> ok("""{"entries":[{".tag":"file","id":"id:1","name":"a.json"},{".tag":"folder","id":"id:2","name":"d"}],"has_more":true,"cursor":"c"}""")
                "/2/files/list_folder/continue" -> ok("""{"entries":[{".tag":"file","id":"id:3","name":"b.json"}],"has_more":false,"cursor":"c"}""")
                "/2/files/download" -> ok("content")
                else -> ok()
            }
        }
        val files = DropboxFiles(web.client, tokens, host, host)
        assertEquals(listOf(CloudFile("id:1", "a.json"), CloudFile("id:3", "b.json")), files.list())
        files.upload("n.json", bytes)
        val sent = web.requests.last()
        val arg = JSONObject(sent.headers["Dropbox-API-Arg"]!!)
        assertEquals(listOf("/n.json", "add", false), listOf(arg["path"], arg["mode"], arg["autorename"]))
        assertEquals("application/octet-stream", sent.headers["Content-Type"])
        assertEquals("{\"ä\":1}", sent.body!!.utf8())
        assertEquals("content", String(files.download(CloudFile("id:1", "a.json"))))
        // Dropbox refuses a download that names the type of a body it does not have.
        assertNull(web.requests.last().headers["Content-Type"])
    }

    @Test fun drivePutsTheFileIntoItsFolder() = runBlocking {
        var folder = false
        web.answer = { r ->
            when {
                r.path == "/drive/v3/files" && r.method == "POST" -> { folder = true; ok("""{"id":"F"}""") }
                r.path == "/drive/v3/files" && r.url.queryParameter("q")!!.startsWith("name") -> ok(if (folder) """{"files":[{"id":"F","name":"clearfeed"}]}""" else """{"files":[]}""")
                r.path == "/drive/v3/files" && r.url.queryParameter("pageToken") == null -> ok("""{"files":[{"id":"1","name":"a.json"}],"nextPageToken":"p"}""")
                r.path == "/drive/v3/files" -> ok("""{"files":[{"id":"2","name":"b.json"}]}""")
                r.path == "/drive/v3/about" -> ok("""{"user":{"emailAddress":"a@b.example"}}""")
                else -> ok("content")
            }
        }
        val files = DriveFiles(web.client, tokens, host)
        assertEquals(emptyList<CloudFile>(), files.list())
        files.upload("n.json", bytes)
        val sent = web.requests.last()
        assertEquals("/upload/drive/v3/files", sent.path)
        assertTrue(sent.headers["Content-Type"]!!.startsWith("multipart/related"))
        assertTrue(sent.body!!.utf8().let { "\"parents\":[\"F\"]" in it && "{\"ä\":1}" in it })
        assertEquals(listOf("1", "2"), files.list().map { it.id })
        assertEquals("content", String(files.download(CloudFile("1", "a.json"))))
        assertEquals("media", web.requests.last().url.queryParameter("alt"))
        assertEquals("a@b.example", files.account())
    }

    @Test fun problemsAreToldApart() {
        val all: List<CloudFiles> = listOf(KoofrFiles(web.client, tokens, host), DropboxFiles(web.client, tokens, host, host), DriveFiles(web.client, tokens, host))
        for (files in all) {
            web.answer = { MockResponse(code = 401) }
            assertEquals(CloudProblem.SIGNED_OUT, problem { files.list() })
            web.answer = { MockResponse(code = 500) }
            assertEquals(CloudProblem.OTHER, problem { files.list() })
        }
        web.answer = { MockResponse(code = 409, body = """{"error_summary":"path/insufficient_space/.."}""") }
        assertEquals(CloudProblem.FULL, problem { all[1].upload("a", bytes) })
        assertEquals(CloudProblem.OFFLINE, problem { DriveFiles(web.client, tokens, "https://nowhere.invalid/".toHttpUrl()).list() })
    }

    @Test fun aRefusedTokenIsRenewedOnce() = runBlocking {
        web.answer = { if (it.headers["Authorization"] == "Bearer t1") ok() else MockResponse(code = 401) }
        DropboxFiles(web.client, tokens, host, host).upload("a.json", bytes)
        assertEquals(2, web.requests.size)
        assertEquals(1, renewals)
    }

    private val vault = MapVault()
    private val signIn = BrowserSignIn(web.client, vault, ServiceKeys("kid", "ksec", "dkey", false), "eu.clearfeed.app", host, host)

    @Test fun signInAtBothServices() = runBlocking {
        web.answer = { ok("""{"access_token":"a","refresh_token":"r"}""") }
        for (service in listOf(CloudService.KOOFR, CloudService.DROPBOX)) {
            val page = signIn.begin(service).toHttpUrl()
            assertEquals("eu.clearfeed.app://oauth/${service.name.lowercase()}", page.queryParameter("redirect_uri"))
            assertEquals("code", page.queryParameter("response_type"))
            assertFalse("the secret must not be in an address", "ksec" in page.toString())
            assertEquals(service to "r", signIn.finish(page.queryParameter("state"), "the-code"))
            val form = web.requests.last().body!!.utf8()
            assertTrue(form, "code=the-code" in form && "grant_type=authorization_code" in form)
            if (service == CloudService.DROPBOX) {
                val verifier = Regex("code_verifier=([^&]+)").find(form)!!.groupValues[1]
                val hash = java.security.MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())
                assertEquals(java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(hash), page.queryParameter("code_challenge"))
            } else assertTrue(form, "client_secret=ksec" in form)
            assertNull("only once", signIn.finish(page.queryParameter("state"), "the-code"))
        }
    }

    @Test fun strangeAnswersAreIgnored() = runBlocking {
        assertNull(signIn.finish("x", "code"))
        val state = signIn.begin(CloudService.KOOFR).toHttpUrl().queryParameter("state")
        assertNull(signIn.finish("forged", "code"))
        assertNull(signIn.finish(null, "code"))
        assertNull("declined", signIn.finish(state, null))
        assertEquals(0, web.requests.size)
    }

    @Test fun aRightTakenAwayEndsTheConnection() {
        web.answer = { MockResponse(code = 400, body = """{"error":"invalid_grant"}""") }
        assertEquals(CloudProblem.SIGNED_OUT, problem { signIn.tokens(CloudService.KOOFR, "r").access() })
    }
}
