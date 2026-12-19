// Starts the app, or says plainly why it cannot. Kotlin/Wasm needs WasmGC (Safari 18.2, Chrome 119, Firefox 120);
// without it, or with WebAssembly turned off (iOS Lockdown Mode), the page used to sit on its loading note for ever.
// A file of its own, not an inline script, so the page's CSP hashes do not change.
(() => {
  const apple = /iPhone|iPad|iPod/.test(navigator.userAgent) ||
    (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1); // an iPad asking for the desktop site
  const explain = lines => {
    const note = document.getElementById('loading');
    if (!note) return; // the app is already up: not ours to cover
    const span = note.querySelector('span');
    if (span) { span.textContent = lines[0]; span.style.fontWeight = '600'; }
    for (const line of lines.slice(1)) {
      const p = document.createElement('p');
      p.textContent = line;
      p.style.margin = '0';
      p.style.maxWidth = '22rem';
      p.style.padding = '0 24px';
      p.style.textAlign = 'center';
      p.style.lineHeight = '1.4';
      note.appendChild(p);
    }
  };
  const unsupported = () => explain(apple ? [
    "Daybook can't run in this browser",
    'It needs iOS or iPadOS 18.2 or later. Update in Settings › General › Software Update.',
    'Already up to date? Lockdown Mode blocks what Daybook needs. To allow this site, tap the page menu ' +
      'beside the address, then Website Settings, and turn Lockdown Mode off.',
  ] : [
    "Daybook can't run in this browser",
    'It needs a recent browser: Chrome or Edge 119, Firefox 120 or Safari 18.2, or newer.',
    'If yours is up to date, a setting or extension may be blocking WebAssembly for this site.',
  ]);

  // (module (type (struct (field i8)))): valid only where WasmGC is.
  const gc = new Uint8Array([0, 97, 115, 109, 1, 0, 0, 0, 1, 5, 1, 95, 1, 120, 0]);
  let ok = false;
  try { ok = typeof WebAssembly === 'object' && WebAssembly.validate(gc); } catch (e) {}
  if (!ok) { unsupported(); return; }

  // Supported on paper but refused anyway (a missing feature the check does not cover).
  addEventListener('unhandledrejection', e => {
    const r = e.reason;
    if (r instanceof WebAssembly.CompileError || r instanceof WebAssembly.LinkError) unsupported();
  });
  const app = document.createElement('script');
  app.src = 'daybook.js';
  app.async = false;
  app.onerror = () => explain([
    "Daybook couldn't load",
    'Check your connection and reload the page.',
  ]);
  document.body.appendChild(app);
})();
