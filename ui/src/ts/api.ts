// The server's JSON API.

import type { ApiErrorBody, ExampleEntry, Formula, GlyphInfo, Report, SavedFormula, SettingRow } from "./types.js";

/** A refused request: message is the summary, problems lists each problem when there are several. */
export class ApiError extends Error {
  constructor(message: string, readonly problems: string[] = []) {
    super(message);
  }
}

async function call<T>(path: string, init: RequestInit = {}): Promise<T> {
  const res = await fetch(path, { ...init, headers: { "Content-Type": "application/json", ...init.headers } });
  const text = await res.text();
  let body: unknown;
  try {
    body = text ? JSON.parse(text) : null;
  } catch {
    throw new ApiError(`${res.status} ${res.statusText}: the server did not send JSON`);
  }
  if (!res.ok) {
    const err = body as Partial<ApiErrorBody> | null;
    throw new ApiError(err?.error ?? `${res.status} ${res.statusText}`, err?.problems ?? []);
  }
  return body as T;
}

const json = (value: unknown): string => JSON.stringify(value);
const formulaPath = (name: string): string => "api/formulas/" + encodeURIComponent(name);

export const api = {
  glyphs: () => call<GlyphInfo[]>("api/glyphs"),
  simulate: (formula: Formula | string) =>
    call<Report>("api/simulate", { method: "POST", body: typeof formula === "string" ? formula : json(formula) }),
  settings: () => call<SettingRow[]>("api/settings"),
  saveSettings: (changes: Record<string, number>) =>
    call<SettingRow[]>("api/settings", { method: "PUT", body: json(changes) }),
  formulas: () => call<SavedFormula[]>("api/formulas"),
  saveFormula: (name: string, formula: Formula) =>
    call<{ saved: string }>(formulaPath(name), { method: "PUT", body: json(formula) }),
  deleteFormula: (name: string) => call<{ deleted: string }>(formulaPath(name), { method: "DELETE" }),
  examples: () => call<ExampleEntry[]>("examples/index.json"),
  example: (file: string) => call<Formula>("examples/" + encodeURIComponent(file)),
};
