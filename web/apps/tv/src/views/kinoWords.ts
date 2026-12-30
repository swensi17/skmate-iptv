/*
 * The hall's own words. Its films, genres and collections come named in Russian, so it speaks two languages: Russian
 * where that is read, English elsewhere.
 */
const RU: Record<string, string> = {
  skipSet: "Пропуск рекламы и заставок", skipTile: "Пропуск", skipAuto: "Всё автоматически", skipAds: "Только рекламу", skipIntros: "Только заставки", skipAsk: "По кнопке", skipNow: "Пропустить", skipOff: "Не пропускать", skipFrom: "Отметки SponsorBlock и TheIntroDB",
  "skip-ad": "Пропустить рекламу", "skip-intro": "Пропустить заставку", "skip-recap": "Пропустить пересказ", "skip-ask": "Пропустить",
  title: "Медиатека", nav: "Кино", all: "Всё", movies: "Фильмы", series: "Сериалы", toons: "Мультфильмы", cat: "Категория", every: "Все", apart: "Фильмы и сериалы отдельно", genre: "Жанр", decade: "Годы", country: "Страна", known: "Популярные", new: "Сначала новые", old: "Сначала старые", best: "Высокий рейтинг", az: "По алфавиту", order: "Порядок",
  any: "Любой", reset: "Сбросить", none: "Таких фильмов нет", top: "Топ-10", comedy: "Комедии", kids: "Для всей семьи", love: "Мелодрамы", crime: "Детективы", war: "Военное кино", adventure: "Приключения", world: "Мировая классика", drama: "Драмы", fresh: "Современное кино", offline: "Список фильмов не загрузился",
  studios: "Студии", now: "Сейчас в топе", kidsets: "Детские коллекции", home: "Отечественные студии", abroad: "Зарубежные студии", shows: "Подборки сериалов", magic: "Волшебство и фэнтези", parts: "Серии фильмов", lands: "Кино мира", sets: "Подборки", sagas: "Киновселенные", people: "Режиссёры", holiday: "Новогоднее кино", latest: "Новинки", fantasy: "Фантастика", rest: "Ещё фильмы", part: "Часть {n}", count: "Фильмов: {n}", countShows: "Сериалов: {n}", countAll: "Фильмов и сериалов: {n}",
  from: "Источник", everywhere: "Все источники", "from-studios": "Киностудии", "from-world": "Мировая классика", setUp: "Настроить", empty: "Источники выключены",
  libraries: "Медиатеки", add: "Добавить медиатеку", addHint: "Ссылка на фильмы и сериалы", on: "Включить", off: "Выключить",
  "any-country": "Любая", "any-decade": "Любые", "land-SU": "СССР", "land-XG": "ГДР", "land-XC": "Чехословакия", "land-YU": "Югославия", added: "Недавно добавленные", clips: "Все ролики", clipsMore: "Ещё с канала {name}", viewsM: "{n} млн просмотров", viewsK: "{n} тыс. просмотров", views: "Просмотров: {n}", clipsNone: "Таких роликов нет", toTop: "В начало", toMiddle: "В середину", toEnd: "В конец",
  "type-clips": "Шоу и ролики", clipFailed: "Ролик не открылся", clipBroke: "Ролик прервался", clipClosed: "YouTube здесь не открывается", clipNext: "Следующий ролик через {n} с", clipEpisode: "Следующая серия через {n} с", clipPart: "Следующая часть через {n} с", clipOut: "Выйти",
};
const EN: Record<string, string> = {
  skipSet: "Skip ads and intros", skipTile: "Skipping", skipAuto: "All by itself", skipAds: "Ads only", skipIntros: "Intros only", skipAsk: "By a button", skipNow: "Skip", skipOff: "Never", skipFrom: "Marks by SponsorBlock and TheIntroDB",
  clipFailed: "The video did not open", clipBroke: "The video stopped", clipClosed: "YouTube does not open here", clipNext: "Next video in {n} s", clipEpisode: "Next episode in {n} s", clipPart: "Next part in {n} s", clipOut: "Leave",
  "skip-ad": "Skip the ad", "skip-intro": "Skip the intro", "skip-recap": "Skip the recap", "skip-ask": "Skip",
  title: "Library", nav: "Films", all: "All", movies: "Movies", series: "Series", toons: "Cartoons", cat: "Category", every: "All", apart: "Films and series apart", genre: "Genre", decade: "Years", country: "Country", known: "Popular", new: "Newest first", old: "Oldest first", best: "Top rated", az: "A to Z", order: "Order",
  any: "Any", reset: "Reset", none: "No such films", top: "Top 10", comedy: "Comedies", kids: "For the whole family", love: "Romance", crime: "Detective stories", war: "War films", adventure: "Adventure", world: "World classics", drama: "Drama", fresh: "Recent films", offline: "The list of films did not load",
  studios: "Studios", now: "In the top now", kidsets: "Children's collections", home: "Studios of the USSR and Russia", abroad: "World studios", shows: "Series collections", magic: "Magic and fantasy", parts: "Film series", lands: "Cinema of the world", sets: "Collections", sagas: "Film universes", people: "Directors", holiday: "New Year films", latest: "New releases", fantasy: "Science fiction and fantasy", rest: "More films", part: "Part {n}", count: "Films: {n}", countShows: "Series: {n}", countAll: "Films and series: {n}",
  from: "Source", everywhere: "All sources", "from-studios": "Film studios", "from-world": "World classics", setUp: "Set up", empty: "The sources are off",
  libraries: "Libraries", add: "Add a library", addHint: "A link to films and series", on: "Turn on", off: "Turn off", "land-SU": "USSR", "land-XG": "East Germany", "land-XC": "Czechoslovakia", "land-YU": "Yugoslavia", added: "Recently added", clips: "All videos", clipsMore: "More from {name}", viewsM: "{n}M views", viewsK: "{n}K views", views: "Views: {n}", clipsNone: "No such videos", toTop: "To the beginning", toMiddle: "To the middle", toEnd: "To the end", "type-clips": "Shows and videos",
};
const READ_RU = ["ru", "kk", "ky", "tg", "uz"];
export const kinoWords = (): Record<string, string> => (READ_RU.indexOf((document.documentElement.lang || "ru").slice(0, 2)) >= 0 ? RU : EN);
