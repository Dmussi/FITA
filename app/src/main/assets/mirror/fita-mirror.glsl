/*
    FITA Mirror. Copyright (C) 2026 Diego Mussi. GPL-3.0.

    Fits the game in the middle of the screen and fills what is left with its
    own edges: mirrored, softened and dimmed, behind a thin dark line. The game
    itself can look like the screen it was made for: dots, an LCD, a television.
    For the "gl" video driver. One pass; only the bars cost anything.
*/

#pragma parameter FM_TITLE "=== FITA Mirror ===" 0.0 0.0 1.0 1.0
#pragma parameter FM_LINE "Dark line, width" 4.0 0.0 20.0 1.0
#pragma parameter FM_SHADE "Shadow beside the line" 0.45 0.0 1.0 0.05
#pragma parameter FM_LIGHT "Reflection, brightness" 0.55 0.0 1.0 0.05
#pragma parameter FM_FADE "Reflection, darker outwards" 0.35 0.0 1.0 0.05
#pragma parameter FM_BLUR "Reflection, blur" 1.4 0.0 6.0 0.1
#pragma parameter FM_LOOK "Screen (1 grid, 2 dots, 3 LCD, 4 scanlines, 5 CRT)" 1.0 1.0 5.0 1.0
#pragma parameter FM_GRID "Screen, strength" 0.0 0.0 1.0 0.05
#pragma parameter FM_WHOLE "Whole pixels only (smaller, sharper game)" 0.0 0.0 1.0 1.0
#pragma parameter FM_PLACE "Place (0 = top, 0.5 = middle, 1 = bottom)" 0.5 0.0 1.0 0.05
#pragma parameter FM_SHAPE "Shape (0 = automatic, 1 = 4:3, 2 = square pixels, 3 = all there is)" 0.0 0.0 3.0 1.0
#pragma parameter FM_COLOR "Color (0 = grey, 1 = as it is)" 1.0 0.0 2.0 0.05
#pragma parameter FM_SHADOWS "Shadows (lighter above 0)" 0.0 -1.0 1.0 0.05
#pragma parameter FM_WARM "Warmth (cooler below 0)" 0.0 -1.0 1.0 0.05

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
uniform vec2 OrigTextureSize;
uniform vec2 OrigInputSize;

#ifdef PARAMETER_UNIFORM
uniform float FM_LINE;
uniform float FM_SHADE;
uniform float FM_LIGHT;
uniform float FM_FADE;
uniform float FM_BLUR;
uniform float FM_LOOK;
uniform float FM_GRID;
uniform float FM_WHOLE;
uniform float FM_PLACE;
uniform float FM_SHAPE;
uniform float FM_COLOR;
uniform float FM_SHADOWS;
uniform float FM_WARM;
#else
#define FM_LINE 4.0
#define FM_SHADE 0.45
#define FM_LIGHT 0.55
#define FM_FADE 0.35
#define FM_BLUR 1.4
#define FM_LOOK 1.0
#define FM_GRID 0.0
#define FM_WHOLE 0.0
#define FM_PLACE 0.5
#define FM_SHAPE 0.0
#define FM_COLOR 1.0
#define FM_SHADOWS 0.0
#define FM_WARM 0.0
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
    vec2 px = OrigInputSize.x > 0.5 ? OrigInputSize : InputSize;
    vec2 room = OutputSize;
    // Handhelds have square pixels; a console drew for a 4:3 television.
    float shape = px.x / px.y;
    bool tv = FM_SHAPE > 1.5 ? false : FM_SHAPE > 0.5 ? true : px.y > 191.0 && shape > 1.0 && abs(shape - 1.7778) > 0.06;
    if (tv) shape = 4.0 / 3.0;
    float tall = min(room.y, room.x / shape);
    if (FM_WHOLE > 0.5) tall = max(1.0, floor(tall / px.y + 0.001)) * px.y;
    // The game's size on the screen, in the screen's own pixels.
    vSize = floor(vec2(tall * shape, tall) + 0.5);
    // Where the bars stay black, RetroArch has measured the game already.
    if (FM_SHAPE > 2.5) vSize = room;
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
// The game's picture before any other shader: a reflection shows no grid or scanlines.
uniform sampler2D OrigTexture;

// The game may fill only a corner of its texture: never look past it.
vec2 firstSize() { return OrigInputSize.x > 0.5 ? OrigInputSize : InputSize; }

vec3 look(vec2 uv) {
    vec2 at = clamp(uv * InputSize, vec2(0.5), InputSize - 0.5);
    return SAMPLE(Texture, at / TextureSize).rgb;
}
vec3 bare(vec2 uv) {
    vec2 at = clamp(uv * firstSize(), vec2(0.5), firstSize() - 0.5);
    return OrigInputSize.x > 0.5 ? SAMPLE(OrigTexture, at / OrigTextureSize).rgb : SAMPLE(Texture, at / TextureSize).rgb;
}

// Pixels stay square and sharp at any size: only their edges are blended.
vec3 crisp(vec2 uv, vec2 each) {
    vec2 at = uv * InputSize - 0.5;
    vec2 whole = floor(at);
    vec2 part = clamp((at - whole - 0.5) * max(each, vec2(1.0)) + 0.5, 0.0, 1.0);
    return look( (whole + 0.5 + part) / InputSize);
}

// Another shader may have drawn the game finer than it is shown here, with a grid or
// scanlines of its own: averaged over each screen pixel, those stay even.
vec3 shown(vec2 uv, vec2 each) {
    if (min(each.x, each.y) > 0.99) return crisp(uv, each);
    vec3 sum = vec3(0.0);
    for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) sum += look(uv + (vec2(float(x), float(y)) - 1.5) * 0.25 / vSize);
    return sum / 16.0;
}

const float TURN = 6.2831853;
// How much of a wave is left when a screen pixel covers this much of it: fine
// patterns fade away instead of beating with the screen's own pixels.
float left_(float w) { w = clamp(w, 0.001, 1.0) * 3.1415927; return sin(w) / w; }

// A television draws soft along a line, and lines apart.
vec3 along(vec2 uv, vec2 each) {
    if (min(each.x, each.y) < 0.99) return shown(uv, each);
    vec2 at = uv * InputSize - 0.5;
    vec2 whole = floor(at);
    vec2 part = clamp((at - whole - 0.5) * vec2(1.5, max(each.y, 1.0)) + 0.5, 0.0, 1.0);
    return look((whole + 0.5 + part) / InputSize);
}

// The kind of screen the game was made for. Only the game gets it, never its reflection.
vec3 screen(vec2 uv, vec2 at, vec2 each) {
    vec2 px = firstSize();
    vec2 cell = vSize / px;
    vec2 p = fract(uv * px);
    float k = FM_GRID;
    if (FM_LOOK < 1.5) {
        vec3 c = shown(uv, each);
        vec2 edge = min(p, 1.0 - p) * cell;
        float gap = 1.0 - smoothstep(0.35, 1.1, min(edge.x, edge.y));
        // Too few screen pixels for a grid: it would only darken.
        return c * (1.0 - smoothstep(2.0, 4.0, min(cell.x, cell.y)) * gap * k * 0.6);
    }
    vec3 c = FM_LOOK > 4.5 ? along(uv, each) : shown(uv, each);
    c = pow(c, vec3(2.2));
    if (FM_LOOK < 2.5) {
        // Round dots, dark between them.
        float small = min(cell.x, cell.y);
        float r = small * mix(0.62, 0.47, k);
        float dot_ = 1.0 - smoothstep(r - 0.6, r + 0.6, length((p - 0.5) * cell));
        c *= mix(1.0, mix(1.0 - 0.9 * k, 1.0 + 0.25 * k, dot_), smoothstep(2.0, 4.0, small));
    } else if (FM_LOOK < 3.5) {
        // Each pixel is a red, a green and a blue stripe.
        vec3 stripe = cos(TURN * (p.x - vec3(0.1667, 0.5, 0.8333)));
        c *= 1.0 + 0.75 * k * left_(1.0 / cell.x) * stripe;
        c *= (1.0 + 0.3 * k) * (1.0 - 0.6 * k * left_(1.0 / cell.y) * (0.5 + 0.5 * cos(TURN * p.y)));
    } else {
        // A picture this tall was drawn in two halves: a television shows half its lines.
        float lines = px.y > 300.0 ? px.y * 0.5 : px.y;
        float dark = left_(lines / vSize.y) * (0.5 + 0.5 * cos(TURN * fract(uv.y * lines)));
        if (FM_LOOK < 4.5) c *= (1.0 + 0.3 * k) * (1.0 - 0.85 * k * dark);
        else {
            // Bright lines are thicker.
            float bright = max(c.r, max(c.g, c.b));
            c *= 1.0 - k * mix(0.95, 0.55, bright) * dark;
            float stripe = mod(floor(at.x), 3.0);
            vec3 glass = stripe < 0.5 ? vec3(2.0, -1.0, -1.0) : stripe < 1.5 ? vec3(-1.0, 2.0, -1.0) : vec3(-1.0, -1.0, 2.0);
            c *= (1.0 + 0.45 * k) * (1.0 + 0.2 * k * glass);
            vec2 in_ = uv * (1.0 - uv);
            c *= pow(clamp(16.0 * in_.x * in_.y, 0.0, 1.0), 0.12 * k);
        }
    }
    return pow(clamp(c, 0.0, 1.0), vec3(0.45455));
}

// There and back again, for bars wider than the game.
vec2 fold(vec2 uv) { return 1.0 - abs(1.0 - mod(uv, 2.0)); }

// The player's own colors, on the game and its reflection alike. Untouched they cost nothing.
vec3 tone(vec3 c) {
    if (FM_SHADOWS != 0.0) c = pow(max(c, vec3(0.0)), vec3(exp2(-0.8 * FM_SHADOWS)));
    if (FM_COLOR != 1.0) c = mix(vec3(dot(c, vec3(0.299, 0.587, 0.114))), c, FM_COLOR);
    if (FM_WARM != 0.0) {
        vec3 tint = vec3(1.0 + 0.16 * FM_WARM, 1.0 + 0.02 * FM_WARM, 1.0 - 0.28 * FM_WARM);
        // As bright as before.
        c *= tint / dot(tint, vec3(0.299, 0.587, 0.114));
    }
    return clamp(c, 0.0, 1.0);
}

void main() {
    vec2 room = OutputSize;
    vec2 at = vTexCoord * room;
    vec2 from = floor((room - vSize) * vec2(0.5, FM_PLACE));
    vec2 uv = (at - from) / vSize;
    vec2 each = vSize * (1.0 / InputSize);
    vec2 off = max(max(from - at, at - (from + vSize)), 0.0);
    float away = max(off.x, off.y);

    if (away <= 0.0) {
        FITA_OUT = vec4(tone(FM_GRID > 0.0 ? screen(uv, at, each) : shown(uv, each)), 1.0);
        return;
    }

    vec3 sum = vec3(0.0);
    float weight = 0.0;
    // It loses its focus as it leaves the edge.
    float soft = FM_BLUR * (0.55 + 0.45 * smoothstep(0.0, 60.0, away));
    for (int y = 0; y < 5; y++) for (int x = 0; x < 5; x++) {
        vec2 step_ = vec2(float(x), float(y)) - 2.0;
        float w = exp(-dot(step_, step_) * 0.35);
        sum += w * bare(fold(uv + step_ * soft / firstSize() * 0.8));
        weight += w;
    }
    vec3 c = tone(sum / weight);

    // The two bars can be of different sizes.
    vec2 bar = max(mix(room - vSize - from, from, vec2(lessThan(at, from))), vec2(1.0));
    float far = clamp(max(off.x / bar.x, off.y / bar.y), 0.0, 1.0);
    c *= FM_LIGHT * (1.0 - FM_FADE * far);
    float past = away - FM_LINE;
    c *= 1.0 - FM_SHADE * exp(-max(past, 0.0) / 14.0);
    if (FM_LINE > 0.0) c *= clamp(past, 0.0, 1.0);
    FITA_OUT = vec4(c, 1.0);
}

#endif
