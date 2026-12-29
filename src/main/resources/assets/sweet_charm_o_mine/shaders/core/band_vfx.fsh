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
    float scroll14 = floor(GameTime * 16800.0); // 14 Hz discrete musical scroll
    float frame15  = floor(GameTime * 18000.0); // 15 Hz discrete sparkle

    vec3 baseCol  = vertexColor.rgb;
    vec3 rimDark  = max(vec3(0.08, 0.06, 0.14), baseCol * 0.34);
    vec3 bright   = mix(baseCol, vec3(1.0, 0.98, 0.92), 0.45);
    vec3 whiteHot = mix(baseCol, vec3(1.0, 0.99, 0.95), 0.85);

    vec3 rgb = vec3(0.0);
    float energy = 1.0;
    float opacity = 0.0;

    if (material == 0) {
        // Material 0: Fluid sculpted musical sonic-boom contour (starburst / sine-wave / harp-petal / snap)
        // Tiles seamlessly across 4-segment chunks so 24-32 segment shapes retain crisp MC pixel density!
        vec2 cells = vec2(16.0, 6.0);
        vec2 cell = floor(uv * cells);
        float px = mod(cell.x, 16.0);
        float row = cell.y;

        float w1 = sin(px * 0.78539816 - scroll14 * 0.70);
        float w2 = sin(px * 1.57079632 + scroll14 * 0.45);
        float crest = (w1 + 0.45 * w2) > 0.22 ? 1.0 : 0.0;
        float barBeat = mod(px + floor(scroll14 * 0.5), 4.0) < 2.0 ? 1.0 : 0.0;

        if (row == 4.0) {
            rgb = crest > 0.5 ? whiteHot : bright;
            energy = crest > 0.5 ? 1.32 : 1.18;
            opacity = 0.68;
        } else if (row == 3.0) {
            rgb = barBeat > 0.5 ? bright : baseCol;
            energy = barBeat > 0.5 ? 1.15 : 1.08;
            opacity = 0.86;
        } else if (row == 5.0) {
            rgb = rimDark;
            energy = 0.92;
            opacity = 0.84;
        } else if (row == 2.0) {
            if (crest < 0.5 && barBeat < 0.5) discard;
            rgb = baseCol;
            energy = 1.04;
            opacity = 0.74;
        } else if (row == 1.0) {
            if (mod(px + scroll14, 3.0) > 1.2) discard;
            rgb = mix(rimDark, bright, 0.55);
            energy = 1.00;
            opacity = 0.52;
        } else {
            if (hash21(vec2(px, scroll14 * 0.5)) < 0.76) discard;
            rgb = bright;
            energy = 1.14;
            opacity = 0.34;
        }
    } else if (material == 1) {
        // Material 1: Live oscillating pixel EQ soundwave wall (16x10 grid)
        vec2 cells = vec2(16.0, 10.0);
        vec2 cell = floor(uv * cells);
        float px = mod(cell.x, 16.0);
        float py = (cell.y + 0.5) / cells.y;

        float col = floor(px * 0.5);
        float isGap = mod(px, 2.0) > 0.5 && cell.y > 4.0 ? 1.0 : 0.0;
        float osc1 = 0.5 + 0.5 * sin(col * 1.57079632 - scroll14 * 0.80);
        float osc2 = 0.5 + 0.5 * cos(col * 0.78539816 + scroll14 * 0.55);
        float peakHeight = 0.42 + floor((osc1 * 0.65 + osc2 * 0.35) * 5.0) * 0.11;
        if (py > peakHeight) discard;

        float footFade = cell.y < 1.0 ? 0.46 : 1.0;

        if (py >= peakHeight - 0.11) {
            rgb = whiteHot;
            energy = 1.28;
            opacity = (isGap > 0.5 ? 0.55 : 0.78) * footFade;
        } else if (py >= peakHeight - 0.23) {
            rgb = bright;
            energy = 1.14;
            opacity = (isGap > 0.5 ? 0.42 : 0.84) * footFade;
        } else if (isGap > 0.5) {
            rgb = rimDark;
            energy = 0.90;
            opacity = 0.40 * footFade;
        } else {
            float tick = mod(cell.y, 2.0) < 0.5 ? 1.0 : 0.0;
            rgb = tick > 0.5 ? baseCol : mix(rimDark, baseCol, 0.58);
            energy = tick > 0.5 ? 1.06 : 0.94;
            opacity = (tick > 0.5 ? 0.72 : 0.56) * footFade;
        }
    } else if (material == 2) {
        // Material 2: Dancing melody ribbon with dual harmonic overtone strand (24x7 grid)
        vec2 cells = vec2(24.0, 7.0);
        vec2 cell = floor(uv * cells);
        float px = mod(cell.x, 24.0);
        float qy = (cell.y + 0.5) / cells.y;

        float waveOffset = floor(sin(px * 0.5235988 - scroll14 * 0.90) * 1.65) * 0.08;
        float surgePos = mod(px - scroll14 * 2.0, 24.0);
        float surge = surgePos < 6.0 ? 1.0 : 0.0;
        float dist = abs(qy - 0.5 - waveOffset);
        float harmDist = abs(qy - 0.5 + waveOffset * 0.75);

        float coreW = surge > 0.5 ? 0.11 : 0.08;
        float bodyW = surge > 0.5 ? 0.24 : 0.19;
        float rimW  = surge > 0.5 ? 0.36 : 0.30;

        if (dist <= coreW) {
            rgb = whiteHot;
            energy = surge > 0.5 ? 1.32 : 1.22;
            opacity = 0.66;
        } else if (dist <= bodyW) {
            rgb = surge > 0.5 ? bright : baseCol;
            energy = surge > 0.5 ? 1.16 : 1.08;
            opacity = 0.86;
        } else if (dist <= rimW) {
            rgb = rimDark;
            energy = 0.90;
            opacity = 0.78;
        } else if (harmDist <= 0.09 && mod(px + scroll14, 2.0) < 1.0) {
            rgb = bright;
            energy = 1.16;
            opacity = 0.44;
        } else if (dist <= 0.49 && hash21(vec2(px, cell.y + scroll14 * 3.0)) > 0.86) {
            rgb = bright;
            energy = 1.18;
            opacity = 0.32;
        } else {
            discard;
        }
    } else if (material == 3) {
        // Material 3: Sweeping musical crescent slash-arc (20x6 grid, sharp tapered pixel tips!)
        vec2 cells = vec2(20.0, 6.0);
        vec2 cell = floor(uv * cells);
        float qx = (cell.x + 0.5) / cells.x;
        float qy = (cell.y + 0.5) / cells.y;

        // Taper smoothly toward both tips (qx = 0 and qx = 1)
        float tip = sin(qx * 3.14159265);
        if (tip < 0.14) discard;
        float dist = abs(qy - 0.55) / max(0.25, tip);
        float ripple = mod(cell.x - scroll14, 5.0) < 2.0 ? 1.0 : 0.0;

        if (dist <= 0.18) {
            rgb = whiteHot;
            energy = 1.32;
            opacity = 0.70;
        } else if (dist <= 0.36) {
            rgb = ripple > 0.5 ? bright : baseCol;
            energy = 1.14;
            opacity = 0.86;
        } else if (dist <= 0.48) {
            rgb = rimDark;
            energy = 0.92;
            opacity = 0.80;
        } else {
            discard;
        }
    } else if (material == 4) {
        // Material 4: Blocky pixel spark / sound shard (5x3 grid)
        vec2 cells = vec2(5.0, 3.0);
        vec2 cell = floor(uv * cells);
        bool edge = cell.x == 0.0 || cell.x == 4.0 || cell.y == 0.0 || cell.y == 2.0;
        bool corner = (cell.x == 0.0 || cell.x == 4.0) && (cell.y == 0.0 || cell.y == 2.0);
        if (corner) discard;

        if (!edge) {
            rgb = whiteHot;
            energy = 1.28;
            opacity = 0.72;
        } else if (cell.y == 1.0) {
            rgb = bright;
            energy = 1.12;
            opacity = 0.86;
        } else {
            rgb = rimDark;
            energy = 0.92;
            opacity = 0.78;
        }
    } else {
        // Material 5: Crisp musical impact flash star (11x11 grid, used sparingly on impact/snap)
        vec2 cells = vec2(11.0, 11.0);
        vec2 cell = floor(uv * cells);
        vec2 d = abs(cell - vec2(5.0, 5.0));
        float manhattan = d.x + d.y;
        float maxAxis = max(d.x, d.y);

        float armLen = hash11(frame15 * 2.7) > 0.5 ? 5.0 : 4.0;
        bool onCross = (d.x == 0.0 && d.y <= armLen) || (d.y == 0.0 && d.x <= armLen);
        bool diag = d.x == d.y && d.x == 2.0;

        if (manhattan <= 1.0) {
            rgb = whiteHot;
            energy = 1.32;
            opacity = 0.74;
        } else if (onCross && maxAxis <= 3.0) {
            rgb = bright;
            energy = 1.20;
            opacity = 0.82;
        } else if (onCross || diag) {
            rgb = baseCol;
            energy = 1.08;
            opacity = 0.74;
        } else if (manhattan == 2.0) {
            rgb = rimDark;
            energy = 0.90;
            opacity = 0.68;
        } else {
            discard;
        }
    }

    float fogFactor = clamp((FogEnd - vertexDistance) / max(0.001, FogEnd - FogStart), 0.0, 1.0);
    float outA = opacity * vertexColor.a * fogFactor;
    if (outA <= 0.004) discard;
    fragColor = vec4(rgb * energy * outA, outA) * ColorModulator;
}
