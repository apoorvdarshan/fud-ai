// Shows the invite code from the part of the link after #. Browsers keep that part to
// themselves, and this page doesn't send or store it either.
(function () {
  "use strict";
  var byId = function (id) { return document.getElementById(id); };

  function readCode() {
    var text = location.hash.slice(1);
    try { text = decodeURIComponent(text); } catch (error) { return null; }
    var code = text.replace(/[\s-]/g, "").toUpperCase();
    // The same letters as GROUP_CODE_ALPHABET in challenge-validation.ts.
    return /^[ABCDEFGHJKMNPQRSTVWXYZ2-9]{10}$/.test(code) ? code : null;
  }

  function show() {
    var code = readCode();
    byId("invite").hidden = !code;
    byId("no-code").hidden = !!code;
    byId("copied").textContent = "";
    byId("code").textContent = code ? code.slice(0, 5) + "-" + code.slice(5) : "";
    byId("open").href = "fudai://join-challenge" + (code ? "#" + code : "");
  }

  function copied(done) {
    byId("copied").textContent = done ? "Copied." : "Couldn't copy. Press and hold the code to copy it.";
  }

  byId("copy").addEventListener("click", function () {
    if (!navigator.clipboard) return copied(false);
    navigator.clipboard.writeText(byId("code").textContent)
      .then(function () { copied(true); }, function () { copied(false); });
  });
  // A second invite link opened in the same tab only changes the part after #.
  window.addEventListener("hashchange", show);
  show();
})();
