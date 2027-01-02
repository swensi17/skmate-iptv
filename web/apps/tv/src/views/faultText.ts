import { t } from "../i18n";
import type { InstallFault } from "../state/ownInstall";

/** Why a version could not be installed, in words. */
export const faultText = (f: InstallFault | undefined): string | null =>
  f === "space" ? t("epgErrSpace") : f === "net" ? t("epgErrNet") : f === "check" ? t("updWhyBroken") : f === "slow" ? t("updWhySlow") : f === "start" ? t("updWhyStart") : null;
