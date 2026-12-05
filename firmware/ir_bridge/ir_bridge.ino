/*
  IR Bridge for Arduino Uno  (protocol v1)
  =======================================
  Turns the Uno into a general-purpose IR "dongle" controlled over USB.
  All IR codes live in the app / hub page, not in this sketch, so you
  never need to re-upload it to add buttons or remotes.

  What it does
    - Sends any IR code: NEC (Roku, your soundbar), Samsung, Sony, RC5/RC6,
      LG, JVC, Panasonic, Sharp, Denon ... or a raw timing list.
    - Holds like a real remote: one full frame on press, then the protocol's
      repeat signal until release (NEC: 110 ms "still held" frames).
    - Learns: in learn mode it reports every code the IR receiver hears.

  Library: "IRremote" by shirriff, z3t0, ArminJo (v4.x) via Library Manager.

  Wiring
    IR send:    Build B transistor circuit, driven from pin 3 (fixed by the library)
    IR receive: receiver module  signal -> pin 2,  + -> 5V,  - -> GND

  Serial: 115200 baud, one command per line (newline-terminated).
  Numbers can be decimal or hex (0x..). Separators: spaces or commas.

    T <proto> <addr> <cmd> [bits]  Tap: send once (use this in the Serial Monitor)
                                   e.g.  T NEC 0xC7EA 0x99
    P <proto> <addr> <cmd> [bits]  Press and hold (hub/app use this)
    X <kHz> <t1> <t2> ...          Tap a raw code (mark/space times in microseconds)
    W <kHz> <t1> <t2> ...          Press and hold a raw code
    U                              Release the held button
    ~                              "Still holding" heartbeat (send every ~100 ms)
    L 1  /  L 0                    Learn mode on / off
    ?                              Status

  Replies (one per line)
    READY IRBRIDGE 1              after reset
    STATUS LEARN <0|1>            reply to ?
    TX <proto> <addr> <cmd> <bits>   a code was sent
    TXRAW <kHz> <count>           a raw code was sent
    RX <proto> <addr> <cmd> <bits>   learn mode: a known code was received
    RXRAW 38 <t1>,<t2>,...        learn mode: unknown format, raw timings in us
    LEARN <0|1>                   learn mode changed
    ERR <reason>

  Safety: while holding, if no "~" or "U" arrives for 350 ms (page closed,
  cable pulled) the hold ends by itself.
*/

#define RAW_BUFFER_LENGTH 200      // receive buffer: room for long remote codes
#define IR_RECEIVE_PIN 2
#define IR_SEND_PIN 3
#include <IRremote.hpp>

const unsigned long HOLD_TIMEOUT = 350;   // ms without heartbeat before auto-release
const unsigned long LEARN_GUARD  = 250;   // ms after sending during which received codes are ignored
const uint8_t MAX_RAW = 180;              // max raw timings that can be sent

// ---------------------------------------------------------------- state
enum HoldKind : uint8_t { HOLD_NONE, HOLD_PROTO, HOLD_RAW };
HoldKind holdKind = HOLD_NONE;
IRData holdData;
unsigned long lastFrame = 0, lastHeard = 0, repeatPeriod = 110;

uint16_t rawSend[MAX_RAW];
uint8_t rawCount = 0;
uint8_t rawKHz = 38;
bool rawOverflow = false;

bool learning = false;
unsigned long lastSendEnd = 0;

// line parser (streams, so long raw lines never need a big buffer)
char tok[16];
uint8_t tokLen = 0, tokIndex = 0;
bool tokTooLong = false;
char cmd = 0;
char protoName[16];
uint32_t nums[4];
uint8_t numCount = 0;

// ---------------------------------------------------------------- protocols
// Protocols this sketch can send from address/command (others are handled as raw).
const decode_type_t SENDABLE[] = {
  NEC, NEC2, ONKYO, APPLE, SAMSUNG, SAMSUNG48, SAMSUNGLG, SONY, PANASONIC,
  KASEIKYO_JVC, KASEIKYO_DENON, KASEIKYO_SHARP, KASEIKYO_MITSUBISHI,
  DENON, SHARP, LG, JVC, RC5, RC6
};
const uint8_t NUM_SENDABLE = sizeof(SENDABLE) / sizeof(SENDABLE[0]);

bool isSendable(decode_type_t p) {
  for (uint8_t i = 0; i < NUM_SENDABLE; i++) if (SENDABLE[i] == p) return true;
  return false;
}

bool findProtocol(const char *name, decode_type_t *out) {
  for (uint8_t i = 0; i < NUM_SENDABLE; i++) {
    if (strcasecmp_P(name, (PGM_P) getProtocolString(SENDABLE[i])) == 0) {
      *out = SENDABLE[i];
      return true;
    }
  }
  return false;
}

unsigned long periodFor(decode_type_t p) {
  if (p == SONY) return 45;
  if (p == RC5) return 114;
  if (p == RC6) return 107;
  return 110;
}

void printHex(uint16_t v) {
  Serial.print(F("0x"));
  Serial.print(v, HEX);
}

void printCode(const __FlashStringHelper *prefix, const IRData &d) {
  Serial.print(prefix);
  Serial.print(getProtocolString(d.protocol));
  Serial.print(' ');
  printHex(d.address);
  Serial.print(' ');
  printHex(d.command);
  Serial.print(' ');
  Serial.println(d.numberOfBits);
}

// ---------------------------------------------------------------- sending
void afterSend() {
  lastSendEnd = millis();
  if (learning) IrReceiver.restartAfterSend();
}

void sendFirstFrame() {
  // Sony devices expect a code at least 3 times before acting on it
  IrSender.write(&holdData, holdData.protocol == SONY ? 2 : 0);
  afterSend();
}

void sendRepeatFrame() {
  switch (holdData.protocol) {
    case NEC:
    case APPLE:
      IrSender.sendNECRepeat();                     // short "still held" frame
      break;
    case RC5:                                       // same toggle bit = same press
      IrSender.sendRC5(holdData.address, holdData.command, 0, false);
      break;
    case RC6:
      IrSender.sendRC6(holdData.address, holdData.command, 0, false);
      break;
    default:
      IrSender.write(&holdData, 0);                 // full frame again
  }
  afterSend();
}

void sendRaw() {
  IrSender.sendRaw(rawSend, rawCount, rawKHz);
  afterSend();
}

unsigned long rawPeriod() {
  unsigned long us = 0;
  for (uint8_t i = 0; i < rawCount; i++) us += rawSend[i];
  unsigned long ms = us / 1000 + 40;   // frame length + a gap, like a real remote
  return ms < 100 ? 100 : ms;
}

void endHold() {
  holdKind = HOLD_NONE;
  digitalWrite(LED_BUILTIN, LOW);
}

// ---------------------------------------------------------------- commands
void cmdSendProto(bool hold) {
  decode_type_t p;
  if (!findProtocol(protoName, &p)) { Serial.print(F("ERR UNKNOWN_PROTOCOL ")); Serial.println(protoName); return; }
  if (numCount < 2) { Serial.println(F("ERR NEED_ADDR_CMD")); return; }

  memset(&holdData, 0, sizeof(holdData));
  holdData.protocol = p;
  holdData.address = nums[0];
  holdData.command = nums[1];
  holdData.numberOfBits = numCount >= 3 ? nums[2] : 0;
  if (p == SONY && holdData.numberOfBits == 0) holdData.numberOfBits = 12;

  unsigned long start = millis();               // repeats are timed from frame start
  digitalWrite(LED_BUILTIN, HIGH);
  sendFirstFrame();
  printCode(F("TX "), holdData);

  if (hold) {
    holdKind = HOLD_PROTO;
    repeatPeriod = periodFor(p);
    lastFrame = start;
    lastHeard = millis();
  } else {
    endHold();
  }
}

void cmdSendRaw(bool hold) {
  if (rawOverflow) { Serial.println(F("ERR RAW_TOO_LONG")); rawCount = 0; return; }
  if (rawCount < 2) { Serial.println(F("ERR RAW_TOO_SHORT")); return; }

  unsigned long start = millis();
  digitalWrite(LED_BUILTIN, HIGH);
  sendRaw();
  Serial.print(F("TXRAW "));
  Serial.print(rawKHz);
  Serial.print(' ');
  Serial.println(rawCount);

  if (hold) {
    holdKind = HOLD_RAW;
    repeatPeriod = rawPeriod();
    lastFrame = start;
    lastHeard = millis();
  } else {
    endHold();
  }
}

void setLearning(bool on) {
  if (on && !learning) {
    IrReceiver.begin(IR_RECEIVE_PIN, ENABLE_LED_FEEDBACK);
  } else if (!on && learning) {
    IrReceiver.stop();
  }
  learning = on;
  Serial.print(F("LEARN "));
  Serial.println(learning ? 1 : 0);
}

void runCommand() {
  if (tokTooLong) { Serial.println(F("ERR TOKEN_TOO_LONG")); return; }
  switch (cmd) {
    case 0:   break;                                   // empty line
    case 'P': cmdSendProto(true);  break;
    case 'T': cmdSendProto(false); break;
    case 'W': cmdSendRaw(true);    break;
    case 'X': cmdSendRaw(false);   break;
    case 'U': endHold();           break;
    case '~': lastHeard = millis(); break;
    case 'L': setLearning(numCount > 0 && nums[0] != 0); break;
    case '?': Serial.print(F("STATUS LEARN ")); Serial.println(learning ? 1 : 0); break;
    default:  Serial.print(F("ERR UNKNOWN_COMMAND ")); Serial.println(cmd);
  }
}

// ---------------------------------------------------------------- parser
void resetParser() {
  tokLen = tokIndex = numCount = 0;
  tokTooLong = false;
  cmd = 0;
  protoName[0] = 0;
}

void endToken() {
  if (tokLen == 0) return;
  tok[tokLen] = 0;

  if (tokIndex == 0) {
    cmd = toupper(tok[0]);
    if (cmd == 'P' || cmd == 'T' || cmd == 'W' || cmd == 'X') endHold();  // newest press wins
    if (cmd == 'W' || cmd == 'X') { rawCount = 0; rawOverflow = false; rawKHz = 38; }
  } else if ((cmd == 'P' || cmd == 'T') && tokIndex == 1) {
    strncpy(protoName, tok, sizeof(protoName) - 1);
    protoName[sizeof(protoName) - 1] = 0;
  } else if (cmd == 'W' || cmd == 'X') {
    uint32_t v = strtoul(tok, NULL, 0);
    if (tokIndex == 1) rawKHz = (v >= 20 && v <= 60) ? v : 38;
    else if (rawCount < MAX_RAW) rawSend[rawCount++] = v > 65000UL ? 65000U : v;
    else rawOverflow = true;
  } else if (numCount < 4) {
    nums[numCount++] = strtoul(tok, NULL, 0);
  }
  tokIndex++;
  tokLen = 0;
}

void handleChar(char c) {
  if (c == '\r') return;
  if (c == '\n') { endToken(); runCommand(); resetParser(); return; }
  if (c == ' ' || c == ',' || c == '\t') { endToken(); return; }
  if (tokLen < sizeof(tok) - 1) tok[tokLen++] = c;
  else tokTooLong = true;
}

// ---------------------------------------------------------------- learning
void reportReceived() {
  IRData &d = IrReceiver.decodedIRData;
  bool ignore = (d.flags & IRDATA_FLAGS_IS_REPEAT)              // held-button repeats
             || (millis() - lastSendEnd < LEARN_GUARD);         // our own LED
  if (!ignore) {
    if (d.flags & IRDATA_FLAGS_WAS_OVERFLOW) {
      Serial.println(F("ERR RX_TOO_LONG"));
    } else if (isSendable(d.protocol)) {
      printCode(F("RX "), d);
    } else if (IrReceiver.irparams.rawlen > 8) {               // unknown format: raw timings
      Serial.print(F("RXRAW 38 "));
      for (IRRawlenType i = 1; i < IrReceiver.irparams.rawlen; i++) {
        long us = (long) IrReceiver.irparams.rawbuf[i] * MICROS_PER_TICK;
        us += (i & 1) ? -MARK_EXCESS_MICROS : MARK_EXCESS_MICROS;  // odd = mark, even = space
        if (us < 1) us = 1;
        if (i > 1) Serial.print(',');
        Serial.print(us);
      }
      Serial.println();
    }
  }
  IrReceiver.resume();
}

// ---------------------------------------------------------------- main
void setup() {
  Serial.begin(115200);
  pinMode(LED_BUILTIN, OUTPUT);
  IrSender.begin();
  resetParser();
  Serial.println(F("READY IRBRIDGE 1"));
}

void loop() {
  while (Serial.available()) handleChar(Serial.read());

  if (holdKind != HOLD_NONE) {
    unsigned long now = millis();
    if (now - lastHeard > HOLD_TIMEOUT) {
      endHold();
    } else if (now - lastFrame >= repeatPeriod) {
      lastFrame += repeatPeriod;
      if (now - lastFrame >= repeatPeriod) lastFrame = now;   // fell behind: resync
      if (holdKind == HOLD_PROTO) sendRepeatFrame();
      else sendRaw();
    }
  }

  if (learning && IrReceiver.decode()) reportReceived();
}
