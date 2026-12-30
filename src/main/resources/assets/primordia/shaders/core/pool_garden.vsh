#version 150

#moj_import <light.glsl>
#moj_import <fog.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
// Where the piece this corner is of stands in its patch: x and y, z and which of eight groups it is in (SeaSculpt.root).
in ivec2 UV1;
in ivec2 UV2;
// Not a direction: how far this corner sways (in blocks), when (0 to 1), and how much it glows at night.
in vec3 Normal;

uniform sampler2D Sampler2;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 ChunkOffset;
uniform int FogShape;
uniform float PoolTime;
// The Spawnling's middle, from the eyes.
uniform vec3 Swimmer;
// How many times their own size things are drawn, and the share of them that is (SeaZoom).
uniform vec2 Zoom;

out float vertexDistance;
out vec4 vertexColor;
out vec2 texCoord0;
out float glow;

void main() {
    vec3 at = Position;
    float sway = Normal.x;
    int level = UV1.x >> 12;
    if (level < 7) {
        vec3 root = vec3(float(UV1.x & 4095) / 1000.0, float(level), float(UV1.y & 4095) / 1000.0);
        float big = Zoom.x * clamp(Zoom.y * 8.0 - float(UV1.y >> 12), 0.0, 1.0);
        at = root + (Position - root) * big;
        sway *= big;
    }
    vec3 pos = at + ChunkOffset;
    float when = Normal.y * 6.2832;
    pos.xz += sway * vec2(sin(PoolTime * 1.3 + when) + 0.4 * sin(PoolTime * 2.9 + when * 3.0), 0.7 * cos(PoolTime * 1.1 + when * 2.0));
    // What a Spawnling swims through leans out of its way.
    vec3 off = pos - Swimmer;
    float away = length(off);
    pos.xz += off.xz / max(away, 0.05) * sway * 1.8 * smoothstep(0.75, 0.1, away);

    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
    vertexDistance = fog_distance(pos, FogShape);
    vertexColor = Color * minecraft_sample_lightmap(Sampler2, UV2);
    texCoord0 = UV0;
    glow = max(Normal.z, 0.0);
}
