#!/data/data/com.termux/files/usr/bin/bash
cd ~/lyrvo || exit 1
git add -A
git commit -m "${1:-update}" || true
git push || exit 1
sleep 10
ID=$(gh run list --limit 1 --json databaseId -q '.[0].databaseId')
echo "Run $ID building..."
while true; do
  S=$(gh run view "$ID" --json status,conclusion -q '.status+" "+.conclusion' 2>/dev/null)
  case "$S" in
    "completed success") break ;;
    completed*) echo "Build failed:"; gh run view "$ID" --log-failed | tail -60; exit 1 ;;
  esac
  sleep 15
done
rm -rf ~/lyrvo-apk
gh run download "$ID" -n lyrvo-release-apk -D ~/lyrvo-apk
cp ~/lyrvo-apk/*.apk ~/storage/downloads/lyrvo.apk
echo "Done: Downloads/lyrvo.apk"
