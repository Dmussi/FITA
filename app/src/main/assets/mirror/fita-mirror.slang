#version 450

/*
    FITA Mirror. Copyright (C) 2026 Diego Mussi. GPL-3.0.

    Fits the game in the middle of the screen and fills what is left with its
    own edges: mirrored, softened and dimmed, behind a thin dark line. The game
    itself can look like the screen it was made for: dots, an LCD, a television.
    One pass; only the bars cost anything.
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

layout(push_constant) uniform Push {
    vec4 SourceSize;
    vec4 OriginalSize;
    vec4 OutputSize;
    uint Rotation;
    float FM_LINE;
    float FM_SHADE;
    float FM_LIGHT;
    float FM_FADE;
    float FM_BLUR;
    float FM_LOOK;
    float FM_GRID;
    float FM_WHOLE;
    float FM_PLACE;
    float FM_SHAPE;
    float FM_COLOR;
    float FM_SHADOWS;
    float FM_WARM;
} param;

layout(std140, set = 0, binding = 0) uniform UBO { mat4 MVP; } global;

#pragma stage vertex
layout(location = 0) in vec4 Position;
layout(location = 1) in vec2 TexCoord;
layout(location = 0) out vec2 vTexCoord;
layout(location = 1) out vec2 vSize;

// Some games are played with the device on its side.
vec2 roomy() { return (param.Rotation & 1u) == 1u ? param.OutputSize.yx : param.OutputSize.xy; }

void main() {
    gl_Position = global.MVP * Position;
    vTexCoord = TexCoord;
    vec2 px = param.OriginalSize.xy;
    vec2 room = roomy();
    // Handhelds have square pixels; a console drew for a 4:3 television.
    float shape = px.x / px.y;
    bool tv = param.FM_SHAPE > 1.5 ? false : param.FM_SHAPE > 0.5 ? true : px.y > 191.0 && shape > 1.0 && abs(shape - 1.7778) > 0.06;
    if (tv) shape = 4.0 / 3.0;
    float tall = min(room.y, room.x / shape);
    if (param.FM_WHOLE > 0.5) tall = max(1.0, floor(tall / px.y + 0.001)) * px.y;
    // The game's size on the screen, in the screen's own pixels.
    vSize = floor(vec2(tall * shape, tall) + 0.5);
    // Where the bars stay black, RetroArch has measured the game already.
    if (param.FM_SHAPE > 2.5) vSize = room;
}

#pragma stage fragment
layout(location = 0) in vec2 vTexCoord;
layout(location = 1) in vec2 vSize;
layout(location = 0) out vec4 FragColor;
layout(set = 0, binding = 2) uniform sampler2D Source;
// The game's picture before any other shader: a reflection shows no grid or scanlines.
layout(set = 0, binding = 3) uniform sampler2D Original;

vec2 roomy() { return (param.Rotation & 1u) == 1u ? param.OutputSize.yx : param.OutputSize.xy; }

// Pixels stay square and sharp at any size: only their edges are blended.
vec3 crisp(vec2 uv, vec2 each) {
    vec2 at = uv * param.SourceSize.xy - 0.5;
    vec2 whole = floor(at);
    vec2 part = clamp((at - whole - 0.5) * max(each, vec2(1.0)) + 0.5, 0.0, 1.0);
    return texture(Source, (whole + 0.5 + part) * param.SourceSize.zw).rgb;
}

// Another shader may have drawn the game finer than it is shown here, with a grid or
// scanlines of its own: averaged over each screen pixel, those stay even.
vec3 shown(vec2 uv, vec2 each) {
    if (min(each.x, each.y) > 0.99) return crisp(uv, each);
    vec3 sum = vec3(0.0);
    for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) sum += texture(Source, uv + (vec2(float(x), float(y)) - 1.5) * 0.25 / vSize).rgb;
    return sum / 16.0;
}

const float TURN = 6.2831853;
// How much of a wave is left when a screen pixel covers this much of it: fine
// patterns fade away instead of beating with the screen's own pixels.
float left_(float w) { w = clamp(w, 0.001, 1.0) * 3.1415927; return sin(w) / w; }

// A television draws soft along a line, and lines apart.
vec3 along(vec2 uv, vec2 each) {
    if (min(each.x, each.y) < 0.99) return shown(uv, each);
    vec2 at = uv * param.SourceSize.xy - 0.5;
    vec2 whole = floor(at);
    vec2 part = clamp((at - whole - 0.5) * vec2(1.5, max(each.y, 1.0)) + 0.5, 0.0, 1.0);
    return texture(Source, (whole + 0.5 + part) * param.SourceSize.zw).rgb;
}

// The kind of screen the game was made for. Only the game gets it, never its reflection.
vec3 screen(vec2 uv, vec2 at, vec2 each) {
    vec2 px = param.OriginalSize.xy;
    vec2 cell = vSize / px;
    vec2 p = fract(uv * px);
    float k = param.FM_GRID;
    if (param.FM_LOOK < 1.5) {
        vec3 c = shown(uv, each);
        vec2 edge = min(p, 1.0 - p) * cell;
        float gap = 1.0 - smoothstep(0.35, 1.1, min(edge.x, edge.y));
        // Too few screen pixels for a grid: it would only darken.
        return c * (1.0 - smoothstep(2.0, 4.0, min(cell.x, cell.y)) * gap * k * 0.6);
    }
    vec3 c = param.FM_LOOK > 4.5 ? along(uv, each) : shown(uv, each);
    c = pow(c, vec3(2.2));
    if (param.FM_LOOK < 2.5) {
        // Round dots, dark between them.
        float small = min(cell.x, cell.y);
        float r = small * mix(0.62, 0.47, k);
        float dot_ = 1.0 - smoothstep(r - 0.6, r + 0.6, length((p - 0.5) * cell));
        c *= mix(1.0, mix(1.0 - 0.9 * k, 1.0 + 0.25 * k, dot_), smoothstep(2.0, 4.0, small));
    } else if (param.FM_LOOK < 3.5) {
        // Each pixel is a red, a green and a blue stripe.
        vec3 stripe = cos(TURN * (p.x - vec3(0.1667, 0.5, 0.8333)));
        c *= 1.0 + 0.75 * k * left_(1.0 / cell.x) * stripe;
        c *= (1.0 + 0.3 * k) * (1.0 - 0.6 * k * left_(1.0 / cell.y) * (0.5 + 0.5 * cos(TURN * p.y)));
    } else {
        // A picture this tall was drawn in two halves: a television shows half its lines.
        float lines = px.y > 300.0 ? px.y * 0.5 : px.y;
        float dark = left_(lines / vSize.y) * (0.5 + 0.5 * cos(TURN * fract(uv.y * lines)));
        if (param.FM_LOOK < 4.5) c *= (1.0 + 0.3 * k) * (1.0 - 0.85 * k * dark);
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
    if (param.FM_SHADOWS != 0.0) c = pow(max(c, vec3(0.0)), vec3(exp2(-0.8 * param.FM_SHADOWS)));
    if (param.FM_COLOR != 1.0) c = mix(vec3(dot(c, vec3(0.299, 0.587, 0.114))), c, param.FM_COLOR);
    if (param.FM_WARM != 0.0) {
        vec3 tint = vec3(1.0 + 0.16 * param.FM_WARM, 1.0 + 0.02 * param.FM_WARM, 1.0 - 0.28 * param.FM_WARM);
        // As bright as before.
        c *= tint / dot(tint, vec3(0.299, 0.587, 0.114));
    }
    return clamp(c, 0.0, 1.0);
}

void main() {
    vec2 room = roomy();
    vec2 at = vTexCoord * room;
    vec2 from = floor((room - vSize) * vec2(0.5, param.FM_PLACE));
    vec2 uv = (at - from) / vSize;
    vec2 each = vSize * param.SourceSize.zw;
    vec2 off = max(max(from - at, at - (from + vSize)), 0.0);
    float away = max(off.x, off.y);

    if (away <= 0.0) {
        FragColor = vec4(tone(param.FM_GRID > 0.0 ? screen(uv, at, each) : shown(uv, each)), 1.0);
        return;
    }

    vec3 sum = vec3(0.0);
    float weight = 0.0;
    // It loses its focus as it leaves the edge.
    float soft = param.FM_BLUR * (0.55 + 0.45 * smoothstep(0.0, 60.0, away));
    for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) {
        vec2 step_ = vec2(float(x), float(y));
        float w = exp(-dot(step_, step_) * 0.35);
        sum += w * texture(Original, fold(uv + step_ * soft * param.OriginalSize.zw * 0.8)).rgb;
        weight += w;
    }
    vec3 c = tone(sum / weight);

    // The two bars can be of different sizes.
    vec2 bar = max(mix(room - vSize - from, from, vec2(lessThan(at, from))), vec2(1.0));
    float far = clamp(max(off.x / bar.x, off.y / bar.y), 0.0, 1.0);
    c *= param.FM_LIGHT * (1.0 - param.FM_FADE * far);
    float past = away - param.FM_LINE;
    c *= 1.0 - param.FM_SHADE * exp(-max(past, 0.0) / 14.0);
    if (param.FM_LINE > 0.0) c *= clamp(past, 0.0, 1.0);
    FragColor = vec4(c, 1.0);
}
