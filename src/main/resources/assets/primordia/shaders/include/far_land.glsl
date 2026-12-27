// Far land seen from a ship (FarLand). With CUTS some of it is left out: only that needs discard, which keeps the
// graphics card from skipping what is hidden, so what fills whole faces is drawn without.
uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform vec4 FogColor;
uniform vec2 Haze;
uniform float Grain;
#ifdef CUTS
uniform vec4 Bare;
#endif

in vec3 fromEye;
in vec4 tint;
in vec2 blocks;
flat in vec2 sprite;
flat in float turns;

out vec4 fragColor;

void main() {
#ifdef CUTS
    if (all(greaterThan(fromEye.xz, Bare.xy)) && all(lessThan(fromEye.xz, Bare.zw))) discard; // real blocks stand there
#endif
    vec2 atlas = vec2(textureSize(Sampler0, 0));
    vec2 across = dFdx(blocks), down = dFdy(blocks);
    vec2 at = fract(blocks);
    if (turns > 0.5) {
        // The game turns the tops of some blocks one way or another, so that no pattern shows. So does this.
        vec2 block = floor(blocks);
        float way = floor(fract(dot(fract(block * vec2(0.1031, 0.1137)), vec2(37.17, 61.93))) * 4.0);
        if (way >= 2.0) at = 1.0 - at;
        if (mod(way, 2.0) >= 1.0) at = vec2(at.y, 1.0 - at.x);
    }
    at = clamp(at, 0.002, 0.998);
    vec2 size = vec2(Grain) / atlas;
    vec4 colour = textureGrad(Sampler0, sprite / atlas + at * size, across * size, down * size);
    float far = max(length(fromEye.xz), abs(fromEye.y));
    float solid = 1.0;
#ifdef CUTS
    if (tint.a < 0.5) {
        // The grass hanging over a block's side. Farther off it covers more of the soil, as the tufts of real grass do.
        solid = colour.a < 0.5 ? 0.75 * smoothstep(40.0, 170.0, far) : 1.0;
        if (solid <= 0.0) discard;
        if (colour.a < 0.5) colour.rgb = vec3(0.62);
        colour.a = 1.0;
    }
#endif
    colour.rgb *= mix(0.45, 1.0, colour.a); // between leaves it is dark
    colour.rgb *= tint.rgb * ColorModulator.rgb;
    float haze = max(1.0 - exp(-pow(far / Haze.x, 1.5)), smoothstep(Haze.y * 0.7, Haze.y, far));
    fragColor = vec4(mix(colour.rgb, FogColor.rgb, haze * FogColor.a), solid);
}
