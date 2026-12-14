/* AutoSpace Probe — Phase 2 content script, extended in Phase 3.
 *
 * Runs on every page (document_idle, plus re-scans at +2s and +6s for
 * lazy-loaded players). Reports media element / resource URLs and, on
 * DRM-ish pages only, Widevine EME availability to the app via native
 * messaging. It also applies per-site text zoom on the app's native
 * messages (see the zoom block below), reduced motion and
 * autoplay mute on the app's native messages (Batch 4,
 * below) — those are its only page changes besides the
 * video pop-up button (Phase 3, below).
 *
 * Media scan (Mariner MediaDetect.JS, carried over): video/audio
 * currentSrc/src + <source>, a[href] media links (label = link text
 * <= 80 chars), same-origin iframe recursion, cross-origin player
 * iframes (> 200px wide, src matching player|video|embed|stream|
 * watch) as kind "page", og:video / twitter:player:stream meta.
 * Embed-page URLs are reclassified to kind "page" by the app
 * (MediaLog) and are never offered to the player. Performance
 * resource entries are also reported (direct media the DOM
 * scan cannot see).
 *
 * Video pop-up watcher (Mariner VideoPopup.WATCHER_JS, adapted):
 * top frame only, largest playing <video>, one 40px button at its
 * top-right corner. Tap / long-press report as native messages
 * (video-popup-tap / video-popup-longpress, design §7) instead of
 * Mariner's notscapeVideoPopup JS bridge, which GeckoView has no
 * equivalent for. The per-site opt-out (videoPopupOff:$host) is
 * asked of the app once per page load (video-popup-query); the
 * watcher hides while the video is fullscreen, paused, or out of
 * the viewport, and never pauses / mutes / seeks the page video.
 * The 1 s position poller (alpha.42, audit E-A4) only runs while
 * a video is placed: place() starts it when it shows the button
 * and stops it when it hides it, so a page with no playing video
 * costs zero timer wakeups. The play / pause / scroll / resize /
 * fullscreen / visibility listeners re-arm it through place().
 */
(function () {
  "use strict";

  var IS_TOP_FRAME = true;
  try { IS_TOP_FRAME = window.top === window; } catch (e) { IS_TOP_FRAME = true; }
  // r231: every frame runs the probe (all_frames), so each frame
  // instance names itself; field tokens carry this id and the app
  // broadcasts port messages to every frame of a tab, with each
  // frame acting only on its own token.
  var FRAME_ID = "f" + Math.random().toString(36).slice(2, 10);

  /* r231 pure helpers, extractable for the node harness. */
  // __PURE_BEGIN__
  var TEXT_INPUT_TYPES = ["text", "search", "url", "email", "tel", "number", ""];
  var DATE_INPUT_TYPES = ["date", "time", "month", "week", "datetime-local"];
  function classifyField(tagName, type, role, contentEditable, disabled, readOnly) {
    if (disabled || readOnly) return null;
    var tag = String(tagName || "").toUpperCase();
    var t = String(type || "").toLowerCase();
    var r = String(role || "").toLowerCase();
    if (tag === "TEXTAREA") return "text";
    if (contentEditable) return "text";
    if (tag === "INPUT") {
      if (t === "password") return "password";
      if (DATE_INPUT_TYPES.indexOf(t) >= 0) return t;
      if (TEXT_INPUT_TYPES.indexOf(t) >= 0) return "text";
      return null;
    }
    if (r === "textbox" || r === "searchbox") return "text";
    return null;
  }
  function pictureFitRect(boxW, boxH, videoW, videoH) {
    if (!(boxW > 0) || !(boxH > 0) || !(videoW > 0) || !(videoH > 0)) return null;
    var scale = Math.min(boxW / videoW, boxH / videoH);
    var w = Math.round(videoW * scale);
    var h = Math.round(videoH * scale);
    return { width: w, height: h, left: Math.round((boxW - w) / 2), top: Math.round((boxH - h) / 2) };
  }
  function takeoverSrcKind(src, hasMediaKeys) {
    var s = String(src || "");
    if (!s || s.indexOf("blob:") === 0 || s.indexOf("data:") === 0) return "in-page";
    if (hasMediaKeys) return "in-page";
    return "direct";
  }
  // __PURE_END__

  var MEDIA_RE = /\.(m3u8|mpd|mp4|webm|m4s|mp3|aac|ogg|oga|wav|ts)(\?|#|$)/i;
  var DRM_RE = /drm|shaka|bitmovin|castlabs|widevine|eme/i;

  /* Segment noise (alpha.50, alpha.57): the DOM scan's
   * resource-entries loop reports every fetched segment,
   * and each one became a media-sheet row of its own.
   * Token-for-token the same set as background.js
   * isSegmentNoise and the Kotlin copies in MediaLog and
   * BlockingObserver: .m4s segments, segment- / fragment /
   * bytes= URLs, and HLS / DASH init segments
   * (_init. / -init. followed by mp4 or m4s, plus a bare
   * init.mp4 / init.m4s path segment — v3 audit rec 2).
   * A manifest (.m3u8 / .mpd) is never noise. */
  var MANIFEST_URL_RE = /\.(m3u8|mpd)(\?|#|$)/i;
  var SEGMENT_NOISE_RE = /\.m4s(\?|#|$)|segment-|fragment|bytes=|[_-]init\.(mp4|m4s)(\?|#|$)|\/init\.(mp4|m4s)(\?|#|$)/i;
  function isSegmentNoise(url) {
    if (!url) return false;
    var lower = String(url).toLowerCase();
    if (MANIFEST_URL_RE.test(lower)) return false;
    return SEGMENT_NOISE_RE.test(lower);
  }

  /* Alpha.65 DOM fallback — the YouTube helpers.
   * The page's own ytInitialPlayerResponse may carry
   * an HLS / DASH manifest (the WEB client usually
   * does not — SABR-only — so this is a supplementary
   * source; the InnerTube ladder is the real route).
   * YouTube hosts only, and only when the response is
   * for this page's video: videoDetails.videoId must
   * match the id in the page URL, or a stale script
   * tag (YouTube SPA navigations do not re-emit it)
   * would report the previous video's manifest. */
  function isYouTubeHost(host) {
    var h = String(host || "").toLowerCase().replace(/\.$/, "");
    return h === "youtube.com" || h.endsWith(".youtube.com") ||
      h === "youtu.be" ||
      h === "youtube-nocookie.com" || h.endsWith(".youtube-nocookie.com");
  }

  var YT_VIDEO_ID_RE = /^[0-9A-Za-z_-]{11}$/;
  function videoIdFromUrl(url) {
    var u = String(url || "");
    var host = "";
    try { host = new URL(u).hostname.toLowerCase(); } catch (e) { return null; }
    if (!isYouTubeHost(host)) return null;
    if (host === "youtu.be") {
      var seg = "";
      try { seg = new URL(u).pathname.replace(/^\/+/, "").split("/")[0]; } catch (e) { return null; }
      return YT_VIDEO_ID_RE.test(seg) ? seg : null;
    }
    var m = u.match(/[?&#]v=([0-9A-Za-z_-]{11})(?:[&#]|$)/);
    if (m) return m[1];
    m = u.match(/\/(?:embed|v|e|shorts|live)\/([0-9A-Za-z_-]{11})(?:[\/?#]|$)/);
    return m ? m[1] : null;
  }

  /* The ytInitialPlayerResponse object from one
   * <script> text: the object literal after the
   * marker, taken with a balanced-brace scan that is
   * string-aware (a brace inside a string cannot
   * close the object early). Returns the parsed
   * object or null. */
  function extractYtInitialPlayerResponse(scriptText) {
    var text = String(scriptText || "");
    var marker = text.indexOf("ytInitialPlayerResponse");
    if (marker < 0) return null;
    var start = text.indexOf("{", marker);
    if (start < 0) return null;
    var depth = 0, inStr = null, esc = false;
    for (var i = start; i < text.length; i++) {
      var ch = text[i];
      if (esc) { esc = false; continue; }
      if (ch === "\\" && inStr) { esc = true; continue; }
      if (inStr) { if (ch === inStr) inStr = null; continue; }
      if (ch === '"' || ch === "'") { inStr = ch; continue; }
      if (ch === "{") depth++;
      else if (ch === "}") {
        depth--;
        if (depth === 0) {
          try { return JSON.parse(text.slice(start, i + 1)); } catch (e) { return null; }
        }
      }
    }
    return null;
  }

  /* (hls, dash) manifest URLs from a parsed player
   * response, each null when absent — and both null
   * when the response is not for this page's video. */
  function ytInitialManifests(playerResponse, pageVideoId) {
    var pr = playerResponse || {};
    var videoId = "";
    try { videoId = String((pr.videoDetails || {}).videoId || ""); } catch (e) { videoId = ""; }
    if (!videoId || videoId !== String(pageVideoId || "")) return { hls: null, dash: null };
    var sd = pr.streamingData || {};
    var hls = (typeof sd.hlsManifestUrl === "string" && sd.hlsManifestUrl) ? sd.hlsManifestUrl : null;
    var dash = (typeof sd.dashManifestUrl === "string" && sd.dashManifestUrl) ? sd.dashManifestUrl : null;
    return { hls: hls, dash: dash };
  }

  /* Text zoom (Phase 2): per-site, via the app. There is no
   * per-session text-zoom API in GeckoView and no JS-eval API, so
   * the app pushes the factor over a native port and the script
   * applies documentElement font-size scaling. A port only exists
   * while this page is loaded, so the script also asks the app for
   * its tab's stored factor after every (re)load ("zoom-query") —
   * the app's reply resolves that sendNativeMessage promise.
   * Everything here is guarded: if the port or the query fails,
   * the media probe below still runs.
   */
  var currentZoom = 1.0;

  function applyZoom(factor) {
    var f = Number(factor);
    if (!isFinite(f) || f <= 0) return;
    currentZoom = f;
    try {
      document.documentElement.style.fontSize = (f * 100) + "%";
    } catch (e) { /* page not ready */ }
  }

  function queryZoom() {
    try {
      browser.runtime.sendNativeMessage("autospace", { type: "zoom-query" })
        .then(function (reply) {
          if (reply && reply.factor) applyZoom(reply.factor);
        })
        .catch(function () { /* no stored factor — stay at 100% */ });
    } catch (e) { /* native bridge not ready */ }
  }

  try {
    if (browser.runtime && browser.runtime.connectNative) {
      var zoomPort = browser.runtime.connectNative("autospace");
      zoomPort.onMessage.addListener(function (msg) {
        if (msg && msg.type === "zoom") applyZoom(msg.factor);
        // Integration (Phase 3): runMediaScan() posts
        // {"type":"media-scan"} — re-run the DOM scan now and
        // re-report via media-probe.
        if (msg && msg.type === "media-scan" && IS_TOP_FRAME) report("scan");
        // Batch 2: scroll restore for a URL-only relaunch
        // restore (pre-alpha.6 saves). The port connects after
        // load, so one scroll lands; the delayed retry covers
        // a page whose layout is still settling.
        if (msg && msg.type === "scroll" && typeof msg.y === "number") {
          window.scrollTo(0, msg.y);
          setTimeout(function () { window.scrollTo(0, msg.y); }, 500);
        }
        // Batch 4: reduced motion + autoplay mute, pushed
        // live by the app (the script also asks for both on
        // load, below).
        if (msg && msg.type === "reduced-motion") applyReducedMotion(!!msg.on);
        if (msg && msg.type === "force-zoom") applyForceZoom(!!msg.on);
        if (msg && msg.type === "video-popup-refresh") queryVideoPopup();
        if (msg && msg.type === "background-playback") applyBackgroundPlayback(!!msg.on);
        if (msg && msg.type === "autoplay-muted") applyAutoplayMuted(!!msg.muted);
        // alpha.10: Save offline — the app asks for this
        // page's HTML over the port; the script answers with
        // a native message (outerHTML, capped at 2 MB — a
        // larger page saves truncated, with a marker).
        if (msg && msg.type === "set-field") setFieldValue(String(msg.value || ""), msg.token);
        if (msg && msg.type === "submit-field") submitField(msg.token);
        if (msg && msg.type === "blur-field") blurField(msg.token);
        if (msg && msg.type === "pause-video") pausePageVideo(String(msg.url || ""));
        if (msg && msg.type === "takeover-start") takeoverStart(msg.token);
        if (msg && msg.type === "takeover-restore") takeoverRestore(msg);
        if (msg && msg.type === "reader-request" && IS_TOP_FRAME) sendReader();
        if (msg && msg.type === "page-html-request" && IS_TOP_FRAME) {
          try {
            var html = document.documentElement.outerHTML || "";
            var truncated = false;
            if (html.length > 2000000) {
              html = html.slice(0, 2000000);
              truncated = true;
            }
            if (truncated) html += "\n<!-- notscape: truncated at 2 MB -->";
            browser.runtime.sendNativeMessage("autospace", {
              type: "page-html", html: html
            }).catch(function () { /* shell not listening */ });
          } catch (e) { /* page not readable */ }
        }
      });
    }
  } catch (e) { /* live zoom push unavailable; zoom-query still applies */ }

  /* Reduced motion + autoplay mute (Batch 4): the app pushes
   * the current settings on the native port and the script
   * asks for them on load ("privacy-query" /
   * "autoplay-query") — the replies resolve the
   * sendNativeMessage promises, so a missed push is not
   * fatal. Reduced motion overrides matchMedia
   * prefers-reduced-motion and stills animations (Mariner's
   * DOCUMENT_START script, probe-shaped, document_idle —
   * an early animation may run once before it lands).
   * Autoplay mute mutes media until the first pointer or
   * key interaction, then stops re-muting for the page.
   */
  function applyReducedMotion(on) {
    try {
      if (on) {
        if (window.__nsReducedMotion) return;
        window.__nsReducedMotion = true;
        window.__nsOrigMatchMedia = window.matchMedia.bind(window);
        window.matchMedia = function (q) {
          var m = window.__nsOrigMatchMedia(q);
          if (typeof q === "string" &&
              q.indexOf("prefers-reduced-motion") >= 0) {
            return {
              matches: true, media: q, onchange: null,
              addListener: function () {},
              removeListener: function () {},
              addEventListener: function () {},
              removeEventListener: function () {},
              dispatchEvent: function () { return false; }
            };
          }
          return m;
        };
        var st = document.createElement("style");
        st.id = "notscape-reduced-motion";
        st.textContent = "*{animation-duration:0.01ms!important;" +
          "animation-iteration-count:1!important;" +
          "transition-duration:0.01ms!important;" +
          "scroll-behavior:auto!important}";
        (document.head || document.documentElement).appendChild(st);
      } else if (window.__nsReducedMotion) {
        window.__nsReducedMotion = false;
        if (window.__nsOrigMatchMedia) {
          window.matchMedia = window.__nsOrigMatchMedia;
        }
        var old = document.getElementById("notscape-reduced-motion");
        if (old) old.remove();
      }
    } catch (e) { /* best-effort */ }
  }

  var autoplayMuted = false;

  function applyAutoplayMuted(muted) {
    autoplayMuted = !!muted;
    try {
      document.querySelectorAll("video, audio").forEach(function (m) {
        if (autoplayMuted && !m.muted) {
          m.muted = true;
          m.__nsMutedByUs = true;
        }
      });
    } catch (e) { /* page not ready */ }
  }

  document.addEventListener("play", function (e) {
    if (autoplayMuted && e.target &&
        (e.target.tagName === "VIDEO" || e.target.tagName === "AUDIO")) {
      try {
        if (!e.target.muted) {
          e.target.muted = true;
          e.target.__nsMutedByUs = true;
        }
      } catch (err) { /* ignore */ }
    }
  }, true);

  ["pointerdown", "keydown"].forEach(function (ev) {
    document.addEventListener(ev, function () {
      if (!autoplayMuted) return;
      autoplayMuted = false;
      try {
        document.querySelectorAll("video, audio").forEach(function (m) {
          if (m.__nsMutedByUs) {
            m.muted = false;
            m.__nsMutedByUs = false;
          }
        });
      } catch (e) { /* ignore */ }
    }, true);
  });

  /* r232: force zoom. The app pref (forceUserScalableEnabled)
   * is the main lever; this rewrites the viewport meta the
   * same way the pure helper forceZoomViewportContent does —
   * drop maximum-scale / minimum-scale / user-scalable and
   * append user-scalable=yes — plus a touch-action rule so
   * pinch reaches the browser. A page that re-asserts its
   * viewport from script can re-lock until reload; the
   * runtime pref still applies. */
  var forceZoomOriginal = null;
  function applyForceZoom(on) {
    try {
      var meta = document.querySelector('meta[name="viewport"]');
      if (on) {
        if (meta && forceZoomOriginal === null) {
          forceZoomOriginal = meta.getAttribute("content") || "";
        }
        if (!meta) {
          meta = document.createElement("meta");
          meta.setAttribute("name", "viewport");
          (document.head || document.documentElement).appendChild(meta);
          forceZoomOriginal = "";
        }
        var parts = (meta.getAttribute("content") || "")
          .split(",").map(function (x) { return x.trim(); })
          .filter(function (x) {
            var key = x.split("=")[0].trim().toLowerCase();
            return x && key !== "maximum-scale" &&
              key !== "minimum-scale" && key !== "user-scalable";
          });
        parts.push("user-scalable=yes");
        meta.setAttribute("content", parts.join(", "));
        var st = document.getElementById("autospace-force-zoom");
        if (!st) {
          st = document.createElement("style");
          st.id = "autospace-force-zoom";
          st.textContent = "html{touch-action:pan-x pan-y pinch-zoom!important}";
          (document.head || document.documentElement).appendChild(st);
        }
      } else {
        if (meta && forceZoomOriginal !== null) {
          meta.setAttribute("content", forceZoomOriginal);
        }
        forceZoomOriginal = null;
        var old = document.getElementById("autospace-force-zoom");
        if (old) old.remove();
      }
    } catch (e) { /* best-effort */ }
  }

  /* r233: background media playback. For an allowlisted site
   * the page is told it is still visible — document.hidden
   * false, visibilityState "visible", hasFocus true, and
   * visibilitychange never reaches page listeners — so in-page
   * audio/video keeps playing when the browser is left or
   * another tab is shown (the Bare visibility-spoof shape).
   * The spoof must run in the page's own context: a content
   * script's expandos are invisible to page script, so a small
   * script is injected. A strict page CSP can block that
   * injection, and a site checking deeper (rAF cadence,
   * IntersectionObserver, media session) may still pause —
   * that ceiling is stated in settings, not faked around.
   * The app decides per host (background-playback-query, top
   * frame host) and pushes changes on the port. Private tabs
   * are answered off by the app, always. */
  var backgroundPlaybackOn = false;
  function applyBackgroundPlayback(on) {
    backgroundPlaybackOn = !!on;
    try {
      var code =
        "(function(){var w=window;" +
        "w.__autospaceBgPlay=" + (backgroundPlaybackOn ? "true" : "false") + ";" +
        "if(w.__autospaceBgInstalled)return;w.__autospaceBgInstalled=true;" +
        "var d=document;" +
        "var proto=Object.getPrototypeOf(d);" +
        "var hiddenDesc=Object.getOwnPropertyDescriptor(proto,'hidden');" +
        "var stateDesc=Object.getOwnPropertyDescriptor(proto,'visibilityState');" +
        "try{Object.defineProperty(d,'hidden',{configurable:true,get:function(){" +
        "return w.__autospaceBgPlay?false:(hiddenDesc&&hiddenDesc.get?hiddenDesc.get.call(d):false);}});}catch(e){}" +
        "try{Object.defineProperty(d,'visibilityState',{configurable:true,get:function(){" +
        "return w.__autospaceBgPlay?'visible':(stateDesc&&stateDesc.get?stateDesc.get.call(d):'visible');}});}catch(e){}" +
        "var origHasFocus=d.hasFocus?d.hasFocus.bind(d):null;" +
        "try{d.hasFocus=function(){return w.__autospaceBgPlay?true:(origHasFocus?origHasFocus():true);};}catch(e){}" +
        "var swallow=function(e){if(w.__autospaceBgPlay){" +
        "e.stopImmediatePropagation();e.stopPropagation();}};" +
        "w.addEventListener('visibilitychange',swallow,true);" +
        "d.addEventListener('visibilitychange',swallow,true);" +
        "})();";
      var script = document.createElement("script");
      script.textContent = code;
      (document.head || document.documentElement).appendChild(script);
      script.remove();
    } catch (e) { /* CSP or a locked-down page: no spoof */ }
  }
  function queryBackgroundPlayback() {
    try {
      var host = "";
      try {
        var top = window.location.ancestorOrigins &&
          window.location.ancestorOrigins[0];
        host = top ? new URL(top).hostname : (location.hostname || "");
      } catch (e) { host = location.hostname || ""; }
      browser.runtime.sendNativeMessage("autospace", {
        type: "background-playback-query", host: host
      }).then(function (reply) {
        if (reply && typeof reply.on === "boolean") {
          applyBackgroundPlayback(reply.on);
        }
      }).catch(function () { /* default: no background playback */ });
    } catch (e) { /* native bridge not ready */ }
  }

  /* r232: overlay-penetrating long-press media. On a
   * contextmenu (the long-press), hit-test the full stack
   * under the finger with elementsFromPoint and walk down
   * through transparent overlays — a click-catcher or
   * gradient over a player no longer hides the video.
   * The first video/audio with a real http(s) source is
   * reported only when everything above it is transparent
   * (no painted background, or fully faded); an opaque
   * card over the player correctly blocks the pick. The
   * event is never prevented: Gecko's own context menu
   * (link/image) still arrives, and the app merges both
   * into one sheet. Blob/MSE sources get no rows. */
  function stackEntryTransparent(el) {
    try {
      var cs = window.getComputedStyle(el);
      if (!cs) return true;
      if (parseFloat(cs.opacity || "1") === 0) return true;
      var bg = cs.backgroundColor || "";
      if (!bg || bg === "transparent") return true;
      var m = bg.match(/rgba?\(([^)]+)\)/);
      if (m) {
        var parts = m[1].split(",").map(function (x) {
          return parseFloat(x.trim());
        });
        if (parts.length >= 4 && parts[3] === 0) return true;
      }
      return false;
    } catch (e) { return true; }
  }
  function mediaSrcOf(el) {
    try {
      var src = el.currentSrc || el.src || "";
      if (!src) {
        var source = el.querySelector ? el.querySelector("source") : null;
        if (source) src = source.src || "";
      }
      if (!src) return null;
      src = new URL(src, document.baseURI).href;
      if (src.indexOf("http://") !== 0 && src.indexOf("https://") !== 0) {
        return null;
      }
      return src;
    } catch (e) { return null; }
  }
  document.addEventListener("contextmenu", function (e) {
    try {
      if (!IS_TOP_FRAME) return;
      var stack = document.elementsFromPoint(e.clientX, e.clientY) || [];
      for (var i = 0; i < stack.length; i++) {
        var el = stack[i];
        var tag = (el.tagName || "").toLowerCase();
        if (tag === "video" || tag === "audio") {
          var src = mediaSrcOf(el);
          if (!src) return;
          browser.runtime.sendNativeMessage("autospace", {
            type: "longpress-media", url: src, kind: tag
          }).catch(function () { /* shell not listening */ });
          return;
        }
        if (!stackEntryTransparent(el)) return;
      }
    } catch (err) { /* the page keeps its own menu */ }
  }, true);

  function queryVideoPopup() {
    try {
      if (window.__nsQueryVideoPopup) window.__nsQueryVideoPopup();
    } catch (e) { /* best-effort */ }
  }

  function queryPrivacy() {
    try {
      browser.runtime.sendNativeMessage("autospace", { type: "privacy-query" })
        .then(function (reply) {
          if (reply && typeof reply.reducedMotion === "boolean") {
            applyReducedMotion(reply.reducedMotion);
          }
          if (reply && typeof reply.forceZoom === "boolean") {
            applyForceZoom(reply.forceZoom);
          }
        })
        .catch(function () { /* default: motion on */ });
    } catch (e) { /* native bridge not ready */ }
  }

  function queryAutoplay() {
    try {
      browser.runtime.sendNativeMessage("autospace", {
        type: "autoplay-query",
        host: location.hostname || ""
      }).then(function (reply) {
        if (reply && typeof reply.muted === "boolean") {
          applyAutoplayMuted(reply.muted);
        }
      }).catch(function () { /* default: not muted */ });
    } catch (e) { /* native bridge not ready */ }
  }

  function collect() {
    var out = [];
    var seen = {};
    function add(u, kind, label) {
      if (!u) return;
      try { u = new URL(u, document.baseURI).href; } catch (e) { return; }
      if (u.indexOf("blob:") === 0) return;
      // alpha.57: segment / init noise never reaches the
      // media sheet — only downloadable items do.
      if (isSegmentNoise(u)) return;
      if (seen[u]) return;
      seen[u] = 1;
      out.push({ url: u, kind: kind, label: label || "" });
    }
    function scan(doc) {
      try {
        doc.querySelectorAll("video").forEach(function (v) {
          add(v.currentSrc || v.src, "video", "video on page");
          v.querySelectorAll("source").forEach(function (s) { add(s.src, "video", ""); });
        });
        doc.querySelectorAll("audio").forEach(function (a) {
          add(a.currentSrc || a.src, "audio", "audio on page");
          a.querySelectorAll("source").forEach(function (s) { add(s.src, "audio", ""); });
        });
        doc.querySelectorAll("a[href]").forEach(function (a) {
          var h = a.href || "";
          if (/\.(mp4|webm|mkv|mov|m3u8|mpd|mp3|m4a|ogg|opus|flac|wav)(\?|#|$)/i.test(h)) {
            add(h, /\.(mp3|m4a|ogg|opus|flac|wav)(\?|#|$)/i.test(h) ? "audio" : "video", (a.textContent || "").trim().slice(0, 80));
          }
        });
        doc.querySelectorAll("iframe").forEach(function (f) {
          var src = f.src || "";
          try {
            var inner = f.contentDocument;
            if (inner) { scan(inner); return; }
          } catch (e) { /* cross-origin: fall through to the player check */ }
          if (src && (f.offsetWidth || 0) > 200 && /player|video|embed|stream|watch/i.test(src)) {
            add(src, "page", "embedded player");
          }
        });
      } catch (e) { /* a locked-down subtree must not kill the scan */ }
    }
    scan(document);
    var og = document.querySelector('meta[property="og:video"], meta[property="og:video:url"], meta[name="twitter:player:stream"]');
    if (og) {
      var ogu = og.getAttribute("content") || "";
      if (/\.(mp4|webm|mkv|mov|m3u8|mpd|mp3|m4a)(\?|#|$)/i.test(ogu)) add(ogu, "video", "featured");
      else if (ogu) add(ogu, "page", "featured video");
    }
    try {
      var resources = performance.getEntriesByType("resource");
      for (var k = 0; k < resources.length; k++) {
        if (MEDIA_RE.test(resources[k].name)) {
          var name = resources[k].name;
          add(name, /\.(mp3|m4a|aac|ogg|oga|wav)(\?|#|$)/i.test(name) ? "audio" : "video", "");
        }
      }
    } catch (e) { /* performance API unavailable */ }
    /* Alpha.65 DOM fallback (see the helpers above):
     * the page's ytInitialPlayerResponse, when it
     * carries a manifest for THIS video. One
     * successful extraction per document; a script tag
     * whose text has not changed since the last try is
     * never re-parsed, so the ~1 MB parse runs at most
     * once per tag. HLS first, as the ladder prefers
     * it; DASH only when there is no HLS manifest, so
     * the picker never shows two rows for one video. */
    if (!window.__nsYtInitialDone && isYouTubeHost(location.hostname || "")) {
      var pageVideoId = videoIdFromUrl(location.href || "");
      if (pageVideoId) {
        var scripts = document.querySelectorAll("script");
        for (var si = 0; si < scripts.length; si++) {
          var txt = scripts[si].textContent || "";
          if (txt.indexOf("ytInitialPlayerResponse") < 0) continue;
          if (txt.length === window.__nsYtInitialTriedLen) break;
          window.__nsYtInitialTriedLen = txt.length;
          var pr = extractYtInitialPlayerResponse(txt);
          if (!pr) break;
          var man = ytInitialManifests(pr, pageVideoId);
          var murl = man.hls || man.dash;
          if (murl) {
            add(murl, "video", "");
            window.__nsYtInitialDone = true;
          }
          break;
        }
      }
    }
    return out;
  }

  function emeProbe() {
    if (!DRM_RE.test(location.href)) return Promise.resolve(null);
    if (!("requestMediaKeySystemAccess" in navigator)) {
      return Promise.resolve({ supported: false });
    }
    return navigator.requestMediaKeySystemAccess("com.widevine.alpha", [{
      initDataTypes: ["cenc"],
      videoCapabilities: [{ contentType: 'video/mp4; codecs="avc1.42E01E"' }]
    }]).then(function () {
      return { supported: true, widevine: "granted" };
    }).catch(function (err) {
      return { supported: true, widevine: "denied:" + err.name };
    });
  }

  function report(phase) {
    if (!IS_TOP_FRAME) return;
    var payload = {
      type: "media-probe",
      phase: phase,
      url: location.href,
      title: document.title || "",
      items: collect()
    };
    emeProbe().then(function (eme) {
      payload.eme = eme;
      try {
        browser.runtime.sendNativeMessage("autospace", payload);
      } catch (e) { /* native bridge not ready */ }
    });
  }

  /* ---- Video pop-up watcher (Phase 3) ---- */
  function installVideoPopup() {
    try {
      if (window.top !== window) return;
      if (window.__nsVideoPopupInstalled) return;
      window.__nsVideoPopupInstalled = true;
      window.__nsVideoPopupOff = false;
      // Per-site opt-out + the global button option, asked
      // once per page load. The app answers
      // {type:"video-popup-off", off: bool, showButton: bool};
      // until it answers the button is allowed (default
      // off = false, showButton = true). A reply from an
      // older build carries no showButton — the button stays
      // on, as before.
      window.__nsVideoPopupButton = true;
      window.__nsQueryVideoPopup = function () {
        try {
          browser.runtime.sendNativeMessage("autospace", {
            type: "video-popup-query",
            host: location.hostname || ""
          }).then(function (reply) {
            if (reply && typeof reply.off === "boolean") {
              window.__nsVideoPopupOff = reply.off;
            }
            if (reply && typeof reply.showButton === "boolean") {
              window.__nsVideoPopupButton = reply.showButton;
            }
            if (reply && window.__nsVideoPopupPlace) {
              window.__nsVideoPopupPlace();
            }
          }).catch(function () { /* opt-out unknown — button stays */ });
        } catch (e) { /* native bridge not ready */ }
      };
      window.__nsQueryVideoPopup();
      var btn = null;
      var curUrl = null;
      var curVideo = null;
      var longPressTimer = null;
      var lastLongPressAt = 0;
      // r231 handoff: pause the page video first and carry its
      // position, rate and volume, so the AutoSpace player starts
      // where the page left off with no double audio, no restart.
      function handoffPayload(type, url, video) {
        var payload = { type: type, url: url, positionMs: 0, rate: 1, volume: 1 };
        try {
          if (video) {
            payload.positionMs = Math.round((video.currentTime || 0) * 1000);
            payload.rate = video.playbackRate || 1;
            payload.volume = video.muted ? 0 : (video.volume == null ? 1 : video.volume);
            video.pause();
          }
        } catch (e) { /* the handoff still goes */ }
        return payload;
      }
      function sendTap(url) {
        try {
          browser.runtime.sendNativeMessage("autospace", handoffPayload("video-popup-tap", url, curVideo));
        } catch (e) { /* native bridge not ready */ }
      }
      function sendLongPress(url, video) {
        lastLongPressAt = Date.now();
        try {
          browser.runtime.sendNativeMessage("autospace", handoffPayload("video-popup-longpress", url, video || curVideo));
        } catch (e) { /* native bridge not ready */ }
      }
      function pick() {
        if (window.__nsVideoPopupOff) return null;
        // alpha.51: the global button option — when off, no
        // button on any video. The per-site opt-out above
        // stays as is. (The video long-press below is a
        // deliberate gesture, so it is not gated here.)
        if (window.__nsVideoPopupButton === false) return null;
        if (document.fullscreenElement) return null;
        var vids = document.querySelectorAll("video");
        var best = null;
        var bestArea = 0;
        for (var i = 0; i < vids.length; i++) {
          var v = vids[i];
          try {
            if (v.paused || v.currentTime <= 0 || v.readyState < 2) continue;
            var src = v.currentSrc || v.src || "";
            if (!src || src.indexOf("blob:") === 0) continue;
            var r = v.getBoundingClientRect();
            if (r.width < 160 || r.height < 90) continue;
            if (r.bottom <= 0 || r.top >= window.innerHeight ||
                r.right <= 0 || r.left >= window.innerWidth) continue;
            var area = r.width * r.height;
            if (area > bestArea) { bestArea = area; best = { r: r, src: src, video: v }; }
          } catch (e) { /* one bad element must not kill the pick */ }
        }
        return best;
      }
      function place() {
        try {
          // E-A4 (alpha.42): a hidden page never shows the pill,
          // and it must not keep the 1 s poller alive either.
          if (document.hidden) { if (btn) btn.style.display = "none"; stopPoll(); return false; }
          var found = pick();
          if (!found) { if (btn) btn.style.display = "none"; stopPoll(); return false; }
          if (!btn) {
            btn = document.createElement("div");
            btn.id = "notscape-video-popup";
            btn.textContent = "\u25B6";
            btn.style.cssText = "position:fixed;z-index:2147483647;width:40px;height:40px;" +
              "border-radius:20px;background:rgba(0,0,0,0.65);color:#fff;" +
              "font-size:18px;line-height:40px;text-align:center;" +
              "pointer-events:auto;cursor:pointer;user-select:none;" +
              "-webkit-user-select:none;touch-action:manipulation;display:none;";
            btn.addEventListener("click", function (e) {
              e.stopPropagation(); e.preventDefault();
              // A long-press already reported for this press
              // must not also fire a tap.
              if (Date.now() - lastLongPressAt < 1000) return;
              if (curUrl) sendTap(curUrl);
            });
            btn.addEventListener("pointerdown", function () {
              if (longPressTimer) clearTimeout(longPressTimer);
              longPressTimer = setTimeout(function () {
                longPressTimer = null;
                if (curUrl) sendLongPress(curUrl);
              }, 500);
            });
            ["pointerup", "pointercancel", "pointerleave"].forEach(function (ev) {
              btn.addEventListener(ev, function () {
                if (longPressTimer) { clearTimeout(longPressTimer); longPressTimer = null; }
              });
            });
            btn.addEventListener("contextmenu", function (e) {
              e.stopPropagation(); e.preventDefault();
              if (Date.now() - lastLongPressAt < 1000) return;
              if (curUrl) sendLongPress(curUrl);
            });
            document.documentElement.appendChild(btn);
          }
          curUrl = found.src;
          curVideo = found.video || null;
          var top = Math.max(8, found.r.top + 8);
          var left = Math.min(window.innerWidth - 48, found.r.right - 48);
          btn.style.top = top + "px";
          btn.style.left = left + "px";
          btn.style.display = "block";
          // E-A4: a video is placed — the 1 s poller tracks it
          // (layout shifts move it without a scroll/resize event).
          startPoll();
          return true;
        } catch (e) { /* placement is best-effort */ }
        stopPoll();
        return false;
      }
      // E-A4 (alpha.42): the 1 s poller is managed, not free-running.
      // It only exists while a video is placed (startPoll is called
      // from place() on success, stopPoll on every hide); the event
      // listeners below re-arm it through place() when a video
      // starts, moves into view, or the tab becomes visible again.
      var pollTimer = null;
      function startPoll() {
        if (pollTimer !== null) return;
        pollTimer = setInterval(place, 1000);
      }
      function stopPoll() {
        if (pollTimer !== null) { clearInterval(pollTimer); pollTimer = null; }
      }
      document.addEventListener("play", place, true);
      document.addEventListener("playing", place, true);
      document.addEventListener("pause", place, true);
      document.addEventListener("ended", place, true);
      window.addEventListener("scroll", place, true);
      window.addEventListener("resize", place);
      document.addEventListener("fullscreenchange", place);
      document.addEventListener("visibilitychange", place);
      // alpha.51: long-press on the video element itself
      // opens the media sheet — the pill is not the only
      // way in. Document-level capture listeners, so videos
      // added after load are covered without per-element
      // bookkeeping; the pill is a separate element on top
      // of the video, so a press on it never reaches here
      // (its target is the pill div, not the video). The
      // gate mirrors pick() minus size/in-view: the video
      // is right under the finger, so only "playing, with
      // a real source" matters. Deliberate gesture, so it
      // is NOT gated on the per-site opt-out or the button
      // option — those govern the uninvited button, not a
      // user holding a video. The report reuses
      // video-popup-longpress and sendLongPress, so the
      // pill's tap-suppression (lastLongPressAt) and the
      // app's allowCheck both apply unchanged. A short tap
      // cancels the timer and does nothing — the page's own
      // controls keep working.
      var videoPressTimer = null;
      var videoPressUrl = null;
      function videoPressSrc(v) {
        try {
          if (!v || v.paused || v.currentTime <= 0 || v.readyState < 2) return null;
          var src = v.currentSrc || v.src || "";
          if (!src || src.indexOf("blob:") === 0) return null;
          return src;
        } catch (e) { return null; }
      }
      function cancelVideoPress() {
        if (videoPressTimer) { clearTimeout(videoPressTimer); videoPressTimer = null; }
        videoPressUrl = null;
      }
      document.addEventListener("pointerdown", function (e) {
        try {
          if (!e.target || e.target.tagName !== "VIDEO") return;
          var src = videoPressSrc(e.target);
          if (!src) return;
          videoPressUrl = src;
          if (videoPressTimer) clearTimeout(videoPressTimer);
          var pressVideo = e.target;
          videoPressTimer = setTimeout(function () {
            videoPressTimer = null;
            if (videoPressUrl) sendLongPress(videoPressUrl, pressVideo);
            videoPressUrl = null;
          }, 500);
        } catch (err) { cancelVideoPress(); }
      }, true);
      ["pointerup", "pointercancel"].forEach(function (ev) {
        document.addEventListener(ev, cancelVideoPress, true);
      });
      document.addEventListener("contextmenu", function (e) {
        try {
          if (!e.target || e.target.tagName !== "VIDEO") return;
          var src = videoPressSrc(e.target);
          if (!src) return;
          e.stopPropagation(); e.preventDefault();
          if (Date.now() - lastLongPressAt < 1000) return;
          sendLongPress(src, e.target);
        } catch (err) { /* the page keeps its own menu */ }
      }, true);
      window.__nsVideoPopupPlace = place;
      place();
    } catch (e) { /* a locked-down page simply never shows the button */ }
  }

  /* alpha.50: a video that gains its source or duration
   * after load (a lazy player, MSE attaching late) is
   * found without waiting for the +2s / +6s re-scans or
   * the 1 s pill poller: re-run the DOM scan when metadata
   * loads or the duration becomes known. Capture phase,
   * so it catches media in any subtree. */
  document.addEventListener("loadedmetadata", function () { report("loadedmetadata"); }, true);
  document.addEventListener("durationchange", function () { report("durationchange"); }, true);

  /* r231 (AutoSpace): form focus for the car keyboard, reworked.
   * The probe runs in every frame (all_frames), detects fields
   * through shadow DOM via composedPath, and accepts password
   * (value NEVER reported; the app edits a masked local entry and
   * set-field writes it), the date/time family, role textbox /
   * searchbox, contentEditable, and the existing text types.
   * Pointerdown/click on a field re-reports focus even when it is
   * already focused, so dismissing the keyboard and re-tapping the
   * same field always reopens it. Every report carries a field
   * token (frame id + per-element counter); the app closes the
   * keyboard only on a blur naming its current field, and port
   * messages act only in the frame owning the token. Page-side
   * value changes report back (input/change plus a short poll for
   * programmatic writes) so the keyboard never resurrects stale
   * text; password values are excluded from every report. */
  var focusedField = null;
  var focusedToken = null;
  var focusedKind = null;
  var lastReportedValue = "";
  var suppressValueReport = false;
  var valuePollTimer = null;
  var fieldTokens = (typeof WeakMap !== "undefined") ? new WeakMap() : null;
  var fieldCounter = 0;
  function tokenFor(el) {
    if (fieldTokens) {
      var existing = fieldTokens.get(el);
      if (existing) return existing;
      var made = FRAME_ID + ":" + (++fieldCounter);
      fieldTokens.set(el, made);
      return made;
    }
    if (!el.__autospaceFieldToken) {
      el.__autospaceFieldToken = FRAME_ID + ":" + (++fieldCounter);
    }
    return el.__autospaceFieldToken;
  }
  function fieldKindOf(el) {
    if (!el || el.nodeType !== 1) return null;
    var role = "";
    try { role = el.getAttribute ? (el.getAttribute("role") || "") : ""; } catch (e) {}
    var editable = false;
    try {
      editable = !!el.isContentEditable ||
        el.contentEditable === "true" || el.contentEditable === "plaintext-only";
    } catch (e) {}
    return classifyField(
      el.tagName, el.type, role, editable, !!el.disabled, !!el.readOnly
    );
  }
  function isTextField(el) { return fieldKindOf(el) !== null; }
  function findFieldInShadow(rootEl, depth) {
    if (!rootEl || depth > 4) return null;
    try {
      var sr = rootEl.shadowRoot;
      if (!sr) return null;
      var nodes = sr.querySelectorAll("input, textarea, [contenteditable], [role=textbox], [role=searchbox]");
      for (var i = 0; i < nodes.length; i++) {
        if (isTextField(nodes[i])) return nodes[i];
        var nested = findFieldInShadow(nodes[i], depth + 1);
        if (nested) return nested;
      }
      var hosts = sr.querySelectorAll("*");
      for (var j = 0; j < hosts.length; j++) {
        var inner = findFieldInShadow(hosts[j], depth + 1);
        if (inner) return inner;
      }
    } catch (e) { /* closed shadow root: composedPath is the route */ }
    return null;
  }
  function fieldFromEvent(e) {
    try {
      if (e.composedPath) {
        var path = e.composedPath();
        for (var i = 0; i < path.length; i++) {
          if (isTextField(path[i])) return path[i];
        }
      }
    } catch (err) { /* fall through to target */ }
    var target = e.target;
    if (isTextField(target)) return target;
    if (target && target.closest) {
      try {
        var near = target.closest(
          "input, textarea, [contenteditable], [role=textbox], [role=searchbox]"
        );
        if (isTextField(near)) return near;
      } catch (err) { /* selector unsupported */ }
    }
    return findFieldInShadow(target, 0);
  }
  function fieldValue(el, kind) {
    if (!el || kind === "password") return "";
    try {
      if (el.isContentEditable) return el.innerText || "";
      if (el.value != null) return String(el.value);
      return el.innerText || el.textContent || "";
    } catch (e) { return ""; }
  }
  function sendFieldMessage(payload) {
    try {
      browser.runtime.sendNativeMessage("autospace", payload).catch(function () {});
    } catch (e) { /* shell not listening */ }
  }
  function stopValuePoll() {
    if (valuePollTimer !== null) { clearInterval(valuePollTimer); valuePollTimer = null; }
  }
  function reportValueIfChanged() {
    if (!focusedField || focusedKind === "password") return;
    if (!document.contains(focusedField)) return;
    var value = fieldValue(focusedField, focusedKind);
    if (value === lastReportedValue) return;
    lastReportedValue = value;
    sendFieldMessage({
      type: "field-value", token: focusedToken, kind: focusedKind, value: value
    });
  }
  function reportFieldFocus(el) {
    var kind = fieldKindOf(el);
    if (!kind) return;
    focusedField = el;
    focusedKind = kind;
    focusedToken = tokenFor(el);
    lastReportedValue = fieldValue(el, kind);
    sendFieldMessage({
      type: "field-focus", token: focusedToken, kind: kind,
      value: lastReportedValue, host: location.hostname || ""
    });
    stopValuePoll();
    if (kind !== "password") {
      valuePollTimer = setInterval(reportValueIfChanged, 500);
    }
  }
  function setFieldValue(value, token) {
    var el = focusedField;
    if (!el || (token && token !== focusedToken)) return;
    if (!document.contains(el)) return;
    try {
      suppressValueReport = true;
      if (el.isContentEditable) {
        el.innerText = value;
      } else if (el.tagName === "INPUT" || el.tagName === "TEXTAREA") {
        var proto = el.tagName === "TEXTAREA"
          ? window.HTMLTextAreaElement.prototype
          : window.HTMLInputElement.prototype;
        var setter = Object.getOwnPropertyDescriptor(proto, "value");
        if (setter && setter.set) setter.set.call(el, value);
        else el.value = value;
      } else {
        el.innerText = value;
      }
      lastReportedValue = focusedKind === "password" ? "" : value;
      el.dispatchEvent(new Event("input", { bubbles: true, composed: true }));
      el.dispatchEvent(new Event("change", { bubbles: true, composed: true }));
    } catch (e) { /* the field keeps its own value */ }
    suppressValueReport = false;
  }
  function submitField(token) {
    var el = focusedField;
    if (!el || (token && token !== focusedToken)) return;
    try {
      var form = el.form || (el.closest ? el.closest("form") : null);
      if (form) {
        if (form.requestSubmit) form.requestSubmit();
        else form.submit();
      } else {
        el.dispatchEvent(new KeyboardEvent("keydown", {
          key: "Enter", code: "Enter", bubbles: true, composed: true
        }));
        el.dispatchEvent(new KeyboardEvent("keyup", {
          key: "Enter", code: "Enter", bubbles: true, composed: true
        }));
      }
    } catch (e) { /* nothing to submit */ }
  }
  function blurField(token) {
    if (token && token !== focusedToken) return;
    try { if (focusedField) focusedField.blur(); } catch (e) {}
  }
  document.addEventListener("focusin", function (e) {
    var el = fieldFromEvent(e);
    if (el) reportFieldFocus(el);
  }, true);
  // Re-tap: an already-focused field fires no focusin, so pointer
  // and click re-report. The app treats a repeat report for its
  // current field as reopen, keeping the local text.
  ["pointerdown", "click"].forEach(function (ev) {
    document.addEventListener(ev, function (e) {
      var el = fieldFromEvent(e);
      if (el) reportFieldFocus(el);
    }, true);
  });
  document.addEventListener("focusout", function (e) {
    var el = fieldFromEvent(e);
    if (!el || el !== focusedField) return;
    // Moving field to field: the next focusin owns the keyboard;
    // this blur still reports, and the app ignores it unless it
    // names the field it is editing.
    var token = focusedToken;
    focusedField = null;
    focusedToken = null;
    focusedKind = null;
    stopValuePoll();
    sendFieldMessage({ type: "field-blur", token: token });
  }, true);
  ["input", "change"].forEach(function (ev) {
    document.addEventListener(ev, function (e) {
      if (suppressValueReport) return;
      var el = fieldFromEvent(e);
      if (el && el === focusedField) reportValueIfChanged();
    }, true);
  });

  /* r231: picture-fit fullscreen + fullscreen takeover.
   * Picture-fit (Bare 0013 pattern): when a video element itself is
   * fullscreen, size it to the picture rect so the UA controls sit
   * on the picture, not the letterbox; container fullscreen keeps
   * the site controls and only gets object-fit contain. Works for
   * MSE/DRM in-page playback because nothing leaves the page.
   * Takeover: a playing fullscreen video with a direct playable
   * URL is reported to the app; on its takeover-start the page
   * video pauses and hides while the AutoSpace player plays on
   * top, and takeover-restore puts it back at the player's
   * position, unhides, resumes, and exits fullscreen. Blob/MSE
   * with no manifest and DRM report as in-page and the app leaves
   * them to picture-fit, silently. */
  var takeoverVideo = null;
  var takeoverToken = null;
  var takeoverPrevVisibility = "";
  var fitVideo = null;
  var fitPrevStyle = null;
  function installPictureFitCss() {
    try {
      if (document.getElementById("autospace-picture-fit")) return;
      var st = document.createElement("style");
      st.id = "autospace-picture-fit";
      st.textContent =
        "video:fullscreen{object-fit:contain!important;background:#000!important}" +
        ":fullscreen{background:#000!important}" +
        ":fullscreen video{object-fit:contain!important}";
      (document.head || document.documentElement).appendChild(st);
    } catch (e) { /* best-effort */ }
  }
  function clearPictureFit() {
    if (fitVideo && fitPrevStyle !== null) {
      try { fitVideo.style.cssText = fitPrevStyle; } catch (e) {}
    }
    fitVideo = null;
    fitPrevStyle = null;
  }
  function applyPictureFit() {
    installPictureFitCss();
    var fs = document.fullscreenElement;
    if (!fs || fs.tagName !== "VIDEO") { clearPictureFit(); return; }
    var rect = pictureFitRect(
      window.innerWidth, window.innerHeight, fs.videoWidth, fs.videoHeight
    );
    if (!rect) return;
    if (fitVideo !== fs) {
      clearPictureFit();
      fitVideo = fs;
      fitPrevStyle = fs.style.cssText || "";
    }
    try {
      fs.style.width = rect.width + "px";
      fs.style.height = rect.height + "px";
      fs.style.marginLeft = rect.left + "px";
      fs.style.marginTop = rect.top + "px";
      fs.style.objectFit = "contain";
      fs.style.background = "#000";
    } catch (e) { /* the CSS rule still applies */ }
  }
  function fullscreenVideo() {
    var fs = document.fullscreenElement;
    if (!fs) return null;
    if (fs.tagName === "VIDEO") return fs;
    try {
      var vids = fs.querySelectorAll ? fs.querySelectorAll("video") : [];
      var best = null;
      var bestArea = 0;
      for (var i = 0; i < vids.length; i++) {
        var r = vids[i].getBoundingClientRect();
        var area = r.width * r.height;
        if (area > bestArea) { bestArea = area; best = vids[i]; }
      }
      return best;
    } catch (e) { return null; }
  }
  function reportFullscreenVideo() {
    var video = fullscreenVideo();
    if (!video) return;
    try {
      if (video.paused) return;
      var src = video.currentSrc || video.src || "";
      var token = FRAME_ID + ":fs" + (++fieldCounter);
      takeoverToken = token;
      takeoverVideo = video;
      sendFieldMessage({
        type: "fullscreen-video",
        token: token,
        url: src,
        srcKind: takeoverSrcKind(src, !!video.mediaKeys),
        drm: !!video.mediaKeys,
        positionMs: Math.round((video.currentTime || 0) * 1000),
        rate: video.playbackRate || 1,
        volume: video.muted ? 0 : (video.volume == null ? 1 : video.volume),
        host: location.hostname || "",
        title: document.title || ""
      });
    } catch (e) { /* in-page fullscreen stands */ }
  }
  function pausePageVideo(url) {
    var found = null;
    try {
      var vids = document.querySelectorAll("video");
      for (var i = 0; i < vids.length; i++) {
        var src = vids[i].currentSrc || vids[i].src || "";
        var sources = vids[i].querySelectorAll ? vids[i].querySelectorAll("source") : [];
        var match = src === url;
        for (var j = 0; j < sources.length && !match; j++) {
          if (sources[j].src === url) match = true;
        }
        if (match) { found = vids[i]; break; }
      }
    } catch (e) { /* report not found below */ }
    var payload = {
      type: "video-paused", url: url, found: !!found,
      positionMs: 0, rate: 1, volume: 1
    };
    if (found) {
      try {
        payload.positionMs = Math.round((found.currentTime || 0) * 1000);
        payload.rate = found.playbackRate || 1;
        payload.volume = found.muted ? 0 : (found.volume == null ? 1 : found.volume);
        found.pause();
      } catch (e) { /* position still reported */ }
    }
    sendFieldMessage(payload);
  }
  function takeoverStart(token) {
    if (!takeoverVideo || (token && token !== takeoverToken)) return;
    try {
      takeoverPrevVisibility = takeoverVideo.style.visibility || "";
      takeoverVideo.pause();
      takeoverVideo.style.visibility = "hidden";
    } catch (e) { /* the player is already opening */ }
  }
  function takeoverRestore(msg) {
    var video = takeoverVideo;
    takeoverVideo = null;
    takeoverToken = null;
    clearPictureFit();
    if (video) {
      try {
        if (msg && typeof msg.positionMs === "number" && isFinite(msg.positionMs)) {
          video.currentTime = Math.max(0, msg.positionMs / 1000);
        }
        if (msg && typeof msg.rate === "number" && msg.rate > 0) {
          video.playbackRate = msg.rate;
        }
        if (msg && typeof msg.volume === "number") {
          video.volume = Math.min(1, Math.max(0, msg.volume));
          video.muted = msg.volume <= 0;
        }
        video.style.visibility = takeoverPrevVisibility;
        var played = video.play();
        if (played && played.catch) played.catch(function () {});
      } catch (e) { /* the page keeps its own state */ }
    }
    try {
      if (document.fullscreenElement && document.exitFullscreen) {
        var exited = document.exitFullscreen();
        if (exited && exited.catch) exited.catch(function () {});
      }
    } catch (e) { /* fullscreen already gone */ }
  }
  document.addEventListener("fullscreenchange", function () {
    if (document.fullscreenElement) {
      applyPictureFit();
      // A short settle so a just-entered player is actually playing
      // before the takeover decision reads it.
      setTimeout(function () {
        applyPictureFit();
        reportFullscreenVideo();
      }, 350);
    } else {
      clearPictureFit();
      if (!takeoverVideo) takeoverToken = null;
    }
  }, true);
  window.addEventListener("resize", applyPictureFit);
  installPictureFitCss();

  /* r229 (AutoSpace): reader extraction. Picks the densest
   * article-like container, strips scripts/styles/forms/media,
   * and sends sanitized-by-construction HTML (text + headings +
   * paragraphs + lists + quotes) to the app reader. */
  function sendReader() {
    try {
      var candidates = document.querySelectorAll(
        "article, main, [role=main], .post-content, .entry-content, #content"
      );
      var best = null, bestLen = 0;
      candidates.forEach(function (el) {
        var len = (el.innerText || "").length;
        if (len > bestLen) { bestLen = len; best = el; }
      });
      if (!best || bestLen < 400) best = document.body;
      var clone = best.cloneNode(true);
      clone.querySelectorAll(
        "script, style, noscript, iframe, form, nav, header, footer, aside, button, input, select, textarea, svg, video, audio"
      ).forEach(function (el) { el.remove(); });
      var allowed = { P: 1, H1: 1, H2: 1, H3: 1, H4: 1, UL: 1, OL: 1, LI: 1, BLOCKQUOTE: 1, PRE: 1, CODE: 1, EM: 1, STRONG: 1, A: 1, BR: 1, IMG: 1 };
      var out = [];
      function esc(t) {
        return String(t).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
      }
      function walk(node) {
        node.childNodes.forEach(function (child) {
          if (child.nodeType === 3) { out.push(esc(child.textContent)); return; }
          if (child.nodeType !== 1) return;
          var tag = child.tagName;
          if (tag === "IMG") {
            var src = child.getAttribute("src") || "";
            if (/^https?:/.test(src)) out.push('<img src="' + esc(src) + '">');
            return;
          }
          if (tag === "BR") { out.push("<br>"); return; }
          if (allowed[tag]) {
            out.push("<" + tag.toLowerCase() + ">");
            walk(child);
            out.push("</" + tag.toLowerCase() + ">");
          } else {
            walk(child);
          }
        });
      }
      walk(clone);
      var html = out.join("");
      if (html.length > 500000) html = html.slice(0, 500000);
      var bylineEl = document.querySelector(
        "[rel=author], .byline, .author, [itemprop=author]"
      );
      browser.runtime.sendNativeMessage("autospace", {
        type: "reader-result",
        title: document.title || "",
        siteName: location.hostname || "",
        byline: bylineEl ? (bylineEl.innerText || "").trim().slice(0, 120) : "",
        contentHtml: html
      }).catch(function () {});
    } catch (e) {
      try {
        browser.runtime.sendNativeMessage("autospace", {
          type: "reader-result", title: "", siteName: "", byline: "", contentHtml: ""
        }).catch(function () {});
      } catch (err) { /* shell not listening */ }
    }
  }

  installVideoPopup();
  report("idle");
  queryZoom();
  queryPrivacy();
  queryAutoplay();
  queryBackgroundPlayback();
  setTimeout(function () { report("t+2s"); }, 2000);
  setTimeout(function () { report("t+6s"); }, 6000);

  /* Node test harness: the pure YouTube helpers are
   * exported without the browser wiring, as
   * background.js exports its matcher. */
  if (typeof module !== "undefined" && module.exports) {
    module.exports = {
      isYouTubeHost: isYouTubeHost,
      videoIdFromUrl: videoIdFromUrl,
      extractYtInitialPlayerResponse: extractYtInitialPlayerResponse,
      ytInitialManifests: ytInitialManifests,
      isSegmentNoise: isSegmentNoise,
      classifyField: classifyField,
      pictureFitRect: pictureFitRect,
      takeoverSrcKind: takeoverSrcKind
    };
  }
})();
