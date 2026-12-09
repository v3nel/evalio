// Applique le thème avant le premier rendu (évite un flash clair en mode sombre).
// Fichier externe plutôt qu'un script inline : compatible avec une CSP sans 'unsafe-inline'.
;(function () {
  try {
    var stored = localStorage.getItem('theme')
    var dark =
      stored === 'dark' ||
      (stored !== 'light' && window.matchMedia('(prefers-color-scheme: dark)').matches)
    document.documentElement.classList.toggle('dark', dark)
  } catch (e) {
    // Stockage indisponible (navigation privée stricte) : thème clair par défaut.
  }
})()
