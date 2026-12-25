/*
    FITA Mirror. Copyright (C) 2026 Diego Mussi. GPL-3.0.

    Fits the game in the middle of the screen and fills what is left with its
    own edges: mirrored, softened and dimmed, behind a thin dark line.
    For the "gl" video driver. One pass; only the bars cost anything.
*/

#pragma parameter FM_TITLE "=== FITA Mirror ===" 0.0 0.0 1.0 1.0
#pragma parameter FM_LINE "Dark line, width" 4.0 0.0 20.0 1.0
#pragma parameter FM_SHADE "Shadow beside the line" 0.45 0.0 1.0 0.05
#pragma parameter FM_LIGHT "Reflection, brightness" 0.55 0.0 1.0 0.05
#pragma parameter FM_FADE "Reflection, darker outwards" 0.35 0.0 1.0 0.05
#pragma parameter FM_BLUR "Reflection, blur" 1.4 0.0 6.0 0.1
#pragma parameter FM_GRID "Screen grid on the game" 0.0 0.0 1.0 0.05
#pragma parameter FM_WHOLE "Whole pixels only (smaller, sharper game)" 0.0 0.0 1.0 1.0
#pragma parameter FM_SHAPE "Shape (0 = automatic, 1 = 4:3, 2 = square pixels)" 0.0 0.0 2.0 1.0

#ifdef GL_ES
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
#endif

#if __VERSION__ >= 130
#define IN_V in
#define IN_F in
#define OUT_V out
#define SAMPLE texture
#else
#define IN_V attribute
#define IN_F varying
#define OUT_V varying
#define SAMPLE texture2D
#endif

uniform vec2 OutputSize;
uniform vec2 TextureSize;
uniform vec2 InputSize;

#ifdef PARAMETER_UNIFORM
uniform float FM_LINE;
uniform float FM_SHADE;
uniform float FM_LIGHT;
uniform float FM_FADE;
uniform float FM_BLUR;
uniform float FM_GRID;
uniform float FM_WHOLE;
uniform float FM_SHAPE;
#else
#define FM_LINE 4.0
#define FM_SHADE 0.45
#define FM_LIGHT 0.55
#define FM_FADE 0.35
#define FM_BLUR 1.4
#define FM_GRID 0.0
#define FM_WHOLE 0.0
#define FM_SHAPE 0.0
#endif

#if defined(VERTEX)

IN_V vec4 VertexCoord;
IN_V vec4 TexCoord;
OUT_V vec2 vTexCoord;
OUT_V vec2 vSize;
uniform mat4 MVPMatrix;

void main() {
    gl_Position = MVPMatrix * VertexCoord;
    vTexCoord = TexCoord.xy * TextureSize / InputSize;
    vec2 px = InputSize;
    vec2 room = OutputSize;
    // Handhelds have square pixels; a console drew for a 4:3 television.
    float shape = px.x / px.y;
    bool tv = FM_SHAPE > 1.5 ? false : FM_SHAPE > 0.5 ? true : px.y > 191.0 && shape > 1.0 && abs(shape - 1.7778) > 0.06;
    if (tv) shape = 4.0 / 3.0;
    float tall = min(room.y, room.x / shape);
    if (FM_WHOLE > 0.5) tall = max(1.0, floor(tall / px.y + 0.001)) * px.y;
    // The game's size on the screen, in the screen's own pixels.
    vSize = floor(vec2(tall * shape, tall) + 0.5);
}

#elif defined(FRAGMENT)

#if __VERSION__ >= 130
out vec4 FITA_OUT;
#else
#define FITA_OUT gl_FragColor
#endif

IN_F vec2 vTexCoord;
IN_F vec2 vSize;
uniform sampler2D Texture;

// The game may fill only a corner of its texture: never look past it.
vec3 look(vec2 uv) {
    vec2 at = clamp(uv * InputSize, vec2(0.5), InputSize - 0.5);
    return SAMPLE(Texture, at / TextureSize).rgb;
}

// Pixels stay square and sharp at any size: only their edges are blended.
vec3 crisp(vec2 uv, vec2 each) {
    vec2 at = uv * InputSize - 0.5;
    vec2 whole = floor(at);
    vec2 part = clamp((at - whole - 0.5) * max(each, vec2(1.0)) + 0.5, 0.0, 1.0);
    return look( (whole + 0.5 + part) / InputSize);
}

// There and back again, for bars wider than the game.
vec2 fold(vec2 uv) { return 1.0 - abs(1.0 - mod(uv, 2.0)); }

void main() {
    vec2 room = OutputSize;
    vec2 at = vTexCoord * room;
    vec2 from = floor((room - vSize) * 0.5);
    vec2 uv = (at - from) / vSize;
    vec2 each = vSize * (1.0 / InputSize);
    vec2 off = max(max(from - at, at - (from + vSize)), 0.0);
    float away = max(off.x, off.y);

    if (away <= 0.0) {
        vec3 c = crisp(uv, each);
        if (FM_GRID > 0.0) {
            vec2 cell = fract(uv * InputSize);
            vec2 edge = min(cell, 1.0 - cell) * each;
            float gap = 1.0 - smoothstep(0.35, 1.1, min(edge.x, edge.y));
            // Too few screen pixels for a grid: it would only darken.
            c *= 1.0 - smoothstep(2.0, 4.0, min(each.x, each.y)) * gap * FM_GRID * 0.6;
        }
        FITA_OUT = vec4(c, 1.0);
        return;
    }

    vec3 sum = vec3(0.0);
    float weight = 0.0;
    // It loses its focus as it leaves the edge.
    float soft = FM_BLUR * (0.55 + 0.45 * smoothstep(0.0, 60.0, away));
    for (int y = 0; y < 5; y++) for (int x = 0; x < 5; x++) {
        vec2 step_ = vec2(float(x), float(y)) - 2.0;
        float w = exp(-dot(step_, step_) * 0.35);
        sum += w * look( fold(uv + step_ * soft * (1.0 / InputSize) * 0.8));
        weight += w;
    }
    vec3 c = sum / weight;

    vec2 bar = max((room - vSize) * 0.5, vec2(1.0));
    float far = clamp(max(off.x / bar.x, off.y / bar.y), 0.0, 1.0);
    c *= FM_LIGHT * (1.0 - FM_FADE * far);
    float past = away - FM_LINE;
    c *= 1.0 - FM_SHADE * exp(-max(past, 0.0) / 14.0);
    if (FM_LINE > 0.0) c *= clamp(past, 0.0, 1.0);
    FITA_OUT = vec4(c, 1.0);
}

#endif
