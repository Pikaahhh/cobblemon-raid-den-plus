#version 150

// The faceted crystal look of a Terastallized Pokémon.

uniform float GameTime;
uniform vec3 Tint;
uniform vec3 Glow;
uniform int Mode;
uniform int Stellar;
uniform float TypeMix;
uniform float Keep;

uniform sampler2D Sampler0;

in vec2 vUv;
in vec3 vNormal;
in vec3 vPos;
in float vLight;
in vec3 vSide;

out vec4 FragColor;

const float TAU = 6.28318;
const float FADE = 0.55;
const float BALL_MIX = 0.95;
const float APART = 1.25;

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

vec3 unit(vec3 v) {
    return v / max(length(v), 1e-6);
}

float mirrored(vec3 r) {
    return sin(5.0 * r.x + 1.3) * sin(4.4 * r.y + 0.7) + sin(5.6 * r.z + 2.1) * sin(3.2 * r.x - 1.9 * r.y + 0.4);
}

float other(vec2 p, vec2 size, vec3 base) {
    vec4 c = textureLod(Sampler0, p / size, 0.0);
    vec3 d = abs(c.rgb - base) * step(0.5, c.a);
    return max(d.r, max(d.g, d.b));
}

void main() {
    vec2 size = vec2(textureSize(Sampler0, 0));
    bool ball = Mode == 7;
    float S = ball ? 5.0 : 6.0;
    vec2 t = ball ? vSide.xy : vUv * size;
    vec3 px = dFdx(vPos);
    vec3 py = dFdy(vPos);
    vec2 tx = dFdx(t);
    vec2 ty = dFdy(t);
    float area = tx.x * ty.y - tx.y * ty.x;
    vec3 T = vec3(0.0);
    vec3 B = vec3(0.0);
    if (abs(area) > 1e-12) {
        T = (px * ty.y - py * tx.y) / area;
        B = (py * tx.x - px * ty.x) / area;
    }

    vec4 tex = textureLod(Sampler0, vUv, 0.0);
    if (tex.a < (Mode == 1 || Mode == 5 || Mode == 6 ? 0.02 : 0.5)) discard;
    vec3 base = tex.rgb;
    if (ball) base = mix(base, vec3(0.62 + 0.3 * dot(base, vec3(0.299, 0.587, 0.114))), FADE);
    vec2 tc = floor(t) + 0.5;
    vec3 glow = Glow;
    vec3 white = vec3(1.0);
    float keep = min(Keep, 1.0);

    vec2 cell = floor(tc / S);
    vec2 l = floor(tc - cell * S);
    vec2 seed = ball ? cell + floor(vSide.z + 0.5) * vec2(7.0, 13.0) : cell;
    bool flip = hash(seed + vec2(5.0, 9.0)) > 0.5;
    float cut = (flip ? S - 1.0 - l.x : l.x) + l.y;
    float tri = step(S - 1.0, cut);
    float id = hash(seed * 2.0 + vec2(tri, tri * 3.0) + vec2(11.0, 4.0));
    float id2 = hash(seed * 3.0 + vec2(tri * 7.0, tri) + vec2(2.0, 31.0));
    vec2 lean = (tri > 0.5 ? 0.35 : -0.35) * vec2(flip ? -1.0 : 1.0, 1.0);
    vec3 N = unit(vNormal);
    vec3 facetN = unit(N + unit(T) * lean.x + unit(B) * lean.y);
    vec2 toMiddle = (cell + 0.5) * S - t;
    vec3 R = reflect(unit(vPos + T * toMiddle.x + B * toMiddle.y), facetN);
    if (Stellar == 1) glow = 0.55 + 0.45 * cos(TAU * (id * 0.6 + dot(R, vec3(0.5, 0.3, 0.2)) * 0.6 + vec3(0.0, 0.333, 0.667)));
    if (Mode >= 3 && Mode <= 6) glow = mix(glow, white, 0.8 * keep);

    if (Mode == 4 || Mode == 6) {
        FragColor = vec4(glow * 0.85 + 0.15, vLight);
        return;
    }
    if (Mode == 3 || Mode == 5) {
        FragColor = vec4(glow * 0.72 + 0.16, 1.0);
        return;
    }
    float mark = 0.0;
    for (int j = -2; j <= 2 && !ball; j++) {
        for (int i = -2; i <= 2; i++) {
            int far = abs(i) + abs(j);
            if (far > 0 && far <= 2) mark = max(mark, other(tc + vec2(float(i), float(j)), size, base));
        }
    }
    mark = max(step(0.36, mark), step(1.5, Keep));

    vec3 pale = glow * 0.45 + 0.55;
    vec3 tint = Tint;
    float most = max(tint.r, max(tint.g, tint.b));
    float least = min(tint.r, min(tint.g, tint.b));
    float own = 0.22;
    if (Stellar == 0) own += 0.28 * (1.0 - clamp((most - least) / 0.5, 0.0, 1.0));
    if (Mode == 2) own = 0.10;
    own *= (1.0 - 0.6 * mark) * (1.0 - 0.7 * keep);
    vec3 c = base * 0.80 + 0.10 + 0.07 * base / max(max(base.r, max(base.g, base.b)), 0.05);
    c = mix(c, pale * (0.25 + 0.75 * sqrt(dot(base, vec3(0.299, 0.587, 0.114)))) * 1.12, own);

    if (Mode != 2) {
        vec3 hue = pow(glow / max(max(glow.r, max(glow.g, glow.b)), 0.05), vec3(1.8));
        vec3 typed = hue * (0.22 + 0.92 * dot(c, vec3(0.299, 0.587, 0.114)));
        c = mix(c, typed, (ball ? BALL_MIX : TypeMix * (1.0 - 0.85 * keep)) * (1.0 - 0.6 * mark));
    }

    float lit = floor(clamp((id * 0.55 + (dot(facetN, normalize(vec3(0.4, 0.85, 0.45))) * 0.5 + 0.5) * 0.55) * 5.0, 0.0, 4.0));
    float shade = lit < 2.0 ? 0.8 + lit * 0.1 : lit < 4.0 ? 0.8 + lit * 0.1 : 1.22;
    if (ball) {
        c *= 1.0 - APART * (lit < 0.5 ? 0.46 : lit < 1.5 ? 0.28 : lit < 2.5 ? 0.10 : 0.0);
        c = mix(c, glow * 0.8 + 0.2, APART * (lit > 3.5 ? 0.6 : lit > 2.5 ? 0.25 : 0.0));
    } else c *= 1.0 + (shade - 1.0) * (1.0 - 0.7 * mark);

    vec3 sheen = id2 < 0.333 ? vec3(0.55, 1.0, 0.85) : id2 < 0.667 ? vec3(1.0, 0.62, 0.9) : vec3(0.6, 0.8, 1.0);
    c = mix(c, sheen, step(0.55, fract(id2 * 7.0)) * 0.16 * (1.0 - mark));

    float e = mirrored(R);
    float flash = (step(0.35, e) * 0.30 + step(0.8, e) * 0.42) * step(0.25, id) * (1.0 - 0.85 * mark);
    flash *= 1.0 - 0.45 * dot(base, vec3(0.299, 0.587, 0.114));
    if (ball) flash *= 0.6;
    c += max(1.0 - c, 0.0) * flash * (0.8 + 0.2 * pale);

    if (abs(cut - (S - 1.0)) < 0.5 && id > 0.35) c += max(1.0 - c, 0.0) * (ball ? 0.6 : 0.38) * (1.0 - mark);

    float edge = 1.0 - abs(dot(N, unit(vPos)));
    edge = floor(pow(clamp(edge, 0.0, 1.0), 2.5) * 4.0 + 0.5) / 4.0;
    c = mix(c, pale, clamp(edge * 0.75, 0.0, 1.0));

    float beat = fract(GameTime * 1200.0 * 0.3 + hash(seed + vec2(3.0, 9.0)) * 7.0);
    vec2 away = abs(floor(tc) - floor(cell * S + S * 0.5));
    if (hash(seed + vec2(6.0, 13.0)) > 0.72 && beat < 0.16 && away.x + away.y < (abs(beat - 0.08) < 0.045 ? 1.5 : 0.5)) c = white;

    FragColor = vec4(clamp(c, 0.0, 1.0), Mode == 1 ? tex.a : 1.0);
}
