// Removes the build output and the generated types.
import { rmSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
for (const dir of ["dist", "src/ts/generated"]) {
  rmSync(join(root, dir), { recursive: true, force: true });
}
