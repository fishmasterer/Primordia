#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform vec4 FogColor;
uniform vec2 Haze;
uniform float Grain;

in vec3 fromEye;
in vec4 tint;
in vec2 blocks;
flat in vec2 sprite;
flat in float turns;

out vec4 fragColor;

void main() {
    vec2 atlas = vec2(textureSize(Sampler0, 0));
    vec2 across = dFdx(blocks), down = dFdy(blocks);
    vec2 at = fract(blocks);
    if (turns > 0.5) {
        // The game turns the tops of some blocks one way or another, so that no pattern shows. So does this.
        vec2 block = floor(blocks);
        float way = floor(fract(sin(dot(block, vec2(12.9898, 78.233))) * 43758.5453) * 4.0);
        if (way >= 2.0) at = 1.0 - at;
        if (mod(way, 2.0) >= 1.0) at = vec2(at.y, 1.0 - at.x);
    }
    at = clamp(at, 0.002, 0.998);
    vec2 size = vec2(Grain) / atlas;
    vec4 colour = textureGrad(Sampler0, sprite / atlas + at * size, across * size, down * size);
    if (tint.a < 0.5) {
        if (colour.a < 0.5) discard; // the grass hanging over a block's side
    } else colour.rgb *= mix(0.45, 1.0, colour.a); // between leaves it is dark
    colour.rgb *= tint.rgb * ColorModulator.rgb;
    float far = max(length(fromEye.xz), abs(fromEye.y));
    float haze = max(1.0 - exp(-pow(far / Haze.x, 1.5)), smoothstep(Haze.y * 0.7, Haze.y, far));
    fragColor = vec4(mix(colour.rgb, FogColor.rgb, haze * FogColor.a), 1.0);
}
