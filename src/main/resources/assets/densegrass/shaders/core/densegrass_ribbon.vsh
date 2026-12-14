#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float uTime;
uniform float uWindStrength;
uniform float uWindAngle;
uniform float uTipSway;
uniform vec3 uPlayerPos;
uniform float uPushForce;

out vec4 vertexColor;

void main() {
    vec3 pos = Position;
    // UV0.y يمثل الارتفاع النسبي للمفصل (0.0 عند الجذر، 1.0 عند القمة)
    float frac = UV0.y;
    // UV0.x يمثل بصمة العشبة العشوائية (0.0 إلى 1.0)
    float seed = UV0.x;

    // 1. الجذور (frac == 0) ثابتة 100% في الأرض
    if (frac > 0.001) {
        vec2 windDir = vec2(cos(uWindAngle), sin(uWindAngle));
        float proj = dot(pos.xz, windDir);
        float cross = pos.x * windDir.y - pos.z * windDir.x;

        // موجات رياح واسعة وغير متكررة
        float gust1 = sin(proj * 0.16 - uTime * 0.85 + cos(cross * 0.12 - uTime * 0.35) * 1.4);
        float gust2 = cos(cross * 0.21 - uTime * 0.62 + sin(proj * 0.13 - uTime * 0.41) * 1.2);
        float ripple = sin(proj * 0.36 - uTime * 2.0 + gust1 * 1.7);

        float gustNorm = (gust1 * 0.55 + gust2 * 0.45) * 0.5 + 0.5;
        float localAngle = uWindAngle + (gust1 * 0.28 + gust2 * 0.18);
        vec2 localDir = vec2(cos(localAngle), sin(localAngle));

        float surge = 0.35 + (gustNorm * 0.65 + (ripple * 0.5 + 0.5) * 0.45);
        float bendCurve = pow(frac, 1.55);
        float push = surge * uWindStrength * bendCurve;

        // رقص الرؤوس المستقل عند القمة
        float dancePhase = uTime * (2.1 + seed * 0.8) + pos.x * 0.65 + pos.z * 0.58 + seed * 6.2831;
        float danceAngle = localAngle + sin(dancePhase) * 1.35;
        float tipWeight = pow(frac, 2.2);
        vec2 tipDance = vec2(cos(danceAngle), sin(danceAngle)) * uTipSway * (0.45 + surge) * uWindStrength * tipWeight;

        vec2 totalOffset = localDir * push + tipDance;

        // 2. فيزياء دفع اللاعب المباشرة على كرت الشاشة
        if (uPushForce > 0.01) {
            vec2 diff = pos.xz - uPlayerPos.xz;
            float dy = abs(pos.y - uPlayerPos.y);
            float distSq = dot(diff, diff);
            if (dy < 1.3 && distSq < 0.95 && distSq > 0.0001) {
                float dist = sqrt(distSq);
                float pStrength = (1.0 - dist / 0.98) * uPushForce * bendCurve;
                totalOffset += (diff / dist) * pStrength;
                pos.y -= pStrength * 0.35 * frac;
            }
        }

        pos.xz += totalOffset;
        // هبوط رأسي طبيعي عند الانحناء
        float bendSq = dot(totalOffset, totalOffset);
        pos.y -= min(0.32, bendSq * 0.35) * frac;
    }

    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
    vertexColor = Color;
}
