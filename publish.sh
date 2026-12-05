#!/usr/bin/env bash
# ------------------------------------------------------------------
#  Publishes this folder to github.com/newelski/android-remote-dongle
#  with your own git login. Run it in Git Bash after Claude updates files:
#      ./publish.sh            (or: ./publish.sh "message")
#  Every push starts a new APK build on GitHub.
# ------------------------------------------------------------------
set -e
cd "$(dirname "$0")"

if [ ! -d .git ]; then
  echo "First run: connecting this folder to GitHub..."
  git init -b main
  git remote add origin https://github.com/newelski/android-remote-dongle.git
  git fetch origin
  if git rev-parse --verify -q origin/main >/dev/null; then git reset -q origin/main; fi
fi

# Build instructions live one folder up (Claude can't write .github folders directly)
if [ -f ../build-apk.yml ]; then
  mkdir -p .github/workflows
  cp ../build-apk.yml .github/workflows/build-apk.yml
fi

git add -A
if git diff --cached --quiet; then
  echo "Nothing new to publish."
  exit 0
fi
git commit -q -m "${1:-Update from Claude}"
git push -u origin main
echo
echo "Published. The APK build has started on GitHub - tell Claude."
