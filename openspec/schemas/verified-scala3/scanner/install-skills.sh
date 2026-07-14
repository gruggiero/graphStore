#!/usr/bin/env bash
# install-skills.sh — copy the verified-scala3 schema's skill sources into a
# project's .claude/skills/ directory, so Claude Code picks them up.
#
# The schema's skills/ directory is the versioned source of truth; .claude/
# is frequently git-ignored (repo-level or user-global), which is exactly how
# skill updates get lost. Run this after adopting the schema and after every
# schema upgrade.
#
# Usage: install-skills.sh [project-root]   (default: current directory)
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
SKILLS_SRC="$SCRIPT_DIR/../skills"
TARGET="${1:-.}/.claude/skills"

if [ ! -d "$SKILLS_SRC" ]; then
  echo "install-skills: no skills directory at $SKILLS_SRC" >&2
  exit 1
fi

mkdir -p "$TARGET"
installed=0
for skill_dir in "$SKILLS_SRC"/*/; do
  name="$(basename "$skill_dir")"
  mkdir -p "$TARGET/$name"
  cp "$skill_dir"SKILL.md "$TARGET/$name/SKILL.md"
  echo "installed $name -> $TARGET/$name/SKILL.md"
  installed=$((installed + 1))
done

echo "install-skills: $installed skill(s) installed."
echo "NOTE: if .claude/ is git-ignored in this repo (check 'git check-ignore"
echo ".claude/skills' and your user-global ignore file), the installed copies"
echo "are local-only by design — the schema's skills/ directory remains the"
echo "shared source of truth."
