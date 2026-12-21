// Switches the middle of the page between the flat sheet (SVG) and the 3D view. The 3D view (and
// Three.js with it) is loaded only the first time it is picked.

import { byId } from "../dom.js";
import { state } from "../state.js";

type Scene = typeof import("../view3d/scene.js");

let scene: Scene | null = null;

/** Shows the 3D view or the sheet, as state.threeD says. */
export async function showMode(): Promise<void> {
  byId("sheet-wrap").classList.toggle("three-d", state.threeD);
  const box = byId("view3d");
  box.hidden = !state.threeD;
  if (!state.threeD) {
    scene?.hide3d();
    return;
  }
  try {
    scene ??= await import("../view3d/scene.js");
    if (state.threeD) scene.show3d(box);
  } catch (e) {
    console.error(e);
    box.textContent = `The 3D view could not start: ${e instanceof Error ? e.message : String(e)}`;
  }
}

/** Redraws the 3D view, if it is showing. */
export function refresh3d(): void {
  if (state.threeD) scene?.render3d();
}

/** Frames the whole board in the 3D view. */
export function fit3d(): void {
  scene?.fit3d();
}
