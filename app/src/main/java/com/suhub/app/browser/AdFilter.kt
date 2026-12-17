package com.suhub.app.browser

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

/** Resource kinds a network rule can target. */
enum class ResourceType {
    DOCUMENT, SUBDOCUMENT, SCRIPT, IMAGE, STYLESHEET, FONT, MEDIA, XHR, POPUP, OBJECT, PING, WEBSOCKET, OTHER
}

/** One parsed network rule (block or @@ exception). The regex compiles lazily on first use. */
class NetworkRule(
    val raw: String,
    val listId: String,
    val pattern: String,
    val exception: Boolean,
    val hostKey: String?,
    val regexSource: String?,
    val matchCase: Boolean,
    val thirdParty: Boolean?,
    val domainsInclude: List<String>,
    val domainsExclude: List<String>,
    val types: Set<ResourceType>,
    val typesExclude: Set<ResourceType>,
    val important: Boolean,
    val isRegex: Boolean
) {
    @Volatile
    private var compiled: Regex? = null
    @Volatile
    private var tried: Boolean = false

    fun regex(): Regex? {
        if (hostKey != null) return null
        if (tried) return compiled
        synchronized(this) {
            if (!tried) {
                val source = regexSource ?: return null
                compiled = try {
                    if (matchCase) Regex(source) else Regex(source, RegexOption.IGNORE_CASE)
                } catch (_: Throwable) {
                    null
                }
                tried = true
            }
            return compiled
        }
    }

    fun keyword(): String? {
        if (hostKey != null || matchCase || isRegex) return null
        var best = ""
        val cur = StringBuilder()
        for (c in pattern) {
            if (c.isLetterOrDigit()) {
                cur.append(c)
            } else {
                if (cur.length > best.length) best = cur.toString()
                cur.setLength(0)
            }
        }
        if (cur.length > best.length) best = cur.toString()
        return if (best.length >= 3) best.lowercase(Locale.US) else null
    }
}

/** One cosmetic element hiding rule (##) or its exception (#@#). */
class CosmeticRule(
    val raw: String,
    val listId: String,
    val selector: String,
    val includeDomains: List<String>,
    val excludeDomains: List<String>,
    val exception: Boolean
)

class ParsedList(
    val listId: String,
    val network: List<NetworkRule>,
    val cosmetic: List<CosmeticRule>,
    val skippedScriptlets: Int,
    val skippedUnsupported: Int,
    val invalid: Int
) {
    val ruleCount: Int get() = network.size + cosmetic.size
}

data class RuleCheck(val ok: Boolean, val error: String? = null, val note: String? = null)

data class FilterHit(val blocked: Boolean, val rule: String, val listId: String)

/**
 * Parser for the EasyList / EasyPrivacy filter syntax: network rules (||domain^, |scheme, path
 * substrings, * wildcards, /regex/), options ($third-party, $domain=, $script, $image,
 * $xmlhttprequest, $document, $popup, important and friends), @@ exception rules and cosmetic
 * rules (##selector, domain##selector, #@#exception). Scriptlets (##+js) are kept as clear no-ops.
 */
object AdFilter {

    private val HOST_SIMPLE = Regex("^\\|\\|([a-z0-9][a-z0-9.\\-]*[a-z0-9])\\^$")

    private val TWO_PART = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "com.eg", "org.eg", "net.eg", "edu.eg", "gov.eg",
        "com.au", "net.au", "org.au", "co.jp", "ne.jp", "com.br", "com.cn", "com.tr", "com.sa",
        "com.ae", "co.in", "co.za", "com.mx", "com.pk", "com.ng", "com.ua", "co.kr", "com.sg",
        "com.my", "co.th", "com.ph", "com.vn", "co.id", "com.ar", "com.co", "com.pe", "com.tw",
        "com.hk", "co.nz", "co.il"
    )

    private sealed class LineParse {
        class Network(val rule: NetworkRule) : LineParse()
        class Cosmetic(val rule: CosmeticRule) : LineParse()
        object Scriptlet : LineParse()
        object Unsupported : LineParse()
        object Invalid : LineParse()
    }

    fun normalizeHost(host: String): String = host.trim().lowercase(Locale.US).trimEnd('.')

    fun sameSite(hostA: String, hostB: String): Boolean {
        val a = normalizeHost(hostA)
        val b = normalizeHost(hostB)
        if (a.isEmpty() || b.isEmpty()) return false
        return registrable(a) == registrable(b)
    }

    fun registrable(host: String): String {
        val h = normalizeHost(host)
        val parts = h.split('.')
        if (parts.size <= 2) return h
        val last2 = parts[parts.size - 2] + "." + parts[parts.size - 1]
        return if (last2 in TWO_PART && parts.size >= 3) parts[parts.size - 3] + "." + last2 else last2
    }

    fun domainInList(domains: List<String>, host: String): Boolean {
        val h = normalizeHost(host)
        if (h.isEmpty()) return false
        for (d in domains) {
            val clean = normalizeHost(d)
            if (clean.isEmpty()) continue
            if (h == clean || h.endsWith("." + clean)) return true
        }
        return false
    }

    fun inferType(url: String, accept: String?, isMainFrame: Boolean): ResourceType {
        if (isMainFrame) return ResourceType.DOCUMENT
        val a = accept?.lowercase(Locale.US) ?: ""
        val path = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        if (a.contains("image/")) return ResourceType.IMAGE
        if (a.contains("text/css")) return ResourceType.STYLESHEET
        if (a.contains("font") || path.endsWith(".woff") || path.endsWith(".woff2") ||
            path.endsWith(".ttf") || path.endsWith(".otf")
        ) return ResourceType.FONT
        if (a.contains("video/") || a.contains("audio/")) return ResourceType.MEDIA
        if (a.contains("javascript") || a.contains("ecmascript") || path.endsWith(".js")) return ResourceType.SCRIPT
        if (a.contains("text/html")) return ResourceType.SUBDOCUMENT
        if (a.contains("application/json") || a.contains("*/*")) return ResourceType.XHR
        return ResourceType.OTHER
    }

    fun parseList(listId: String, text: String): ParsedList {
        val network = ArrayList<NetworkRule>()
        val cosmetic = ArrayList<CosmeticRule>()
        var scriptlets = 0
        var unsupported = 0
        var invalid = 0
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("!") || line.startsWith("[Adblock")) continue
            val parsed = try {
                parseLine(line, listId)
            } catch (_: Throwable) {
                LineParse.Invalid
            }
            when (parsed) {
                is LineParse.Network -> network.add(parsed.rule)
                is LineParse.Cosmetic -> cosmetic.add(parsed.rule)
                LineParse.Scriptlet -> scriptlets++
                LineParse.Unsupported -> unsupported++
                LineParse.Invalid -> invalid++
            }
        }
        return ParsedList(listId, network, cosmetic, scriptlets, unsupported, invalid)
    }

    /** Validates one line typed in the custom rules editor. */
    fun checkRule(raw: String): RuleCheck {
        val line = raw.trim()
        if (line.isEmpty()) return RuleCheck(true)
        if (line.startsWith("!")) return RuleCheck(true, note = "Comment")
        return when (val parsed = try {
            parseLine(line, "custom")
        } catch (_: Throwable) {
            LineParse.Invalid
        }) {
            is LineParse.Network -> RuleCheck(true)
            is LineParse.Cosmetic -> RuleCheck(true)
            LineParse.Scriptlet -> RuleCheck(true, note = "Scriptlet kept as a no-op")
            LineParse.Unsupported -> RuleCheck(false, "Unsupported syntax or option")
            LineParse.Invalid -> RuleCheck(false, "Invalid rule")
        }
    }

    private fun parseLine(line: String, listId: String): LineParse {
        // Cosmetics first: the marker appears before any '$'.
        val markerInfo = cosmeticMarker(line)
        if (markerInfo != null) return parseCosmetic(line, markerInfo.first, markerInfo.second, listId)
        if (line.startsWith("#")) return LineParse.Invalid
        return parseNetwork(line, listId)
    }

    private fun cosmeticMarker(line: String): Pair<Int, String>? {
        var best = -1
        var bestMarker = ""
        val markers = listOf("#@#", "##", "#?#", "#$#", "#@$#")
        for (m in markers) {
            val i = line.indexOf(m)
            if (i >= 0 && (best < 0 || i < best)) {
                best = i
                bestMarker = m
            }
        }
        return if (best < 0) null else best to bestMarker
    }

    private fun parseCosmetic(line: String, index: Int, marker: String, listId: String): LineParse {
        if (marker == "#?#" || marker == "#$#" || marker == "#@$#") return LineParse.Unsupported
        var domainPart = line.substring(0, index).trim()
        if (domainPart.startsWith("@@")) domainPart = domainPart.substring(2)
        val selector = line.substring(index + marker.length).trim()
        if (selector.isEmpty()) return LineParse.Invalid
        if (selector.startsWith("+js(")) return LineParse.Scriptlet
        if (selector.length > 300) return LineParse.Invalid
        if (selector.contains(":has-text(") || selector.contains(":upward(") || selector.contains(":xpath(") ||
            selector.contains(":-abp-") || selector.contains(":matches-css") || selector.contains(":style(") ||
            selector.contains(":remove(") || selector.contains(":watch-attr(") ||
            selector.contains("{") || selector.contains("}") || selector.contains("<")
        ) return LineParse.Unsupported
        if (selector.any { it == '\n' || it == '\r' }) {
            return LineParse.Invalid
        }
        val include = ArrayList<String>()
        val exclude = ArrayList<String>()
        if (domainPart.isNotEmpty()) {
            for (rawPart in domainPart.split(',')) {
                val part = rawPart.trim().lowercase(Locale.US)
                if (part.isEmpty()) continue
                val neg = part.startsWith("~")
                val d = if (neg) part.substring(1) else part
                if (d.isEmpty() || d.any { !(it.isLetterOrDigit() || it == '-' || it == '.') } || !d.contains('.')) {
                    return LineParse.Unsupported
                }
                if (neg) exclude.add(d) else include.add(d)
            }
        }
        val exception = marker == "#@#"
        return LineParse.Cosmetic(CosmeticRule(line, listId, selector, include, exclude, exception))
    }

    private fun parseNetwork(line: String, listId: String): LineParse {
        var body = line
        var exception = false
        if (body.startsWith("@@")) {
            exception = true
            body = body.substring(2)
        }
        var pattern = body
        var optionText: String? = null
        val dollar = body.lastIndexOf('$')
        if (dollar > 0) {
            val after = body.substring(dollar + 1)
            if (after.isNotEmpty() && after.all { it.isLetterOrDigit() || it == '_' || it == '~' || it == '-' || it == ',' || it == '=' || it == '|' || it == '.' || it == ':' }) {
                pattern = body.substring(0, dollar)
                optionText = after
            }
        }
        if (pattern.isEmpty()) return LineParse.Invalid
        var thirdParty: Boolean? = null
        var important = false
        var matchCase = false
        val domainsInclude = ArrayList<String>()
        val domainsExclude = ArrayList<String>()
        val types = HashSet<ResourceType>()
        val typesExclude = HashSet<ResourceType>()
        if (optionText != null) {
            for (rawTok in optionText.split(',')) {
                val tok = rawTok.trim()
                if (tok.isEmpty()) continue
                val lower = tok.lowercase(Locale.US)
                if (lower.startsWith("domain=")) {
                    val value = tok.substring(7)
                    for (rawDomain in value.split('|')) {
                        val clean = rawDomain.trim().lowercase(Locale.US)
                        if (clean.isEmpty()) continue
                        if (clean.startsWith("~")) {
                            val h = clean.substring(1)
                            if (h.isNotEmpty()) domainsExclude.add(h)
                        } else {
                            domainsInclude.add(clean)
                        }
                    }
                    continue
                }
                var neg = false
                var name = lower
                if (name.startsWith("~")) {
                    neg = true
                    name = name.substring(1)
                }
                when (name) {
                    "third-party", "3p" -> thirdParty = if (neg) false else true
                    "first-party", "1p" -> thirdParty = if (neg) true else false
                    "important" -> if (!neg) important = true
                    "match-case" -> if (!neg) matchCase = true
                    "all" -> { /* no type restriction */ }
                    else -> {
                        val type = typeForToken(name) ?: return LineParse.Unsupported
                        if (neg) typesExclude.add(type) else types.add(type)
                    }
                }
            }
        }
        val isRegex = pattern.length > 2 && pattern.startsWith("/") && pattern.endsWith("/") &&
            pattern.lastIndexOf('/') == pattern.length - 1
        if (isRegex) {
            val end = pattern.lastIndexOf('/')
            val regexBody = pattern.substring(1, end)
            if (regexBody.isEmpty()) return LineParse.Invalid
            val flags = if (matchCase) 0 else Pattern.CASE_INSENSITIVE
            try {
                Pattern.compile(regexBody, flags)
            } catch (_: Throwable) {
                return LineParse.Invalid
            }
            return LineParse.Network(
                NetworkRule(
                    raw = line, listId = listId, pattern = pattern, exception = exception,
                    hostKey = null, regexSource = regexBody, matchCase = matchCase,
                    thirdParty = thirdParty, domainsInclude = domainsInclude, domainsExclude = domainsExclude,
                    types = types, typesExclude = typesExclude, important = important, isRegex = true
                )
            )
        }
        val lowerPattern = pattern.lowercase(Locale.US)
        val hostMatch = HOST_SIMPLE.matchEntire(lowerPattern)
        if (hostMatch != null) {
            return LineParse.Network(
                NetworkRule(
                    raw = line, listId = listId, pattern = pattern, exception = exception,
                    hostKey = hostMatch.groupValues[1], regexSource = null, matchCase = matchCase,
                    thirdParty = thirdParty, domainsInclude = domainsInclude, domainsExclude = domainsExclude,
                    types = types, typesExclude = typesExclude, important = important, isRegex = false
                )
            )
        }
        val regexSource = patternToRegex(pattern, matchCase)
        return LineParse.Network(
            NetworkRule(
                raw = line, listId = listId, pattern = pattern, exception = exception,
                hostKey = null, regexSource = regexSource, matchCase = matchCase,
                thirdParty = thirdParty, domainsInclude = domainsInclude, domainsExclude = domainsExclude,
                types = types, typesExclude = typesExclude, important = important, isRegex = false
            )
        )
    }

    private fun typeForToken(name: String): ResourceType? = when (name) {
        "script" -> ResourceType.SCRIPT
        "image" -> ResourceType.IMAGE
        "xmlhttprequest", "xhr" -> ResourceType.XHR
        "document", "doc" -> ResourceType.DOCUMENT
        "subdocument" -> ResourceType.SUBDOCUMENT
        "popup" -> ResourceType.POPUP
        "stylesheet", "css" -> ResourceType.STYLESHEET
        "font" -> ResourceType.FONT
        "media" -> ResourceType.MEDIA
        "object", "object-subrequest" -> ResourceType.OBJECT
        "other" -> ResourceType.OTHER
        "ping" -> ResourceType.PING
        "websocket" -> ResourceType.WEBSOCKET
        else -> null
    }

    fun patternToRegex(pattern: String, matchCase: Boolean): String {
        val sb = StringBuilder()
        var i = 0
        if (pattern.startsWith("||")) {
            sb.append("^(?:[a-z][a-z0-9+.\\-]*:)?//(?:[^/?#]*\\.)?")
            i = 2
        } else if (pattern.startsWith("|")) {
            sb.append("^")
            i = 1
        }
        var end = pattern.length
        if (end > i && pattern.endsWith("|")) end -= 1
        while (i < end) {
            val c = pattern[i]
            when (c) {
                '*' -> sb.append(".*")
                '^' -> sb.append("(?:[^a-zA-Z0-9_.%\\-]|$)")
                else -> {
                    if ("\\.[]{}()?+^$|".indexOf(c) >= 0) sb.append('\\')
                    sb.append(c)
                }
            }
            i++
        }
        if (end < pattern.length) sb.append("$")
        return sb.toString()
    }
}

/**
 * Compiled matcher for one set of parsed lists. Host-anchored rules go into a host hash map for
 * the fast path; wildcard, path and regex rules get a 3-gram keyword index plus a small always
 * list. Exception rules (@@) and $important follow the usual precedence.
 */
class FilterEngine(sources: List<ParsedList>) {

    private val hostMap = HashMap<String, ArrayList<NetworkRule>>()
    private val gramIndex = HashMap<String, ArrayList<NetworkRule>>()
    private val always = ArrayList<NetworkRule>()
    private val cosmeticGeneric = ArrayList<CosmeticRule>()
    private val cosmeticGenericExceptions = ArrayList<CosmeticRule>()
    private val cosmeticByDomain = HashMap<String, ArrayList<CosmeticRule>>()
    private val cosmeticExceptionsByDomain = HashMap<String, ArrayList<CosmeticRule>>()
    private val docExceptionHosts = HashSet<String>()
    private val docExceptionRules = ArrayList<NetworkRule>()
    private val pageAllow = ConcurrentHashMap<String, String>()

    val networkCount: Int
    val cosmeticCount: Int
    val skippedCount: Int
    private val perList: HashMap<String, Int> = HashMap()

    init {
        var net = 0
        var cosm = 0
        var skipped = 0
        for (source in sources) {
            net += source.network.size
            cosm += source.cosmetic.size
            skipped += source.skippedScriptlets + source.skippedUnsupported
            perList[source.listId] = (perList[source.listId] ?: 0) + source.ruleCount
            for (rule in source.network) {
                if (rule.hostKey != null) {
                    var list = hostMap[rule.hostKey]
                    if (list == null) {
                        list = ArrayList()
                        hostMap[rule.hostKey] = list
                    }
                    list.add(rule)
                } else {
                    val kw = rule.keyword()
                    if (kw != null) {
                        val key = kw.substring(0, 3)
                        var list = gramIndex[key]
                        if (list == null) {
                            list = ArrayList()
                            gramIndex[key] = list
                        }
                        list.add(rule)
                    } else {
                        always.add(rule)
                    }
                }
                if (rule.exception && rule.types.contains(ResourceType.DOCUMENT)) {
                    if (rule.hostKey != null) docExceptionHosts.add(rule.hostKey) else docExceptionRules.add(rule)
                }
            }
            for (rule in source.cosmetic) {
                if (rule.exception) {
                    if (rule.includeDomains.isEmpty()) {
                        cosmeticGenericExceptions.add(rule)
                    } else {
                        for (d in rule.includeDomains) {
                            var list = cosmeticExceptionsByDomain[d]
                            if (list == null) {
                                list = ArrayList()
                                cosmeticExceptionsByDomain[d] = list
                            }
                            list.add(rule)
                        }
                    }
                } else {
                    if (rule.includeDomains.isEmpty()) {
                        cosmeticGeneric.add(rule)
                    } else {
                        for (d in rule.includeDomains) {
                            var list = cosmeticByDomain[d]
                            if (list == null) {
                                list = ArrayList()
                                cosmeticByDomain[d] = list
                            }
                            list.add(rule)
                        }
                    }
                }
            }
        }
        networkCount = net
        cosmeticCount = cosm
        skippedCount = skipped
    }

    fun countsByList(): Map<String, Int> = perList.toMap()

    fun decide(url: String, pageUrl: String, type: ResourceType): FilterHit? {
        if (!BrowserUrl.isHttp(url)) return null
        val pageHost = BrowserUrl.hostOf(pageUrl)
        if (type == ResourceType.DOCUMENT) return null
        if (pageHost.isNotEmpty()) {
            pageAllowed(pageUrl, pageHost)?.let { return it }
        }
        val urlHost = BrowserUrl.hostOf(url)
        if (urlHost.isEmpty()) return null
        val thirdParty = pageHost.isNotEmpty() && !AdFilter.sameSite(urlHost, pageHost)
        val urlLower = url.lowercase(Locale.US)
        var block: NetworkRule? = null
        var exception: NetworkRule? = null
        val seen = HashSet<NetworkRule>()
        val consider: (NetworkRule) -> Unit = { rule ->
            if (seen.add(rule) && matches(rule, url, urlLower, pageHost, type, thirdParty)) {
                if (rule.exception) {
                    val cur = exception
                    if (cur == null || (rule.important && !cur.important)) exception = rule
                } else {
                    val cur = block
                    if (cur == null || (rule.important && !cur.important)) block = rule
                }
            }
        }
        var h = urlHost
        while (h.isNotEmpty()) {
            hostMap[h]?.forEach(consider)
            val dot = h.indexOf('.')
            if (dot < 0) break
            h = h.substring(dot + 1)
        }
        if (urlLower.length >= 3) {
            for (i in 0..(urlLower.length - 3)) {
                gramIndex[urlLower.substring(i, i + 3)]?.forEach(consider)
            }
        }
        for (rule in always) consider(rule)
        val b = block
        val e = exception
        if (b != null) {
            if (e != null && (!b.important || e.important)) return FilterHit(false, e.raw, e.listId)
            return FilterHit(true, b.raw, b.listId)
        }
        return null
    }

    private fun pageAllowed(pageUrl: String, pageHost: String): FilterHit? {
        val cached = pageAllow[pageUrl]
        if (cached != null) return if (cached.isEmpty()) null else FilterHit(false, cached, "document")
        var rule: String = ""
        var h = pageHost
        while (h.isNotEmpty() && rule.isEmpty()) {
            if (docExceptionHosts.contains(h)) rule = "@@||" + h + "^"
            val dot = h.indexOf('.')
            if (dot < 0) break
            h = h.substring(dot + 1)
        }
        if (rule.isEmpty() && docExceptionRules.isNotEmpty()) {
            for (r in docExceptionRules) {
                if (matches(r, pageUrl, pageUrl.lowercase(Locale.US), pageHost, ResourceType.DOCUMENT, false)) {
                    rule = r.raw
                    break
                }
            }
        }
        if (pageAllow.size > 200) pageAllow.clear()
        pageAllow[pageUrl] = rule
        return if (rule.isEmpty()) null else FilterHit(false, rule, "document")
    }

    private fun matches(
        rule: NetworkRule,
        url: String,
        urlLower: String,
        pageHost: String,
        type: ResourceType,
        thirdParty: Boolean
    ): Boolean {
        val tp = rule.thirdParty
        if (tp != null && tp != thirdParty) return false
        if (rule.types.isNotEmpty() && !rule.types.contains(type)) return false
        if (rule.typesExclude.isNotEmpty() && rule.typesExclude.contains(type)) return false
        if (rule.domainsInclude.isNotEmpty() &&
            (pageHost.isEmpty() || !AdFilter.domainInList(rule.domainsInclude, pageHost))
        ) return false
        if (rule.domainsExclude.isNotEmpty() && pageHost.isNotEmpty() &&
            AdFilter.domainInList(rule.domainsExclude, pageHost)
        ) return false
        if (rule.hostKey != null) return true
        val rx = rule.regex() ?: return false
        val target = if (rule.matchCase) url else urlLower
        return rx.containsMatchIn(target)
    }

    fun cosmeticSelectors(pageHost: String, genericCap: Int = 800, domainCap: Int = 500): List<String> {
        val host = AdFilter.normalizeHost(pageHost)
        val excluded = HashSet<String>()
        for (r in cosmeticGenericExceptions) {
            if (domainsOk(r, host)) excluded.add(r.selector)
        }
        if (host.isNotEmpty()) {
            var h = host
            while (h.isNotEmpty()) {
                cosmeticExceptionsByDomain[h]?.forEach { r ->
                    if (domainsOk(r, host)) excluded.add(r.selector)
                }
                val dot = h.indexOf('.')
                if (dot < 0) break
                h = h.substring(dot + 1)
            }
        }
        val result = LinkedHashSet<String>()
        var specific = 0
        if (host.isNotEmpty()) {
            var h = host
            while (h.isNotEmpty() && specific < domainCap) {
                cosmeticByDomain[h]?.forEach { r ->
                    if (specific < domainCap && domainsOk(r, host) && !excluded.contains(r.selector) &&
                        result.add(r.selector)
                    ) specific++
                }
                val dot = h.indexOf('.')
                if (dot < 0) break
                h = h.substring(dot + 1)
            }
        }
        var generic = 0
        for (r in cosmeticGeneric) {
            if (generic >= genericCap) break
            if (!domainsOk(r, host)) continue
            if (excluded.contains(r.selector)) continue
            if (result.add(r.selector)) generic++
        }
        return result.toList()
    }

    private fun domainsOk(rule: CosmeticRule, host: String): Boolean {
        if (rule.includeDomains.isNotEmpty() && (host.isEmpty() || !AdFilter.domainInList(rule.includeDomains, host))) {
            return false
        }
        if (rule.excludeDomains.isNotEmpty() && host.isNotEmpty() &&
            AdFilter.domainInList(rule.excludeDomains, host)
        ) return false
        return true
    }
}
