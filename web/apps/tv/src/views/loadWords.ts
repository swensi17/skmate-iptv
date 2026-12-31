/** What is said when a part of the app did not come: Russian where that is read, English elsewhere (as kinoWords.ts). */
const RU = { screen: "Экран не загрузился", player: "Плеер не загрузился" };
const EN = { screen: "This screen did not load", player: "The player did not load" };
const READ_RU = ["ru", "kk", "ky", "tg", "uz"];
export const loadWords = (): typeof RU => (READ_RU.indexOf((document.documentElement.lang || "ru").slice(0, 2)) >= 0 ? RU : EN);
