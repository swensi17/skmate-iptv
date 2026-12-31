/**
 * The built files a TV needs of [names]: the legacy scripts, pictures, fonts and the stylesheets index.html links ([css]).
 * The stylesheet of a screen loaded later is a file only for the modern scripts, the legacy one carries its own inside; a
 * shell up to 2.9.21 read every stylesheet at each start.
 */
export function packedAssets(names, css) {
  return names.filter((n) => !n.endsWith(".map") && (!n.endsWith(".js") || n.includes("-legacy")) && (!n.endsWith(".css") || css.includes(n)));
}
