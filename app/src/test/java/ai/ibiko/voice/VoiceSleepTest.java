package ai.ibiko.voice;

import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class VoiceSleepTest {
    @Test
    public void aVoiceNotLoadedIsNotPutToSleep() throws Exception {
        java.io.File dir = java.nio.file.Files.createTempDirectory("voice").toFile();
        NeuralVoice v = NeuralVoice.shared(dir);
        v.sleepIfIdle();
        NeuralVoice.sleepShared();
        Thread.sleep(100);
        assertFalse(v.asleep());
        assertFalse(v.ready()); // nothing loaded: still not ready, so the device's voice speaks
        v.shutdown();
    }
}
