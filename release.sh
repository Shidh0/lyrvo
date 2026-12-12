#!/data/data/com.termux/files/usr/bin/bash
# Publishes the current version as a GitHub Release. CI builds the APK and attaches it.
# Usage: ./release.sh   (run ./ship.sh first so everything is committed and pushed)
cd ~/lyrvo || exit 1
V=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts | head -1)
TAG="v$V"
if [ -n "$(git status --porcelain)" ]; then echo "Uncommitted changes. Run ./ship.sh first."; exit 1; fi
git fetch -q
if [ "$(git rev-parse HEAD)" != "$(git rev-parse '@{u}')" ]; then echo "Not pushed yet. Run ./ship.sh first."; exit 1; fi
if git rev-parse "$TAG" >/dev/null 2>&1; then echo "Tag $TAG already exists. Raise the version first."; exit 1; fi
git tag "$TAG" && git push origin "$TAG" || exit 1
echo "Tagged $TAG. CI is building the release..."
for i in $(seq 1 60); do
  if gh release view "$TAG" >/dev/null 2>&1; then
    echo "Published:"; gh release view "$TAG" --json url -q .url; exit 0
  fi
  sleep 15
done
echo "Not published yet. Check the Actions tab."
