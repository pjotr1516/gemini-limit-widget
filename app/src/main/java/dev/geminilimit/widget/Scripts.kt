package dev.geminilimit.widget

/**
 * JavaScript run inside the off-screen WebView. Each script returns a JSON string, or null
 * while it is still waiting. Fields: five, week (percent used), fiveReset/weekReset (text)
 * or fiveResetAt/weekResetAt (ISO time), signin (true = needs login), error.
 */
object Scripts {

    /**
     * Gemini: reads gemini.google.com/usage the way the open-source gemini-usage-bar
     * extension does: data-test-id hooks first, then a text scan (English and Serbian UI).
     */
    val GEMINI = """
        (function () {
          var WEEK = /weekly|week|7-day|7 days|nedelj|sedmi|недељ|седми/i;
          var CUR = /current|5[- ]?hour|5 h|trenutn|5 sat|тренутн|5 сат/i;
          var RESET = /reset|osve|obnav|обнов|ресет/i;
          function pct(t) {
            if (!t) return null;
            var m = t.match(/(\d{1,3})\s*%/);
            return m ? Math.min(100, parseInt(m[1], 10)) : null;
          }
          function resetLine(el) {
            if (!el) return '';
            var lines = (el.innerText || '').split('\n');
            for (var i = 0; i < lines.length; i++) {
              var l = lines[i].trim();
              if (l && RESET.test(l)) return l;
            }
            return '';
          }
          function q(name) {
            return document.querySelector('[data-test-id="' + name + '"]') ||
                   document.querySelector('.' + name);
          }
          var out = {};
          if (location.host.indexOf('accounts.google') >= 0 ||
              /sign in|prijav|пријав|anmelden/i.test(document.title || '')) {
            return JSON.stringify({ signin: true });
          }
          var cur = q('gxu-currently'), wk = q('gxu-weekly');
          var c = cur ? pct(cur.innerText) : null;
          var w = wk ? pct(wk.innerText) : null;
          if (c !== null) { out.five = c; out.fiveReset = resetLine(cur); }
          if (w !== null) { out.week = w; out.weekReset = resetLine(wk); }

          if (out.five === undefined || out.week === undefined) {
            var nodes = document.querySelectorAll('p, div, span, h1, h2, h3, h4, section');
            for (var i = 0; i < nodes.length; i++) {
              var n = nodes[i];
              if (n.children.length > 0) continue;
              var p = pct(n.textContent);
              if (p === null) continue;
              // Walk up until a container names exactly one of the two windows.
              var isWeek = false, box = n;
              for (var k = 0; k < 5 && box; k++, box = box.parentElement) {
                var t = box.innerText || '';
                var hasW = WEEK.test(t), hasC = CUR.test(t);
                if (hasW && !hasC) { isWeek = true; break; }
                if (hasC && !hasW) { break; }
              }
              if (isWeek && out.week === undefined) { out.week = p; out.weekReset = resetLine(box); }
              else if (!isWeek && out.five === undefined) { out.five = p; out.fiveReset = resetLine(box || n.parentElement); }
            }
          }
          return JSON.stringify(out);
        })();
    """.trimIndent()

    /**
     * Claude: on claude.ai, calls the same JSON endpoint the Settings → Usage page uses:
     * /api/organizations/{orgId}/usage → five_hour / seven_day { utilization, resets_at }.
     * The request runs in the page, so it carries the signed-in session like the site does.
     */
    val CLAUDE = """
        (function () {
          if (location.pathname.indexOf('/login') === 0) return JSON.stringify({ signin: true });
          if (!window.__cuStarted) {
            window.__cuStarted = true;
            window.__cu = null;
            (async function () {
              try {
                var opts = { credentials: 'include', headers: { 'accept': 'application/json' } };
                var org = null;
                var m = document.cookie.match(/(?:^|; )lastActiveOrg=([^;]+)/);
                if (m) org = decodeURIComponent(m[1]);
                if (!org) {
                  var r = await fetch('/api/organizations', opts);
                  if (r.status === 401 || r.status === 403) { window.__cu = { signin: true }; return; }
                  var orgs = await r.json();
                  var pick = orgs.find(function (o) {
                    return (o.capabilities || []).some(function (c) { return /claude_(pro|max)|chat/.test(c); });
                  }) || orgs[0];
                  org = pick && pick.uuid;
                }
                if (!org) { window.__cu = { error: 'Nema Claude organizacije' }; return; }
                var u = await fetch('/api/organizations/' + org + '/usage', opts);
                if (u.status === 401 || u.status === 403) { window.__cu = { signin: true }; return; }
                if (!u.ok) { window.__cu = { error: 'Claude HTTP ' + u.status }; return; }
                var j = await u.json();
                var f = j.five_hour, s = j.seven_day;
                window.__cu = {
                  five: f ? Math.round(f.utilization) : 0,
                  fiveResetAt: (f && f.resets_at) || '',
                  week: s ? Math.round(s.utilization) : 0,
                  weekResetAt: (s && s.resets_at) || ''
                };
              } catch (e) {
                window.__cu = { error: String(e) };
              }
            })();
          }
          return window.__cu ? JSON.stringify(window.__cu) : null;
        })();
    """.trimIndent()
}
