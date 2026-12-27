import type { Key } from "./index";

/** Whole lines for a computer, Russian and English: here the other side of sync is just "a device". */
export const ON_COMPUTER: { ru: Partial<Record<Key, string>>; en: Partial<Record<Key, string>> } = {
  ru: {
    pasteFromLine: "Ссылка или плейлист, скопированные на этом компьютере",
    sa_settings_short_sync: "Синхронизация",
    sa_more_sync_mode_description: "Другие устройства смогут найти этот компьютер",
    syHostTitle: "Код этого компьютера",
    syHostHint: "На другом устройстве откройте синхронизацию, нажмите Подключиться и введите этот код. Код действует 10 минут.",
    syCodeLabel: "Код другого устройства",
    syConnectHint: "Включите режим синхронизации на другом устройстве: оно покажет код из шести цифр",
    sySend: "Отправить данные этого компьютера",
    syTake: "Забрать данные с того устройства",
    syWaiting: "Подтвердите на другом устройстве",
    syConfirmThere: "Данные отправлены. Подтвердите их на другом устройстве",
    syPullTitle: "Другое устройство просит данные этого",
    syApplyBody: "Плейлисты, избранное и настройки с другого устройства заменят здешние, приложение перезапустится.",
    syMatch: "Код запроса должен совпадать на обоих устройствах",
    sa_more_backup_never_body: "{1}, {2}, {3} и все настройки хранятся только на этом компьютере.",
    sa_more_backup_restore_here: "Восстановить из файла на этом компьютере",
    sa_more_backup_save_here: "Сохранить копию на этом компьютере",
    bkLastBody: "Копии хранятся на этом компьютере, пока установлено приложение",
    bkSavedHere: "Копия сохранена на этом компьютере",
    bkNoRoom: "Копия не сохранилась: на компьютере мало свободного места",
    sa_about_thanks_body: "Спасибо за использование SkMate IPTV. Мы делаем его быстрее и чище.",
    sa_help_d33: "Профиль хранит избранное, историю и настройки каждого зрителя отдельно.",
    tbMvDecoder: "Несколько каналов сразу здесь не показать",
  },
  en: {
    pasteFromLine: "A link or playlist copied on this computer",
    sa_settings_short_sync: "Sync",
    syHostTitle: "This computer's code",
    syHostHint: "On the other device open sync, choose Connect and enter this code. The code works for 10 minutes.",
    syCodeLabel: "The other device's code",
    syConnectHint: "Turn on sync mode on the other device: it shows a six-digit code",
    sySend: "Send this computer's data",
    syTake: "Take that device's data",
    syWaiting: "Confirm on the other device",
    syConfirmThere: "Data sent. Confirm it on the other device",
    syPullTitle: "Another device asks for this computer's data",
    syApplyBody: "Playlists, favourites and settings from the other device replace the ones here, and the app restarts.",
    syMatch: "The request code must match on both devices",
    sa_more_backup_never_body: "{1}, {2}, {3} and every customization live only on this computer.",
    sa_more_backup_restore_here: "Restore from a file on this computer",
    sa_more_backup_save_here: "Save a copy on this computer",
    bkLastBody: "Backups stay on this computer while the app is installed",
    bkSavedHere: "Backup saved on this computer",
    bkNoRoom: "The backup was not saved: the computer is low on storage",
    sa_help_d33: "A profile keeps favorites, history and settings separate for each person.",
    tbMvDecoder: "Several channels at once are not available here",
  },
};

/** Every line that speaks of the TV the app runs on. A line about television itself ("TV shows") is not here. */
const OF_THE_TV = new Set<string>([
  ...Object.keys(ON_COMPUTER.ru).filter((k) => k !== "sa_about_thanks_body" && k !== "sa_help_d33"),
  "stkMacRefused", "cpPinDescription", "cpSendToTv", "cpSavedHeading", "phoneNoLink", "phoneNoServer", "aboutPackage", "updWhySlow",
  "epgErrSpace", "wizRemoteHint", "sa_help_a11", "sa_help_a19", "sa_help_a31", "sa_help_a36", "sa_help_a37", "sa_help_d36", "sa_help_d37",
  "sa_help_q11", "sa_help_q36", "sa_help_q37", "sa_web_dns_title", "sa_web_proxy_entry", "sa_settings_large_skips_warning",
  "adultResetBody", "surroundDesc", "sa_settings_line_animations",
]);

type Rule = [RegExp, string];
/** The TV's name turned into the computer's, with what agrees with it in the language. The order matters. */
const WORDS: Record<string, Rule[]> = {
  ru: [[/«(\{add\})»/g, "$1"], [/Синхронизация ТВ/g, "Синхронизация"], [/слабых ТВ-приставках/g, "слабых компьютерах"], [/засыпаете под телевизор/g, "засыпаете под фильм"], [/этом ТВ/g, "этом компьютере"], [/телевизор/g, "компьютер"], [/Телевизор/g, "Компьютер"]],
  en: [[/TV sync/g, "Sync"], [/TV boxes/g, "computers"], [/TV/g, "computer"]],
  de: [[/TV-Sync/g, "Synchronisierung"], [/TV-Boxen/g, "Computern"], [/Fernseher/g, "Computer"], [/TV/g, "Computer"]],
  nl: [[/tv-sync(hronisatie)?/gi, "Synchronisatie"], [/tv-(box|kast)(en|jes)/gi, "computers"], [/\btv['’]s/gi, "computers"], [/\bTv\b/g, "Computer"], [/\btv\b/gi, "computer"]],
  sv: [[/TV-synk/gi, "Synkronisering"], [/tv-boxar/gi, "datorer"], [/(^|[.!?] |• |✓ )TV:n(s?)/gi, "$1Datorn$2"], [/TV:n(s?)/g, "datorn$1"], [/tv:n(s?)/g, "datorn$1"], [/tv:arna/gi, "datorerna"], [/tv-apparater/gi, "datorer"], [/\btv:?ar\b/gi, "datorer"], [/\btv(?![a-zåäö])/gi, "dator"]],
  da: [[/TV-synk(ronisering)?/gi, "Synkronisering"], [/tv-bokse/gi, "computere"], [/([Dd])ette tv/g, "$1enne computer"], [/([Dd])et (nye|gamle) tv/g, "$1en $2 computer"], [/([Dd])et andet tv/g, "$1en anden computer"], [/([Ee])t andet tv/g, "$1n anden computer"], [/: det viser/g, ": den viser"], [/([Dd])et tv/g, "$1en computer"], [/([Dd])it tv/g, "$1in computer"], [/(begge|to) tv(?!['’a-z])/gi, "$1 computere"], [/(^|[.!?] |• |✓ )tv['’]et(s?)/gi, "$1Computeren$2"], [/tv['’]et(s?)/gi, "computeren$1"], [/tv['’]er/gi, "computere"], [/(tv|computer)['’]s/gi, "computers"], [/\btv\b/gi, "computer"]],
  nb: [[/TV-synk(ronisering)?/g, "Synkronisering"], [/TV-bokser/g, "datamaskiner"], [/(^|[.!?] |• )TV-en/g, "$1Datamaskinen"], [/TV-en(e?s?)/g, "datamaskinen$1"], [/TV-er/g, "datamaskiner"], [/TV/g, "datamaskin"]],
  fr: [[/Synchro(nisation)? TV/g, "Synchronisation"], [/box TV|boîtiers( TV)?/g, "ordinateurs"], [/([Cc])e téléviseur/g, "$1et ordinateur"], [/nouveau téléviseur/g, "nouvel ordinateur"], [/vieux téléviseur/g, "vieil ordinateur"], [/\ble (téléviseur|TV)\b/g, "l’ordinateur"], [/Le téléviseur/g, "L’ordinateur"], [/\bdu téléviseur/g, "de l’ordinateur"], [/\bau téléviseur/g, "à l’ordinateur"], [/\bla (télé(?![a-zé])|TV)/g, "l’ordinateur"], [/La TV/g, "L’ordinateur"], [/téléviseur/g, "ordinateur"], [/TV/g, "ordinateur"]],
  es: [[/Sincronización de TV/g, "Sincronización"], [/TV box(es)?|reproductores/g, "equipos"], [/televisores/g, "equipos"], [/televisor/g, "equipo"], [/\ba la TV/g, "al equipo"], [/de la tele\b/g, "del equipo"], [/\bla TV/g, "el equipo"], [/tu TV/g, "tu equipo"], [/TV/g, "equipo"]],
  it: [[/Sincronizzazione TV/g, "Sincronizzazione"], [/box TV/g, "computer"], [/televisor[ei]/g, "computer"], [/([Qq])uesta TV/g, "$1uesto computer"], [/alla tua TV/g, "al tuo computer"], [/l([’'])altra TV/g, "l$1altro computer"], [/\b(a|su|de|da|ne)lla TV/g, "$1l computer"], [/\bla TV/g, "il computer"], [/TV/g, "computer"]],
  pt: [[/Sincronização de TV/g, "Sincronização"], [/TV boxes|TV Boxes|caixas de TV/g, "computadores"], [/([NnDd])esta TV/g, "$1este computador"], [/([Ee])sta TV/g, "$1ste computador"], [/([Dd])aquela TV/g, "$1aquele computador"], [/na outra TV: ela/g, "no outro computador: ele"], [/dados desta$/gm, "dados deste"], [/A nova TV/g, "O novo computador"], [/conectada, a TV é controlada/g, "conectado, o computador é controlado"], [/\b([NnDd])a outra TV/g, "$1o outro computador"], [/\ba outra TV/g, "o outro computador"], [/([Oo])utra TV/g, "$1utro computador"], [/([NnDd])a TV antiga/g, "$1o computador antigo"], [/([NnDd])a TV nova/g, "$1o computador novo"], [/A TV nova/g, "O computador novo"], [/própria TV/g, "próprio computador"], [/da próprio/g, "do próprio"], [/\b([nd])as duas TVs/g, "$1os dois computadores"], [/As duas TVs/g, "Os dois computadores"], [/duas TVs/g, "dois computadores"], [/TVs/g, "computadores"], [/\bsua TV/g, "seu computador"], [/\b([NnDd])a TV/g, "$1o computador"], [/à TV/g, "ao computador"], [/\ba TV/g, "o computador"], [/\bA TV/g, "O computador"], [/TV/g, "computador"]],
  pl: [[/Synchronizacja TV/g, "Synchronizacja"], [/(przystawkach|boksach)( TV)?/g, "komputerach"], [/telewizor/g, "komputer"], [/Telewizor/g, "Komputer"], [/tym TV/g, "tym komputerze"], [/TV/g, "komputer"]],
  cs: [[/data této$/gm, "data tohoto"], [/Synchronizace TV/g, "Synchronizace"], [/TV boxech/g, "počítačích"], [/této (televizi|TV)/g, "tomto počítači"], [/této televize/g, "tohoto počítače"], [/([Dd])ruhé televizi/g, "$1ruhém počítači"], [/druhé televize/g, "druhého počítače"], [/staré televizi/g, "starém počítači"], [/samotné televizi/g, "samotném počítači"], [/\bté televize/g, "toho počítače"], [/jiné televize/g, "jiného počítače"], [/Jiná televize/g, "Jiný počítač"], [/Nová televize/g, "Nový počítač"], [/Tato televize/g, "Tento počítač"], [/Obě televize/g, "Oba počítače"], [/dvě televize/g, "dva počítače"], [/dvěma televizemi/g, "dvěma počítači"], [/televizích/g, "počítačích"], [/televizorech/g, "počítačích"], [/Televize se nespojila/g, "Počítač se nespojil"], [/\b(do|u) (televizoru|televize|TV)/g, "$1 počítače"], [/\b([NnVv]a?) (televizoru|televizi)/g, "$1 počítači"], [/televizoru/g, "počítače"], [/Televiz(e|or)/g, "Počítač"], [/televiz(e|i|or)/g, "počítač"], [/TV/g, "počítač"]],
  hu: [[/TV-szinkron(izálás|izáció)?/gi, "Szinkronizálás"], [/(TV-|tévé)boxokon/gi, "számítógépeken"], [/TV-ken/g, "számítógépeken"], [/TV-dre/g, "számítógépedre"], [/TV-(re|be|ben|ről|hez)/g, "számítógép$1"], [/TV-(n|t)(?![a-z])/g, "számítógépe$1"], [/tévé(n|re|t|nek|k|ken|knek|ről|hez|vel|ket|ről)?(?![a-záéíóöőúüű])/g, "számítógép~$1"], [/Tévé(n|re|t|nek)?(?![a-záéíóöőúüű])/g, "Számítógép~$1"], [/(tévén|tévé)(lévő)/g, "számítógépen $2"], [/TV/g, "számítógép"], [/~(n|t|k(en|et|nek)?)(?![a-záéíóöőúüű])/g, "e$1"], [/~vel/g, "pel"], [/~/g, ""]],
  tr: [[/TV (senkronizasyonu|eşitleme(si)?|eşitlemesi)/gi, "Eşitleme"], [/TV kutularında/gi, "bilgisayarlarda"], [/TV['’]nizde/g, "bilgisayarınızda"], [/TV['’]nize/g, "bilgisayarınıza"], [/televizyon da |televizyon de /g, "bilgisayar da "], [/TV de /g, "bilgisayar da "], [/TV['’]lerde/g, "bilgisayarlarda"], [/(TV['’]n|[Tt]elevizyonun)(in)?/g, "bilgisayarın"], [/(TV['’]y|[Tt]elevizyon)(e|a)(?![a-zçğıöşü])/g, "bilgisayara"], [/TV['’]yi|[Tt]elevizyonu(?![a-zçğıöşü])/g, "bilgisayarı"], [/TV['’]de(n|ki)?/g, "bilgisayarda$1"], [/[Tt]elevizyonda(n|ki)?/g, "bilgisayarda$1"], [/(^|[.!?] |• |✓ )(TV|Televizyon)/g, "$1Bilgisayar"], [/TV|televizyon/g, "bilgisayar"], [/(^|[.!?] |• |✓ )bilgisayar/g, "$1Bilgisayar"]],
  eu: [[/(Telebista|TB) sinkroniza(zioa|tzea)/g, "Sinkronizazioa"], [/telebista (?=zure|Telegram|kontrolatzen)/g, "ordenagailua "], [/telebista-kutxetan/g, "ordenagailuetan"], [/telebistet/g, "ordenagailuet"], [/Telebistet/g, "Ordenagailuet"], [/telebisten/g, "ordenagailuen"], [/telebistara(?!k)/g, "ordenagailura"], [/telebista(k|n|ren|ri|rekin|rena|rentzat)(?![a-z])/g, "ordenagailua$1"], [/Telebista(k|n|ren|ri)(?![a-z])/g, "Ordenagailua$1"], [/telebista/g, "ordenagailu"], [/Telebista/g, "Ordenagailu"]],
  uz: [[/TV sinxronlash/g, "Sinxronlash"], [/TV-pristavka/g, "kompyuter"], [/TV (?=da)/g, "kompyuter"], [/televizor/g, "kompyuter"], [/Televizor/g, "Kompyuter"], [/\bTV\b/g, "kompyuter"]],
  tg: [[/Ҳамоҳангсозии ТВ/g, "Ҳамоҳангсозӣ"], [/ТВ-приставкаҳои/g, "компютерҳои"], [/телевизор/g, "компютер"], [/Телевизор/g, "Компютер"], [/ин ТВ/g, "ин компютер"]],
  kk: [[/ТВ синхрондау/g, "Синхрондау"], [/ТВ-приставкада/g, "компьютерде"], [/ТВ-дағы/g, "компьютердегі"], [/ТВ-ға/g, "компьютерге"], [/([Тт])еледидар(лар)?(дағы|да|дың|дан|ды|ға)?(?![а-яәғқңөұүһі])/g, "$1~$2$3"], [/~лар/g, "~лер"], [/(~(?:лер)?)дағы/g, "$1дегі"], [/(~(?:лер)?)дан/g, "$1ден"], [/(~(?:лер)?)дың/g, "$1дің"], [/(~(?:лер)?)ды/g, "$1ді"], [/(~(?:лер)?)да(?![а-яәғқңөұүһі])/g, "$1де"], [/(~(?:лер)?)ға/g, "$1ге"], [/Т~/g, "Компьютер"], [/т~/g, "компьютер"]],
  ky: [[/ТВ синхрондоо/g, "Синхрондоо"], [/ТВ-приставкаларда/g, "компьютерлерде"], [/ТВдеги/g, "компьютердеги"], [/ТВге/g, "компьютерге"], [/([Тт])елевизор/g, "$1~"], [/~лордо/g, "~лерде"], [/~дукундай/g, "~дикиндей"], [/~догу/g, "~деги"], [/~дон/g, "~ден"], [/~дун/g, "~дин"], [/~ду/g, "~ди"], [/~до/g, "~де"], [/~го/g, "~ге"], [/Т~/g, "Компьютер"], [/т~/g, "компьютер"]],
  ja: [[/テレビボックス|TVボックス/g, "パソコン"], [/テレビ(の)?同期/g, "同期"], [/テレビ/g, "パソコン"], [/TV/g, "パソコン"]],
  ko: [[/TV 동기화/g, "동기화"], [/TV 박스/g, "컴퓨터"], [/TV|텔레비전/g, "컴퓨터"]],
  "zh-CN": [[/电视同步/g, "同步"], [/电视盒子?/g, "电脑"], [/电视/g, "电脑"], [/\bTV\b/g, "电脑"]],
  "zh-TW": [[/電視同步/g, "同步"], [/電視盒/g, "電腦"], [/電視/g, "電腦"], [/\bTV\b/g, "電腦"]],
  ar: [[/مزامنة التلفاز/g, "المزامنة"], [/تلفاز|تلفزيون/g, "كمبيوتر"]],
  hi: [[/टीवी सिंक/g, "सिंक"], [/टीवी बॉक्स|TV बॉक्स/g, "कंप्यूटर"], [/टीवी|TV/g, "कंप्यूटर"]],
  bn: [[/দুটি টিভি(?= সিঙ্ক)/g, "দুটি কম্পিউটার"], [/টিভি সিঙ্ক/g, "সিঙ্ক"], [/(টিভি|TV) বক্সে/g, "কম্পিউটারে"], [/(টিভি|TV-?)তে/g, "কম্পিউটারে"], [/টিভির/g, "কম্পিউটারের"], [/টিভিকে/g, "কম্পিউটারকে"], [/টিভি|TV/g, "কম্পিউটার"]],
  ml: [[/ടിവി സമന്വയം/g, "സമന്വയം"], [/ടിവി ബോക്സുകളിൽ/g, "കമ്പ്യൂട്ടറുകളിൽ"], [/ടിവിയുടെ/g, "കമ്പ്യൂട്ടറിന്റെ"], [/ടിവിയെ/g, "കമ്പ്യൂട്ടറിനെ"], [/ടിവിക്കായി/g, "കമ്പ്യൂട്ടറിനായി"], [/ടിവിക്ക്/g, "കമ്പ്യൂട്ടറിന്"], [/ടിവിയി/g, "കമ്പ്യൂട്ടറി"], [/ടിവിയു/g, "കമ്പ്യൂട്ടറു"], [/ടിവികൾ/g, "കമ്പ്യൂട്ടറുകൾ"], [/ടിവികള/g, "കമ്പ്യൂട്ടറുകള"], [/ടിവി/g, "കമ്പ്യൂട്ടർ"]],
};
/** The phone apps of LG and Samsung do not type on a computer: the sentence about them is left out. */
const PHONE_APPS = /\s*[^.。।]*LG ThinQ[^.。।]*[.。।]?\s*$/;

/** A line as a computer says it. [code] is the language [line] is in. */
export function onComputer(key: string, line: string, code: string): string {
  const own = code === "ru" || code === "en" ? ON_COMPUTER[code][key as Key] : undefined;
  if (own !== undefined) return own;
  if (!OF_THE_TV.has(key)) return line;
  return (WORDS[code] ?? []).reduce((text, [from, to]) => text.replace(from, to), line.replace(PHONE_APPS, ""));
}
export const linesOfTheTv = (): string[] => [...OF_THE_TV];
