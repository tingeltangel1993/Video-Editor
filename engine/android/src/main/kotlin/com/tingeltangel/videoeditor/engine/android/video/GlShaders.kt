package com.tingeltangel.videoeditor.engine.android.video

import com.tingeltangel.videoeditor.engine.api.video.ColorPipeline

/** GLSL-Quellen der Bildverarbeitung. Alle Zwischenflächen liegen im GL-Koordinatensystem (unten links = 0). */
object GlShaders {
    /** Vollflächiges Rechteck; aUv kommt aus dem Vertex-Puffer. */
    const val VERTEX = """#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
out vec2 vUv;
void main() {
    vUv = aUv;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    /** Für Videobilder: Transformationsmatrix der SurfaceTexture (Drehung, Ausschnitt). */
    const val VERTEX_OES = """
attribute vec2 aPos;
attribute vec2 aUv;
uniform mat4 uTexMatrix;
varying vec2 vUv;
void main() {
    vUv = (uTexMatrix * vec4(aUv, 0.0, 1.0)).xy;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    const val INPUT_OES = """
#extension GL_OES_EGL_image_external : require
precision mediump float;
varying vec2 vUv;
uniform samplerExternalOES uTex;
void main() { gl_FragColor = vec4(texture2D(uTex, vUv).rgb, 1.0); }
"""

    /** Bitmap (Zeile 0 oben) → Fläche (GL-Ausrichtung): v umkehren. */
    const val INPUT_BITMAP = """#version 300 es
precision mediump float;
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uTex;
void main() { fragColor = texture(uTex, vec2(vUv.x, 1.0 - vUv.y)); }
"""

    /**
     * Stabilisierung beim Einlesen: Für jeden Punkt der Ebene liefert uStab (GL-Ausrichtung) die
     * Stelle im Rohbild; außerhalb des Rohbilds durchsichtig (der Auto-Zuschnitt vermeidet das).
     */
    const val VERTEX_OES_STAB = """
attribute vec2 aPos;
attribute vec2 aUv;
varying vec2 vLayer;
void main() {
    vLayer = aUv;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    const val INPUT_OES_STAB = """
#extension GL_OES_EGL_image_external : require
precision highp float;
varying vec2 vLayer;
uniform samplerExternalOES uTex;
uniform mat4 uTexMatrix;
uniform mat3 uStab;
void main() {
    vec3 s = uStab * vec3(vLayer, 1.0);
    vec2 uv = s.xy / s.z;
    if (uv.x < -0.0005 || uv.y < -0.0005 || uv.x > 1.0005 || uv.y > 1.0005) { gl_FragColor = vec4(0.0); return; }
    vec2 t = (uTexMatrix * vec4(clamp(uv, 0.0, 1.0), 0.0, 1.0)).xy;
    gl_FragColor = vec4(texture2D(uTex, t).rgb, 1.0);
}
"""

    const val INPUT_BITMAP_STAB = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uTex;
uniform mat3 uStab;
void main() {
    vec3 s = uStab * vec3(vUv, 1.0);
    vec2 uv = s.xy / s.z;
    if (uv.x < -0.0005 || uv.y < -0.0005 || uv.x > 1.0005 || uv.y > 1.0005) { fragColor = vec4(0.0); return; }
    uv = clamp(uv, 0.0, 1.0);
    fragColor = texture(uTex, vec2(uv.x, 1.0 - uv.y));
}
"""

    /**
     * Perspektivisch gezeichnetes Viereck (Tracking-Kopplung): aPos = (x·w, y·w, w) in homogenen
     * Koordinaten – die GPU interpoliert die Texturkoordinaten dann perspektivisch korrekt.
     */
    const val VERTEX_PROJ = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec2 aUv;
out vec2 vUv;
void main() {
    vUv = aUv;
    gl_Position = vec4(aPos.xy, 0.0, aPos.z);
}
"""

    /** Verdeckungsmaske einer Ebene (Wert in r) an ihre Lage im Ausgabebild setzen. */
    const val OCCLUSION_PLACE = """#version 300 es
precision mediump float;
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uTex;
void main() { fragColor = vec4(texture(uTex, vUv).r); }
"""

    private const val HEADER = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uTex;
uniform vec2 uTexel;
float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
"""

    /**
     * Freistellung, Schritt 1: gespeicherte Objektmaske (8 Bit, Zeile 0 oben, über dem Ausschnitt
     * uCrop = x0, y0, x1, y1 normiert im Quellbild, y nach unten) für jeden Ebenenpunkt abtasten.
     * uStab: Ebenen-UV → Quell-UV (y nach unten), z. B. Stabilisierung. Außerhalb des Ausschnitts
     * bzw. ohne sichtbares Objekt (uHas = 0) ist die Deckung 0.
     */
    const val CUTOUT_SAMPLE = HEADER + """
uniform vec4 uCrop;
uniform mat3 uStab;
uniform int uHas;
void main() {
    if (uHas == 0) { fragColor = vec4(0.0); return; }
    vec3 s = uStab * vec3(vUv.x, 1.0 - vUv.y, 1.0);
    vec2 src = s.xy / s.z;
    vec2 m = (src - uCrop.xy) / (uCrop.zw - uCrop.xy);
    float a = 0.0;
    if (m.x >= 0.0 && m.y >= 0.0 && m.x <= 1.0 && m.y <= 1.0) a = texture(uTex, m).r;
    fragColor = vec4(a);
}
"""

    /**
     * Freistellung, Schritt 2: Kantenverfeinerung – gelenkte Glättung der Deckung am Originalbild
     * uImage (gemeinsamer bilateraler Filter): Nachbarn mit ähnlicher Farbe zählen stark, so folgt
     * die Kante den Bildkanten (Haare, Finger, Umriss) statt der groben Maske. Flächen bleiben gleich.
     */
    const val CUTOUT_REFINE = HEADER + """
uniform sampler2D uImage;
uniform float uRadius;
uniform float uAmount;
void main() {
    float m0 = texture(uTex, vUv).r;
    vec3 c0 = texture(uImage, vUv).rgb;
    float step = uRadius / 3.0;
    float sum = 0.0;
    float total = 0.0;
    float lo = 1.0;
    float hi = 0.0;
    for (int j = -3; j <= 3; j++) {
        for (int i = -3; i <= 3; i++) {
            vec2 o = vec2(float(i), float(j)) * step;
            vec2 uv = vUv + o * uTexel;
            float m = texture(uTex, uv).r;
            vec3 c = texture(uImage, uv).rgb;
            vec3 d = c - c0;
            float w = exp(-dot(o, o) / (2.0 * uRadius * uRadius) - dot(d, d) * 60.0);
            sum += m * w;
            total += w;
            lo = min(lo, m);
            hi = max(hi, m);
        }
    }
    float refined = sum / total;
    // Nur im Kantenbereich wirken (innen/außen bleibt exakt 1/0)
    float edge = clamp((hi - lo) * 4.0, 0.0, 1.0);
    fragColor = vec4(mix(m0, refined, uAmount * edge));
}
"""

    /** Freistellung, Schritt 3: Schwelle mit Übergangsbreite (Erweitern/Verkleinern, Kantenkontrast). */
    const val CUTOUT_SHAPE = HEADER + """
uniform float uThreshold;
uniform float uWidth;
void main() {
    float m = texture(uTex, vUv).r;
    fragColor = vec4(smoothstep(uThreshold - uWidth, uThreshold + uWidth, m));
}
"""

    /** Schachbrett (Vorschau der Durchsichtigkeit). */
    const val CHECKER = HEADER + """
uniform float uCell;
void main() {
    vec2 c = floor(gl_FragCoord.xy / uCell);
    float k = mod(c.x + c.y, 2.0);
    fragColor = vec4(vec3(mix(0.42, 0.62, k)), 1.0);
}
"""

    /** Freistellung, Schritt 4: Deckkraft und Verrechnung mit den übrigen Masken der Ebene. */
    const val CUTOUT_FINAL = HEADER + """
uniform sampler2D uPrev;
uniform int uUsePrev;
uniform float uOpacity;
void main() {
    float m = texture(uTex, vUv).r;
    float c = 1.0 - uOpacity * (1.0 - m);
    if (uUsePrev == 1) c *= texture(uPrev, vUv).r;
    fragColor = vec4(c);
}
"""

    /** Eindimensionaler Gauß-Filter; zweimal (waagerecht, senkrecht) = Gaussian Blur. */
    const val BLUR = HEADER + """
uniform vec2 uDir;
uniform float uSigma;
uniform int uRadius;
uniform float uStep;
void main() {
    vec4 sum = vec4(0.0);
    float total = 0.0;
    // Schleife endet nach 2·Radius+1 Schritten (kein Durchlauf über die Höchstzahl)
    for (int k = 0; k <= 128; k++) {
        if (k > 2 * uRadius) break;
        float x = float(k - uRadius) * uStep;
        float w = exp(-(x * x) / (2.0 * uSigma * uSigma));
        sum += texture(uTex, vUv + uDir * uTexel * x) * w;
        total += w;
    }
    fragColor = sum / total;
}
"""

    /** Bewegungsunschärfe entlang einer Richtung (Länge in Pixeln). */
    const val MOTION_BLUR = HEADER + """
uniform vec2 uOffset;
uniform int uSamples;
void main() {
    vec4 sum = vec4(0.0);
    for (int i = 0; i < 64; i++) {
        if (i >= uSamples) break;
        float t = float(i) / float(uSamples - 1) - 0.5;
        sum += texture(uTex, vUv + uOffset * uTexel * t);
    }
    fragColor = sum / float(uSamples);
}
"""

    /** Helle Anteile für Glow. */
    const val BRIGHT_PASS = HEADER + """
uniform float uThreshold;
void main() {
    vec4 c = texture(uTex, vUv);
    float k = smoothstep(uThreshold, min(1.0, uThreshold + 0.25), luma(c.rgb));
    fragColor = vec4(c.rgb * k, c.a);
}
"""

    /** Glow: Original + weichgezeichnete Lichter. */
    const val GLOW_COMBINE = HEADER + """
uniform sampler2D uGlow;
uniform float uIntensity;
void main() {
    vec4 c = texture(uTex, vUv);
    vec3 g = texture(uGlow, vUv).rgb;
    fragColor = vec4(clamp(c.rgb + g * uIntensity, 0.0, 1.0), c.a);
}
"""

    /** Unscharf maskieren (Schärfe und Sharpen). */
    const val SHARPEN = HEADER + """
uniform float uAmount;
uniform float uRadius;
void main() {
    vec2 o = uTexel * uRadius;
    vec4 c = texture(uTex, vUv);
    vec3 blur = (
        texture(uTex, vUv + vec2(-o.x, -o.y)).rgb + 2.0 * texture(uTex, vUv + vec2(0.0, -o.y)).rgb + texture(uTex, vUv + vec2(o.x, -o.y)).rgb +
        2.0 * texture(uTex, vUv + vec2(-o.x, 0.0)).rgb + 4.0 * c.rgb + 2.0 * texture(uTex, vUv + vec2(o.x, 0.0)).rgb +
        texture(uTex, vUv + vec2(-o.x, o.y)).rgb + 2.0 * texture(uTex, vUv + vec2(0.0, o.y)).rgb + texture(uTex, vUv + vec2(o.x, o.y)).rgb
    ) / 16.0;
    fragColor = vec4(clamp(c.rgb + (c.rgb - blur) * uAmount, 0.0, 1.0), c.a);
}
"""

    /** Chromatische Aberration: Rot und Blau radial gegeneinander verschoben. */
    const val CHROMATIC = HEADER + """
uniform float uAmount;
void main() {
    vec2 d = (vUv - 0.5) * uAmount;
    vec4 c = texture(uTex, vUv);
    float r = texture(uTex, vUv - d).r;
    float b = texture(uTex, vUv + d).b;
    fragColor = vec4(r, c.g, b, c.a);
}
"""

    /** RGB-Split: Rot und Blau in entgegengesetzte Richtungen verschoben. */
    const val RGB_SPLIT = HEADER + """
uniform vec2 uOffset;
void main() {
    vec4 c = texture(uTex, vUv);
    float r = texture(uTex, vUv + uOffset * uTexel).r;
    float b = texture(uTex, vUv - uOffset * uTexel).b;
    fragColor = vec4(r, c.g, b, c.a);
}
"""

    const val BLACK_WHITE = HEADER + """
uniform float uAmount;
void main() {
    vec4 c = texture(uTex, vUv);
    fragColor = vec4(mix(c.rgb, vec3(luma(c.rgb)), uAmount), c.a);
}
"""

    const val SEPIA = HEADER + """
uniform float uAmount;
void main() {
    vec4 c = texture(uTex, vUv);
    vec3 s = vec3(dot(c.rgb, vec3(0.393, 0.769, 0.189)), dot(c.rgb, vec3(0.349, 0.686, 0.168)), dot(c.rgb, vec3(0.272, 0.534, 0.131)));
    fragColor = vec4(mix(c.rgb, clamp(s, 0.0, 1.0), uAmount), c.a);
}
"""

    /** Filmkorn: Rauschen je Kornzelle, je Bild neu, in den Mitten am stärksten. */
    const val GRAIN = HEADER + """
uniform float uAmount;
uniform float uSize;
uniform float uSeed;
float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21) + uSeed);
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
void main() {
    vec4 c = texture(uTex, vUv);
    vec2 cell = floor(gl_FragCoord.xy / uSize);
    float n = hash(cell) - 0.5;
    float l = luma(c.rgb);
    float w = 0.35 + 2.6 * l * (1.0 - l);
    fragColor = vec4(clamp(c.rgb + n * uAmount * 0.32 * w, 0.0, 1.0), c.a);
}
"""

    /**
     * Ebene ins Bild setzen: Position/Drehung/Größe stecken in den Eckpunkten, hier Deckkraft und
     * Vignette. Ausgabe vormultipliziert für Überblendung mit ONE, ONE_MINUS_SRC_ALPHA.
     */
    /** Gerasterte Maskenform (GL_ALPHA, Zeile 0 oben) → Fläche in GL-Ausrichtung, Deckung in allen Kanälen. */
    const val MASK_INPUT = HEADER + """
void main() {
    float a = texture(uTex, vec2(vUv.x, 1.0 - vUv.y)).a;
    fragColor = vec4(a);
}
"""

    /**
     * Eine (weichgezeichnete) Maske mit den vorherigen verrechnen: Kantenhärte als Kontrast um die
     * Formkante (wie MaskGeometry.edge), Umkehren, Deckkraft, dann Hinzufügen (Maximum), Abziehen
     * oder Schnittmenge (Minimum). Erste Maske: Ausgangswert uInit statt uAcc.
     */
    const val MASK_COMBINE = HEADER + """
uniform sampler2D uAcc;
uniform int uFirst;
uniform float uInit;
uniform int uMode;
uniform int uInvert;
uniform float uHardK;
uniform float uOpacity;
void main() {
    float acc = uFirst == 1 ? uInit : texture(uAcc, vUv).r;
    float a = clamp((texture(uTex, vUv).r - 0.5) * uHardK + 0.5, 0.0, 1.0);
    if (uInvert == 1) a = 1.0 - a;
    float r;
    if (uMode == 0) r = max(acc, a * uOpacity);
    else if (uMode == 1) r = acc * (1.0 - a * uOpacity);
    else r = min(acc, mix(1.0, a, uOpacity));
    fragColor = vec4(r);
}
"""

    const val COMPOSITE = HEADER + """
uniform float uOpacity;
uniform float uVignette;
uniform sampler2D uMask;
uniform int uUseMask;
uniform sampler2D uOcclude;
uniform int uUseOcclude;
uniform vec2 uOutSize;
void main() {
    vec4 c = texture(uTex, vUv);
    vec3 rgb = c.rgb;
    if (uVignette != 0.0) {
        float d = length(vUv - 0.5) * 1.41421356;
        float w = smoothstep(0.35, 1.0, d);
        rgb = uVignette > 0.0 ? rgb * (1.0 - uVignette * w) : rgb + (-uVignette) * w * (1.0 - rgb);
    }
    // Masken: echte Alpha-Maskierung der Ebene (gleiche Fläche wie das Bild)
    float m = uUseMask == 1 ? texture(uMask, vUv).r : 1.0;
    // Verdeckung durch den Vordergrund (Ausgabebild-Koordinaten)
    if (uUseOcclude == 1) m *= 1.0 - texture(uOcclude, gl_FragCoord.xy / uOutSize).r;
    float a = c.a * uOpacity * m;
    fragColor = vec4(rgb * a, a);
}
"""

    /**
     * Text-Ebene: vormultipliziertes Bitmap (Zeile 0 oben) mit Deckkraft über das Bild legen.
     */
    const val TEXT_OVERLAY = """#version 300 es
precision mediump float;
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uTex;
uniform float uOpacity;
uniform sampler2D uOcclude;
uniform int uUseOcclude;
uniform vec2 uOutSize;
void main() {
    float o = uUseOcclude == 1 ? 1.0 - texture(uOcclude, gl_FragCoord.xy / uOutSize).r : 1.0;
    fragColor = texture(uTex, vec2(vUv.x, 1.0 - vUv.y)) * uOpacity * o;
}
"""

    /**
     * Übergang zwischen zwei vollflächigen, vormultiplizierten Ebenen (uA = vorher, uB = nachher).
     * Fehlt eine Seite, ist sie durchsichtig (Ebenen darunter) oder bei Fades schwarz.
     */
    const val TRANSITION = HEADER + """
uniform sampler2D uA;
uniform sampler2D uB;
uniform float uP;
uniform int uType;
uniform vec2 uDir;
uniform float uSoft;
uniform float uPush;
uniform float uZoom;
uniform float uBlur;
uniform int uABlack;
uniform int uBBlack;
uniform int uAEmpty;
uniform int uBEmpty;
uniform vec3 uDip;

bool outside(vec2 uv) { return any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0))); }
vec4 sideA(vec2 uv) {
    if (uABlack == 1) return vec4(0.0, 0.0, 0.0, 1.0);
    if (uAEmpty == 1 || outside(uv)) return vec4(0.0);
    return texture(uA, uv);
}
vec4 sideB(vec2 uv) {
    if (uBBlack == 1) return vec4(0.0, 0.0, 0.0, 1.0);
    if (uBEmpty == 1 || outside(uv)) return vec4(0.0);
    return texture(uB, uv);
}
// Weichzeichnen in einem Pass: Scheibe aus 3 Ringen à 8 Punkten
vec4 discA(vec2 uv, float r) {
    vec4 sum = sideA(uv);
    for (int ring = 1; ring <= 3; ring++) {
        float rr = r * float(ring) / 3.0;
        for (int k = 0; k < 8; k++) {
            float a = (float(k) + float(ring) * 0.37) * 0.785398;
            sum += sideA(uv + vec2(cos(a), sin(a)) * rr * uTexel);
        }
    }
    return sum / 25.0;
}
vec4 discB(vec2 uv, float r) {
    vec4 sum = sideB(uv);
    for (int ring = 1; ring <= 3; ring++) {
        float rr = r * float(ring) / 3.0;
        for (int k = 0; k < 8; k++) {
            float a = (float(k) + float(ring) * 0.37) * 0.785398;
            sum += sideB(uv + vec2(cos(a), sin(a)) * rr * uTexel);
        }
    }
    return sum / 25.0;
}
void main() {
    vec2 uv = vUv;
    float p = uP;
    vec4 c;
    if (uType == 0) {                       // Cross Dissolve, Fade In/Out
        c = mix(sideA(uv), sideB(uv), p);
    } else if (uType == 1) {                // Dip to Black/White
        vec4 dip = vec4(uDip, 1.0);
        c = p < 0.5 ? mix(sideA(uv), dip, p * 2.0) : mix(dip, sideB(uv), p * 2.0 - 1.0);
    } else if (uType == 2) {                // Wipe
        float extent = 0.5 * (abs(uDir.x) + abs(uDir.y));
        float s = dot(uv - 0.5, uDir) / extent * 0.5 + 0.5;
        float w = p * (1.0 + 2.0 * uSoft) - uSoft;
        float m = 1.0 - smoothstep(w - uSoft, w + uSoft + 0.0001, s);
        c = mix(sideA(uv), sideB(uv), m);
    } else if (uType == 3) {                // Slide (B gleitet herein, optional schiebt es A hinaus)
        vec4 b = sideB(uv + uDir * (1.0 - p));
        vec4 a = uPush > 0.5 ? sideA(uv - uDir * p) : sideA(uv);
        c = b + a * (1.0 - b.a);
    } else if (uType == 4) {                // Zoom: A wächst, B kommt aus der Tiefe
        vec4 a = sideA((uv - 0.5) / (1.0 + uZoom * p) + 0.5);
        float kb = 1.0 / (1.0 + uZoom * (1.0 - p));
        vec4 b = sideB((uv - 0.5) / kb + 0.5);
        c = mix(a, b, smoothstep(0.3, 0.7, p));
    } else {                                // Blur: unscharf aus, unscharf ein
        float r = uBlur * (1.0 - abs(2.0 * p - 1.0));
        c = mix(discA(uv, r), discB(uv, r), smoothstep(0.35, 0.65, p));
    }
    fragColor = c;
}
"""

    /** Fragment-Shader der Farbkorrektur kommt aus der (getesteten) Farb-Pipeline. */
    fun gradeFor(stages: List<com.tingeltangel.videoeditor.engine.api.video.ColorStage>) = ColorPipeline.fragmentShader(stages)
}
