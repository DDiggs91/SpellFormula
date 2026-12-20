// Copies the page, its styles and the example formulas into dist/, beside the compiled scripts.
// Run by Node directly (it strips the types). With --watch it copies again on every change.
import { cpSync, mkdirSync, watch } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const src = join(root, "src");
const dist = join(root, "dist");

/** [source under src/, destination under dist/] */
const COPIES: [string, string][] = [
  ["index.html", "index.html"],
  ["css", "css"],
  ["static", "."],
];

function copyAll(): void {
  mkdirSync(dist, { recursive: true });
  for (const [from, to] of COPIES) {
    cpSync(join(src, from), join(dist, to), { recursive: true });
  }
}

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
