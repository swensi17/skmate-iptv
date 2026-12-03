import { Component, type ComponentChildren } from "preact";
import { note } from "../state/journal";

/**
 * Keeps a screen that fails to draw from taking the whole app with it: an engine that lacks something the screen uses
 * (an old TV) threw in the middle of drawing, and the page stayed black with no key answering. The error goes into the
 * journal (so a report names it), `onFail` takes the person back, and the app goes on.
 */
export class Guard extends Component<{ area: string; onFail?: (message: string) => void; children: ComponentChildren }, { failed: boolean }> {
  override state = { failed: false };
  override componentDidCatch(error: unknown): void {
    const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
    note(this.props.area, `draw failed: ${message}`);
    this.setState({ failed: true });
    this.props.onFail?.(message);
  }
  render() { return this.state.failed ? null : this.props.children; }
}
