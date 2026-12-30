#extension GL_OES_EGL_image_external : require

// The coordinates are calculated here, and 16 bits are too few for them: rows of the picture get
// lost, edges move in steps, and the random numbers of the glitch style all become 0.
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform samplerExternalOES texUnit;
uniform mat4 tex_matrix;
uniform float opacity;
uniform float style;
uniform float direction;
uniform float aspect;
varying vec2 vUv;

vec3 mixBvec3(vec3 a, vec3 b, bvec3 sel) {
    return vec3(
        sel.x ? b.x : a.x,
        sel.y ? b.y : a.y,
        sel.z ? b.z : a.z
    );
}

vec3 srgbTransfer(vec3 c) {
    vec3 safe = max(c, vec3(0.0));
    vec3 gamma = 1.055 * pow(safe, vec3(1.0 / 2.4)) - 0.055;
    vec3 linear = 12.92 * safe;
    bvec3 selectParts = lessThan(safe, vec3(0.0031308));
    return mixBvec3(gamma, linear, selectParts);
}

vec3 srgbTransferInv(vec3 c) {
    vec3 safe = max(c, vec3(0.0));
    vec3 gamma = pow((safe + 0.055) / 1.055, vec3(2.4));
    vec3 linear = safe / 12.92;
    bvec3 selectParts = lessThan(safe, vec3(0.04045));
    return mixBvec3(gamma, linear, selectParts);
}

vec3 sampleScreen(vec2 uv) {
    vec4 t = tex_matrix * vec4(uv.x, uv.y, 1.0, 1.0);
    vec2 st = t.st / t.q;
    return srgbTransferInv(texture2D(texUnit, clamp(st, 0.0, 1.0)).rgb);
}

bool inBounds(vec2 uv) {
    return uv.x >= 0.0 && uv.x <= 1.0 && uv.y >= 0.0 && uv.y <= 1.0;
}

vec4 renderScreenOff(float lv, float st) {
    // lv goes 1.0 -> 0.0 as screen turns off
    float p = clamp(1.0 - lv, 0.0, 1.0);
    vec2 c = vUv - vec2(0.5, 0.5);
    vec2 cAsp = vec2(c.x * aspect, c.y);

    if (st < 0.5) {
        // 0: Smooth Fade
        vec3 col = sampleScreen(vUv) * lv * lv;
        return vec4(srgbTransfer(col), 1.0);
    } else if (st < 1.5) {
        // 1: CRT TV Horizontal (vertical squeeze -> horizontal collapse + phosphor glow)
        float sy = clamp(1.0 - smoothstep(0.0, 0.62, p) * 0.985, 0.006, 1.0);
        float sx = clamp(1.0 - smoothstep(0.55, 0.96, p) * 0.992, 0.004, 1.0);
        vec2 u = vec2(c.x / sx, c.y / sy) + vec2(0.5, 0.5);
        vec3 col = vec3(0.0);
        if (inBounds(u)) {
            col = sampleScreen(u);
            float boost = 1.0 + smoothstep(0.35, 0.72, p) * 1.4;
            col *= boost;
        }
        float lineGlow = exp(-abs(c.y) * 90.0) * smoothstep(0.45, 0.68, p) * (1.0 - smoothstep(0.75, 1.0, p));
        float dotGlow = exp(-length(cAsp) * 28.0) * smoothstep(0.65, 0.85, p) * (1.0 - smoothstep(0.88, 1.0, p));
        col += vec3(0.92, 0.96, 1.0) * (lineGlow * 0.85 + dotGlow * 1.4);
        col *= (1.0 - smoothstep(0.90, 1.0, p));
        return vec4(srgbTransfer(col), 1.0);
    } else if (st < 2.5) {
        // 2: Scale Down
        float s = max(0.02, lv * lv);
        vec2 u = c / s + vec2(0.5, 0.5);
        vec3 col = inBounds(u) ? sampleScreen(u) * lv : vec3(0.0);
        return vec4(srgbTransfer(col), 1.0);
    } else if (st < 3.5) {
        // 3: CRT Vertical (horizontal squeeze -> vertical beam collapse)
        float sx = clamp(1.0 - smoothstep(0.0, 0.62, p) * 0.985, 0.006, 1.0);
        float sy = clamp(1.0 - smoothstep(0.55, 0.96, p) * 0.992, 0.004, 1.0);
        vec2 u = vec2(c.x / sx, c.y / sy) + vec2(0.5, 0.5);
        vec3 col = inBounds(u) ? sampleScreen(u) * (1.0 + smoothstep(0.35, 0.72, p) * 1.3) : vec3(0.0);
        float beamGlow = exp(-abs(c.x) * 90.0) * smoothstep(0.45, 0.68, p) * (1.0 - smoothstep(0.78, 1.0, p));
        col += vec3(0.90, 0.95, 1.0) * beamGlow;
        col *= (1.0 - smoothstep(0.90, 1.0, p));
        return vec4(srgbTransfer(col), 1.0);
    } else if (st < 4.5) {
        // 4: Iris / Black Hole
        float maxR = length(vec2(0.5 * aspect, 0.5)) + 0.05;
        float r = maxR * (1.0 - smoothstep(0.0, 0.96, p));
        float d = length(cAsp);
        float mask = 1.0 - smoothstep(r - 0.035, r + 0.015, d);
        float rim = exp(-abs(d - r) * 55.0) * smoothstep(0.05, 0.35, p) * (1.0 - smoothstep(0.85, 1.0, p));
        float pull = 1.0 + 0.12 * p;
        vec2 u = c * pull + vec2(0.5, 0.5);
        vec3 col = inBounds(u) ? sampleScreen(u) * mask : vec3(0.0);
        col += vec3(0.65, 0.80, 1.0) * rim * 0.55;
        return vec4(srgbTransfer(col), 1.0);
    } else if (st < 5.5) {
        // 5: Horizontal Curtains (left & right close inward)
        float halfW = 0.5 * (1.0 - smoothstep(0.0, 0.95, p));
        float d = abs(c.x);
        float mask = 1.0 - smoothstep(halfW - 0.02, halfW + 0.008, d);
        vec3 col = sampleScreen(vUv) * mask * (0.35 + 0.65 * lv);
        return vec4(srgbTransfer(col), 1.0);
    } else if (st < 6.5) {
        // 6: Vertical Shutters (top & bottom eyelids close)
        float halfH = 0.5 * (1.0 - smoothstep(0.0, 0.95, p));
        float d = abs(c.y);
        float mask = 1.0 - smoothstep(halfH - 0.02, halfH + 0.008, d);
        vec3 col = sampleScreen(vUv) * mask * (0.35 + 0.65 * lv);
        return vec4(srgbTransfer(col), 1.0);
    } else if (st < 7.5) {
        // 7: Split Doors (screen splits vertically and slides apart)
        float shift = smoothstep(0.0, 0.96, p) * 0.52;
        vec2 u = vUv;
        u.x = (vUv.x < 0.5) ? (vUv.x + shift) : (vUv.x - shift);
        bool valid = (vUv.x < 0.5) ? (u.x <= 0.5) : (u.x >= 0.5);
        vec3 col = (valid && inBounds(u)) ? sampleScreen(u) * (0.25 + 0.75 * lv) : vec3(0.0);
        return vec4(srgbTransfer(col), 1.0);
    } else if (st < 8.5) {
        // 8: Venetian Blinds (10 horizontal slats closing)
        float cell = fract(vUv.y * 10.0);
        float openH = 1.0 - smoothstep(0.0, 0.96, p);
        float mask = 1.0 - smoothstep(openH - 0.06, openH + 0.02, abs(cell - 0.5) * 2.0);
        vec3 col = sampleScreen(vUv) * mask * (0.3 + 0.7 * lv);
        return vec4(srgbTransfer(col), 1.0);
    } else if (st < 9.5) {
        // 9: Vortex Swirl
        float angle = p * p * 4.2;
        float ca = cos(angle);
        float sa = sin(angle);
        float scale = max(0.05, 1.0 - p * 0.92);
        vec2 rot = vec2(cAsp.x * ca - cAsp.y * sa, cAsp.x * sa + cAsp.y * ca);
        vec2 u = vec2(rot.x / aspect, rot.y) / scale + vec2(0.5, 0.5);
        vec3 col = inBounds(u) ? sampleScreen(u) * lv * lv : vec3(0.0);
        return vec4(srgbTransfer(col), 1.0);
    } else if (st < 10.5) {
        // 10: Diamond Collapse
        float maxD = 0.5 * aspect + 0.5 + 0.05;
        float r = maxD * (1.0 - smoothstep(0.0, 0.96, p));
        float d = abs(cAsp.x) + abs(cAsp.y);
        float mask = 1.0 - smoothstep(r - 0.04, r + 0.015, d);
        float rim = exp(-abs(d - r) * 50.0) * smoothstep(0.05, 0.35, p) * (1.0 - smoothstep(0.85, 1.0, p));
        vec3 col = sampleScreen(vUv) * mask + vec3(0.75, 0.85, 1.0) * rim * 0.45;
        return vec4(srgbTransfer(col), 1.0);
    } else {
        // 11: Matrix / Glitch Scanlines
        float band = floor(vUv.y * 42.0);
        float hash = fract(sin(band * 127.1 + 311.7) * 43758.5453);
        float jitter = (hash - 0.5) * 0.14 * smoothstep(0.15, 0.9, p);
        float rgbSplit = 0.018 * p;
        vec2 uR = vec2(vUv.x + jitter + rgbSplit, vUv.y);
        vec2 uG = vec2(vUv.x + jitter, vUv.y);
        vec2 uB = vec2(vUv.x + jitter - rgbSplit, vUv.y);
        vec3 col = vec3(
            inBounds(uR) ? sampleScreen(uR).r : 0.0,
            inBounds(uG) ? sampleScreen(uG).g : 0.0,
            inBounds(uB) ? sampleScreen(uB).b : 0.0
        );
        float scan = 0.65 + 0.35 * sin(vUv.y * 320.0);
        float drop = step(p * 1.15, hash + 0.15);
        col *= scan * drop * lv;
        return vec4(srgbTransfer(col), 1.0);
    }
}

vec4 renderScreenOn(float lv, float st) {
    // lv goes 0.0 -> 1.0 as screen wakes up.
    // Output is premultiplied alpha over the live lockscreen/app underneath:
    // alpha = 1.0 covers with black, alpha = 0.0 fully reveals the live screen.
    float p = clamp(lv, 0.0, 1.0);
    vec2 c = vUv - vec2(0.5, 0.5);
    vec2 cAsp = vec2(c.x * aspect, c.y);

    float mask = 1.0 - p; // default fade
    float glow = 0.0;

    if (st < 1.5) {
        // 1: Soft Fade In
        mask = (1.0 - p) * (1.0 - p);
    } else if (st < 2.5) {
        // 2: CRT Warm-Up (center horizontal beam expands to full screen)
        float halfW = 0.5 * smoothstep(0.0, 0.42, p);
        float halfH = 0.5 * smoothstep(0.32, 0.96, p);
        float inX = 1.0 - smoothstep(halfW - 0.015, halfW + 0.015, abs(c.x));
        float inY = 1.0 - smoothstep(max(0.004, halfH) - 0.015, max(0.004, halfH) + 0.015, abs(c.y));
        float reveal = inX * inY;
        mask = 1.0 - reveal;
        float line = exp(-abs(c.y) * 85.0) * inX * (1.0 - smoothstep(0.45, 0.85, p));
        glow = line * 0.85;
    } else if (st < 3.5) {
        // 3: Iris Reveal (circular opening from center)
        float maxR = length(vec2(0.5 * aspect, 0.5)) + 0.06;
        float r = maxR * smoothstep(0.0, 0.96, p);
        float d = length(cAsp);
        mask = smoothstep(r - 0.04, r + 0.02, d);
        glow = exp(-abs(d - r) * 55.0) * smoothstep(0.02, 0.18, p) * (1.0 - smoothstep(0.82, 1.0, p)) * 0.55;
    } else if (st < 4.5) {
        // 4: Radial Bloom (soft glowing radial wash)
        float maxR = length(vec2(0.5 * aspect, 0.5)) + 0.25;
        float r = maxR * p;
        float d = length(cAsp);
        mask = smoothstep(r - 0.25, r + 0.08, d) * (1.0 - smoothstep(0.85, 1.0, p));
        glow = exp(-abs(d - r) * 14.0) * (1.0 - p) * 0.35;
    } else if (st < 5.5) {
        // 5: Curtains Open (left & right curtains pull outward)
        float halfW = 0.5 * smoothstep(0.0, 0.96, p);
        mask = smoothstep(halfW - 0.02, halfW + 0.015, abs(c.x));
        glow = exp(-abs(abs(c.x) - halfW) * 65.0) * (1.0 - p) * 0.35;
    } else if (st < 6.5) {
        // 6: Shutters Open (top & bottom eyelids open)
        float halfH = 0.5 * smoothstep(0.0, 0.96, p);
        mask = smoothstep(halfH - 0.02, halfH + 0.015, abs(c.y));
        glow = exp(-abs(abs(c.y) - halfH) * 65.0) * (1.0 - p) * 0.35;
    } else if (st < 7.5) {
        // 7: Diamond Reveal (4-point diamond expands from center)
        float maxD = 0.5 * aspect + 0.5 + 0.06;
        float r = maxD * smoothstep(0.0, 0.96, p);
        float d = abs(cAsp.x) + abs(cAsp.y);
        mask = smoothstep(r - 0.04, r + 0.02, d);
        glow = exp(-abs(d - r) * 50.0) * (1.0 - p) * 0.50;
    } else if (st < 8.5) {
        // 8: Venetian Blinds Open
        float cell = fract(vUv.y * 10.0);
        float openH = smoothstep(0.0, 0.96, p);
        mask = smoothstep(openH - 0.05, openH + 0.04, abs(cell - 0.5) * 2.0);
    } else if (st < 9.5) {
        // 9: Diagonal Sweep
        float diag = (vUv.x + vUv.y) * 0.5;
        float edge = p * 1.15 - 0.08;
        mask = smoothstep(edge - 0.08, edge + 0.04, diag);
        glow = exp(-abs(diag - edge) * 35.0) * (1.0 - smoothstep(0.85, 1.0, p)) * 0.45;
    } else if (st < 10.5) {
        // 10: Ripple Ring (concentric wave pulse reveals screen)
        float maxR = length(vec2(0.5 * aspect, 0.5)) + 0.12;
        float r = maxR * p;
        float d = length(cAsp);
        float wave = sin((d - r) * 45.0) * 0.03 * (1.0 - p);
        mask = smoothstep(r - 0.05 + wave, r + 0.03 + wave, d);
        glow = exp(-abs(d - r) * 40.0) * (1.0 - p) * 0.60;
    } else {
        // 11: Waterfall Top-Down
        float edge = p * 1.15 - 0.08;
        mask = smoothstep(edge - 0.08, edge + 0.04, vUv.y);
        glow = exp(-abs(vUv.y - edge) * 35.0) * (1.0 - smoothstep(0.85, 1.0, p)) * 0.40;
    }

    float outA = clamp(mask + glow, 0.0, 1.0) * (1.0 - smoothstep(0.96, 1.0, p));
    vec3 glowCol = vec3(0.78, 0.88, 1.0) * glow * (1.0 - smoothstep(0.94, 1.0, p));
    return vec4(glowCol, outA);
}

void main() {
    if (direction > 0.5) {
        gl_FragColor = renderScreenOn(opacity, style);
    } else {
        gl_FragColor = renderScreenOff(opacity, style);
    }
}
