// The artifact viewer's materials: dark slate, and carvings cut into it that fill with light.
//
// Lines, circles and letters are not drawn over one another: they merge. Each is a thin sheet lying on
// the stone that adds its nearness to one shared picture, the field; the stone then reads the field at
// each pixel and is cut and lit from the sum. So where a groove meets a circle there is one channel,
// its corners a little rounded, and two notes' colors run into each other. Parts off any stone merge the
// same way in a field of their own, which is laid over the finished picture as light.
//
// Nearness is u^-4, where u is 0 in the middle of a cut, 1 at its brim and REACH where its light ends.
// The fourth root of a sum of these is a smooth "nearest of all" (a smooth minimum).

import * as THREE from "../../vendor/three/three.module.js";
import type { GlyphType } from "../types.js";
import type { Rgb } from "./color.js";
import { letterDistances } from "./letters.js";

const SLATE = "#4a525b";
/** u where the light beside a cut ends. */
const REACH = 10;
/** Shared by every material: 0 = resting, 1 = fully powered. */
export const power = { value: 0 };

const NOISE = /* glsl */ `
float hash3(vec3 p) { p = fract(p * vec3(.1031, .1030, .0973)); p += dot(p, p.yxz + 33.33); return fract((p.x + p.y) * p.z); }
float noise3(vec3 p) {
  vec3 i = floor(p), f = fract(p); f = f * f * (3. - 2. * f);
  return mix(mix(mix(hash3(i), hash3(i + vec3(1,0,0)), f.x), mix(hash3(i + vec3(0,1,0)), hash3(i + vec3(1,1,0)), f.x), f.y),
             mix(mix(hash3(i + vec3(0,0,1)), hash3(i + vec3(1,0,1)), f.x), mix(hash3(i + vec3(0,1,1)), hash3(i + vec3(1,1,1)), f.x), f.y), f.z);
}
// Slate: faint layers, tilted a little, with a fine grain.
float slate(vec3 p) {
  p += 40.;
  vec3 q = vec3(p.x * .9 + p.z * .35, p.y * .8, p.z * 2.6 - p.x * .5);
  return noise3(q * 1.3) * .5 + noise3(q * 4.1) * .28 + noise3(p * 13.) * .14 + noise3(p * 41.) * .08;
}
// Tilts the normal by a height's slope on screen (as Three's own bump maps do).
vec3 tilt(vec3 pos, vec3 n, vec2 dh) {
  vec3 sx = dFdx(pos), sy = dFdy(pos), r1 = cross(sy, n), r2 = cross(n, sx);
  float det = dot(sx, r1);
  return normalize(abs(det) * n - sign(det) * (dh.x * r1 + dh.y * r2));
}
`;

/** Replaces each piece of a shader, and fails loudly if a new Three.js no longer has it. */
function patch(source: string, changes: [string, string][]): string {
  return changes.reduce((s, [from, to]) => {
    if (!s.includes(from)) throw new Error(`Three.js's shader no longer has ${from}`);
    return s.replace(from, () => to);
  }, source);
}

/** Reading a field: how far a pixel is into the merged cuts, and their light. */
const READ = /* glsl */ `
uniform sampler2D uField;
uniform float uPower;
vec4 fieldAt(ivec2 p) { return texelFetch(uField, clamp(p, ivec2(0), textureSize(uField, 0) - 1), 0); }
float nearest(vec4 f) { return f.a > 0. ? min(pow(f.a, -.25), ${REACH}.) : ${REACH}.; }
// cut: how much of the pixel is cut. lit: light inside the cut, rising from floor to brim. spill: light beside it.
void readField(out float cut, out float lit, out float spill, out vec3 light, out vec4 around) {
  ivec2 p = ivec2(gl_FragCoord.xy);
  vec4 f = fieldAt(p);
  float u = nearest(f);
  around = vec4(nearest(fieldAt(p + ivec2(1, 0))), nearest(fieldAt(p - ivec2(1, 0))),
                nearest(fieldAt(p + ivec2(0, 1))), nearest(fieldAt(p - ivec2(0, 1))));
  float aa = clamp(.5 * max(abs(around.x - around.y), abs(around.z - around.w)), .02, 1.);
  float brim = mix(.1, 1., uPower);
  light = f.a > 0. ? f.rgb / f.a : vec3(0.);
  cut = 1. - smoothstep(1. - aa, 1. + aa, u);
  lit = (1. - smoothstep(brim * .6, brim + aa, u)) * uPower;
  spill = pow(clamp(1. - (u - 1.) / ${REACH - 1}., 0., 1.), 3.) * .34 * uPower * uPower;
}
`;

/** Slate, cut and lit by a field. depth is how deep the cuts go (board units). */
export function stoneMaterial(field: THREE.Texture, depth: number): THREE.Material {
  const m = new THREE.MeshStandardMaterial({ color: SLATE, roughness: 0.78, metalness: 0.05 });
  m.onBeforeCompile = (s) => {
    Object.assign(s.uniforms, { uField: { value: field }, uDepth: { value: depth }, uPower: power });
    s.vertexShader = patch(s.vertexShader, [
      ["#include <common>", "#include <common>\nvarying vec3 vStone;"],
      ["#include <begin_vertex>", "#include <begin_vertex>\nvStone = (modelMatrix * vec4(position, 1.)).xyz;"],
    ]);
    s.fragmentShader = patch(s.fragmentShader, [
      ["#include <common>", `#include <common>\nvarying vec3 vStone;\nuniform float uDepth;\n${NOISE}\n${READ}
        // Sloping walls down to a flat floor.
        vec4 heights(vec4 u) { return uDepth * (smoothstep(vec4(.3), vec4(1.), u) - 1.); }`],
      ["#include <color_fragment>", `#include <color_fragment>
        float cut, lit, spill; vec3 light; vec4 around;
        readField(cut, lit, spill, light, around);
        float grain = slate(vStone);
        diffuseColor.rgb *= (.62 + .76 * grain) * mix(1., .42, cut);`],
      ["#include <normal_fragment_maps>", `#include <normal_fragment_maps>
        vec4 h = heights(around);
        normal = tilt(-vViewPosition, normal, .5 * vec2(h.x - h.y, h.z - h.w)
          + vec2(slate(vStone + dFdx(vStone)) - grain, slate(vStone + dFdy(vStone)) - grain) * .05);`],
      ["#include <dithering_fragment>", `#include <dithering_fragment>
        float glow = max(light.r, max(light.g, light.b));
        gl_FragColor.rgb = mix(gl_FragColor.rgb, light, lit * smoothstep(0., .15, glow)) + light * spill * (1. - cut);`],
    ]);
  };
  m.customProgramCacheKey = () => "slate";
  return m;
}

/** Lays the field of the parts off any stone over the whole picture; at rest they are faint gray outlines. */
export function overlayMaterial(field: THREE.Texture): THREE.Material {
  return new THREE.ShaderMaterial({
    uniforms: { uField: { value: field }, uPower: power },
    transparent: true, depthTest: false, depthWrite: false,
    blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneMinusSrcAlphaFactor,
    vertexShader: "void main() { gl_Position = vec4(position.xy, 0., 1.); }",
    fragmentShader: `${READ}
      void main() {
        float cut, lit, spill; vec3 light; vec4 around;
        readField(cut, lit, spill, light, around);
        float glow = max(light.r, max(light.g, light.b));
        gl_FragColor = vec4(mix(vec3(.2, .215, .235), light, lit * smoothstep(0., .15, glow)) * cut + light * spill * (1. - cut), cut);
      }`,
  });
}

/** What is cut: a groove of some length, or a mark round a point. */
export type Cut =
  | { kind: "groove"; length: number }
  | { kind: "ring"; radius: number }
  | { kind: "disc"; radius: number }
  | { kind: "glyph"; radius: number; letter: GlyphType };

/** Its light when powered: a color, and how bright (0 = stays dark). */
export interface Light { color: Rgb; glow: number }

/** Half a cut's width, and how far its light reaches over the stone beside it (board units). */
export interface Width { half: number; spill: number }

/** The side of a letter's texture, which covers its whole circle. */
const LETTER_PX = 256;
const letters = new Map<GlyphType, THREE.Texture>();
const blank = new THREE.DataTexture(new Uint8Array([255, 0, 0, 255]), 1, 1);
blank.needsUpdate = true;

/** How far each point of a letter's circle is from its strokes, for the shader to cut along. */
function letterTexture(letter: GlyphType): THREE.Texture {
  const known = letters.get(letter);
  if (known) return known;
  const halves = Uint16Array.from(letterDistances(letter, LETTER_PX), (d) => THREE.DataUtils.toHalfFloat(d));
  const texture = new THREE.DataTexture(halves, LETTER_PX, LETTER_PX, THREE.RedFormat, THREE.HalfFloatType);
  texture.minFilter = texture.magFilter = THREE.LinearFilter;
  texture.needsUpdate = true;
  letters.set(letter, texture);
  return texture;
}

/** How far a pixel is from the middle of one cut, worked out from vAB: its place on it, in board units. */
const CUT = /* glsl */ `
uniform int uKind;
uniform float uSize, uHalf, uSpill;
uniform vec3 uLight;
uniform sampler2D uLetter;
varying vec2 vAB;
float cutDistance() {
  if (uKind == 0) return length(vec2(vAB.x - clamp(vAB.x, 0., uSize), vAB.y));
  float d = length(vAB);
  if (uKind == 2) return max(0., d - uSize + uHalf);
  float ring = abs(d - uSize);
  // A glyph is its ring and its letter's strokes; the letter's texture ends at the ring.
  return uKind == 3 && d < uSize ? min(ring, texture2D(uLetter, vAB / (2. * uSize) + .5).r * uSize) : ring;
}
void addNearness() {
  float d = cutDistance(), u = d < uHalf ? d / uHalf : 1. + (d - uHalf) / uSpill * ${REACH - 1}.;
  if (u > ${REACH}.) discard;
  float w = pow(max(u, .2), -4.);
  gl_FragColor = vec4(uLight * w, w);
}
`;

const ON_STONE = "attribute vec2 ab; varying vec2 vAB; void main() { vAB = ab; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.); }";

function fieldMaterial(cut: Cut, width: Width, light: Light, vertexShader: string, main = "void main() { addNearness(); }",
  more: Record<string, THREE.IUniform> = {}): THREE.ShaderMaterial {
  // On screen a color is stored brightened (sRGB); lights are mixed that way too.
  const shown = new THREE.Color(...light.color).convertLinearToSRGB().multiplyScalar(light.glow);
  return new THREE.ShaderMaterial({
    uniforms: {
      uKind: { value: { groove: 0, ring: 1, disc: 2, glyph: 3 }[cut.kind] },
      uSize: { value: cut.kind === "groove" ? cut.length : cut.radius },
      uHalf: { value: width.half },
      uSpill: { value: width.spill },
      uLight: { value: new THREE.Vector3(shown.r, shown.g, shown.b) },
      uLetter: { value: cut.kind === "glyph" ? letterTexture(cut.letter) : blank },
      ...more,
    },
    vertexShader, fragmentShader: `${CUT}\n${main}`,
    transparent: true, depthWrite: false, polygonOffset: true, polygonOffsetFactor: -1, polygonOffsetUnits: -2,
    blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneFactor,
  });
}

/** A cut in the stone. Its mesh needs an `ab` attribute: each corner's place on the cut. */
export function cutMaterial(cut: Cut, width: Width, light: Light): THREE.Material {
  return fieldMaterial(cut, width, light, ON_STONE);
}

/** A mark off any stone, round its mesh's position and always facing the eye. */
export function floatingMaterial(cut: Cut, width: Width, light: Light): THREE.Material {
  return fieldMaterial(cut, width, light,
    "attribute vec2 ab; varying vec2 vAB; void main() { vAB = ab; gl_Position = projectionMatrix * (modelViewMatrix * vec4(0., 0., 0., 1.) + vec4(ab, 0., 0.)); }");
}

/** One end of a thread: where it is, and the radius of the floating mark it stops at (0 for none). */
export interface End { p: [number, number, number]; radius: number }

/**
 * A thread of light from a to b: a ribbon turned to the eye. Its mesh's `ab` says which end (0 or 1) and
 * side (-1 or 1). Seen from anywhere, it stops exactly at the rings of the floating marks at its ends.
 */
export function threadMaterial(a: End, b: End, width: Width, light: Light): THREE.Material {
  const length = Math.hypot(b.p[0] - a.p[0], b.p[1] - a.p[1], b.p[2] - a.p[2]), reach = width.half + width.spill;
  return fieldMaterial({ kind: "groove", length }, width, light, `
    attribute vec2 ab; varying vec2 vAB; varying vec3 vEye, vA, vB;
    uniform vec4 uA, uB;
    void main() {
      vA = (modelViewMatrix * vec4(uA.xyz, 1.)).xyz; vB = (modelViewMatrix * vec4(uB.xyz, 1.)).xyz;
      vec3 way = normalize(vB - vA), p = mix(vA, vB, ab.x) + way * (ab.x * 2. - 1.) * ${reach.toFixed(5)};
      vec3 side = cross(way, normalize(-p));
      p += side / max(length(side), 1e-4) * ab.y * ${reach.toFixed(5)};
      vEye = p;
      vAB = vec2(mix(-${reach.toFixed(5)}, ${(length + reach).toFixed(5)}, ab.x), ab.y * ${reach.toFixed(5)});
      gl_Position = projectionMatrix * vec4(p, 1.);
    }`, `
    varying vec3 vEye, vA, vB;
    uniform vec4 uA, uB;
    bool inside(vec3 mark, float r) { return r > 0. && distance((vEye * (mark.z / vEye.z)).xy, mark.xy) < r; }
    void main() {
      if (inside(vA, uA.w) || inside(vB, uB.w)) discard;
      addNearness();
    }`, { uA: { value: new THREE.Vector4(...a.p, a.radius) }, uB: { value: new THREE.Vector4(...b.p, b.radius) } });
}
