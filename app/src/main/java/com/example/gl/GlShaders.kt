package com.example.gl

import android.opengl.GLES30

/**
 * Custom GLSL ES 3.0 shaders for the DeckLab 3D turntable studio stage.
 * Zero external textures or models — brushed metal, vinyl micro-grooves,
 * strobe dots, holographic stem arcs, and beat-reactive studio floor
 * are all computed procedurally on the GPU.
 */
object GlShaders {

  const val METALLIC_VS = """#version 300 es
    precision highp float;
    layout(location = 0) in vec3 aPos;
    layout(location = 1) in vec3 aNormal;
    layout(location = 2) in vec2 aUv;

    uniform mat4 uMvp;
    uniform mat4 uModel;

    out vec3 vWorldPos;
    out vec3 vNormal;
    out vec2 vUv;

    void main() {
      vec4 wp = uModel * vec4(aPos, 1.0);
      vWorldPos = wp.xyz;
      vNormal = normalize(mat3(uModel) * aNormal);
      vUv = aUv;
      gl_Position = uMvp * vec4(aPos, 1.0);
    }
  """

  const val METALLIC_FS = """#version 300 es
    precision highp float;
    in vec3 vWorldPos;
    in vec3 vNormal;
    in vec2 vUv;

    uniform vec3 uBaseColor;
    uniform vec3 uAccentColor;
    uniform vec3 uCamPos;
    uniform float uMetallic;
    uniform float uRoughness;
    uniform float uBrushed;
    uniform float uBassEnergy;
    uniform float uEcoMode;

    out vec4 fragColor;

    void main() {
      vec3 N = normalize(vNormal);
      vec3 V = normalize(uCamPos - vWorldPos);

      // Subtle procedural brushed aluminum striations
      float brush = 0.0;
      if (uBrushed > 0.5) {
        float g1 = sin(vUv.y * 420.0) * 0.5 + 0.5;
        float g2 = sin(vUv.y * 190.0 + vUv.x * 18.0) * 0.5 + 0.5;
        brush = (g1 * 0.6 + g2 * 0.4 - 0.5) * 0.06;
      }

      vec3 albedo = clamp(uBaseColor + vec3(brush), 0.0, 1.0);

      // Overhead studio key light + rim light
      vec3 L1 = normalize(vec3(0.4, 1.0, 0.55));
      vec3 H1 = normalize(L1 + V);
      float diff1 = max(dot(N, L1), 0.0);
      float shininess = mix(128.0, 16.0, clamp(uRoughness, 0.05, 1.0));
      float spec1 = pow(max(dot(N, H1), 0.0), shininess) * mix(0.25, 1.15, uMetallic);

      // Colored deck accent rim reflection
      vec3 L2 = normalize(vec3(-0.7, 0.45, -0.5));
      vec3 H2 = normalize(L2 + V);
      float spec2 = pow(max(dot(N, H2), 0.0), 32.0) * (0.28 + uBassEnergy * 0.35);

      // Fresnel grazing highlight
      float fresnel = pow(1.0 - max(dot(N, V), 0.0), 3.2);
      vec3 rimCol = uAccentColor * fresnel * (uEcoMode > 0.5 ? 0.22 : (0.42 + uBassEnergy * 0.38));

      vec3 ambient = albedo * 0.32;
      vec3 col = ambient + albedo * diff1 * 0.58 + vec3(0.95, 0.97, 1.0) * spec1 * 0.65 + uAccentColor * spec2 * 0.42 + rimCol;

      fragColor = vec4(col, 1.0);
    }
  """

  const val VINYL_VS = """#version 300 es
    precision highp float;
    layout(location = 0) in vec3 aPos;
    layout(location = 1) in vec3 aNormal;
    layout(location = 2) in vec2 aUv;

    uniform mat4 uMvp;
    uniform mat4 uModel;

    out vec3 vWorldPos;
    out vec3 vNormal;
    out vec2 vUv;
    out vec2 vLocalUv;

    void main() {
      vec4 wp = uModel * vec4(aPos, 1.0);
      vWorldPos = wp.xyz;
      vNormal = normalize(mat3(uModel) * aNormal);
      vUv = aUv;
      vLocalUv = aUv * 2.0 - 1.0; // -1..+1
      gl_Position = uMvp * vec4(aPos, 1.0);
    }
  """

  const val VINYL_FS = """#version 300 es
    precision highp float;
    in vec3 vWorldPos;
    in vec3 vNormal;
    in vec2 vUv;
    in vec2 vLocalUv;

    uniform vec3 uAccentColor;
    uniform vec3 uCamPos;
    uniform float uBassEnergy;
    uniform float uIsPlaying;
    uniform float uEcoMode;
    uniform float uHasArt;
    uniform sampler2D uArtTex;

    out vec4 fragColor;

    void main() {
      float r = length(vLocalUv);
      float angle = atan(vLocalUv.y, vLocalUv.x);

      // Base deep matte vinyl
      vec3 col = vec3(0.032, 0.036, 0.046);

      // Outer metallic strobe rim dots (r in 0.87..1.00)
      if (r > 0.875) {
        float bevel = smoothstep(0.875, 0.90, r);
        vec3 rimMetal = mix(vec3(0.11, 0.13, 0.17), vec3(0.32, 0.36, 0.44), bevel);
        float dotRing = smoothstep(0.912, 0.922, r) * (1.0 - smoothstep(0.964, 0.974, r));
        float strobe = sin(angle * 64.0) * 0.5 + 0.5;
        float dotMask = smoothstep(0.58, 0.82, strobe) * dotRing;
        vec3 strobeCol = mix(vec3(0.84, 0.90, 0.98), uAccentColor, 0.35 + uBassEnergy * 0.35);
        col = mix(rimMetal, strobeCol, dotMask * 0.90);
      } else if (r > 0.34) {
        // Blend album art under translucent vinyl grooves when available
        if (uHasArt > 0.5) {
          vec3 art = texture(uArtTex, vUv).rgb;
          col = mix(art * 0.82, vec3(0.04, 0.045, 0.058), 0.18);
        }

        // Concentric procedural vinyl micro-grooves
        float gFine = sin(r * 310.0) * 0.5 + 0.5;
        float gBand = sin(r * 46.0) * 0.5 + 0.5;
        float grooveStrength = uHasArt > 0.5 ? 0.035 : 0.020;
        col += vec3(grooveStrength) * gFine + vec3(0.014) * smoothstep(0.4, 0.95, gBand);

        // Dual anisotropic X-sheen highlight
        float sheen1 = pow(abs(sin(angle * 2.0 + 0.45)), 12.0);
        float sheen2 = pow(abs(cos(angle * 2.0 + 0.45)), 24.0) * 0.35;
        float sheenMask = smoothstep(0.36, 0.50, r) * (1.0 - smoothstep(0.83, 0.875, r));
        vec3 sheenCol = mix(vec3(0.75, 0.82, 0.95), uAccentColor, 0.25);
        col += sheenCol * (sheen1 * 0.22 + sheen2 * 0.12) * sheenMask;

        // Spinning tactile index marker tick at angle ~0
        float tickMask = smoothstep(0.984, 0.996, cos(angle)) *
                         smoothstep(0.70, 0.72, r) *
                         (1.0 - smoothstep(0.85, 0.87, r));
        col = mix(col, uAccentColor * (1.15 + uBassEnergy * 0.35), tickMask);

        // Subtle outer art bezel separator ring
        float outerRing = exp(-pow((r - 0.872) / 0.012, 2.0)) * 0.55;
        col += uAccentColor * outerRing;
      }

      // Soft ambient specular
      vec3 N = normalize(vNormal);
      vec3 V = normalize(uCamPos - vWorldPos);
      vec3 L = normalize(vec3(0.35, 1.0, 0.45));
      float spec = pow(max(dot(N, normalize(L + V)), 0.0), 48.0) * 0.24;
      col += vec3(spec);

      // Subtle inner glow ring around center label badge
      if (uEcoMode < 0.5) {
        float rimGlow = exp(-pow((r - 0.35) / 0.016, 2.0)) * (0.48 + uBassEnergy * 0.42 + uIsPlaying * 0.15);
        col += uAccentColor * rimGlow;
      }

      fragColor = vec4(col, 1.0);
    }
  """

  const val TEXTURE_VS = """#version 300 es
    precision highp float;
    layout(location = 0) in vec3 aPos;
    layout(location = 1) in vec3 aNormal;
    layout(location = 2) in vec2 aUv;

    uniform mat4 uMvp;
    out vec2 vUv;

    void main() {
      vUv = aUv;
      gl_Position = uMvp * vec4(aPos, 1.0);
    }
  """

  const val TEXTURE_FS = """#version 300 es
    precision highp float;
    in vec2 vUv;
    uniform sampler2D uTex;
    out vec4 fragColor;

    void main() {
      vec2 centered = vUv * 2.0 - 1.0;
      if (length(centered) > 1.0) discard;
      fragColor = texture(uTex, vUv);
    }
  """

  const val LCD_FS = """#version 300 es
    precision highp float;
    in vec2 vUv;
    uniform sampler2D uTex;
    out vec4 fragColor;

    void main() {
      fragColor = texture(uTex, vUv);
    }
  """

  const val GLOW_VS = """#version 300 es
    precision highp float;
    layout(location = 0) in vec3 aPos;
    layout(location = 1) in vec3 aNormal;
    layout(location = 2) in vec2 aUv;

    uniform mat4 uMvp;
    out vec2 vUv;

    void main() {
      vUv = aUv;
      gl_Position = uMvp * vec4(aPos, 1.0);
    }
  """

  const val GLOW_FS = """#version 300 es
    precision highp float;
    in vec2 vUv;
    uniform vec4 uColor;
    uniform float uProgress;
    uniform float uUseProgress;
    out vec4 fragColor;

    void main() {
      if (uUseProgress > 0.5 && vUv.x > uProgress) {
        fragColor = vec4(uColor.rgb * 0.22, uColor.a * 0.22);
      } else {
        fragColor = uColor;
      }
    }
  """

  const val FLOOR_VS = """#version 300 es
    precision highp float;
    layout(location = 0) in vec3 aPos;
    layout(location = 1) in vec3 aNormal;
    layout(location = 2) in vec2 aUv;

    uniform mat4 uMvp;
    uniform mat4 uModel;
    out vec3 vWorldPos;

    void main() {
      vec4 wp = uModel * vec4(aPos, 1.0);
      vWorldPos = wp.xyz;
      gl_Position = uMvp * vec4(aPos, 1.0);
    }
  """

  const val FLOOR_FS = """#version 300 es
    precision highp float;
    in vec3 vWorldPos;

    uniform float uTime;
    uniform float uBassEnergy;
    uniform float uMidEnergy;
    uniform float uEcoMode;

    out vec4 fragColor;

    void main() {
      vec2 p = vWorldPos.xz;
      float distA = length(p - vec2(-1.78, -0.06));
      float distB = length(p - vec2(1.78, -0.06));
      float distC = length(p);

      // Deep obsidian studio floor
      vec3 baseCol = vec3(0.030, 0.036, 0.050);

      // Subtle architectural grid reflection
      vec2 grid = abs(fract(p * 1.6 - 0.5) - 0.5) / 0.035;
      float line = 1.0 - min(min(grid.x, grid.y), 1.0);
      float gridFade = exp(-distC * 0.26);
      baseCol += vec3(0.05, 0.08, 0.12) * line * gridFade * (uEcoMode > 0.5 ? 0.35 : 0.72);

      // Deck A cyan & Deck B amber specular floor glow pools
      vec3 cyan = vec3(0.0, 0.898, 1.0);
      vec3 amber = vec3(1.0, 0.569, 0.0);
      float poolA = exp(-distA * distA * 0.42) * (0.22 + uBassEnergy * 0.36);
      float poolB = exp(-distB * distB * 0.42) * (0.22 + uBassEnergy * 0.36);
      baseCol += cyan * poolA + amber * poolB;

      // Beat-reactive expanding radial light waves
      if (uEcoMode < 0.5) {
        float waveA = smoothstep(0.92, 1.0, sin(distA * 4.5 - uTime * 3.8)) * exp(-distA * 0.38);
        float waveB = smoothstep(0.92, 1.0, sin(distB * 4.5 - uTime * 3.8)) * exp(-distB * 0.38);
        baseCol += cyan * waveA * (0.12 + uBassEnergy * 0.42);
        baseCol += amber * waveB * (0.12 + uMidEnergy * 0.36);
      }

      // Vignette fade into obsidian backdrop
      float vig = clamp(exp(-distC * 0.16), 0.0, 1.0);
      baseCol = mix(vec3(0.043, 0.051, 0.071), baseCol, vig);

      fragColor = vec4(baseCol, 1.0);
    }
  """

  fun compileProgram(vsSrc: String, fsSrc: String): Int {
    val vs = compileShader(GLES30.GL_VERTEX_SHADER, vsSrc)
    val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fsSrc)
    val prog = GLES30.glCreateProgram()
    GLES30.glAttachShader(prog, vs)
    GLES30.glAttachShader(prog, fs)
    GLES30.glLinkProgram(prog)
    GLES30.glDeleteShader(vs)
    GLES30.glDeleteShader(fs)
    return prog
  }

  private fun compileShader(type: Int, src: String): Int {
    val shader = GLES30.glCreateShader(type)
    GLES30.glShaderSource(shader, src)
    GLES30.glCompileShader(shader)
    return shader
  }
}
