import type { Episode } from "@skmate/core";
import { t } from "../i18n";

export const episodeLabel = (e: Episode): string => t("vodSE", { s: e.season, e: e.episode });
