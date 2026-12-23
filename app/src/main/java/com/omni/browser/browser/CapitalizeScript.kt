package com.omni.browser.browser

/**
 * 9.0: capitalises the first letter of every word on a page: its articles, novels,
 * comments and menus.
 *
 * It is a CSS rule (`text-transform: capitalize`), so the page's text itself is not
 * changed: copying still gives the words as the page wrote them. Text the page loads
 * later (an infinite feed, the next chapter) is capitalised as it arrives, because the
 * rule covers the whole document. Code, preformatted text and form fields keep the text
 * as written.
 */
object CapitalizeScript {

    private const val STYLE_ID = "omni-capitalize-style"
    private const val CLASS = "omni-capitalize"

    private const val CSS =
        "html.$CLASS body *:not(script):not(style):not(noscript):not(code):not(pre):not(kbd):" +
            "not(samp):not(textarea):not(input):not(select){text-transform:capitalize !important}"

    /** Turns the capitals on for this page. Safe to run again. */
    fun enable(): String = """
(function () {
  try {
    var root = document.documentElement;
    if (!root) { return; }
    var style = document.getElementById('$STYLE_ID');
    if (!style) {
      style = document.createElement('style');
      style.id = '$STYLE_ID';
      (document.head || root).appendChild(style);
    }
    style.textContent = "$CSS";
    root.classList.add('$CLASS');
  } catch (e) { }
})();
"""

    /** Turns the capitals off again, so the page shows its own text. */
    fun disable(): String = """
(function () {
  try {
    var style = document.getElementById('$STYLE_ID');
    if (style) { style.textContent = ''; }
    if (document.documentElement) { document.documentElement.classList.remove('$CLASS'); }
  } catch (e) { }
})();
"""

    fun script(on: Boolean): String = if (on) enable() else disable()
}
