#!/usr/bin/env bash
# Lot Interface anglaise : aucun texte d'interface écrit en dur, il passe par les
# ressources (values/ en anglais, values-fr/ en français).
#
# Repère les cas évidents (Text("…"), contentDescription = "…", notifications). Le
# texte construit dans une variable lui échappe : la pseudo-langue en-XA fait le
# contrôle complet. Les fichiers pas encore extraits sont listés dans
# scripts/hardcoded-ui-text-tolerated.txt ; la liste ne peut que diminuer.
set -euo pipefail
export LC_ALL=C
cd "$(dirname "$0")/.."

TOLERATED=scripts/hardcoded-ui-text-tolerated.txt
PATTERN='(\bText\(\s*(text\s*=\s*)?|contentDescription\s*=\s*|description\s*=\s*|setContent(Title|Text)\(\s*|NotificationChannel\([^,]+,\s*)"[^"]*[[:alpha:]]'
# Le nom de l'app ne se traduit pas.
IGNORED='"InkTone"'

found=$(grep -rlP "$PATTERN" --include='*.kt' \
    app/src/main core/ui/src/main core/designsystem/src/main feature/*/src/main \
    infrastructure/media/src/main infrastructure/worker/src/main 2>/dev/null \
    | while read -r f; do
        grep -P "$PATTERN" "$f" | grep -vqP "^\s*(//|\*)|$IGNORED" && echo "$f"
    done | sort || true)

status=0
new=$(comm -23 <(echo "$found" | sed '/^$/d') <(grep -v '^#' "$TOLERATED" | sed '/^$/d' | sort))
if [[ -n "$new" ]]; then
    echo "Texte d'interface en dur (à passer par les ressources) :"
    echo "$new"
    status=1
fi
stale=$(comm -13 <(echo "$found" | sed '/^$/d') <(grep -v '^#' "$TOLERATED" | sed '/^$/d' | sort))
if [[ -n "$stale" ]]; then
    echo "Fichiers à retirer de $TOLERATED (plus aucun texte en dur) :"
    echo "$stale"
    status=1
fi
[[ $status -eq 0 ]] && echo "OK : aucun nouveau texte d'interface en dur ($(echo "$found" | sed '/^$/d' | wc -l) fichiers encore tolérés)."
exit $status
