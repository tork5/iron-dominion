"""Original quiet non-verbal cues. A voiced exciter with moving vowel formants."""
from pathlib import Path
import numpy as np
import soundfile as sf

RATE = 32000
out = Path("src/main/resources/assets/iron_dominion/sounds")
out.mkdir(parents=True, exist_ok=True)
rng = np.random.default_rng(90743)
for cue, length, notes, form in (
        ("hello", .39, (128, 150, 178, 160), (350, 1100, 1990)),
        ("thanks", .36, (159, 184, 145, 127), (360, 1350, 2110)),
        ("fear", .28, (148, 230, 215, 187), (570, 1220, 2250))):
    for index, ratio in enumerate((.92, 1.04, 1.23)):
        t = np.arange(int(length * (1.04-index*.04) * RATE)) / RATE
        x = t / t[-1]
        f0 = ratio * np.interp(x, (0, .35, .59, 1), notes)
        phase = np.cumsum(f0 + 1.7*np.sin(t*32)) * 2*np.pi / RATE
        y = np.zeros_like(t)
        for h in range(1, 21):
            gain = .17 + sum(a*np.exp(-((f0*h - fc*(.9+.15*x)*ratio**.55)/bw)**2)
                            for a, fc, bw in zip((1, .84, .6), form, (110, 150, 200)))
            y += np.sin(h*phase) * gain / (h**1.25)
        breath = np.convolve(rng.normal(size=len(t)), np.ones(8)/8, "same")
        y += breath*(.076 if cue=="fear" else .019)
        y *= np.sin(np.pi*x)**1.43 * np.exp(-x)
        if cue == "thanks":
            y *= 1 - .86*np.exp(-((x-.48)/.074)**2)
        y = .43*y/np.max(np.abs(y))
        path = out / (cue+str(index)+".ogg")
        sf.write(path,y,RATE,format="OGG",subtype="VORBIS")
        z, rate = sf.read(path)
        assert np.isfinite(z).all() and rate==RATE and np.max(np.abs(z))<.55 and .2<len(z)/RATE<.5
        print(path.name, round(len(z)/rate,2), round(np.std(z),3))
