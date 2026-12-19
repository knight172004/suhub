package com.suhub.app.browser

import org.json.JSONObject

/** Injected page scripts: cosmetic hiding, anti-detection stubs and media sniffing hooks. */
object BrowserScripts {

    private const val MEDIA_HOOK = """
  function absolutize(u) {
    try {
      if (typeof u !== 'string') return '';
      var s = u.trim();
      if (!s || s.length < 5 || s.length > 2048) return '';
      if (s.indexOf('blob:') === 0 || s.indexOf('data:') === 0 || s.indexOf('javascript:') === 0) return '';
      if (s.indexOf('//') === 0) s = location.protocol + s;
      if (s.indexOf('http://') !== 0 && s.indexOf('https://') !== 0) s = new URL(s, location.href).href;
      if (s.indexOf('http://') === 0 || s.indexOf('https://') === 0) return s;
    } catch (e) {}
    return '';
  }
  function mediaUrl(u) {
    try {
      var s = absolutize(u);
      if (!s) return '';
      var low = s.toLowerCase();
      if (/\.(?:m3u8|mpd|mp4|m4v|webm|mkv|mov|3gp|mp3|m4a|aac|ogg|opus|wav|flac|zip|pdf|apk|srt|vtt|ass|ssa)(?:[?#]|${'$'})/.test(low)) return s;
      if (low.indexOf('videoplayback') >= 0) return s;
      if (low.indexOf('.m3u8') >= 0 || low.indexOf('.mpd') >= 0) return s;
    } catch (e) {}
    return '';
  }
  var __suhubSeen = {};
  var __suhubSeenCount = 0;
  function __suhubFirst(u) {
    try {
      if (__suhubSeen[u]) return false;
      __suhubSeen[u] = 1;
      __suhubSeenCount++;
      if (__suhubSeenCount > 800) {
        __suhubSeen = {};
        __suhubSeenCount = 1;
        __suhubSeen[u] = 1;
      }
      return true;
    } catch (e) { return true; }
  }
  function report(u) {
    try {
      var s = mediaUrl(u);
      if (s && __suhubFirst(s)) SuhubBridge.media(s);
    } catch (e) {}
  }
  function reportRaw(u) {
    try {
      var s = absolutize(u);
      if (s && __suhubFirst(s)) SuhubBridge.media(s);
    } catch (e) {}
  }
  function reportTyped(u, kind, mime) {
    try {
      var s = absolutize(u);
      if (!s || !__suhubFirst('t:' + s)) return;
      SuhubBridge.meta(JSON.stringify({ t: document.title || '', m: [{ u: s, k: kind || '', mt: mime || '', d: 0, w: 0, h: 0 }] }));
    } catch (e) {}
  }
  var metaTimer = 0;
  function scanMetaSoon() {
    try {
      if (metaTimer) return;
      metaTimer = setTimeout(function() { metaTimer = 0; scanMeta(); }, 250);
    } catch (e) {}
  }
  function scan(root) {
    try {
      if (!root || !root.querySelectorAll) return;
      var nodes = root.querySelectorAll('video,audio,source,track');
      for (var i = 0; i < nodes.length; i++) {
        var n = nodes[i];
        var u = n.currentSrc || n.src || '';
        if (!u && n.getAttribute) u = n.getAttribute('data-src') || '';
        if (!u) continue;
        if (mediaUrl(u)) report(u);
        else scanMetaSoon();
      }
      var links = root.querySelectorAll('a[href]');
      var linkLimit = Math.min(links.length, 60);
      for (var k = 0; k < linkLimit; k++) {
        var h = links[k].getAttribute('href') || '';
        if (h && h.length < 1024 && mediaUrl(h)) reportRaw(h);
      }
    } catch (e) {}
  }
  function scanMeta() {
    try {
      var title = document.title || '';
      var out = [];
      var nodes = document.querySelectorAll('video,audio,source');
      for (var i = 0; i < nodes.length && out.length < 12; i++) {
        var n = nodes[i];
        var tag = n.tagName ? n.tagName.toLowerCase() : '';
        var u = n.currentSrc || n.src || '';
        if (!u && n.getAttribute) u = n.getAttribute('data-src') || '';
        u = absolutize(u);
        if (!u) continue;
        var item = { u: u, k: tag === 'audio' ? 'audio' : 'video', mt: n.type || '' };
        var media = (tag === 'source' && n.parentElement) ? n.parentElement : n;
        if (media && isFinite(media.duration) && media.duration > 0) item.d = Math.round(media.duration);
        if (media && media.videoWidth > 0) item.w = media.videoWidth;
        if (media && media.videoHeight > 0) item.h = media.videoHeight;
        out.push(item);
      }
      var imgs = [];
      var imgNodes = document.querySelectorAll('img');
      var imgLimit = Math.min(imgNodes.length, 60);
      for (var j = 0; j < imgLimit && imgs.length < 20; j++) {
        var im = imgNodes[j];
        var w = im.naturalWidth || 0;
        var h = im.naturalHeight || 0;
        if (w < 200 || h < 200) continue;
        var iu = absolutize(im.currentSrc || im.src || '');
        if (!iu) continue;
        var il = iu.toLowerCase();
        if (/\.svg(?:[?#]|${'$'})|\.ico(?:[?#]|${'$'})/.test(il)) continue;
        if (/(?:^|[/_.-])(?:favicon|icon|icons|logo|logos|sprite|sprites|avatar|emoji)(?:[/_.-]|${'$'})/.test(il)) continue;
        if (/hqdefault|mqdefault|sddefault|maxresdefault/.test(il)) continue;
        imgs.push({ u: iu, w: w, h: h });
      }
      if (title || out.length > 0 || imgs.length > 0) SuhubBridge.meta(JSON.stringify({ t: title, m: out, i: imgs }));
    } catch (e) {}
  }
  scan(document);
  scanMeta();
  try { setTimeout(scanMeta, 1500); } catch (e) {}
  try { setTimeout(scanMeta, 4500); } catch (e) {}
  try {
    var scriptNodes = document.querySelectorAll('script');
    var urlRe = /https?:\/\/[^\s"'<>\\]+/gi;
    for (var si = 0; si < scriptNodes.length && si < 60; si++) {
      var txt = scriptNodes[si].textContent || '';
      if (!txt || txt.length > 400000) continue;
      var m;
      var checked = 0;
      while ((m = urlRe.exec(txt)) !== null && checked < 300) {
        checked++;
        var cand = m[0].replace(/[),;}\]]+${'$'}/, '');
        var low = cand.toLowerCase();
        if (mediaUrl(cand) || low.indexOf('mime=video') >= 0 || low.indexOf('mime=audio') >= 0) {
          reportRaw(cand);
        }
      }
    }
  } catch (e) {}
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
        try {
          var ct = self.getResponseHeader('content-type') || '';
          if (mediaUrl(self.responseURL)) report(self.responseURL);
          else if (/^(?:video|audio)\//i.test(ct) || /mpegurl|dash\+xml/i.test(ct)) reportTyped(self.responseURL, '', ct);
        } catch (e) {}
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
          try {
            var ct = (res && res.headers && res.headers.get('content-type')) || '';
            if (res && res.url && mediaUrl(res.url)) report(res.url);
            else if (res && res.url && (/^(?:video|audio)\//i.test(ct) || /mpegurl|dash\+xml/i.test(ct))) reportTyped(res.url, '', ct);
          } catch (e) {}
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
          var s = mediaUrl(value);
          if (s) SuhubBridge.media(s);
          else scanMetaSoon();
          return srcDesc.set.call(this, value);
        }
      });
    }
  } catch (e) {}
  try {
    var __suhubMediaScanTimer = 0;
    var __suhubMediaAdded = [];
    var __suhubFlushMedia = function() {
      __suhubMediaScanTimer = 0;
      try {
        for (var k = 0; k < __suhubMediaAdded.length && k < 40; k++) {
          var el = __suhubMediaAdded[k];
          if (!el || !el.isConnected) continue;
          scan(el);
        }
      } catch (e) {}
      __suhubMediaAdded = [];
    };
    var obs = new MutationObserver(function(mutations) {
      try {
        for (var i = 0; i < mutations.length; i++) {
          var mu = mutations[i];
          if (mu.type === 'attributes' && mu.target) {
            var mt = mu.target.tagName ? mu.target.tagName.toLowerCase() : '';
            if (mt === 'video' || mt === 'audio' || mt === 'source') {
              var sv = mu.target.currentSrc || mu.target.src || mu.target.getAttribute('src') || '';
              if (sv && mediaUrl(sv)) report(sv);
              else scanMetaSoon();
            }
            continue;
          }
          var added = mu.addedNodes;
          for (var j = 0; j < added.length; j++) {
            var node = added[j];
            if (!node || node.nodeType !== 1) continue;
            var tag = node.tagName ? node.tagName.toLowerCase() : '';
            if (tag === 'video' || tag === 'audio' || tag === 'source') {
              var nu = node.currentSrc || node.src || (node.getAttribute ? (node.getAttribute('data-src') || '') : '');
              if (nu && mediaUrl(nu)) report(nu);
              else scanMetaSoon();
            }
            if (__suhubMediaAdded.length < 40) __suhubMediaAdded.push(node);
          }
        }
        if (__suhubMediaAdded.length > 0 && !__suhubMediaScanTimer) {
          __suhubMediaScanTimer = setTimeout(__suhubFlushMedia, 450);
        }
      } catch (e) {}
    });
    obs.observe(document.documentElement || document, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ['src', 'data-src']
    });
  } catch (e) {}
  try {
    var __suhubPerfTicks = 0;
    var __suhubPerfTimer = setInterval(function() {
      try {
        __suhubPerfTicks++;
        if (__suhubPerfTicks > 60) {
          clearInterval(__suhubPerfTimer);
          return;
        }
        if (document.hidden) return;
        var entries = performance.getEntriesByType('resource');
        for (var i = 0; i < entries.length; i++) {
          var n = entries[i].name;
          if (n && mediaUrl(n)) report(n);
        }
      } catch (e) {}
    }, 5000);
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
  function __suhubHideAds(withText) {
    try {
      if (!document.getElementById('suhub-cosmetic')) {
        var style = document.createElement('style');
        style.id = 'suhub-cosmetic';
        style.textContent = 'ins.adsbygoogle,[id*="google_ads"],iframe[src*="doubleclick"],iframe[src*="googlesyndication"],iframe[src*="adservice"],.ads,.ad-banner,.banner-ad,.advert,.advertisement,.sponsored-ad,.sponsored-content,.sticky-ad,.sticky-banner,.sticky-bottom-ad,.adsbygoogle,[class*="ad-container"],[class*="ad-slot"],[class*="ad-wrapper"],[class*="ad-unit"],[id*="ad-container"],[id*="ad-slot"],[id*="ad-wrapper"],[class*="anti-adblock"],[class*="adblock-overlay"],[id*="adblock-overlay"]{display:none!important;visibility:hidden!important;height:0!important;min-height:0!important;}';
        (document.head || document.documentElement).appendChild(style);
      }
      var selectors = '.ads,.adsbygoogle,.ad-banner,.banner-ad,.sticky-ad,.sticky-banner,[id^="google_ads"],[id*="ad-banner"],[class*="ad-banner"],[class*="advert"],[class*="sponsored"],[id*="adblock"],[class*="adblock"],[class*="anti-ad"],[id*="anti-ad"],[class*="popup-ad"],[class*="adsense"]';
      try {
        var nodes = document.querySelectorAll(selectors);
        for (var i = 0; i < nodes.length; i++) {
          nodes[i].style.setProperty('display', 'none', 'important');
        }
      } catch (e) {}
      if (withText) {
        var all = document.querySelectorAll('div,section,aside,p');
        for (var j = 0; j < all.length && j < 500; j++) {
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
      }
    } catch (e) {}
  }
  try {
    __suhubHideAds(true);
    setTimeout(function() { __suhubHideAds(false); }, 1500);
    var __suhubShieldTimer = 0;
    var shieldObs = new MutationObserver(function() {
      try {
        if (__suhubShieldTimer) return;
        __suhubShieldTimer = setTimeout(function() { __suhubShieldTimer = 0; __suhubHideAds(false); }, 300);
      } catch (e) {}
    });
    shieldObs.observe(document.documentElement || document, { childList: true, subtree: true });
  } catch (e) {}
"""

    private const val FINGERPRINT_NOISE = """
  try {
    if (!window.__suhubFp) {
      window.__suhubFp = true;
      var fpSeed = (Date.now() % 255) + 1;
      var fpBump = function(data) {
        try {
          for (var i = 0; i < data.length; i += 4) {
            var n = ((i * 7 + fpSeed) % 3) - 1;
            data[i] = Math.max(0, Math.min(255, data[i] + n));
          }
        } catch (e) {}
        return data;
      };
      var fpOrigGet = CanvasRenderingContext2D.prototype.getImageData;
      if (fpOrigGet) {
        CanvasRenderingContext2D.prototype.getImageData = function() {
          var out = fpOrigGet.apply(this, arguments);
          try { fpBump(out.data); } catch (e) {}
          return out;
        };
      }
      var fpOrigTo = HTMLCanvasElement.prototype.toDataURL;
      if (fpOrigTo) {
        HTMLCanvasElement.prototype.toDataURL = function() {
          try {
            var w = this.width, h = this.height;
            if (w > 0 && h > 0 && w * h <= 2000000 && this.getContext) {
              var c = document.createElement('canvas');
              c.width = w; c.height = h;
              var cx = c.getContext('2d');
              if (cx) {
                cx.drawImage(this, 0, 0);
                var d = cx.getImageData(0, 0, Math.min(w, 64), Math.min(h, 64));
                fpBump(d.data);
                cx.putImageData(d, 0, 0);
                var args = Array.prototype.slice.call(arguments);
                if (!args[0]) args[0] = 'image/png';
                return fpOrigTo.apply(c, args);
              }
            }
          } catch (e) {}
          return fpOrigTo.apply(this, arguments);
        };
      }
      var patchGl = function(proto) {
        if (!proto) return;
        try {
          var origParam = proto.getParameter;
          if (origParam) {
            proto.getParameter = function(p) {
              try {
                if (p === 37445) return 'Suhub';
                if (p === 37446) return 'Suhub WebGL';
              } catch (e) {}
              return origParam.apply(this, arguments);
            };
          }
          var origRead = proto.readPixels;
          if (origRead) {
            proto.readPixels = function(x, y, w, h, format, type, pixels) {
              var r = origRead.apply(this, arguments);
              try { if (pixels && pixels.length) fpBump(pixels); } catch (e) {}
              return r;
            };
          }
        } catch (e) {}
      };
      patchGl(window.WebGLRenderingContext && WebGLRenderingContext.prototype);
      patchGl(window.WebGL2RenderingContext && WebGL2RenderingContext.prototype);
    }
  } catch (e) {}
"""

    private const val GUARD_HOOK = """
  var __suhubGestureAt = 0;
  var __suhubLastTap = '';
  var __suhubLastTapAt = 0;
  var __suhubLastPopup = '';
  var __suhubLastPopupAt = 0;
  function __suhubReportTap(h) {
    try {
      var now = Date.now();
      var s = String(h || '');
      if (!s) return;
      if (s === __suhubLastTap && now - __suhubLastTapAt < 400) return;
      __suhubLastTap = s;
      __suhubLastTapAt = now;
      SuhubBridge.tap(s);
    } catch (e) {}
  }
  function __suhubReportPopup(u, gesture) {
    try {
      var now = Date.now();
      var target = String(u || '');
      if (!target || target.length > 2048) return;
      if (target === __suhubLastPopup && now - __suhubLastPopupAt < 1200) return;
      __suhubLastPopup = target;
      __suhubLastPopupAt = now;
      SuhubBridge.popup(target, gesture ? '1' : '0');
    } catch (e) {}
  }
  function __suhubGesture(e) {
    try { if (e && e.isTrusted === false) return; __suhubGestureAt = Date.now(); } catch (e0) {}
  }
  function __suhubClick(e) {
    try {
      if (!e || e.isTrusted === false) return;
      __suhubGestureAt = Date.now();
      var t = e && e.target;
      var a = t && t.closest ? t.closest('a') : null;
      if (!a) return;
      var h = a.href || a.getAttribute('href') || '';
      if (!h) return;
      __suhubReportTap(String(h));
      var tg = (a.getAttribute('target') || '').toLowerCase();
      if (tg === '_blank' && /^https?:/i.test(String(h))) {
        __suhubReportPopup(String(h), true);
        if (e.preventDefault) e.preventDefault();
        if (e.stopPropagation) e.stopPropagation();
      }
    } catch (e3) {}
  }
  try {
    document.addEventListener('touchstart', __suhubGesture, true);
    document.addEventListener('pointerdown', __suhubGesture, true);
    document.addEventListener('click', __suhubClick, true);
  } catch (e) {}
  try {
    window.open = function(u) {
      try {
        var target = '';
        if (typeof u === 'string') target = u;
        else if (u && u.href) target = u.href;
        if (target) target = new URL(target, location.href).href;
        if (target && /^https?:/i.test(target)) {
          __suhubReportPopup(target, (Date.now() - __suhubGestureAt) < 1200);
        }
      } catch (e) {}
      return null;
    };
  } catch (e) {}
  try {
    var guardMode = __GUARD_MODE__;
    if (guardMode !== 'ALLOW') {
      var __suhubMetaTimer = 0;
      var killMeta = function() {
        try {
          var metas = document.querySelectorAll('meta[http-equiv]');
          for (var i = 0; i < metas.length; i++) {
            var m = metas[i];
            var eq = (m.getAttribute('http-equiv') || '').toLowerCase();
            if (eq !== 'refresh') continue;
            var content = m.getAttribute('content') || '';
            var idx = content.toLowerCase().indexOf('url=');
            if (idx < 0) continue;
            var raw = content.substring(idx + 4).replace(/^['"]|['"]${'$'}/g, '').trim();
            var target = '';
            try { target = new URL(raw, location.href).href; } catch (e) { continue; }
            if (!target || !/^https?:/i.test(target)) continue;
            try { SuhubBridge.metaRefresh(target); } catch (e) {}
            if (m.parentNode) m.parentNode.removeChild(m);
          }
        } catch (e) {}
      };
      var scheduleMeta = function() {
        try {
          if (__suhubMetaTimer) return;
          __suhubMetaTimer = setTimeout(function() { __suhubMetaTimer = 0; killMeta(); }, 250);
        } catch (e) {}
      };
      killMeta();
      try { setTimeout(killMeta, 1200); } catch (e) {}
      try {
        var guardObs = new MutationObserver(function(mutations) {
          try {
            for (var i = 0; i < mutations.length; i++) {
              var mu = mutations[i];
              if (mu.type === 'childList' && mu.addedNodes && mu.addedNodes.length) {
                for (var j = 0; j < mu.addedNodes.length; j++) {
                  var n = mu.addedNodes[j];
                  if (n && n.nodeType === 1 && (n.tagName === 'META' || (n.querySelector && n.querySelector('meta[http-equiv]')))) {
                    scheduleMeta();
                    return;
                  }
                }
              } else if (mu.type === 'attributes' && mu.target && mu.target.tagName === 'META') {
                scheduleMeta();
                return;
              }
            }
          } catch (e) {}
        });
        guardObs.observe(document.documentElement || document, {
          childList: true,
          subtree: true,
          attributes: true,
          attributeFilter: ['http-equiv', 'content']
        });
      } catch (e) {}
    }
  } catch (e) {}
"""

    private const val SCRIPTLETS = """function(list) {
    try {
      if (!list || !list.length) return;
      var valOf = function(v) {
        var s = String(v == null ? '' : v).trim();
        var low = s.toLowerCase();
        if (low === 'true') return true;
        if (low === 'false') return false;
        if (low === 'null') return null;
        if (low === 'undefined') return undefined;
        if (low === 'noopfunc') return function() {};
        if (low === 'noopasync') return function() { return Promise.resolve(); };
        if (low === 'emptystr') return '';
        if (low === 'emptyarr') return [];
        if (low === 'emptyobj') return {};
        if (s !== '' && s.indexOf(' ') < 0 && isFinite(Number(s))) return Number(s);
        return s;
      };
      var chainOf = function(path) {
        var keys = String(path || '').replace(/^window\./, '').split('.').filter(function(k) { return k.length > 0; });
        if (!keys.length) return null;
        var owner = window;
        for (var i = 0; i < keys.length - 1; i++) {
          var k = keys[i];
          if (owner[k] == null || (typeof owner[k] !== 'object' && typeof owner[k] !== 'function')) {
            try { owner[k] = {}; } catch (e) { return null; }
          }
          owner = owner[k];
        }
        return { owner: owner, prop: keys[keys.length - 1] };
      };
      var run = function(call) {
        try {
          var name = String(call[0] || '').toLowerCase();
          var a = [];
          for (var i = 1; i < call.length; i++) a.push(String(call[i]));
          if (name === 'set-constant' || name === 'set') {
            var c = chainOf(a[0]);
            if (!c) return;
            var v = valOf(a[1]);
            try {
              Object.defineProperty(c.owner, c.prop, {
                configurable: false,
                enumerable: true,
                get: function() { return v; },
                set: function() {}
              });
            } catch (e) {}
          } else if (name === 'abort-on-property-read' || name === 'aopr') {
            var r = chainOf(a[0]);
            if (!r) return;
            try {
              Object.defineProperty(r.owner, r.prop, {
                configurable: false,
                get: function() { throw new Error('aborted'); },
                set: function() {}
              });
            } catch (e) {}
          } else if (name === 'abort-on-property-write' || name === 'aopw') {
            var w = chainOf(a[0]);
            if (!w) return;
            try {
              Object.defineProperty(w.owner, w.prop, {
                configurable: false,
                get: function() { return undefined; },
                set: function() { throw new Error('aborted'); }
              });
            } catch (e) {}
          } else if (name === 'prevent-settimeout' || name === 'prevent-setinterval') {
            var key = name === 'prevent-settimeout' ? 'setTimeout' : 'setInterval';
            var orig = window[key];
            if (typeof orig !== 'function') return;
            var needle = a[0] || '';
            var minDelay = a.length > 1 ? Number(a[1]) : 0;
            if (!isFinite(minDelay)) minDelay = 0;
            window[key] = function(fn, delay) {
              try {
                var text = typeof fn === 'function' ? String(fn) : String(fn || '');
                var d = Number(delay) || 0;
                var match = !needle || text.indexOf(needle) >= 0;
                if (match && d >= minDelay) return 0;
              } catch (e) {}
              return orig.apply(window, arguments);
            };
          } else if (name === 'noeval') {
            try {
              window.eval = function() { throw new Error('eval blocked'); };
            } catch (e) {}
            try {
              if (window.Function) {
                window.Function = function() { throw new Error('Function blocked'); };
              }
            } catch (e) {}
          } else if (name === 'prevent-fetch') {
            if (typeof window.fetch !== 'function') return;
            var origFetch = window.fetch;
            var pat = a[0] || '';
            window.fetch = function(input) {
              try {
                var u = typeof input === 'string' ? input : (input && input.url ? input.url : '');
                if (!pat || String(u).indexOf(pat) >= 0) {
                  if (typeof Response === 'function') {
                    return Promise.resolve(new Response('', { status: 200, headers: { 'content-type': 'text/plain' } }));
                  }
                  return Promise.resolve({ ok: true, status: 200, text: function() { return Promise.resolve(''); }, json: function() { return Promise.resolve(null); } });
                }
              } catch (e) {}
              return origFetch.apply(window, arguments);
            };
          } else if (name === 'json-prune') {
            var remove = String(a[0] || '').split(/\s+/).filter(function(x) { return x.length > 0; });
            var keep = a.length > 1 ? String(a[1] || '').split(/\s+/).filter(function(x) { return x.length > 0; }) : [];
            var walk = function(cur, prefix, depth) {
              if (!cur || typeof cur !== 'object' || depth > 5) return;
              for (var k in cur) {
                if (!Object.prototype.hasOwnProperty.call(cur, k)) continue;
                var path = prefix ? prefix + '.' + k : k;
                var drop = false;
                if (remove.indexOf(k) >= 0 || remove.indexOf(path) >= 0) drop = true;
                if (keep.length && (keep.indexOf(k) >= 0 || keep.indexOf(path) >= 0)) drop = false;
                if (drop) {
                  try { delete cur[k]; } catch (e) {}
                } else {
                  walk(cur[k], path, depth + 1);
                }
              }
            };
            var origParse = JSON.parse;
            JSON.parse = function() {
              var out = origParse.apply(JSON, arguments);
              try { walk(out, '', 0); } catch (e) {}
              return out;
            };
          } else if (name === 'remove-attr') {
            var attrs = String(a[0] || '').split(/\s+/).filter(function(x) { return x.length > 0; });
            var sel = a.length > 1 ? a[1] : '';
            if (!attrs.length) return;
            var strip = function() {
              try {
                var nodes = sel ? document.querySelectorAll(sel) : document.querySelectorAll('[alt],[title],[aria-label]');
                var limit = Math.min(nodes.length, 400);
                for (var i = 0; i < limit; i++) {
                  for (var j = 0; j < attrs.length; j++) {
                    try { nodes[i].removeAttribute(attrs[j]); } catch (e) {}
                  }
                }
              } catch (e) {}
            };
            strip();
            try { setTimeout(strip, 400); } catch (e) {}
            try { setTimeout(strip, 1500); } catch (e) {}
          } else if (name === 'remove-class') {
            var classes = String(a[0] || '').split(/\s+/).filter(function(x) { return x.length > 0; });
            var rsel = a.length > 1 ? a[1] : '';
            if (!classes.length) return;
            var unclass = function() {
              try {
                var nodes = rsel ? document.querySelectorAll(rsel) : document.querySelectorAll('[class]');
                var limit = Math.min(nodes.length, 400);
                for (var i = 0; i < limit; i++) {
                  if (!nodes[i].classList) continue;
                  for (var j = 0; j < classes.length; j++) {
                    try { nodes[i].classList.remove(classes[j]); } catch (e) {}
                  }
                }
              } catch (e) {}
            };
            unclass();
            try { setTimeout(unclass, 400); } catch (e) {}
            try { setTimeout(unclass, 1500); } catch (e) {}
          } else if (name === 'hide-if-contains') {
            var needleText = a[0] || '';
            var containerSel = a.length > 1 && a[1] ? a[1] : '*';
            if (!needleText) return;
            var scanHits = function() {
              try {
                var nodes = document.querySelectorAll(containerSel);
                var limit = Math.min(nodes.length, 600);
                for (var i = 0; i < limit; i++) {
                  var el = nodes[i];
                  if (!el || el === document.body || el === document.documentElement) continue;
                  var text = el.textContent || '';
                  if (text.length > 2000) continue;
                  if (text.indexOf(needleText) >= 0) {
                    try { el.style.setProperty('display', 'none', 'important'); } catch (e) {}
                  }
                }
              } catch (e) {}
            };
            try { setTimeout(scanHits, 300); } catch (e) {}
            try { setTimeout(scanHits, 1500); } catch (e) {}
          }
        } catch (e) {}
      };
      for (var i = 0; i < list.length && i < 80; i++) run(list[i]);
    } catch (e) {}
  }"""

    fun pageScript(
        shieldOn: Boolean,
        fingerprintNoise: Boolean = false,
        guardMode: String = "ASK",
        filterCss: String = "",
        scriptletsJson: String = "[]"
    ): String {
        val shield = if (shieldOn) "true" else "false"
        val fp = if (fingerprintNoise) FINGERPRINT_NOISE else ""
        val mode = if (guardMode == "STRICT" || guardMode == "ALLOW" || guardMode == "ASK") guardMode else "ASK"
        val cssBlock = if (filterCss.isNotEmpty()) {
            "    try {\n" +
                "      if (!document.getElementById('suhub-filter-cosmetic')) {\n" +
                "        var fs = document.createElement('style');\n" +
                "        fs.id = 'suhub-filter-cosmetic';\n" +
                "        fs.textContent = " + JSONObject.quote(filterCss) + ";\n" +
                "        (document.head || document.documentElement).appendChild(fs);\n" +
                "      }\n" +
                "    } catch (e) {}\n"
        } else ""
        val scriptletBlock = "    try {\n" +
            "      var __suhubCalls = JSON.parse(" + JSONObject.quote(scriptletsJson) + ");\n" +
            "      __suhubScriptlets(__suhubCalls);\n" +
            "    } catch (e) {}\n"
        return "(function(){\n  var shield = " + shield + ";\n" +
            MEDIA_HOOK +
            "  if (shield) {\n" +
            "    var __suhubScriptlets = " + SCRIPTLETS + ";\n" +
            cssBlock +
            scriptletBlock +
            SHIELD_EXTRA +
            "  }\n" +
            GUARD_HOOK.replace("__GUARD_MODE__", "'" + mode + "'") +
            fp +
            "})();"
    }

    fun pickerScript(): String = """
(function(){
  try {
    if (window.__suhubPicker && window.__suhubPicker.stop) { try { window.__suhubPicker.stop(); } catch (e0) {} }
    var last = null;
    var oldOutline = '';
    var oldOffset = '';
    function restore() {
      if (last) {
        try {
          last.style.outline = oldOutline;
          last.style.outlineOffset = oldOffset;
        } catch (e) {}
        last = null;
      }
    }
    function highlight(el) {
      if (!el || el === document.documentElement || el === document.body) return;
      if (el === last) return;
      restore();
      last = el;
      try {
        oldOutline = el.style.outline || '';
        oldOffset = el.style.outlineOffset || '';
        el.style.outline = '2px solid #B69CFF';
        el.style.outlineOffset = '-2px';
      } catch (e) {}
    }
    function pathFor(el) {
      if (!el || el.nodeType !== 1) return '';
      var tag = el.tagName ? el.tagName.toLowerCase() : '';
      if (!tag) return '';
      if (el.id && /^[A-Za-z][A-Za-z0-9_-]*$/.test(el.id)) {
        try {
          if (document.querySelectorAll('#' + el.id).length === 1) return '#' + el.id;
        } catch (e) {}
      }
      var cls = [];
      try {
        if (el.className && typeof el.className === 'string') {
          var parts = el.className.trim().split(/\s+/);
          for (var i = 0; i < parts.length && cls.length < 2; i++) {
            if (/^[A-Za-z_-][A-Za-z0-9_-]*$/.test(parts[i])) cls.push(parts[i]);
          }
        }
      } catch (e) {}
      if (cls.length > 0) return tag + '.' + cls.join('.');
      var segs = [];
      var cur = el;
      for (var d = 0; d < 3 && cur && cur.nodeType === 1 && cur !== document.body; d++) {
        var index = 1;
        var sib = cur;
        while (sib && (sib = sib.previousElementSibling)) {
          if (sib.tagName === cur.tagName) index++;
        }
        segs.unshift(cur.tagName.toLowerCase() + ':nth-of-type(' + index + ')');
        cur = cur.parentElement;
      }
      return segs.length > 0 ? segs.join(' > ') : tag;
    }
    function onClick(e) {
      try {
        e.preventDefault();
        e.stopPropagation();
      } catch (e0) {}
      var t = e.target;
      if (t && t.nodeType !== 1) t = t.parentElement;
      var sel = pathFor(t);
      stop();
      try { SuhubBridge.picked(JSON.stringify({ selector: sel })); } catch (e1) {}
      return false;
    }
    function onMove(e) {
      var t = e.target;
      if (t && t.nodeType !== 1) t = t.parentElement;
      highlight(t);
    }
    function onTouch(e) {
      try {
        if (!e.touches || e.touches.length === 0) return;
        var t = document.elementFromPoint(e.touches[0].clientX, e.touches[0].clientY);
        highlight(t);
      } catch (e0) {}
    }
    function stop() {
      try { document.removeEventListener('mouseover', onMove, true); } catch (e) {}
      try { document.removeEventListener('click', onClick, true); } catch (e) {}
      try { document.removeEventListener('touchstart', onTouch, true); } catch (e) {}
      restore();
      try { window.__suhubPicker = null; } catch (e) {}
    }
    document.addEventListener('mouseover', onMove, true);
    document.addEventListener('click', onClick, true);
    document.addEventListener('touchstart', onTouch, true);
    window.__suhubPicker = { stop: stop };
  } catch (e) {}
})();
"""

    fun stopPickerScript(): String =
        "(function(){try{if(window.__suhubPicker&&window.__suhubPicker.stop)window.__suhubPicker.stop();}catch(e){}})();"

    fun hideSelectorScript(selector: String): String {
        val css = selector + "{display:none!important;}"
        return "(function(){try{var s=document.createElement('style');s.textContent=" +
            JSONObject.quote(css) +
            ";(document.head||document.documentElement).appendChild(s);}catch(e){}})();"
    }

    fun readerScript(): String = """
(function(){
  try {
    var root = document.querySelector('article') || document.querySelector('main') || document.body;
    var html = root ? root.innerHTML : '';
    SuhubBridge.reader(JSON.stringify({ title: document.title || '', html: html, base: location.href }));
  } catch (e) {
    try {
      SuhubBridge.reader(JSON.stringify({ title: document.title || '', html: document.body ? document.body.innerHTML : '', base: location.href }));
    } catch (e2) {}
  }
})();
"""

    fun snapshotScript(): String = """
(function(){
  try {
    var clone = document.documentElement.cloneNode(true);
    try {
      var scripts = clone.querySelectorAll('script');
      for (var s = scripts.length - 1; s >= 0; s--) {
        if (scripts[s].parentNode) scripts[s].parentNode.removeChild(scripts[s]);
      }
    } catch (e) {}
    var images = [];
    try {
      var imgs = clone.querySelectorAll('img');
      for (var i = 0; i < imgs.length; i++) {
        var img = imgs[i];
        var src = img.getAttribute('src') || '';
        var abs = '';
        try {
          if (img.src) abs = img.src;
          if (!abs && src) abs = new URL(src, location.href).href;
        } catch (e) {}
        img.removeAttribute('srcset');
        if (abs && (abs.indexOf('http://') === 0 || abs.indexOf('https://') === 0)) {
          var token = 'suhub-img-' + images.length;
          images.push(abs);
          img.setAttribute('src', token);
        } else {
          img.setAttribute('src', src);
        }
      }
    } catch (e) {}
    var html = '<!DOCTYPE html>\n' + clone.outerHTML;
    SuhubBridge.snapshot(JSON.stringify({ title: document.title || '', html: html, base: location.href, images: images }));
  } catch (e) {
    try {
      SuhubBridge.snapshot(JSON.stringify({ title: document.title || '', html: document.documentElement.outerHTML, base: location.href, images: [] }));
    } catch (e2) {}
  }
})();
"""

    fun imagesScript(): String = """
(function(){
  try {
    var out = [];
    var seen = {};
    var imgs = document.querySelectorAll('img, picture source');
    for (var i = 0; i < imgs.length && out.length < 300; i++) {
      var el = imgs[i];
      var src = '';
      try {
        src = el.currentSrc || el.src || el.getAttribute('src') || '';
        if (!src && el.getAttribute && el.getAttribute('srcset')) {
          src = el.getAttribute('srcset').split(',')[0].trim().split(' ')[0] || '';
        }
        if (src) src = new URL(src, location.href).href;
      } catch (e) { src = ''; }
      if (!src || (src.indexOf('http://') !== 0 && src.indexOf('https://') !== 0)) continue;
      if (seen[src]) continue;
      seen[src] = 1;
      out.push(src);
    }
    SuhubBridge.images(JSON.stringify(out));
  } catch (e) {
    try { SuhubBridge.images('[]'); } catch (e2) {}
  }
})();
"""

    fun scrollToScript(y: Int) = "(function(){try{window.scrollTo(0," + y.toString() + ");}catch(e){}})();"

    fun docHeightScript(): String = "(function(){try{return Math.max(document.documentElement.scrollHeight||0, document.body?document.body.scrollHeight:0);}catch(e){return 0;}})();"
}
