#!/bin/sh
# The TV builds also go to the skmate-iptv releases, beside Android: the release with the same tag, else the latest.
# Usage: publish-iptv.sh X.Y.Z <folder with SkMate-IPTV-tizen-vX.Y.Z.wgt and SkMate-IPTV-webos-vX.Y.Z.ipk>
set -e
V=$1; D=$2; TAG=v$V; R=swensi17/skmate-iptv
W=$D/SkMate-IPTV-tizen-$TAG.wgt; I=$D/SkMate-IPTV-webos-$TAG.ipk
if gh release view "$TAG" -R $R >/dev/null 2>&1; then T=$TAG; else T=$(gh release list -R $R --exclude-drafts -L1 --json tagName -q '.[0].tagName'); fi
gh release upload "$T" -R $R --clobber "$W" "$I"
N=$(mktemp); gh release view "$T" -R $R --json body -q .body > "$N"
if ! grep -q "^### samsung и lg $V\$" "$N"; then
  SW=$(shasum -a 256 "$W" | cut -d' ' -f1); SI=$(shasum -a 256 "$I" | cut -d' ' -f1)
  SEC=$(printf '### samsung и lg %s\n\n- `%s` sha-256 `%s`\n- `%s` sha-256 `%s`\n- https://github.com/swensi17/skmate-tv/releases/tag/%s\n' "$V" "$(basename "$W")" "$SW" "$(basename "$I")" "$SI" "$TAG")
  python3 - "$N" "$SEC" <<'PY'
import sys
p, sec = sys.argv[1], sys.argv[2]
s = open(p).read()
i = s.find("### samsung и lg")
s = s[:i] + sec + "\n" + s[i:] if i >= 0 else s.rstrip() + "\n\n" + sec
open(p, "w").write(s)
PY
  gh release edit "$T" -R $R -F "$N" >/dev/null
  echo "iptv $T: section $V added"
else echo "iptv $T: section $V already there"; fi
rm -f "$N"
