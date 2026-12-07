#!/usr/bin/env python3
"""Minimal RTSP server that re-serves the camera's RTP (PT26 JPEG video + PT0 PCMU audio) as-is,
like the gps555 ZLMediaKit relay does. Any path is accepted (the app asks for /rtp/<SSRC>).
Supports RTP over TCP (interleaved) and UDP unicast. Used by sigproxy.py --local-relay.
shortcut: single stream, no auth, no RTCP; enough to satisfy the app's ffmpeg client."""
import asyncio, os, random, struct, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from fakesig import log

SDP = ("v=0\r\no=- 0 0 IN IP4 {ip}\r\ns=OpenChinaCam\r\nc=IN IP4 0.0.0.0\r\nt=0 0\r\na=control:*\r\n"
       "m=video 0 RTP/AVP 26\r\na=rtpmap:26 JPEG/90000\r\na=control:trackID=0\r\n"
       "m=audio 0 RTP/AVP 0\r\na=rtpmap:0 PCMU/8000\r\na=control:trackID=1\r\n")

class Client:
    def __init__(self, writer):
        self.w, self.playing, self.tracks = writer, False, {}  # track -> ("tcp", channel) | ("udp", (ip, port))

class RtspRelay:
    def __init__(self, ip):
        self.ip, self.clients, self.udp = ip, set(), None

    async def start(self, port):
        loop = asyncio.get_running_loop()
        self.udp, _ = await loop.create_datagram_endpoint(asyncio.DatagramProtocol, local_addr=("0.0.0.0", 0))
        await asyncio.start_server(self.handle, "0.0.0.0", port)
        log(f"[rtsp] serving on :{port} (udp out from :{self.udp.get_extra_info('sockname')[1]})")

    def push(self, pkt):
        """Feed one RTP packet from the camera."""
        if len(pkt) < 12: return
        track = 0 if (pkt[1] & 0x7F) == 26 else 1 if (pkt[1] & 0x7F) == 0 else None
        if track is None: return
        for c in list(self.clients):
            how = c.tracks.get(track)
            if not c.playing or not how: continue
            if how[0] == "tcp":
                if c.w.is_closing(): self.clients.discard(c); continue
                c.w.write(b"$" + bytes([how[1]]) + struct.pack(">H", len(pkt)) + pkt)
            else:
                self.udp.sendto(pkt, how[1])

    async def handle(self, r, w):
        peer = w.get_extra_info("peername")
        c, session = Client(w), str(random.randint(10**7, 10**8))
        self.clients.add(c)
        log(f"[rtsp] client {peer}")
        try:
            while True:
                first = await r.readexactly(1)
                if first == b"$":  # interleaved binary from client (RTCP receiver reports): skip
                    ln = struct.unpack(">H", (await r.readexactly(3))[1:])[0]
                    await r.readexactly(ln)
                    continue
                head = first + await r.readuntil(b"\r\n\r\n")
                lines = head.decode(errors="replace").split("\r\n")
                method, url = lines[0].split(" ")[:2]
                hdr = {k.strip().lower(): v.strip() for k, v in (l.split(":", 1) for l in lines[1:] if ":" in l)}
                if int(hdr.get("content-length", 0)): await r.readexactly(int(hdr["content-length"]))
                cseq, extra, body, code = hdr.get("cseq", "0"), "", "", "200 OK"
                log(f"[rtsp] {peer[0]} {method} {url}")
                if method == "OPTIONS":
                    extra = "Public: OPTIONS, DESCRIBE, SETUP, PLAY, TEARDOWN, GET_PARAMETER\r\n"
                elif method == "DESCRIBE":
                    body = SDP.format(ip=self.ip)
                    extra = f"Content-Base: {url.rstrip('/')}/\r\nContent-Type: application/sdp\r\n"
                elif method == "SETUP":
                    track = 1 if "trackID=1" in url else 0
                    t = hdr.get("transport", "")
                    if "TCP" in t:
                        ch = int(t.split("interleaved=")[1].split("-")[0]) if "interleaved=" in t else track * 2
                        c.tracks[track] = ("tcp", ch)
                        extra = f"Transport: RTP/AVP/TCP;unicast;interleaved={ch}-{ch + 1}\r\n"
                    else:
                        cp = int(t.split("client_port=")[1].split("-")[0])
                        c.tracks[track] = ("udp", (peer[0], cp))
                        sp = self.udp.get_extra_info("sockname")[1]
                        extra = f"Transport: RTP/AVP;unicast;client_port={cp}-{cp + 1};server_port={sp}-{sp + 1}\r\n"
                    extra += f"Session: {session};timeout=60\r\n"
                elif method == "PLAY":
                    c.playing = True
                    extra = f"Session: {session}\r\nRange: npt=0.000-\r\n"
                elif method == "TEARDOWN":
                    c.playing = False
                elif method == "GET_PARAMETER":
                    extra = f"Session: {session}\r\n"
                else:
                    code = "405 Method Not Allowed"
                resp = f"RTSP/1.0 {code}\r\nCSeq: {cseq}\r\nServer: OpenChinaCam\r\n{extra}"
                resp += f"Content-Length: {len(body.encode())}\r\n\r\n{body}" if body else "\r\n"
                w.write(resp.encode()); await w.drain()
                if method == "TEARDOWN": break
        except (asyncio.IncompleteReadError, ConnectionError, ValueError, IndexError) as e:
            log(f"[rtsp] {peer} closed ({type(e).__name__})")
        finally:
            self.clients.discard(c); w.close()
