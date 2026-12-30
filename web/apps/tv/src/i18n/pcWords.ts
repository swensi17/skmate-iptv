/** What only the player on a computer says: Russian in the Russian app, else English. */
const WORDS = {
  ru: { mute: "Без звука", unmute: "Вернуть звук", pin: "Поверх окон", trailer: "Трейлер на странице фильма", picks: "Подборки в фильмах и сериалах", picksNow: "Сейчас смотрят", picksNew: "Новинки", picksBest: "Высокий рейтинг", picksAdded: "Недавно добавлены", picksAll: "Все категории", back: "Назад", on: "Дальше" },
  en: { mute: "Mute", unmute: "Unmute", pin: "Keep on top", trailer: "Trailer on the film page", picks: "Collections in films and series", picksNow: "Watched now", picksNew: "New", picksBest: "Top rated", picksAdded: "Recently added", picksAll: "All categories", back: "Back", on: "Next" },
};
export const pcWords = () => (document.documentElement.lang === "ru" ? WORDS.ru : WORDS.en);
