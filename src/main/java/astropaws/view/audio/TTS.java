package astropaws.view.audio;

import com.sun.speech.freetts.Voice;
import com.sun.speech.freetts.VoiceManager;

public final class TTS {

    private static final String VOICE_NAME = "kevin16";
    private static Voice voice;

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
        voice.setVolume(0.7f);
        voice.setPitch(90f);   // default ~100
    }

    private TTS() {}

    public static void speak(String text) {
        if (text == null || text.isBlank()) return;

        // Run in separate thread so it doesn’t block game loop
        new Thread(() -> voice.speak(text)).start();
    }

    public static void shutdown() {
        if (voice != null) {
            voice.deallocate();
        }
    }
}