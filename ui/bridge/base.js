// Общее для всех частей моста. Каждый файл моста выполняется в своей функции, наружу отдаёт только то, что нужно странице.
const tauri = () => window.__TAURI__.core;
window.skmateHost = {
  ask: (command, args) => tauri().invoke(command, args),
};
