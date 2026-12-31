// node es5.cjs <вход> <выход>: готовый файл для Chromium 47, где нет let, стрелок с разбором и async.
const fs = require("fs"), ts = require(require.resolve("typescript", { paths: [process.cwd()] })); const [from, to] = process.argv.slice(2);
fs.writeFileSync(to, ts.transpileModule(fs.readFileSync(from, "utf8"), { compilerOptions: { target: ts.ScriptTarget.ES5, downlevelIteration: true } }).outputText);
