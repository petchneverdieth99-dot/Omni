package com.omni.browser.browser

/**
 * 14.0: finds a page that loaded but painted nothing.
 *
 * The script answers `blank` when the body has no text, no picture, canvas, video, frame,
 * form control or button, and the page is no taller than the screen. Anything else, or a
 * page the script cannot read, answers `ok`, so a real page is never reported as blank.
 */
object BlankPageCheck {

    const val BLANK = "blank"
    const val OK = "ok"

    val SCRIPT: String = """
(function () {
  try {
    var body = document.body;
    if (!body) { return 'blank'; }
    var text = (body.innerText || '').replace(/\s+/g, '').length;
    var parts = body.querySelectorAll('img,picture,svg,canvas,video,iframe,object,embed,input,textarea,select,button,a,table,ul,ol,p,h1,h2,h3').length;
    var tall = Math.max(document.documentElement.scrollHeight, body.scrollHeight) > window.innerHeight + 8;
    return (text === 0 && parts === 0 && !tall) ? 'blank' : 'ok';
  } catch (e) {
    return 'ok';
  }
})();
""".trimIndent()
}
