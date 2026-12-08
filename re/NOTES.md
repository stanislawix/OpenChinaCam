# Z-IOT CAM / kamera W12 (hotspot ZIOTA_*) — notatki RE

## Kamera (zweryfikowane skanem, 2026-12-07)
- Hotspot `ZIOTA_880012345678` (prawdopodobnie `ZIOTA_<UID>`; app ma `_deviceUIDFromSSID`), kamera = `192.168.1.1`, BSSID b8:87:11:00:00:01
- TCP otwarte (1–20000): **7070** = RTSP (OPTIONS 200, ~25 typowych ścieżek → 404), **8266** = milczy (pewnie konfiguracja)
- >~50 równoległych połączeń wiesza kamerę

## Aplikacja (com.flu.flutter_wifi_camera 1.16.3, APK w re/apk/)
- Flutter: cała logika w Darcie (`lib/arm64-v8a/libapp.so`, pakiet `Z_IOT_CAM`); natywne libs to ffmpeg/ijkplayer/ZLMediaKit + reklamy (Pangle/CSJ), Sentry, APM
- Konfiguracja Wi-Fi: `DeviceWifiBindController` — tryb AP (`prepareApWifiBindSession`, `apSendCmd`, `isApMode`) **i BLE** (`_inferUidFromBleAdvName`, `handleDataWifiInfoByIndex`)
- Jest `_decodeAes` — część ruchu może być szyfrowana AES
- Podgląd: P2P przez STUN (`114.215.190.173:3478`), relay, WebSocket `ws://ws.gps555.net:7080/ws`, `ws://ipc.gps666.net:7080/ws`, `:7090/ws`, `:8554/`
- Chmura: `https://ipc.gps555.net/api` (`/v1/ipc/send-stun-addr`), `http://test1.gps666.net/up`

## Próba parowania #1 (2026-12-07 ~11:05) — nieudana
- Hotspot OCC-lab był WPA2/WPA3 mixed (SAE) → kamera ani razu nie przyszła do hotspotu; app: "network exception, restart camera"
- Hotspot przestawiony: WPA2-PSK only, PMF off, 2.4 GHz kanał 6
- PCAPdroid widzi tylko DNS: app wiąże sockety bezpośrednio z Wi-Fi kamery (omija VPN) → komend do kamery tak nie zobaczymy
- App sprawdza internet: www.163.com/baidu/qq/google/apple/bing/cloudflare; reklamy: tiktokpangle, mossturbo, facebook
- `ZIOTA_*` = OTWARTA sieć (bez hasła) → parowanie da się podsłuchać laptopem w trybie monitor (potrzebne `iw`)

## Próba #2 (11:12) — kamera dołączyła do OCC-lab (10.42.0.232); app i tak zgłosiła błąd bindingu (strona chmury/konta, nas nie obchodzi)
PCAPdroid tym razem złapał ruch na 8266 (pcap/ziot_pair2.pcap).

### Protokół konfiguracji AP — TCP 192.168.1.1:8266 (ZWERYFIKOWANE na pcap)
Ramka: `86 86 | len:u16be | cmd:u16be | plen:u16be | payload | xor:u8 | 0D`
- `len` = liczba bajtów od `cmd` do `xor` włącznie (= plen + 5)
- `xor` = XOR wszystkich bajtów od `86 86` do końca payloadu
- **SET WIFI** (app → cam), cmd=0x0001, payload:
  `00 01 | u8 len + SSID | u8 len + hasło | u8 len + "host:port" serwera | u16be 0x003C`
  (serwer z appki: `sig.gps555.net:8882`; 0x003C=60 → najpewniej strefa czasowa w minutach, UTC+1 — DO SPRAWDZENIA)
- **ODPOWIEDŹ** (cam → app), cmd=0x0000, payload: `80 01 | u16be len | UID ascii` ("880012345678")
- Po ~0.6 s app zamyka; kamera po kilku s łączy się z zadanym Wi-Fi

### Kamera w trybie klienta (zweryfikowane)
- DHCP → DNS `sig.gps555.net` → TCP `47.97.71.82:8882`, ramki też zaczynają się `86 86`-podobnie (sprawdzić), wysyła UID + firmware `XF16_J11_V1.0.0.36`, dostaje `stun.gps555.net` + swój publiczny IP
- Heartbeat co ~30 s na tym samym połączeniu
- **Żadnych otwartych portów TCP** (1–20000) w trybie klienta → podgląd tylko przez P2P/UDP (STUN), RTSP 7070 był tylko w trybie AP
- Serwer sygnalizacyjny jest PODAWANY w SET WIFI → można wskazać własny serwer (lokalny) zamiast gps555

## Podgląd na żywo (11:24, ZWERYFIKOWANE: 561 klatek 640x480 odtworzone z pcap → re/frames/)
- Media: **RTP po UDP**, kamera :55639 → `156.246.16.61:10000` (= RELAY gps555, nie telefon! obraz idzie przez ich serwer)
  - PT 26 (RTP/JPEG), ale ładunek = **cały plik JFIF** (FFD8…FFD9) w fragmentach RFC2435 (8-bajtowy nagłówek + tablice Q przy offset 0); marker = koniec klatki; ~10 fps
  - PT 0 = G.711 µ-law, pakiety 524 B (12 RTP + 512 próbek = 64 ms)
  - SSRC 0x12345678 (z UID)
- Sygnalizacja (TCP 47.97.71.82:8882), ramka: `86 86 | cmd:u16 | len:u16 | seq:u16 | 00 0C UID(12) | payload | xor | 0D`
  - cmd 0x0001 cam→srv: rejestracja, payload firmware `XF16_J11_V1.0.0.36`
  - cmd 0x8000 srv→cam: odpowiedź rejestracji: publiczny IP, **relay `156.246.16.61` port 0x2710=10000**, `stun.gps555.net`:13478, `47.97.71.82`:8885
  - cmd 0x0002 / 0x8002: heartbeat (~5–30 s)
  - cmd 0x8101 srv→cam: próba P2P — appId(?), publiczny IP:port telefonu, lokalny IP telefonu
  - cmd 0x0003 cam→srv: kandydaci kamery (publiczny 203.0.113.10:55639, lokalny 10.42.0.232:55639)
  - cmd 0x8301 srv→cam, payload `13` = start strumienia na relay, `14` = stop; kamera odpowiada 0x1301
  - po starcie kamera otwiera drugie TCP do :8885 (rejestracja jak na 8882)
- App ↔ chmura: WebSocket `ws://47.97.71.82:7090/ws?appId=…&uid=…` (sterowanie z telefonu)
- STUN: zwykły RFC 5389 na `47.238.125.111:13478`

**Wniosek:** własny serwer sygnalizacyjny (adres wpisujemy w SET WIFI) + odpowiedź 0x8000 z relayem = nasz IP:port + cmd 0x8301 `13` → kamera wysyła RTP do nas. Do sprawdzenia eksperymentem.

## Test własnego serwera (11:27) — DZIAŁA
`redirect.sh on` (DNAT 47.97.71.82:8882/8885 → 10.42.0.1) + `tools/fakesig.py --ip 10.42.0.1` + restart zasilania kamery:
- rejestracja 0x0001 → nasze 0x8000 (relay = 10.42.0.1:10000) → 0x8005 token → 0x8301 `13 00 00` → kamera ack 0x1301 i po ~1 s RTP na 10.42.0.1:10000
- ~8 fps, ~17 KB/klatkę JPEG 640x480, audio PCMU ~16 pkt/s; token NIE jest weryfikowany (inna wartość działa), ale sama ramka 0x8005 jest wymagana: bez niej kamera się rejestruje i nie wysyła obrazu (test W12, 2026-12-08)
- kamera wysyła 0x0021 co ~1 s podczas strumienia (statystyki/keepalive?), odpowiadamy 0x8001 — działa
- kamera otwiera też TCP :8885 i rejestruje się tam (wystarcza ack 0x8001)
- NIEsprawdzone: czy wystarczy bez 0x8005 / bez 0x8002 keepalive; co robią 0x0004 `01 00 03 00 0x`; sterowanie PTZ/IR/światłem

## Sesja proxy (11:32–11:45) — ustalenia
- gps555 ma kilka serwerów sygnalizacji (47.97.71.82, 47.110.77.193) → przekierowanie musi łapać KAŻDY daddr na 8882/8885 (poprawione w redirect.sh, proxy używa SO_ORIGINAL_DST)
- 0x0021 cam→srv, odpowiedź 0x8021 + u32be **czas uniksowy** (synchronizacja zegara) — fakesig odpowiadał 0x8001, do poprawy
- 0x0004 cam→srv = stan przełączników: `count u8 | (id u16be, value u16be)×count`; pełny przy połączeniu, potem pojedyncze zmiany (id 03 = strumień 2=start,0=stop,3=P2P?)
- 0x0005 cam→srv (np. `0400010004…36…`) — nieznane
- 0x8004 srv→cam: token + `00 03` przy stopie
- Relay = **ZLMediaKit**, kamera → RTP UDP :10000, telefon ← RTSP `rtsp://<relay>:554/rtp/<SSRC hex>`; `02 2a` w 0x8000 = port RTSP 554
- Od 11:38 relay nie rejestruje strumienia (DESCRIBE bez odpowiedzi), także bez proxy — prawdopodobnie zawieszona sesja po naszym przekazywaniu RTP z innego źródła. Czekamy na wygaśnięcie.
- Audio w strumieniu = cisza (peak stały −32 dB) → prawdopodobnie mikrofon włącza osobna komenda

## Sesja z lokalnym relayem (12:06–12:11) — podgląd w Z-IOT CAM DZIAŁA przez nas, komendy nagrane
Ich relay NIGDY nie działał u nas (DESCRIBE bez odpowiedzi od pierwszej sesji 11:19) → `sigproxy.py --local-relay` + `rtsprelay.py`
(DNAT telefon :554 → laptop :8554; relay w 0x8000 podmieniony na nas). Log: pcap/sigproxy.jsonl.

### Sterowanie = srv→cam cmd 0x8301, payload `<op u8> <arg len u16be> <arg>` (np. `07 0001 31`)
| op | znaczenie | ack |
|---|---|---|
| 13 / 14 | start / stop strumienia (stan id 03 = 2/0) | 1301 |
| 0e 0f 10 11 | PTZ góra/dół/lewo/prawo (kolejność kliknięć w apce + replay) | brak |
| 12 | PTZ stop (po każdym ruchu) | brak |
| 0b, 0d | ruch PTZ (skos?), zweryfikowane replayem | brak |
| 0a | ? (koło interkomu) | 1301 |
| 07 + '1'/'0' | **tryb nocny/IR** → stan id 05 | 1301 + 0004 |
| 08 + '1'/'0' | flip pionowy (tylko zapamiętany, obraz bez zmian) → id 06 | 1301 + 0004 |
| 09 + '1'/'0' | flip poziomy (tylko zapamiętany) → id 07 | 1301 + 0004 |
| 15 + '1'/'0' | **światło żarówki** → stan id 08 | 1301 + 0004 |
| 16 + '0'/'1'/'2' | „FHD/HD/SD” = tylko jakość JPEG, zawsze 640x480 → id 0a | 1301 + 0004 |
Ack kamery 0x1301: `<ack seq u16> <op> 01 30`.
Stan: 0x0004 `count u8 | (id u16be, value u16be)×count` — pełny przy połączeniu, potem jeden wpis po każdej zmianie.

### Interkom (telefon → kamera)
srv→cam cmd **0x8500 na TCP :8885**, payload (333 B) = `08` + pakiet RTP (`80 88`: marker, **PT 8 = G.711 A-law**, seq od 1, SSRC 0x00bc614e) + 320 próbek (40 ms @ 8 kHz).

## Dalej
- Nagrać parowanie w PCAPdroid (filtr na tę aplikację) → co idzie na 192.168.1.1:8266 / 7070
- W razie potrzeby: statyczna analiza Darta (blutter) wokół `apSendCmd`

## Replay z własnego serwera (12:16–12:25) — wszystko zweryfikowane
Pełne zestawienie: **PROTOCOL.md**. Uwaga: zły format arg (bez pola długości) kamera potwierdza, ale zapisuje śmieci (id 0a dostało 98/102/184/115 — przywrócone do 2).

## Pełny cykl bez chińskiej aplikacji (12:27) — DZIAŁA
Reset → laptop na ZIOTA_ → `tools/setwifi.py --ssid OCC-lab --server 10.42.0.1:8882 --iface wlo1` (hasło ze stdin) → kamera w OCC-lab po 6 s, rejestracja bezpośrednio u nas, strumień + sterowanie OK. Adres IP w polu serwera działa.

## Podgląd na żywo w aplikacji, test na W12 (2026-12-08) — DZIAŁA
Telefon jako serwer kamery (opcja „Ten telefon”), bez laptopa w ścieżce danych i bez chmury: obraz ~9 kl/s, PTZ (przyciski i przesuwanie), Noc, Światło, dźwięk z kamery, mówienie, obrót telefonu, wyjście i powrót, utrata zasilania → „Kamera się nie zgłasza” po 20 s → „Czekaj dalej” → obraz wraca.
- **Hotspot laptopa (mt7921e) nie przekazuje ramek między klientami**: kamera wysyłała 132× ARP „kto ma 10.42.0.136” bez odpowiedzi, telefon nie pingował kamery. Na zwykłym routerze tego nie ma. Obejście w labie (do restartu): `sysctl net.ipv4.ip_forward=1 net.ipv4.conf.wlo1.proxy_arp=1 net.ipv4.conf.wlo1.proxy_arp_pvlan=1 net.ipv4.conf.{wlo1,all}.send_redirects=0`.
- **Surowy obraz jest odbity w pionie** względem silnika PTZ: chińska aplikacja odwraca go po stronie klienta, a op 08/09 tylko zapamiętują flagę (id 06/07). Aplikacja: przy id 06 = 0 pokazuje obraz odbity w pionie; włączony flip pokazuje surowy obraz i zamienia góra/dół; id 07 odbija w poziomie i zamienia lewo/prawo.
- **Głośnik kamery jest cichy**: mowa z telefonu ×6 (tanh) domyślnie, do wyboru na kamerę: Bez/Małe/Średnie/Duże = ×1/×3/×6/×10.
