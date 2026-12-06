package com.example.duohome;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.List;
import java.util.Locale;

/**
 * «اسمع الأخبار» (4.6.1-car): the headlines read aloud in Arabic by the box's own speech engine. While it reads it holds
 * the audio for a while, so the Quran player holds the surah at its place and carries on after it (a radio joins again).
 * Without an Arabic voice nothing is offered.
 */
final class NewsVoice {
    interface Listener {
        /** The headline at this place in the list is being read now. */
        void onItem(int index);

        /** Finished, or stopped. */
        void onDone();
    }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable onReady;
    private TextToSpeech tts;
    private boolean ready;
    private boolean arabic;
    private boolean speaking;
    private int total;
    private Listener listener;
    private AudioFocusRequest focus;

    NewsVoice(Context context, Runnable onReady) {
        this.context = context.getApplicationContext();
        this.onReady = onReady;
        try {
            // 4.8.6-car: the engine's setLanguage is a call into another process that can take seconds on a cold box;
            // it used to run on the main thread (an ANR in NewsVoice.init). It now runs here, off the main thread.
            tts = new TextToSpeech(this.context, status -> new Thread(() -> {
                int lang = TextToSpeech.LANG_NOT_SUPPORTED;
                if (status == TextToSpeech.SUCCESS && tts != null) {
                    try {
                        lang = tts.setLanguage(new Locale("ar"));
                        tts.setAudioAttributes(attributes());
                    } catch (Exception e) {
                        Net.warn("NewsVoice: setLanguage", e);
                    }
                }
                final int r = lang;
                main.post(() -> init(status, r));
            }, "news-voice-init").start());
        } catch (Exception e) {
            Net.warn("NewsVoice: no text-to-speech", e);
            tts = null;
        }
    }

    private void init(int status, int r) {
        if (tts == null || status != TextToSpeech.SUCCESS) {
            ready = false;
        } else {
            arabic = r >= TextToSpeech.LANG_AVAILABLE;
            ready = true;
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override
                public void onStart(String id) {
                    main.post(() -> {
                        if (speaking && listener != null) listener.onItem(index(id));
                    });
                }

                @Override
                public void onDone(String id) {
                    if (index(id) >= total - 1) main.post(() -> finish());
                }

                @Override
                public void onError(String id) {
                    main.post(() -> finish());
                }
            });
        }
        if (onReady != null) onReady.run();
    }

    private static int index(String id) {
        try {
            return Integer.parseInt(id.substring(1));
        } catch (Exception e) {
            return 0;
        }
    }

    private static AudioAttributes attributes() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    }

    boolean available() {
        return ready && arabic;
    }

    boolean speaking() {
        return speaking;
    }

    void read(List<String> lines, Listener l) {
        if (!available() || lines.isEmpty()) return;
        stopQuietly();
        listener = l;
        total = lines.size();
        speaking = true;
        AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            // A passing hold of the audio: the Quran player pauses a surah at its place and resumes it after.
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attributes()).setOnAudioFocusChangeListener(change -> {
                        if (change == AudioManager.AUDIOFOCUS_LOSS) main.post(this::stop);
                    }).build();
            am.requestAudioFocus(focus);
        }
        for (int i = 0; i < lines.size(); i++) {
            Bundle params = new Bundle();
            tts.speak(lines.get(i), i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, params, "n" + i);
            tts.playSilentUtterance(450, TextToSpeech.QUEUE_ADD, "p" + i);
        }
    }

    /** Stops the reading now; the listener hears it is done. */
    void stop() {
        if (!speaking) return;
        if (tts != null) {
            try {
                tts.stop();
            } catch (Exception ignored) {
            }
        }
        finish();
    }

    private void stopQuietly() {
        if (speaking && tts != null) {
            try {
                tts.stop();
            } catch (Exception ignored) {
            }
        }
        speaking = false;
        releaseFocus();
    }

    private void finish() {
        if (!speaking) return;
        speaking = false;
        releaseFocus();
        Listener l = listener;
        listener = null;
        if (l != null) l.onDone();
    }

    private void releaseFocus() {
        AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (am != null && focus != null) am.abandonAudioFocusRequest(focus);
        focus = null;
    }

    void shutdown() {
        stopQuietly();
        if (tts != null) {
            try {
                tts.shutdown();
            } catch (Exception ignored) {
            }
        }
        tts = null;
    }
}
