import { hashPin } from "@skmate/core";
import { setAvatar, setKids, setPinHash, type ProfileBook } from "../state/scope";
import type { WizardResult } from "./Wizard";

/** The kids mark and the PIN the wizard asked for, put on the profile the host has just created. */
export function withWizardProfile(book: ProfileBook, r: WizardResult): ProfileBook {
  let b = book;
  if (r.avatar !== undefined) b = setAvatar(b, b.activeId, r.avatar);
  if (r.kids) b = setKids(b, b.activeId, true);
  if (r.pin) b = setPinHash(b, b.activeId, hashPin(r.pin));
  return b;
}
