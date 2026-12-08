# W12 / XF16 bulb camera — local protocol (no cloud)

Camera: AliExpress "W12" Wi-Fi bulb PTZ camera, firmware `XF16_J11_V1.0.0.36`, vendor app Z-IOT CAM
(`com.flu.flutter_wifi_camera` 1.16.3, cloud gps555.net). Everything below was captured from the vendor app
and then **replayed from our own server** (`tools/fakesig.py`) unless marked *(capture only)*.
Detailed log of how it was found: `NOTES.md`.

## 0. Roles

```
            (1) Wi-Fi setup, once              (2) signalling, permanent        (3) media
 phone ──TCP 192.168.1.1:8266──> camera AP    camera ──TCP :8882 ──> server    camera ──UDP RTP──> server:10000
                                               camera ──TCP :8885 ──> server    (talk: server ──TCP :8885──> camera)
```
The **server address is chosen by us** in the Wi-Fi setup frame. The camera then connects out to it and
waits for commands. In AP mode the camera itself listens on TCP 8266 (setup) and 7070 (RTSP, paths unknown);
in client mode it listens on **nothing**.

## 1. Wi-Fi setup (camera in AP mode)

Factory reset (hold button ~10 s) → open AP `ZIOTA_<UID>` (no password), camera at `192.168.1.1`.
One TCP connection to `192.168.1.1:8266`, one request, one reply:

```
86 86 | len u16be | cmd u16be | plen u16be | payload | xor u8 | 0D
len = plen + 5 (bytes from cmd through xor);  xor = XOR of every byte from 86 86 through end of payload
```
- request cmd `0x0001`, payload:
  `00 01 | u8 n + SSID | u8 n + password | u8 n + "host:port" of signalling server | u16be 0x003C`
  (vendor: `sig.gps555.net:8882`; `0x003C` = 60, probably UTC offset in minutes — unverified)
- reply cmd `0x0000`, payload `80 01 | u16be n | UID ascii` (e.g. `880012345678`)
- camera drops the AP and joins the given network within ~5 s. 2.4 GHz WPA2 only (WPA2/WPA3 mixed failed).

*Status: VERIFIED live 2026-12-07 with `tools/setwifi.py` (server given as an IP literal `10.42.0.1:8882`):
reset → AP → our frame → camera joined in ~6 s and registered straight to our server, no DNAT, no app.*
After a factory reset the PTZ returns to its home position and state resets (id 0a = 1).

## 2. Signalling frame (TCP 8882 and 8885)

```
86 86 | cmd u16be | len u16be | seq u16be | 00 0C | UID[12] ascii | data | xor u8 | 0D
len = 12 + len(data);  xor = XOR of every byte before it;  seq = sender's own counter
```
Server replies to most camera frames with `0x8001` = `ack seq u16be | acked cmd u16be | 00`.

### Camera → server
| cmd | when | data | server reply |
|---|---|---|---|
| 0001 | on connect (8882 and 8885) | firmware string, 32 B zero-padded | 8882: **0x8000**; 8885: 0x8001 |
| 0002 | heartbeat ~26 s | — | 0x8001 |
| 0021 | ~1 s while streaming, and on connect | — | **0x8021** `u32be unix time` (clock sync) |
| 0004 | on connect (full) and after every change | `count u8 | (id u16be, value u16be) × count` | 0x8001 |
| 0005 | every few minutes | unknown (`04 00 01 00 04 …`) | 0x8001 |
| 0003 | after 0x8101 (P2P) | own public + LAN ip:port | 0x8001 *(capture only, not needed)* |
| 1301 | ack of 0x8301 | `ack seq u16be | op u8 | 01 30` | — |

### Server → camera
| cmd | data | effect |
|---|---|---|
| 8000 | `ack seq u16be | relay ip [20] | rtsp port u16be (554) | rtp port u16be (10000) | stun host [32] | stun port u16be | media server ip [32] | port u16be (8885)` | registration reply; **RTP goes to relay ip : rtp port** |
| 8005 | 20-char session token (content not validated, but the frame is required: without it the camera never streams; tested on W12 2026-12-08) | sent before start |
| 8002 | same token | keepalive every 5 s while streaming |
| 8301 | `op u8 | arg len u16be | arg` | control, see below |
| 8500 (on 8885) | `08 | RTP packet` | talk audio to camera speaker |
| 8101 / 8004 | P2P offer / stop-with-token | *(capture only, not needed)* |

### 0x8301 control ops (all replayed and verified unless noted)
| op | arg | effect | state id |
|---|---|---|---|
| 13 | — | start stream (RTP to relay) | 03 = 2 |
| 14 | — | stop stream | 03 = 0 |
| 0e / 0f | — | PTZ **up / down** (as shown in the app, flips off) | — |
| 10 / 11 | — | PTZ **left / right** | — |
| 0b / 0d | — | PTZ move, direction not mapped (0b seen once during "down", 0d in misc) | — |
| 12 | — | PTZ stop (send after every move) | — |
| 07 | `'1'` / `'0'` | **night vision / IR** (image goes B/W) | 05 |
| 15 | `'1'` / `'0'` | **bulb light** on / off | 08 |
| 09 | `'1'` / `'0'` | "horizontal flip" — only stored, image NOT flipped (client-side) | 07 |
| 08 | `'1'` / `'0'` | "vertical flip" — only stored, image NOT flipped (client-side) | 06 |
| 16 | `'0'`/`'1'`/`'2'` | "FHD/HD/SD" = JPEG quality only (16.4/14.3/11.8 KB), always 640×480 | 0a |
| 0a | — | unknown (acked; seen around talk) *(capture only)* | — |

A wrong arg format (missing the length field) is acked but stores garbage — always send `op | len | arg`.
State ids 01, 02, 04 never changed (02 = 1).

## 3. Media (camera → server UDP, RTP)

- Video: RTP PT 26 (RFC 2435 header) but the payload is a **complete JFIF file** split across packets;
  the first fragment (offset 0) carries a Q-table header (Q=255) before the JFIF bytes; marker bit = last
  fragment. 640×480, ~8 fps, ~12–17 KB/frame. SSRC = 0x12345678 (from UID).
- Audio: RTP PT 0, G.711 µ-law, 8 kHz mono, 512 samples (64 ms) per packet. Live microphone (verified by loopback).
- No handshake from the receiver is needed: after `8301 13` the camera just sends.
- Players: re-serve the RTP unchanged over RTSP (`tools/rtsprelay.py`) — ffmpeg/VLC/the vendor app play it.

## 4. Talk (server → camera speaker)

On the camera's **8885** connection: cmd `0x8500`, data = `08` + RTP packet:
`80 88 | seq u16 | ts u32 | SSRC 0x00BC614E` + 320 bytes G.711 **A-law** (40 ms @ 8 kHz), one frame every 40 ms.
The 8885 connection exists only while streaming. Verified: test tone audible on the camera.

## 5. Cloud (what we cut off)

- Signalling: `sig.gps555.net:8882` → several IPs (47.97.71.82, 47.110.77.193); media server `:8885`
- Relay: ZLMediaKit, RTP in on `:10000`, RTSP out `rtsp://<relay>:554/rtp/<SSRC hex>` (never worked behind our NAT)
- STUN `stun.gps555.net:13478` (47.238.125.111); app API `https://ipc.gps555.net/api`, WebSocket `ws://…:7090/ws`
- The app itself also talks to ByteDance/Pangle and Facebook ad endpoints.

## 6. Open points
- the two extra PTZ moves 0b/0d
- 0005 contents, op 0a, timezone field in setup frame
