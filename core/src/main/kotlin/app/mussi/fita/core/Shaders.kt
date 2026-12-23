package app.mussi.fita.core

/** FITA's own light: a bedroom at night, a warm lamp on the right, a CRT's blue on the left. */
object Shaders {
    const val SOLID_VERTEX = """#version 300 es
uniform mat4 uView;
uniform mat4 uAt;
uniform float uMirror;
layout(location=0) in vec3 aPlace;
layout(location=1) in vec3 aNormal;
layout(location=2) in vec2 aUv;
out vec3 vPlace;
out vec3 vNormal;
out vec2 vUv;
void main() {
    vec4 p = uAt * vec4(aPlace, 1.0);
    vec3 n = mat3(uAt) * aNormal;
    vPlace = p.xyz;
    vNormal = n;
    vUv = aUv;
    p.y *= uMirror;
    gl_Position = uView * p;
}
"""

    const val SOLID_FRAGMENT = """#version 300 es
precision highp float;
uniform vec3 uEye;
uniform vec3 uColour;
uniform vec3 uGlow;
uniform float uAlpha;
uniform float uLight;
uniform float uMirror;
uniform float uEdge;
uniform int uSurface;
uniform bool uHasPicture;
uniform sampler2D uPicture;
in vec3 vPlace;
in vec3 vNormal;
in vec2 vUv;
out vec4 outColour;

vec3 linear(vec3 c) { return c * c * (c * 0.305 + 0.695); }

float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

// Long grain that wanders, pores along it, and a dark line between planks.
vec3 wood(vec3 p, vec3 n, vec3 base) {
    float across = p.z - p.y;
    float plank = floor(across / 0.62 + 0.35);
    vec2 q = vec2(p.x * 0.55 + plank * 7.3, across * 5.5 + plank * 3.1);
    float bend = noise(q * vec2(0.9, 0.35)) * 3.2;
    float ring = 0.5 + 0.5 * sin((q.y + bend) * 5.2);
    float fine = noise(vec2(p.x * 6.0 + plank * 5.0, across * 120.0));
    float tone = mix(0.62, 1.10, ring * 0.55 + noise(q * vec2(1.6, 9.0)) * 0.45) * mix(0.86, 1.06, fine);
    tone *= mix(0.90, 1.08, hash(vec2(plank, 4.0)));
    float seam = abs(fract(across / 0.62 + 0.35) - 0.5);
    if (n.y > 0.5) tone *= mix(1.0, 0.35, smoothstep(0.492, 0.499, seam));
    return base * tone * mix(vec3(1.0), vec3(1.10, 0.96, 0.82), ring);
}

// What a shiny part sees when it looks along r.
vec3 room(vec3 r, float blur) {
    float edge = mix(0.03, 0.45, blur);
    vec3 c = mix(vec3(0.030, 0.021, 0.016), vec3(0.13, 0.095, 0.075), smoothstep(-0.4, 1.0, r.y));
    c += uGlow * 0.30 * smoothstep(0.1, -0.7, r.y);
    float lamp = smoothstep(0.42 + edge, 0.16 - edge * 0.3, length(vec2(r.x - 0.52, r.y - 0.52)));
    c += vec3(1.75, 1.12, 0.58) * lamp;
    float strip = smoothstep(0.13 + edge, 0.02, abs(r.x + 0.72)) * smoothstep(-0.5, 0.1, r.y);
    c += vec3(0.24, 0.44, 0.92) * strip;
    // A tall window behind you: the glint that slides over a cover.
    float slant = r.x - 0.16 - r.y * 0.35;
    c += vec3(1.05, 0.90, 0.70) * smoothstep(0.050 + edge, 0.030, abs(slant)) * step(0.0, r.z) * (1.0 - 0.75 * blur);
    c += vec3(0.62, 0.54, 0.44) * smoothstep(0.012 + edge, 0.004, abs(slant - 0.105)) * step(0.0, r.z) * (1.0 - 0.75 * blur);
    return c;
}

void main() {
    vec3 n = normalize(vNormal);
    vec3 v = normalize(uEye - vPlace);
    if (dot(n, v) < 0.0) n = -n;
    vec3 base = linear(uColour);
    if (uHasPicture) base = linear(texture(uPicture, vUv).rgb);

    if (uSurface == 5) base = wood(vPlace, n, base);
    if (uSurface == 6) {
        // Cardboard: a little tooth, and pale worn corners.
        vec2 far = min(vUv, 1.0 - vUv);
        float rub = noise(vUv * 38.0) * 0.6 + noise(vUv * 110.0) * 0.4;
        float worn = smoothstep(0.016 * rub, 0.0, min(far.x, far.y)) + smoothstep(0.055 * rub, 0.0, far.x + far.y);
        base = mix(base, vec3(0.62, 0.53, 0.42), clamp(worn, 0.0, 1.0) * 0.34);
        base *= 0.965 + 0.07 * noise(vUv * 420.0);
    }

    vec3 key = normalize(vec3(0.55, 0.62, 0.80));
    vec3 side = normalize(vec3(-0.92, 0.10, 0.40));
    vec3 air = mix(vec3(0.150, 0.115, 0.105), vec3(0.34, 0.275, 0.245), n.y * 0.5 + 0.5);
    vec3 c = base * (air + vec3(1.16, 0.93, 0.70) * max(dot(n, key), 0.0) + vec3(0.13, 0.26, 0.56) * max(dot(n, side), 0.0));
    if (uSurface == 5) {
        // The lamp pools on the right of the board and fades along it.
        float pool = exp(-dot((vPlace.xz - vec2(1.5, -0.1)) * vec2(0.36, 0.55), (vPlace.xz - vec2(1.5, -0.1)) * vec2(0.36, 0.55)));
        c *= 0.42 + 0.78 * pool;
        c += base * vec3(0.10, 0.24, 0.62) * exp(-pow((vPlace.x + 3.1) * 0.55, 2.0)) * 0.9;
    }

    float graze = pow(1.0 - max(dot(n, v), 0.0), 5.0);
    vec3 r = reflect(-v, n);
    float alpha = uAlpha;
    if (uSurface == 1) {
        c += room(r, 0.55) * (0.045 + 0.50 * graze);
    } else if (uSurface == 2) {
        c += room(r, 0.10) * (0.040 + 0.60 * graze);
    } else if (uSurface == 5) {
        c += room(r, 0.75) * (0.030 + 0.30 * graze);
        if (n.y > 0.5) alpha = 0.90;
    } else if (uSurface == 6) {
        c += room(r, 0.60) * (0.030 + 0.28 * graze);
    } else if (uSurface == 3) {
        // A disc splits light into bands that turn with it.
        vec2 q = vUv - 0.5;
        vec3 along = normalize(vec3(-q.y, q.x, 0.0001));
        float bend = dot(normalize(key + v), along);
        vec3 bands = 0.5 + 0.5 * cos(6.2831 * (bend * 2.6 + vec3(0.0, 0.33, 0.67)));
        c = base * 0.30 + room(r, 0.15) * 0.75 + bands * 0.20 * smoothstep(0.65, 0.0, abs(bend));
    } else if (uSurface == 4) {
        c = base * 0.10 + room(r, 0.05) * (0.12 + 0.88 * graze);
        alpha *= clamp(0.13 + graze + dot(c, vec3(0.3)), 0.0, 0.85);
    }
    c *= uLight;
    if (uMirror < 0.0) {
        // The polished floor: fainter the higher the thing above it stands.
        alpha *= exp(-max(vPlace.y, 0.0) * 1.5);
        if (vPlace.y < 0.0) discard;
        // Only where the board is: nothing is mirrored in the air below it.
        float t = uEye.y / (uEye.y + vPlace.y);
        if (uEye.z + t * (vPlace.z - uEye.z) > uEdge) discard;
    }
    c = c / (1.0 + max(c - 0.75, 0.0) * 0.8);
    outColour = vec4(pow(max(c, 0.0), vec3(1.0 / 2.2)) * alpha, alpha);
}
"""

    const val ROOM_VERTEX = """#version 300 es
layout(location=0) in vec2 aPlace;
out vec2 vAt;
void main() { vAt = aPlace; gl_Position = vec4(aPlace, 0.9999, 1.0); }
"""

    /**
     * Behind the shelf: a bedroom at night, far out of focus. A window with
     * its curtains, a television left on, posters, a lamp, a string of
     * lights. The game in front tints the posters and the wall.
     */
    const val ROOM_FRAGMENT = """#version 300 es
precision highp float;
uniform sampler2D uOld;
uniform sampler2D uNew;
uniform float uMix;
uniform float uFloor;
uniform float uDim;
uniform float uAspect;
uniform float uTime;
in vec2 vAt;
out vec4 outColour;
float hash(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
// A soft-edged rectangle: middle, half size, softness.
float box(vec2 p, vec2 at, vec2 size, float soft) {
    vec2 d = abs(p - at) - size;
    return smoothstep(soft, -soft, max(d.x, d.y));
}
vec3 art(vec2 uv) { return mix(texture(uOld, uv).rgb, texture(uNew, uv).rgb, uMix); }
void main() {
    vec2 p = vec2(vAt.x * uAspect, vAt.y);
    float right = uAspect;
    vec3 mood = art(vec2(0.5, 0.45));
    // Wallpaper, striped, warm near the lamp.
    vec3 c = vec3(0.150, 0.098, 0.082) * (0.94 + 0.06 * sin(p.x * 21.0));
    c = mix(c, mood * 0.34, 0.28);

    // The window: night outside, a frame, a curtain on each side.
    vec2 w = vec2(-right * 0.60, 0.42);
    float glass = box(p, w, vec2(0.34, 0.44), 0.035);
    vec3 night = mix(vec3(0.045, 0.080, 0.190), vec3(0.120, 0.170, 0.330), smoothstep(0.9, 0.0, p.y));
    night += vec3(0.55, 0.60, 0.72) * smoothstep(0.075, 0.045, length(p - w - vec2(0.13, 0.22)));
    c = mix(c, night, glass);
    float bars = max(smoothstep(0.022, 0.008, abs(p.x - w.x)), smoothstep(0.022, 0.008, abs(p.y - w.y))) * glass;
    c = mix(c, vec3(0.085, 0.060, 0.055), bars * 0.85);
    float fold = 0.5 + 0.5 * sin(p.x * 46.0 + sin(p.y * 2.0 + uTime * 0.25) * 0.5);
    float cloth = max(box(p, w + vec2(-0.40, -0.04), vec2(0.11, 0.56), 0.03), box(p, w + vec2(0.40, -0.04), vec2(0.11, 0.56), 0.03));
    c = mix(c, vec3(0.270, 0.095, 0.080) * mix(0.55, 1.05, fold), cloth);

    // Two posters, wearing the game's colours.
    vec2 a = vec2(-0.02, 0.56);
    float one = box(p, a, vec2(0.21, 0.29), 0.022);
    c = mix(c, art(clamp((p - a) / vec2(0.42, -0.58) + 0.5, 0.0, 1.0)) * 0.46, one);
    vec2 b = vec2(right * 0.40, 0.62);
    float two = box(p, b, vec2(0.17, 0.23), 0.022);
    c = mix(c, art(clamp((p - b) / vec2(-0.34, 0.46) + 0.5, 0.0, 1.0)).brg * 0.50, two);

    // The television's glow, never quite still.
    float tick = 0.90 + 0.06 * sin(uTime * 7.3) + 0.04 * sin(uTime * 17.0);
    vec2 t = p - vec2(-right * 0.92, uFloor + 0.22);
    c += vec3(0.055, 0.150, 0.420) * exp(-dot(t * vec2(1.0, 1.25), t * vec2(1.0, 1.25)) * 1.6) * tick;

    // The lamp: its shade, its bulb through the cloth, its light on the wall.
    vec2 l = vec2(right * 0.80, 0.30);
    vec2 q = p - l;
    c += vec3(0.900, 0.440, 0.150) * exp(-dot(q, q) * 1.35) * 0.62;
    float lean = 0.17 - q.y * 0.32;
    float hood = smoothstep(0.035, -0.035, abs(q.x) - lean) * smoothstep(0.205, 0.165, abs(q.y));
    vec3 lit = mix(vec3(1.00, 0.56, 0.22), vec3(1.00, 0.85, 0.56), exp(-dot(q * vec2(6.0, 5.0), q * vec2(6.0, 5.0))));
    c = mix(c, lit, hood * 0.94);
    float stem = box(p, l + vec2(0.0, -0.40), vec2(0.018, 0.24), 0.016);
    c = mix(c, vec3(0.230, 0.130, 0.070), stem * (1.0 - hood));

    // A string of small lights, sagging between two nails.
    for (int i = 0; i < 13; i++) {
        float k = (float(i) + 0.5) / 13.0;
        vec2 at = vec2(mix(-right, right, k), 0.90 - 0.10 * sin(fract(k * 2.0) * 3.1416));
        float far = length(p - at);
        vec3 tint = 0.55 + 0.45 * cos(6.2831 * (hash(vec2(float(i), 2.0)) * 0.35 + vec3(0.02, 0.18, 0.34)));
        float on = 0.75 + 0.25 * sin(uTime * (0.6 + hash(vec2(float(i), 5.0))) + float(i));
        c += tint * vec3(1.0, 0.72, 0.42) * (smoothstep(0.034, 0.022, far) * 0.55 + exp(-far * far * 260.0) * 0.30) * on;
    }

    // Dust in the lamplight.
    for (int i = 0; i < 16; i++) {
        float s = float(i);
        vec2 at = vec2(fract(hash(vec2(s, 1.0)) + uTime * 0.006 * (hash(vec2(s, 2.0)) - 0.4)),
                       fract(hash(vec2(s, 3.0)) - uTime * 0.008 * (0.4 + hash(vec2(s, 4.0)))));
        vec2 d = p - vec2(mix(-0.2, right, at.x), mix(-0.3, 1.0, at.y));
        c += vec3(0.90, 0.62, 0.34) * smoothstep(0.011, 0.002, length(d)) * 0.16 * (0.5 + 0.5 * sin(uTime * 0.7 + s * 2.4));
    }

    // Below the board: the dark front of the shelf.
    c *= mix(0.42, 1.0, smoothstep(uFloor - 0.30, uFloor + 0.05, vAt.y));
    c *= 1.0 - 0.34 * smoothstep(0.55, 1.5, length(vAt * vec2(0.85, 0.95)));
    c *= uDim;
    outColour = vec4(max(c, 0.0) + (hash(gl_FragCoord.xy) - 0.5) / 120.0, 1.0);
}
"""

    const val SHADE_VERTEX = """#version 300 es
uniform mat4 uView;
uniform vec4 uBox;
uniform vec3 uTurn;
layout(location=0) in vec2 aPlace;
out vec2 vAt;
void main() {
    vec2 p = aPlace * (uBox.zw * 0.5 + 0.42);
    vAt = p;
    vec2 w = vec2(p.x * uTurn.x + p.y * uTurn.y, -p.x * uTurn.y + p.y * uTurn.x) + uBox.xy;
    gl_Position = uView * vec4(w.x, 0.001, w.y, 1.0);
}
"""

    const val SHADE_FRAGMENT = """#version 300 es
precision highp float;
uniform vec4 uBox;
uniform vec3 uTurn;
in vec2 vAt;
out vec4 outColour;
void main() {
    vec2 q = max(abs(vAt) - uBox.zw * 0.5, 0.0);
    float a = uTurn.z * exp(-length(q) * 7.5) * smoothstep(0.42, 0.25, length(q));
    outColour = vec4(0.0, 0.0, 0.0, a);
}
"""
}
