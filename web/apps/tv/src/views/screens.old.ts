/*
 * The light build (Tizen 2.4, 2016): the screens are in the one bundle. A chunk fetched later through SystemJS on that
 * engine may never come, and the settings or the search would stay empty without a word.
 */
import { DrmView } from "../drm/DrmView";
import { GuideView } from "./GuideView";
import { KinoView } from "./KinoView";
import { MultiviewScreen } from "./MultiviewScreen";
import { SearchView } from "./SearchView";
import { SettingsSheet } from "./SettingsSheet";
import { SportView } from "./SportView";
import { FilmClip } from "./TrailerPlayer";
import { VodDetails } from "./VodDetails";
import { VodPlayer } from "./VodPlayer";
import { VodView } from "./VodView";
import { Wizard } from "./Wizard";

export const loadSearchView = () => Promise.resolve(SearchView);
export const loadSettingsSheet = () => Promise.resolve(SettingsSheet);
export const loadSportView = () => Promise.resolve(SportView);
export const loadMultiviewScreen = () => Promise.resolve(MultiviewScreen);
export const loadVodDetails = () => Promise.resolve(VodDetails);
export const loadVodPlayer = () => Promise.resolve(VodPlayer);
export const loadKinoView = () => Promise.resolve(KinoView);
export const loadVodView = () => Promise.resolve(VodView);
export const loadDrmView = () => Promise.resolve(DrmView);
export const loadGuideView = () => Promise.resolve(GuideView);
export const loadWizard = () => Promise.resolve(Wizard);
export const loadFilmClip = () => Promise.resolve(FilmClip);
