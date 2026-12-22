package com.omni.browser.browser

/**
 * Document-start shim that makes the WebView look like a normal Chrome for
 * Android to bot checks.
 *
 * reCAPTCHA, Cloudflare Turnstile and hCaptcha read a handful of browser
 * properties before they draw their challenge. A plain WebView is missing
 * `window.chrome`, reports an empty `navigator.plugins` list and has no
 * `navigator.userAgentData`, so the challenge fails or loops forever. The shim
 * only fills in what a real Chrome already has - it never fakes a solved
 * captcha, the user still has to tick the box.
 */
object StealthScript {

    val SCRIPT = """
(function () {
  try {
    if (window.__omniShim) return;
    window.__omniShim = true;

    if (!window.chrome) window.chrome = {};
    if (!window.chrome.runtime) window.chrome.runtime = {};
    if (!window.chrome.app) {
      window.chrome.app = {
        isInstalled: false,
        InstallState: { DISABLED: 'disabled', INSTALLED: 'installed', NOT_INSTALLED: 'not_installed' },
        RunningState: { CANNOT_RUN: 'cannot_run', READY_TO_RUN: 'ready_to_run', RUNNING: 'running' },
        getDetails: function () { return null; },
        getIsInstalled: function () { return false; }
      };
    }
    if (!window.chrome.csi) window.chrome.csi = function () { return {}; };
    if (!window.chrome.loadTimes) window.chrome.loadTimes = function () { return {}; };

    var nav = navigator;
    function define(name, value) {
      try {
        Object.defineProperty(nav, name, { configurable: true, get: function () { return value; } });
      } catch (e) { }
    }

    define('vendor', 'Google Inc.');
    define('webdriver', undefined);
    if (!nav.languages || nav.languages.length === 0) define('languages', ['th-TH', 'th', 'en-US', 'en']);
    if (nav.hardwareConcurrency === undefined) define('hardwareConcurrency', 8);
    if (nav.deviceMemory === undefined) define('deviceMemory', 4);
    if (nav.maxTouchPoints === undefined) define('maxTouchPoints', 5);

    if (!nav.plugins || nav.plugins.length === 0) {
      define('plugins', [
        { name: 'PDF Viewer', filename: 'internal-pdf-viewer', description: 'Portable Document Format', length: 1 },
        { name: 'Chrome PDF Viewer', filename: 'internal-pdf-viewer', description: 'Portable Document Format', length: 1 },
        { name: 'Chromium PDF Viewer', filename: 'internal-pdf-viewer', description: 'Portable Document Format', length: 1 }
      ]);
      define('mimeTypes', [{ type: 'application/pdf', suffixes: 'pdf', description: 'Portable Document Format' }]);
    }

    if (!nav.userAgentData) {
      define('userAgentData', {
        brands: [
          { brand: 'Google Chrome', version: '125' },
          { brand: 'Chromium', version: '125' },
          { brand: 'Not.A/Brand', version: '24' }
        ],
        mobile: true,
        platform: 'Android',
        getHighEntropyValues: function () {
          return Promise.resolve({
            architecture: '',
            bitness: '64',
            brands: [
              { brand: 'Google Chrome', version: '125' },
              { brand: 'Chromium', version: '125' },
              { brand: 'Not.A/Brand', version: '24' }
            ],
            fullVersionList: [
              { brand: 'Google Chrome', version: '125.0.0.0' },
              { brand: 'Chromium', version: '125.0.0.0' },
              { brand: 'Not.A/Brand', version: '24.0.0.0' }
            ],
            mobile: true,
            model: 'Pixel 7',
            platform: 'Android',
            platformVersion: '13.0.0',
            uaFullVersion: '125.0.0.0'
          });
        },
        toJSON: function () {
          return { brands: this.brands, mobile: true, platform: 'Android' };
        }
      });
    }

    if (!window.Notification) {
      window.Notification = function () { };
      window.Notification.permission = 'default';
      window.Notification.requestPermission = function () { return Promise.resolve('default'); };
    }

    try {
      var originalQuery = navigator.permissions && navigator.permissions.query
        ? navigator.permissions.query.bind(navigator.permissions)
        : null;
      if (originalQuery && !navigator.permissions.__omniPatched) {
        navigator.permissions.__omniPatched = true;
        navigator.permissions.query = function (descriptor) {
          if (descriptor && descriptor.name === 'notifications') {
            return Promise.resolve({ state: 'prompt', onchange: null });
          }
          return originalQuery(descriptor);
        };
      }
    } catch (e) { }
  } catch (e) { }
})();
"""
}
