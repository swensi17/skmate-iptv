/**
 * A SystemJS chunk is a function within a function within a call, and an engine only skims a function until it is
 * called: 600 KB of the player were read three times over, a second under the remote on Chromium 53. A function in
 * parentheses is read in full at once. Nothing else changes; null when the chunk has another shape.
 */
export function parsedOnce(code) {
  const open = /System\.register\(\[[^\]]*\],\s*(function\s*\([^)]*\)\s*\{[^{}]*?return\s*\{[^]*?\bexecute:\s*)(function\s*\(\)\s*\{)/.exec(code);
  const close = /\}\s*\}\s*\}\s*\)\s*(?:\}\(\)\s*)?;?\s*$/.exec(code);
  if (!open || !close) return null;
  const inner = open.index + open[0].length - open[2].length, outer = inner - open[1].length, end = close.index + 1, call = code.indexOf(")", end);
  return `${code.slice(0, outer)}(${code.slice(outer, inner)}(${code.slice(inner, end)})${code.slice(end, call)})${code.slice(call)}`;
}
