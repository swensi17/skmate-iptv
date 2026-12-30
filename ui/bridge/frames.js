// Кадры сайтов: своими кнопками посередине YouTube закрывает картинку на четыре секунды после каждого запуска, а управляет фильмом программа.
if (window !== window.top && /(^|\.)youtube(-nocookie)?\.com$/.test(location.hostname)) {
  const css = new CSSStyleSheet();
  css.replaceSync(".ytwPlayerMiddleControlsHost, .player-controls-middle { visibility: hidden !important; }");
  document.adoptedStyleSheets = [...document.adoptedStyleSheets, css];
}
