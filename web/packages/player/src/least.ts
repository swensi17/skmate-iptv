/** Settings › live buffer › "No buffer": less than a second asked for means as little as each player can do (#5980). */
export const NO_BUFFER_S = 0.5;
export const leastBuffer = (seconds: number | undefined): boolean => seconds !== undefined && seconds > 0 && seconds < 1;
/** Samsung's own player takes whole seconds only. */
export const AV_LEAST_S = 1;
/**
 * The most hls.js reads ahead for [seconds] asked: twice that. With "No buffer" still a piece: one asked for only in
 * the last second of the piece before stands on any line.
 */
export const mostAhead = (seconds: number): number => (leastBuffer(seconds) ? 4 : seconds * 2);
