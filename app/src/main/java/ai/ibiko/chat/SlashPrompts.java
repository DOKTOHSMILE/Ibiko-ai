package ai.ibiko.chat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The short prompts typing "/" in the chat box offers: things Ibiko can do, each a tap away. A prompt that ends in a
 * space still needs the pilot's words (what the campaign is for, what to draw), so it is put in the box to finish;
 * a whole one is sent at once. None opens a screen: "/today", "/leads" and the like answer in the chat with what that
 * screen shows (the screens themselves are a tap away on the campaign pages). Pure Java.
 */
public final class SlashPrompts {
    private SlashPrompts() {
    }

    /** One prompt: its short name, the words it puts in the chat (or the screen it opens) and its group. */
    public static final class Entry {
        public final String name, prompt, group, screen;

        Entry(String group, String name, String prompt, String screen) {
            this.group = group;
            this.name = name;
            this.prompt = prompt;
            this.screen = screen;
        }

        /** Whether the pilot still has to finish the words before it is sent. */
        public boolean needsMore() {
            return screen == null && prompt.endsWith(" ");
        }
    }

    public static final String TODAY = "today", LEADS = "leads", CAMPAIGNS = "campaigns", PRODUCTS = "products", ACCOUNTS = "accounts";

    private static Entry say(String group, String name, String prompt) {
        return new Entry(group, name, prompt, null);
    }

    /** A screen's information, answered in the chat as text ("/today"), not opened. */
    private static Entry open(String group, String name, String screen) {
        return new Entry(group, name, "/" + screen, null);
    }

    /** Every prompt, in the order shown. */
    public static final List<Entry> ALL = Arrays.asList(
            say("Campaigns", "New campaign", "Start a campaign for "),
            say("Campaigns", "Video campaign", "Start a video campaign for "),
            say("Campaigns", "Explainer video campaign", "Start a campaign with narrated explainer videos for "),
            say("Campaigns", "How did today go?", "How did my campaigns do today?"),
            say("Campaigns", "Daily summary on", "Turn on the daily summary"),
            say("Campaigns", "Daily summary off", "Stop the daily summary"),
            say("Campaigns", "Calm music for videos", "Use calm music for my campaign videos"),
            say("Campaigns", "No music for videos", "No music on my campaign videos"),
            say("Campaigns", "Which accounts can you post to?", "Which social accounts can you post to?"),
            open("Information", "Today\u2019s posts", TODAY),
            open("Information", "My leads", LEADS),
            open("Information", "My campaigns", CAMPAIGNS),
            open("Information", "My products", PRODUCTS),
            open("Information", "My social accounts", ACCOUNTS),
            say("Create", "Cartoon picture", "Draw a 2D cartoon of "),
            say("Create", "Cartoon video", "Make a 2D cartoon video of "),
            say("Create", "Picture", "Generate an image of "),
            say("Create", "Poster", "Design a poster for "),
            say("Create", "Logo", "Design a logo for "),
            say("Social", "Write a post", "Write a post about "),
            say("Social", "What's trending", "What's trending on "),
            say("Social", "Find people asking", "Search social media for people asking about "),
            say("Write", "Summarise", "Summarise this: "),
            say("Write", "Translate", "Translate this into "),
            say("Write", "Write an email", "Write an email to "),
            say("Write", "Explain simply", "Explain simply: "),
            say("Phone", "What time is it?", "What time is it?"));

    /**
     * The prompts for what is typed: all of them for "/" alone, those whose name, words or group hold every word
     * after the slash otherwise; empty when the box doesn't start with a slash or has moved on to a message.
     */
    public static List<Entry> match(CharSequence typed) {
        List<Entry> out = new ArrayList<Entry>();
        String t = typed == null ? "" : typed.toString();
        if (!t.startsWith("/") || t.contains("\n") || t.length() > 40) {
            return out;
        }
        String[] words = t.substring(1).trim().toLowerCase(Locale.US).split("\\s+");
        for (Entry e : ALL) {
            String hay = (e.name + " " + e.prompt + " " + e.group).toLowerCase(Locale.US);
            boolean all = true;
            for (String w : words) {
                if (!w.isEmpty() && !hay.contains(w)) {
                    all = false;
                    break;
                }
            }
            if (all) {
                out.add(e);
            }
        }
        return out;
    }
}
