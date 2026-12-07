#!/usr/bin/env python3
"""Stand-in for the gps555 signalling server: registers the camera, names ourselves as the media relay,
starts the stream, saves frames/audio, re-serves them on RTSP :8554, and takes control commands on stdin.
usage: fakesig.py --ip 10.42.0.1 [--out DIR] [--no-autostart]
Frame: 86 86 | cmd u16 | len u16 (=12+len(data)) | seq u16 | 00 0C | UID[12] | data | xor | 0D
Console: start | stop | op <hex> [arg] | up|down|left|right [sec] | talk <wav> | state | help"""
import asyncio, argparse, os, struct, sys, threading, time, wave
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

MAGIC = b"\x86\x86"
TOKEN = b"a1e47b2cd5a90cbe31f7"  # any 20 hex chars; the camera does not validate it

def log(s):
    print(time.strftime("%H:%M:%S"), s, flush=True)

def xor(b):
    x = 0
    for c in b: x ^= c
    return x

def build(cmd, seq, uid, data):
    body = MAGIC + struct.pack(">HHH", cmd, 12 + len(data), seq) + b"\x00\x0c" + uid + data
    return body + bytes([xor(body), 0x0D])

def parse(buf):
    """Return ([(cmd, seq, uid, data)], unconsumed tail)."""
    out = []
    while True:
        i = buf.find(MAGIC)
        if i < 0: return out, b""
        buf = buf[i:]
        if len(buf) < 10: return out, buf
        cmd, ln, seq = struct.unpack(">HHH", buf[2:8])
        total = 10 + ln + 2
        if len(buf) < total: return out, buf
        f = buf[:total]
        if xor(f[:-2]) == f[-2] and f[-1] == 0x0D:
            out.append((cmd, seq, f[10:22], f[22:-2]))
            buf = buf[total:]
        else:
            buf = buf[2:]  # resync

def padded(s, n):
    return s.encode().ljust(n, b"\x00")

def parse_state(d):
    """0x0004 payload -> {id: value}: count u8, then count x (id u16be, value u16be)."""
    return {struct.unpack(">H", d[1 + i * 4:3 + i * 4])[0]: struct.unpack(">H", d[3 + i * 4:5 + i * 4])[0]
            for i in range(d[0]) if len(d) >= 5 + i * 4}

# PTZ op codes seen in the capture; which is which is confirmed by replaying them (see NOTES.md)
PTZ = {"up": 0x0E, "down": 0x0F, "left": 0x10, "right": 0x11}
PTZ_STOP = 0x12

class Session:
    def __init__(self, srv, reader, writer, port):
        self.srv, self.r, self.w, self.port = srv, reader, writer, port
        self.seq, self.uid = 1, b"0" * 12

    def send(self, cmd, data, quiet=False):
        self.seq = (self.seq + 1) & 0xFFFF
        if not quiet: log(f"[{self.port}] -> cmd={cmd:04x} seq={self.seq} data={data.hex()}")
        self.w.write(build(cmd, self.seq, self.uid, data))

    async def run(self):
        log(f"[{self.port}] camera connected from {self.w.get_extra_info('peername')}")
        old = self.srv.sessions.get(self.port)
        if old: old.w.close()  # camera rebooted/reconnected: the old socket is dead, don't send into it
        self.srv.sessions[self.port] = self
        buf = b""
        try:
            while data := await self.r.read(4096):
                frames, buf = parse(buf + data)
                for cmd, seq, uid, d in frames:
                    self.uid = uid
                    self.on_frame(cmd, seq, d)
                await self.w.drain()
        except ConnectionError as e:
            log(f"[{self.port}] {e}")
        finally:
            if self.srv.sessions.get(self.port) is self: del self.srv.sessions[self.port]
            log(f"[{self.port}] camera disconnected")

    def on_frame(self, cmd, seq, d):
        routine = cmd in (0x0002, 0x0021)
        if not routine:
            extra = d.rstrip(b"\x00").decode("latin1") if cmd == 0x0001 else ""
            log(f"[{self.port}] <- cmd={cmd:04x} seq={seq} uid={self.uid.decode(errors='replace')} data={d.hex()} {extra}")
        if cmd == 0x0001 and self.port == 8882:
            ip = self.srv.ip
            self.send(0x8000, struct.pack(">H", seq) + padded(ip, 20) + struct.pack(">HH", 554, 10000)
                      + padded(ip, 32) + struct.pack(">H", 13478) + padded(ip, 32) + struct.pack(">H", 8885))
            if self.srv.autostart: asyncio.create_task(self.srv.start_stream())
            asyncio.create_task(self.keepalive())
        elif cmd == 0x0021:
            self.send(0x8021, struct.pack(">I", int(time.time())), quiet=True)  # time sync
        elif cmd & 0xFF00 == 0x1300:
            pass  # ack of our 0x83xx
        else:
            if cmd == 0x0004:
                self.srv.state.update(parse_state(d)); log(f"    state {self.srv.state}")
            self.send(0x8001, struct.pack(">HH", seq, cmd) + b"\x00", quiet=routine)

    async def keepalive(self):
        while not self.w.is_closing():
            await asyncio.sleep(5)
            self.send(0x8002, TOKEN, quiet=True)

class Media(asyncio.DatagramProtocol):
    def __init__(self, out, relay):
        self.out, self.relay, self.parts, self.ts, self.n, self.audio, self.t0 = out, relay, {}, None, 0, 0, None
        os.makedirs(out, exist_ok=True)
        self.afile = open(os.path.join(out, "audio.ulaw"), "ab", buffering=0)  # ffplay -f mulaw -ar 8000 -ch_layout mono

    def datagram_received(self, u, addr):
        if len(u) < 12 or u[0] >> 6 != 2: return
        if self.relay: self.relay.push(u)
        pt, marker, rts = u[1] & 0x7F, u[1] >> 7, struct.unpack(">I", u[4:8])[0]
        if self.t0 is None:
            self.t0 = time.time(); log(f"[media] first RTP from {addr}")
        payload = u[12 + (u[0] & 15) * 4:]
        if pt == 0:
            self.audio += 1; self.afile.write(payload); return
        if pt != 26: return
        off, q, p = int.from_bytes(payload[1:4], "big"), payload[5], payload[8:]
        if q >= 128 and off == 0:
            p = p[4 + struct.unpack(">H", p[2:4])[0]:]
        if rts != self.ts: self.ts, self.parts = rts, {}
        self.parts[off] = p
        if marker:
            data = b"".join(self.parts[o] for o in sorted(self.parts))
            if data.startswith(b"\xff\xd8"):  # camera sends whole JFIF files
                open(os.path.join(self.out, "latest.jpg"), "wb").write(data)
                self.n += 1
                if self.n % 100 == 1: log(f"[media] frames={self.n} audio_pkts={self.audio}")
            self.parts = {}

def alaw_encode(s):
    """16-bit linear PCM sample -> G.711 A-law byte."""
    sign = 0x80 if s >= 0 else 0
    if s < 0: s = -s - 1
    s = min(s, 32767) >> 3
    if s < 32:
        seg, mant = 0, s >> 1
    else:
        seg = s.bit_length() - 5
        mant = (s >> seg) & 0x0F
    return ((seg << 4) | mant | sign) ^ 0x55

class Server:
    def __init__(self, a):
        self.ip, self.autostart, self.sessions, self.state = a.ip, not a.no_autostart, {}, {}

    async def start_stream(self):
        await asyncio.sleep(2)
        s = self.sessions.get(8882)
        if s:
            s.send(0x8005, TOKEN)
            await asyncio.sleep(0.5)
            self.op(0x13)

    def op(self, code, arg=b""):
        s = self.sessions.get(8882)
        if not s: log("no camera on 8882"); return
        s.send(0x8301, bytes([code]) + struct.pack(">H", len(arg)) + arg)  # op u8 | arg len u16be | arg

    async def talk(self, path):
        """Play a WAV (any rate, mono 16-bit preferred) on the camera speaker via 0x8500 on :8885."""
        s = self.sessions.get(8885)
        if not s: log("no camera on 8885 (stream must be running)"); return
        with wave.open(path) as w:
            if w.getsampwidth() != 2 or w.getnchannels() != 1 or w.getframerate() != 8000:
                log("need mono 16-bit 8 kHz WAV: ffmpeg -i in -ac 1 -ar 8000 -sample_fmt s16 out.wav"); return
            pcm = w.readframes(w.getnframes())
        samples = struct.unpack(f"<{len(pcm) // 2}h", pcm)
        seq, ts = 1, 0
        for i in range(0, len(samples), 320):  # 40 ms chunks, like the app
            chunk = bytes(alaw_encode(x) for x in samples[i:i + 320]).ljust(320, b"\xd5")
            rtp = struct.pack(">BBHII", 0x80, 0x88, seq, ts, 0x00BC614E)
            s.send(0x8500, b"\x08" + rtp + chunk, quiet=True)
            seq, ts = seq + 1, ts + 320
            await asyncio.sleep(0.04)
        log(f"talk: sent {seq - 1} packets")

    async def console(self):
        """stdin lines -> commands; daemon thread so Ctrl-C exits immediately."""
        loop = asyncio.get_running_loop()
        def reader():
            for line in sys.stdin:
                asyncio.run_coroutine_threadsafe(self.command(line), loop)
        threading.Thread(target=reader, daemon=True).start()
        await asyncio.Event().wait()

    async def control(self, r, w):
        """Same commands over TCP 127.0.0.1:8899, one per line (echo up | nc -q1 127.0.0.1 8899)."""
        while line := await r.readline():
            await self.command(line.decode(errors="replace"))
            w.write(f"ok {self.state}\n".encode()); await w.drain()
        w.close()

    async def command(self, line):
        p = line.split()
        if not p: return
        log(f"[cmd] {line.strip()}")
        try:
            c = p[0]
            if c == "start": self.op(0x13)
            elif c == "stop": self.op(0x14)
            elif c in PTZ:
                self.op(PTZ[c]); await asyncio.sleep(float(p[1]) if len(p) > 1 else 0.5); self.op(PTZ_STOP)
            elif c == "op": self.op(int(p[1], 16), p[2].encode() if len(p) > 2 else b"")
            elif c == "talk": asyncio.create_task(self.talk(p[1]))
            elif c == "state": log(f"state {self.state}")
            else: log(__doc__.splitlines()[-1])
        except (ValueError, IndexError, OSError) as e:
            log(f"bad command: {e}")

async def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--ip", required=True, help="our address as the camera sees it")
    ap.add_argument("--out", default=os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "live"))
    ap.add_argument("--no-autostart", action="store_true")
    a = ap.parse_args()
    srv = Server(a)
    from rtsprelay import RtspRelay
    relay = RtspRelay(a.ip); await relay.start(8554)
    loop = asyncio.get_running_loop()
    await loop.create_datagram_endpoint(lambda: Media(a.out, relay), local_addr=("0.0.0.0", 10000))
    for port in (8882, 8885):
        await asyncio.start_server(lambda r, w, p=port: Session(srv, r, w, p).run(), "0.0.0.0", port)
    log(f"listening TCP 8882/8885, UDP 10000, RTSP rtsp://{a.ip}:8554/ ; latest frame -> {os.path.abspath(a.out)}/latest.jpg")
    await asyncio.start_server(srv.control, "127.0.0.1", 8899)
    log(__doc__.splitlines()[-1] + "   (also: TCP 127.0.0.1:8899)")
    await srv.console()

if __name__ == "__main__":
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        pass
