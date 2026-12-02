package ai.ibiko.chat.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowLooper;

import ai.ibiko.llm.ProviderStore;
import ai.ibiko.llm.Providers;

/** The AI providers sheet: the switching order with its arrows and Check all, then free tiers, paid and other. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class ProvidersScreenTest {
    @Test
    public void theOrderComesFirstAndItsArrowsMoveAProvider() {
        ProviderStore s = new ProviderStore(RuntimeEnvironment.getApplication());
        s.save(Providers.GROQ, Providers.GROQ.address, Providers.GROQ.model, "gsk_test", "", "");
        s.save(Providers.GEMINI, Providers.GEMINI.address, Providers.GEMINI.model, "AIza_test", "", "");
        s.setActive(Providers.GROQ);
        s.addBackup(Providers.GEMINI);
        ActivityController<ProvidersActivity> c = Robolectric.buildActivity(ProvidersActivity.class).create().start().resume().visible();
        ShadowLooper.idleMainLooper();
        android.view.View root = c.get().getWindow().getDecorView();
        for (String shown : new String[]{"Your switching order", "Check all", "Free tiers", "Paid", "Other", "Cerebras", "NVIDIA",
                "GitHub Models"}) {
            assertFalse(shown, find(root, shown).isEmpty());
        }
        String shots = System.getenv("IBIKO_SHOT_DIR"); // a picture of the sheet, to look at
        if (shots != null) {
            android.view.View sv = root;
            sv.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(2340, android.view.View.MeasureSpec.EXACTLY));
            sv.layout(0, 0, 1080, 2340);
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(1080, 2340, android.graphics.Bitmap.Config.ARGB_8888);
            sv.draw(new android.graphics.Canvas(bmp));
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(shots, "providers.png"))) {
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o);
            } catch (java.io.IOException e) {
                throw new RuntimeException(e);
            }
        }
        android.view.View down = described(root, "Move Groq down");
        assertTrue(down != null && down.isEnabled());
        down.performClick();
        ShadowLooper.idleMainLooper();
        assertEquals(Arrays.asList(Providers.GEMINI, Providers.GROQ), s.order());
        assertEquals(Providers.GEMINI, s.active());
        c.pause().stop().destroy();
    }

    private static ArrayList<android.view.View> find(android.view.View root, String text) {
        ArrayList<android.view.View> out = new ArrayList<android.view.View>();
        root.findViewsWithText(out, text, android.view.View.FIND_VIEWS_WITH_TEXT);
        return out;
    }

    private static android.view.View described(android.view.View root, String label) {
        ArrayList<android.view.View> out = new ArrayList<android.view.View>();
        root.findViewsWithText(out, label, android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        return out.isEmpty() ? null : out.get(0);
    }
}
