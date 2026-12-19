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

  // The app removes the loading note once it has started, so a failure after that used to leave an empty page (seen on
  // iOS 27.2.1, WasmGC and all, cause unknown). Everything is drawn through WebGL, so no draw call within DRAW_MS of the
  // start, or the context lost while the app is not reloading for it, means nothing is on screen: say so, with what the
  // page saw, for the player to screenshot and send.
  function watchFirstDraw() {
    const DRAW_MS = 8000;
    const seen = [];
    let draws = 0, shown = false;
    const note = (what) => { if (seen.length < 6) seen.push(String(what || 'unknown').slice(0, 300)); };
    addEventListener('error', e => note((e.error && e.error.stack) || e.message));
    addEventListener('unhandledrejection', e => note((e.reason && e.reason.stack) || e.reason));
    for (const gl of [self.WebGL2RenderingContext, self.WebGLRenderingContext]) {
      if (!gl) continue;
      for (const name of ['drawArrays', 'drawElements']) {
        const real = gl.prototype[name];
        gl.prototype[name] = function (...args) { draws++; return real.apply(this, args); };
      }
    }
    const getContext = HTMLCanvasElement.prototype.getContext;
    HTMLCanvasElement.prototype.getContext = function (type, ...rest) {
      const context = getContext.call(this, type, ...rest);
      if (/webgl/.test(type) && !context) note(type + ': no context');
      if (/webgl/.test(type) && context && !this.daybookWatched) {
        this.daybookWatched = true;
        // Main.kt reloads on a lost context unless it did so within 10 s; still here after that, the page is dead.
        this.addEventListener('webglcontextlost', () => { note('WebGL context lost'); setTimeout(() => problem(), 3000); });
      }
      return context;
    };
    const glInfo = () => {
      try {
        const gl = getContext.call(document.createElement('canvas'), 'webgl2');
        if (!gl) return 'WebGL2: none';
        const ext = gl.getExtension('WEBGL_debug_renderer_info');
        return 'WebGL2: ' + (ext ? gl.getParameter(ext.UNMASKED_RENDERER_WEBGL) : gl.getParameter(gl.RENDERER)) +
          ', max texture ' + gl.getParameter(gl.MAX_TEXTURE_SIZE);
      } catch (e) { return 'WebGL2: ' + e; }
    };
    const problem = () => {
      if (shown) return;
      shown = true;
      const box = document.createElement('div');
      Object.assign(box.style, {
        position: 'fixed', inset: '0', zIndex: '10', overflow: 'auto', background: 'var(--bg)', color: 'var(--fg)',
        padding: 'calc(env(safe-area-inset-top, 0px) + 32px) 24px 32px', boxSizing: 'border-box',
        font: '15px -apple-system, system-ui, sans-serif', lineHeight: '1.4', userSelect: 'text', webkitUserSelect: 'text',
      });
      const add = (tag, text, style) => {
        const el = document.createElement(tag);
        el.textContent = text;
        Object.assign(el.style, { margin: '0 0 12px', maxWidth: '32rem' }, style || {});
        box.appendChild(el);
        return el;
      };
      add('p', "Daybook started but couldn't draw the screen", { fontWeight: '600', fontSize: '17px' });
      add('p', 'Please take a screenshot of this page and send it to whoever gave you the link, or post it at ' +
        'github.com/joebywan/daybook/issues, so it can be fixed. Reloading may help in the meantime.');
      const reload = add('button', 'Reload', { font: 'inherit', padding: '8px 20px', marginBottom: '20px' });
      reload.onclick = () => location.reload();
      add('pre', [
        navigator.userAgent,
        'Screen ' + screen.width + 'x' + screen.height + ' @' + devicePixelRatio + ', window ' + innerWidth + 'x' + innerHeight,
        glInfo(),
        'Draw calls: ' + draws,
        ...(seen.length ? seen : ['No errors caught']),
      ].join('\n'), { font: '12px ui-monospace, Menlo, monospace', whiteSpace: 'pre-wrap', wordBreak: 'break-word' });
      document.body.appendChild(box);
    };
    // The app's start is the loading note going away.
    new MutationObserver((_, watcher) => {
      if (document.getElementById('loading')) return;
      watcher.disconnect();
      setTimeout(() => { if (draws === 0) problem(); }, DRAW_MS);
    }).observe(document.body, { childList: true });
  }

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
  watchFirstDraw();

  const app = document.createElement('script');
  app.src = 'daybook.js';
  app.async = false;
  app.onerror = () => explain([
    "Daybook couldn't load",
    'Check your connection and reload the page.',
  ]);
  document.body.appendChild(app);
})();
