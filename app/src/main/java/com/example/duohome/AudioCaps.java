package com.example.duohome;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import java.util.List;
import java.util.Locale;

/**
 * «فحص قدرات الصوت»: what this box offers for the voice command planned for the Quran player — whether a speech
 * recognizer is installed and which, whether it can work without the network, the microphone permission, and an
 * Arabic voice for speaking back. Only reads; it records nothing and listens to nothing.
 */
final class AudioCaps {
    interface Result {
        void lines(String[] lines);
    }

    private AudioCaps() {
    }

    static void check(final Context context, final Result result) {
        final String[] lines = new String[4];
        PackageManager pm = context.getPackageManager();
        boolean recognizer = SpeechRecognizer.isRecognitionAvailable(context);
        String engine = "";
        List<ResolveInfo> services = pm.queryIntentServices(new Intent(RecognitionService.SERVICE_INTERFACE), 0);
        if (services != null && !services.isEmpty()) {
            engine = String.valueOf(services.get(0).loadLabel(pm));
        }
        lines[0] = "التعرّف على الكلام: " + (recognizer ? "متوفر" + (engine.isEmpty() ? "" : " (" + engine + ")") : "غير متوفر في هذا الجهاز");
        boolean offline = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context);
        lines[1] = "التعرّف دون شبكة: " + (offline ? "متوفر في الجهاز" : "غير متوفر؛ يحتاج الشبكة");
        boolean mic = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        lines[2] = "إذن الميكروفون: " + (mic ? "ممنوح" : "غير ممنوح بعد (يُطلب حين يُبنى الأمر الصوتي)");
        lines[3] = "صوت عربي للرد: جارٍ الفحص…";
        result.lines(lines.clone());
        final TextToSpeech[] tts = new TextToSpeech[1];
        tts[0] = new TextToSpeech(context.getApplicationContext(), status -> {
            String voice;
            if (status != TextToSpeech.SUCCESS) {
                voice = "لا محرك نطق في الجهاز";
            } else {
                int arabic = tts[0].isLanguageAvailable(new Locale("ar"));
                voice = arabic >= TextToSpeech.LANG_AVAILABLE ? "متوفر" : arabic == TextToSpeech.LANG_MISSING_DATA
                        ? "يحتاج تنزيل بيانات العربية" : "غير متوفر";
            }
            try { tts[0].shutdown(); } catch (Exception ignored) {}
            lines[3] = "صوت عربي للرد: " + voice;
            result.lines(lines.clone());
        });
    }
}
