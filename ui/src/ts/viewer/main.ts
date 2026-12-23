// The artifact viewer (viewer.html): a saved formula as a carved stone, to look at only. Drag to turn it,
// scroll to come closer, click to power it. The address keeps the formula's name (viewer.html#Orrery).

import * as THREE from "../../vendor/three/three.module.js";
import { OrbitControls } from "../../vendor/three/OrbitControls.js";
import { api } from "../api.js";
import { byId, h } from "../dom.js";
import type { Formula, GlyphInfo, Report, SavedFormula } from "../types.js";
import { type Artifact, buildArtifact, disposeArtifact } from "./artifact.js";
import { overlayMaterial, power } from "./carve.js";

/** Seconds the light takes to rise or fade. */
const RISE = 1.4;
/** Above this many points a formula is simulated only once it is powered: it can take many minutes. */
const LARGE = 100;

const stage = byId("stage"), picker = byId<HTMLSelectElement>("formula"), message = byId("message");

const renderer = new THREE.WebGLRenderer({ antialias: true });
renderer.setPixelRatio(Math.min(2, window.devicePixelRatio));
renderer.shadowMap.enabled = true;
stage.append(renderer.domElement);

const scene = new THREE.Scene();
scene.background = new THREE.Color("#08090b");
const camera = new THREE.PerspectiveCamera(35, 1, 0.05, 500);
camera.up.set(0, 0, 1);
scene.add(camera);
const controls = new OrbitControls(camera, renderer.domElement);
controls.enableDamping = true;

// A low light across the stone picks out the cuts; a soft one from the eye keeps every side readable.
const key = new THREE.DirectionalLight("#fff1dd", 3.3);
key.castShadow = true;
key.shadow.mapSize.set(2048, 2048);
key.shadow.normalBias = 0.03;
scene.add(key, key.target, new THREE.HemisphereLight("#a9bdd6", "#23252b", 1.1));
const fill = new THREE.DirectionalLight("#c4d4ea", 0.8);
fill.position.set(-0.4, 0.5, 1);
camera.add(fill, fill.target);
fill.target.position.set(0, 0, -1);

/** Pictures as big as the page in which the cuts, and the parts off any stone, are merged (see carve.ts). */
const field = (): THREE.WebGLRenderTarget => new THREE.WebGLRenderTarget(1, 1, {
  type: THREE.HalfFloatType, minFilter: THREE.NearestFilter, magFilter: THREE.NearestFilter,
});
const fields = { cuts: field(), air: field() };
const cutScene = new THREE.Scene(), airScene = new THREE.Scene(), overlay = new THREE.Scene();
const page = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), overlayMaterial(fields.air.texture));
page.frustumCulled = false;
overlay.add(page);

let artifact: Artifact | null = null;
let powered = false;
let level = 0;
/** Something changed since the last frame: nothing is redrawn while the picture stands still. */
let stale = true;

/** Looks at the artifact from the front and above, as close as shows all of it, in the middle of the page. */
function frame(box: THREE.Box3): void {
  const ball = box.getBoundingSphere(new THREE.Sphere());
  const radius = Math.max(1, ball.radius), towards = new THREE.Vector3(0.22, -0.78, 0.58).normalize();
  const corners = [0, 1, 2, 3, 4, 5, 6, 7].map((k) => new THREE.Vector3(
    k & 1 ? box.max.x : box.min.x, k & 2 ? box.max.y : box.min.y, k & 4 ? box.max.z : box.min.z));
  const target = ball.center.clone();
  let away = radius / Math.sin(THREE.MathUtils.degToRad(camera.fov / 2));
  // Each round measures where the corners land on the page, then shifts and scales to center them.
  for (let round = 0; round < 6; round++) {
    camera.position.copy(target).addScaledVector(towards, away);
    camera.lookAt(target);
    camera.updateMatrixWorld();
    const seen = new THREE.Box2();
    for (const c of corners) {
      const p = c.clone().project(camera);
      seen.expandByPoint(new THREE.Vector2(p.x, p.y));
    }
    const tall = away * Math.tan(THREE.MathUtils.degToRad(camera.fov / 2)), mid = seen.getCenter(new THREE.Vector2());
    target.addScaledVector(new THREE.Vector3().setFromMatrixColumn(camera.matrixWorld, 0), mid.x * tall * camera.aspect);
    target.addScaledVector(new THREE.Vector3().setFromMatrixColumn(camera.matrixWorld, 1), mid.y * tall);
    away *= Math.max(seen.max.x - seen.min.x, seen.max.y - seen.min.y) / 2 / 0.82;
  }
  controls.target.copy(target);
  camera.position.copy(target).addScaledVector(towards, away);
  camera.near = away / 200;
  camera.far = away * 10;
  camera.updateProjectionMatrix();
  controls.minDistance = radius * 0.15;
  controls.maxDistance = away * 3;
  key.target.position.copy(ball.center);
  key.position.copy(ball.center).add(new THREE.Vector3(-0.75, -0.45, 0.62).normalize().multiplyScalar(radius * 3));
  const s = key.shadow.camera;
  s.left = s.bottom = -radius * 1.1;
  s.right = s.top = radius * 1.1;
  s.near = radius;
  s.far = radius * 5;
  s.updateProjectionMatrix();
}

function say(text: string): void {
  message.textContent = text;
  message.hidden = !text;
}

let showing = 0;
/** What each formula sounds, once worked out. */
const reports = new Map<string, Report>();
/** The picked formula's report isn't here yet (a big formula takes the simulator a while). */
let waiting = false;
let problem = "";
/** Works out a large formula's report, when it is first powered. */
let begin: (() => void) | null = null;

function clear(): void {
  if (!artifact) return;
  scene.remove(artifact.stones);
  cutScene.remove(artifact.cuts);
  airScene.remove(artifact.air);
  disposeArtifact(artifact);
  artifact = null;
  stale = true;
}

function put(formula: Formula, report: Report | null, glyphs: GlyphInfo[]): THREE.Box3 {
  clear();
  artifact = buildArtifact(formula, report, glyphs, { cuts: fields.cuts.texture, air: fields.air.texture });
  scene.add(artifact.stones);
  cutScene.add(artifact.cuts);
  airScene.add(artifact.air);
  stale = true;
  return artifact.box;
}

/** Shows a formula's stone at once, at rest, and works out its light meanwhile. */
async function show(saved: SavedFormula, glyphs: GlyphInfo[]): Promise<void> {
  const turn = ++showing, { name, formula } = saved;
  begin = null;
  powered = waiting = false;
  level = 0;
  document.title = `${name} · Artifact`;
  if (!formula) {
    problem = `${name} can't be read: ${saved.error ?? "unknown problem"}`;
    clear();
    return say(problem);
  }
  problem = "";
  say("");
  const known = reports.get(name);
  frame(put(formula, known ?? null, glyphs));
  if (known) return;
  waiting = true;
  const simulate = async (): Promise<void> => {
    begin = null;
    try {
      const report = await api.simulate(formula);
      reports.set(name, report);
      if (turn === showing) put(formula, report, glyphs);
    } catch (e) {
      if (turn === showing) problem = `${name} can't be powered: ${e instanceof Error ? e.message : String(e)}`;
    }
    if (turn !== showing) return;   // another was picked meanwhile
    waiting = false;
    tell();
  };
  if (formula.nodes.length > LARGE) begin = () => void simulate();
  else await simulate();
}

/** Says why a powered artifact isn't glowing, if there is a reason. */
function tell(): void {
  say(problem || (powered && waiting ? "Gathering power… (a large formula can take minutes)" : ""));
}

function listenForClicks(): void {
  let at: [number, number] | null = null;
  const canvas = renderer.domElement;
  canvas.addEventListener("pointerdown", (e) => { at = e.button === 0 && e.isPrimary ? [e.clientX, e.clientY] : null; });
  canvas.addEventListener("pointerup", (e) => {
    if (at && Math.hypot(e.clientX - at[0], e.clientY - at[1]) < 4) {
      powered = !powered;
      if (powered) begin?.();
      tell();
    }
    at = null;
  });
}

function resize(): void {
  const { width, height } = stage.getBoundingClientRect();
  if (width < 1 || height < 1) return;
  renderer.setSize(width, height);
  const pixels = renderer.getDrawingBufferSize(new THREE.Vector2());
  for (const f of [fields.cuts, fields.air]) f.setSize(pixels.x, pixels.y);
  camera.aspect = width / height;
  camera.updateProjectionMatrix();
  stale = true;
}

const clock = { last: performance.now() };
function draw(now: number): void {
  const step = Math.max(0, now - clock.last) / 1000 / RISE;
  clock.last = now;
  const next = powered && !waiting ? Math.min(1, level + step) : Math.max(0, level - step);
  const moved = controls.update();
  if (!stale && !moved && next === level) return;
  stale = false;
  level = next;
  power.value = level * level * (3 - 2 * level);
  renderer.setClearColor("#000", 0);
  for (const [target, parts] of [[fields.cuts, cutScene], [fields.air, airScene]] as const) {
    renderer.setRenderTarget(target);
    renderer.render(parts, camera);
  }
  renderer.setRenderTarget(null);
  renderer.render(scene, camera);
  renderer.autoClear = false;   // the overlay goes on top
  renderer.render(overlay, camera);
  renderer.autoClear = true;
}

async function start(): Promise<void> {
  new ResizeObserver(resize).observe(stage);
  resize();
  listenForClicks();
  renderer.setAnimationLoop(draw);
  const [glyphs, saved] = await Promise.all([api.glyphs(), api.formulas()]);
  if (!saved.length) return say("No saved formulas yet. Save one in the workbench and it will appear here.");
  picker.append(...saved.map((s) => h("option", { value: s.name }, s.name)));
  const open = (): void => {
    const name = decodeURIComponent(location.hash.slice(1)), pick = saved.find((s) => s.name === name) ?? saved[0]!;
    picker.value = pick.name;
    void show(pick, glyphs).catch(fail);
  };
  picker.addEventListener("change", () => { location.hash = encodeURIComponent(picker.value); });
  window.addEventListener("hashchange", open);
  open();
}

const fail = (e: unknown): void => say(e instanceof Error ? e.message : String(e));
start().catch(fail);
