# เก็บผลของงานนี้ขึ้นสาขา sameface-build (โฟลเดอร์ละงาน): publish.sh <ชื่อ> <โฟลเดอร์ผล>
set -u; N=$1; O=$(cd "$2"; pwd); T=$(mktemp -d); cd "$T"; git init -q; git config user.name app-build; git config user.email actions@users.noreply.github.com
git remote add origin "https://x-access-token:$GH_TOKEN@github.com/$GITHUB_REPOSITORY"
for i in 1 2 3 4 5 6 7 8; do
  if git fetch -q --depth 1 origin sameface-build; then git checkout -q -f -B b FETCH_HEAD; else git checkout -q --orphan b; fi
  rm -rf "$N"; mkdir -p "$N"; cp -r "$O"/. "$N"/; echo "run=$GITHUB_RUN_ID sha=$GITHUB_SHA job=$JOB_STATUS" > "$N/result.txt"
  git add -A; git commit -qm "SameFace ผลทดสอบ $N $GITHUB_SHA"; git push -q origin b:sameface-build && exit 0; sleep $((i*3)); done; exit 1
