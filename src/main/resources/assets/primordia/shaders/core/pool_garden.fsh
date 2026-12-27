#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform float NightGlow;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
in float glow;

out vec4 fragColor;

void main() {
    // What is right against the eyes thins out in a grid, so weeds never fill the view.
    vec2 cell = mod(gl_FragCoord.xy, 2.0);
    float need = (floor(cell.x) * 2.0 + abs(floor(cell.x) - floor(cell.y))) / 4.0;
    if (smoothstep(0.12, 0.4, vertexDistance) <= need) discard;
    vec4 color = vec4(texture(Sampler0, texCoord0).rgb, 1.0) * vertexColor * ColorModulator;
    float most = max(max(vertexColor.r, vertexColor.g), max(vertexColor.b, 0.02));
    color.rgb = mix(color.rgb, vertexColor.rgb / most, clamp(glow * NightGlow, 0.0, 1.0));
    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
}
