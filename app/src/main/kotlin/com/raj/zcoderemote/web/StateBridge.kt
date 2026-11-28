package com.raj.zcoderemote.web

import android.webkit.JavascriptInterface
import com.raj.zcoderemote.notify.ApprovalMonitor

/**
 * JavaScript bridge installed into the WebView as `ZCodeAndroid`.
 *
 * The notification shim (see [NOTIFICATION_SHIM_JS]) replaces
 * `window.Notification` before page scripts run, so the ZCode web app sees
 * "granted" notification permission inside the WebView and every notification
 * it posts (permission requests, input requests, plan approvals, completion,
 * errors) is forwarded to [ApprovalMonitor] instead of the browser.
 */
class StateBridge {

    @JavascriptInterface
    fun onNotification(json: String) {
        ApprovalMonitor.emit(json)
    }

    @JavascriptInterface
    fun onOpenWindow(url: String) {
        android.util.Log.d("ZCodeFlow", "js window.open → $url")
    }

    /** Called by the page whenever "is anything scrolled away from the top" changes. */
    @JavascriptInterface
    fun onPageAtTop(atTop: Boolean) {
        RemoteWebViewHolder.onPageAtTop(atTop)
    }

    companion object {
        const val BRIDGE_NAME = "ZCodeAndroid"

        val NOTIFICATION_SHIM_JS = """
            (() => {
              if (window.__zcodeNotificationShimInstalled) return;
              window.__zcodeNotificationShimInstalled = true;
              function ZCodeNotification(title, options) {
                var payload = options || {};
                try {
                  if (window.ZCodeAndroid) {
                    window.ZCodeAndroid.onNotification(JSON.stringify({
                      title: String(title == null ? '' : title),
                      body: String(payload.body == null ? '' : payload.body)
                    }));
                  }
                } catch (e) {}
                this.title = title == null ? '' : String(title);
                this.body = payload.body == null ? '' : String(payload.body);
                this.tag = payload.tag == null ? '' : String(payload.tag);
                this.icon = payload.icon || '';
                this.silent = !!payload.silent;
                this.data = payload.data || null;
                this.lang = '';
                this.dir = 'auto';
                this.badge = '';
                this.timestamp = Date.now();
                this.requireInteraction = false;
                this.actions = [];
                this.onclick = null;
                this.onclose = null;
                this.onerror = null;
                this.onshow = null;
              }
              ZCodeNotification.prototype.close = function() {};
              ZCodeNotification.permission = 'granted';
              ZCodeNotification.maxActions = 2;
              ZCodeNotification.requestPermission = function(callback) {
                if (typeof callback === 'function') callback('granted');
                return Promise.resolve('granted');
              };
              try {
                Object.defineProperty(window, 'Notification', {
                  value: ZCodeNotification,
                  writable: false,
                  configurable: false
                });
              } catch (e) {
                window.Notification = ZCodeNotification;
              }
              try {
                // The SPA only raises its notifications when
                // !document.hasFocus() (to avoid spamming the focused desktop
                // window). Some OEM WebViews keep reporting focus even after
                // the app is backgrounded, which silences every event. Force
                // "unfocused" so chat completion / waiting / approval events
                // always reach the Android notification pipeline.
                document.hasFocus = function() { return false; };
              } catch (e) {}
              try {
                // The native pull-to-refresh wrapper can only ask the WebView
                // whether it can scroll, which ignores scrolling inside the
                // page's own scroll containers (how this UI scrolls). Without
                // help it treats every downward swipe as a pull to refresh.
                // Track whether anything in the page is scrolled away from the
                // top and report each change to native, so a refresh can only
                // start once the page is really at the top.
                var zcScrollers = [];
                var zcLastAtTop = null;
                var zcCheckQueued = false;
                var zcScrollTop = function (target) {
                  if (target === document) target = document.scrollingElement || document.documentElement;
                  if (!target || target === window) return window.pageYOffset || 0;
                  return target.scrollTop || 0;
                };
                var zcReportScroll = function () {
                  var atTop = zcScrollTop(document) <= 0;
                  for (var i = zcScrollers.length - 1; i >= 0; i--) {
                    var el = zcScrollers[i];
                    if (!el.isConnected) {
                      // The page replaced this view; stop tracking it.
                      zcScrollers.splice(i, 1);
                    } else if (el.scrollTop > 0) {
                      atTop = false;
                    }
                  }
                  if (atTop === zcLastAtTop) return;
                  zcLastAtTop = atTop;
                  try {
                    if (window.ZCodeAndroid) window.ZCodeAndroid.onPageAtTop(atTop);
                  } catch (e) {}
                };
                var zcQueueScrollCheck = function () {
                  if (zcCheckQueued) return;
                  zcCheckQueued = true;
                  // Run after this frame's layout so reading scrollTop does
                  // not force one on every scroll event.
                  requestAnimationFrame(function () {
                    setTimeout(function () {
                      zcCheckQueued = false;
                      zcReportScroll();
                    }, 0);
                  });
                };
                window.addEventListener('scroll', function (event) {
                  var target = event.target;
                  if (target && target.nodeType === 1 && zcScrollers.indexOf(target) === -1) {
                    zcScrollers.push(target);
                  }
                  zcQueueScrollCheck();
                }, { capture: true, passive: true });
                // Native asks for a re-check when a new touch starts, because
                // switching views does not always fire a scroll event.
                window.__zcodeReportScroll = zcReportScroll;
                zcReportScroll();
              } catch (e) {}
            })();
        """.trimIndent()
    }
}
