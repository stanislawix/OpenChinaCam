#!/bin/sh
# Capture everything on the laptop hotspot (wlo1). Run as yourself (NOT sudo); asks for sudo password; Ctrl-C stops.
# dumpcap writes to stdout so the file is created by the user's shell (root dumpcap can't write into $HOME here).
OUT="$(dirname "$(readlink -f "$0")")/pcap/hotspot-$(date +%H%M%S).pcapng"
echo "-> $OUT"
sudo dumpcap -q -i wlo1 -a duration:3600 -w - > "$OUT"
echo "saved $OUT ($(stat -c %s "$OUT") bytes)"
