#!/usr/bin/env python3
"""Rebuild JPEG frames from RTP/JPEG (RFC 2435, PT 26) found in a capture.
usage: rtpjpeg.py CAPTURE OUTDIR [--src IP]   (reads via pcapdump.frames/ipv4)
shortcut: no reordering/loss handling (frames with gaps are skipped), restart markers unsupported."""
import os, sys, struct, socket
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from pcapdump import frames, ipv4

# RFC 2435 Appendix B: standard Huffman tables
LUM_DC_CODELENS = bytes([0, 1, 5, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0])
LUM_DC_SYMBOLS = bytes(range(12))
LUM_AC_CODELENS = bytes([0, 2, 1, 3, 3, 2, 4, 3, 5, 5, 4, 4, 0, 0, 1, 0x7d])
LUM_AC_SYMBOLS = bytes.fromhex(
    "01020300041105122131410613516107227114328191a1082342b1c11552d1f02433627282090a161718191a25262728292a3435363738393a434445464748494a535455565758595a636465666768696a737475767778797a838485868788898a92939495969798999aa2a3a4a5a6a7a8a9aab2b3b4b5b6b7b8b9bac2c3c4c5c6c7c8c9cad2d3d4d5d6d7d8d9dae1e2e3e4e5e6e7e8e9eaf1f2f3f4f5f6f7f8f9fa")
CHM_DC_CODELENS = bytes([0, 3, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0])
CHM_DC_SYMBOLS = bytes(range(12))
CHM_AC_CODELENS = bytes([0, 2, 1, 2, 4, 4, 3, 4, 7, 5, 4, 4, 0, 1, 2, 0x77])
CHM_AC_SYMBOLS = bytes.fromhex(
    "00010203110405213106124151076171132232810814429152a1b1c109233352f0156272d10a162434e125f11718191a262728292a35363738393a434445464748494a535455565758595a636465666768696a737475767778797a82838485868788898a92939495969798999aa2a3a4a5a6a7a8a9aab2b3b4b5b6b7b8b9bac2c3c4c5c6c7c8c9cad2d3d4d5d6d7d8d9dae2e3e4e5e6e7e8e9eaf2f3f4f5f6f7f8f9fa")

def huff(cls_id, lens, syms):
    body = bytes([cls_id]) + lens + syms
    return b"\xff\xc4" + struct.pack(">H", len(body) + 2) + body

def jpeg_headers(typ, w, h, lqt, cqt):
    o = b"\xff\xd8"
    o += b"\xff\xdb" + struct.pack(">H", 67) + b"\x00" + lqt
    o += b"\xff\xdb" + struct.pack(">H", 67) + b"\x01" + cqt
    o += b"\xff\xc0" + struct.pack(">HBHHB", 17, 8, h, w, 3)
    o += bytes([1, 0x21 if (typ & 0x3F) == 0 else 0x22, 0, 2, 0x11, 1, 3, 0x11, 1])  # type0=4:2:2, type1=4:2:0
    o += huff(0x00, LUM_DC_CODELENS, LUM_DC_SYMBOLS) + huff(0x10, LUM_AC_CODELENS, LUM_AC_SYMBOLS)
    o += huff(0x01, CHM_DC_CODELENS, CHM_DC_SYMBOLS) + huff(0x11, CHM_AC_CODELENS, CHM_AC_SYMBOLS)
    o += b"\xff\xda" + struct.pack(">H", 12) + bytes([3, 1, 0x00, 2, 0x11, 3, 0x11, 0, 63, 0])
    return o

def main():
    cap, outdir = sys.argv[1], sys.argv[2]
    src = sys.argv[sys.argv.index("--src") + 1] if "--src" in sys.argv else None
    os.makedirs(outdir, exist_ok=True)
    cur, tables, n, bad = {}, None, 0, 0
    for ts, link, f in frames(cap):
        ip = ipv4(link, f)
        if not ip or ip[9] != 17: continue
        if src and socket.inet_ntoa(ip[12:16]) != src: continue
        u = ip[(ip[0] & 15) * 4 + 8:]
        if len(u) < 20 or u[0] >> 6 != 2 or (u[1] & 0x7F) != 26: continue
        marker, rts = u[1] >> 7, struct.unpack(">I", u[4:8])[0]
        p = u[12 + (u[0] & 15) * 4:]
        off = int.from_bytes(p[1:4], "big"); typ, q, w8, h8 = p[4], p[5], p[6], p[7]
        p = p[8:]
        if q >= 128 and off == 0:
            ln = struct.unpack(">H", p[2:4])[0]
            if ln >= 128: tables = (p[4:68], p[68:132])
            p = p[4 + ln:]
        if cur.get("ts") != rts: cur = {"ts": rts, "parts": {}, "hdr": (typ, w8 * 8, h8 * 8)}
        cur["parts"][off] = p
        if marker:
            data, pos = b"", 0
            for o in sorted(cur["parts"]):
                if o != pos: break
                data += cur["parts"][o]; pos += len(cur["parts"][o])
            else:
                if data.startswith(b"\xff\xd8"):  # this camera (W12/XF16) sends whole JFIF files inside RTP/JPEG
                    out = data
                elif tables:
                    t, w, h = cur["hdr"]
                    out = jpeg_headers(t, w, h, *tables) + data + b"\xff\xd9"
                else:
                    out = None
                if out:
                    with open(os.path.join(outdir, f"frame{n:04d}.jpg"), "wb") as fh:
                        fh.write(out)
                    n += 1
                    cur = {}
                    continue
            bad += 1; cur = {}
    print(f"frames written: {n}, incomplete skipped: {bad}")

if __name__ == "__main__":
    main()
