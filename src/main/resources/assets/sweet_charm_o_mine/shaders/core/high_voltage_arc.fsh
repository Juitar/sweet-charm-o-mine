#version 150

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float GameTime;

in vec4 vertexColor;
in vec2 effectUv;
in float vertexDistance;
flat in int material;

out vec4 fragColor;

float hash11(float p) {
    return fract(sin(p * 127.1 + 311.7) * 43758.5453);
}

float hash21(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

void main() {
    vec2 uv = clamp(effectUv, 0.0, 0.9999);
    float frame = floor(GameTime * 18000.0); // 15 Hz discrete pixel animation

    vec3 rimDark = vec3(0.06, 0.16, 0.42);
    vec3 whiteHot = vec3(0.95, 0.99, 1.00);
    vec3 rgb = vec3(0.0);
    float energy = 1.0;
    float opacity = 0.0;

    if (material == 0) {
        // Primary electric bolt (24x7 pixel grid, 15 Hz stepped jitter + directional surge pulse)
        vec2 cells = vec2(24.0, 7.0);
        vec2 cell = floor(uv * cells);
        float px = mod(cell.x, 24.0);
        float qy = (cell.y + 0.5) / cells.y;

        float jitter = (hash11(px + frame * 3.0) - 0.5) * 0.26;
        float surgePos = mod(px - frame * 2.0, 24.0);
        float surge = surgePos < 5.0 ? 1.0 : 0.0;
        float dist = abs(qy - 0.5 - jitter);

        float coreW = surge > 0.5 ? 0.12 : 0.085;
        float sheathW = surge > 0.5 ? 0.25 : 0.205;
        float rimW = surge > 0.5 ? 0.37 : 0.32;

        if (dist <= coreW) {
            rgb = whiteHot;
            energy = surge > 0.5 ? 1.32 : 1.24;
            opacity = 0.62;
        } else if (dist <= sheathW) {
            rgb = mix(vertexColor.rgb, whiteHot, 0.22);
            energy = surge > 0.5 ? 1.18 : 1.10;
            opacity = 0.86;
        } else if (dist <= rimW) {
            rgb = mix(rimDark, vertexColor.rgb, 0.25);
            energy = 0.92;
            opacity = 0.78;
        } else if (dist <= 0.49 && hash21(vec2(px, cell.y + frame * 5.0)) > 0.82) {
            rgb = mix(vertexColor.rgb, whiteHot, 0.55);
            energy = 1.22;
            opacity = 0.30;
        } else {
            discard;
        }
    } else if (material == 1) {
        // Secondary crackle tendril (16x5 pixel grid, 15 Hz segment gating)
        vec2 cells = vec2(16.0, 5.0);
        vec2 cell = floor(uv * cells);
        float px = mod(cell.x, 16.0);
        float qy = (cell.y + 0.5) / cells.y;

        float gate = hash11(floor(px * 0.5) + frame * 7.0);
        if (gate < 0.26) discard;

        float jitter = (hash11(px * 1.7 + frame * 5.0) - 0.5) * 0.34;
        float dist = abs(qy - 0.5 - jitter);

        if (dist <= 0.11) {
            rgb = mix(vec3(0.68, 0.96, 1.00), whiteHot, 0.60);
            energy = 1.24;
            opacity = 0.62;
        } else if (dist <= 0.25) {
            rgb = vertexColor.rgb;
            energy = 1.10;
            opacity = 0.82;
        } else if (dist <= 0.37) {
            rgb = rimDark;
            energy = 0.90;
            opacity = 0.70;
        } else {
            discard;
        }
    } else if (material == 2) {
        // Anchor contact spark star (11x11 pixel grid)
        vec2 cells = vec2(11.0, 11.0);
        vec2 cell = floor(uv * cells);
        vec2 d = abs(cell - vec2(5.0, 5.0));
        float manhattan = d.x + d.y;
        float maxAxis = max(d.x, d.y);

        float pulse = hash11(frame * 3.1) > 0.45 ? 5.0 : 4.0;
        bool onCross = (d.x == 0.0 && d.y <= pulse) || (d.y == 0.0 && d.x <= pulse);
        bool diagSpark = d.x == d.y && d.x == 2.0 && hash21(cell + vec2(frame, frame * 1.3)) > 0.35;

        if (manhattan <= 1.0) {
            rgb = whiteHot;
            energy = 1.32;
            opacity = 0.72;
        } else if (onCross && maxAxis <= 3.0) {
            rgb = mix(vertexColor.rgb, whiteHot, 0.55);
            energy = 1.22;
            opacity = 0.80;
        } else if (onCross || diagSpark) {
            rgb = vertexColor.rgb;
            energy = 1.10;
            opacity = 0.74;
        } else if (manhattan == 2.0) {
            rgb = rimDark;
            energy = 0.92;
            opacity = 0.68;
        } else {
            discard;
        }
    } else if (material == 3) {
        // Octagonal pixel node halo (9x9 pixel grid)
        vec2 cells = vec2(9.0, 9.0);
        vec2 cell = floor(uv * cells);
        vec2 q = abs((cell + 0.5) / cells - 0.5) * 2.0;
        float oct = max(max(q.x, q.y), (q.x + q.y) * 0.70710678);

        if (oct > 0.78) discard;

        if (oct <= 0.28) {
            rgb = whiteHot;
            energy = 1.26;
            opacity = 0.56;
        } else if (oct <= 0.54) {
            rgb = mix(vertexColor.rgb, whiteHot, 0.18);
            energy = 1.08;
            opacity = 0.64;
        } else {
            rgb = mix(rimDark, vertexColor.rgb, 0.35);
            energy = 0.90;
            opacity = 0.42;
        }
    } else {
        // Shock ring ribbon (8x3 pixel grid)
        vec2 cells = vec2(8.0, 3.0);
        vec2 cell = floor(uv * cells);
        float px = mod(cell.x, 8.0);
        float row = cell.y;
        float spark = hash11(px * 2.3 + frame * 4.0) > 0.35 ? 1.0 : 0.0;

        if (row == 1.0) {
            rgb = mix(vertexColor.rgb, whiteHot, 0.68);
            energy = 1.28;
            opacity = 0.68;
        } else if (spark > 0.5) {
            rgb = row == 0.0 ? mix(rimDark, vertexColor.rgb, 0.45) : vertexColor.rgb;
            energy = row == 0.0 ? 0.94 : 1.12;
            opacity = 0.76;
        } else {
            discard;
        }
    }

    float fogFactor = clamp((FogEnd - vertexDistance) / max(0.001, FogEnd - FogStart), 0.0, 1.0);
    float outA = opacity * vertexColor.a * fogFactor;
    if (outA <= 0.004) discard;
    fragColor = vec4(rgb * energy * outA, outA) * ColorModulator;
}
