import { PlayFailure, type PlayerEngine, type Source } from "./engine";
import { needsProbe, type StreamKind } from "./probe";

export interface LadderEvents {
  /** An engine is about to be tried. */
  onTry?(engineId: string): void;
  /** An engine gave up; the ladder moves to the next one. */
  onFail?(failure: PlayFailure): void;
}

export interface LadderOptions {
  /** How long one engine may take to show the first frame. */
  openTimeoutMs?: number;
  /** Looks at an address that does not name its type, so an engine for the other kind is not tried for its whole timeout. */
  probe?: (source: Source) => Promise<StreamKind>;
  /** The engine this address has just played on. Refused there, it is refused everywhere: no other engine asks again. */
  playedOn?: string;
}

export const DEFAULT_OPEN_TIMEOUT_MS = 12_000;
/**
 * Once the server itself has refused the address (401, 403, 404, 410), the other players get only this long: they may
 * still pass (the TV's own player names itself differently), but a dead channel must not hold the viewer for a minute.
 */
export const REFUSED_TIMEOUT_MS = 4_000;
const REFUSED_RX = /http error (?:401|403|404|410)\b/i;
/** "Too many at once" (429, 458, 509): every other player would only be one more viewing to the provider. */
export const BUSY_RX = /http error (?:429|458|509)\b/i;
/** The same, or the 403 many providers send in its place. */
export const LIMIT_RX = /http error (?:403|429|458|509)\b/i;

function withTimeout<T>(work: Promise<T>, ms: number, engineId: string): Promise<T> {
  return new Promise<T>((resolve, reject) => {
    const timer = setTimeout(() => reject(new PlayFailure(engineId, "timeout")), ms);
    work.then(
      (v) => { clearTimeout(timer); resolve(v); },
      (e) => { clearTimeout(timer); reject(e); },
    );
  });
}

/**
 * Tries the engines in order until one plays. The engine that fails is stopped before the next one
 * starts, so two never fight over one video element. Returns the engine that is playing.
 */
export class PlayerLadder {
  private active: PlayerEngine | null = null;
  /** The engine still opening a stream: a newer request stops it too, not only the one already playing. */
  private starting: PlayerEngine | null = null;
  private run = 0;

  constructor(
    private readonly engines: readonly PlayerEngine[],
    private readonly events: LadderEvents = {},
    private readonly options: LadderOptions = {},
  ) {}

  get current(): PlayerEngine | null { return this.active; }

  async play(video: HTMLVideoElement, source: Source): Promise<PlayerEngine> {
    this.stop();
    const run = ++this.run;
    let timeout = this.options.openTimeoutMs ?? DEFAULT_OPEN_TIMEOUT_MS;
    let last: PlayFailure | null = null;
    // `/play/123` may be a playlist or a raw stream: a short look, and the engine for the other kind is passed by. Only
    // when the turn comes to an engine that takes one kind: the TV's own takes both, and used to wait up to a second and
    // a half (and a provider's one allowed connection) for an answer it has no use for, at every such channel.
    let kind: StreamKind | undefined;
    for (const engine of this.engines) {
      if (run !== this.run) throw new PlayFailure(engine.id, "error", "replaced by a newer request");
      if (!engine.supports(source)) continue;
      if (engine.plays && kind === undefined) {
        kind = this.options.probe && needsProbe(source.url) ? await this.options.probe(source).catch(() => null) : null;
        if (run !== this.run) throw new PlayFailure(engine.id, "error", "replaced by a newer request");
      }
      if (kind && engine.plays && engine.plays !== kind) continue;
      this.events.onTry?.(engine.id);
      this.starting = engine;
      try {
        await withTimeout(engine.start(video, source), timeout, engine.id);
        // Replaced meanwhile: the newer request has already stopped this start and may be playing on this very engine
        // and element (two quick presses, the same player): stopping it here left the newer channel black.
        if (run !== this.run) throw new PlayFailure(engine.id, "error", "replaced by a newer request");
        this.starting = null;
        this.active = engine;
        return engine;
      } catch (e) {
        if (run !== this.run) throw e instanceof PlayFailure ? e : new PlayFailure(engine.id, "error", "replaced by a newer request");
        this.starting = null;
        engine.stop();
        last = e instanceof PlayFailure ? e : new PlayFailure(engine.id, "error", String(e));
        if (REFUSED_RX.test(last.message)) timeout = Math.min(timeout, REFUSED_TIMEOUT_MS);
        this.events.onFail?.(last);
        if (BUSY_RX.test(last.message) || (engine.id === this.options.playedOn && REFUSED_RX.test(last.message))) throw last;
      }
    }
    throw last ?? new PlayFailure("none", "unsupported");
  }

  /** Goes on with an engine that plays already (its picture came over from another screen). */
  adopt(engine: PlayerEngine): void { this.stop(); this.active = engine; }

  stop(): void {
    this.run++;
    this.active?.stop();
    if (this.starting && this.starting !== this.active) this.starting.stop();
    this.active = null;
    this.starting = null;
  }
}
