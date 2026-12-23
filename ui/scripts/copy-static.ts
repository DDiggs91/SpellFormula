// Copies the page, its styles and the example formulas into dist/, beside the compiled scripts, and
// Three.js (for the 3D view) into dist/vendor/three/, where the scripts import it by relative path
// (src/vendor/three/*.d.ts give those paths their types). Run by Node directly (it strips the types).
// With --watch it copies again on every change.
import { cpSync, mkdirSync, readFileSync, watch, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const src = join(root, "src");
const dist = join(root, "dist");

/** [source under src/, destination under dist/] */
const COPIES: [string, string][] = [
  ["index.html", "index.html"],
  ["viewer.html", "viewer.html"],
  ["css", "css"],
  ["static", "."],
];

const three = join(root, "node_modules", "three");

/** Three.js's module build, and its orbit controls with their bare "three" import pointed at it. */
function copyThree(): void {
  const to = join(dist, "vendor", "three");
  mkdirSync(to, { recursive: true });
  for (const file of ["three.module.js", "three.core.js"]) cpSync(join(three, "build", file), join(to, file));
  const controls = readFileSync(join(three, "examples", "jsm", "controls", "OrbitControls.js"), "utf8");
  const pointed = controls.replace(/from\s+['"]three['"]/g, "from './three.module.js'");
  if (pointed === controls) throw new Error("OrbitControls.js no longer imports 'three': check copyThree");
  writeFileSync(join(to, "OrbitControls.js"), pointed);
}

function copyAll(): void {
  mkdirSync(dist, { recursive: true });
  for (const [from, to] of COPIES) {
    cpSync(join(src, from), join(dist, to), { recursive: true });
  }
}

copyThree();

copyAll();
if (process.argv.includes("--watch")) {
  console.log("Watching src/ for page, style and example changes");
  for (const [from] of COPIES) {
    watch(join(src, from), { recursive: true }, () => {
      try {
        copyAll();
      } catch (e) {
        console.error(e);
      }
    });
  }
}
