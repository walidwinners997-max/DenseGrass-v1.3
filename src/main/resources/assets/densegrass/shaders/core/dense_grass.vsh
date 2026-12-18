#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 uCamPos;
uniform float uTime;
uniform vec2 uWindDir;
uniform vec4 uWindParams;
uniform vec4 uViewParams;
uniform vec4 uPushPoints[64];

out vec2 texCoord0;
out vec4 vertexColor;

void main() {
    texCoord0 = UV0;
    float bendFactor = clamp(1.0 - UV0.y, 0.0, 1.0);
    float bendCurve = bendFactor * bendFactor;

    vec3 worldPos = Position + uCamPos;
    float h = max(0.05, Normal.z);
    float phase = Normal.x * 6.283185;
    float lean = Normal.y * 0.45;

    float distSq = dot(Position.xz, Position.xz);
    float maxR = uViewParams.x;
    float fadeStart = maxR * 0.80;
    float distScale = 1.0;
    if (distSq > fadeStart * fadeStart) {
        float d = sqrt(distSq);
        distScale = clamp(1.0 - (d - fadeStart) / max(1.0, maxR - fadeStart), 0.0, 1.0);
    }

    float speed = uWindParams.x;
    float strength = uWindParams.y;
    float flutter = uWindParams.z;
    float sheenStr = uWindParams.w;

    vec2 p = worldPos.xz;
    vec2 wDir = normalize(uWindDir);
    vec2 wPerp = vec2(-wDir.y, wDir.x);

    float w1 = sin(dot(p, wDir) * 0.55 - uTime * speed * 1.25 + sin(dot(p, wPerp) * 0.22) * 1.8);
    float w2 = sin(dot(p, wDir * 0.7 + wPerp * 0.7) * 1.18 - uTime * speed * 1.65 + phase * 0.25);
    float w3 = cos(dot(p, wDir * 0.8 - wPerp * 0.6) * 0.85 - uTime * speed * 0.95);
    float gust = max(0.0, w1 * 0.50 + w2 * 0.32 + w3 * 0.18);
    float push = (strength * 0.34) + (gust * gust) * (strength * 0.62);

    vec2 dirVec = normalize(vec2(cos(phase), sin(phase)));
    vec2 disp = (dirVec * lean + wDir * push) * h * bendCurve;

    float whip = uTime * speed * 4.4 + phase + (p.x + p.y) * 1.1;
    disp += vec2(sin(whip), cos(whip * 0.91)) * flutter * (0.4 + gust) * h * bendCurve;

    float squash = min(0.42, push * 0.30) * bendCurve;

    if (uViewParams.y > 0.01 && distSq < 676.0) {
        float pathRad = max(0.25, uViewParams.z);
        float pathRadSq = pathRad * pathRad;
        for (int i = 0; i < 64; i++) {
            vec4 pt = uPushPoints[i];
            if (pt.w <= 0.001) continue;
            vec2 diff = p - pt.xz;
            float d2 = dot(diff, diff);
            if (d2 < pathRadSq && abs(worldPos.y - pt.y) < 1.35) {
                float d = max(0.03, sqrt(d2));
                float f = (1.0 - d / pathRad) * pt.w * uViewParams.y;
                vec2 outDir = diff / d;
                disp += outDir * f * h * 1.15 * bendFactor;
                squash = max(squash, min(0.90, f * 0.85 * bendFactor));
            }
        }
    }

    vec3 finalPos = Position;
    finalPos.x += disp.x;
    finalPos.z += disp.y;
    finalPos.y -= h * (1.0 - distScale) * bendFactor;
    finalPos.y -= h * squash;

    float sheen = 1.0 + (gust * gust) * sheenStr * 0.28 * bendFactor;
    vertexColor = vec4(clamp(Color.rgb * sheen, 0.0, 1.0), Color.a);

    gl_Position = ProjMat * ModelViewMat * vec4(finalPos, 1.0);
}
