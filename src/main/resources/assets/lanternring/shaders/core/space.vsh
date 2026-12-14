#version 330
#extension GL_ARB_separate_shader_objects : require

// A box round the camera: every pixel learns which way it looks. Shared by space.fsh and planet.fsh.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(std140) uniform Projection {
    mat4 ProjMat;
};

layout(location = 0) in vec3 Position;

layout(location = 0) out vec3 look;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    look = Position;
}
