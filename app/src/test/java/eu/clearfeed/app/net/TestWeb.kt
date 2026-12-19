package eu.clearfeed.app.net

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Dns
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList

/** Any number of hosts under "*.test", all answered by [answer] on this computer. */
class TestWeb(@Volatile var answer: (RecordedRequest) -> MockResponse = { MockResponse(code = 404) }) : AutoCloseable {
    private val certificate = HeldCertificate.Builder().addSubjectAlternativeName("*.test").build()
    private val certificates = HandshakeCertificates.Builder().heldCertificate(certificate).addTrustedCertificate(certificate.certificate).build()
    val requests = CopyOnWriteArrayList<RecordedRequest>()
    private val server = MockWebServer().apply {
        useHttps(certificates.sslSocketFactory())
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse { requests += request; return answer(request) }
        }
        start()
    }

    private val dns = object : Dns {
        override fun lookup(hostname: String) =
            if (hostname.endsWith(".test")) listOf(InetAddress.getLoopbackAddress()) else throw UnknownHostException(hostname)
    }
    val client = httpClient().newBuilder().sslSocketFactory(certificates.sslSocketFactory(), certificates.trustManager).dns(dns).build()
    val http = Http(client, "clearfeed/test")

    fun url(host: String, path: String = "/") = "https://$host.test:${server.port}$path"
    override fun close() = server.close()
}

fun rss(vararg keys: String) =
    "<rss><channel><title>Feed</title>" + keys.joinToString("") { "<item><title>$it</title><guid>$it</guid></item>" } + "</channel></rss>"
