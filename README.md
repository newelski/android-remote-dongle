# IR Remote dongle

Control IR devices (Roku TV, soundbar, ...) from a PS5 controller, using an
Arduino Uno as a USB IR "dongle" plugged into an Android phone.

```
PS5 controller --Bluetooth--> phone app --USB-C OTG--> Uno + IR LED --> TV / soundbar
any IR remote --> IR receiver --> Uno --> phone app        (learning codes)
```

## Contents

| Path | What |
|---|---|
| `app/` | Android app (Kotlin, Jetpack Compose) |
| `firmware/ir_bridge/ir_bridge.ino` | Uno program: sends/learns IR codes on command over USB serial |
| `pc/IR Hub.html` | The same app as a web page for a Windows/Mac/Linux PC (Chrome or Edge) |
| `.github/workflows/build-apk.yml` | Builds the APK on every push and publishes it as a Release |

## Getting the app

Every push to `main` builds the app on GitHub (about 5 minutes). Open the
**Releases** page of this repository on the phone, download the newest
`IR-Remote-<n>.apk` and open it. The first time, allow your browser to
"install unknown apps". Later builds install over the previous one and keep
your remotes and mappings (the repo contains a fixed debug signing key for
that reason; it is not a secret).

## IR bridge serial protocol (115200 baud, one command per line)

| Command | Meaning |
|---|---|
| `T <proto> <addr> <cmd> [bits]` | Send once, e.g. `T NEC 0xC7EA 0x99` |
| `P <proto> <addr> <cmd> [bits]` | Press and hold (repeat signals until release) |
| `X <kHz> <t1>,<t2>,...` / `W ...` | Raw code: send once / hold |
| `U` | Release |
| `~` | Heartbeat while holding (send every ~100 ms; hold ends after 350 ms without one) |
| `L 1` / `L 0` | Learn mode on / off (reports `RX ...` or `RXRAW ...` lines) |
| `?` | Status |

Replies: `READY IRBRIDGE 1`, `TX ...`, `RX <proto> <addr> <cmd> <bits>`, `RXRAW 38 <timings>`, `LEARN <0|1>`, `ERR <reason>`.

## Hardware

Arduino Uno, IR LED driven by a PN2222 transistor from pin 3, IR receiver
module on pin 2 (5V shared through the breadboard + rail). The phone connects
with a USB-C OTG adapter and the Uno's USB cable.
