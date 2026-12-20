package com.zzupocket.app.ui.web

import android.webkit.WebView

/**
 * 修正校园统一支付平台（Ionic v1，`wssf.whpu.edu.cn`）在 Android WebView 下
 * 因 `html, body { height: 100%; overflow: hidden; }` 在零 CSS 视口下塌陷成 0px 导致的纯白屏，
 * 并在需要时重新触发页面自身的 `flexFontSize.js` rem 计算。
 */
object TuitionViewportFix {
    val JS = """
        (function() {
          function apply() {
            var html = document.documentElement, body = document.body, h = window.innerHeight;
            if (!html || !body || h < 100) return 'pending';
            var htmlH = html.getBoundingClientRect().height;
            var bodyH = body.getBoundingClientRect().height;
            var main = document.getElementById('MainDiv');
            var mainH = main ? main.getBoundingClientRect().height : h;
            var probe = document.createElement('div');
            probe.style.cssText = 'position:absolute;left:-9999px;height:100vh;width:1px';
            body.appendChild(probe);
            var vhBroken = probe.getBoundingClientRect().height < 1;
            probe.remove();

            var needsFix = vhBroken || htmlH < 100 || bodyH < 100 || (main && mainH < 100);
            if (needsFix) {
              html.style.setProperty('height', h + 'px', 'important');
              html.style.setProperty('min-height', h + 'px', 'important');
              body.style.setProperty('height', h + 'px', 'important');
              body.style.setProperty('min-height', h + 'px', 'important');
              if (main) {
                main.style.setProperty('height', h + 'px', 'important');
                main.style.setProperty('min-height', h + 'px', 'important');
                if (getComputedStyle(main).display === 'none' && location.hash.indexOf('loginTemp') === -1) {
                  main.style.setProperty('display', 'block', 'important');
                }
              }
            }
            var rootFont = parseFloat(getComputedStyle(html).fontSize);
            if ((isNaN(rootFont) || rootFont < 10) && window.lib && window.lib.flexible && window.lib.flexible.refreshRem) {
              try { window.lib.flexible.refreshRem(); } catch (e) {}
            }
            return needsFix ? 'restored' : 'unchanged';
          }
          window.__whpuTuitionViewport = apply;
          if (!window.__whpuTuitionViewportHooked) {
            window.__whpuTuitionViewportHooked = true;
            window.addEventListener('resize', function() {
              setTimeout(function() { try { window.__whpuTuitionViewport(); } catch (e) {} }, 120);
            });
            window.addEventListener('hashchange', function() {
              setTimeout(function() { try { window.__whpuTuitionViewport(); } catch (e) {} }, 150);
            });
          }
          try { return apply(); } catch (e) { return 'ERR'; }
        })()
    """.trimIndent()

    fun install(view: WebView?, rounds: Int = 6, intervalMs: Long = 500L): () -> Unit {
        val wv = view ?: return {}
        val pageUrl = wv.url
        var left = rounds
        var cancelled = false
        val task = object : Runnable {
            override fun run() {
                if (cancelled || !wv.isAttachedToWindow || wv.url?.substringBefore('#') != pageUrl?.substringBefore('#') || left-- <= 0) {
                    return
                }
                wv.evaluateJavascript(JS, null)
                if (left > 0) wv.postDelayed(this, intervalMs)
            }
        }
        wv.evaluateJavascript(JS, null)
        wv.postDelayed(task, 250L)
        return { cancelled = true; wv.removeCallbacks(task) }
    }
}
