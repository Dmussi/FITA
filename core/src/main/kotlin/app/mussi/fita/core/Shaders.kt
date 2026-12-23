package app.mussi.fita.core

/** FITA's own light: a dark room, one wide lamp above, a cool one to the side. */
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
uniform int uSurface;
uniform bool uHasPicture;
uniform sampler2D uPicture;
in vec3 vPlace;
in vec3 vNormal;
in vec2 vUv;
out vec4 outColour;

vec3 linear(vec3 c) { return c * c * (c * 0.305 + 0.695); }

// What a shiny part sees when it looks along r.
vec3 room(vec3 r, float blur) {
    float edge = mix(0.03, 0.45, blur);
    vec3 c = mix(vec3(0.020, 0.022, 0.030), vec3(0.10, 0.11, 0.14), smoothstep(-0.4, 1.0, r.y));
    c += uGlow * 0.30 * smoothstep(0.1, -0.7, r.y);
    float lamp = smoothstep(0.62 - edge, 0.62 + edge, r.y) * smoothstep(0.85 + edge, 0.55 - edge, abs(r.x));
    c += vec3(1.30, 1.24, 1.14) * lamp;
    float strip = smoothstep(0.13 + edge, 0.02, abs(r.x + 0.72)) * smoothstep(-0.5, 0.1, r.y);
    c += vec3(0.42, 0.55, 0.80) * strip;
    // A tall window behind you: the glint that slides over a cover.
    float slant = r.x - 0.16 - r.y * 0.35;
    c += vec3(0.95, 0.98, 1.05) * smoothstep(0.050 + edge, 0.030, abs(slant)) * step(0.0, r.z) * (1.0 - 0.75 * blur);
    c += vec3(0.60, 0.62, 0.66) * smoothstep(0.012 + edge, 0.004, abs(slant - 0.105)) * step(0.0, r.z) * (1.0 - 0.75 * blur);
    return c;
}

void main() {
    vec3 n = normalize(vNormal);
    vec3 v = normalize(uEye - vPlace);
    if (dot(n, v) < 0.0) n = -n;
    vec3 base = linear(uColour);
    if (uHasPicture) base = linear(texture(uPicture, vUv).rgb);

    vec3 key = normalize(vec3(-0.35, 0.80, 0.75));
    vec3 side = normalize(vec3(0.9, 0.15, 0.45));
    float lit = max(dot(n, key), 0.0) * 1.00 + max(dot(n, side), 0.0) * 0.20;
    vec3 air = mix(vec3(0.17, 0.17, 0.20), vec3(0.40, 0.42, 0.47), n.y * 0.5 + 0.5);
    vec3 c = base * (air + vec3(1.0, 0.965, 0.91) * lit);

    float graze = pow(1.0 - max(dot(n, v), 0.0), 5.0);
    vec3 r = reflect(-v, n);
    float alpha = uAlpha;
    if (uSurface == 1) {
        c += room(r, 0.55) * (0.045 + 0.50 * graze);
    } else if (uSurface == 2) {
        c += room(r, 0.10) * (0.040 + 0.60 * graze);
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
        alpha *= 0.30 * exp(-max(vPlace.y, 0.0) * 1.9);
        if (vPlace.y < 0.0) discard;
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

    /** Behind the shelf: the game's own colours, far out of focus. */
    const val ROOM_FRAGMENT = """#version 300 es
precision highp float;
uniform sampler2D uOld;
uniform sampler2D uNew;
uniform float uMix;
uniform float uFloor;
uniform float uDim;
in vec2 vAt;
out vec4 outColour;
float grain(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
void main() {
    float above = vAt.y - uFloor;
    vec2 uv = vec2(vAt.x * 0.42 + 0.5, 0.5 - (above > 0.0 ? above : -above * 0.6) * 0.36);
    vec3 c = mix(texture(uOld, uv).rgb, texture(uNew, uv).rgb, uMix);
    float grey = dot(c, vec3(0.30, 0.59, 0.11));
    c = mix(vec3(grey), c, 1.15);
    c = c / (0.40 + grey) * 0.66;
    float glow = exp(-dot(vAt * vec2(0.75, 0.95) - vec2(0.0, 0.25), vAt * vec2(0.75, 0.95) - vec2(0.0, 0.25)) * 1.5);
    c = mix(vec3(0.030, 0.032, 0.045), c, 0.24 + 0.62 * glow);
    if (above < 0.0) c *= mix(0.62, 0.30, smoothstep(0.0, -0.6, above));
    c += vec3(0.05) * exp(-abs(above) * 34.0);
    c *= uDim;
    outColour = vec4(max(c, 0.0) + (grain(gl_FragCoord.xy) - 0.5) / 160.0, 1.0);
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
