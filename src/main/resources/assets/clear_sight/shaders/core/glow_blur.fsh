#version 150

uniform sampler2D Input;
uniform sampler2D SceneDepth;
uniform vec2 Direction;
uniform vec2 DepthParams;
uniform int FirstPass;
in vec2 texCoord;
out vec4 fragColor;

float eyeDepth(float depth) {
    return DepthParams.y / (depth * 2.0 - 1.0 + DepthParams.x);
}

vec2 packDepth(float depth) {
    float value = floor(clamp(depth / 1024.0, 0.0, 1.0) * 65535.0 + 0.5);
    return vec2(floor(value / 256.0), mod(value, 256.0)) / 255.0;
}

float unpackDepth(vec2 encodedDepth) {
    return dot(encodedDepth, vec2(256.0, 1.0)) * (255.0 * 1024.0 / 65535.0);
}

void main() {
    vec2 sum = vec2(0.0);
    vec2 weights = vec2(0.0);
    float nearest = 1024.0;
    for (int i = -8; i <= 8; ++i) {
        vec2 uv = texCoord + Direction * float(i);
        // Clamp-to-edge would otherwise turn an off-screen enemy into a long streak.
        if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) continue;
        vec4 sampleValue = texture(Input, uv);
        vec2 signal = FirstPass == 1 ? sampleValue.aa : sampleValue.rg;
        vec2 weight = exp(-float(i * i) / vec2(3.2, 18.0));
        sum += signal * weight;
        weights += weight;
        if (max(signal.r, signal.g) > 0.003) {
            ivec2 size = textureSize(Input, 0);
            ivec2 pixel = clamp(ivec2(uv * vec2(size)), ivec2(0), size - 1);
            float sampleDepth = FirstPass == 1 ? eyeDepth(texture(SceneDepth, uv).r)
                    : unpackDepth(texelFetch(Input, pixel, 0).ba);
            nearest = min(nearest, sampleDepth);
        }
    }
    fragColor = vec4(sum / max(weights, vec2(0.001)), packDepth(nearest));
}
