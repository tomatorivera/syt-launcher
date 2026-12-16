package tomatorivera.syt.launcher.rules

/** Why some text is not a domain a rule can target. */
enum class DomainError {
    Blank,

    /** It has spaces or characters that are not letters, digits, hyphens or dots. */
    InvalidCharacters,

    /** It has no dot (`youtube`), has an empty part (`you..tube.com`) or a part that starts or ends with a hyphen. */
    NotAFullDomain,
}

/** The result of reading a domain typed by the user. */
sealed interface DomainParse {
    data class Valid(val domain: Target.Domain) : DomainParse

    data class Invalid(val error: DomainError) : DomainParse
}

/**
 * Reads [text] as a domain, however the user wrote it: with a scheme, `www.`, a path, a port, capitals or a trailing
 * dot. The domain is normalized to lowercase without any of those (`https://www.YouTube.com:443/feed` is `youtube.com`).
 * Only the ASCII form is accepted.
 */
fun parseDomain(text: String): DomainParse {
    val host = hostOf(text.trim())
    if (host.isEmpty()) return DomainParse.Invalid(DomainError.Blank)
    if (!host.all(::isHostCharacter)) return DomainParse.Invalid(DomainError.InvalidCharacters)
    val name = host.removePrefix(WWW)
    if (!isFullDomain(name)) return DomainParse.Invalid(DomainError.NotAFullDomain)
    return DomainParse.Valid(Target.Domain(name))
}

/**
 * The host of the text Chrome shows in its address bar, lowercase, or null when the text is not an address: empty,
 * with spaces (a search or Chrome's hint), or not a full host name. Chrome shows `youtube.com/feed` as often as
 * `https://youtube.com/feed`. The host is kept as it is, `www.` included, since it is only compared to the targets.
 */
fun hostOfAddressBarText(text: String): String? {
    val host = hostOf(text.trim())
    return host.takeIf { it.all(::isHostCharacter) && isFullDomain(it) }
}

private const val WWW = "www."

private fun hostOf(text: String): String {
    val withoutScheme = text.substringAfter("://")
    val authority = withoutScheme.takeWhile { it != '/' && it != '?' && it != '#' }
    val withoutUser = authority.substringAfterLast('@')
    return withoutUser.substringBefore(':').trimEnd('.').lowercase()
}

private fun isHostCharacter(c: Char): Boolean = c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '.'

private fun isFullDomain(host: String): Boolean {
    val labels = host.split('.')
    return labels.size >= 2 && labels.all { it.isNotEmpty() && !it.startsWith('-') && !it.endsWith('-') }
}
