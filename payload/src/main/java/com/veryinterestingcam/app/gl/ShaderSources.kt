package com.veryinterestingcam.app.gl

import android.opengl.GLES30
import com.veryinterestingcam.app.model.ColorGradeParams
import com.veryinterestingcam.app.model.HslBandAdjustment
import kotlin.math.pow

/**
 * Shared GLSL ES 3.00 shader sources used by BOTH live viewfinder (CameraGlRenderer)
 * and full-resolution offscreen burn-in capture (ImageBurnInProcessor).
 */
object ShaderSources {

    const val GRADE_FUNCTIONS_GLSL: String = """
precision highp float;
precision highp sampler3D;

uniform highp sampler3D uLutTex;
uniform float uLutSize;
uniform float uLutStrength;
uniform int uLutEnabled;

uniform float uExposureEv;
uniform int uHighlightProtect;
uniform float uContrast;
uniform float uHighlights;
uniform float uShadows;
uniform float uWhites;
uniform float uBlacks;
uniform float uFade;
uniform float uHighlightRolloff;

uniform float uTemperature;
uniform float uTint;
uniform float uVibrance;
uniform float uSaturation;
uniform float uSkinProtection;
uniform int uMonochrome;

uniform float uShadowHueDeg;
uniform float uShadowStrength;
uniform float uHighlightHueDeg;
uniform float uHighlightStrength;
uniform float uSplitBalance;

// x = hueShiftDeg, y = saturation, z = luminance
uniform vec3 uHslBands[8];

uniform float uGrainAmount;
uniform float uGrainSize;
uniform float uGrainSeed;
uniform float uHalation;
uniform float uBloom;
uniform float uVignette;
uniform float uClarity;

uniform vec2 uTexelSize;
uniform vec2 uResolution;

// Live before/after split curtain: disabled when uSplitEnabled == 0
uniform int uSplitEnabled;
uniform float uSplitPosition;

const float PI = 3.14159265359;

float luma709(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

vec3 srgbToLinear(vec3 c) {
    vec3 x = clamp(c, 0.0, 1.0);
    vec3 lo = x / 12.92;
    vec3 hi = pow(max((x + 0.055) / 1.055, vec3(0.00001)), vec3(2.4));
    return mix(hi, lo, step(x, vec3(0.04045)));
}

vec3 linearToSrgb(vec3 c) {
    vec3 x = clamp(c, 0.0, 1.0);
    vec3 lo = x * 12.92;
    vec3 hi = 1.055 * pow(max(x, vec3(0.00001)), vec3(1.0 / 2.4)) - 0.055;
    return mix(hi, lo, step(x, vec3(0.0031308)));
}

vec3 applyLinearWhiteBalance(vec3 lin, float temp, float tint) {
    float rGain = max(1.0 + temp * 0.32 + tint * 0.12, 0.35);
    float gGain = max(1.0 - tint * 0.22, 0.35);
    float bGain = max(1.0 - temp * 0.32 + tint * 0.12, 0.35);
    float norm = 1.0 / max(0.2126 * rGain + 0.7152 * gGain + 0.0722 * bGain, 0.1);
    return max(lin * vec3(rGain, gGain, bGain) * norm, vec3(0.0));
}

vec3 applyHighlightRolloff(vec3 linIn, float rolloff) {
    vec3 lin = max(linIn, vec3(0.0));
    float peak = max(lin.r, max(lin.g, lin.b));
    float knee = mix(0.92, 0.52, clamp(rolloff, 0.0, 1.0));
    float scale = 1.0;
    if (peak > knee) {
        float excess = peak - knee;
        float head = 1.0 - knee;
        float compressed = knee + head * (excess / (excess + head));
        scale = compressed / peak;
    }
    vec3 outLin = lin * scale;
    float peakAfter = max(outLin.r, max(outLin.g, outLin.b));
    if (peakAfter > 0.90) {
        float desatAmt = smoothstep(0.90, 1.0, peakAfter) * 0.35 * clamp(rolloff, 0.0, 1.0);
        float luma = luma709(outLin);
        outLin = mix(outLin, vec3(luma), desatAmt);
    }
    return clamp(outLin, 0.0, 1.0);
}

float evalToneChannel(float xIn) {
    float x = clamp(xIn, 0.0, 1.0);
    float blackShift = uBlacks * 0.14;
    float whiteShift = uWhites * 0.14;
    float denom = max(1.0 - whiteShift + blackShift, 0.2);
    x = clamp((x + blackShift) / denom, 0.0, 1.0);

    float shadowMask = (1.0 - x) * (1.0 - x);
    x = clamp(x + uShadows * 0.26 * shadowMask * x * 3.0, 0.0, 1.0);

    float highlightMask = x * x;
    x = clamp(x + uHighlights * 0.24 * highlightMask * (1.0 - x) * 3.0, 0.0, 1.0);

    if (uContrast >= 0.0) {
        float k = 1.0 + uContrast * 1.45;
        float lo = 0.5 * pow(max(2.0 * x, 0.00001), k);
        float hi = 1.0 - 0.5 * pow(max(2.0 * (1.0 - x), 0.00001), k);
        x = (x < 0.5) ? lo : hi;
    } else {
        float soft = -uContrast * 0.55;
        x = mix(x, 0.5 + (x - 0.5) * (1.0 - soft), 1.0);
    }

    if (uFade > 0.0) {
        x = uFade + x * (1.0 - uFade * 0.92);
    }
    return clamp(x, 0.0, 1.0);
}

vec3 rgbToHsl(vec3 c) {
    float maxC = max(c.r, max(c.g, c.b));
    float minC = min(c.r, min(c.g, c.b));
    float d = maxC - minC;
    float l = (maxC + minC) * 0.5;
    float h = 0.0;
    float s = 0.0;
    if (d > 0.00001) {
        s = (l > 0.5) ? d / max(2.0 - maxC - minC, 0.00001) : d / max(maxC + minC, 0.00001);
        if (maxC == c.r) {
            float hv = (c.g - c.b) / d;
            if (c.g < c.b) hv += 6.0;
            h = hv * 60.0;
        } else if (maxC == c.g) {
            h = ((c.b - c.r) / d + 2.0) * 60.0;
        } else {
            h = ((c.r - c.g) / d + 4.0) * 60.0;
        }
    }
    return vec3(mod(h + 360.0, 360.0), clamp(s, 0.0, 1.0), clamp(l, 0.0, 1.0));
}

float hue2Rgb(float p, float q, float tIn) {
    float t = tIn;
    if (t < 0.0) t += 1.0;
    if (t > 1.0) t -= 1.0;
    if (t < 1.0 / 6.0) return p + (q - p) * 6.0 * t;
    if (t < 0.5) return q;
    if (t < 2.0 / 3.0) return p + (q - p) * (2.0 / 3.0 - t) * 6.0;
    return p;
}

vec3 hslToRgb(vec3 hsl) {
    float h = mod(hsl.x + 360.0, 360.0) / 360.0;
    float s = clamp(hsl.y, 0.0, 1.0);
    float l = clamp(hsl.z, 0.0, 1.0);
    if (s < 0.00001) return vec3(l);
    float q = (l < 0.5) ? l * (1.0 + s) : l + s - l * s;
    float p = 2.0 * l - q;
    return vec3(
        hue2Rgb(p, q, h + 1.0 / 3.0),
        hue2Rgb(p, q, h),
        hue2Rgb(p, q, h - 1.0 / 3.0)
    );
}

float hueDiffAbs(float a, float b) {
    float d = mod(a - b + 540.0, 360.0) - 180.0;
    return abs(d);
}

float cosWeight(float hueDeg, float centerDeg, float halfWidthDeg) {
    float dist = hueDiffAbs(hueDeg, centerDeg);
    if (dist >= halfWidthDeg) return 0.0;
    return 0.5 + 0.5 * cos((dist / halfWidthDeg) * PI);
}

float computeSkinMask(vec3 c) {
    vec3 hsl = rgbToHsl(c);
    float hueDist = hueDiffAbs(hsl.x, 26.0);
    float hueW = 1.0 - smoothstep(8.0, 20.0, hueDist);
    float satIn = smoothstep(0.08, 0.20, hsl.y) * (1.0 - smoothstep(0.60, 0.78, hsl.y));
    float lumIn = smoothstep(0.16, 0.30, hsl.z) * (1.0 - smoothstep(0.76, 0.92, hsl.z));
    return clamp(hueW * satIn * lumIn, 0.0, 1.0);
}

vec3 applyHslBands(vec3 c, float skinGuard) {
    vec3 hsl = rgbToHsl(c);
    if (hsl.y <= 0.04) return c;

    float centers[8];
    centers[0] = 0.0;
    centers[1] = 32.0;
    centers[2] = 60.0;
    centers[3] = 120.0;
    centers[4] = 180.0;
    centers[5] = 225.0;
    centers[6] = 275.0;
    centers[7] = 320.0;

    float widths[8];
    widths[0] = 34.0;
    widths[1] = 30.0;
    widths[2] = 38.0;
    widths[3] = 52.0;
    widths[4] = 46.0;
    widths[5] = 46.0;
    widths[6] = 44.0;
    widths[7] = 38.0;

    float dh = 0.0;
    float ds = 0.0;
    float dl = 0.0;
    float tw = 0.0;
    for (int i = 0; i < 8; i++) {
        float w = cosWeight(hsl.x, centers[i], widths[i]);
        dh += uHslBands[i].x * w;
        ds += uHslBands[i].y * w;
        dl += uHslBands[i].z * w;
        tw += w;
    }
    if (tw <= 0.0001) return c;

    float strength = smoothstep(0.04, 0.22, hsl.y) * skinGuard;
    float newH = mod(hsl.x + dh * strength + 360.0, 360.0);
    float newS = clamp(hsl.y * (1.0 + ds * strength * 0.85), 0.0, 1.0);
    float newL = clamp(hsl.z + dl * strength * 0.22, 0.0, 1.0);
    return hslToRgb(vec3(newH, newS, newL));
}

vec3 hueTintUnit(float hueDeg) {
    vec3 rgb = hslToRgb(vec3(hueDeg, 1.0, 0.5));
    float avg = (rgb.r + rgb.g + rgb.b) / 3.0;
    return (rgb - vec3(avg)) * 0.9;
}

float hashNoise(vec2 p, float seed) {
    return fract(sin(dot(p, vec2(12.9898, 78.233)) + seed * 37.719) * 43758.5453);
}

vec3 applyFullGrade(vec3 srcColor, vec3 localBlurAvg, vec3 opticalPsfLinear, vec2 screenUv) {
    vec3 c = clamp(srcColor, 0.0, 1.0);

    // Subtle midtone clarity (local unsharp contrast)
    if (abs(uClarity) > 0.01) {
        vec3 detail = c - localBlurAvg;
        float midMask = 1.0 - abs(luma709(c) - 0.5) * 1.4;
        c = clamp(c + detail * uClarity * 0.55 * max(midMask, 0.15), 0.0, 1.0);
    }

    // 1–2. Extended linear-light exposure, HL-Safe recovery, white balance, PSF halation/bloom & filmic roll-off
    float effRolloff = (uHighlightProtect != 0) ? max(uHighlightRolloff, 0.65) : uHighlightRolloff;
    if (abs(uExposureEv) > 0.001 || uHighlightProtect != 0 || abs(uTemperature) > 0.001 || abs(uTint) > 0.001 || effRolloff > 0.01 || uHalation > 0.005 || uBloom > 0.005) {
        vec3 lin = srgbToLinear(c) * pow(2.0, uExposureEv);
        if (uHighlightProtect != 0) {
            float lumaLin = luma709(lin);
            float liftMask = 1.0 - smoothstep(0.18, 0.72, lumaLin);
            lin *= mix(1.0, 1.28, liftMask);
        }
        if (abs(uTemperature) > 0.001 || abs(uTint) > 0.001) {
            lin = applyLinearWhiteBalance(lin, uTemperature, uTint);
        }
        // Energy-conserving linear PSF halation & Pro-Mist optical bloom BEFORE final roll-off
        if (uHalation > 0.005 || uBloom > 0.005) {
            float psfEnergy = luma709(max(opticalPsfLinear, vec3(0.0)));
            vec3 halScatter = vec3(1.0, 0.26, 0.06) * psfEnergy * uHalation * 0.72;
            vec3 bloomScatter = mix(vec3(1.0, 0.96, 0.91), max(opticalPsfLinear, vec3(0.0)), 0.35) * psfEnergy * uBloom * 0.45;
            vec3 scatter = halScatter + bloomScatter;
            lin += scatter * (1.0 - clamp(lin, 0.0, 1.0) * 0.65);
        }
        lin = applyHighlightRolloff(lin, effRolloff);
        c = linearToSrgb(lin);
    }

    // 3. Parametric tone curve & matte fade
    c = vec3(evalToneChannel(c.r), evalToneChannel(c.g), evalToneChannel(c.b));

    // 4. 8-band HSL with skin-tone protection guard (skip for monochrome)
    float skinGuard = 1.0;
    if (uMonochrome == 0) {
        if (uSkinProtection > 0.001) {
            skinGuard = 1.0 - computeSkinMask(c) * uSkinProtection * 0.72;
        }
        c = applyHslBands(c, skinGuard);
    }

    // 5. Vibrance, Saturation & Monochrome silver emulsion
    float lum = luma709(c);
    if (uMonochrome != 0) {
        float silver = clamp(dot(c, vec3(0.28, 0.58, 0.14)), 0.0, 1.0);
        c = vec3(mix(lum, silver, 0.55));
    } else {
        float maxC = max(c.r, max(c.g, c.b));
        float minC = min(c.r, min(c.g, c.b));
        float satNow = maxC - minC;
        float vibScale = uVibrance * (1.0 - satNow) * 0.85;
        float rawSatFactor = clamp(1.0 + uSaturation + vibScale, 0.0, 2.2);
        float satFactor = clamp(1.0 + (rawSatFactor - 1.0) * skinGuard, 0.0, 2.2);
        c = clamp(vec3(lum) + (c - vec3(lum)) * satFactor, 0.0, 1.0);
    }

    // 6. Split toning
    if (uShadowStrength > 0.001 || uHighlightStrength > 0.001) {
        float pivot = clamp(0.5 + uSplitBalance * 0.25, 0.2, 0.8);
        float lumAfter = luma709(c);
        float shW = (1.0 - smoothstep(0.02, pivot + 0.15, lumAfter)) * uShadowStrength * 0.42;
        float hiW = smoothstep(pivot - 0.15, 0.96, lumAfter) * uHighlightStrength * 0.42;
        if (shW > 0.0) c += hueTintUnit(uShadowHueDeg) * shW;
        if (hiW > 0.0) c += hueTintUnit(uHighlightHueDeg) * hiW;
        c = clamp(c, 0.0, 1.0);
    }

    // 7. 3D LUT lookup with half-texel alignment
    if (uLutEnabled != 0 && uLutStrength > 0.001 && uLutSize >= 2.0) {
        vec3 lutCoord = (clamp(c, 0.0, 1.0) * (uLutSize - 1.0) + 0.5) / uLutSize;
        vec3 lutColor = texture(uLutTex, lutCoord).rgb;
        c = mix(c, lutColor, clamp(uLutStrength, 0.0, 1.0));
    }

    // 8. Organic luma-weighted film grain
    if (uGrainAmount > 0.005) {
        float lumG = luma709(c);
        float midWeight = max(1.0 - abs(lumG - 0.5) * 1.15, 0.25);
        vec2 grainCoord = floor((screenUv * max(uResolution, vec2(320.0))) / max(uGrainSize, 0.5));
        float n1 = hashNoise(grainCoord, uGrainSeed) - 0.5;
        float n2 = hashNoise(grainCoord + vec2(13.7, 29.3), uGrainSeed * 1.37) - 0.5;
        float delta = (n1 * 0.7 + n2 * 0.3) * uGrainAmount * 0.22 * midWeight;
        c = clamp(c + vec3(delta), 0.0, 1.0);
    }

    // 9. Optical radial vignette
    if (uVignette > 0.005) {
        vec2 centered = (screenUv - vec2(0.5)) * 2.0;
        float dist = length(centered) / 1.4142135;
        float vig = smoothstep(0.32, 1.05, dist);
        c *= (1.0 - vig * uVignette * 0.62);
    }

    return clamp(c, 0.0, 1.0);
}
"""

    const val CAMERA_VERTEX_SHADER: String = """#version 300 es
layout(location = 0) in vec4 aPosition;
layout(location = 1) in vec2 aTexCoord;

uniform mat4 uStMatrix;
uniform mat4 uCropMatrix;

out vec2 vTexCoord;
out vec2 vScreenUv;

void main() {
    gl_Position = aPosition;
    vec4 cropped = uCropMatrix * vec4(aTexCoord, 0.0, 1.0);
    vTexCoord = (uStMatrix * vec4(cropped.xy, 0.0, 1.0)).xy;
    vScreenUv = aTexCoord;
}
"""

    const val CAMERA_FRAGMENT_SHADER: String = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
precision highp sampler3D;

uniform samplerExternalOES uCameraTex;
uniform int uZebraEnabled;
uniform float uZebraPhase;

in vec2 vTexCoord;
in vec2 vScreenUv;
out vec4 fragColor;
""" + GRADE_FUNCTIONS_GLSL + """
vec3 samplePsfExcessCam(vec2 uv) {
    vec3 lin = srgbToLinear(texture(uCameraTex, clamp(uv, 0.0, 1.0)).rgb);
    return max(lin - vec3(0.68), vec3(0.0)) / 0.32;
}

void main() {
    vec3 raw = texture(uCameraTex, vTexCoord).rgb;

    if (uSplitEnabled != 0) {
        float edgeDist = abs(vScreenUv.x - uSplitPosition);
        if (edgeDist < 0.0028) {
            fragColor = vec4(1.0, 0.329, 0.125, 1.0);
            return;
        }
        if (vScreenUv.x < uSplitPosition) {
            fragColor = vec4(raw, 1.0);
            return;
        }
    }

    vec2 stepUv = uTexelSize * 2.2;
    vec3 blurAvg = raw;
    if (abs(uClarity) > 0.01) {
        vec3 n1 = texture(uCameraTex, vTexCoord + vec2(stepUv.x, 0.0)).rgb;
        vec3 n2 = texture(uCameraTex, vTexCoord - vec2(stepUv.x, 0.0)).rgb;
        vec3 n3 = texture(uCameraTex, vTexCoord + vec2(0.0, stepUv.y)).rgb;
        vec3 n4 = texture(uCameraTex, vTexCoord - vec2(0.0, stepUv.y)).rgb;
        blurAvg = (raw + n1 + n2 + n3 + n4) * 0.2;
    }

    // 12-tap dual-ring circular PSF scatter kernel in linear light
    vec3 psf = vec3(0.0);
    if (uHalation > 0.005 || uBloom > 0.005) {
        vec2 r1 = uTexelSize * 5.0;
        vec2 r2 = uTexelSize * 12.5;
        vec3 inner =
            samplePsfExcessCam(vTexCoord + vec2( 0.707,  0.707) * r1) +
            samplePsfExcessCam(vTexCoord + vec2(-0.707,  0.707) * r1) +
            samplePsfExcessCam(vTexCoord + vec2( 0.707, -0.707) * r1) +
            samplePsfExcessCam(vTexCoord + vec2(-0.707, -0.707) * r1);
        vec3 outer =
            samplePsfExcessCam(vTexCoord + vec2( 1.0,    0.0)   * r2) +
            samplePsfExcessCam(vTexCoord + vec2(-1.0,    0.0)   * r2) +
            samplePsfExcessCam(vTexCoord + vec2( 0.0,    1.0)   * r2) +
            samplePsfExcessCam(vTexCoord + vec2( 0.0,   -1.0)   * r2) +
            samplePsfExcessCam(vTexCoord + vec2( 0.707,  0.707) * r2) +
            samplePsfExcessCam(vTexCoord + vec2(-0.707,  0.707) * r2) +
            samplePsfExcessCam(vTexCoord + vec2( 0.707, -0.707) * r2) +
            samplePsfExcessCam(vTexCoord + vec2(-0.707, -0.707) * r2);
        psf = inner * 0.11 + outer * 0.07;
    }

    vec3 graded = applyFullGrade(raw, blurAvg, psf, vScreenUv);

    // Live-only clipping zebras (never included in STILL_FRAGMENT_SHADER)
    if (uZebraEnabled != 0) {
        float peak = max(graded.r, max(graded.g, graded.b));
        float lum = luma709(graded);
        vec2 px = vScreenUv * max(uResolution, vec2(320.0));
        if (peak > 0.975) {
            float stripe = step(0.5, fract((px.x + px.y + uZebraPhase) / 14.0));
            graded = mix(graded, vec3(1.0, 0.38, 0.12), stripe * 0.65);
        } else if (lum < 0.022) {
            float s1 = step(0.80, fract((px.x + px.y) / 12.0));
            float s2 = step(0.80, fract((px.x - px.y) / 12.0));
            float cross = max(s1, s2);
            graded = mix(graded, vec3(0.18, 0.45, 0.96), cross * 0.55);
        }
    }

    fragColor = vec4(graded, 1.0);
}
"""

    const val STILL_VERTEX_SHADER: String = """#version 300 es
layout(location = 0) in vec4 aPosition;
layout(location = 1) in vec2 aTexCoord;

// xy = uv offset, zw = uv scale (center-crop in GPU)
uniform vec4 uCropRect;
// Optional vertical flip (0.0 keeps upright orientation for GLUtils.texImage2D -> glReadPixels -> Bitmap)
uniform float uFlipY;

out vec2 vTexCoord;
out vec2 vScreenUv;

void main() {
    gl_Position = aPosition;
    vec2 baseUv = vec2(aTexCoord.x, mix(aTexCoord.y, 1.0 - aTexCoord.y, uFlipY));
    vTexCoord = uCropRect.xy + baseUv * uCropRect.zw;
    vScreenUv = aTexCoord;
}
"""

    const val STILL_FRAGMENT_SHADER: String = """#version 300 es
precision highp float;
precision highp sampler3D;

uniform sampler2D uInputTex;

in vec2 vTexCoord;
in vec2 vScreenUv;
out vec4 fragColor;
""" + GRADE_FUNCTIONS_GLSL + """
vec3 samplePsfExcessStill(vec2 uv) {
    vec3 lin = srgbToLinear(texture(uInputTex, clamp(uv, 0.0, 1.0)).rgb);
    return max(lin - vec3(0.68), vec3(0.0)) / 0.32;
}

void main() {
    vec3 raw = texture(uInputTex, vTexCoord).rgb;

    vec2 stepUv = uTexelSize * 2.5;
    vec3 blurAvg = raw;
    if (abs(uClarity) > 0.01) {
        vec3 n1 = texture(uInputTex, clamp(vTexCoord + vec2(stepUv.x, 0.0), 0.0, 1.0)).rgb;
        vec3 n2 = texture(uInputTex, clamp(vTexCoord - vec2(stepUv.x, 0.0), 0.0, 1.0)).rgb;
        vec3 n3 = texture(uInputTex, clamp(vTexCoord + vec2(0.0, stepUv.y), 0.0, 1.0)).rgb;
        vec3 n4 = texture(uInputTex, clamp(vTexCoord - vec2(0.0, stepUv.y), 0.0, 1.0)).rgb;
        blurAvg = (raw + n1 + n2 + n3 + n4) * 0.2;
    }

    // 12-tap dual-ring circular PSF scatter kernel in linear light
    vec3 psf = vec3(0.0);
    if (uHalation > 0.005 || uBloom > 0.005) {
        vec2 r1 = uTexelSize * 9.0;
        vec2 r2 = uTexelSize * 21.0;
        vec3 inner =
            samplePsfExcessStill(vTexCoord + vec2( 0.707,  0.707) * r1) +
            samplePsfExcessStill(vTexCoord + vec2(-0.707,  0.707) * r1) +
            samplePsfExcessStill(vTexCoord + vec2( 0.707, -0.707) * r1) +
            samplePsfExcessStill(vTexCoord + vec2(-0.707, -0.707) * r1);
        vec3 outer =
            samplePsfExcessStill(vTexCoord + vec2( 1.0,    0.0)   * r2) +
            samplePsfExcessStill(vTexCoord + vec2(-1.0,    0.0)   * r2) +
            samplePsfExcessStill(vTexCoord + vec2( 0.0,    1.0)   * r2) +
            samplePsfExcessStill(vTexCoord + vec2( 0.0,   -1.0)   * r2) +
            samplePsfExcessStill(vTexCoord + vec2( 0.707,  0.707) * r2) +
            samplePsfExcessStill(vTexCoord + vec2(-0.707,  0.707) * r2) +
            samplePsfExcessStill(vTexCoord + vec2( 0.707, -0.707) * r2) +
            samplePsfExcessStill(vTexCoord + vec2(-0.707, -0.707) * r2);
        psf = inner * 0.11 + outer * 0.07;
    }

    vec3 graded = applyFullGrade(raw, blurAvg, psf, vScreenUv);
    // 1-LSB triangular-PDF (TPDF) anti-banding dither for smooth 8-bit skies & vignettes
    float d1 = hashNoise(gl_FragCoord.xy, uGrainSeed);
    float d2 = hashNoise(gl_FragCoord.xy + vec2(17.1, 31.7), uGrainSeed + 1.9);
    graded = clamp(graded + vec3((d1 - d2) / 255.0), 0.0, 1.0);
    fragColor = vec4(graded, 1.0);
}
"""

    fun isValidGradeFunctionsOverride(glsl: String?): Boolean {
        if (glsl.isNullOrBlank()) return false
        if (glsl.length > 65_536) return false
        return glsl.contains("applyFullGrade") && glsl.contains("srgbToLinear")
    }

    fun buildCameraFragmentShader(gradeFunctionsOverride: String?): String {
        if (!isValidGradeFunctionsOverride(gradeFunctionsOverride)) return CAMERA_FRAGMENT_SHADER
        return CAMERA_FRAGMENT_SHADER.replace(GRADE_FUNCTIONS_GLSL, gradeFunctionsOverride!!.trim())
    }

    fun buildStillFragmentShader(gradeFunctionsOverride: String?): String {
        if (!isValidGradeFunctionsOverride(gradeFunctionsOverride)) return STILL_FRAGMENT_SHADER
        return STILL_FRAGMENT_SHADER.replace(GRADE_FUNCTIONS_GLSL, gradeFunctionsOverride!!.trim())
    }

    fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            throw RuntimeException("GLSL shader compile error: $log")
        }
        return shader
    }

    fun linkProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSource)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (status[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(program)
            GLES30.glDeleteProgram(program)
            throw RuntimeException("GLSL program link error: $log")
        }
        return program
    }
}

/**
 * Cached uniform locations and safe uploader shared by both CameraGlRenderer and ImageBurnInProcessor.
 */
class GradeUniformBinder(private val program: Int) {
    private val uLutTex = GLES30.glGetUniformLocation(program, "uLutTex")
    private val uLutSize = GLES30.glGetUniformLocation(program, "uLutSize")
    private val uLutStrength = GLES30.glGetUniformLocation(program, "uLutStrength")
    private val uLutEnabled = GLES30.glGetUniformLocation(program, "uLutEnabled")

    private val uExposureEv = GLES30.glGetUniformLocation(program, "uExposureEv")
    private val uHighlightProtect = GLES30.glGetUniformLocation(program, "uHighlightProtect")
    private val uContrast = GLES30.glGetUniformLocation(program, "uContrast")
    private val uHighlights = GLES30.glGetUniformLocation(program, "uHighlights")
    private val uShadows = GLES30.glGetUniformLocation(program, "uShadows")
    private val uWhites = GLES30.glGetUniformLocation(program, "uWhites")
    private val uBlacks = GLES30.glGetUniformLocation(program, "uBlacks")
    private val uFade = GLES30.glGetUniformLocation(program, "uFade")
    private val uHighlightRolloff = GLES30.glGetUniformLocation(program, "uHighlightRolloff")

    private val uTemperature = GLES30.glGetUniformLocation(program, "uTemperature")
    private val uTint = GLES30.glGetUniformLocation(program, "uTint")
    private val uVibrance = GLES30.glGetUniformLocation(program, "uVibrance")
    private val uSaturation = GLES30.glGetUniformLocation(program, "uSaturation")
    private val uSkinProtection = GLES30.glGetUniformLocation(program, "uSkinProtection")
    private val uMonochrome = GLES30.glGetUniformLocation(program, "uMonochrome")

    private val uShadowHueDeg = GLES30.glGetUniformLocation(program, "uShadowHueDeg")
    private val uShadowStrength = GLES30.glGetUniformLocation(program, "uShadowStrength")
    private val uHighlightHueDeg = GLES30.glGetUniformLocation(program, "uHighlightHueDeg")
    private val uHighlightStrength = GLES30.glGetUniformLocation(program, "uHighlightStrength")
    private val uSplitBalance = GLES30.glGetUniformLocation(program, "uSplitBalance")

    private val uHslBands = GLES30.glGetUniformLocation(program, "uHslBands")

    private val uGrainAmount = GLES30.glGetUniformLocation(program, "uGrainAmount")
    private val uGrainSize = GLES30.glGetUniformLocation(program, "uGrainSize")
    private val uGrainSeed = GLES30.glGetUniformLocation(program, "uGrainSeed")
    private val uHalation = GLES30.glGetUniformLocation(program, "uHalation")
    private val uBloom = GLES30.glGetUniformLocation(program, "uBloom")
    private val uVignette = GLES30.glGetUniformLocation(program, "uVignette")
    private val uClarity = GLES30.glGetUniformLocation(program, "uClarity")

    private val uTexelSize = GLES30.glGetUniformLocation(program, "uTexelSize")
    private val uResolution = GLES30.glGetUniformLocation(program, "uResolution")

    private val uSplitEnabled = GLES30.glGetUniformLocation(program, "uSplitEnabled")
    private val uSplitPosition = GLES30.glGetUniformLocation(program, "uSplitPosition")

    private val hslBuffer = FloatArray(HslBandAdjustment.BAND_COUNT * 3)

    fun bind(
        gradeIn: ColorGradeParams,
        lutEnabled: Boolean,
        lutSize: Int,
        texWidth: Int,
        texHeight: Int,
        outWidth: Int,
        outHeight: Int,
        grainSeed: Float,
        splitEnabled: Boolean,
        splitPosition: Float,
        highlightProtect: Boolean = false
    ) {
        val g = gradeIn.normalized()

        GLES30.glUniform1i(uLutTex, 1)
        GLES30.glUniform1f(uLutSize, lutSize.coerceAtLeast(2).toFloat())
        GLES30.glUniform1f(uLutStrength, if (lutEnabled) g.lutStrength else 0f)
        GLES30.glUniform1i(uLutEnabled, if (lutEnabled && g.lutStrength > 0.001f) 1 else 0)

        GLES30.glUniform1f(uExposureEv, g.exposureEv)
        GLES30.glUniform1i(uHighlightProtect, if (highlightProtect) 1 else 0)
        GLES30.glUniform1f(uContrast, g.contrast)
        GLES30.glUniform1f(uHighlights, g.highlights)
        GLES30.glUniform1f(uShadows, g.shadows)
        GLES30.glUniform1f(uWhites, g.whites)
        GLES30.glUniform1f(uBlacks, g.blacks)
        GLES30.glUniform1f(uFade, g.fade)
        GLES30.glUniform1f(uHighlightRolloff, g.highlightRolloff)

        GLES30.glUniform1f(uTemperature, g.temperature)
        GLES30.glUniform1f(uTint, g.tint)
        GLES30.glUniform1f(uVibrance, g.vibrance)
        GLES30.glUniform1f(uSaturation, g.saturation)
        GLES30.glUniform1f(uSkinProtection, g.skinProtection)
        GLES30.glUniform1i(uMonochrome, if (g.monochrome) 1 else 0)

        GLES30.glUniform1f(uShadowHueDeg, g.splitTone.shadowHueDeg)
        GLES30.glUniform1f(uShadowStrength, g.splitTone.shadowStrength)
        GLES30.glUniform1f(uHighlightHueDeg, g.splitTone.highlightHueDeg)
        GLES30.glUniform1f(uHighlightStrength, g.splitTone.highlightStrength)
        GLES30.glUniform1f(uSplitBalance, g.splitTone.balance)

        for (i in 0 until HslBandAdjustment.BAND_COUNT) {
            val band = g.hslBands[i]
            hslBuffer[i * 3] = band.hueShiftDeg
            hslBuffer[i * 3 + 1] = band.saturation
            hslBuffer[i * 3 + 2] = band.luminance
        }
        GLES30.glUniform3fv(uHslBands, HslBandAdjustment.BAND_COUNT, hslBuffer, 0)

        GLES30.glUniform1f(uGrainAmount, g.grainAmount)
        GLES30.glUniform1f(uGrainSize, g.grainSize)
        GLES30.glUniform1f(uGrainSeed, grainSeed)
        GLES30.glUniform1f(uHalation, g.halation)
        GLES30.glUniform1f(uBloom, g.bloom)
        GLES30.glUniform1f(uVignette, g.vignette)
        GLES30.glUniform1f(uClarity, g.clarity)

        GLES30.glUniform2f(uTexelSize, 1f / texWidth.coerceAtLeast(1), 1f / texHeight.coerceAtLeast(1))
        GLES30.glUniform2f(uResolution, outWidth.coerceAtLeast(1).toFloat(), outHeight.coerceAtLeast(1).toFloat())

        GLES30.glUniform1i(uSplitEnabled, if (splitEnabled) 1 else 0)
        GLES30.glUniform1f(uSplitPosition, splitPosition.coerceIn(0.05f, 0.95f))
    }

    /** Utility check that prevents unused warnings and documents power parity. */
    fun evPreviewMultiplier(ev: Float): Float = 2f.pow(ev)
}
