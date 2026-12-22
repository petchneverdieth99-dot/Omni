package com.omni.browser.browser

import android.text.TextUtils
import com.omni.browser.data.Bookmark
import com.omni.browser.data.SearchEngine

/** The local start page. It is generated in the app, nothing is fetched. */
object StartPage {

    fun html(engine: SearchEngine, bookmarks: List<Bookmark>, tabCount: Int, ruleCount: Int): String {
        val chips = StringBuilder()
        bookmarks.take(8).forEach { bookmark ->
            val title = TextUtils.htmlEncode(bookmark.title.take(30))
            val url = TextUtils.htmlEncode(bookmark.url)
            chips.append("<a class=\"chip\" href=\"").append(url).append("\">")
                .append(title).append("</a>")
        }
        if (bookmarks.isEmpty()) {
            chips.append("<span class=\"muted\">Bookmark a page and it will show up here.</span>")
        }
        val engineName = TextUtils.htmlEncode(engine.label)
        val action = TextUtils.htmlEncode(engine.searchBase)
        val param = TextUtils.htmlEncode(engine.queryParam)

        return """
<!doctype html>
<html><head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<title>Omni</title>
<style>
  :root { color-scheme: light dark; }
  * { box-sizing: border-box; }
  body {
    margin: 0; min-height: 100vh; padding: 40px 20px 28px;
    font-family: -apple-system, "Segoe UI", Roboto, sans-serif;
    background: radial-gradient(circle at 20% 0%, #1d2a4d 0%, #0d1117 45%, #080a0f 100%);
    color: #eef2ff;
  }
  .wrap { max-width: 560px; margin: 0 auto; }
  .logo { display: flex; align-items: center; gap: 12px; margin-bottom: 26px; }
  .mark {
    width: 44px; height: 44px; border-radius: 14px;
    background: linear-gradient(140deg, #3d5afe, #00c2a8);
    display: flex; align-items: center; justify-content: center;
    font-weight: 800; font-size: 22px; color: #06101f;
  }
  h1 { font-size: 24px; margin: 0; letter-spacing: -0.4px; }
  .sub { color: #93a4c7; font-size: 13px; margin-top: 3px; }
  form { display: flex; gap: 8px; margin: 22px 0 26px; }
  input[type=search] {
    flex: 1; padding: 15px 16px; border-radius: 14px; border: 1px solid #2b3a5c;
    background: #111a2b; color: #eef2ff; font-size: 15px; outline: none;
  }
  input[type=search]:focus { border-color: #00c2a8; }
  button {
    padding: 0 20px; border-radius: 14px; border: 0; font-weight: 700; font-size: 15px;
    background: linear-gradient(140deg, #3d5afe, #00c2a8); color: #06101f;
  }
  .muted { color: #7e8db0; font-size: 12px; }
  .chips { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 12px; }
  .chip {
    display: inline-block; padding: 9px 14px; border-radius: 999px;
    background: #16223a; border: 1px solid #253354; color: #dbe4ff;
    text-decoration: none; font-size: 13px; max-width: 100%;
    overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
  }
  .card {
    margin-top: 30px; padding: 16px 18px; border-radius: 16px;
    background: rgba(255,255,255,0.035); border: 1px solid #1e2b45;
    font-size: 13px; color: #a9b8d8; line-height: 1.55;
  }
  .card b { color: #eef2ff; }
  .grid { display: flex; gap: 10px; margin-top: 18px; }
  .stat {
    flex: 1; background: #111a2b; border-radius: 14px; padding: 12px;
    border: 1px solid #22304d; text-align: center;
  }
  .stat .n { font-size: 20px; font-weight: 700; color: #00e5a0; }
  .stat .l { font-size: 11px; color: #8b9bbe; margin-top: 3px; }
</style>
</head><body><div class="wrap">
  <div class="logo">
    <div class="mark">O</div>
    <div>
      <h1>Omni</h1>
      <div class="sub">Private browser · local data only</div>
    </div>
  </div>

  <form action="$action" method="get">
    <input type="search" name="$param" placeholder="Search with $engineName or type an address" autocomplete="off">
    <button type="submit">Go</button>
  </form>

  <div class="muted">Bookmarks</div>
  <div class="chips">$chips</div>

  <div class="grid">
    <div class="stat"><div class="n">$tabCount</div><div class="l">open tabs</div></div>
    <div class="stat"><div class="n">$ruleCount</div><div class="l">element rules</div></div>
  </div>

  <div class="card">
    <b>Tip:</b> open the menu → <b>Pick element on page</b> to hide, remove, move or
    restyle any part of a website. Rules stay on this device and only change what
    <i>you</i> see — the real website is untouched.
  </div>
</div></body></html>
        """.trimIndent()
    }
}
