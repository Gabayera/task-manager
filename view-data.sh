#!/usr/bin/env sh
# Shows the stored data files (users, categories, tasks) as aligned tables.
# The files are plain UTF-8 text; this is only a convenience view.
# Usage: ./view-data.sh [data-directory]        (default: ./data)

set -eu

cd "$(dirname "$0")"

DIR="${1:-data}"
if [ ! -d "$DIR" ]; then
  echo "No data folder '$DIR' yet. Start the app with ./run.sh and create something first."
  exit 1
fi

for name in users categories tasks; do
  f="$DIR/$name.dat"
  if [ ! -f "$f" ]; then
    echo "== $f (not created yet)"
    echo
    continue
  fi
  echo "== $f"
  awk -F'|' -v max=24 '
    function unescape(s) { gsub(/\\p/, "|", s); gsub(/\\\\/, "\\", s); return s }
    function cut(s) { return length(s) > max ? substr(s, 1, max - 1) "~" : s }
    function keep(r, i, v) { cell[r, i] = v; if (length(v) > w[i]) w[i] = length(v) }
    /^# next-id:/ { nextId = $0; sub(/^# next-id: */, "", nextId); next }
    /^# columns:/ {
      h = $0; sub(/^# columns: */, "", h)
      nh = split(h, head, "|")
      for (i = 1; i <= nh; i++) keep(0, i, head[i])
      if (nh > nc) nc = nh
      next
    }
    /^#/ || /^[ \t]*$/ { next }
    {
      n++
      for (i = 1; i <= NF; i++) keep(n, i, cut(unescape($i)))
      if (NF > nc) nc = NF
    }
    END {
      for (r = (nh > 0 ? 0 : 1); r <= n; r++) {
        line = ""
        for (i = 1; i <= nc; i++) line = line sprintf("%-" w[i] "s  ", cell[r, i])
        print line
        if (r == 0) {
          sep = ""
          for (i = 1; i <= nc; i++) { s = ""; for (k = 0; k < w[i]; k++) s = s "-"; sep = sep s "  " }
          print sep
        }
      }
      printf "(%d record%s; next id number: %s)\n", n, (n == 1 ? "" : "s"), (nextId == "" ? "-" : nextId)
    }' "$f"
  echo
done
