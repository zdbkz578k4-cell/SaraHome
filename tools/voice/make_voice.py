#!/usr/bin/env python3
"""The recorded words of the spoken turns (TurnVoice.java), for a box without a voice of its own in the home's language.

    make_voice.py VOICE_FOLDER EAR_FOLDER ar|en [NAME ...]     writes app/src/main/assets/voice/<lang>/<name>.ogg

Said by Supertonic 3 (its weights: BigScience Open RAIL-M, whose licensor claims no rights in what the model says and asks
that machine-made content is named as such: the home's «المصادر والرخص» does), run by sherpa-onnx (Apache 2.0). Each is
heard by Whisper (MIT) and said again, a few times at most, until it is understood as it is written.
VOICE_FOLDER: https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2
EAR_FOLDER: https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-turbo.tar.bz2
Needs: pip install sherpa-onnx numpy, and ffmpeg.
"""
import difflib
import os
import re
import subprocess
import sys

import numpy as np
import sherpa_onnx

SPEAKER, STEPS, SPEED, TAKES, THREADS = 1, 16, 0.92, 5, 2
FAR = {100: "مئة", 200: "مئتي", 300: "ثلاثمئة", 400: "أربعمئة", 600: "ستمئة", 800: "ثمانمئة"}
TURN = {"tl": ("انعطف يسارًا", "turn left"), "tr": ("انعطف يمينًا", "turn right"),
        "tsll": ("انعطف قليلًا لليسار", "bear left"), "tslr": ("انعطف قليلًا لليمين", "bear right"),
        "tshl": ("انعطف بحدة لليسار", "turn sharp left"), "tshr": ("انعطف بحدة لليمين", "turn sharp right"),
        "kl": ("ابقَ على اليسار", "keep left"), "kr": ("ابقَ على اليمين", "keep right"),
        "xl": ("اخرج يسارًا", "take the exit on the left"), "xr": ("اخرج يمينًا", "take the exit on the right"),
        "tu": ("استدر للخلف", "make a U-turn")}
NTH = [("الأول", "first"), ("الثاني", "second"), ("الثالث", "third"), ("الرابع", "fourth"), ("الخامس", "fifth"),
       ("السادس", "sixth"), ("السابع", "seventh")]

# The same words with their vowels marked, where the voice slips without them.
MARKED = {"now_xr": "اُخْرُجْ يَمينًا الآن.", "100_tshl": "بعد مائة متر، انعطف بحدة لليسار.", "200_tshl": "بعد مائتي متر، انعطف بحدة لليسار.",
          "200_kl": "بعد مِئَتَيْ مِتر، ابقَ على اليسار.", "200_xl": "بعد مِئَتَيْ مِتر، اُخْرُجْ يَسارًا.", "200_xr": "بعد مِئَتَيْ مِتر، اُخْرُجْ يَمينًا.",
          "200_tu": "بعد مِئَتَيْ مِتر، استدر للخلف.", "600_xl": "بعد ستمئة متر، اُخْرُجْ يَسارًا."}


def words(lang):
    """Each recording's name and what it says."""
    k = 0 if lang == "ar" else 1
    now = {n: w[k] + (" الآن", " now")[k] for n, w in TURN.items()}
    do = {n: w[k] for n, w in TURN.items()}
    now["round"] = do["round"] = ("ادخل الدوار", "enter the roundabout")[k]
    for i, n in enumerate(NTH):
        now[f"round{i + 1}"] = do[f"round{i + 1}"] = (f"عند الدوار، خذ المخرج {n[k]}", f"at the roundabout, take the {n[k]} exit")[k]
    out = {f"now_{n}": w for n, w in now.items()}
    for m, w in FAR.items():
        for n, d in do.items():
            out[f"{m}_{n}"] = (f"بعد {w} متر، {d}", f"in {m} metres, {d}")[k]
    out["there"] = ("وصلت إلى وجهتك", "you have arrived")[k]
    return {n: w[0].upper() + w[1:] + "." for n, w in out.items()}


def plain(s):
    """What was heard and what was written, in one spelling."""
    s = re.sub("[\u064b-\u0652\u0640.,،؟!?-]", "", s.lower())
    s = re.sub("[أإآ]", "ا", s).replace("ى", "ي").replace("ئ", "")
    for w, d in (("ثلاثماة|ثلاثمة|ثلاث ماة|ثلاثة ماة", "300"), ("اربعماة|اربعمة|اربع ماة", "400"), ("ستماة|ستمة|ست ماة", "600"),
                 ("ثمانماة|ثمانمة|ثمان ماة|ثمانية", "800"), ("ماتي|متي|متين|ماتين", "200"), ("ماة|مة", "100"), ("ابقي", "ابق"),
                 ("two hundred", "200"), ("three hundred", "300"), ("four hundred", "400"), ("six hundred", "600"), ("eight hundred", "800"),
                 ("one hundred|a hundred", "100"), ("meters", "metres"), ("1st", "first"), ("2nd", "second"), ("3rd", "third"),
                 ("4th", "fourth"), ("5th", "fifth"), ("6th", "sixth"), ("7th", "seventh"), ("u ?turn", "uturn")):
        s = re.sub(rf"\b(?:{w})\b", d, s)
    return re.sub(r"\s+", " ", s).strip()


def main():
    voice, ear, lang, only = sys.argv[1].rstrip("/") + "/", sys.argv[2].rstrip("/") + "/", sys.argv[3], sys.argv[4:]
    to = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../app/src/main/assets/voice", lang)
    os.makedirs(to, exist_ok=True)
    tts = sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(
        supertonic=sherpa_onnx.OfflineTtsSupertonicModelConfig(
            duration_predictor=voice + "duration_predictor.int8.onnx", text_encoder=voice + "text_encoder.int8.onnx",
            vector_estimator=voice + "vector_estimator.int8.onnx", vocoder=voice + "vocoder.int8.onnx", tts_json=voice + "tts.json",
            unicode_indexer=voice + "unicode_indexer.bin", voice_style=voice + "voice.bin"), num_threads=THREADS)))
    hear = sherpa_onnx.OfflineRecognizer.from_whisper(
        encoder=ear + "turbo-encoder.int8.onnx", decoder=ear + "turbo-decoder.int8.onnx", tokens=ear + "turbo-tokens.txt",
        language=lang, task="transcribe", num_threads=THREADS)
    for name, text in words(lang).items():
        if only and name not in only:
            continue
        text = MARKED.get(name, text) if lang == "ar" else text
        best = (-1, None, "")
        for take in range(1, TAKES + 1):
            g = sherpa_onnx.GenerationConfig()
            g.sid, g.num_steps, g.speed = SPEAKER, STEPS, SPEED
            g.extra["lang"] = lang
            a = tts.generate(text, g)
            s, rate = np.asarray(a.samples, dtype=np.float32), a.sample_rate
            loud, pad = np.flatnonzero(np.abs(s) > 0.012), int(0.05 * rate)  # the silence before and after the words goes
            s = s[max(0, loud[0] - pad):loud[-1] + 2 * pad]
            t = hear.create_stream()
            t.accept_waveform(rate, np.concatenate([np.zeros(rate // 2, np.float32), s, np.zeros(rate, np.float32)]))
            hear.decode_stream(t)
            got = t.result.text.strip()
            like = difflib.SequenceMatcher(None, plain(got), plain(text)).ratio()
            if like > best[0]:
                best = (like, s, got)
            if like > 0.985:
                break
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(rate), "-ac", "1", "-i", "-", "-af",
                        "loudnorm=I=-15:TP=-1.5:LRA=7", "-ar", "48000", "-c:a", "libopus", "-b:a", "28k", "-application", "voip",
                        f"{to}/{name}.ogg"], input=best[1].tobytes(), check=True)
        print(f"{best[0]:.2f} {take} {name} | {text} | {best[2]} | {len(best[1]) / rate:.2f} s", flush=True)


if __name__ == "__main__":
    main()
