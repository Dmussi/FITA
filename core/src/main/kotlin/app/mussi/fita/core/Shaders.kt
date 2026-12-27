package app.mussi.fita.core

/** FITA's own light: a bedroom at night, a warm lamp on the right, a CRT's blue on the left. */
object Shaders {
    /** The same for a device with less to give: what costs most and shows least is left out. */
    fun light(shader: String) = shader.replaceFirst("#version 300 es\n", "#version 300 es\n#define LIGHT\n")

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
out float vShade;
void main() {
    vShade = length(aNormal);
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
uniform vec3 uAir;
uniform float uAlpha;
uniform float uLight;
uniform float uMirror;
uniform float uEdge;
uniform int uSurface;
uniform bool uHasPicture;
uniform float uAway;
uniform sampler2D uPicture;
in vec3 vPlace;
in vec3 vNormal;
in float vShade;
in vec2 vUv;
out vec4 outColour;

// A game that isn't here now: its colours gone, and its light.
vec3 seen(vec3 c) { return mix(c, vec3(dot(c, vec3(0.299, 0.587, 0.114))) * 0.42, uAway); }

vec3 linear(vec3 c) { return c * c * (c * 0.305 + 0.695); }

float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float grain(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

#ifdef LIGHT
float noise(vec2 p) { return 0.5; }
#else
float noise(vec2 p) { return grain(p); }
#endif

// Long grain that wanders, pores along it, and a dark line between planks.
vec3 wood(vec3 p, vec3 n, vec3 base) {
    float across = p.z - p.y;
    float plank = floor(across / 0.62 + 0.35);
    vec2 q = vec2(p.x * 0.55 + plank * 7.3, across * 5.5 + plank * 3.1);
    float bend = grain(q * vec2(0.9, 0.35)) * 3.2;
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
    if (uSurface == 7) {
        // A cut-out picture: as it was made, only dimmed and mirrored.
        vec4 t = texture(uPicture, vUv);
        float a = uAlpha;
        if (uMirror < 0.0) {
            float h = uEye.y / (uEye.y + vPlace.y);
            if (vPlace.y < 0.0 || uEye.z + h * (vPlace.z - uEye.z) > uEdge) discard;
            a *= exp(-vPlace.y * 1.5);
        }
        if (t.a < 0.05) discard;
        outColour = vec4(seen(t.rgb) * uLight, t.a) * a;
        return;
    }
    if (uSurface == 9) {
        if (uMirror < 0.0) discard;
        // A small screen with the game on it: it shines by itself, in lines.
        vec2 q = vUv * 2.0 - 1.0;
        vec3 t = texture(uPicture, vUv).rgb * (0.90 + 0.10 * sin(vUv.y * 160.0 * 6.2831) * (1.0 - smoothstep(0.15, 0.40, fwidth(vUv.y) * 160.0)));
        t = t * (1.12 - 0.30 * dot(q, q) * 0.5) + vec3(0.035, 0.045, 0.05);
        // Glass over it: the lamp, faintly, across a corner.
        t += vec3(0.16, 0.14, 0.11) * smoothstep(0.10, 0.0, abs(vUv.x - 0.80 + vUv.y * 0.35) - 0.06) * (1.0 - vUv.y) * 0.7;
        outColour = vec4(t * uLight, 1.0) * uAlpha;
        return;
    }
    vec3 n = normalize(vNormal);
    vec3 v = normalize(uEye - vPlace);
    if (dot(n, v) < 0.0) n = -n;
    vec3 base = linear(uColour);
    if (uHasPicture) base = linear(texture(uPicture, vUv).rgb);

    if (uSurface == 5) base = wood(vPlace, n, base);
    if (uSurface == 8) {
        // Inside a box: the light stops a little way down, less in the corners.
        float deep = 1.0 - smoothstep(0.0, 0.62, vUv.y);
        base *= mix(0.05, 0.92, deep * deep) * mix(0.55, 1.0, smoothstep(0.0, 0.16, min(vUv.x, 1.0 - vUv.x)));
        base *= 0.95 + 0.10 * noise(vUv * vec2(160.0, 90.0));
    }
    if (uSurface == 6 && !uHasPicture) base *= (0.93 + 0.10 * noise(vUv * vec2(70.0, 260.0))) * (0.96 + 0.08 * noise(vUv * 14.0));
    else if (uSurface == 6) {
        // Cardboard: a little tooth, and pale worn corners.
        vec2 far = min(vUv, 1.0 - vUv);
        float rub = noise(vUv * 38.0) * 0.6 + noise(vUv * 110.0) * 0.4;
        float worn = smoothstep(0.016 * rub, 0.0, min(far.x, far.y)) + smoothstep(0.055 * rub, 0.0, far.x + far.y);
        base = mix(base, vec3(0.62, 0.53, 0.42), clamp(worn, 0.0, 1.0) * 0.34);
        base *= 0.965 + 0.07 * noise(vUv * 420.0);
    }

    vec3 key = normalize(vec3(0.55, 0.62, 0.80));
    vec3 side = normalize(vec3(-0.92, 0.10, 0.40));
    vec3 air = mix(vec3(0.150, 0.115, 0.105), vec3(0.34, 0.275, 0.245), n.y * 0.5 + 0.5) * uAir;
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
        // Moulded plastic: a fine tooth that catches the light.
        if (!uHasPicture) c *= 0.945 + 0.11 * noise(vUv * 190.0);
        // A pictured shell already has its own highlights.
        c += room(r, 0.55) * ((uHasPicture ? 0.010 : 0.045) + 0.50 * graze);
    } else if (uSurface == 2) {
        c += room(r, 0.10) * (0.040 + 0.60 * graze);
    } else if (uSurface == 5) {
        c += room(r, 0.75) * (0.030 + 0.30 * graze);
        if (n.y > 0.5) alpha = 0.90;
    } else if (uSurface == 8) {
        // No shine in there.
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
    if (uSurface >= 10) {
        if (uSurface == 10) c *= 0.955 + 0.09 * noise(vUv * 190.0);
        c += room(r, uSurface == 11 ? 0.15 : 0.50) * ((uSurface == 11 ? 0.10 : 0.045) + 0.45 * graze);
        float s = clamp(vShade, 0.0, 1.0);
        c *= mix(0.05, 1.0, smoothstep(0.04, 0.86, s));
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
    outColour = vec4(seen(pow(max(c, 0.0), vec3(1.0 / 2.2))) * alpha, alpha);
}
"""

    const val ROOM_VERTEX = """#version 300 es
layout(location=0) in vec2 aPlace;
out vec2 vAt;
void main() { vAt = aPlace; gl_Position = vec4(aPlace, 0.9999, 1.0); }
"""

    /**
     * Behind the shelf: the theme's painting, brought to life. The lamp
     * breathes, the television flickers, dust drifts. Over the shelf it
     * falls out of focus and the set shows the front game's colours.
     */
    const val ROOM_FRAGMENT = """#version 300 es
precision highp float;
uniform sampler2D uRoom;
uniform sampler2D uSoft;
uniform sampler2D uOld;
uniform sampler2D uNew;
uniform float uMix;
uniform float uBlur;
uniform float uFloor;
uniform float uDim;
uniform float uAspect;
uniform float uTime;
// 1 in the painted bedroom, 0 with a picture of the player's own.
uniform float uPainted;
// 1 rain, 2 snow, 3 meteors, 0 nothing.
uniform float uRain;
// Where the theme has them, as shares of the picture: middle and half size.
uniform vec4 uScreen;
uniform vec2 uLamp;
// Where a fire is, and 1 when there is one.
uniform vec3 uFire;
uniform vec4 uPaneA;
uniform vec4 uPaneB;
// How near the television is (0 the room, 1 its glass fills the view), how far
// it has come on, and the game's cover with its shape.
uniform float uNear;
uniform float uOn;
uniform sampler2D uGame;
uniform float uShape;
in vec2 vAt;
out vec4 outColour;
float hash(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
float box(vec2 p, vec2 at, vec2 size, float soft) {
    vec2 d = abs(p - at) - size;
    return smoothstep(soft, -soft, max(d.x, d.y));
}
void main() {
    // Fills the screen whatever its shape, a little closer over the shelf.
    float shape = 1672.0 / 941.0;
    vec2 span = uAspect > shape ? vec2(1.0, shape / uAspect) : vec2(uAspect / shape, 1.0);
    span *= mix(1.0, 0.90, uBlur);
    // A narrow screen keeps the window and the set, not the bookcase.
    vec2 middle = vec2(mix(0.5 + (1.0 - span.x) * 0.32, 0.5, step(1.0, span.x)), 0.5 - (1.0 - span.y) * 0.35);
    vec2 uv = middle + vec2(vAt.x, -vAt.y) * 0.5 * span;

    vec2 glass = uScreen.xy; vec2 half_ = uScreen.zw;
    if (uNear > 0.0) {
        // Each step nearer is as much bigger as the last.
        vec2 full = half_ * vec2(max(1.0, uAspect * (half_.y * 941.0) / (half_.x * 1672.0)), max(1.0, (half_.x * 1672.0) / (half_.y * 941.0) / uAspect)) * 0.93;
        float k = pow(full.y / (0.5 * span.y), uNear);
        float gone = (1.0 - k) / (1.0 - full.y / (0.5 * span.y));
        uv = mix(middle, glass, gone) + vec2(vAt.x, -vAt.y) * 0.5 * span * k;
    }

    // Out of focus is a second, small picture: working the blur out for every
    // pixel cost the shelf ten frames a second on a real handheld.
    vec3 c = textureLod(uRoom, uv, 3.0 * uBlur).rgb;
    c = mix(c, texture(uSoft, uv).rgb, smoothstep(0.0, 0.85, uBlur));

#ifndef LIGHT
    if (uRain > 2.5) {
        // Meteors: each has its own time and place, and is gone in a blink.
        float pane = box(uv, uPaneA.xy, uPaneA.zw, 0.002); vec3 light = vec3(0.0);
        for (int i = 0; i < 4; i++) {
            float k = float(i); float t = uTime / (2.6 + k * 1.3) + k * 0.37; float n = floor(t); float go = fract(t) * (2.6 + k * 1.3) / 0.9;
            if (go < 1.0) {
                vec2 at = uPaneA.xy + (vec2(hash(vec2(n, k + 1.0)), hash(vec2(n, k + 9.0))) * vec2(1.7, 1.2) - vec2(0.6, 1.0)) * uPaneA.zw;
                vec2 way = normalize(vec2(-0.82, 0.57)); vec2 d = (uv - at) * vec2(shape, 1.0) - way * go * 0.24;
                float along = -dot(d, way); float off = abs(dot(d, vec2(way.y, -way.x)));
                light += vec3(0.85, 0.93, 1.0) * smoothstep(0.0022, 0.0004, off) * step(0.0, along) * smoothstep(0.10, 0.0, along) * sin(go * 3.1416);
            }
        }
        c += light * pane * (1.0 - uBlur);
    } else if (uRain > 1.5) {
        // Snow: three depths of flakes, each drifting its own way.
        float pane = max(box(uv, uPaneA.xy, uPaneA.zw, 0.002), box(uv, uPaneB.xy, uPaneB.zw, 0.002)); float fall = 0.0;
        for (int i = 0; i < 3; i++) {
            float k = float(i); float many = 26.0 + k * 16.0;
            vec2 q = vec2(uv.x * shape, uv.y) * many; q.y -= uTime * (1.7 - k * 0.25); q.x += sin(uTime * 0.5 + k * 2.0 + floor(q.y) * 1.3) * 0.18;
            vec2 cell = floor(q); vec2 at = vec2(hash(cell + k * 31.0), hash(cell + k * 57.0 + 4.0)) * 0.6 + 0.2;
            fall += step(0.45, hash(cell + k * 13.0 + 8.0)) * smoothstep(0.13, 0.03, length(fract(q) - at)) * (0.85 - k * 0.2);
        }
        c = mix(c, vec3(0.93, 0.95, 1.0), clamp(fall, 0.0, 1.0) * pane * (1.0 - uBlur));
    } else if (uRain > 0.5) {
        // Rain runs down behind the window: near drops fast, far ones slow.
        float pane = max(box(uv, uPaneA.xy, uPaneA.zw, 0.002), box(uv, uPaneB.xy, uPaneB.zw, 0.002));
        float fall = 0.0;
        for (int i = 0; i < 3; i++) {
            float k = float(i);
            vec2 q = vec2(uv.x * shape * (150.0 + k * 70.0) + uv.y * 5.0, uv.y * (3.2 + k * 1.3) - uTime * (3.4 - k * 0.7));
            float drop = hash(vec2(floor(q.x), floor(q.y + hash(vec2(floor(q.x), k)) * 7.0)) + k * 17.0);
            float along = fract(q.y + hash(vec2(floor(q.x), k)) * 7.0);
            fall += step(0.72, drop) * smoothstep(0.5, 0.1, abs(fract(q.x) - 0.5)) * smoothstep(0.0, 0.8, along) * smoothstep(1.0, 0.9, along) * (0.30 - k * 0.07);
        }
        c += vec3(0.62, 0.74, 0.86) * fall * pane * (1.0 - uBlur);
    }

#endif

    // The television: the game's own colours on its glass.
    float soft = mix(0.004, 0.022, uBlur);
    float set = box(uv, glass, half_ * 0.985, soft);
    vec2 on = (uv - glass) / half_ * 0.5 + 0.5;
    vec3 show = mix(texture(uOld, on).rgb, texture(uNew, on).rgb, uMix);
    float tick = 1.0 + 0.030 * sin(uTime * 7.3) + 0.022 * sin(uTime * 17.0);
    c = mix(c, show * 1.05 + 0.03, set * uBlur * 0.85 * uPainted);
    vec2 t = (uv - glass) * vec2(shape, 1.0);
    c *= 1.0 + (tick - 1.0) * exp(-dot(t, t) * 9.0) * 2.0 * uPainted;
    c += show * uBlur * 0.10 * exp(-dot(t, t) * 7.0);

    // The game comes on: a line of light that opens, snow, then its picture.
    if (uOn > 0.0) {
        vec2 q = (uv - glass) / half_;
        vec2 bent = q * (1.0 + vec2(0.030, 0.052) * q.yx * q.yx);
        float edge = 0.012 + 0.02 * (1.0 - uNear);
        vec2 far = abs(bent) - (1.0 - 0.085);
        float round_ = length(max(far, 0.0)) + min(max(far.x, far.y), 0.0) - 0.085;
        float inside = smoothstep(edge, -edge * 0.4, round_);
        float open = smoothstep(0.0, 0.16, uOn);
        // Its whole cover, with the same cover far out of focus beside it.
        float set_ = (half_.x * 1672.0) / (half_.y * 941.0);
        vec2 st = bent * 0.5 + 0.5;
        vec2 fit = uShape > set_ ? vec2(1.0, uShape / set_) : vec2(set_ / uShape, 1.0);
        float roll = (1.0 - smoothstep(0.20, 0.42, uOn)) * 0.35 * sin(uOn * 30.0);
        vec2 g = (st - 0.5) * fit + 0.5; g.y += roll;
        vec3 wide = textureLod(uGame, (st - 0.5) + 0.5, 5.0).rgb * 0.42;
        float on_ = step(0.0, g.x) * step(g.x, 1.0) * step(0.0, g.y) * step(g.y, 1.0);
        float split = 0.0022 * (1.0 - uNear * 0.6);
        vec3 pic = mix(wide, vec3(texture(uGame, g + vec2(split, 0.0)).r, texture(uGame, g).g, texture(uGame, g - vec2(split, 0.0)).b), on_);
        float snow = hash(floor(st * vec2(220.0, 165.0)) + fract(uTime * 13.0));
        pic = mix(vec3(snow * 0.8) * vec3(0.85, 0.95, 1.05), pic, smoothstep(0.14, 0.34, uOn));
        // Lines, and the glass bulging away from the light.
        pic *= 0.86 + 0.14 * cos(st.y * 170.0 * 6.2831);
        pic *= 1.18 * (1.0 - 0.34 * pow(max(abs(q.x), abs(q.y)), 4.0)) * (1.0 - 0.10 * dot(q, q));
        pic += vec3(0.10, 0.10, 0.12) * exp(-dot(q - vec2(-0.45, -0.62), q - vec2(-0.45, -0.62)) * 5.0);
        float line = exp(-abs(q.y) * mix(90.0, 2.0, open)) * (1.0 - smoothstep(0.10, 0.24, uOn));
        float shut = smoothstep(open + 0.02, open - 0.02, abs(q.y));
        vec3 dark = vec3(0.012, 0.014, 0.018) + vec3(0.03, 0.035, 0.045) * exp(-dot(q - vec2(-0.45, -0.62), q - vec2(-0.45, -0.62)) * 3.0);
        c = mix(c, mix(dark, pic, shut) + vec3(0.9, 0.97, 1.0) * line, inside);
        // Its light falls on the set and the wall.
        vec3 glow_ = textureLod(uGame, vec2(0.5), 9.0).rgb;
        vec2 o = (uv - glass) * vec2(shape, 1.0);
        c += glow_ * exp(-dot(o, o) * 26.0) * 0.42 * smoothstep(0.1, 0.4, uOn) * (1.0 - inside);
    }

    // A fire is never still.
    if (uFire.z > 0.0) {
        vec2 f = (uv - uFire.xy) * vec2(shape, 1.0);
        float lick = 0.5 + 0.22 * sin(uTime * 6.1) + 0.16 * sin(uTime * 10.7 + 1.0) + 0.12 * sin(uTime * 17.3 + 2.0);
        c += vec3(0.42, 0.17, 0.03) * lick * (exp(-dot(f, f) * 60.0) * 0.55 + exp(-dot(f, f) * 9.0) * 0.30);
    }

    // The lamp breathes.
    vec2 l = (uv - uLamp) * vec2(shape, 1.0);
    c += vec3(0.32, 0.15, 0.04) * uPainted * exp(-dot(l, l) * 14.0) * (0.35 + 0.10 * sin(uTime * 1.9) + 0.05 * sin(uTime * 5.3));

#ifndef LIGHT
    vec2 p = vec2(vAt.x * uAspect, vAt.y);
    for (int i = 0; i < 10; i++) {
        float s = float(i);
        vec2 at = vec2(fract(hash(vec2(s, 1.0)) + uTime * 0.006 * (hash(vec2(s, 2.0)) - 0.4)),
                       fract(hash(vec2(s, 3.0)) - uTime * 0.008 * (0.4 + hash(vec2(s, 4.0)))));
        vec2 d = p - vec2(mix(-0.3, uAspect, at.x), mix(-0.3, 1.0, at.y));
        c += vec3(0.95, 0.72, 0.42) * smoothstep(0.010, 0.002, length(d)) * 0.20 * (0.5 + 0.5 * sin(uTime * 0.7 + s * 2.4));
    }

#endif

    // Under the board it is dark, so the words there read well.
    c *= mix(mix(0.22, 1.0, smoothstep(uFloor - 0.30, uFloor + 0.05, vAt.y)), 1.0, smoothstep(0.0, 0.35, uNear));
    c *= mix(1.0, 0.80, uBlur) * (1.0 - 0.28 * (1.0 - uNear) * smoothstep(0.6, 1.5, length(vAt * vec2(0.85, 0.95))));
    c *= uDim;
#ifdef LIGHT
    outColour = vec4(max(c, 0.0), 1.0);
#else
    outColour = vec4(max(c, 0.0) + (hash(gl_FragCoord.xy) - 0.5) / 160.0, 1.0);
#endif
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
