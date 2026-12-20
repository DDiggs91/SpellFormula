// A tiny event bus, so modules can react to each other without importing each other.

export interface Events {
  /** The formula was edited. keepPanel: the edit came from the Selected panel, so leave it be. */
  formula: { keepPanel?: boolean };
  /** A different point or line was selected. */
  selection: undefined;
  /** The view moved or a display toggle changed. */
  view: undefined;
  /** A simulation finished (state.report or state.reportError is new). */
  report: undefined;
  /** The piece to place changed. */
  placing: undefined;
  /** The saved formulas or the physics settings changed on the server. */
  saved: undefined;
}

type Handler<K extends keyof Events> = (detail: Events[K]) => void;

const handlers = new Map<keyof Events, Handler<never>[]>();

export function on<K extends keyof Events>(event: K, handler: Handler<K>): void {
  const list = handlers.get(event) ?? [];
  list.push(handler as Handler<never>);
  handlers.set(event, list);
}

export function emit<K extends keyof Events>(event: K, ...detail: Events[K] extends undefined ? [] : [Events[K]]): void {
  for (const handler of (handlers.get(event) ?? []) as Handler<K>[]) {
    handler(detail[0] as Events[K]);
  }
}
