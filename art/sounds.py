"""Synthesize the original mono game effects with numpy and soundfile. No source samples."""
from pathlib import Path
import numpy as np
import soundfile as sf

RATE = 32000
ROOT = Path("src/main/resources/assets/iron_dominion/sounds")
ROOT.mkdir(parents=True, exist_ok=True)
rng = np.random.default_rng(74672)
tau = 2*np.pi

def time(length):
    return np.arange(int(length*RATE))/RATE

def noise(t, center, width):
    hz = np.fft.rfftfreq(len(t), 1/RATE)
    a = rng.standard_normal(len(hz)) + 1j*rng.standard_normal(len(hz))
    a *= np.exp(-0.5*((hz-center)/width)**2) * np.minimum(1, hz/55)
    data = np.fft.irfft(a, n=len(t))
    return data / np.std(data)

def write(name, signal, loop=False):
    if not loop:
        signal[:42] *= np.linspace(0,1,42)
        signal[-1200:] *= np.linspace(1,0,1200)
    signal -= signal.mean()
    signal = np.tanh(signal)
    signal *= .78 / np.max(np.abs(signal))
    path = ROOT / (name+".ogg")
    sf.write(path, signal, RATE, format="OGG", subtype="VORBIS")
    check, rate = sf.read(path)
    assert rate == RATE and np.isfinite(check).all() and np.max(np.abs(check)) < .99
    if loop:
        assert abs(check[-1]-check[0]) < .24
    print(name, len(check)/rate, "s, rms", round(float(np.std(check)),3))

# Both loops comprise whole cycles. The low layer survives distance attenuation,
# while the lighter mechanical overtones give a sense of motion close up.
t = time(2)
beats = tau*12*t + .15*np.sin(tau*2*t)
thump = (.5+.5*np.cos(beats))**5
air = (.072+.16*thump)*noise(t,230,210) + .026*noise(t,1250,560)
blades = .26*np.sin(beats*5+.42*np.sin(beats))+.18*np.sin(beats*9+.27*np.sin(beats*2))
turbine = .044*np.sin(tau*508*t+.3*np.sin(tau*4*t))+.025*np.sin(tau*997*t)
write("rotor", (air+blades*(.43+.75*thump)+turbine)*.8, True)

p = tau*24*t+.3*np.sin(tau*3*t)
pulses = (.5+.5*np.cos(p))**4
motor = .26*np.sin(2*p)+.14*np.sin(4*p+.56)+.1*np.sin(7*p+.3)+.08*np.sin(9*p)
tread = (.1+.9*(.5+.5*np.cos(tau*7*t))**10)*.061*noise(t,1650,780)
write("engine", motor*(.65+.65*pulses)+.097*noise(t,190,126)+tread, True)

def burst(length,heavy):
    t = time(length)
    bass = np.sin(tau*(53*t+3.1*(1-np.exp(-53*t))))*np.exp(-t*(6 if heavy else 31))
    punch = noise(t,185 if heavy else 540,168 if heavy else 325)
    snap = noise(t,2220,1440)
    body = bass*(.83 if heavy else .45)+punch*.67*np.exp((-8 if heavy else -30)*t)
    body += snap*.9*np.exp(-78*t)
    body += noise(t,640,440)*.21*np.exp((-6 if heavy else -15)*t)
    for lag,gain in ((.043,.21),(.086,.08),(.127,.06)):
        n = int(lag*RATE)
        body[n:] += body[:-n].copy()*gain
    if not heavy:
        body += .08*np.exp(-((t-.138)/.009)**2)*noise(t,3100,1090)
        body += .05*np.exp(-((t-.181)/.006)**2)*noise(t,2320,843)
    return body

write("iskra", burst(.48,False))
write("impact", burst(1.34,True))

