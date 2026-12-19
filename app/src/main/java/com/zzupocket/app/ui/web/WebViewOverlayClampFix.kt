package com.zzupocket.app.ui.web

import android.webkit.WebView

/**
 * 仅用于修正学校登录页（如 CAS 滑块拼图弹窗）在 Android WebView 内因 100vh / 软键盘 /
 * 固定定位计算偏差导致的「弹窗顶边被裁切到视口上方或左右溢出」问题。
 *
 * 只修正越界浮层的布局位置，绝不读取、拦截或修改任何表单输入、凭据或验证逻辑。
 */
object WebViewOverlayClampFix {

    val JS: String = """
        (function() {
          if (window.__whpuOverlayClamp) {
            window.__whpuOverlayClamp();
            return 'reapplied';
          }

          var scheduled = false;

          function isFloatingCandidate(el) {
            if (!el || el.nodeType !== 1) return false;
            var tag = el.tagName;
            if (tag === 'HTML' || tag === 'BODY' || tag === 'SCRIPT' || tag === 'STYLE' || tag === 'LINK') return false;
            var cs = getComputedStyle(el);
            if (cs.display === 'none' || cs.visibility === 'hidden' || parseFloat(cs.opacity) === 0) return false;
            var pos = cs.position;
            if (pos !== 'fixed' && pos !== 'absolute') return false;
            var z = parseInt(cs.zIndex, 10);
            if (pos === 'absolute' && (isNaN(z) || z < 10)) return false;

            var rect = el.getBoundingClientRect();
            var vw = window.innerWidth;
            var vh = window.innerHeight;
            if (vw < 100 || vh < 100) return false;
            if (rect.width < 180 || rect.height < 100) return false;
            // 排除全屏半透明遮罩层本身（我们只调整里面的弹窗主体）
            if (rect.width >= vw - 4 && rect.height >= vh - 4) return false;
            // 如果父节点已经是浮层主体，不重复挪动内部子元素（避免干扰滑块拖拽轨道）
            var parent = el.parentElement;
            while (parent && parent !== document.body) {
              var pcs = getComputedStyle(parent);
              if (pcs.position === 'fixed' || (pcs.position === 'absolute' && parseInt(pcs.zIndex, 10) >= 10)) {
                var pr = parent.getBoundingClientRect();
                if (pr.width >= 180 && pr.height >= 100 && !(pr.width >= vw - 4 && pr.height >= vh - 4)) {
                  return false;
                }
              }
              parent = parent.parentElement;
            }
            return true;
          }

          function clampElement(el) {
            var vw = window.innerWidth;
            var vh = window.innerHeight;
            var rect = el.getBoundingClientRect();
            var clippedTop = rect.top < 12;
            var clippedBottom = rect.bottom > vh - 8 && rect.height < vh - 24;
            var clippedLeft = rect.left < 4;
            var clippedRight = rect.right > vw - 4;
            if (!clippedTop && !clippedBottom && !clippedLeft && !clippedRight) return;

            var cs = getComputedStyle(el);
            var targetTop = Math.max(16, Math.round((vh - rect.height) / 2));
            if (rect.height > vh - 32) targetTop = 16;

            if (clippedTop || clippedBottom) {
              if (cs.position === 'fixed') {
                el.style.setProperty('top', targetTop + 'px', 'important');
                el.style.setProperty('bottom', 'auto', 'important');
                el.style.setProperty('margin-top', '0px', 'important');
                var tr = cs.transform;
                if (tr && tr !== 'none') {
                  el.style.setProperty('transform', 'none', 'important');
                }
              } else {
                var deltaY = targetTop - rect.top;
                var curTop = parseFloat(cs.top);
                if (!isNaN(curTop)) {
                  el.style.setProperty('top', Math.round(curTop + deltaY) + 'px', 'important');
                  el.style.setProperty('margin-top', '0px', 'important');
                }
              }
            }

            // 重新测一次水平边界（移除 transform 后位置可能变化）
            rect = el.getBoundingClientRect();
            if (rect.width > vw - 16) {
              el.style.setProperty('max-width', (vw - 16) + 'px', 'important');
              rect = el.getBoundingClientRect();
            }
            if (rect.left < 4 || rect.right > vw - 4) {
              var targetLeft = Math.max(8, Math.round((vw - rect.width) / 2));
              if (cs.position === 'fixed') {
                el.style.setProperty('left', targetLeft + 'px', 'important');
                el.style.setProperty('right', 'auto', 'important');
                el.style.setProperty('margin-left', '0px', 'important');
              } else {
                var deltaX = targetLeft - rect.left;
                var curLeft = parseFloat(cs.left);
                if (!isNaN(curLeft)) {
                  el.style.setProperty('left', Math.round(curLeft + deltaX) + 'px', 'important');
                  el.style.setProperty('margin-left', '0px', 'important');
                }
              }
            }
          }

          function scan() {
            scheduled = false;
            if (!document.body) return;
            var all = document.querySelectorAll('div, section, aside');
            for (var i = 0; i < all.length; i++) {
              if (isFloatingCandidate(all[i])) clampElement(all[i]);
            }
          }

          function scheduleScan() {
            if (scheduled) return;
            scheduled = true;
            requestAnimationFrame(scan);
          }

          window.__whpuOverlayClamp = scheduleScan;
          window.addEventListener('resize', scheduleScan);
          if (window.visualViewport) {
            window.visualViewport.addEventListener('resize', scheduleScan);
          }
          if (typeof MutationObserver !== 'undefined' && document.body) {
            var observer = new MutationObserver(scheduleScan);
            observer.observe(document.body, {
              childList: true,
              subtree: true,
              attributes: true,
              attributeFilter: ['style', 'class']
            });
          }
          scheduleScan();
          return 'installed';
        })()
    """.trimIndent()

    fun install(view: WebView?) {
        view?.evaluateJavascript(JS, null)
    }
}
