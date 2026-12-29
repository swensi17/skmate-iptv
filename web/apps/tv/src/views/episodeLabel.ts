import { kinoWords } from "./kinoWords";
import type { Episode } from "@skmate/core";
import { t } from "../i18n";

export const episodeLabel = (e: Episode): string => e.id.indexOf("f:kino:m") === 0 ? (kinoWords().part as string).replace("{n}", String(e.episode)) : t("vodSE", { s: e.season, e: e.episode });
