/** The screens loaded as chunks of their own (lazyView); the light build swaps this file for screens.old.ts. */
export const loadSearchView = () => import("./SearchView").then((m) => m.SearchView);
export const loadSettingsSheet = () => import("./SettingsSheet").then((m) => m.SettingsSheet);
export const loadSportView = () => import("./SportView").then((m) => m.SportView);
export const loadMultiviewScreen = () => import("./MultiviewScreen").then((m) => m.MultiviewScreen);
export const loadVodDetails = () => import("./VodDetails").then((m) => m.VodDetails);
export const loadVodPlayer = () => import("./VodPlayer").then((m) => m.VodPlayer);
export const loadKinoView = () => import("./KinoView").then((m) => m.KinoView);
export const loadVodView = () => import("./VodView").then((m) => m.VodView);
export const loadDrmView = () => import("../drm/DrmView").then((m) => m.DrmView);
export const loadGuideView = () => import("./GuideView").then((m) => m.GuideView);
export const loadWizard = () => import("./Wizard").then((m) => m.Wizard);
export const loadFilmClip = () => import("./TrailerPlayer").then((m) => m.FilmClip);
