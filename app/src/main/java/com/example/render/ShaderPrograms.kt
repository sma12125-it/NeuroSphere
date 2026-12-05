package com.example.render

import android.opengl.GLES30
import android.util.Log

object ShaderPrograms {
    private const val TAG = "NeuroShader"

    private const val SHARED_DISPLACEMENT_GLSL = """
        vec3 hashCurl(vec3 p, float t) {
            float n1 = sin(p.y * 2.7 + t * 1.4) * cos(p.z * 2.3 - t * 1.1);
            float n2 = sin(p.z * 2.9 - t * 1.3) * cos(p.x * 2.5 + t * 1.2);
            float n3 = sin(p.x * 2.4 + t * 1.5) * cos(p.y * 2.8 - t * 0.9);
            return vec3(n1, n2, n3);
        }

        vec3 applyProceduralMotion(
            vec3 pos,
            float seed,
            float driftTime,
            int motionType,
            float motionFreq,
            float motionAmp,
            float motionTurb,
            vec3 motionAxis
        ) {
            float ft = driftTime * max(0.2, motionFreq);
            float amp = clamp(motionAmp, 0.0, 2.2);
            vec3 outPos = pos;

            if (motionType == 1) {
                // WING_FLAP: bilateral symmetric lift along |x|
                float wingSpan = smoothstep(0.08, 0.95, abs(pos.x));
                float flap = sin(ft * 3.4 - abs(pos.x) * 1.35) * wingSpan * 0.36 * amp;
                outPos.y += flap;
                outPos.z -= abs(flap) * 0.22;
            } else if (motionType == 2) {
                // HEARTBEAT: double-beat lub-dub radial contraction
                float cycle = fract(ft * 0.85);
                float lub = exp(-cycle * 9.5);
                float dub = exp(-max(0.0, cycle - 0.24) * 13.0) * step(0.24, cycle) * 0.7;
                float beat = (lub + dub) * 0.14 * amp;
                outPos *= (1.0 + beat);
            } else if (motionType == 3) {
                // ORBITAL_SPIN: differential rotational shear around axis
                float r = length(pos.xz) + 0.01;
                float ang = (0.18 * amp / (0.35 + r)) * sin(ft * 0.9 + r * 1.2);
                float c = cos(ang);
                float s = sin(ang);
                outPos.x = pos.x * c - pos.z * s;
                outPos.z = pos.x * s + pos.z * c;
                outPos.y += sin(ft * 1.4 + r * 3.0) * 0.035 * amp;
            } else if (motionType == 4) {
                // SWAY_WAVE: height-weighted wind / fluid undulation
                float swayW = smoothstep(-1.1, 1.1, pos.y);
                outPos.x += sin(ft * 2.1 + pos.y * 2.4 + seed * 1.5) * 0.12 * amp * swayW;
                outPos.z += cos(ft * 1.7 + pos.x * 2.1) * 0.08 * amp * swayW;
            } else if (motionType == 6) {
                // FLOATING_DRIFT: gentle zero-gravity bobbing
                outPos.y += sin(ft * 1.1 + seed * 6.2831) * 0.07 * amp;
                outPos.x += cos(ft * 0.8 + seed * 4.1) * 0.04 * amp;
            }

            if (motionTurb > 0.001) {
                vec3 turbCurl = hashCurl(pos * 1.2 + vec3(seed * 3.1), ft + seed * 6.2831);
                outPos += turbCurl * (0.022 * motionTurb * amp);
            }
            return outPos;
        }

        vec3 computeDisplacedPosition(
            vec3 prevPos,
            vec3 nextPos,
            float seed,
            float time,
            float animSpeed,
            float morphProgress,
            float dispersionEnergy,
            float dispersionTime,
            float audioLow,
            float audioMid,
            float audioHigh,
            float audioSens,
            vec3 touchPos,
            float touchActive,
            int touchMode,
            float touchStrength,
            vec3 impulsePos,
            float impulseAge,
            float impulseStrength,
            int avatarState,
            float speechEnergy,
            float speechLow,
            float speechMid,
            float speechHigh,
            float speechWavePhase,
            float neuralWaveEnabled,
            float visemeOpen,
            int motionType,
            float motionFreq,
            float motionAmp,
            float motionTurb,
            vec3 motionAxis,
            out float energyBoost,
            out float waveHighlight
        ) {
            float stagger = seed * 0.28;
            float rawT = clamp((morphProgress * 1.28 - stagger), 0.0, 1.0);
            float t = rawT * rawT * (3.0 - 2.0 * rawT);
            vec3 basePos = mix(prevPos, nextPos, t);

            float arcWeight = sin(t * 3.14159265);
            vec3 swirlAxis = normalize(vec3(sin(seed * 19.3), cos(seed * 13.7), sin(seed * 7.1)) + vec3(0.001));
            vec3 morphCurl = cross(basePos, swirlAxis) * (0.45 * arcWeight) +
                             hashCurl(basePos * 1.4, time * 1.2 + seed * 6.28) * (0.24 * arcWeight);
            basePos += morphCurl;

            float driftTime = time * animSpeed;
            vec3 organic = hashCurl(basePos * 1.15 + vec3(seed * 4.0), driftTime + seed * 6.2831);
            float breathe = 1.0 + 0.024 * sin(driftTime * 1.6 + length(basePos) * 2.0);
            vec3 pos = applyProceduralMotion(
                basePos * breathe,
                seed,
                driftTime,
                motionType,
                motionFreq,
                motionAmp,
                motionTurb,
                motionAxis
            ) + organic * (0.018 * animSpeed);

            energyBoost = 0.0;
            waveHighlight = 0.0;

            // Dispersion wave
            if (dispersionEnergy > 0.001) {
                vec3 dir = normalize(basePos + vec3(0.0001, 0.0002, 0.0001));
                vec3 tangent = normalize(cross(dir, vec3(0.0, 1.0, 0.15)) + vec3(0.001));
                float wave = sin(dispersionTime * 6.0 - seed * 3.14);
                pos += dir * (dispersionEnergy * (1.35 + 0.55 * seed));
                pos += tangent * (dispersionEnergy * 0.75 * wave);
                pos += organic * (dispersionEnergy * 0.45);
                energyBoost += dispersionEnergy * 0.5;
            }

            // Live microphone audio reactivity
            float lowForce = audioLow * audioSens;
            float midForce = audioMid * audioSens;
            float highForce = audioHigh * audioSens;
            if (lowForce + midForce + highForce > 0.001) {
                vec3 radial = normalize(pos + vec3(0.0001));
                pos += radial * (lowForce * 0.36 * (0.6 + 0.4 * sin(length(basePos) * 4.0 - time * 5.0)));
                pos.y += sin(pos.x * 4.2 + time * 7.0) * (midForce * 0.11);
                pos.x += cos(pos.z * 4.2 + time * 6.5) * (midForce * 0.11);
                pos += organic * (highForce * 0.10);
                energyBoost += clamp(lowForce * 0.35 + highForce * 0.85, 0.0, 1.2);
            }

            // Living AI Avatar state & real output-audio Neural Speech Waves
            if (avatarState == 1) {
                // LISTENING: attentive crisp rim focus + subtle inhale
                float listenPulse = 0.5 + 0.5 * sin(time * 3.6 - length(basePos) * 2.2);
                pos *= (0.985 + 0.02 * listenPulse);
                waveHighlight += 0.25 * listenPulse;
            } else if (avatarState == 2) {
                // THINKING: coherent cortical wave sweep across lobes
                float thinkWave = sin(basePos.x * 3.2 - time * 4.2 + basePos.y * 1.8);
                float crest = smoothstep(0.25, 1.0, thinkWave);
                pos += normalize(pos + vec3(0.001)) * (crest * 0.045);
                pos.x += sin(time * 2.4 + basePos.y * 2.5) * 0.025;
                waveHighlight += crest * 0.65;
                energyBoost += crest * 0.35;
            } else if (avatarState == 3) {
                // SPEAKING: genuine output-audio FFT driven Neural Speech Waves
                float rDist = length(basePos);
                float activeSpeech = clamp(speechEnergy * 1.4, 0.0, 1.5);
                if (neuralWaveEnabled > 0.5 && activeSpeech > 0.01) {
                    float waveFront = sin(rDist * 5.6 - speechWavePhase) * 0.5 + 0.5;
                    float lobeWave = sin(basePos.x * 3.8 + speechWavePhase * 0.7) * 0.5 + 0.5;
                    float combinedWave = mix(waveFront, lobeWave, 0.35);
                    vec3 radial = normalize(pos + vec3(0.0001));
                    pos += radial * (speechLow * 0.18 + combinedWave * speechMid * 0.16);
                    pos += organic * (speechHigh * 0.085);
                    waveHighlight += combinedWave * clamp(activeSpeech, 0.0, 1.0);
                    energyBoost += clamp(speechMid * 0.65 + speechHigh * 0.55, 0.0, 1.25);
                }
                // Future viseme / jaw-zone articulation hook for face/character avatars
                if (visemeOpen > 0.01 && basePos.y < -0.10 && basePos.y > -0.85 && basePos.z > 0.25) {
                    float mouthMask = smoothstep(-0.10, -0.45, basePos.y) * smoothstep(0.25, 0.65, basePos.z);
                    pos.y -= mouthMask * visemeOpen * 0.14;
                }
            } else if (avatarState == 4) {
                // INTERRUPTED: brief crisp outward recoil
                pos *= 1.08;
                energyBoost += 0.6;
            } else if (avatarState == 5) {
                // ERROR / ATTENTION
                float errPulse = 0.5 + 0.5 * sin(time * 6.0);
                waveHighlight += errPulse * 0.75;
            }

            // Touch hold / drag field (Mode: 0=Repel, 1=Attract, 2=Vortex)
            if (touchActive > 0.01 && touchMode != 3) {
                vec3 diff = pos - touchPos;
                float dist = length(diff) + 0.0001;
                float radius = 1.05;
                if (dist < radius) {
                    float falloff = 1.0 - (dist / radius);
                    float smoothFalloff = falloff * falloff;
                    vec3 dir = diff / dist;
                    if (touchMode == 0) {
                        pos += dir * (smoothFalloff * 0.78 * touchStrength * touchActive);
                    } else if (touchMode == 1) {
                        pos -= dir * (smoothFalloff * 0.62 * touchStrength * touchActive);
                    } else if (touchMode == 2) {
                        vec3 vortexDir = normalize(cross(dir, vec3(0.0, 0.0, 1.0)) + vec3(0.0001));
                        pos += vortexDir * (smoothFalloff * 0.72 * touchStrength * touchActive);
                        pos -= dir * (smoothFalloff * 0.20 * touchStrength * touchActive);
                    }
                    energyBoost += smoothFalloff * 0.85 * touchActive;
                }
            }

            // Tap shockwave ripple
            if (impulseStrength > 0.005 && impulseAge < 2.2) {
                vec3 diff = pos - impulsePos;
                float dist = length(diff) + 0.0001;
                vec3 dir = diff / dist;
                float waveRadius = impulseAge * 2.2;
                float ringDist = abs(dist - waveRadius);
                float ringMask = exp(-ringDist * 3.8) * exp(-impulseAge * 2.4);
                float springOsc = cos(impulseAge * 13.0 - dist * 4.5);
                pos += dir * (ringMask * springOsc * 0.42 * impulseStrength);
                energyBoost += ringMask * 0.9 * impulseStrength;
            }

            return pos;
        }
    """

    const val PARTICLE_VERTEX_SHADER = """#version 300 es
        precision highp float;

        layout(location = 0) in vec3 aPrevPos;
        layout(location = 1) in vec3 aNextPos;
        layout(location = 2) in vec3 aPrevColor;
        layout(location = 3) in vec3 aNextColor;
        layout(location = 4) in vec4 aProps;

        uniform mat4 uMvpMatrix;
        uniform mat4 uMvMatrix;
        uniform float uTime;
        uniform float uAnimSpeed;
        uniform float uMorphProgress;
        uniform float uDispersionEnergy;
        uniform float uDispersionTime;
        uniform float uParticleSizeScale;
        uniform float uPixelRatio;
        uniform float uAudioLow;
        uniform float uAudioMid;
        uniform float uAudioHigh;
        uniform float uAudioSens;
        uniform vec3 uTouchPos;
        uniform float uTouchActive;
        uniform int uTouchMode;
        uniform float uTouchStrength;
        uniform vec3 uImpulsePos;
        uniform float uImpulseAge;
        uniform float uImpulseStrength;

        uniform int uAvatarState;
        uniform float uSpeechEnergy;
        uniform float uSpeechLow;
        uniform float uSpeechMid;
        uniform float uSpeechHigh;
        uniform float uSpeechWavePhase;
        uniform float uNeuralWaveEnabled;
        uniform float uVisemeOpen;

        uniform int uMotionType;
        uniform float uMotionFreq;
        uniform float uMotionAmp;
        uniform float uMotionTurb;
        uniform vec3 uMotionAxis;

        out vec3 vColor;
        out float vAlpha;
        out float vBrightness;

        $SHARED_DISPLACEMENT_GLSL

        void main() {
            float energyBoost = 0.0;
            float waveHighlight = 0.0;
            vec3 pos = computeDisplacedPosition(
                aPrevPos, aNextPos, aProps.w, uTime, uAnimSpeed, uMorphProgress,
                uDispersionEnergy, uDispersionTime, uAudioLow, uAudioMid, uAudioHigh, uAudioSens,
                uTouchPos, uTouchActive, uTouchMode, uTouchStrength,
                uImpulsePos, uImpulseAge, uImpulseStrength,
                uAvatarState, uSpeechEnergy, uSpeechLow, uSpeechMid, uSpeechHigh,
                uSpeechWavePhase, uNeuralWaveEnabled, uVisemeOpen,
                uMotionType, uMotionFreq, uMotionAmp, uMotionTurb, uMotionAxis,
                energyBoost, waveHighlight
            );

            vec4 mvPos = uMvMatrix * vec4(pos, 1.0);
            gl_Position = uMvpMatrix * vec4(pos, 1.0);

            float dist = max(0.8, -mvPos.z);
            float shimmer = 0.88 + 0.22 * sin(uTime * 2.5 * uAnimSpeed + aProps.w * 31.415);
            float pointSize = (aProps.x * uParticleSizeScale * uPixelRatio * 13.5) / dist;
            gl_PointSize = clamp(pointSize * (1.0 + energyBoost * 0.42 + waveHighlight * 0.28), 1.4, 48.0);

            float rawT = clamp((uMorphProgress * 1.28 - aProps.w * 0.28), 0.0, 1.0);
            float colorT = rawT * rawT * (3.0 - 2.0 * rawT);
            vec3 baseColor = mix(aPrevColor, aNextColor, colorT);

            // Audio & Living Avatar spectral accents
            vec3 audioAccent = vec3(0.62, 0.31, 0.95);
            baseColor = mix(baseColor, audioAccent, clamp(uAudioMid * uAudioSens * 0.45, 0.0, 0.55));
            if (uAvatarState == 2) {
                baseColor = mix(baseColor, vec3(0.75, 0.48, 1.0), clamp(waveHighlight * 0.55, 0.0, 0.7));
            } else if (uAvatarState == 3) {
                vec3 speechTint = mix(vec3(0.0, 0.96, 1.0), vec3(0.95, 0.82, 1.0), clamp(uSpeechHigh, 0.0, 1.0));
                baseColor = mix(baseColor, speechTint, clamp(waveHighlight * 0.58, 0.0, 0.75));
            } else if (uAvatarState == 5) {
                baseColor = mix(baseColor, vec3(1.0, 0.35, 0.25), clamp(waveHighlight * 0.65, 0.0, 0.75));
            }
            baseColor = mix(baseColor, vec3(0.90, 0.98, 1.0), clamp(energyBoost * 0.35, 0.0, 0.6));

            float depthFade = clamp(1.38 - (dist * 0.13), 0.35, 1.0);
            vColor = baseColor;
            vAlpha = aProps.z * depthFade;
            vBrightness = aProps.y * shimmer * (1.0 + energyBoost * 0.75 + waveHighlight * 0.55);
        }
    """

    const val PARTICLE_FRAGMENT_SHADER = """#version 300 es
        precision mediump float;

        in vec3 vColor;
        in float vAlpha;
        in float vBrightness;

        uniform float uGlowIntensity;

        out vec4 fragColor;

        void main() {
            vec2 coord = gl_PointCoord - vec2(0.5);
            float r2 = dot(coord, coord) * 4.0;
            if (r2 > 1.0) discard;

            float core = exp(-r2 * 6.5);
            float halo = exp(-r2 * 2.1) * (0.46 * uGlowIntensity);
            float intensity = (core + halo) * vBrightness;

            vec3 hotCore = mix(vColor, vec3(1.0, 1.0, 1.0), core * 0.55);
            float alpha = clamp((core * 0.92 + halo * 0.55) * vAlpha, 0.0, 1.0);
            fragColor = vec4(hotCore * intensity, alpha);
        }
    """

    const val LINE_VERTEX_SHADER = """#version 300 es
        precision highp float;

        layout(location = 0) in vec3 aPrevPos;
        layout(location = 1) in vec3 aNextPos;
        layout(location = 2) in vec3 aPrevColor;
        layout(location = 3) in vec3 aNextColor;
        layout(location = 4) in vec4 aProps;

        uniform mat4 uMvpMatrix;
        uniform mat4 uMvMatrix;
        uniform float uTime;
        uniform float uAnimSpeed;
        uniform float uMorphProgress;
        uniform float uDispersionEnergy;
        uniform float uDispersionTime;
        uniform float uAudioLow;
        uniform float uAudioMid;
        uniform float uAudioHigh;
        uniform float uAudioSens;
        uniform vec3 uTouchPos;
        uniform float uTouchActive;
        uniform int uTouchMode;
        uniform float uTouchStrength;
        uniform vec3 uImpulsePos;
        uniform float uImpulseAge;
        uniform float uImpulseStrength;

        uniform int uAvatarState;
        uniform float uSpeechEnergy;
        uniform float uSpeechLow;
        uniform float uSpeechMid;
        uniform float uSpeechHigh;
        uniform float uSpeechWavePhase;
        uniform float uNeuralWaveEnabled;
        uniform float uVisemeOpen;

        uniform int uMotionType;
        uniform float uMotionFreq;
        uniform float uMotionAmp;
        uniform float uMotionTurb;
        uniform vec3 uMotionAxis;

        uniform float uConnectionBrightness;
        uniform float uConnectionAnimated;

        out vec3 vLineColor;
        out float vLineAlpha;

        $SHARED_DISPLACEMENT_GLSL

        void main() {
            float energyBoost = 0.0;
            float waveHighlight = 0.0;
            vec3 pos = computeDisplacedPosition(
                aPrevPos, aNextPos, aProps.w, uTime, uAnimSpeed, uMorphProgress,
                uDispersionEnergy, uDispersionTime, uAudioLow, uAudioMid, uAudioHigh, uAudioSens,
                uTouchPos, uTouchActive, uTouchMode, uTouchStrength,
                uImpulsePos, uImpulseAge, uImpulseStrength,
                uAvatarState, uSpeechEnergy, uSpeechLow, uSpeechMid, uSpeechHigh,
                uSpeechWavePhase, uNeuralWaveEnabled, uVisemeOpen,
                uMotionType, uMotionFreq, uMotionAmp, uMotionTurb, uMotionAxis,
                energyBoost, waveHighlight
            );

            vec4 mvPos = uMvMatrix * vec4(pos, 1.0);
            gl_Position = uMvpMatrix * vec4(pos, 1.0);

            float rawT = clamp((uMorphProgress * 1.28 - aProps.w * 0.28), 0.0, 1.0);
            float colorT = rawT * rawT * (3.0 - 2.0 * rawT);
            vLineColor = mix(aPrevColor, aNextColor, colorT);
            if (waveHighlight > 0.05) {
                vLineColor = mix(vLineColor, vec3(0.42, 0.96, 1.0), clamp(waveHighlight * 0.55, 0.0, 0.7));
            }

            float dist = max(0.8, -mvPos.z);
            float morphFade = 1.0 - 0.72 * sin(colorT * 3.14159265);
            float dispFade = 1.0 - clamp(uDispersionEnergy * 0.75, 0.0, 0.85);
            float pulse = (uConnectionAnimated > 0.5)
                ? (0.68 + 0.32 * sin(uTime * 2.6 + aProps.w * 14.0 + length(pos) * 3.0))
                : 0.85;
            vLineAlpha = clamp(
                (0.11 + energyBoost * 0.14 + waveHighlight * 0.18) *
                uConnectionBrightness * morphFade * dispFade * pulse *
                clamp(1.3 - dist * 0.12, 0.22, 1.0),
                0.0,
                0.48
            );
        }
    """

    const val LINE_FRAGMENT_SHADER = """#version 300 es
        precision mediump float;

        in vec3 vLineColor;
        in float vLineAlpha;

        out vec4 fragColor;

        void main() {
            fragColor = vec4(vLineColor, vLineAlpha);
        }
    """

    const val BG_VERTEX_SHADER = """#version 300 es
        precision mediump float;
        layout(location = 0) in vec2 aPos;
        out vec2 vUv;
        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.999, 1.0);
        }
    """

    const val BG_FRAGMENT_SHADER = """#version 300 es
        precision mediump float;
        in vec2 vUv;
        uniform float uTime;
        uniform float uAudioLow;
        uniform int uBgTheme;
        out vec4 fragColor;
        void main() {
            vec2 centered = vUv - vec2(0.5, 0.5);
            float dist = length(centered);
            float breathe = 0.04 * sin(uTime * 0.6) + uAudioLow * 0.09;

            vec3 voidColor = vec3(0.015, 0.025, 0.055);
            vec3 nebulaCore = vec3(0.032, 0.075, 0.165);
            vec3 tint = vec3(0.06, 0.025, 0.11);

            if (uBgTheme == 1) {
                // Deep Obsidian
                voidColor = vec3(0.008, 0.010, 0.016);
                nebulaCore = vec3(0.022, 0.030, 0.048);
                tint = vec3(0.015, 0.025, 0.045);
            } else if (uBgTheme == 2) {
                // Nebula Violet
                voidColor = vec3(0.025, 0.014, 0.055);
                nebulaCore = vec3(0.075, 0.032, 0.145);
                tint = vec3(0.02, 0.075, 0.12);
            } else if (uBgTheme == 3) {
                // Pure Black
                voidColor = vec3(0.0, 0.0, 0.0);
                nebulaCore = vec3(0.006, 0.008, 0.012);
                tint = vec3(0.0, 0.0, 0.0);
            }

            float radial = exp(-dist * (3.1 - breathe));
            vec3 col = mix(voidColor, nebulaCore, radial * 0.85);
            col += tint * exp(-length(centered - vec2(0.18, -0.14)) * 3.8) * 0.6;
            fragColor = vec4(col, 1.0);
        }
    """

    const val RIPPLE_VERTEX_SHADER = """#version 300 es
        precision highp float;
        layout(location = 0) in vec2 aQuad;
        uniform mat4 uMvpMatrix;
        uniform vec3 uRippleCenter;
        uniform vec3 uCameraRight;
        uniform vec3 uCameraUp;
        uniform float uRippleScale;
        out vec2 vLocal;
        void main() {
            vLocal = aQuad;
            vec3 worldPos = uRippleCenter +
                (uCameraRight * aQuad.x + uCameraUp * aQuad.y) * uRippleScale;
            gl_Position = uMvpMatrix * vec4(worldPos, 1.0);
        }
    """

    const val RIPPLE_FRAGMENT_SHADER = """#version 300 es
        precision mediump float;
        in vec2 vLocal;
        uniform float uRippleAlpha;
        uniform vec3 uRippleColor;
        out vec4 fragColor;
        void main() {
            float r = length(vLocal);
            if (r > 1.0) discard;
            float ring1 = exp(-pow((r - 0.72) * 8.5, 2.0));
            float ring2 = exp(-pow((r - 0.36) * 9.5, 2.0)) * 0.55;
            float alpha = (ring1 + ring2) * uRippleAlpha;
            fragColor = vec4(uRippleColor, alpha);
        }
    """

    fun compileProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSource)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
        if (vs == 0 || fs == 0) return 0

        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)

        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            Log.e(TAG, "Program link error: ${GLES30.glGetProgramInfoLog(program)}")
            GLES30.glDeleteProgram(program)
            return 0
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.e(TAG, "Shader compile error ($type): ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }
}
