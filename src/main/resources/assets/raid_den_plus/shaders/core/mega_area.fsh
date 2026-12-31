#version 150

// The Rogue Mega arenas: their sky, curtain of light, floor lights, haze and shadows.

uniform sampler2D Sampler0;
uniform float MegaTime;
uniform vec4 Arena;
uniform float Lit;
uniform vec3 SkyDark;
uniform vec3 SkyWarm;
uniform vec3 SkyCool;
uniform vec3 SkyBright;
uniform vec3 GlowLow;
uniform vec3 GlowMid;
uniform vec3 GlowHigh;
uniform vec3 GlowLine;
uniform vec3 Haze;
uniform vec3 Place;

in vec3 rel;
in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

const float PI = 3.14159265;
const vec4 MASK = vec4(0.0, 0.0, 64.0, 48.0);
const vec4 FLOW = vec4(64.0, 0.0, 64.0, 48.0);
const vec4 TONGUE = vec4(0.0, 64.0, 192.0, 192.0);
const ivec2 CRACKS = ivec2(0, 256);
const float CRACKS_WIDE = 192.0;
const vec4 CELLS = vec4(192.0, 0.0, 128.0, 128.0);
const vec4 WISPS = vec4(320.0, 0.0, 128.0, 128.0);
const vec4 CLOUD = vec4(192.0, 128.0, 64.0, 64.0);
const float FPS = 30.0;
const float UNITS = 14.5;
const float DOME_UP = 5.0;
const int SKY = 1;
const int FLOOR_FADE = 2;
const int FLOOR_LIGHT = 3;
const int CURTAIN = 4;
const int BASE_LINE = 5;
const int HAZE = 6;
const int SHADOW = 7;
const int FLAKE = 8;
const int SPARK = 9;
const int SPARK_GLOW = 10;
const int SWIRL = 11;
const int SHEEN = 12;
const int FLOOR_DIM = 13;
const int SEA_LIGHT = 14;
const int FALL_LIGHT = 15;
const float SKY_PIXELS = 168.0;

vec3 pixel(vec4 r, ivec2 p) {
    return texelFetch(Sampler0, ivec2(r.xy) + p, 0).rgb;
}

float near(vec4 r, vec2 uv) {
    return pixel(r, ivec2(floor(fract(uv) * r.zw))).r;
}

vec3 smoothed(vec4 r, vec2 uv) {
    vec2 p = uv * r.zw - 0.5;
    vec2 f = fract(p);
    ivec2 s = ivec2(r.zw);
    ivec2 a = ivec2(mod(floor(p), r.zw));
    ivec2 b = (a + 1) % s;
    return mix(mix(pixel(r, a), pixel(r, ivec2(b.x, a.y)), f.x), mix(pixel(r, ivec2(a.x, b.y)), pixel(r, b), f.x), f.y);
}

float steps(float v, float n) {
    return floor(v * n + 0.5) / n;
}

vec3 skyPixel(vec3 d, float pixels) {
    vec3 a = abs(d);
    float m = max(a.x, max(a.y, a.z));
    vec3 c = d / m;
    vec3 q = (floor(c * pixels * 0.5) + 0.5) / (pixels * 0.5);
    return normalize(a.x == m ? vec3(sign(d.x), q.y, q.z) : a.y == m ? vec3(q.x, sign(d.y), q.z) : vec3(q.x, q.y, sign(d.z)));
}

vec3 streaks(vec3 way, float f) {
    vec3 d = skyPixel(way, SKY_PIXELS);
    float up = asin(clamp(d.y, -1.0, 1.0));
    vec2 uv = vec2(atan(d.z, d.x) / (2.0 * PI), 0.5 - up / PI);
    float top = smoothstep(1.05, 1.45, up);
    vec3 cloud = smoothed(CLOUD, uv * vec2(2.0, 4.0) - vec2(0.001, 0.001) * f);
    vec2 bend = (cloud.rg - 0.5) * vec2(0.10, 0.22);
    float cells = smoothed(CELLS, uv * vec2(1.0, 4.0) - vec2(0.0003, -0.0003) * f + bend).r;
    float wisps = smoothed(WISPS, uv * vec2(2.0, 8.0) - vec2(0.0005, -0.0005) * f + bend * 1.5).r;
    float rise = smoothstep(0.03, 0.31, up);
    float body = mix(cloud.r * (0.35 + 0.9 * cells), 0.45, top) * rise;
    float line = mix(wisps * cloud.r, 0.0, top) * rise;
    float warm = steps(smoothstep(0.35, 0.65, cloud.g), 3.0);
    float b = steps(clamp(body * 1.25 - 0.10, 0.0, 1.0), 7.0);
    float l = steps(clamp(line * 1.3 - 0.13, 0.0, 1.0), 5.0);
    return SkyDark + mix(SkyCool, SkyWarm, warm) * b + SkyBright * l;
}

float net(vec3 way, float f) {
    vec3 d = skyPixel(way, SKY_PIXELS * 2.0);
    float up = asin(clamp(d.y, -1.0, 1.0));
    if (up <= 0.02) return 0.0;
    float round = atan(d.z, d.x);
    vec2 p = up > 0.75 ? d.xz / d.y * 17.0 : vec2(round * 108.0 / (2.0 * PI) * 0.86, up * 17.0);
    vec2 s = vec2(1.0, 1.7320508);
    vec2 a = mod(p, s) - s * 0.5;
    vec2 b = mod(p - s * 0.5, s) - s * 0.5;
    vec2 h = abs(dot(a, a) < dot(b, b) ? a : b);
    float edge = max(h.x, dot(h, vec2(0.5, 0.8660254)));
    if (edge < 0.41) return 0.0;
    float patches = smoothed(CLOUD, vec2(round / (2.0 * PI) * 3.0, up * 0.9) + vec2(0.0006, 0.0004) * f).r;
    return steps(smoothstep(0.42, 0.72, patches), 4.0) * smoothstep(0.02, 0.2, up);
}

vec3 open(vec3 way, float f) {
    vec3 d = skyPixel(way, SKY_PIXELS);
    vec3 c = mix(SkyDark, SkyCool, steps(smoothstep(0.05, 0.85, d.y), 8.0));
    float murk = min(Place.y, 1.0);
    if (murk > 0.0) {
        vec3 q = d * 0.5 + 0.5;
        float a = smoothed(CLOUD, q.xz * 0.9 + q.y * 0.3 + vec2(0.0002, 0.0001) * f).r;
        float b = smoothed(CLOUD, q.zy * 0.85 + 0.37 + vec2(-0.0001, 0.0002) * f).g;
        float warm = steps(smoothstep(0.30, 0.72, a), 9.0);
        float green = steps(smoothstep(0.28, 0.66, b), 9.0);
        c += (SkyWarm * warm + SkyBright * green * (1.0 - 0.6 * warm)) * murk * smoothstep(-0.25, 0.22, d.y);
    }
    if (Place.y > 1.5) {
        const vec3 MOON = vec3(-0.0126, 0.4981, 0.8670);
        vec3 e = skyPixel(way, SKY_PIXELS * 2.0);
        if (dot(e, MOON) < 0.9897) return c; // Its ring never reaches further than this
        float off = degrees(acos(clamp(dot(e, MOON), -1.0, 1.0)));
        vec3 side = normalize(cross(vec3(0.0, 1.0, 0.0), MOON));
        vec3 over = cross(MOON, side);
        vec2 p = vec2(dot(e, side), dot(e, over));
        if (off < 4.7) return mix(vec3(1.0, 1.0, 0.97), vec3(0.93, 0.94, 0.93), step(0.64, smoothed(CLOUD, p * 5.0 + 0.2).r));
        float tongue = smoothed(CLOUD, vec2(atan(p.y, p.x) / (2.0 * PI) * 5.0, 0.3 + 0.0012 * f)).r;
        float ring = (off - 4.7) / (0.9 + 2.6 * tongue);
        if (ring < 1.0) c += (ring < 0.35 ? vec3(0.42, 0.46, 0.50) : ring < 0.6 ? vec3(0.12, 0.16, 0.26) : vec3(0.03, 0.07, 0.15)) * steps(1.0 - ring * 0.6, 4.0);
    }
    return c;
}

vec3 sky(vec3 way, float f) {
    return streaks(way, f) + (Place.z > 0.0 ? SkyBright * net(way, f) * Place.z : vec3(0.0));
}

float curtain(float round, float high, float f) {
    float v = 0.5 - high;
    float tongue = near(TONGUE, vec2(round * 6.0, (v - 0.5) * 3.0 + 0.5));
    vec2 a = vec2(round * 18.0, (v - 0.5) * 12.0 + 0.5);
    float m = a.y < 0.0 ? 0.0 : near(MASK, a);
    float w = near(FLOW, a + vec2(0.0, 0.05 + floor(0.004 * f * 48.0) / 48.0));
    vec2 b = vec2((round + 0.25) * 54.0, a.y + 0.1);
    float m2 = b.y < 0.0 ? 0.0 : near(MASK, b);
    float w2 = near(FLOW, vec2((round + 0.25) * 18.0, a.y + floor(0.008 * f * 48.0) / 48.0));
    return 1.7 * m * w * tongue + 1.1 * m2 * w2 * near(TONGUE, vec2((round + 0.25) * 6.0, (v - 0.5) * 3.0 + 0.5));
}

void cracks(vec2 at, float f, float strength) {
    if (Place.z < 1.5) discard;
    float eye = length(rel);
    float size = eye < 14.0 ? 16.0 : eye < 30.0 ? 8.0 : 4.0;
    float r = length(at);
    vec2 p = (floor(at * size) + 0.5) / size;
    float m = 0.0;
    float all = 0.0;
    float count = size > 15.0 ? 1.0 : 4.0;
    for (int k = 0; k < int(count); k++) {
        vec2 q = p + (size > 15.0 ? vec2(0.0) : (vec2(k & 1, k >> 1) - 0.5) * 0.5 / size);
        float one = texelFetch(Sampler0, CRACKS + ivec2(mod(floor(q * 16.0), CRACKS_WIDE)), 0).r;
        m = max(m, one);
        all += one / count;
    }
    m = mix(m, all, 0.55);
    float rim = smoothstep(8.0, 29.0, r);
    float breath = smoothed(CLOUD, p * 0.03 + vec2(0.0007, 0.0004) * f).r;
    float g = steps(clamp(m * (0.45 + 0.75 * rim) * (0.6 + 0.8 * breath) - 0.30 * (1.0 - rim) - 0.23, 0.0, 1.0), 6.0) * (1.0 - smoothstep(34.0, 35.0, r));
    vec3 c = GlowLow * steps(smoothstep(18.0, 38.0, r), 6.0) * 0.16 * (1.0 - smoothstep(35.0, 36.0, r));
    if (g > 0.0) c += g < 0.6 ? mix(vec3(0.42, 0.08, 0.01), GlowLow, g / 0.6) : mix(GlowLow, GlowMid, (g - 0.6) / 0.4);
    if (c.r <= 0.0) discard;
    fragColor = vec4(c, strength);
}

void seaLight(vec2 at, float f) {
    if (Place.z < 0.5) discard;
    float eye = length(rel);
    float size = eye < 40.0 ? 8.0 : eye < 70.0 ? 4.0 : 2.0;
    vec2 p = (floor(at * size) + 0.5) / size;
    bool lava = Place.z > 1.5;
    float slow = lava ? 0.4 : 1.0;
    vec2 bend = smoothed(CLOUD, p * 0.013 + vec2(0.0004, -0.0003) * f * slow).rg - 0.5;
    float cells = smoothed(CELLS, p * vec2(0.020, 0.028) + bend * 0.5 + vec2(0.0006, 0.0004) * f * slow).r;
    float wisps = smoothed(WISPS, p * vec2(0.016, 0.034) + bend * 0.7 - vec2(0.0005, 0.0) * f * slow).r;
    float v = steps(clamp(cells * 0.75 + wisps * 0.75 + (lava ? 0.22 : 0.0), 0.0, 1.0), 7.0);
    vec3 c = v < 0.5 ? mix(GlowLow, GlowMid, v * 2.0) : mix(GlowMid, GlowLine, v * 2.0 - 1.0);
    fragColor = vec4(c, lava ? 0.94 : 0.9);
}

void fallLight(vec2 at, float f) {
    if (Place.z < 0.5 || (vertexColor.b > 0.5) != (Place.z > 1.5)) discard;
    float size = length(rel) < 40.0 ? 8.0 : 4.0;
    vec2 p = (floor(at * size) + 0.5) / size;
    float a = smoothed(WISPS, vec2(p.y * 0.011 + 0.006 * f, p.x * 0.10)).r;
    float b = smoothed(CELLS, vec2(p.x * 0.09 + 0.4, p.y * 0.012 + 0.004 * f)).r;
    float v = steps(clamp(a * 0.9 + b * 0.55 + 0.12 + 0.7 * exp(-p.y / 3.0), 0.0, 1.0), 6.0);
    vec3 c = v < 0.35 ? mix(GlowLow, GlowMid, v / 0.35) : mix(GlowMid, GlowLine, (v - 0.35) / 0.65);
    fragColor = vec4(c, 0.74 + 0.24 * v);
}

void paint() {
    float f = MegaTime * FPS;
    float strength = vertexColor.r;
    float unit = Arena.w / UNITS;
    int part = int(vertexColor.g * 255.0 + 0.5);
    vec3 at = rel - Arena.xyz;
    if (Place.x > 0.5) {
        if (part == SKY) {
            fragColor = vec4(open(rel, f), 1.0);
            return;
        }
        if (part == SHEEN) {
            cracks(at.xz, f, strength);
            return;
        }
        if (part == SEA_LIGHT) {
            seaLight(at.xz, f);
            return;
        }
        if (part == FALL_LIGHT) {
            fallLight(texCoord0, f);
            return;
        }
        if (part == FLOOR_FADE || part == FLOOR_LIGHT || part == CURTAIN || part == BASE_LINE || part == FLAKE) discard;
    }
    if (part == SEA_LIGHT || part == FALL_LIGHT) discard;
    if (part == SKY) {
        fragColor = vec4(sky(at - vec3(0.0, DOME_UP * unit, 0.0), f), 1.0);
        return;
    }
    if (part == FLOOR_FADE) {
        vec2 p = (floor(at.xz * 4.0) + 0.5) / 4.0;
        float r = length(p) / unit;
        float a = steps(smoothstep(22.0, 33.0, r), 10.0);
        if (a <= 0.0) discard;
        fragColor = vec4(sky(vec3(p.x, length(p) * 0.04, p.y), f), a * strength);
        return;
    }
    if (part == FLOOR_DIM) {
        fragColor = vec4(0.0, 0.0, 0.0, strength);
        return;
    }
    if (part == FLOOR_LIGHT) {
        vec2 p = (floor(at.xz * 8.0) + 0.5) / 8.0;
        float off = length(p) - Arena.w;
        float g = off < 0.0 ? 1.0 + off / 5.0 : 1.0 - off / 8.0;
        if (g < 0.0 || g * g < 0.1) discard;
        float round = atan(p.y, p.x) / (2.0 * PI);
        float tall = clamp(curtain(round, 0.012, f) * 1.5, 0.0, 1.0);
        g = steps(clamp(g * g * (0.55 + 0.45 * tall), 0.0, 1.0), 5.0);
        if (g <= 0.0) discard;
        fragColor = vec4(GlowMid * g * 0.34, strength);
        return;
    }
    if (part == SHEEN) {
        float size = length(rel) < 12.0 ? 16.0 : length(rel) < 26.0 ? 8.0 : 4.0;
        vec2 p = (floor(at.xz * size) + 0.5) / size;
        vec3 eye = vec3(p.x + Arena.x, Arena.y, p.y + Arena.z);
        vec3 way = normalize(eye * vec3(1.0, -1.0, 1.0));
        float thrown = pow(1.0 - clamp(way.y, 0.0, 1.0), 5.0) * (1.0 - smoothstep(22.0, 30.0, length(p) / unit));
        vec3 brightest = max(SkyWarm, SkyCool) + SkyBright * (1.0 + Place.z) + max(GlowLow, GlowHigh) + GlowLine * 0.6;
        if (thrown * strength * max(brightest.r, max(brightest.g, brightest.b)) < 0.04) discard;
        float water = smoothed(CLOUD, p * 0.045 + 0.3).g * 0.65 + smoothed(CLOUD, p * 0.19).r * 0.35;
        float g = steps(smoothstep(0.38, 0.58, water), 3.0) * 0.85 + 0.15;
        g *= thrown;
        vec2 flatWay = normalize(way.xz);
        float b = dot(p, flatWay);
        float c = dot(p, p) - Arena.w * Arena.w;
        float far = -b + sqrt(max(b * b - c, 0.0));
        vec2 hit = p + flatWay * far;
        float high = far * way.y / max(length(way.xz), 1e-3);
        if (g * strength * max(brightest.r, max(brightest.g, brightest.b)) < 0.04) discard;
        vec3 seen = sky(way, f) - SkyDark;
        if (c < 0.0) {
            float v = clamp(pow(curtain(atan(hit.y, hit.x) / (2.0 * PI), high / Arena.w / PI, f) * 1.7, 0.75), 0.0, 1.0);
            seen += mix(GlowLow, GlowHigh, v) * max(v, 0.2) * (1.0 - smoothstep(0.0, 2.6 * unit, high)) + GlowLine * (1.0 - smoothstep(0.2, 0.9, high)) * 0.6;
        }
        seen *= g * strength;
        float most = max(seen.r, max(seen.g, seen.b));
        float shown = floor(most * 14.0 + 0.4) / 14.0;
        if (shown <= 0.0) discard;
        seen *= shown / most;
        fragColor = vec4(seen, 1.0);
        return;
    }
    if (part == CURTAIN) {
        float high = (floor(texCoord0.y / Arena.w / PI * 576.0) + 0.5) / 576.0;
        float v = steps(clamp(pow(curtain(texCoord0.x, high, f) * 1.7, 0.75), 0.0, 1.0), 8.0);
        v = max(v, texCoord0.y < 0.06 * Arena.w ? 0.125 : 0.0);
        if (v <= 0.0) discard;
        vec3 c = v < 0.5 ? mix(GlowLow, GlowMid, v * 2.0) : mix(GlowMid, GlowHigh, v * 2.0 - 1.0);
        fragColor = vec4(c, (0.22 + 0.7 * v) * strength);
        return;
    }
    if (part == BASE_LINE) {
        float row = floor(texCoord0.y * 8.0);
        float run = near(FLOW, vec2(texCoord0.x * 18.0, floor(0.004 * f * 48.0) / 48.0));
        float g = row < 1.0 ? 1.0 : row < 2.0 ? 0.6 : row < 3.0 ? 0.2 + 0.3 * steps(run, 2.0) : 0.2 * steps(run, 1.0);
        if (g <= 0.0) discard;
        fragColor = vec4(GlowLine, g * strength);
        return;
    }
    if (part == HAZE) {
        vec2 p = (floor(texCoord0 * 4.0) + 0.5) / 4.0;
        float roll = smoothed(CLOUD, vec2(p.x * 0.06 + 0.2, p.y * 0.06 + 0.003 * f)).g;
        float g = 1.0 - length(vec2(p.x / 6.0, (p.y - 4.5) / (p.y < 4.5 ? 6.5 : 8.0))) + (roll - 0.5) * 0.5;
        g = steps(clamp(g * 1.2, 0.0, 1.0), 8.0);
        if (g <= 0.0) discard;
        fragColor = vec4(Haze * g, strength);
        return;
    }
    if (part == SHADOW) {
        fragColor = vec4(SkyDark * 0.5, strength);
        return;
    }
    if (part == FLAKE) {
        vec4 t = texture(Sampler0, texCoord0);
        if (t.a <= 0.0) discard;
        float flare = vertexColor.b < 0.5 ? 1.0 - abs(vertexColor.b - 0.26) * 4.0 : 1.0 - abs(vertexColor.b - 0.69) * 4.0;
        vec3 c = mix(GlowHigh, vec3(1.0), steps(clamp(flare, 0.0, 1.0) * 0.8, 4.0));
        fragColor = vec4(c * t.r, strength);
        return;
    }
    if (part == SPARK) {
        vec4 t = texture(Sampler0, texCoord0);
        if (t.a <= 0.0) discard;
        fragColor = vec4(mix(GlowMid, mix(GlowLine, vec3(1.0), 0.4), steps(strength, 3.0)) * t.r, 1.0);
        return;
    }
    if (part == SWIRL) {
        vec3 hue = Haze / max(Haze.r, max(Haze.g, Haze.b));
        fragColor = vec4(mix(hue, vec3(1.0), vertexColor.b < 0.6 ? 0.3 : 0.65), steps(strength, 3.0));
        return;
    }
    if (part == SPARK_GLOW) {
        vec2 q = (floor(texCoord0 * 8.0) + 0.5) / 4.0 - 1.0;
        float g = steps(clamp(1.0 - length(q), 0.0, 1.0), 3.0);
        if (g <= 0.0) discard;
        fragColor = vec4(GlowMid * g * 0.5, strength);
        return;
    }
    discard;
}

void main() {
    paint();
    int part = int(vertexColor.g * 255.0 + 0.5);
    if (part != HAZE && part != SWIRL) fragColor.rgb *= Lit;
}
