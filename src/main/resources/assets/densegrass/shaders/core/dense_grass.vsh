#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 uCameraPos;
uniform vec4 uWindParams;
uniform vec4 uWindExtra;
uniform vec4 uPushPoints[16];

out vec4 vertexColor;
out vec2 texCoord0;

void main() {
    float hFactor = clamp(1.0 - UV0.y, 0.0, 1.0);
    float bendCurve = hFactor * hFactor;

    vec3 worldPos = Position + uCameraPos;
    float seed = Normal.x * 31.4159 + Normal.y * 17.31;
    float bladeHeight = max(0.15, Normal.z);

    float time = uWindParams.x;
    float windAngle = uWindParams.y;
    float rippleStrength = uWindParams.z;
    float tipFlutter = uWindParams.w;

    float windSheen = uWindExtra.x;
    float viewRadius = uWindExtra.y;
    float trampleForce = uWindExtra.z;
    float pushCount = uWindExtra.w;

    vec2 windDir = vec2(cos(windAngle), sin(windAngle));
    vec2 perpDir = vec2(-windDir.y, windDir.x);

    float w1 = sin(dot(worldPos.xz, windDir) * 0.42 - time * 2.15 + seed * 0.15);
    float w2 = cos(dot(worldPos.xz, perpDir) * 0.68 + time * 1.45 - seed * 0.25) * 0.5;
    float w3 = sin((worldPos.x + worldPos.z) * 0.22 - time * 1.1) * 0.35;
    float gust = (w1 + w2 + w3) * 0.55 + 0.45;

    float flutter = sin(time * 9.5 + seed * 4.7) * tipFlutter * pow(hFactor, 2.4) * 0.22;

    vec2 offsetXZ = windDir * (gust * rippleStrength * 0.52 * bendCurve * bladeHeight);
    offsetXZ += perpDir * (w2 * rippleStrength * 0.20 * bendCurve * bladeHeight + flutter);

    float trampleSquash = 0.0;
    int count = int(pushCount);
    for (int i = 0; i < 16; i++) {
        if (i >= count) break;
        vec4 pt = uPushPoints[i];
        vec2 diff = worldPos.xz - pt.xz;
        float distSq = dot(diff, diff);
        float rad = pt.w;
        float radSq = rad * rad;
        if (distSq < radSq && abs(worldPos.y - pt.y) < 1.8) {
            float dist = sqrt(max(0.0001, distSq));
            float pushRatio = (1.0 - (dist / rad)) * trampleForce;
            vec2 pushDir = (dist > 0.001) ? (diff / dist) : windDir;
            offsetXZ += pushDir * pushRatio * hFactor * 0.65;
            trampleSquash = max(trampleSquash, clamp(pushRatio * 0.72, 0.0, 0.82));
        }
    }

    float swayDist = length(offsetXZ);
    float squashY = (swayDist * swayDist) / max(0.35, bladeHeight * 2.1);
    squashY += trampleSquash * bladeHeight * 0.65;

    vec3 localPos = Position;
    localPos.xz += offsetXZ;
    localPos.y -= squashY * bendCurve;

    float distToCam = length(Position.xz);
    float fadeStart = viewRadius * 0.75;
    float alphaFade = 1.0 - smoothstep(fadeStart, viewRadius, distToCam);

    float sheenBoost = 1.0 + max(0.0, gust - 0.5) * windSheen * hFactor * 0.45;
    vertexColor = vec4(Color.rgb * sheenBoost, Color.a * alphaFade);
    texCoord0 = UV0;

    gl_Position = ProjMat * ModelViewMat * vec4(localPos, 1.0);
}
