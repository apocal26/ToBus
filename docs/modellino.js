// The app's little bus (InteractiveVehicleBadge.kt), in real 3D for the site: drag to turn, tap to greet.
// Plain WebGL, no library and no request to other sites. It draws only while it is on screen and stops by itself at rest.
// Axes: x length (front at +x), y height, z width. The proportions are the app's.
(() => {
  const canvas = document.getElementById('mezzo'), box = document.getElementById('modellino');
  const gl = canvas?.getContext('webgl', { alpha: true, antialias: true, premultipliedAlpha: true, powerPreference: 'low-power' });
  if (!gl) return; // without WebGL the page stays as it is: the box is hidden until here
  const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
  const hex = c => [c >> 16 & 255, c >> 8 & 255, c & 255].map(v => v / 255);
  const AMBER = 0xffb000, BLUE = 0x38bdf8;

  // ---- Shapes. Every vertex: position 3, normal 3, colour 3, shine, own light, lamp (1 = follows the headlights)
  const maker = () => {
    const v = [];
    const tri = (a, b, c) => v.push(...a, ...b, ...c);
    // Rounded box: points of a cube are pulled in to a smaller box, then pushed out by the radius. "bend" reshapes it (raked nose).
    const block = (x0, x1, y0, y1, z0, z1, r, colour, { shine = .35, glow = 0, lamp = 0, bend, low, split } = {}) => {
      const c = [(x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2], h = [(x1 - x0) / 2, (y1 - y0) / 2, (z1 - z0) / 2];
      r = Math.min(r, ...h) * .999;
      const n = r > .03 ? 5 : 2, up = hex(colour), down = low === undefined ? up : hex(low);
      const steps = s => { const a = []; for (let i = 0; i <= n; i++) a.push(-s + r * i / n); for (let i = n; i >= 0; i--) a.push(s - r * i / n); return a; };
      for (let ax = 0; ax < 3; ax++) for (const side of [-1, 1]) {
        const u = (ax + 1) % 3, w = (ax + 2) % 3, U = steps(h[u]), W = steps(h[w]);
        const at = (i, j) => {
          const p = []; p[ax] = side * h[ax]; p[u] = U[i]; p[w] = W[j];
          const inner = p.map((q, k) => Math.max(-h[k] + r, Math.min(h[k] - r, q)));
          let d = p.map((q, k) => q - inner[k]); const l = Math.hypot(...d) || 1; d = d.map(q => q / l);
          let q = inner.map((k, m) => k + d[m] * r + c[m]);
          const col = split !== undefined && q[1] < split ? down : up;
          if (bend) q = bend(q);
          return [...q, ...d, ...col, shine, glow, lamp];
        };
        for (let i = 0; i < U.length - 1; i++) for (let j = 0; j < W.length - 1; j++) {
          const a = at(i, j), b = at(i + 1, j), e = at(i + 1, j + 1), f = at(i, j + 1);
          if (side > 0) { tri(a, b, e); tri(a, e, f); } else { tri(a, e, b); tri(a, f, e); }
        }
      }
    };
    const wheel = (x, z, r, t, hub) => {
      const N = 22, dark = hex(0x10151f), light = hex(hub);
      const p = (a, q, zz, nz, col) => [x + Math.cos(a) * q, r + Math.sin(a) * q, zz, nz ? 0 : Math.cos(a), nz ? 0 : Math.sin(a), nz, ...col, .3, 0, 0];
      for (let i = 0; i < N; i++) {
        const a = i / N * 6.2832, b = (i + 1) / N * 6.2832;
        tri(p(a, r, z - t, 0, dark), p(b, r, z - t, 0, dark), p(b, r, z + t, 0, dark)); tri(p(a, r, z - t, 0, dark), p(b, r, z + t, 0, dark), p(a, r, z + t, 0, dark));
        for (const s of [-1, 1]) {
          tri(p(0, 0, z + s * t, s, dark), p(s > 0 ? a : b, r, z + s * t, s, dark), p(s > 0 ? b : a, r, z + s * t, s, dark));
          tri(p(0, 0, z + s * (t + .004), s, light), p(s > 0 ? a : b, r * .5, z + s * (t + .004), s, light), p(s > 0 ? b : a, r * .5, z + s * (t + .004), s, light));
        }
      }
    };
    return { v, block, wheel };
  };

  const GLASS = 0x16283f, glass = { shine: 1 };
  const windows = (m, spans, y0, y1, w, bend) => spans.forEach(([a, b]) => { for (const s of [-1, 1]) m.block(a, b, y0, y1, s > 0 ? w - .012 : -w - .008, s > 0 ? w + .008 : -w + .012, .03, GLASS, { ...glass, bend }); });
  const lights = (m, x, y, w, bend) => { for (const s of [-1, 1]) {
    m.block(x - .02, x + .016, y - .028, y + .028, s * w - .05, s * w + .05, .02, 0xfff2c8, { lamp: 1, glow: 1, bend });
    m.block(-x - .012, -x + .02, y - .02, y + .02, s * w - .04, s * w + .04, .015, 0xe03636, { glow: .75, bend }); } };

  const bus = () => {
    const m = maker(), w = .33, y0 = .12, y1 = .8;
    const bend = q => { const k = Math.max(0, (q[1] - .3) / .5), e = Math.min(1, Math.max(0, (q[0] - .5) / .3)); return [q[0] - .07 * k * e, q[1], q[2]]; };
    m.block(-.84, .84, y0, y1, -w, w, .085, 0xb9c3d3, { shine: .55, bend, split: .33, low: 0x5f6d86 });
    m.block(-.835, .846, .335, .385, -w - .006, w + .006, .02, BLUE, { shine: .5, glow: .3, bend });
    windows(m, [[.5, .69], [.0, .43], [-.45, -.07], [-.76, -.52]], .43, .69, w, bend);
    m.block(.79, .85, .42, .7, -w + .05, w - .05, .045, GLASS, { ...glass, bend }); m.block(-.85, -.8, .47, .68, -w + .09, w - .09, .04, GLASS, glass);
    m.block(.8, .853, .715, .765, -.19, .19, .015, 0x07202e, { bend }); m.block(.82, .858, .725, .755, -.15, .15, .012, BLUE, { glow: 1, bend });
    m.block(-.6, -.12, y1 - .02, y1 + .06, -.2, .2, .035, 0xdbe2ec, { shine: .5 }); m.block(.12, .4, y1 - .02, y1 + .045, -.17, .17, .03, 0xdbe2ec, { shine: .5 });
    m.block(.78, .872, .1, .19, -w + .03, w - .03, .035, 0x222c3f);
    for (const x of [.52, -.5]) for (const z of [-1, 1]) m.wheel(x, z * (w - .025), .125, .035, 0x9aa8c0);
    lights(m, .843, .26, .22, bend);
    return m.v;
  };
  // The site's two-coloured line, as rails; the ends fade out in the shader
  const rails = (() => { const m = maker(); m.block(-2.1, 2.1, -.03, .004, -.27, -.2, .012, BLUE, { glow: .7 }); m.block(-2.1, 2.1, -.03, .004, .2, .27, .012, AMBER, { glow: .7 }); return m.v; })();

  // ---- Drawing
  const shader = (type, src) => { const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s); gl.attachShader(program, s); };
  const program = gl.createProgram();
  shader(gl.VERTEX_SHADER, `attribute vec3 p,n,c; attribute vec3 k; uniform mat4 view; uniform mat3 turn; uniform vec3 lift; uniform float size;
    varying vec3 N,C,K,P,M; void main(){ M=p; vec3 q=turn*(p*size+lift); P=q; N=turn*n; C=c; K=k; gl_Position=view*vec4(q,1.); }`);
  shader(gl.FRAGMENT_SHADER, `precision mediump float; varying vec3 N,C,K,P,M; uniform vec3 eye; uniform float lamp,ground,night;
    void main(){
      vec3 n=normalize(N), e=normalize(eye-P), l=normalize(vec3(.45,.95,.6)), r=reflect(-e,n);
      float sun=max(dot(n,l),0.), sky=.5+.5*n.y, edge=pow(1.-max(dot(n,e),0.),3.);
      vec3 col=C*(.2+.34*sky+.72*sun);
      // A soft window of light mirrored by paint and glass, brighter the shinier the part is
      float band=smoothstep(.25,.6,r.y)*(1.-smoothstep(.75,1.,r.y))*smoothstep(-.7,.5,r.x+r.z*.4);
      col+=K.x*(vec3(.75,.88,1.)*(band*.34+edge*.42)+pow(max(dot(r,l),0.),42.)*.85);
      col=mix(col,C*1.12,K.y*mix(1.,.45+.75*lamp,K.z));
      float a=1.;
      if(ground>.5){ a=smoothstep(2.05,.7,abs(M.x))*.95; }
      gl_FragColor=vec4(min(col,1.)*a,a); }`);
  gl.linkProgram(program);
  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) return;
  // Flat light on the ground: a pool under the vehicle and the beam of the headlights
  const flat = gl.createProgram(), add = (t, s) => { const x = gl.createShader(t); gl.shaderSource(x, s); gl.compileShader(x); gl.attachShader(flat, x); };
  add(gl.VERTEX_SHADER, `attribute vec3 p; uniform mat4 view; uniform mat3 turn; varying vec2 q; void main(){ q=p.xz; gl_Position=view*vec4(turn*p,1.); }`);
  add(gl.FRAGMENT_SHADER, `precision mediump float; varying vec2 q; uniform vec3 tint; uniform float lamp,nose;
    void main(){ float d=length(q*vec2(.62,1.05)); float dark=smoothstep(.85,.2,d)*.55; float pool=smoothstep(1.35,.1,d)*.13;
      float f=q.x-nose; float beam=smoothstep(0.,.12,f)*smoothstep(1.25,.05,f)*smoothstep(.3+f*.35,.05,abs(q.y))*.5*lamp;
      vec3 c=tint*pool+vec3(1.,.87,.55)*beam; gl_FragColor=vec4(c,max(max(c.r,c.g),dark)); }`);
  gl.linkProgram(flat);
  const load = data => { const b = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, b); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(data), gl.STATIC_DRAW); return { b, n: data.length / 12 }; };
  const body = load(bus()), NOSE = .84;
  const track = load(rails), plane = load([[-2.4, -1.6], [2.4, -1.6], [2.4, 1.6], [-2.4, -1.6], [2.4, 1.6], [-2.4, 1.6]].flatMap(([x, z]) => [x, -.032, z, 0, 0, 0, 0, 0, 0, 0, 0, 0]));
  const place = (pr, o, all) => { gl.bindBuffer(gl.ARRAY_BUFFER, o.b); (all ? ['p', 'n', 'c', 'k'] : ['p']).forEach((name, i) => { const a = gl.getAttribLocation(pr, name); gl.enableVertexAttribArray(a); gl.vertexAttribPointer(a, 3, gl.FLOAT, false, 48, i * 12); }); };
  const u = (pr, name) => gl.getUniformLocation(pr, name);

  // ---- Motion: a turn that keeps going and settles like a spring, a hop, a flash of the lights
  const REST = -.62, TILT = .36;
  let yaw = REST - (still ? 0 : 2.4), yawV = 0, tilt = TILT, tiltV = 0, hop = 0, hopV = 0, flash = 0, held = null, seen = false, frame = 0, last = 0, home = REST, calm = 0;
  const draw = () => {
    const ratio = Math.min(devicePixelRatio || 1, 2), W = Math.round(canvas.clientWidth * ratio), H = Math.round(canvas.clientHeight * ratio);
    if (canvas.width !== W || canvas.height !== H) { canvas.width = W; canvas.height = H; }
    gl.viewport(0, 0, W, H); gl.clearColor(0, 0, 0, 0); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
    gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
    const cy = Math.cos(yaw), sy = Math.sin(yaw), cx = Math.cos(tilt), sx = Math.sin(tilt);
    // The camera leans, the vehicle turns: light and rails stay put with the ground
    const turn = [cy, 0, -sy, 0, 1, 0, sy, 0, cy], far = 3.75 * Math.max(1, 1.42 / (W / H)), f = 2.35, aspect = W / H, eye = [0, .42 + sx * far, cx * far];
    const z = -(100 + .5) / (100 - .5), zz = -2 * 100 * .5 / (100 - .5);
    const view = [f / aspect, 0, 0, 0, 0, f * cx, z * -sx * -1 * -1, sx * -1, 0, -f * sx, z * cx, -cx, 0, 0, 0, 0];
    // view = projection * tilt around x * translation to the eye, written out column by column
    const R = [[1, 0, 0], [0, cx, -sx], [0, sx, cx]], T = R.map(r => -(r[0] * eye[0] + r[1] * eye[1] + r[2] * eye[2]));
    for (let c = 0; c < 3; c++) { view[c * 4] = f / aspect * R[0][c]; view[c * 4 + 1] = f * R[1][c]; view[c * 4 + 2] = z * R[2][c]; view[c * 4 + 3] = -R[2][c]; }
    view[12] = f / aspect * T[0]; view[13] = f * T[1]; view[14] = z * T[2] + zz; view[15] = -T[2];
    const lamp = Math.min(1, .55 + flash);
    gl.useProgram(flat); gl.disable(gl.DEPTH_TEST); gl.disable(gl.CULL_FACE);
    gl.uniformMatrix4fv(u(flat, 'view'), false, view); gl.uniformMatrix3fv(u(flat, 'turn'), false, turn); gl.uniform3fv(u(flat, 'tint'), hex(BLUE)); gl.uniform1f(u(flat, 'lamp'), lamp); gl.uniform1f(u(flat, 'nose'), NOSE);
    place(flat, plane); gl.drawArrays(gl.TRIANGLES, 0, 6);
    gl.useProgram(program); gl.enable(gl.DEPTH_TEST);
    gl.uniformMatrix4fv(u(program, 'view'), false, view); gl.uniformMatrix3fv(u(program, 'turn'), false, turn); gl.uniform3fv(u(program, 'eye'), eye); gl.uniform1f(u(program, 'lamp'), lamp);
    const show = (o, ground, lift, s) => { gl.uniform1f(u(program, 'ground'), ground); gl.uniform3f(u(program, 'lift'), 0, lift, 0); gl.uniform1f(u(program, 'size'), s); place(program, o, true); gl.drawArrays(gl.TRIANGLES, 0, o.n); };
    show(track, 1, 0, 1); show(body, 0, hop, 1);
  };
  const step = now => {
    frame = 0; if (!seen) return;
    const dt = Math.min(.033, (now - last) / 1000 || .016); last = now;
    if (!held) {
      yawV += ((home - yaw) * 9 - yawV * 2.6) * dt; yaw += yawV * dt;
      tiltV += ((TILT - tilt) * 40 - tiltV * 7) * dt; tilt += tiltV * dt;
    }
    hopV += (-hop * 260 - hopV * 11) * dt; hop += hopV * dt; if (hop < 0) { hop = 0; hopV = Math.abs(hopV) * .38; }
    flash *= Math.exp(-dt * 1.9);
    draw();
    const moving = held || Math.abs(yawV) + Math.abs(tiltV) + Math.abs(hopV) + Math.abs(home - yaw) + hop + flash > .012;
    calm = moving ? 0 : calm + 1;
    if (calm < 3) wake();
  };
  const wake = () => { if (!frame && seen) { if (calm >= 3) last = performance.now(); calm = calm >= 3 ? 0 : calm; frame = requestAnimationFrame(step); } };
  const greet = () => { hopV = still ? 0 : 2.6; flash = 1.2; navigator.userActivation?.hasBeenActive && navigator.vibrate?.(8); wake(); };

  canvas.addEventListener('pointerdown', e => { held = { x: e.clientX, y: e.clientY, t: e.timeStamp, far: 0 }; yawV = 0; canvas.setPointerCapture(e.pointerId); wake(); });
  canvas.addEventListener('pointermove', e => {
    if (!held) return;
    const dx = e.clientX - held.x, dy = e.clientY - held.y, dt = Math.max(.008, (e.timeStamp - held.t) / 1000), turn = dx * 5.2 / canvas.clientWidth;
    yaw += turn; yawV = yawV * .6 + turn / dt * .4; tilt = Math.min(1.15, Math.max(.06, tilt + dy * .006));
    held.x = e.clientX; held.y = e.clientY; held.t = e.timeStamp; held.far += Math.abs(dx) + Math.abs(dy); wake();
  });
  const drop = e => {
    if (!held) return;
    if (e.type === 'pointerup' && held.far < 8) greet();
    if (e.timeStamp - held.t > 90) yawV = 0;
    held = null; yawV = Math.max(-14, Math.min(14, yawV));
    // It settles on the nearest three-quarter view in the direction of the throw
    home = REST + Math.round((yaw + yawV * .32 - REST) / 6.2832) * 6.2832; wake();
  };
  canvas.addEventListener('pointerup', drop); canvas.addEventListener('pointercancel', drop);
  canvas.addEventListener('keydown', e => {
    if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') { home += (e.key === 'ArrowLeft' ? -1 : 1) * 6.2832; if (still) yaw = home; wake(); } else if (e.key === 'Enter' || e.key === ' ') greet(); else return;
    e.preventDefault();
  });
  canvas.addEventListener('webglcontextlost', e => { e.preventDefault(); seen = false; box.hidden = true; });
  box.hidden = false;
  new IntersectionObserver(([e]) => { seen = e.isIntersecting; calm = 3; wake(); }, { threshold: .05 }).observe(canvas);
  addEventListener('resize', () => { calm = 3; wake(); });
})();
