#!/usr/bin/env python3
"""Synthesizes 5 crisp, copyright-free car-identifiable WAV ringtones for ParkPing."""

import math
import os
import struct
import wave

SAMPLE_RATE = 44100
OUT_DIR = os.path.join(os.path.dirname(os.path.dirname(__file__)), "app", "src", "main", "res", "raw")


def write_wav(filename: str, samples: list[float]) -> None:
    os.makedirs(OUT_DIR, exist_ok=True)
    path = os.path.join(OUT_DIR, filename)
    peak = max((abs(s) for s in samples), default=1.0)
    scale = 0.88 / peak if peak > 0 else 1.0
    pcm = bytearray()
    for s in samples:
        v = max(-1.0, min(1.0, s * scale))
        pcm += struct.pack("<h", int(v * 32767.0))
    with wave.open(path, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        wf.writeframes(bytes(pcm))
    print(f"Wrote {filename}: {len(samples) / SAMPLE_RATE:.2f}s ({os.path.getsize(path)} bytes)")


def envelope(i: int, total: int, attack_ms: float = 12.0, release_ms: float = 25.0) -> float:
    att = max(1, int(SAMPLE_RATE * attack_ms / 1000.0))
    rel = max(1, int(SAMPLE_RATE * release_ms / 1000.0))
    if i < att:
        return 0.5 * (1.0 - math.cos(math.pi * i / att))
    if i > total - rel:
        rem = max(0, total - i)
        return 0.5 * (1.0 - math.cos(math.pi * rem / rel))
    return 1.0


def silence(ms: float) -> list[float]:
    return [0.0] * int(SAMPLE_RATE * ms / 1000.0)


def tone_car_horn() -> list[float]:
    """Friendly soft double car horn beep (classic major-third dual tone)."""
    def beep(dur_ms: float) -> list[float]:
        n = int(SAMPLE_RATE * dur_ms / 1000.0)
        out = []
        freqs = (415.30, 523.25)  # G#4 + C5 (warm car horn interval)
        for i in range(n):
            t = i / SAMPLE_RATE
            val = 0.0
            for f in freqs:
                # Warm brassy harmonic mix (rolled off to sound friendly, not harsh)
                val += (
                    0.52 * math.sin(2 * math.pi * f * t)
                    + 0.28 * math.sin(2 * math.pi * 2 * f * t)
                    + 0.14 * math.sin(2 * math.pi * 3 * f * t)
                    + 0.06 * math.sin(2 * math.pi * 4 * f * t)
                )
            # Soft saturation for horn warmth
            val = math.tanh(val * 1.15)
            out.append(val * envelope(i, n, attack_ms=18.0, release_ms=32.0))
        return out

    return beep(190) + silence(120) + beep(240) + silence(950)


def tone_parking_sensor() -> list[float]:
    """Progressive parking radar beep-beep chime accelerating smoothly."""
    def radar_beep(dur_ms: float, freq: float = 1860.0) -> list[float]:
        n = int(SAMPLE_RATE * dur_ms / 1000.0)
        out = []
        for i in range(n):
            t = i / SAMPLE_RATE
            sig = 0.80 * math.sin(2 * math.pi * freq * t) + 0.20 * math.sin(2 * math.pi * (freq * 2) * t)
            out.append(sig * envelope(i, n, attack_ms=6.0, release_ms=18.0))
        return out

    out: list[float] = []
    # Accelerating cadence like reverse parking sensors
    for dur, gap, f in [
        (95, 220, 1780.0),
        (90, 170, 1820.0),
        (85, 130, 1860.0),
        (80, 95, 1920.0),
        (75, 70, 1980.0),
        (75, 65, 2040.0),
    ]:
        out += radar_beep(dur, f) + silence(gap)
    out += silence(520)
    return out


def tone_car_lock() -> list[float]:
    """Crisp double chirp key-fob lock/unlock sound."""
    def chirp(start_f: float, end_f: float, dur_ms: float) -> list[float]:
        n = int(SAMPLE_RATE * dur_ms / 1000.0)
        phase = 0.0
        out = []
        for i in range(n):
            frac = i / max(1, n - 1)
            f = start_f + (end_f - start_f) * (frac ** 0.8)
            phase += 2.0 * math.pi * f / SAMPLE_RATE
            sig = 0.78 * math.sin(phase) + 0.22 * math.sin(2.0 * phase)
            out.append(sig * envelope(i, n, attack_ms=5.0, release_ms=16.0))
        return out

    return chirp(2050.0, 2750.0, 65) + silence(75) + chirp(2150.0, 2950.0, 75) + silence(980)


def tone_modern_chime() -> list[float]:
    """Warm modern EV / cabin two-tone chime (E5 -> A5)."""
    def bell_note(freq: float, dur_ms: float) -> list[float]:
        n = int(SAMPLE_RATE * dur_ms / 1000.0)
        out = []
        for i in range(n):
            t = i / SAMPLE_RATE
            decay = math.exp(-t * 4.2)
            # Soft glass/marimba overtones
            sig = (
                0.70 * math.sin(2 * math.pi * freq * t)
                + 0.20 * math.sin(2 * math.pi * (freq * 2.0) * t) * math.exp(-t * 6.0)
                + 0.10 * math.sin(2 * math.pi * (freq * 3.0) * t) * math.exp(-t * 9.0)
            )
            out.append(sig * decay * envelope(i, n, attack_ms=10.0, release_ms=40.0))
        return out

    first = bell_note(659.25, 620)  # E5
    second = bell_note(880.00, 900)  # A5
    # Overlap second note smoothly at 220ms
    offset = int(SAMPLE_RATE * 0.22)
    total = max(len(first), offset + len(second))
    mixed = [0.0] * total
    for i, s in enumerate(first):
        mixed[i] += s * 0.85
    for i, s in enumerate(second):
        mixed[offset + i] += s * 0.95
    return mixed + silence(600)


def tone_hazard_urgent() -> list[float]:
    """Distinct pulsing alert for Towing / Emergency."""
    def pulse(f1: float, f2: float, dur_ms: float) -> list[float]:
        n = int(SAMPLE_RATE * dur_ms / 1000.0)
        out = []
        for i in range(n):
            t = i / SAMPLE_RATE
            # Crisp alternating dual-tone urgency
            sig = (
                0.55 * math.sin(2 * math.pi * f1 * t)
                + 0.30 * math.sin(2 * math.pi * f2 * t)
                + 0.15 * math.sin(2 * math.pi * (f1 * 2) * t)
            )
            out.append(math.tanh(sig * 1.1) * envelope(i, n, attack_ms=7.0, release_ms=14.0))
        return out

    burst = (
        pulse(880.0, 1174.66, 110) + silence(55)
        + pulse(1046.50, 1396.91, 110) + silence(55)
        + pulse(880.0, 1174.66, 130)
    )
    return burst + silence(260) + burst + silence(520)


if __name__ == "__main__":
    write_wav("tone_car_horn.wav", tone_car_horn())
    write_wav("tone_parking_sensor.wav", tone_parking_sensor())
    write_wav("tone_car_lock.wav", tone_car_lock())
    write_wav("tone_modern_chime.wav", tone_modern_chime())
    write_wav("tone_hazard_urgent.wav", tone_hazard_urgent())
