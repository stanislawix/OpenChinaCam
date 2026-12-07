package app.openchinacam.setup

data class ServerAddress(val host: String, val port: Int) {
    override fun toString() = "$host:$port"
}

sealed interface Parsed<out T> {
    data class Ok<T>(val value: T) : Parsed<T>
    data class Invalid(val reason: InputError) : Parsed<Nothing>
}

enum class InputError {
    SSID_EMPTY, SSID_TOO_LONG, PASSWORD_TOO_SHORT, PASSWORD_TOO_LONG,
    SERVER_EMPTY, SERVER_NO_PORT, SERVER_BAD_PORT, SERVER_HAS_SPACES, SERVER_TOO_LONG,
}

val VENDOR_SERVER = ServerAddress("sig.gps555.net", 8882)

private fun String.utf8Len() = toByteArray(Charsets.UTF_8).size

fun checkSsid(ssid: String): InputError? = when {
    ssid.isEmpty() -> InputError.SSID_EMPTY
    ssid.utf8Len() > 32 -> InputError.SSID_TOO_LONG
    else -> null
}

fun checkPassword(pw: String): InputError? = when {
    pw.utf8Len() < 8 -> InputError.PASSWORD_TOO_SHORT
    pw.utf8Len() > 63 -> InputError.PASSWORD_TOO_LONG
    else -> null
}

fun parseServer(text: String): Parsed<ServerAddress> {
    fun bad(e: InputError) = Parsed.Invalid(e)
    val t = text.trim()
    if (t.utf8Len() > 255) return bad(InputError.SERVER_TOO_LONG)
    val i = t.lastIndexOf(':')
    if (i < 0) return bad(if (t.isEmpty()) InputError.SERVER_EMPTY else InputError.SERVER_NO_PORT)
    val host = t.substring(0, i)
    val port = t.substring(i + 1)
    if (host.isEmpty()) return bad(InputError.SERVER_EMPTY)
    if (host.any { it.isWhitespace() }) return bad(InputError.SERVER_HAS_SPACES)
    // shortcut: IPv6 literals unsupported (extra ':' in host), add bracket parsing if ever needed
    if (':' in host) return bad(InputError.SERVER_BAD_PORT)
    val p = port.takeIf { it.isNotEmpty() && it.length <= 5 && it.all { c -> c in '0'..'9' } }?.toInt()
    if (p == null || p !in 1..65535) return bad(InputError.SERVER_BAD_PORT)
    return Parsed.Ok(ServerAddress(host, p))
}
