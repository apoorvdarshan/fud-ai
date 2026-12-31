// Hands the result of an OpenRouter, Hugging Face or COROS sign-in to the app. The one-time code
// only works together with a secret that never leaves the phone. It goes into the app's link
// and nowhere else: not into the page's HTML, a request, or storage.
(function () {
  "use strict";
  var provider = /^\/ai-sign-in\/(openrouter|huggingface|coros)$/.exec(location.pathname);
  if (!provider) return;

  var given = new URLSearchParams(location.search);
  var values = ["code", "state", "error"].filter(function (name) {
    var value = given.get(name);
    return value && value.length <= 2048;
  });
  var link = "fudai://ai-sign-in/" + provider[1];
  if (values.length) {
    link += "?" + values.map(function (name) {
      return name + "=" + encodeURIComponent(given.get(name));
    }).join("&");
  }
  // Take the code out of the address bar and the browser history.
  history.replaceState(null, "", location.pathname);

  if (values.indexOf("code") === -1) {
    document.getElementById("title").textContent = "Sign-in not finished";
    document.getElementById("message").textContent = "Nothing was saved. Return to Fud AI to try again.";
  }
  document.getElementById("open").href = link;
  // Works by itself on iPhone. Some Android browsers wait for a tap on the button.
  setTimeout(function () { location.href = link; }, 100);
})();
