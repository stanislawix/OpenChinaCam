#!/usr/bin/env python3
"""Logging proxy between the camera and the real gps555 signalling server (one-off RE session).
Camera -> (DNAT) -> us :8882/:8885 -> 47.97.71.82 same port. Every frame is logged both ways to stdout
and appended as JSON lines to re/pcap/sigproxy.jsonl.
The relay in 0x8000 is rewritten to us; media arriving on UDP :10000 is forwarded to the real relay
(camera has no internet of its own) and replies are sent back to the camera.
usage: sigproxy.py --ip 10.42.0.1 [--keep-relay | --local-relay]
(the real relay checks the sender address, so forwarding media from us fails: use --keep-relay + redirect.sh session)"""
import asyncio, argparse, json, os, socket, struct, sys, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from fakesig import parse, build, padded, log

UPSTREAM = "47.97.71.82"
LOG = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "pcap", "sigproxy.jsonl")
real_relay = {}  # filled from the real 0x8000

def record(port, direction, cmd, seq, data):
    with open(LOG, "a") as f:
        f.write(json.dumps({"t": time.time(), "port": port, "dir": direction, "cmd": f"{cmd:04x}",
                            "seq": seq, "data": data.hex()}) + "\n")

def rewrite_8000(seq, uid, data, ip):
    """Swap relay address (bytes 2..21 ip, 24..25 port) for ours, keep everything else."""
    rip = data[2:22].rstrip(b"\x00").decode()
    rport = struct.unpack(">H", data[24:26])[0]
    real_relay["addr"] = (rip, rport)
    log(f"   real relay {rip}:{rport} -> rewritten to {ip}:10000")
    new = data[:2] + padded(ip, 20) + data[22:24] + struct.pack(">H", 10000) + data[26:]
    return build(0x8000, seq, uid, new)

async def pump(port, direction, reader, writer, ip, keep_relay):
    buf = b""
    while chunk := await reader.read(4096):
        frames, rest = parse(buf + chunk)
        out = b""
        for cmd, seq, uid, data in frames:
            tag = "CAM->SRV" if direction == "up" else "SRV->CAM"
            log(f"[{port}] {tag} cmd={cmd:04x} seq={seq} data={data.hex()}")
            record(port, direction, cmd, seq, data)
            if cmd == 0x8000 and direction == "down" and not keep_relay:
                out += rewrite_8000(seq, uid, data, ip)
            else:
                out += build(cmd, seq, uid, data)
        buf = rest
        if out:
            writer.write(out); await writer.drain()
    writer.close()

def original_dst(w):
    """Where the camera was really going before DNAT (Linux SO_ORIGINAL_DST)."""
    try:
        raw = w.get_extra_info("socket").getsockopt(socket.SOL_IP, 80, 16)
        return socket.inet_ntoa(raw[4:8])
    except OSError:
        return None

async def handle(port, ip, keep_relay, cr, cw):
    host = original_dst(cw) or UPSTREAM
    log(f"[{port}] camera connected {cw.get_extra_info('peername')}, dialing {host}:{port}")
    try:
        ur, uw = await asyncio.open_connection(host, port)
    except OSError as e:
        log(f"[{port}] upstream failed: {e}"); cw.close(); return
    await asyncio.gather(pump(port, "up", cr, uw, ip, keep_relay), pump(port, "down", ur, cw, ip, keep_relay), return_exceptions=True)
    log(f"[{port}] session closed")

class MediaFwd(asyncio.DatagramProtocol):
    """camera <-> us:10000 <-> real relay (or our local RTSP relay); counts packets per payload type."""
    def __init__(self, local=None):
        self.cam, self.stats, self.last, self.local = None, {}, 0, local
    def connection_made(self, t):
        self.t = t
    def datagram_received(self, d, addr):
        relay = real_relay.get("addr")
        if relay and addr[0] == relay[0]:
            if self.cam: self.t.sendto(d, self.cam)
            k = "relay->cam"
        else:
            self.cam = addr
            if self.local: self.local.push(d)
            elif relay: self.t.sendto(d, relay)
            k = f"cam pt={d[1] & 0x7F}" if len(d) > 1 and d[0] >> 6 == 2 else f"cam other len={len(d)}"
        self.stats[k] = self.stats.get(k, 0) + 1
        if time.time() - self.last > 10:
            self.last = time.time(); log(f"[media] {self.stats}")

async def main():
    ap = argparse.ArgumentParser(); ap.add_argument("--ip", required=True)
    ap.add_argument("--keep-relay", action="store_true", help="leave the real relay in 0x8000 (camera must reach the internet)")
    ap.add_argument("--local-relay", action="store_true", help="serve the camera's RTP ourselves on RTSP :8554 (phone's :554 DNATed here)")
    a = ap.parse_args()
    loop = asyncio.get_running_loop()
    local = None
    if a.local_relay:
        from rtsprelay import RtspRelay
        local = RtspRelay(a.ip); await local.start(8554)
    await loop.create_datagram_endpoint(lambda: MediaFwd(local), local_addr=("0.0.0.0", 10000))
    for port in (8882, 8885):
        await asyncio.start_server(lambda r, w, p=port: handle(p, a.ip, a.keep_relay, r, w), "0.0.0.0", port)
    log(f"proxy up: TCP 8882/8885 -> {UPSTREAM}, UDP 10000 -> real relay; log {os.path.abspath(LOG)}")
    await asyncio.Event().wait()

if __name__ == "__main__":
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        pass
