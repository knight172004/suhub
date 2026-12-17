package com.suhub.app.browser

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

/** Resource kinds a network rule can target. */
enum class ResourceType {
    DOCUMENT, SUBDOCUMENT, SCRIPT, IMAGE, STYLESHEET, FONT, MEDIA, XHR, POPUP, OBJECT, PING, WEBSOCKET, OTHER
}

/** Neutral response used for $redirect and $rewrite rules. */
enum class RedirectResource {
    GIF_1X1, EMPTY_SCRIPT, EMPTY_STYLESHEET, EMPTY_TEXT
}

/** Cosmetic rule families. */
enum class CosmeticKind {
    SELECTOR, PROCEDURAL, STYLE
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
    val isRegex: Boolean,
    val key: String = "",
    val generichide: Boolean = false,
    val redirect: RedirectResource? = null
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

/** One cosmetic element hiding rule (##), procedural rule (#?#) or style rule (#$#). */
class CosmeticRule(
    val raw: String,
    val listId: String,
    val selector: String,
    val includeDomains: List<String>,
    val excludeDomains: List<String>,
    val exception: Boolean,
    val kind: CosmeticKind = CosmeticKind.SELECTOR,
    val styleBody: String? = null
)

/** One ##+js scriptlet rule. */
class ScriptletRule(
    val raw: String,
    val listId: String,
    val name: String,
    val args: List<String>,
    val includeDomains: List<String>,
    val excludeDomains: List<String>,
    val exception: Boolean
)

class ParsedList(
    val listId: String,
    val network: List<NetworkRule>,
    val cosmetic: List<CosmeticRule>,
    val scriptlets: List<ScriptletRule>,
    val skippedScriptlets: Int,
    val skippedCosmetic: Int,
    val cspRules: Int,
    val skippedUnsupported: Int,
    val badfilters: List<String>,
    val invalid: Int
) {
    val ruleCount: Int get() = network.size + cosmetic.size + scriptlets.size
}

/** Counts of what the compiled engine kept and what it skipped, by kind. */
data class RuleBreakdown(
    val networkRules: Int = 0,
    val exceptionRules: Int = 0,
    val generichideRules: Int = 0,
    val redirectRules: Int = 0,
    val badfiltersListed: Int = 0,
    val badfilterRemoved: Int = 0,
    val cosmeticSelectors: Int = 0,
    val cosmeticProcedural: Int = 0,
    val cosmeticStyles: Int = 0,
    val cosmeticSkipped: Int = 0,
    val scriptletsActive: Int = 0,
    val scriptletsSkipped: Int = 0,
    val cspSkipped: Int = 0,
    val unsupportedSkipped: Int = 0,
    val invalid: Int = 0
)

data class RuleCheck(val ok: Boolean, val error: String? = null, val note: String? = null)

data class FilterHit(
    val blocked: Boolean,
    val rule: String,
    val listId: String,
    val redirect: RedirectResource? = null
)

/**
 * Parser for the EasyList / EasyPrivacy filter syntax: network rules, options, @@ exceptions,
 * cosmetic rules, extended cosmetic rules (#?# mapped to the CSS subset WebView supports, #$# style
 * rules) and scriptlet rules (##+js). Rules this engine cannot run are counted and skipped.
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

    private val KNOWN_SCRIPTLETS = setOf(
        "set-constant", "set", "abort-on-property-read", "aopr", "abort-on-property-write", "aopw",
        "prevent-settimeout", "prevent-setinterval", "noeval", "prevent-fetch", "json-prune",
        "remove-attr", "remove-class", "hide-if-contains"
    )

    private val UNSUPPORTED_PROCEDURAL = listOf(
        ":has-text(", ":contains(", ":-abp-contains(", ":upward(", ":xpath(", ":matches-css(",
        ":matches-attr(", ":matches-property(", ":min-text-length(", ":style(", ":remove(",
        ":watch-attr(", ":others(", ":nth-ancestor(", ":matches-path(", ":-abp-properties(",
        ":-abp-has-text("
    )

    private sealed class LineParse {
        class Network(val rule: NetworkRule) : LineParse()
        class Cosmetic(val rule: CosmeticRule) : LineParse()
        class Scriptlet(val rule: ScriptletRule) : LineParse()
        class Badfilter(val key: String) : LineParse()
        object SkippedScriptlet : LineParse()
        object SkippedCosmetic : LineParse()
        object SkippedCsp : LineParse()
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
        val scriptlets = ArrayList<ScriptletRule>()
        val badfilters = ArrayList<String>()
        var skippedScriptlets = 0
        var skippedCosmetic = 0
        var cspRules = 0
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
                is LineParse.Scriptlet -> scriptlets.add(parsed.rule)
                is LineParse.Badfilter -> badfilters.add(parsed.key)
                LineParse.SkippedScriptlet -> skippedScriptlets++
                LineParse.SkippedCosmetic -> skippedCosmetic++
                LineParse.SkippedCsp -> cspRules++
                LineParse.Unsupported -> unsupported++
                LineParse.Invalid -> invalid++
            }
        }
        return ParsedList(
            listId, network, cosmetic, scriptlets, skippedScriptlets, skippedCosmetic,
            cspRules, unsupported, badfilters, invalid
        )
    }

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
            is LineParse.Scriptlet -> RuleCheck(true)
            is LineParse.Badfilter -> RuleCheck(true, note = "Disables a matching rule")
            LineParse.SkippedScriptlet -> RuleCheck(true, note = "Scriptlet not supported: kept as a no-op")
            LineParse.SkippedCosmetic -> RuleCheck(false, "Selector not supported in WebView")
            LineParse.SkippedCsp -> RuleCheck(true, note = "CSP rule saved; not applied (WebView cannot add response headers)")
            LineParse.Unsupported -> RuleCheck(false, "Unsupported syntax or option")
            LineParse.Invalid -> RuleCheck(false, "Invalid rule")
        }
    }

    private fun parseLine(line: String, listId: String): LineParse {
        val markerInfo = cosmeticMarker(line)
        if (markerInfo != null) return parseCosmetic(line, markerInfo.first, markerInfo.second, listId)
        if (line.startsWith("#")) return LineParse.Invalid
        return parseNetwork(line, listId)
    }

    private fun cosmeticMarker(line: String): Pair<Int, String>? {
        var best = -1
        var bestMarker = ""
        val markers = listOf("#@?#", "#@$#", "#?#", "#$#", "#@#", "##")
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
        var domainPart = line.substring(0, index).trim()
        if (domainPart.startsWith("@@")) domainPart = domainPart.substring(2)
        val body = line.substring(index + marker.length).trim()
        if (body.isEmpty()) return LineParse.Invalid
        val domains = parseCosmeticDomains(domainPart) ?: return LineParse.SkippedCosmetic
        val include = domains.first
        val exclude = domains.second
        val exception = marker == "#@#" || marker == "#@?#" || marker == "#@$#"

        if (body.startsWith("+js(")) {
            if (marker != "##" && marker != "#@#") return LineParse.SkippedScriptlet
            if (!body.endsWith(")")) return LineParse.SkippedScriptlet
            val inner = body.substring(4, body.length - 1)
            val parts = parseScriptletArgs(inner)
            if (parts.isEmpty()) return LineParse.SkippedScriptlet
            val rawName = parts[0].lowercase(Locale.US).removeSuffix(".js").trim()
            if (rawName.isEmpty() || rawName !in KNOWN_SCRIPTLETS) return LineParse.SkippedScriptlet
            val args = parts.drop(1)
            if (args.size < requiredScriptletArgs(rawName)) return LineParse.SkippedScriptlet
            return LineParse.Scriptlet(
                ScriptletRule(line, listId, rawName, args, include, exclude, exception)
            )
        }

        if (marker == "#?#" || marker == "#@?#") {
            val mapped = mapProceduralSelector(body) ?: return LineParse.SkippedCosmetic
            return LineParse.Cosmetic(
                CosmeticRule(line, listId, mapped, include, exclude, exception, CosmeticKind.PROCEDURAL, null)
            )
        }

        if (marker == "#$#" || marker == "#@$#") {
            val open = body.indexOf('{')
            val close = body.lastIndexOf('}')
            if (open <= 0 || close <= open || close != body.length - 1) return LineParse.SkippedCosmetic
            val sel = body.substring(0, open).trim()
            val decl = body.substring(open + 1, close).trim()
            if (sel.isEmpty() || decl.isEmpty() || sel.length > 300 || decl.length > 400) {
                return LineParse.SkippedCosmetic
            }
            val lowSel = sel.lowercase(Locale.US)
            val lowDecl = decl.lowercase(Locale.US)
            if (sel.contains("{") || sel.contains("}") || sel.contains("<") ||
                decl.contains("{") || decl.contains("}") || decl.contains("<") ||
                lowSel.contains(":has-text(") || lowSel.contains(":upward(") || lowSel.contains(":xpath(") ||
                lowDecl.contains("javascript:") || lowDecl.contains("expression(") ||
                lowDecl.contains("@import")
            ) return LineParse.SkippedCosmetic
            return LineParse.Cosmetic(
                CosmeticRule(line, listId, sel, include, exclude, exception, CosmeticKind.STYLE, decl)
            )
        }

        if (body.length > 300) return LineParse.Invalid
        val low = body.lowercase(Locale.US)
        for (bad in UNSUPPORTED_PROCEDURAL) {
            if (low.contains(bad)) return LineParse.SkippedCosmetic
        }
        if (body.contains("{") || body.contains("}") || body.contains("<") ||
            body.contains("\n") || body.contains("\r")
        ) return LineParse.SkippedCosmetic
        return LineParse.Cosmetic(
            CosmeticRule(line, listId, body, include, exclude, exception, CosmeticKind.SELECTOR, null)
        )
    }

    private fun parseCosmeticDomains(domainPart: String): Pair<List<String>, List<String>>? {
        val include = ArrayList<String>()
        val exclude = ArrayList<String>()
        if (domainPart.isEmpty()) return include to exclude
        for (rawPart in domainPart.split(',')) {
            val part = rawPart.trim().lowercase(Locale.US)
            if (part.isEmpty()) continue
            val neg = part.startsWith("~")
            val d = if (neg) part.substring(1) else part
            if (d.isEmpty() || d.any { !(it.isLetterOrDigit() || it == '-' || it == '.' || it == '_') } ||
                !d.contains('.')
            ) return null
            if (neg) exclude.add(d) else include.add(d)
        }
        return include to exclude
    }

    fun parseScriptletArgs(input: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c == '\\' && i + 1 < input.length) {
                val n = input[i + 1]
                if (n == ',' || n == '\\') {
                    cur.append(n)
                    i += 2
                    continue
                }
                cur.append(c)
                i++
                continue
            }
            if (c == ',') {
                out.add(cur.toString().trim())
                cur.setLength(0)
                i++
                continue
            }
            cur.append(c)
            i++
        }
        out.add(cur.toString().trim())
        while (out.size > 1 && out[out.size - 1].isEmpty()) out.removeAt(out.size - 1)
        if (out.size == 1 && out[0].isEmpty()) return emptyList()
        return out
    }

    private fun requiredScriptletArgs(name: String): Int = when (name) {
        "set-constant", "set" -> 2
        "abort-on-property-read", "aopr", "abort-on-property-write", "aopw" -> 1
        "json-prune", "remove-attr", "remove-class", "hide-if-contains" -> 1
        else -> 0
    }

    fun mapProceduralSelector(selector: String): String? {
        var s = selector.trim()
        if (s.isEmpty() || s.length > 300) return null
        val low = s.lowercase(Locale.US)
        for (bad in UNSUPPORTED_PROCEDURAL) {
            if (low.contains(bad)) return null
        }
        if (s.any { it == '{' || it == '}' || it == '<' || it == '\n' || it == '\r' }) return null
        s = Regex("(?i):-abp-has\\(").replace(s, ":has(")
        var depth = 0
        for (c in s) {
            if (c == '(') depth++
            else if (c == ')') {
                depth--
                if (depth < 0) return null
            }
        }
        if (depth != 0) return null
        return s
    }

    fun badfilterKey(line: String): String {
        var body = line.trim()
        var prefix = ""
        if (body.startsWith("@@")) {
            prefix = "@@"
            body = body.substring(2)
        }
        val dollar = body.lastIndexOf('$')
        if (dollar > 0 && dollar < body.length - 1) {
            val after = body.substring(dollar + 1)
            if (looksLikeOptions(after)) {
                val kept = ArrayList<String>()
                for (rawTok in after.split(',')) {
                    val tok = rawTok.trim()
                    if (tok.isEmpty()) continue
                    if (tok.equals("badfilter", ignoreCase = true) || tok.equals("~badfilter", ignoreCase = true)) continue
                    kept.add(tok)
                }
                val pat = body.substring(0, dollar)
                return if (kept.isEmpty()) prefix + pat else prefix + pat + "\$" + kept.joinToString(",")
            }
        }
        return prefix + body
    }

    private fun looksLikeOptions(s: String): Boolean {
        if (s.isEmpty()) return false
        val low = s.lowercase(Locale.US)
        if (low.startsWith("csp") || low.contains(",csp")) return true
        for (c in s) {
            if (!(c.isLetterOrDigit() || c == '_' || c == '~' || c == '-' || c == ',' || c == '=' ||
                    c == '|' || c == '.' || c == ':')
            ) return false
        }
        return true
    }

    fun redirectFor(value: String): RedirectResource {
        val v = value.lowercase(Locale.US).trim()
        if (v.contains("css")) return RedirectResource.EMPTY_STYLESHEET
        if (v.contains("js") || v.contains("script")) return RedirectResource.EMPTY_SCRIPT
        if (v.contains("text") || v.contains(".txt") || v.contains("empty")) return RedirectResource.EMPTY_TEXT
        if (v.contains("gif") || v.contains("png") || v.contains("jpg") || v.contains("jpeg") ||
            v.contains("image") || v.contains("1x1") || v.contains("pixel") || v.contains("transparent")
        ) return RedirectResource.GIF_1X1
        return RedirectResource.EMPTY_TEXT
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
        if (dollar > 0 && dollar < body.length - 1) {
            val after = body.substring(dollar + 1)
            if (looksLikeOptions(after)) {
                pattern = body.substring(0, dollar)
                optionText = after
            }
        }
        if (pattern.isEmpty()) return LineParse.Invalid
        if (optionText != null) {
            val lowOpts = optionText.lowercase(Locale.US)
            if (lowOpts == "csp" || lowOpts.startsWith("csp=") || lowOpts.contains(",csp=")) {
                return LineParse.SkippedCsp
            }
        }
        var thirdParty: Boolean? = null
        var important = false
        var matchCase = false
        var generichide = false
        var badfilter = false
        var redirect: RedirectResource? = null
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
                if (lower.startsWith("rewrite=") || lower.startsWith("redirect=")) {
                    val v = tok.substringAfter('=')
                    if (v.isEmpty()) return LineParse.Unsupported
                    redirect = redirectFor(v)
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
                    "badfilter" -> if (!neg) badfilter = true
                    "generichide", "ghide" -> if (!neg) generichide = true
                    "all" -> { /* no type restriction */ }
                    else -> {
                        val type = typeForToken(name) ?: return LineParse.Unsupported
                        if (neg) typesExclude.add(type) else types.add(type)
                    }
                }
            }
        }
        if (badfilter) return LineParse.Badfilter(badfilterKey(line))
        val key = badfilterKey(line)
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
                    types = types, typesExclude = typesExclude, important = important, isRegex = true,
                    key = key, generichide = generichide, redirect = redirect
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
                    types = types, typesExclude = typesExclude, important = important, isRegex = false,
                    key = key, generichide = generichide, redirect = redirect
                )
            )
        }
        val regexSource = patternToRegex(pattern, matchCase)
        return LineParse.Network(
            NetworkRule(
                raw = line, listId = listId, pattern = pattern, exception = exception,
                hostKey = null, regexSource = regexSource, matchCase = matchCase,
                thirdParty = thirdParty, domainsInclude = domainsInclude, domainsExclude = domainsExclude,
                types = types, typesExclude = typesExclude, important = important, isRegex = false,
                key = key, generichide = generichide, redirect = redirect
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
 * Compiled matcher for one set of parsed lists. Host-anchored rules go into a host hash map,
 * wildcard/path/regex rules into a 3-gram index plus an always list. Handles exceptions,
 * $important, $badfilter, $generichide, redirect substitution and extended cosmetics/scriptlets.
 */
class FilterEngine(sources: List<ParsedList>) {

    private val hostMap = HashMap<String, ArrayList<NetworkRule>>()
    private val gramIndex = HashMap<String, ArrayList<NetworkRule>>()
    private val always = ArrayList<NetworkRule>()
    private val generichideRules = ArrayList<NetworkRule>()
    private val cosmeticGeneric = ArrayList<CosmeticRule>()
    private val cosmeticGenericExceptions = ArrayList<CosmeticRule>()
    private val cosmeticByDomain = HashMap<String, ArrayList<CosmeticRule>>()
    private val cosmeticExceptionsByDomain = HashMap<String, ArrayList<CosmeticRule>>()
    private val scriptletGeneric = ArrayList<ScriptletRule>()
    private val scriptletGenericExceptions = ArrayList<ScriptletRule>()
    private val scriptletByDomain = HashMap<String, ArrayList<ScriptletRule>>()
    private val scriptletExceptionsByDomain = HashMap<String, ArrayList<ScriptletRule>>()
    private val docExceptionHosts = HashSet<String>()
    private val docExceptionRules = ArrayList<NetworkRule>()
    private val pageAllow = ConcurrentHashMap<String, String>()
    private val genericHideCache = ConcurrentHashMap<String, Boolean>()

    val breakdown: RuleBreakdown
    val networkCount: Int
    val cosmeticCount: Int
    val skippedCount: Int
    private val perList: HashMap<String, Int> = HashMap()

    init {
        val badKeys = HashSet<String>()
        for (source in sources) {
            for (k in source.badfilters) badKeys.add(k)
        }
        var netActive = 0
        var cosmActive = 0
        var skipped = 0
        var netRules = 0
        var exceptions = 0
        var gh = 0
        var redirects = 0
        var badListed = 0
        var badRemoved = 0
        var selCount = 0
        var procCount = 0
        var styleCount = 0
        var cosmSkipped = 0
        var scrActive = 0
        var scrSkipped = 0
        var cspSkip = 0
        var unsupported = 0
        var invalid = 0
        for (source in sources) {
            badListed += source.badfilters.size
            cspSkip += source.cspRules
            scrSkipped += source.skippedScriptlets
            cosmSkipped += source.skippedCosmetic
            unsupported += source.skippedUnsupported
            invalid += source.invalid
            perList[source.listId] = (perList[source.listId] ?: 0) + source.ruleCount
            for (rule in source.network) {
                if (rule.key.isNotEmpty() && badKeys.contains(rule.key)) {
                    badRemoved++
                    continue
                }
                netActive++
                if (rule.generichide) {
                    generichideRules.add(rule)
                    gh++
                    continue
                }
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
                if (rule.exception) exceptions++ else netRules++
                if (rule.redirect != null) redirects++
                if (rule.exception && rule.types.contains(ResourceType.DOCUMENT)) {
                    if (rule.hostKey != null) docExceptionHosts.add(rule.hostKey) else docExceptionRules.add(rule)
                }
            }
            for (rule in source.cosmetic) {
                cosmActive++
                when (rule.kind) {
                    CosmeticKind.SELECTOR -> selCount++
                    CosmeticKind.PROCEDURAL -> procCount++
                    CosmeticKind.STYLE -> styleCount++
                }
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
            for (s in source.scriptlets) {
                scrActive++
                if (s.exception) {
                    if (s.includeDomains.isEmpty()) {
                        scriptletGenericExceptions.add(s)
                    } else {
                        for (d in s.includeDomains) {
                            var list = scriptletExceptionsByDomain[d]
                            if (list == null) {
                                list = ArrayList()
                                scriptletExceptionsByDomain[d] = list
                            }
                            list.add(s)
                        }
                    }
                } else {
                    if (s.includeDomains.isEmpty()) {
                        scriptletGeneric.add(s)
                    } else {
                        for (d in s.includeDomains) {
                            var list = scriptletByDomain[d]
                            if (list == null) {
                                list = ArrayList()
                                scriptletByDomain[d] = list
                            }
                            list.add(s)
                        }
                    }
                }
            }
        }
        networkCount = netActive
        cosmeticCount = cosmActive
        skipped = scrSkipped + cosmSkipped + cspSkip + unsupported
        skippedCount = skipped
        breakdown = RuleBreakdown(
            networkRules = netRules,
            exceptionRules = exceptions,
            generichideRules = gh,
            redirectRules = redirects,
            badfiltersListed = badListed,
            badfilterRemoved = badRemoved,
            cosmeticSelectors = selCount,
            cosmeticProcedural = procCount,
            cosmeticStyles = styleCount,
            cosmeticSkipped = cosmSkipped,
            scriptletsActive = scrActive,
            scriptletsSkipped = scrSkipped,
            cspSkipped = cspSkip,
            unsupportedSkipped = unsupported,
            invalid = invalid
        )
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
            return FilterHit(true, b.raw, b.listId, b.redirect)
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

    fun isGenericHidden(pageUrl: String, pageHost: String): Boolean {
        if (generichideRules.isEmpty()) return false
        val cached = genericHideCache[pageUrl]
        if (cached != null) return cached
        var found = false
        for (r in generichideRules) {
            if (generichideMatches(r, pageUrl, pageHost)) {
                found = true
                break
            }
        }
        if (genericHideCache.size > 200) genericHideCache.clear()
        genericHideCache[pageUrl] = found
        return found
    }

    private fun generichideMatches(rule: NetworkRule, pageUrl: String, pageHost: String): Boolean {
        if (rule.domainsInclude.isNotEmpty() &&
            (pageHost.isEmpty() || !AdFilter.domainInList(rule.domainsInclude, pageHost))
        ) return false
        if (rule.domainsExclude.isNotEmpty() && pageHost.isNotEmpty() &&
            AdFilter.domainInList(rule.domainsExclude, pageHost)
        ) return false
        val hk = rule.hostKey
        if (hk != null) return pageHost == hk || pageHost.endsWith("." + hk)
        val rx = rule.regex() ?: return false
        return rx.containsMatchIn(pageUrl)
    }

    fun cosmeticSelectors(pageHost: String): List<String> = cosmeticSelectors(pageHost, null)

    fun cosmeticSelectors(
        pageHost: String,
        pageUrl: String?,
        genericCap: Int = 800,
        domainCap: Int = 500
    ): List<String> {
        val host = AdFilter.normalizeHost(pageHost)
        val excluded = HashSet<String>()
        for (r in cosmeticGenericExceptions) {
            if (r.kind != CosmeticKind.STYLE && domainsOk(r, host)) excluded.add(r.selector)
        }
        if (host.isNotEmpty()) {
            var h = host
            while (h.isNotEmpty()) {
                cosmeticExceptionsByDomain[h]?.forEach { r ->
                    if (r.kind != CosmeticKind.STYLE && domainsOk(r, host)) excluded.add(r.selector)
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
                    if (r.kind != CosmeticKind.STYLE && specific < domainCap && domainsOk(r, host) &&
                        !excluded.contains(r.selector) && result.add(r.selector)
                    ) specific++
                }
                val dot = h.indexOf('.')
                if (dot < 0) break
                h = h.substring(dot + 1)
            }
        }
        val hideGeneric = pageUrl != null && host.isNotEmpty() && isGenericHidden(pageUrl, host)
        if (!hideGeneric) {
            var generic = 0
            for (r in cosmeticGeneric) {
                if (generic >= genericCap) break
                if (r.kind == CosmeticKind.STYLE) continue
                if (!domainsOk(r, host)) continue
                if (excluded.contains(r.selector)) continue
                if (result.add(r.selector)) generic++
            }
        }
        return result.toList()
    }

    fun styleRulesFor(pageHost: String, pageUrl: String? = null): List<String> {
        val host = AdFilter.normalizeHost(pageHost)
        val excluded = HashSet<String>()
        for (r in cosmeticGenericExceptions) {
            if (r.kind == CosmeticKind.STYLE && domainsOk(r, host)) excluded.add(r.selector)
        }
        if (host.isNotEmpty()) {
            var h = host
            while (h.isNotEmpty()) {
                cosmeticExceptionsByDomain[h]?.forEach { r ->
                    if (r.kind == CosmeticKind.STYLE && domainsOk(r, host)) excluded.add(r.selector)
                }
                val dot = h.indexOf('.')
                if (dot < 0) break
                h = h.substring(dot + 1)
            }
        }
        val out = LinkedHashSet<String>()
        val addRule: (CosmeticRule) -> Unit = { r ->
            if (r.kind == CosmeticKind.STYLE && out.size < 200 && domainsOk(r, host)) {
                val body = r.styleBody
                if (body != null && !excluded.contains(r.selector)) {
                    out.add(r.selector + "{" + body + "}")
                }
            }
        }
        if (host.isNotEmpty()) {
            var h = host
            while (h.isNotEmpty() && out.size < 200) {
                cosmeticByDomain[h]?.forEach(addRule)
                val dot = h.indexOf('.')
                if (dot < 0) break
                h = h.substring(dot + 1)
            }
        }
        val hideGeneric = pageUrl != null && host.isNotEmpty() && isGenericHidden(pageUrl, host)
        if (!hideGeneric) {
            for (r in cosmeticGeneric) {
                if (out.size >= 200) break
                addRule(r)
            }
        }
        return out.toList()
    }

    fun scriptletsFor(pageHost: String): List<List<String>> {
        val host = AdFilter.normalizeHost(pageHost)
        val active = ArrayList<ScriptletRule>()
        val exceptions = ArrayList<ScriptletRule>()
        for (s in scriptletGeneric) {
            if (scriptletDomainsOk(s, host)) active.add(s)
        }
        if (host.isNotEmpty()) {
            var h = host
            while (h.isNotEmpty()) {
                scriptletByDomain[h]?.forEach { s ->
                    if (scriptletDomainsOk(s, host)) active.add(s)
                }
                val dot = h.indexOf('.')
                if (dot < 0) break
                h = h.substring(dot + 1)
            }
        }
        for (s in scriptletGenericExceptions) {
            if (scriptletDomainsOk(s, host)) exceptions.add(s)
        }
        if (host.isNotEmpty()) {
            var h = host
            while (h.isNotEmpty()) {
                scriptletExceptionsByDomain[h]?.forEach { s ->
                    if (scriptletDomainsOk(s, host)) exceptions.add(s)
                }
                val dot = h.indexOf('.')
                if (dot < 0) break
                h = h.substring(dot + 1)
            }
        }
        val out = ArrayList<List<String>>()
        val seen = HashSet<String>()
        for (s in active) {
            var blocked = false
            for (e in exceptions) {
                if (e.name == s.name && (e.args.isEmpty() || e.args == s.args)) {
                    blocked = true
                    break
                }
            }
            if (blocked) continue
            val key = s.name + "|" + s.args.joinToString(",")
            if (!seen.add(key)) continue
            if (out.size >= 80) break
            val call = ArrayList<String>(1 + s.args.size)
            call.add(s.name)
            call.addAll(s.args)
            out.add(call)
        }
        return out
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

    private fun scriptletDomainsOk(rule: ScriptletRule, host: String): Boolean {
        if (rule.includeDomains.isNotEmpty() && (host.isEmpty() || !AdFilter.domainInList(rule.includeDomains, host))) {
            return false
        }
        if (rule.excludeDomains.isNotEmpty() && host.isNotEmpty() &&
            AdFilter.domainInList(rule.excludeDomains, host)
        ) return false
        return true
    }
}
