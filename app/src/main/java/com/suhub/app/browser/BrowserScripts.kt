package com.suhub.app.browser

/** Injected page scripts: cosmetic hiding, anti-detection stubs and media sniffing hooks. */
object BrowserScripts {

    private const val MEDIA_HOOK = """
  function report(u) {
    try {
      if (typeof u === 'string' && u.length > 4 && u.length < 2048) {
        if (u.indexOf('http://') === 0 || u.indexOf('https://') === 0) {
          SuhubBridge.media(u);
        }
      }
    } catch (e) {}
  }
  function scan(root) {
    try {
      if (!root || !root.querySelectorAll) return;
      var nodes = root.querySelectorAll('video,audio,source');
      for (var i = 0; i < nodes.length; i++) {
        var n = nodes[i];
        if (n.currentSrc) report(n.currentSrc);
        if (n.src) report(n.src);
        if (n.getAttribute) {
          var d = n.getAttribute('data-src');
          if (d) report(d);
        }
      }
    } catch (e) {}
  }
  scan(document);
  try {
    var xhrOpen = XMLHttpRequest.prototype.open;
    XMLHttpRequest.prototype.open = function(method, url) {
      report(url);
      return xhrOpen.apply(this, arguments);
    };
    var xhrSend = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.send = function() {
      var self = this;
      this.addEventListener('load', function() {
        try { report(self.responseURL); } catch (e) {}
      });
      return xhrSend.apply(this, arguments);
    };
  } catch (e) {}
  try {
    if (window.fetch) {
      var origFetch = window.fetch;
      window.fetch = function(input, init) {
        var u = typeof input === 'string' ? input : (input && input.url ? input.url : '');
        report(u);
        return origFetch.apply(this, arguments).then(function(res) {
          try { if (res && res.url) report(res.url); } catch (e) {}
          return res;
        });
      };
    }
  } catch (e) {}
  try {
    var srcDesc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'src');
    if (srcDesc && srcDesc.set) {
      Object.defineProperty(HTMLMediaElement.prototype, 'src', {
        configurable: true,
        enumerable: srcDesc.enumerable,
        get: srcDesc.get,
        set: function(value) {
          report(value);
          return srcDesc.set.call(this, value);
        }
      });
    }
  } catch (e) {}
  try {
    var obs = new MutationObserver(function(mutations) {
      for (var i = 0; i < mutations.length; i++) {
        var added = mutations[i].addedNodes;
        for (var j = 0; j < added.length; j++) {
          var node = added[j];
          if (!node || node.nodeType !== 1) continue;
          var tag = node.tagName ? node.tagName.toLowerCase() : '';
          if (tag === 'video' || tag === 'audio' || tag === 'source') {
            if (node.src) report(node.src);
            if (node.getAttribute) {
              var d = node.getAttribute('data-src');
              if (d) report(d);
            }
          }
          scan(node);
        }
      }
    });
    obs.observe(document.documentElement || document, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ['src', 'data-src']
    });
  } catch (e) {}
  try {
    setInterval(function() {
      try {
        var entries = performance.getEntriesByType('resource');
        for (var i = 0; i < entries.length; i++) {
          var n = entries[i].name;
          if (n && (n.indexOf('.mp4') > 0 || n.indexOf('.m3u8') > 0 || n.indexOf('.mpd') > 0 || n.indexOf('.webm') > 0 || n.indexOf('.mp3') > 0 || n.indexOf('.m4a') > 0)) {
            report(n);
          }
        }
      } catch (e) {}
    }, 2500);
  } catch (e) {}
  try {
    window.open = function() { return null; };
  } catch (e) {}
"""

    private const val SHIELD_EXTRA = """
  try {
    window.adsbygoogle = window.adsbygoogle || { push: function() {} };
    window.googletag = window.googletag || { cmd: [] };
    window.canRunAds = true;
    window.adblockDetected = false;
    window.__adblockDetected = false;
    window.blockAdBlock = false;
  } catch (e) {}
  function applyCosmetic() {
    try {
      if (!document.getElementById('suhub-cosmetic')) {
        var style = document.createElement('style');
        style.id = 'suhub-cosmetic';
        style.textContent = 'ins.adsbygoogle,[id*="google_ads"],iframe[src*="doubleclick"],iframe[src*="googlesyndication"],iframe[src*="adservice"],.ads,.ad-banner,.banner-ad,.advert,.advertisement,.sponsored-ad,.sponsored-content,.sticky-ad,.sticky-banner,.sticky-bottom-ad,.adsbygoogle,[class*="ad-container"],[class*="ad-slot"],[class*="ad-wrapper"],[class*="ad-unit"],[id*="ad-container"],[id*="ad-slot"],[id*="ad-wrapper"],[class*="anti-adblock"],[class*="adblock-overlay"],[id*="adblock-overlay"]{display:none!important;visibility:hidden!important;height:0!important;min-height:0!important;}';
        (document.head || document.documentElement).appendChild(style);
      }
      var kill = function() {
        var selectors = '.ads,.adsbygoogle,.ad-banner,.banner-ad,.sticky-ad,.sticky-banner,[id^="google_ads"],[id*="ad-banner"],[class*="ad-banner"],[class*="advert"],[class*="sponsored"],[id*="adblock"],[class*="adblock"],[class*="anti-ad"],[id*="anti-ad"],[class*="popup-ad"],[class*="adsense"]';
        try {
          var nodes = document.querySelectorAll(selectors);
          for (var i = 0; i < nodes.length; i++) {
            nodes[i].style.setProperty('display', 'none', 'important');
          }
        } catch (e) {}
        var all = document.querySelectorAll('div,section,aside,p');
        for (var j = 0; j < all.length && j < 1500; j++) {
          var el = all[j];
          if (!el || !el.textContent) continue;
          if (el.childElementCount > 6) continue;
          var t = el.textContent.toLowerCase();
          if (t.length > 260) continue;
          if (t.indexOf('disable your ad blocker') >= 0 || t.indexOf('disable adblock') >= 0 || t.indexOf('adblock detected') >= 0 || t.indexOf('adblocker detected') >= 0 || t.indexOf('turn off your ad blocker') >= 0) {
            var p = el;
            for (var k = 0; k < 3 && p && p !== document.body; k++) { p = p.parentElement; }
            if (p && p !== document.body) {
              p.style.setProperty('display', 'none', 'important');
            } else {
              el.style.setProperty('display', 'none', 'important');
            }
          }
        }
      };
      kill();
      setTimeout(kill, 1200);
      setTimeout(kill, 3500);
    } catch (e) {}
  }
  applyCosmetic();
  try {
    var shieldObs = new MutationObserver(function() { applyCosmetic(); });
    shieldObs.observe(document.documentElement || document, { childList: true, subtree: true });
  } catch (e) {}
"""

    fun pageScript(shieldOn: Boolean): String {
        val shield = if (shieldOn) "true" else "false"
        val extra = if (shieldOn) SHIELD_EXTRA else ""
        return "(function(){\n  var shield = " + shield + ";\n" +
            MEDIA_HOOK +
            "  if (!shield) return;\n" +
            SHIELD_EXTRA +
            "})();"
    }
}
