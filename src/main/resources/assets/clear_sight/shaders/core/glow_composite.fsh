#version 150

uniform sampler2D Mask;
uniform sampler2D Bloom;
uniform sampler2D SceneDepth;
uniform sampler2D SceneColor;
uniform vec2 TexelSize;
uniform vec2 DepthParams;
uniform vec3 GlowColor;
uniform float Strength;
in vec2 texCoord;
out vec4 fragColor;

float eyeDepth(float depth) {
    return DepthParams.y / (depth * 2.0 - 1.0 + DepthParams.x);
}

void main() {
    // Never tint the model's interior, even where two enemy silhouettes overlap.
    if (texture(Mask, texCoord).a > 0.01) discard;
    vec2 soft = texture(Bloom, texCoord).rg;
    float rim = 0.0;
    for (int y = -1; y <= 1; ++y) {
        for (int x = -1; x <= 1; ++x) {
            rim = max(rim, texture(Mask, texCoord + vec2(x, y) * TexelSize).a);
        }
    }
    if (max(rim, soft.g) < 0.003) discard;

    ivec2 size = textureSize(Bloom, 0);
    ivec2 pixel = clamp(ivec2(texCoord * vec2(size)), ivec2(0), size - 1);
    vec2 packedDepth = texelFetch(Bloom, pixel, 0).ba;
    float sourceDepth = dot(packedDepth, vec2(256.0, 1.0)) * (255.0 * 1024.0 / 65535.0);
    float sceneDepth = eyeDepth(texture(SceneDepth, texCoord).r);
    if (sceneDepth + max(0.08, sourceDepth * 0.002) < sourceDepth) discard;

    vec3 outerColor = GlowColor * GlowColor;
    vec3 coreColor = mix(GlowColor, vec3(1.0), 0.72);
    vec3 light = outerColor * soft.g * 0.85
            + GlowColor * soft.r * 0.80
            + coreColor * rim * 0.75;
    vec3 sceneColor = texture(SceneColor, texCoord).rgb;
    fragColor = vec4(sceneColor + light * Strength, 1.0);
}
