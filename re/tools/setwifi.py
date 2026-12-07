#!/usr/bin/env python3
"""Configure a factory-reset camera (connected to its open ZIOTA_<UID> AP) to join a Wi-Fi network and
report to OUR signalling server. usage:
  setwifi.py --ssid NAME --server 10.42.0.1:8882 [--tz-min 60] [--cam 192.168.1.1]   (password asked on stdin)
Frame: 86 86 | len u16 (=plen+5) | cmd u16 | plen u16 | payload | xor | 0D"""
import argparse, getpass, socket, struct, sys

def lp(s):
    b = s.encode()
    if len(b) > 255: raise ValueError(f"field too long: {len(b)} bytes")
    return bytes([len(b)]) + b

def frame(cmd, payload):
    body = b"\x86\x86" + struct.pack(">HHH", len(payload) + 5, cmd, len(payload)) + payload
    x = 0
    for c in body: x ^= c
    return body + bytes([x, 0x0D])

def set_wifi_frame(ssid, password, server, tz_min=60):
    return frame(0x0001, b"\x00\x01" + lp(ssid) + lp(password) + lp(server) + struct.pack(">H", tz_min))

def parse_reply(r):
    """-> UID string from the 0x0000 reply (payload 80 01 | len u16 | UID)."""
    if len(r) < 12 or r[:2] != b"\x86\x86": raise ValueError(f"bad reply {r.hex()}")
    plen = struct.unpack(">H", r[6:8])[0]
    p = r[8:8 + plen]
    if p[:2] != b"\x80\x01": raise ValueError(f"unexpected payload {p.hex()}")
    n = struct.unpack(">H", p[2:4])[0]
    return p[4:4 + n].decode()

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--ssid", required=True); ap.add_argument("--server", required=True, help="host:port of our signalling server")
    ap.add_argument("--tz-min", type=int, default=60); ap.add_argument("--cam", default="192.168.1.1")
    ap.add_argument("--iface", help="bind to this interface (needed when another interface shares 192.168.1.x)")
    a = ap.parse_args()
    pw = getpass.getpass("Wi-Fi password: ") if sys.stdin.isatty() else sys.stdin.readline().rstrip("\n")
    s = socket.socket(); s.settimeout(5)
    if a.iface: s.setsockopt(socket.SOL_SOCKET, 25, a.iface.encode() + b"\0")  # SO_BINDTODEVICE
    s.connect((a.cam, 8266))
    s.sendall(set_wifi_frame(a.ssid, pw, a.server, a.tz_min))
    uid = parse_reply(s.recv(256))
    s.close()
    print(f"camera {uid} accepted: joining '{a.ssid}', server {a.server}")

if __name__ == "__main__":
    main()
