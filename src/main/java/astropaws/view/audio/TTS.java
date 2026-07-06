package astropaws.view.audio;

import com.sun.speech.freetts.Voice;
import com.sun.speech.freetts.VoiceManager;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class TTS {

    private static final String VOICE_NAME = "kevin16";
    private static Voice voice;

    // One TTS worker thread only
    private static final ExecutorService ttsExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TTS-Worker");
        t.setDaemon(true);
        return t;
    });

    static {
        System.setProperty(
                "freetts.voices",
                "com.sun.speech.freetts.en.us.cmu_us_kal.KevinVoiceDirectory"
        );

        VoiceManager vm = VoiceManager.getInstance();
        voice = vm.getVoice(VOICE_NAME);

        if (voice == null) {
            throw new IllegalStateException("Cannot find voice: " + VOICE_NAME);
        }

        voice.allocate();
        voice.setVolume(0.9f);
        voice.setRate(120f);       // slower than default
        voice.setPitch(95f);       // a bit more natural
        voice.setPitchRange(12f);  // less flat / robotic
    }

    private TTS() {}

    public static void speak(String text) {
        if (text == null || text.isBlank()) return;

        final String safeText = text.trim();

        ttsExecutor.submit(() -> {
            try {
                synchronized (voice) {
                    voice.speak(safeText);
                }
            } catch (Exception e) {
                System.err.println("TTS error while speaking: " + safeText);
                e.printStackTrace();
            }
        });
    }

    public static void shutdown() {
        try {
            ttsExecutor.shutdownNow();
        } catch (Exception ignored) {
        }

        if (voice != null) {
            try {
                synchronized (voice) {
                    voice.deallocate();
                }
            } catch (Exception ignored) {
            }
        }
    }
}