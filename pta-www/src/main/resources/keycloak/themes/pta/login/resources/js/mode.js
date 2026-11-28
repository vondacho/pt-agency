// Daylight or night on the sign-in pages. The participant's choice lives in the app's storage (another origin), so the
// app passes it on the sign-in URL (?pta_mode=light|dark); it is kept for the next pages of the sign-in (a failed
// attempt posts to another URL). Without it, the system's preference applies (see pta.css).
(function () {
  try {
    var mode = new URLSearchParams(window.location.search).get('pta_mode');
    if (mode === 'light' || mode === 'dark') sessionStorage.setItem('pta-mode', mode);
    else mode = sessionStorage.getItem('pta-mode');
    if (mode === 'light' || mode === 'dark') document.documentElement.setAttribute('data-theme', mode);
  } catch (e) {
    // storage unavailable: the system's preference applies
  }
})();
