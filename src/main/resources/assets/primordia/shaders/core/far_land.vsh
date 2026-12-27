#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 Offset;

out vec3 fromEye;
out vec4 tint;
out vec2 blocks;
flat out vec2 sprite;
flat out float turns;

// A face may be many blocks wide. UV0 counts blocks along it, and UV2 is where its block's picture lies in the atlas.
void main() {
    fromEye = Position + Offset;
    gl_Position = ProjMat * ModelViewMat * vec4(fromEye, 1.0);
    tint = Color;
    blocks = UV0;
    turns = UV2.x >= 16384 ? 1.0 : 0.0;
    sprite = vec2(UV2.x & 16383, UV2.y);
}
