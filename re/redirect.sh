#!/bin/sh
# Redirect the camera's gps555 signalling (TCP 8882/8885, any server) on the hotspot to this laptop.
# usage: sudo sh redirect.sh on|session|off
#   on      = redirect + camera fully cut off from the internet (normal)
#   session = redirect only; camera may reach the gps555 media relay directly (one-off proxy RE session)
CAM_MAC=b8:87:11:00:00:01
case "$1" in
on|session)
  # one atomic transaction: on a syntax error the old rules stay in place
  nft -f - <<'EOF'
table ip occ
delete table ip occ
table ip occ {
  chain pre {
    type nat hook prerouting priority dstnat;
    # any destination: gps555 resolves to several servers (seen 47.97.71.82, 47.110.77.193)
    iifname "wlo1" ip daddr != 10.42.0.1 tcp dport { 8882, 8885 } dnat to 10.42.0.1
    # phone's RTSP to the gps555 media relay -> our local relay (sigproxy.py --local-relay)
    iifname "wlo1" ip daddr != 10.42.0.1 tcp dport 554 dnat to 10.42.0.1:8554
  }
  chain in {
    type filter hook input priority -10;
    iifname "wlo1" tcp dport { 8882, 8885, 8554 } accept
    iifname "wlo1" udp dport 10000 accept
  }
  chain cam_out {
    type filter hook forward priority -10;
  }
}
EOF
  # camera never reaches the internet (STUN, relay, anything); redirected signalling goes to input, not forward
  [ "$1" = on ] && nft add rule ip occ cam_out iifname wlo1 ether saddr $CAM_MAC counter drop
  nft list table ip occ ;;
off)
  nft delete table ip occ && echo "redirect removed" ;;
*) echo "usage: sudo sh $0 on|session|off"; exit 1 ;;
esac
