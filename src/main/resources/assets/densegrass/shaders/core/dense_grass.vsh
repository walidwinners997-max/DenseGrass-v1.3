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
    float hFrac = clamp((1.0 - UV0.y) / 0.96, 0.0, 1.0);
    float arcFactor = (hFrac <= 0.36) ? (hFrac / 0.36) * 0.14 :
                      ((hFrac <= 0.72) ? 0.14 + ((hFrac - 0.36) / 0.36) * 0.36 :
                       0.50 + ((hFrac - 0.72) / 0.28) * 0.50);

    vec3 worldPos = Position + uCameraPos;
    float phase = Normal.x;
    float bladeHeight = max(0.10, Normal.z);

    float tSec = uWindParams.x;
    float speed = uWindParams.y;
    float strength = uWindParams.z;
    float flutter = uWindParams.w;

    float sheenStr = uWindExtra.x;
    float maxR = uWindExtra.y;
    float stepPush = uWindExtra.z;
    float pushCount = uWindExtra.w;

    float steadyLean = strength * 0.36;
    float surge = 0.5 + 0.5 * sin((worldPos.x * 0.62 + worldPos.z * 0.44) - tSec * speed * 1.35);
    float micro1 = sin((worldPos.x * 1.15 - worldPos.z * 0.85) - tSec * speed * 1.65 + phase * 0.2);
    float micro2 = sin((worldPos.x * -0.75 + worldPos.z * 1.25) - tSec * speed * 1.40);
    float microRipple = max(0.0, micro1 * 0.55 + micro2 * 0.45) * (strength * 0.38);
    float gustPush = (surge * surge) * (strength * 0.55) + microRipple;

    float whipPhase = tSec * speed * 1.45 + phase * 0.65 + (worldPos.x * 0.8 + worldPos.z * 0.8);
    float tipOnly = smoothstep(0.72, 1.0, hFrac);
    float flutX = sin(whipPhase) * flutter * (0.40 + surge * 0.6) * bladeHeight * tipOnly;
    float flutZ = cos(whipPhase * 0.85) * flutter * (0.40 + surge * 0.6) * bladeHeight * tipOnly;

    float totalWind = steadyLean + gustPush;
    vec2 offsetXZ = vec2(totalWind * 0.84, totalWind * 0.54) * bladeHeight * arcFactor;
    offsetXZ += vec2(flutX, flutZ);

    float squash = min(0.40, totalWind * 0.32);

    int count = int(pushCount);
    for (int i = 0; i < 16; i++) {
        if (i >= count) break;
        vec4 pt = uPushPoints[i];
        vec2 diff = worldPos.xz - pt.xz;
        float distSq = dot(diff, diff);
        float rad = pt.w;
        float radSq = rad * rad;
        if (distSq < radSq && abs(worldPos.y - pt.y) < 1.3) {
            float dist = max(0.04, sqrt(distSq));
            float push = (1.0 - dist / rad) * stepPush;
            offsetXZ += (diff / dist) * push * bladeHeight * 0.90 * arcFactor;
            squash = max(squash, min(0.84, push * 0.72));
        }
    }

    vec3 localPos = Position;
    localPos.xz += offsetXZ;
    localPos.y -= bladeHeight * squash * hFrac;

    float distSq = dot(Position.xz, Position.xz);
    float maxRSq = maxR * maxR;
    float fadeSq = (maxR * 0.80) * (maxR * 0.80);
    if (distSq > fadeSq) {
        float shrink = max(0.05, 1.0 - (distSq - fadeSq) / max(1.0, maxRSq - fadeSq));
        localPos.y -= bladeHeight * (1.0 - shrink) * hFrac;
    }

    float sheen = 1.0 + gustPush * sheenStr * 0.25 * hFrac;
    vertexColor = vec4(min(vec3(1.0), Color.rgb * sheen), Color.a);
    texCoord0 = UV0;

    gl_Position = ProjMat * ModelViewMat * vec4(localPos, 1.0);
}
