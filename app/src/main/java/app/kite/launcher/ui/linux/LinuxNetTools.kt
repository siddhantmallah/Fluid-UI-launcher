package app.kite.launcher.ui.linux

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.http.SslCertificate
import android.os.Build
import android.os.PersistableBundle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Collections
import java.util.Locale
import java.util.concurrent.TimeoutException
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.math.ln

/*
 * Safe tools for security-minded users. Everything here is either fully on-device or a single request to the one host
 * the user typed. Deliberately absent: port scanning, LAN/host discovery, brute forcing, packet capture.
 */

// ---------------------------------------------------------------- helpers

private const val USER_AGENT = "otsh-curl/1.0"

/** Friendly one-liners for network failures. */
internal fun describeError(e: Throwable): String = when (e) {
    is java.net.UnknownHostException -> "could not resolve host" + (e.message?.let { " '$it'" } ?: "")
    is java.net.SocketTimeoutException, is TimeoutException -> "timed out"
    is java.net.ConnectException -> "connection failed (${e.message ?: "refused"})"
    is javax.net.ssl.SSLHandshakeException -> {
        val m = e.message ?: ""
        "TLS handshake failed: " + m.substringAfterLast(": ").ifBlank { m } +
            if (m.contains("Trust anchor")) " (certificate not trusted by Android)" else ""
    }
    is java.io.IOException -> e.message?.let { if (it.contains("Cleartext", ignoreCase = true)) "plain http:// is blocked by Android here; use https://" else it }
        ?: e.javaClass.simpleName
    else -> e.message ?: e.javaClass.simpleName
}

/**
 * Runs blocking [block] on the IO pool and waits at most [ms]. A timeout or ^C returns at once; the worker thread
 * finishes shortly after on its own because every socket here has its own connect/read timeout.
 */
private suspend fun <T> blocking(ms: Long, block: () -> T): T {
    val done = CompletableDeferred<Result<T>>()
    Dispatchers.IO.asExecutor().execute { done.complete(runCatching(block)) }
    val r = withTimeoutOrNull(ms) { done.await() } ?: throw TimeoutException("timed out after ${ms / 1000}s")
    return r.getOrThrow()
}

private val hostChars = Regex("^[A-Za-z0-9._:\\[\\]%-]+$")

/** "https://user@Host:8443/path" → "Host:8443"; null for anything that isn't a plausible host. */
internal fun cleanHost(raw: String): String? {
    var h = raw.trim()
    if (h.contains("://")) h = h.substringAfter("://")
    h = h.substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')
    if (h.isEmpty() || h.startsWith("-") || h.length > 253) return null
    return h.takeIf { hostChars.matches(it) }
}

/** Splits host[:port] / [v6]:port. */
private fun hostPort(raw: String, defaultPort: Int): Pair<String, Int>? {
    val h = cleanHost(raw) ?: return null
    val pair = when {
        h.startsWith("[") -> h.substringAfter('[').substringBefore(']') to (h.substringAfter("]:", "").toIntOrNull() ?: defaultPort)
        h.count { it == ':' } == 1 -> h.substringBefore(':') to (h.substringAfter(':').toIntOrNull() ?: return null)
        else -> h to defaultPort
    }
    return pair.takeIf { it.first.isNotEmpty() && it.second in 1..65535 }
}

private fun isIpLiteral(host: String) = host.contains(':') || host.all { it.isDigit() || it == '.' }

/** Accepts "example.com/path" (assumes https) and http(s) URLs only. */
internal fun normalizeUrl(raw: String): URL? {
    val s = raw.trim()
    if (s.isEmpty() || s.startsWith("-")) return null
    val full = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(s)) s else "https://$s"
    val u = runCatching { URL(full) }.getOrNull() ?: return null
    if (u.protocol != "https" && u.protocol != "http") return null
    if (u.host.isNullOrEmpty() || u.host.startsWith("-")) return null
    return u
}

internal fun copyToClipboard(context: Context, text: String, sensitive: Boolean = false): Boolean = runCatching {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return false
    val clip = ClipData.newPlainText("otsh", text)
    if (sensitive) clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    cm.setPrimaryClip(clip)
}.isSuccess

private class HttpResult(val url: URL, val code: Int, val status: String, val headers: List<Pair<String, String>>) {
    fun header(name: String): String? = headers.firstOrNull { it.first.equals(name, ignoreCase = true) }?.second
}

/** One request; reads the status and headers only, never the body. */
private fun httpOnce(url: URL, method: String): HttpResult {
    val c = url.openConnection() as HttpURLConnection
    try {
        c.requestMethod = method
        c.instanceFollowRedirects = false
        c.connectTimeout = 6000
        c.readTimeout = 6000
        c.useCaches = false
        c.setRequestProperty("User-Agent", USER_AGENT)
        c.setRequestProperty("Accept", "*/*")
        val code = c.responseCode
        val fields = c.headerFields
        val status = fields.entries.firstOrNull { it.key == null }?.value?.firstOrNull() ?: "HTTP $code ${c.responseMessage.orEmpty()}".trim()
        val headers = fields.entries
            .filter { it.key != null && !it.key.startsWith("X-Android-", ignoreCase = true) }
            .flatMap { (k, vs) -> vs.map { k to it } }
        return HttpResult(url, code, status, headers)
    } finally {
        c.disconnect()
    }
}

/** Follows up to 5 redirects when [follow] is set (each hop is the same single-host request the user asked for). */
private fun httpChain(start: URL, method: String, follow: Boolean): List<HttpResult> {
    val hops = mutableListOf<HttpResult>()
    var url = start
    repeat(if (follow) 6 else 1) {
        val r = httpOnce(url, method)
        hops += r
        val loc = r.header("Location")
        if (!follow || r.code !in 300..399 || loc == null) return hops
        url = URL(url, loc)
        if (url.protocol != "https" && url.protocol != "http") return hops
    }
    return hops
}

private fun statusTone(code: Int) = when (code) {
    in 200..299 -> Tone.Green
    in 300..399 -> Tone.Yellow
    else -> Tone.Red
}

private val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
private fun fmtInstant(i: Instant): String = dateFmt.format(i.atZone(ZoneId.systemDefault()))

private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

/** UTF-8 text if the bytes are clean printable text, else null. */
private fun asText(bytes: ByteArray): String? = runCatching {
    val s = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes)).toString()
    s.takeIf { t -> t.none { it.isISOControl() && it != '\n' && it != '\r' && it != '\t' } }
}.getOrNull()

private fun decodeB64(s: String): ByteArray? {
    val clean = s.filterNot { it.isWhitespace() }
    return runCatching { Base64.getDecoder().decode(clean) }.getOrNull()
        ?: runCatching { Base64.getUrlDecoder().decode(clean) }.getOrNull()
}

private fun dnsServers(context: Context): Pair<List<String>, String?> = runCatching {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val lp = cm.getLinkProperties(cm.activeNetwork)
    val servers = lp?.dnsServers?.mapNotNull { it.hostAddress?.substringBefore('%') }.orEmpty()
    val private = if (Build.VERSION.SDK_INT >= 28 && lp?.isPrivateDnsActive == true) lp.privateDnsServerName ?: "automatic" else null
    servers to private
}.getOrDefault(emptyList<String>() to null)

// ---------------------------------------------------------------- ping

private suspend fun StreamOut.pingLine(l: String) {
    when {
        l.startsWith("PING") -> text(l, Tone.Accent, bold = true)
        l.contains("time=") -> line {
            t(l.substringBefore("time="))
            t("time=" + l.substringAfter("time="), Tone.Green, bold = true)
        }
        l.contains("statistics") -> text(l, Tone.Yellow, bold = true)
        l.contains("packet loss") -> text(l, if (l.contains(" 0% packet loss")) Tone.Green else Tone.Red)
        l.startsWith("rtt") || l.startsWith("round-trip") -> text(l, Tone.Cyan)
        l.contains("nreachable") || l.contains("unknown host") || l.contains("not known") -> text(l, Tone.Red)
        else -> text(l)
    }
}

/** When apps may not open ICMP sockets: InetAddress.isReachable (ICMP if allowed, else TCP echo). */
private suspend fun StreamOut.reachabilityFallback(host: String, count: Int) {
    line { t("ping: ICMP isn't available to apps on this phone; falling back to a reachability check", Tone.Yellow) }
    val addr = blocking(8000) { InetAddress.getByName(host) }
    line { t("REACH ", Tone.Accent, bold = true); t("$host (${addr.hostAddress})", Tone.Accent, bold = true) }
    var ok = 0
    for (seq in 1..count) {
        val t0 = System.nanoTime()
        val up = runCatching { blocking(4000) { addr.isReachable(2000) } }.getOrDefault(false)
        val ms = (System.nanoTime() - t0) / 1_000_000
        if (up) ok++
        line {
            t("seq=$seq ")
            if (up) t("reachable time=$ms ms", Tone.Green, bold = true) else t("no reply", Tone.Red)
        }
        if (seq < count) delay(600)
    }
    text("$count probes, $ok answered", if (ok == count) Tone.Green else Tone.Yellow)
}

private suspend fun StreamOut.runPing(host: String, count: Int, v6: Boolean) {
    val bin = if (v6) "/system/bin/ping6" else "/system/bin/ping"
    val deadline = count * 2 + 2
    val proc = runCatching {
        ProcessBuilder(bin, "-c", "$count", "-W", "2", "-w", "$deadline", host).redirectErrorStream(true).start()
    }.getOrNull()
    if (proc == null) {
        reachabilityFallback(host, count)
        return
    }
    val seen = Collections.synchronizedList(mutableListOf<String>())
    coroutineScope {
        val reader = async(Dispatchers.IO) {
            runCatching {
                proc.inputStream.bufferedReader().use { r ->
                    while (true) {
                        val l = r.readLine() ?: break
                        seen += l
                        pingLine(l)
                    }
                }
            }
        }
        try {
            if (withTimeoutOrNull((deadline + 4) * 1000L) { reader.await() } == null) text("ping: timed out", Tone.Yellow)
        } finally {
            // Also runs on ^C: killing ping closes its stream, which ends the blocking read above.
            proc.destroy()
        }
    }
    val denied = seen.none { it.contains("bytes from") } &&
        seen.any { it.contains("not permitted", true) || it.contains("permission denied", true) || it.contains("socket", true) && it.contains("ping:") }
    if (denied) reachabilityFallback(host, count)
}

// ---------------------------------------------------------------- TLS

private class TlsInfo(val ip: String?, val protocol: String, val cipher: String, val hostnameOk: Boolean, val chain: List<X509Certificate>, val ms: Long)

private fun tlsHandshake(host: String, port: Int): TlsInfo {
    val t0 = System.nanoTime()
    val raw = Socket()
    raw.connect(InetSocketAddress(host, port), 6000)
    raw.soTimeout = 6000
    val ip = raw.inetAddress?.hostAddress
    val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(raw, host, port, true) as SSLSocket
    try {
        if (!isIpLiteral(host)) runCatching { ssl.sslParameters = ssl.sslParameters.apply { serverNames = listOf(SNIHostName(host)) } }
        ssl.startHandshake()
        val s = ssl.session
        val ok = HttpsURLConnection.getDefaultHostnameVerifier().verify(host, s)
        return TlsInfo(ip, s.protocol, s.cipherSuite, ok, s.peerCertificates.filterIsInstance<X509Certificate>(), (System.nanoTime() - t0) / 1_000_000)
    } finally {
        runCatching { ssl.close() }
    }
}

private fun dnShort(cert: X509Certificate, subject: Boolean): String {
    val ssl = SslCertificate(cert)
    val dn = if (subject) ssl.issuedTo else ssl.issuedBy
    return listOfNotNull(dn.cName.takeIf { it.isNotBlank() }?.let { "CN=$it" }, dn.oName.takeIf { it.isNotBlank() }?.let { "O=$it" })
        .joinToString(", ").ifEmpty { if (subject) cert.subjectX500Principal.name else cert.issuerX500Principal.name }
}

private fun keyInfo(cert: X509Certificate): String = when (val k = cert.publicKey) {
    is RSAPublicKey -> "RSA ${k.modulus.bitLength()}"
    is ECPublicKey -> "EC ${k.params.curve.field.fieldSize}"
    else -> k.algorithm
}

// ---------------------------------------------------------------- security headers

private class Check(val name: String, val level: Int, val detail: String) // 2 pass · 1 warn · 0 fail

private fun gradeHeaders(r: HttpResult): Pair<List<Check>, List<Check>> {
    val https = r.url.protocol == "https"
    val hsts = r.header("Strict-Transport-Security")
    val csp = r.header("Content-Security-Policy")
    val xfo = r.header("X-Frame-Options")
    val xcto = r.header("X-Content-Type-Options")
    val ref = r.header("Referrer-Policy")
    val perm = r.header("Permissions-Policy")
    val main = mutableListOf<Check>()
    main += when {
        !https -> Check("Strict-Transport-Security", 0, "site not served over HTTPS")
        hsts == null -> Check("Strict-Transport-Security", 0, "missing")
        else -> {
            val age = Regex("max-age\\s*=\\s*\"?(\\d+)", RegexOption.IGNORE_CASE).find(hsts)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val extra = buildString {
                if (hsts.contains("includeSubDomains", true)) append(" · subdomains")
                if (hsts.contains("preload", true)) append(" · preload")
            }
            if (age >= 15_552_000L) Check("Strict-Transport-Security", 2, "max-age ${age / 86_400}d$extra")
            else Check("Strict-Transport-Security", 1, "max-age only ${age / 86_400}d (want ≥ 180d)")
        }
    }
    main += when {
        csp == null -> Check("Content-Security-Policy", 0, "missing")
        csp.contains("'unsafe-inline'") || csp.contains("'unsafe-eval'") -> Check("Content-Security-Policy", 1, "present, but allows unsafe-inline/eval")
        else -> Check("Content-Security-Policy", 2, "present")
    }
    main += when {
        xfo != null && (xfo.trim().equals("DENY", true) || xfo.trim().equals("SAMEORIGIN", true)) -> Check("X-Frame-Options", 2, xfo.trim().uppercase())
        csp?.contains("frame-ancestors", true) == true -> Check("X-Frame-Options", 2, "covered by CSP frame-ancestors")
        xfo != null -> Check("X-Frame-Options", 1, "unusual value: ${xfo.take(40)}")
        else -> Check("X-Frame-Options", 0, "missing (clickjacking)")
    }
    main += if (xcto?.trim().equals("nosniff", true)) Check("X-Content-Type-Options", 2, "nosniff") else Check("X-Content-Type-Options", 0, "missing")
    main += if (ref != null) Check("Referrer-Policy", 2, ref.take(40)) else Check("Referrer-Policy", 0, "missing")
    main += if (perm != null) Check("Permissions-Policy", 2, "present") else Check("Permissions-Policy", 0, "missing")
    val notes = mutableListOf<Check>()
    r.header("Server")?.takeIf { s -> s.any { it.isDigit() } }?.let { notes += Check("Server", 1, "reveals a version: ${it.take(40)}") }
    r.header("X-Powered-By")?.let { notes += Check("X-Powered-By", 1, "reveals the stack: ${it.take(40)}") }
    r.header("Cross-Origin-Opener-Policy")?.let { notes += Check("Cross-Origin-Opener-Policy", 2, it.take(40)) }
    return main to notes
}

private fun gradeFor(main: List<Check>, notes: List<Check>): Pair<String, Tone> {
    val score = main.sumOf { if (it.level == 2) 2 else if (it.level == 1) 1 else 0 } / 2.0
    return when {
        score >= 6 && notes.none { it.level == 1 } -> "A+" to Tone.Green
        score >= 5 -> "A" to Tone.Green
        score >= 4 -> "B" to Tone.Green
        score >= 3 -> "C" to Tone.Yellow
        score >= 2 -> "D" to Tone.Yellow
        else -> "F" to Tone.Red
    }
}

private suspend fun StreamOut.check(c: Check) = line {
    when (c.level) {
        2 -> t("✓ ", Tone.Green, bold = true)
        1 -> t("! ", Tone.Yellow, bold = true)
        else -> t("✗ ", Tone.Red, bold = true)
    }
    t(c.name.padEnd(27), Tone.Fg, bold = true)
    t(c.detail, Tone.Dim)
}

// ---------------------------------------------------------------- JWT

private fun prettyJson(text: String): String = runCatching { JSONObject(text).toString(2).replace("\\/", "/") }.getOrDefault(text)

private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
private const val LOWER = "abcdefghijkmnopqrstuvwxyz"
private const val DIGITS = "23456789"
private const val SYMBOLS = "!@#$%^&*()-_=+[]{};:,.?/~"

// ---------------------------------------------------------------- commands

internal fun netCommands(): List<Cmd> = listOf(
    Cmd(listOf("ping", "ping6"), "ping [-c 1-5] <host>", "ICMP echo to one host (max 5 packets)", "network") {
        var count = 4
        var target: String? = null
        var i = 0
        while (i < args.size) {
            val a = args[i]
            when {
                a == "-c" -> { count = args.getOrNull(i + 1)?.toIntOrNull() ?: count; i++ }
                a.startsWith("-c") -> count = a.drop(2).toIntOrNull() ?: count
                a.startsWith("-") -> out.text("ping: ignoring $a (only -c is supported)", Tone.Dim)
                else -> target = a
            }
            i++
        }
        if (count > 5) out.text("ping: capped at 5 packets", Tone.Dim)
        val n = count.coerceIn(1, 5)
        val host = target?.let { cleanHost(it) }?.let { h ->
            if (h.startsWith("[")) h.substringAfter('[').substringBefore(']') else if (h.count { it == ':' } == 1) h.substringBefore(':') else h
        }
        if (host.isNullOrEmpty()) {
            out.err("usage: ping [-c 1-5] <host>")
            return@Cmd
        }
        val v6 = raw.trim().startsWith("ping6") || host.contains(':')
        stream { runPing(host, n, v6) }
    },
    Cmd(listOf("nslookup", "dig", "host"), "dig <host> [A|AAAA]", "resolve a name with the system resolver", "network") {
        val tool = raw.trim().substringBefore(' ').lowercase()
        val short = args.contains("+short")
        var type = "ANY"
        var name: String? = null
        var i = 0
        while (i < args.size) {
            val a = args[i]
            when {
                a == "-t" -> { type = args.getOrNull(i + 1)?.uppercase() ?: type; i++ }
                a.uppercase() == "A" || a.uppercase() == "AAAA" -> type = a.uppercase()
                a.startsWith("+") || a.startsWith("-") || a.startsWith("@") -> {}
                else -> name = a
            }
            i++
        }
        val host = name?.let { cleanHost(it) }?.removeSurrounding("[", "]")
        if (host.isNullOrEmpty()) {
            out.err("usage: $tool <host> [A|AAAA]")
            return@Cmd
        }
        val ctx = env.context
        stream {
            val (servers, privateDns) = dnsServers(ctx)
            val t0 = System.nanoTime()
            val addrs = blocking(8000) { InetAddress.getAllByName(host).toList() }
            val ms = (System.nanoTime() - t0) / 1_000_000
            val v4 = addrs.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }.distinct()
            val v6 = addrs.filterIsInstance<Inet6Address>().mapNotNull { it.hostAddress?.substringBefore('%') }.distinct()
            val want4 = type != "AAAA"
            val want6 = type != "A"
            val server = privateDns?.let { "private DNS: $it" } ?: servers.firstOrNull() ?: "system resolver"
            when {
                short -> {
                    if (want4) v4.forEach { text(it) }
                    if (want6) v6.forEach { text(it) }
                }
                tool == "nslookup" -> {
                    kv("Server:", server, Tone.Dim, 10)
                    blank()
                    text("Non-authoritative answer:", Tone.Dim)
                    if (want4) v4.forEach { kv("Name:", host, Tone.Dim, 10); kv("Address:", it, Tone.Dim, 10, Tone.Green) }
                    if (want6) v6.forEach { kv("Name:", host, Tone.Dim, 10); kv("Address:", it, Tone.Dim, 10, Tone.Cyan) }
                }
                tool == "host" -> {
                    if (want4) v4.forEach { line { t("$host has address "); t(it, Tone.Green, bold = true) } }
                    if (want6) v6.forEach { line { t("$host has IPv6 address "); t(it, Tone.Cyan, bold = true) } }
                }
                else -> {
                    text("; <<>> otsh dig <<>> $host", Tone.Dim)
                    text(";; QUESTION SECTION:", Tone.Yellow, bold = true)
                    text(";$host.  IN  ${if (type == "ANY") "A/AAAA" else type}", Tone.Dim)
                    text(";; ANSWER SECTION:", Tone.Yellow, bold = true)
                    if (want4) v4.forEach { line { t("$host.  IN  A     "); t(it, Tone.Green, bold = true) } }
                    if (want6) v6.forEach { line { t("$host.  IN  AAAA  "); t(it, Tone.Cyan, bold = true) } }
                    text(";; Query time: $ms msec", Tone.Dim)
                    text(";; SERVER: $server", Tone.Dim)
                }
            }
            if (want6 && v6.isEmpty() && !short) text("(no AAAA: Android hides IPv6 answers when this network has no IPv6)", Tone.Dim)
            if ((want4 && v4.isEmpty()) && (!want6 || v6.isEmpty()) && !short) err("no records")
        }
    },
    Cmd(listOf("myip", "publicip"), "myip [-6]", "public IP (one request to api.ipify.org)", "network") {
        val url = URL(if (args.contains("-6")) "https://api64.ipify.org" else "https://api.ipify.org")
        stream {
            line { t("GET ", Tone.Dim); t(url.toString(), Tone.Dim) }
            val ip = blocking(12_000) {
                val c = url.openConnection() as HttpURLConnection
                try {
                    c.connectTimeout = 6000
                    c.readTimeout = 6000
                    c.setRequestProperty("User-Agent", USER_AGENT)
                    c.inputStream.bufferedReader().use { it.readText() }.trim().take(64)
                } finally {
                    c.disconnect()
                }
            }
            if (ip.all { it.isLetterOrDigit() || it == '.' || it == ':' } && ip.isNotEmpty()) kv("public ip", ip, valueTone = Tone.Green)
            else err("myip: unexpected reply")
        }
    },
    Cmd(listOf("curl"), "curl -I [-L] <url>", "response headers only (HEAD request)", "network") {
        val flags = args.filter { it.startsWith("-") }
        val follow = flags.any { it == "--location" || (!it.startsWith("--") && it.contains('L')) }
        val head = flags.any { it == "--head" || (!it.startsWith("--") && it.contains('I')) }
        val url = args.lastOrNull { !it.startsWith("-") }?.let { normalizeUrl(it) }
        if (url == null) {
            out.err("usage: curl -I [-L] <https://host/path>")
            return@Cmd
        }
        if (!head) out.text("(otsh curl prints headers only: sending HEAD, like curl -I)", Tone.Dim)
        stream {
            val hops = blocking(40_000) { httpChain(url, "HEAD", follow) }
            hops.forEachIndexed { i, r ->
                if (i > 0) blank()
                if (hops.size > 1) text("# ${r.url}", Tone.Dim)
                line { t(r.status, statusTone(r.code), bold = true) }
                r.headers.forEach { (k, v) -> line { t("$k: ", Tone.Accent, bold = true); t(v) } }
            }
        }
    },
    Cmd(listOf("headers", "secheaders"), "headers <url>", "grade a site's security headers", "network") {
        val url = args.firstOrNull { !it.startsWith("-") }?.let { normalizeUrl(it) }
        if (url == null) {
            out.err("usage: headers <https://site>")
            return@Cmd
        }
        stream {
            line { t("GET ", Tone.Dim); t(url.toString(), Tone.Fg, bold = true) }
            val hops = blocking(40_000) { httpChain(url, "GET", follow = true) }
            hops.dropLast(1).forEach { r -> line { t("  ↳ ${r.code} → ", Tone.Dim); t(r.header("Location").orEmpty(), Tone.Yellow) } }
            val r = hops.last()
            line { t(r.status, statusTone(r.code), bold = true); if (hops.size > 1) t("  ${r.url}", Tone.Dim) }
            blank()
            val (main, notes) = gradeHeaders(r)
            main.forEach { check(it) }
            if (notes.isNotEmpty()) {
                blank()
                notes.forEach { check(it) }
            }
            blank()
            val (grade, tone) = gradeFor(main, notes)
            line {
                t("grade ", Tone.Dim)
                t(grade, tone, bold = true)
                t("  (${main.count { it.level == 2 }}/${main.size} recommended headers in good shape)", Tone.Dim)
            }
        }
    },
    Cmd(listOf("tlscheck", "sslcheck"), "tlscheck <host[:port]>", "TLS handshake: protocol, cipher, certificate", "network") {
        val hp = args.firstOrNull { !it.startsWith("-") }?.let { hostPort(it, 443) }
        if (hp == null) {
            out.err("usage: tlscheck <host[:port]>")
            return@Cmd
        }
        val (host, port) = hp
        stream {
            line { t("connecting to ", Tone.Dim); t("$host:$port", Tone.Fg, bold = true); t(" …", Tone.Dim) }
            val info = blocking(15_000) { tlsHandshake(host, port) }
            val now = Instant.now()
            kv("connected", "${info.ip ?: host}  (${info.ms} ms)", width = 11)
            kv("protocol", info.protocol, width = 11, valueTone = if (info.protocol == "TLSv1.3" || info.protocol == "TLSv1.2") Tone.Green else Tone.Red)
            kv("cipher", info.cipher, width = 11)
            line {
                t("hostname".padEnd(11), Tone.Accent, bold = true)
                if (info.hostnameOk) t("✓ matches the certificate", Tone.Green) else t("✗ does NOT match the certificate", Tone.Red, bold = true)
            }
            val leaf = info.chain.firstOrNull()
            if (leaf == null) {
                err("no certificate received")
                return@stream
            }
            blank()
            text("certificate", Tone.Yellow, bold = true)
            kv("subject", dnShort(leaf, subject = true), width = 11)
            kv("issuer", dnShort(leaf, subject = false), width = 11)
            val notAfter = leaf.notAfter.toInstant()
            val days = java.time.Duration.between(now, notAfter).toDays()
            line {
                t("valid".padEnd(11), Tone.Accent, bold = true)
                t("${fmtInstant(leaf.notBefore.toInstant())} → ${fmtInstant(notAfter)}  ")
                when {
                    days < 0 -> t("EXPIRED", Tone.Red, bold = true)
                    days < 14 -> t("$days days left", Tone.Red, bold = true)
                    days < 30 -> t("$days days left", Tone.Yellow, bold = true)
                    else -> t("$days days left", Tone.Green)
                }
            }
            kv("key", "${keyInfo(leaf)} · ${leaf.sigAlgName}", width = 11)
            val sans = runCatching {
                leaf.subjectAlternativeNames?.mapNotNull { l -> if ((l[0] as? Int) == 2 || (l[0] as? Int) == 7) l[1] as? String else null }
            }.getOrNull().orEmpty()
            if (sans.isNotEmpty()) {
                val shown = sans.take(12).joinToString(", ")
                kv("SANs", shown + if (sans.size > 12) " (+${sans.size - 12} more)" else "", width = 11)
            }
            if (info.chain.size > 1) {
                kv("chain", "${info.chain.size} certificates", width = 11)
                info.chain.drop(1).forEach { c -> line { t("".padEnd(11)); t("↳ ", Tone.Dim); t(dnShort(c, subject = true), Tone.Dim) } }
            }
        }
    },
)

internal fun toolCommands(): List<Cmd> = listOf(
    Cmd(listOf("hash", "md5sum", "sha1sum", "sha256sum", "sha512sum"), "hash <md5|sha1|sha256> <text>", "digest of some text (UTF-8)", "crypto") {
        val head = raw.trim().substringBefore(' ').lowercase()
        val algoName = if (head == "hash") args.firstOrNull()?.lowercase() else head.removeSuffix("sum")
        val text = (if (head == "hash") args.drop(1) else args).joinToString(" ")
        val algo = when (algoName) {
            "md5" -> "MD5"
            "sha1", "sha-1" -> "SHA-1"
            "sha256", "sha-256" -> "SHA-256"
            "sha512", "sha-512" -> "SHA-512"
            else -> null
        }
        if (algo == null || text.isEmpty()) {
            out.err("usage: hash md5|sha1|sha256|sha512 <text>")
            return@Cmd
        }
        val bytes = text.toByteArray(Charsets.UTF_8)
        out.line { t(hex(MessageDigest.getInstance(algo).digest(bytes)), Tone.Green, bold = true); t("  -", Tone.Dim) }
        out.text("$algo of ${bytes.size} bytes", Tone.Dim)
        if (algo == "MD5" || algo == "SHA-1") out.text("note: $algo is broken for security; use it for checksums only", Tone.Yellow)
    },
    Cmd(listOf("base64", "b64"), "base64 [-e|-d] <text>", "encode (default) or decode base64", "crypto") {
        val flags = setOf("-e", "--encode", "-d", "-D", "--decode")
        val decode = args.any { it == "-d" || it == "-D" || it == "--decode" }
        val text = args.filterNot { it in flags }.joinToString(" ")
        if (text.isEmpty()) {
            out.err("usage: base64 [-e|-d] <text>")
            return@Cmd
        }
        if (!decode) {
            out.text(Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8)), Tone.Green)
        } else {
            val bytes = decodeB64(text)
            if (bytes == null) out.err("base64: invalid input") else {
                val s = asText(bytes)
                if (s != null) out.text(s) else {
                    out.text(hex(bytes), Tone.Yellow)
                    out.text("(binary, ${bytes.size} bytes, shown as hex)", Tone.Dim)
                }
            }
        }
    },
    Cmd(listOf("urlencode"), "urlencode <text>", "percent-encode text", "crypto") {
        if (rest.isEmpty()) out.err("usage: urlencode <text>") else out.text(URLEncoder.encode(args.joinToString(" "), "UTF-8"), Tone.Green)
    },
    Cmd(listOf("urldecode"), "urldecode <text>", "decode %xx and + escapes", "crypto") {
        if (rest.isEmpty()) out.err("usage: urldecode <text>") else {
            val r = runCatching { URLDecoder.decode(args.joinToString(" "), "UTF-8") }
            r.onSuccess { out.text(it, Tone.Green) }.onFailure { out.err("urldecode: malformed escape") }
        }
    },
    Cmd(listOf("jwt"), "jwt <token>", "decode a JWT's header and payload (no verification)", "crypto") {
        val token = args.lastOrNull()?.trim()
        val parts = token?.split('.').orEmpty()
        if (token == null || parts.size < 2) {
            out.err("usage: jwt <header.payload.signature>")
            return@Cmd
        }
        val header = decodeB64(parts[0])?.let { asText(it) }
        val payload = decodeB64(parts[1])?.let { asText(it) }
        if (header == null || payload == null) {
            out.err("jwt: not a JWT (header/payload aren't base64url JSON)")
            return@Cmd
        }
        out.text("header", Tone.Yellow, bold = true)
        out.text(prettyJson(header), Tone.Cyan)
        out.text("payload", Tone.Yellow, bold = true)
        out.text(prettyJson(payload))
        val h = runCatching { JSONObject(header) }.getOrNull()
        val p = runCatching { JSONObject(payload) }.getOrNull()
        val now = Instant.now().epochSecond
        if (p != null) {
            listOf("iat" to "issued", "nbf" to "not before", "exp" to "expires").forEach { (k, label) ->
                if (p.has(k)) {
                    val v = p.optLong(k)
                    out.line {
                        t(label.padEnd(11), Tone.Accent, bold = true)
                        t(fmtInstant(Instant.ofEpochSecond(v)))
                        when {
                            k == "exp" && v < now -> t("  EXPIRED", Tone.Red, bold = true)
                            k == "exp" -> t("  valid for ${SystemDuration.format(v - now)}", Tone.Green)
                            k == "nbf" && v > now -> t("  not yet valid", Tone.Yellow, bold = true)
                            else -> {}
                        }
                    }
                }
            }
        }
        if (h?.optString("alg").equals("none", ignoreCase = true)) out.text("alg is \"none\": this token is unsigned. Never accept it server-side.", Tone.Red)
        val sig = parts.getOrNull(2).orEmpty()
        out.line {
            t("signature".padEnd(11), Tone.Accent, bold = true)
            if (sig.isEmpty()) t("none", Tone.Red) else t("${decodeB64(sig)?.size ?: 0} bytes · NOT verified (decoding only)", Tone.Yellow)
        }
    },
    Cmd(listOf("passgen", "pwgen"), "passgen [len] [-s] [-c]", "random password (-s no symbols, -c copy)", "crypto") {
        val len = (args.firstNotNullOfOrNull { it.toIntOrNull() } ?: 20).coerceIn(8, 128)
        val sets = listOfNotNull(UPPER, LOWER, DIGITS, if (args.contains("-s")) null else SYMBOLS)
        val all = sets.joinToString("")
        val rnd = SecureRandom()
        val chars = CharArray(len) { all[rnd.nextInt(all.length)] }
        // At least one from every class, at random positions.
        (0 until len).shuffled(rnd).take(sets.size).forEachIndexed { i, pos -> chars[pos] = sets[i][rnd.nextInt(sets[i].length)] }
        val pw = String(chars)
        out.text(pw, Tone.Green, bold = true)
        out.text("$len chars · ~${(len * ln(all.length.toDouble()) / ln(2.0)).toInt()} bits of entropy · look-alikes (0/O, 1/l/I) left out", Tone.Dim)
        if (args.contains("-c")) {
            if (copyToClipboard(env.context, pw, sensitive = true)) out.text("copied to the clipboard (marked sensitive)", Tone.Dim)
            else out.err("passgen: couldn't copy")
        }
    },
)

/** "1d 4h" style duration for JWT expiry. */
private object SystemDuration {
    fun format(seconds: Long): String {
        val d = seconds / 86_400
        val h = (seconds % 86_400) / 3600
        val m = (seconds % 3600) / 60
        return when {
            d > 0 -> "${d}d ${h}h"
            h > 0 -> "${h}h ${m}m"
            else -> "${m}m ${seconds % 60}s"
        }
    }
}

// ---------------------------------------------------------------- hand-off to real Linux environments

private const val TERMUX = "com.termux"
private val NETHUNTER = listOf("com.offsec.nethunter" to "NetHunter", "com.offsec.nhterm" to "NetHunter Terminal")

/** Opens [pkg] through the launcher's own app list (no package-visibility issues), else its launch intent. */
private fun ShellCall.openPackage(pkg: String): Boolean {
    val app = env.apps.firstOrNull { it.entry.packageName == pkg }
    if (app != null) {
        env.launch(app)
        return true
    }
    val intent = runCatching { env.context.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull() ?: return false
    return env.context.startSafely(intent)
}

private fun ShellCall.isInstalled(pkg: String): Boolean =
    env.apps.any { it.entry.packageName == pkg } ||
        runCatching { env.context.packageManager.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)

internal fun handoffCommands(): List<Cmd> = listOf(
    Cmd(listOf("termux"), "termux [cmd]", "open Termux (a real Linux shell); copies cmd", "handoff") {
        if (!isInstalled(TERMUX)) {
            out.err("termux: not installed")
            out.text("Termux is a free, open-source terminal with a real Linux userland (pkg, python, ssh, git…).", Tone.Dim)
            out.line { t("get it from ", Tone.Dim); t("F-Droid", Tone.Accent, bold = true); t(" (f-droid.org/packages/com.termux) or ", Tone.Dim) }
            out.line { t("GitHub", Tone.Accent, bold = true); t(" (github.com/termux/termux-app/releases). Don't mix builds from different sources.", Tone.Dim) }
            return@Cmd
        }
        val cmd = rest
        if (cmd.isNotBlank()) {
            if (copyToClipboard(env.context, cmd)) {
                out.line { t("✓ copied ", Tone.Green, bold = true); t(cmd, Tone.Fg, bold = true) }
                out.text("  in Termux: long-press → Paste, then Enter", Tone.Dim)
            } else out.err("termux: couldn't copy the command")
        }
        out.line { t("→ ", Tone.Accent); t("opening Termux", Tone.Dim) }
        if (!openPackage(TERMUX)) out.err("termux: couldn't open it")
    },
    Cmd(listOf("nethunter", "nh"), "nethunter [term]", "open Kali NetHunter / its terminal if installed", "handoff") {
        val wantTerm = args.firstOrNull()?.startsWith("term") == true
        val order = if (wantTerm) NETHUNTER.reversed() else NETHUNTER
        for ((pkg, label) in order) {
            if (isInstalled(pkg)) {
                out.line { t("→ ", Tone.Accent); t("opening ", Tone.Dim); t(label, Tone.Fg, bold = true) }
                if (!openPackage(pkg)) out.err("nethunter: couldn't open $label")
                return@Cmd
            }
        }
        out.err("nethunter: not installed")
        out.text("Kali NetHunter (by OffSec) ships through the NetHunter Store: store.nethunter.com", Tone.Dim)
        out.text("The full edition needs root and a supported kernel; NetHunter Rootless runs inside Termux.", Tone.Dim)
        out.text("Only test systems you own or are allowed to test.", Tone.Yellow)
    },
)
