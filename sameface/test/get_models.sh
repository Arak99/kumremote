set -e; D=$(cd "$(dirname "$0")"; pwd); mkdir -p "$1"
while read -r n h u; do [ -z "$n" ] && continue; curl -sSfL --retry 5 -o "$1/$n" "$u"; g=$(python3 -c "import hashlib,sys;print(hashlib.sha256(open(sys.argv[1],'rb').read()).hexdigest())" "$1/$n"); [ "$g" = "$h" ] && echo "OK $n $(wc -c <"$1/$n")" || { echo "BAD $n $g"; exit 1; }; done < "$D/models.txt"
