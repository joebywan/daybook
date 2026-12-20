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
  // iPadOS 27.2, WasmGC and WebGL2 both there, no error, no draw call; cause unknown). Everything is drawn through WebGL,
  // so no draw call within DRAW_MS of the start, or the context lost while the app is not reloading for it, means nothing
  // is on screen: say so, with everything the page saw, for the player to screenshot or copy and send. A round trip to
  // a player takes an hour, so this dumps far more than seems needed. An uncaught error after the start opens it too
  // (an iPad on 27.2 drew the welcome, then went white or broke after Start). `?diag` keeps a Diagnostics button on
  // screen to open it at any moment, and keeps counting for the whole visit.
  function watchFirstDraw() {
    const DRAW_MS = 8000;
    const diag = /[?&]diag\b/.test(location.search);
    const t0 = performance.now();
    const ms = () => Math.round(performance.now() - t0);
    const seen = [], logs = [], counts = {}, marks = {}, hooks = [];
    const hook = (obj, name, fn) => { hooks.push([obj, name, obj[name]]); obj[name] = fn; };
    let draws = 0, frames = 0, lastDraw = 0, lastFrame = 0, shown = false, started = false, failed = '';
    // The first few and the latest: a failure after a long visit is at the end.
    const keep = (list, item) => { if (list.length >= 30) list.splice(8, 1); list.push(item); };
    let loads = 0;
    try { loads = +(sessionStorage.getItem('daybook_loads') || 0) + 1; sessionStorage.setItem('daybook_loads', loads); } catch (e) {}
    const fail = (why) => { if (failed || diag) return; failed = why; setTimeout(() => problem(), 1500); };
    const clip = (x, n) => { try { return String(x).slice(0, n || 400); } catch (e) { return '?'; } };
    const note = (what) => keep(seen, ms() + 'ms ' + clip(what || 'unknown', 6000));
    const mark = (name) => { if (!(name in marks)) marks[name] = ms(); };
    addEventListener('error', e => {
      note('error: ' + ((e.error && e.error.stack) || e.message || (e.target && e.target.src ? 'failed to load ' + e.target.src : 'unknown')));
      if (started && e.target === self) fail('error');
    }, true);
    addEventListener('unhandledrejection', e => {
      note('rejection: ' + ((e.reason && e.reason.stack) || e.reason));
      if (started) fail('rejection');
    });
    // Kotlin prints an exception a coroutine swallowed through console.error: no error event ever sees it.
    // Kept for the whole visit (cheap: nothing draws through it).
    for (const level of ['error', 'warn', 'log', 'info', 'debug']) {
      const real = console[level];
      if (!real) continue;
      console[level] = function (...args) {
        const text = clip(args.map(a => (a && a.stack) || a).join(' '), 3000);
        keep(logs, ms() + 'ms ' + level + ': ' + text);
        if (started && level === 'error' && /exception|error/i.test(text)) fail('console');
        return real.apply(this, args);
      };
    }
    // The page's frames, counted by a loop of our own. Never wrap requestAnimationFrame: the app's coroutine dispatcher
    // and frame clock run through it, and with it wrapped WebKit hit "Fatal exception in coroutines machinery" (CI's
    // parity pages, and the iPad).
    let counting = true;
    const tick = () => { if (!frames++) mark('first frame'); lastFrame = ms(); if (counting || diag) requestAnimationFrame(tick); };
    requestAnimationFrame(tick);
    for (const ev of ['resize', 'pageshow', 'pagehide', 'visibilitychange', 'focus', 'blur', 'orientationchange']) {
      addEventListener(ev, () => { counts['event ' + ev] = (counts['event ' + ev] || 0) + 1; }, true);
    }
    const count = (name) => { counts[name] = (counts[name] || 0) + 1; };
    const glErrors = [], glCalls = [];
    // Every GL call in order, its arguments and what a query returned, until 300: where Skia's start-up goes another way.
    const brief = (v) => typeof v === 'number' ? (v > 255 ? '0x' + v.toString(16) : String(v)) :
      typeof v === 'string' ? JSON.stringify(v.length > 40 ? v.slice(0, 40) + '…' : v) :
      v == null ? String(v) : typeof v === 'boolean' ? (v ? 'T' : 'F') :
      ArrayBuffer.isView(v) ? (v.constructor.name.replace('Array', '') + '[' + v.length + ']') : (v.constructor && v.constructor.name) || typeof v;
    for (const gl of [self.WebGL2RenderingContext, self.WebGLRenderingContext]) {
      if (!gl) continue;
      const P = gl.prototype;
      const wrap = (name, after) => {
        const real = P[name];
        if (!real) return;
        hook(P, name, function (...args) {
          count(name);
          const out = real.apply(this, args);
          if (glCalls.length < 300) glCalls.push(name + '(' + args.map(brief).join(',') + ')' + (/^(get|is|check|create)/.test(name) ? '=' + brief(out) : ''));
          if (after) try { after.call(this, out, args); } catch (e) {}
          return out;
        });
      };
      for (const name of ['drawArrays', 'drawElements', 'drawArraysInstanced', 'drawElementsInstanced', 'drawRangeElements']) {
        wrap(name, () => { if (!draws++) mark('first draw'); lastDraw = ms(); });
      }
      for (const name of ['clear', 'flush', 'finish', 'viewport', 'bindFramebuffer', 'useProgram', 'texImage2D',
        'texSubImage2D', 'texStorage2D', 'createTexture', 'createFramebuffer', 'readPixels', 'blitFramebuffer']) wrap(name);
      wrap('compileShader', function (_, [sh]) {
        if (!this.getShaderParameter(sh, this.COMPILE_STATUS) && !this.isContextLost()) {
          count('shader failed');
          note('shader compile failed: ' + this.getShaderInfoLog(sh) + ' | source: ' +
            clip((this.getShaderSource(sh) || '').replace(/\s+/g, ' '), 300));
        }
      });
      wrap('linkProgram', function (_, [pr]) {
        if (!this.getProgramParameter(pr, this.LINK_STATUS) && !this.isContextLost()) {
          count('link failed');
          note('program link failed: ' + this.getProgramInfoLog(pr));
        }
      });
      wrap('checkFramebufferStatus', function (st) {
        if (st !== this.FRAMEBUFFER_COMPLETE) { count('framebuffer incomplete'); note('framebuffer status 0x' + st.toString(16)); }
      });
      wrap('getError', function (err) { if (err && glErrors.length < 8) glErrors.push(ms() + 'ms 0x' + err.toString(16)); });
      for (const name of Object.getOwnPropertyNames(P)) {
        const d = Object.getOwnPropertyDescriptor(P, name);
        if (d && typeof d.value === 'function' && name !== 'constructor' && !hooks.some(h => h[0] === P && h[1] === name)) wrap(name);
      }
    }
    const contexts = [];
    const getContext = HTMLCanvasElement.prototype.getContext;
    HTMLCanvasElement.prototype.getContext = function (type, ...rest) {
      const context = getContext.call(this, type, ...rest);
      if (!/webgl/.test(type)) return context;
      count('getContext ' + type + (context ? '' : ' refused'));
      if (!context) note(type + ': no context, asked ' + clip(JSON.stringify(rest[0] || {}), 200));
      if (context && !this.daybookWatched) {
        this.daybookWatched = true;
        mark('context ' + type);
        if (contexts.length < 4) contexts.push({ canvas: this, type, context, asked: rest[0] });
        this.addEventListener('webglcontextcreationerror', e => note('context creation error: ' + e.statusMessage));
        this.addEventListener('webglcontextrestored', () => note('WebGL context restored'));
        // Main.kt reloads on a lost context unless it did so within 10 s; still here after that, the page is dead.
        this.addEventListener('webglcontextlost', () => { note('WebGL context lost'); mark('context lost'); setTimeout(() => problem(), 3000); });
      }
      return context;
    };
    const glInfo = () => {
      const out = [];
      for (const type of ['webgl2', 'webgl']) {
        try {
          const gl = getContext.call(document.createElement('canvas'), type);
          if (!gl) { out.push(type + ': none'); continue; }
          const ext = gl.getExtension('WEBGL_debug_renderer_info');
          const p = (k) => { try { const v = gl.getParameter(k); return v && v.length !== undefined && typeof v !== 'string' ? Array.from(v).join('x') : v; } catch (e) { return '?'; } };
          out.push(type + ': ' + (ext ? p(ext.UNMASKED_VENDOR_WEBGL) + ' / ' + p(ext.UNMASKED_RENDERER_WEBGL) : p(gl.RENDERER)) +
            ' | ' + p(gl.VERSION) + ' | ' + p(gl.SHADING_LANGUAGE_VERSION));
          if (type === 'webgl2') {
            out.push('  max texture ' + p(gl.MAX_TEXTURE_SIZE) + ', renderbuffer ' + p(gl.MAX_RENDERBUFFER_SIZE) +
              ', viewport ' + p(gl.MAX_VIEWPORT_DIMS) + ', samples ' + p(gl.MAX_SAMPLES) + ', attribs ' +
              p(gl.MAX_VERTEX_ATTRIBS) + ', tex units ' + p(gl.MAX_TEXTURE_IMAGE_UNITS) + ', frag uniforms ' +
              p(gl.MAX_FRAGMENT_UNIFORM_VECTORS));
            const exts = gl.getSupportedExtensions() || [];
            out.push('  extensions (' + exts.length + '): ' + exts.map(e => e.replace(/^(WEBGL|EXT|OES|KHR)_/, '')).join(' '));
          }
          const lose = gl.getExtension('WEBGL_lose_context');
          if (lose) lose.loseContext();
        } catch (e) { out.push(type + ': ' + e); }
      }
      return out;
    };
    const wasmInfo = () => {
      const v = (bytes) => { try { return WebAssembly.validate(new Uint8Array(bytes)) ? 'y' : 'n'; } catch (e) { return 'err'; } };
      const head = [0, 97, 115, 109, 1, 0, 0, 0];
      return 'Wasm: gc y, JSTag ' + (WebAssembly.JSTag ? 'y' : 'n') + ', Tag ' + (WebAssembly.Tag ? 'y' : 'n') +
        ', Exception ' + (WebAssembly.Exception ? 'y' : 'n') + ', Suspending ' + (WebAssembly.Suspending ? 'y' : 'n') +
        ', simd ' + v([...head, 1, 5, 1, 96, 0, 1, 123]) + // (func (result v128))
        ', threads/SAB ' + (typeof SharedArrayBuffer) + ', streaming ' + (typeof WebAssembly.instantiateStreaming);
    };
    const pageInfo = () => {
      const out = [];
      const nav = navigator, vv = self.visualViewport;
      out.push('Platform ' + nav.platform + ', vendor ' + nav.vendor + ', touch ' + nav.maxTouchPoints + ', cores ' +
        nav.hardwareConcurrency + ', memory ' + (nav.deviceMemory || '?') + ', lang ' + nav.language + ', online ' + nav.onLine);
      out.push('Screen ' + screen.width + 'x' + screen.height + ' @' + devicePixelRatio + ', window ' + innerWidth + 'x' +
        innerHeight + ', outer ' + outerWidth + 'x' + outerHeight + (vv ? ', visual ' + Math.round(vv.width) + 'x' +
        Math.round(vv.height) + ' scale ' + vv.scale : '') + ', orientation ' + ((screen.orientation || {}).type || self.orientation));
      const mq = (q) => matchMedia(q).matches ? 'y' : 'n';
      out.push('Dark ' + mq('(prefers-color-scheme: dark)') + ', reduced motion ' + mq('(prefers-reduced-motion: reduce)') +
        ', standalone ' + mq('(display-mode: standalone)') + ', contrast ' + mq('(prefers-contrast: more)') +
        ', hover ' + mq('(hover: hover)') + ', visible ' + document.visibilityState + ', focus ' + document.hasFocus());
      out.push('Secure ' + isSecureContext + ', isolated ' + self.crossOriginIsolated + ', cookies ' + nav.cookieEnabled +
        ', html ' + clip(JSON.stringify(Object.assign({}, document.documentElement.dataset)), 120));
      let store = 'local ';
      try { localStorage.setItem('daybook_probe', '1'); localStorage.removeItem('daybook_probe'); store += 'ok, ' + localStorage.length + ' keys'; } catch (e) { store += clip(e, 80); }
      try { store += ', session ' + (sessionStorage.getItem('daybook_gl_reload') ? 'gl reload at ' + sessionStorage.getItem('daybook_gl_reload') : 'ok'); } catch (e) { store += ', session ' + clip(e, 80); }
      store += ', indexedDB ' + (typeof indexedDB) + ', sw ' + (nav.serviceWorker ? (nav.serviceWorker.controller ? 'controlling ' + nav.serviceWorker.controller.state : 'not controlling') : 'none');
      out.push('Storage ' + store);
      try {
        const crashes = JSON.parse(localStorage.getItem('daybook_crashes') || '[]');
        for (const c of crashes.slice(-3)) out.push('Earlier crash ' + new Date(c.at).toISOString() + ' ' + c.puzzle + ': ' + clip(c.trace, 3000));
      } catch (e) {}
      const t = performance.getEntriesByType('navigation')[0];
      if (t) out.push('Load: ' + t.type + ', response ' + Math.round(t.responseEnd) + 'ms, dom ' + Math.round(t.domContentLoadedEventEnd) +
        'ms, loaded ' + Math.round(t.loadEventEnd) + 'ms, now ' + Math.round(performance.now()) + 'ms');
      for (const r of performance.getEntriesByType('resource')) {
        if (!/\.(wasm|m?js|ttf)$/.test(r.name)) continue;
        out.push('  ' + r.name.split('/').pop() + ' ' + Math.round(r.duration) + 'ms, ' + Math.round((r.transferSize || 0) / 1024) +
          '/' + Math.round((r.decodedBodySize || 0) / 1024) + 'KB' + (r.responseStatus ? ', ' + r.responseStatus : '') +
          (r.workerStart ? ', via sw' : ''));
      }
      if (document.fonts) out.push('Fonts ' + document.fonts.status + ', ' + document.fonts.size + ' faces');
      const app = document.getElementById('app');
      const rect = (el) => { const r = el.getBoundingClientRect(); return Math.round(r.x) + ',' + Math.round(r.y) + ' ' + Math.round(r.width) + 'x' + Math.round(r.height); };
      if (app) {
        const cs = getComputedStyle(app);
        out.push('#app ' + rect(app) + ', display ' + cs.display + ', visibility ' + cs.visibility + ', opacity ' + cs.opacity +
          ', children ' + Array.from(app.children).map(c => c.tagName.toLowerCase() + (c.shadowRoot ? '(shadow)' : '')).join(' '));
      }
      const canvases = [...document.querySelectorAll('canvas')];
      for (const c of [...document.querySelectorAll('*')]) if (c.shadowRoot) canvases.push(...c.shadowRoot.querySelectorAll('canvas'));
      out.push('Canvases in page: ' + canvases.length);
      const at = document.elementFromPoint(innerWidth / 2, innerHeight / 2);
      out.push('At the centre: ' + (at ? at.tagName.toLowerCase() + (at.id ? '#' + at.id : '') : 'nothing'));
      return out;
    };
    const contextInfo = () => contexts.map(({ canvas: c, type, context: gl, asked }) => {
      let s = 'App canvas ' + type + ' ' + c.width + 'x' + c.height + ', shown ' + c.clientWidth + 'x' + c.clientHeight +
        (c.isConnected ? '' : ', not in page') + ', buffer ' + gl.drawingBufferWidth + 'x' + gl.drawingBufferHeight +
        (gl.isContextLost() ? ', LOST' : '') + ', display ' + getComputedStyle(c).display + ', visibility ' +
        getComputedStyle(c).visibility;
      try { s += '\n  asked ' + JSON.stringify(asked || {}) + '\n  got ' + JSON.stringify(gl.getContextAttributes()); } catch (e) {}
      try {
        const err = gl.getError();
        if (err) s += '\n  getError now 0x' + err.toString(16);
      } catch (e) {}
      return s;
    });
    const report = () => {
      const lines = [];
      const add = (...xs) => { for (const x of xs) try { lines.push(...[].concat(typeof x === 'function' ? x() : x)); } catch (e) { lines.push('(' + e + ')'); } };
      add(new Date().toISOString() + ' ' + location.href, navigator.userAgent, pageInfo, wasmInfo, glInfo, contextInfo);
      add('Draw calls ' + draws + ', page frames ' + frames + ', last draw ' + lastDraw + 'ms, last frame ' + lastFrame + 'ms, now ' +
        ms() + 'ms' + (started && !diag ? ' (counting stops 8 s after the start)' : '') + ', loads in this tab ' + loads +
        (failed ? ', opened by ' + failed : ''), 'Timeline ' + JSON.stringify(marks));
      // What the app itself got to (Main.kt, WebApp.kt, WithSymbolFonts), in ms from this page's start like the Timeline.
      add(() => {
        const rel = (t) => Math.round(t - t0);
        const m = self.daybookMarks || {}, b = self.daybookBeats || {};
        const marks = Object.keys(m).sort((x, y) => m[x] - m[y]).map(k => k + ' ' + rel(m[k]));
        const beats = Object.keys(b).map(k => k + ' ' + b[k].n + ' (last ' + rel(b[k].last) + 'ms)');
        return ['App reached: ' + (marks.length ? marks.join(', ') : 'nothing'),
          'App heartbeats: ' + (beats.length ? beats.join(', ') : 'none') + ' (timer each second; frame for the first 120 frames; draw each time Compose draws the app)'];
      });
      add('Counts ' + JSON.stringify(counts));
      if (glErrors.length) add('GL errors ' + glErrors.join(', '));
      add('GL calls (first 300): ' + (glCalls.length ? glCalls.join(' ') : 'none'));
      add(seen.length ? ['Errors:', ...seen] : 'No errors caught');
      add(logs.length ? ['Console:', ...logs] : 'Console empty');
      return lines.join('\n');
    };
    const problem = () => {
      if (shown) return;
      shown = true;
      const text = report();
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
      add('p', failed ? 'Daybook hit a problem' : draws ? 'Daybook diagnostics' : "Daybook started but couldn't draw the screen",
        { fontWeight: '600', fontSize: '17px' });
      const endpoint = self.daybookStats; // set by the app's main (Main.kt), so only once the app has started
      add('p', (endpoint ? 'Please tap Send to developer, which sends the details below and nothing else. Or tap Copy ' +
        'details and paste them' : 'Please tap Copy details and paste them') + ', or take screenshots of this whole page ' +
        '(it scrolls), and send them to whoever gave you the link, or post at github.com/joebywan/daybook/issues, so it ' +
        'can be fixed. Reloading may help in the meantime.');
      const row = add('div', '', { display: 'flex', flexWrap: 'wrap', gap: '12px', marginBottom: '20px' });
      const button = (label, onclick) => {
        const b = document.createElement('button');
        b.textContent = label;
        Object.assign(b.style, { font: 'inherit', padding: '8px 20px' });
        b.onclick = onclick;
        row.appendChild(b);
        return b;
      };
      button('Reload', () => location.reload());
      if (diag || failed) button('Close', () => { box.remove(); shown = false; });
      // The same receiver as the puzzle stats (stats/apps-script/Code.gs), as a report it already takes: no plays, the
      // details as error rows, a throwaway install id. Sent only on this tap, never on its own.
      if (endpoint) {
        const send = button('Send to developer', () => {
          send.disabled = true;
          send.textContent = 'Sending…';
          const at = new Date().toISOString().replace(/\.\d+Z$/, 'Z');
          const chunks = [];
          for (let i = 0; i < text.length && chunks.length < 5; i += 7900) chunks.push(text.slice(i, i + 7900));
          const mq = (q) => matchMedia(q).matches;
          const lang = /^[A-Za-z]{2,3}([-_][A-Za-z0-9]{1,8})*$/.test(navigator.language || '') ? navigator.language.slice(0, 35) : 'en';
          const id = self.crypto && crypto.randomUUID ? crypto.randomUUID() : '00000000-0000-4000-8000-000000000000';
          const report = {
            schema: 1, install: id, app: self.daybookVersion || '0.0.0', platform: 'web', store: 'web',
            send: {
              language: lang, screen: innerWidth < 600 ? 'phone' : innerWidth < 900 ? 'tablet' : 'wide',
              look: document.documentElement.dataset.look === 'classic' ? 'classic' : 'arcade',
              dark: mq('(prefers-color-scheme: dark)'), reducedMotion: mq('(prefers-reduced-motion: reduce)'),
              fontScale: '1.0', reminder: false, streak: 0, levels: 0, trainingPassed: 0,
            },
            plays: [], ui: [],
            errors: chunks.map((c, i) => ({ at, puzzle: '', trace: 'diagnostics ' + id.slice(0, 8) + ' part ' + (i + 1) + '/' + chunks.length + '\n' + c })),
          };
          fetch(endpoint, { method: 'POST', mode: 'no-cors', headers: { 'Content-Type': 'text/plain' }, body: JSON.stringify(report) })
            .then(() => { send.textContent = 'Sent, thank you'; },
              () => { send.disabled = false; send.textContent = "Couldn't send: try again"; });
        });
      }
      const copy = button('Copy details', () => {
        const done = () => { copy.textContent = 'Copied'; };
        const fallback = () => {
          const range = document.createRange();
          range.selectNodeContents(pre);
          const sel = getSelection();
          sel.removeAllRanges();
          sel.addRange(range);
          try { document.execCommand('copy'); done(); } catch (e) { copy.textContent = 'Selected: copy it'; }
        };
        if (navigator.clipboard) navigator.clipboard.writeText(text).then(done, fallback); else fallback();
      });
      const pre = add('pre', text, { font: '11px ui-monospace, Menlo, monospace', whiteSpace: 'pre-wrap', wordBreak: 'break-word', maxWidth: 'none' });
      document.body.appendChild(box);
    };
    // The app's start is the loading note going away.
    new MutationObserver((_, watcher) => {
      if (document.getElementById('loading')) return;
      watcher.disconnect();
      mark('started');
      started = true;
      setTimeout(() => {
        if (draws === 0) problem();
        else if (!diag) { counting = false; for (const [obj, name, real] of hooks.reverse()) obj[name] = real; } // drawing: stop counting
      }, DRAW_MS);
    }).observe(document.body, { childList: true });
    if (diag) {
      const open = document.createElement('button');
      open.textContent = 'Diagnostics';
      Object.assign(open.style, {
        position: 'fixed', left: '8px', bottom: 'calc(env(safe-area-inset-bottom, 0px) + 8px)', zIndex: '11',
        font: '12px -apple-system, system-ui, sans-serif', padding: '6px 10px', opacity: '0.85',
      });
      open.onclick = () => problem();
      document.body.appendChild(open);
    }
    // Never started at all, with no error to say why: show what there is.
    setTimeout(() => { if (document.getElementById('loading') && !document.querySelector('#loading p')) problem(); }, 60000);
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
  // Not on the parity harness's `?dump` pages: it prints a year of boards through console.log and blocks for minutes,
  // and a player never opens one.
  if (!/[?&]dump\b/.test(location.search)) watchFirstDraw();

  const app = document.createElement('script');
  app.src = 'daybook.js';
  app.async = false;
  app.onerror = () => explain([
    "Daybook couldn't load",
    'Check your connection and reload the page.',
  ]);
  document.body.appendChild(app);
})();
