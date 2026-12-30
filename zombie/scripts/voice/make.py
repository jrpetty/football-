"""Gives every line in lines.json a voice.   python make.py lines.json <kokoro dir> <cache dir> <out dir> [threads]

Speech: Kokoro v1.0 (open weights, Apache 2.0) through kokoro-onnx. Then what a microphone would have heard: a shout is
faster, higher and harder; a low voice is slower, duller and quieter; a radio is a narrow band with grit in it. Each voice
is packed into one file of Ogg Vorbis pieces with an index, so that the game loads a line and not a folder of thousands.
"""
import sys, json, hashlib, io, os, re, struct
import numpy as np, soundfile as sf, onnxruntime as rt
from scipy.signal import butter, sosfilt, resample_poly
from kokoro_onnx import Kokoro

LINES, DL, CACHE, OUT = sys.argv[1:5]; TH = int(sys.argv[5]) if len(sys.argv) > 5 else 2; PACK = os.environ.get('PACK') == '1'          # PACK=1: only put together what has been made
os.makedirs(CACHE, exist_ok=True); os.makedirs(OUT, exist_ok=True); SR = 24000
o = rt.SessionOptions(); o.intra_op_num_threads = TH; o.inter_op_num_threads = 1
K = Kokoro.from_session(rt.InferenceSession(DL + '/kokoro-v1.0.onnx', o, providers=['CPUExecutionProvider']), DL + '/voices-v1.0.bin')
mix = lambda **w: sum(K.get_voice_style(v) * k for v, k in w.items())
# four men, four women; the last of each older
CAST = {'m0': (mix(am_michael=1), 'en-us', 1.0), 'm1': (mix(am_fenrir=1), 'en-us', 1.0), 'm2': (mix(am_puck=.65, am_liam=.35), 'en-us', 1.02), 'm3': (mix(bm_fable=.5, am_onyx=.5), 'en-gb', .93),
        'f0': (mix(af_heart=1), 'en-us', 1.0), 'f1': (mix(af_bella=.75, af_nova=.25), 'en-us', 1.02), 'f2': (mix(af_kore=.6, af_sarah=.4), 'en-us', 1.0), 'f3': (mix(bf_emma=.7, bf_isabella=.3), 'en-gb', .93)}


def band(x, lo, hi, n=4):
    if lo: x = sosfilt(butter(n, lo, 'highpass', fs=SR, output='sos'), x)
    if hi: x = sosfilt(butter(n, hi, 'lowpass', fs=SR, output='sos'), x)
    return x


def level(x, rms):
    """loudness of the loud part of it, not of the pauses"""
    f = np.sqrt(np.convolve(x * x, np.ones(1200) / 1200, 'same')); g = rms / max(1e-5, np.percentile(f, 85)); x = x * g
    return np.tanh(x / .92) * .92


def shape(x, style):
    if style == 'shout':
        x = resample_poly(x, 100, 106); x = x + .9 * band(x, 1500, 4500, 2); x = np.tanh(level(x, .22) * 2.4) * .62; return level(x, .26)
    if style == 'soft': return level(x - .45 * band(x, 2600, None, 2), .075)
    if style == 'machine':
        t = np.arange(len(x)) / SR; x = .62 * x + .38 * x * np.sign(np.sin(2 * np.pi * 92 * t)); return level(band(np.tanh(level(x, .2) * 2), 320, 3100), .15)
    if style in ('ham', 'cb'):
        x = np.tanh(level(x, .2) * (2.4 if style == 'ham' else 4)); x = band(x, 380, 2700); n = band(np.random.default_rng(len(x)).normal(0, 1, len(x)), 500, 3000)
        return level(x, .15) + n * (.006 if style == 'ham' else .012)
    if style == 'fm': return level(band(np.tanh(level(x, .22) * 1.6), 110, 7000, 2), .16)
    if style == 'tv': return level(band(np.tanh(level(x, .2) * 1.5), 190, 5200, 2), .15)
    return level(x, .13)


def trim(x):
    e = np.abs(x) > .008; i = np.flatnonzero(e)
    if not len(i): return x
    x = x[max(0, i[0] - 240):min(len(x), i[-1] + 1800)].copy(); n = min(len(x), 900); x[-n:] *= np.linspace(1, 0, n); x[:120] *= np.linspace(0, 1, 120); return x


def spoken(t):
    t = re.sub(r'^town:', '', t); t = re.sub(r'\([^)]*\)\s*', '', t).replace('“', '').replace('"', '').strip()
    t = t.lstrip('… ').replace('…', '... ').replace('Agh —', 'Ahh!').replace('Mm.', 'Hmm.').strip()
    return t.capitalize() if t.isupper() else re.sub(r'\b[A-Z]{2,}\b', lambda m: m.group(0).capitalize() if m.group(0) not in ('SOS', 'TV') else m.group(0), t)


def say(text, style, vname, voice, lang, speed):
    key = hashlib.sha1(('%s|%s|%s|4' % (vname, style, text)).encode()).hexdigest()[:20]; p = os.path.join(CACHE, key + '.ogg')
    if not os.path.exists(p):
        if PACK: return None
        k = speed * {'shout': 1.14, 'soft': .92, 'machine': .9}.get(style, 1.0)
        x, sr = K.create(spoken(text), voice=voice, speed=k, lang=lang); x = shape(trim(np.asarray(x, np.float64)), style)
        b = io.BytesIO(); sf.write(b, np.clip(x, -1, 1).astype(np.float32), SR, format='OGG', subtype='VORBIS', compression_level=.84); open(p + '.t', 'wb').write(b.getvalue()); os.replace(p + '.t', p)
    b = open(p, 'rb').read(); x, _ = sf.read(io.BytesIO(b)); return b, len(x) / SR, lips(x)


def lips(x):
    """how far the mouth is open, twenty times a second, one hex digit each"""
    n = SR // 20; x = np.pad(x, (0, -len(x) % n)).reshape(-1, n); e = np.sqrt((x * x).mean(1)); e = np.clip(e / max(1e-4, np.percentile(e, 92)), 0, 1) ** .7
    e = np.where(e < .16, 0, e); return ''.join('%x' % int(round(v * 15)) for v in e)


def pack(name, rows):
    off = 0; blobs = []; at = []
    for r in rows:
        if r is None: at.append([]); continue
        b, d, e = r; at.append([off, len(b), round(d, 2), e]); blobs.append(b); off += len(b)
    open(os.path.join(OUT, name + '.bin'), 'wb').write(b''.join(blobs)); return at


L = json.load(open(LINES)); people = list(L['people'].items()); air = list(L['air'].items())
index = {'lines': [t for t, _ in people], 'air': [t for t, _ in air], 'at': {}}
index['at']['air'] = pack('air', [say(t, fx, v, K.get_voice_style(v), 'en-gb' if v[0] == 'b' else 'en-us', {'bm_george': .92, 'am_puck': 1.05}.get(v, 1.0)) for t, (v, fx) in air]); print('air', flush=True)
for c, (v, lang, sp) in CAST.items():
    index['at'][c] = pack(c, [say(t, st, c, v, lang, sp) for t, st in people]); print(c, flush=True)
    json.dump(index, open(os.path.join(OUT, 'index.json'), 'w'), ensure_ascii=False, separators=(',', ':'))
