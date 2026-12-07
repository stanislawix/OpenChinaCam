#!/usr/bin/env python3
"""Minimal pcap/pcapng dumper (stdlib only): lists IPv4 TCP/UDP packets with payload preview.
usage: pcapdump.py FILE [--host IP] [--port N] [--full]
shortcut: IPv4 only, no TCP reassembly; good enough for small control protocols."""
import struct, sys, socket, argparse

def frames(path):
    data = open(path, "rb").read()
    magic = data[:4]
    if magic in (b"\xd4\xc3\xb2\xa1", b"\xa1\xb2\xc3\xd4"):
        e = "<" if magic == b"\xd4\xc3\xb2\xa1" else ">"
        link = struct.unpack(e + "I", data[20:24])[0]
        off = 24
        while off + 16 <= len(data):
            ts, tu, incl, _ = struct.unpack(e + "IIII", data[off:off + 16])
            yield ts + tu / 1e6, link, data[off + 16:off + 16 + incl]
            off += 16 + incl
    elif magic == b"\x0a\x0d\x0d\x0a":
        off, links, e = 0, [], "<"
        while off + 12 <= len(data):
            btype, blen = struct.unpack(e + "II", data[off:off + 8])
            if btype == 0x0A0D0D0A:
                e = "<" if data[off + 8:off + 12] == b"\x4d\x3c\x2b\x1a" else ">"
                btype, blen = struct.unpack(e + "II", data[off:off + 8])
            elif btype == 1:
                res, o = 1e6, off + 16  # if_tsresol option (code 9) overrides the microsecond default
                while o + 4 <= off + blen - 4:
                    code, olen = struct.unpack(e + "HH", data[o:o + 4])
                    if code == 0: break
                    if code == 9:
                        r = data[o + 4]
                        res = 2 ** (r & 0x7F) if r & 0x80 else 10 ** r
                    o += 4 + ((olen + 3) & ~3)
                links.append((struct.unpack(e + "H", data[off + 8:off + 10])[0], res))
            elif btype == 6:
                iface, th, tl, incl = struct.unpack(e + "IIII", data[off + 8:off + 24])
                link, res = links[iface]
                yield ((th << 32) | tl) / res, link, data[off + 28:off + 28 + incl]
            if blen < 12: break
            off += blen
    else:
        sys.exit("unknown capture format")

def ipv4(link, f):
    if link == 1 and len(f) > 14:
        et = struct.unpack(">H", f[12:14])[0]
        return f[14:] if et == 0x0800 else None
    if link in (101, 228, 12):
        return f if f and f[0] >> 4 == 4 else None
    if link == 113 and len(f) > 16:
        return f[16:] if struct.unpack(">H", f[14:16])[0] == 0x0800 else None
    return None

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("file"); ap.add_argument("--host"); ap.add_argument("--port", type=int)
    ap.add_argument("--full", action="store_true")
    a = ap.parse_args()
    t0 = None
    for ts, link, f in frames(a.file):
        ip = ipv4(link, f)
        if not ip: continue
        ihl = (ip[0] & 15) * 4
        proto = ip[9]
        src, dst = socket.inet_ntoa(ip[12:16]), socket.inet_ntoa(ip[16:20])
        body = ip[ihl:]
        if proto == 6 and len(body) >= 20:
            sp, dp = struct.unpack(">HH", body[:4]); flags = body[13]
            pl = body[(body[12] >> 4) * 4:]; name = "TCP"
            fl = "".join(c for c, b in zip("FSRPAU", range(6)) if flags >> b & 1)
        elif proto == 17 and len(body) >= 8:
            sp, dp = struct.unpack(">HH", body[:4]); pl = body[8:]; name = "UDP"; fl = ""
        else:
            continue
        if a.host and a.host not in (src, dst): continue
        if a.port and a.port not in (sp, dp): continue
        t0 = t0 if t0 is not None else ts
        prev = pl if a.full else pl[:96]
        txt = prev.decode("latin1").translate({i: "." for i in list(range(32)) + list(range(127, 256))})
        print(f"{ts - t0:8.3f} {name} {src}:{sp} -> {dst}:{dp} {fl:5} len={len(pl):5} {txt}")
        if a.full and pl: print("         hex:", pl.hex())

if __name__ == "__main__":
    main()
