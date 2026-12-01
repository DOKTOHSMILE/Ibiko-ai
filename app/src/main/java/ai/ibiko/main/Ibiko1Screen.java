package ai.ibiko.main;

import java.util.List;

import ai.ibiko.ibiko1.Ibiko1;

/**
 * Plugs Ibiko v1 (the ibiko1 folder) into the chat screen: its steps and answers go to the chat, its check and cancel
 * to the reply, its sums to the Cortex's exact arithmetic, what it learns from other models to the brain box.
 */
public final class Ibiko1Screen implements Ibiko1.Host {
    /** The few parts of the screen Ibiko v1 is given. */
    public interface Parts {
        String persona();

        ai.ibiko.stage.ChatPane chat();

        void say(String persona, String text);

        boolean online();

        ai.ibiko.learn.BrainBox brainBox();

        List<String> aboutPilot();

        /** What the person likes to be called, or null. */
        default String pilotName() {
            return null;
        }

        void answered(Ibiko1.How how);

        void note(String text);

        android.os.Handler handler();

        boolean allows(String code);

        void act(String message, String codeLine);

        /** The thinking level under the message box: 0 Swift, 1 Deep, 2 Council. */
        default int thinkLevel() {
            return 1;
        }

        /** Whether a model is downloaded on the device. */
        default boolean modelReady() {
            return false;
        }

        /** Asks the device's model (blocking, off the main thread); null when it can't. */
        default String askModel(String system, String question) {
            return null;
        }

        /** Whether an API model is set up and may be asked what Ibiko v1 doesn't know. */
        default boolean teacherReady() {
            return false;
        }

        /** Asks the API model (blocking, off the main thread); null when it can't. */
        default String askTeacher(String system, String question) {
            return null;
        }

        default String teacherName() {
            return "the API model";
        }

        /** Opens the Learning chat; false where there is none. */
        default boolean openLearningChat() {
            return false;
        }
    }

    @Override
    public boolean openLearningChat() {
        return parts.openLearningChat();
    }

    @Override
    public boolean modelReady() {
        return parts.modelReady();
    }

    @Override
    public int thinkLevel() {
        return parts.thinkLevel();
    }

    @Override
    public String askModel(String system, String question) {
        return parts.askModel(system, question);
    }

    @Override
    public boolean teacherReady() {
        return parts.teacherReady();
    }

    @Override
    public String askTeacher(String system, String question) {
        return parts.askTeacher(system, question);
    }

    @Override
    public String teacherName() {
        return parts.teacherName();
    }

    @Override
    public boolean allows(String code) {
        return parts.allows(code);
    }

    @Override
    public void act(String message, String codeLine) {
        ui(() -> {
            parts.act(message, codeLine);
        });
    }

    /**
     * Runs screen work on the screen's thread: Ibiko v1 answers on its own thread (Endpoint), so what it shows is handed
     * over, in order.
     */
    private void ui(Runnable r) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            r.run();
        } else {
            activity.runOnUiThread(r);
        }
    }

    private final android.app.Activity activity;
    private final Parts parts;

    public Ibiko1Screen(android.app.Activity activity, Parts parts) {
        this.activity = activity;
        this.parts = parts;
    }

    @Override
    public String pilotName() {
        return parts.pilotName();
    }

    @Override
    public String persona() {
        return parts.persona();
    }

    @Override
    public void step(String step) {
        ui(() -> {
            if (parts.chat() != null) {
                parts.chat().activityStep(step);
            }
        });
    }

    @Override
    public void stepsDone() {
        ui(() -> {
            if (parts.chat() != null) {
                parts.chat().activityEnd();
            }
        });
    }

    @Override
    public void say(String persona, String text) {
        ui(() -> {
            parts.say(persona, text);
        });
    }

    @Override
    public void askRating(String question, String answer) {
        ui(() -> {
            if (parts.chat() != null) {
                parts.chat().askRating(question, answer);
            }
        });
    }

    @Override
    public void noRating(String text) {
        ui(() -> {
            if (parts.chat() != null) {
                parts.chat().noRating(text);
            }
        });
    }

    @Override
    public boolean ratingWaiting() {
        return parts.chat() != null && parts.chat().ratingWaiting();
    }

    @Override
    public void clearRating() {
        ui(() -> {
            if (parts.chat() != null) {
                parts.chat().clearRating();
            }
        });
    }

    @Override
    public boolean online() {
        return parts.online();
    }

    @Override
    public String sum(String message) {
        ai.ibiko.suit.Comprehension c = ai.ibiko.suit.Comprehension.of(message);
        return c.math != null && c.mathValue != null && !c.mathValue.isEmpty() ? c.math + " = " + c.mathValue : null;
    }

    @Override
    public String recallTalk(String question) {
        return parts.brainBox().recallTalk(question);
    }

    @Override
    public void learnTalk(String question, String answer) {
        // Settings › Data and privacy: with learning off, Ibiko v1 answers but keeps nothing new
        if (ai.ibiko.chat.ui.UsageActivity.learningOn(activity.getSharedPreferences("ibiko", android.content.Context.MODE_PRIVATE))) {
            parts.brainBox().learnTalk(question, answer);
        }
    }

    @Override
    public void forgetTalk(String question) {
        parts.brainBox().forgetTalk(question);
    }

    @Override
    public int talkSize() {
        return parts.brainBox().talkSize();
    }

    @Override
    public int shapes() {
        return parts.brainBox().templateCount();
    }

    @Override
    public List<String> aboutPilot() {
        return parts.aboutPilot();
    }

    @Override
    public void answered(Ibiko1.How how) {
        ui(() -> {
            parts.answered(how);
        });
    }

    @Override
    public void note(String text) {
        ui(() -> {
            parts.note(text);
        });
    }

    @Override
    public void later(Runnable r, long ms) {
        parts.handler().postDelayed(r, ms);
    }

    @Override
    public void onScreen(Runnable r) {
        activity.runOnUiThread(r);
    }

    @Override
    public android.content.Context context() {
        return activity;
    }
}
