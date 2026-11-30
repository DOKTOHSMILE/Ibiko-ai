package ai.ibiko.ibiko1.language;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ai.ibiko.ibiko1.words.Morph;

/**
 * Phrasal verbs, read as one unit: "give up" is to stop trying, not to give something upward; "look after" is to care
 * for. Found in any form of the verb ("gave up", "giving up", "has given up") and with the object between the verb and
 * its particle when the verb can be split ("turn it off", "pick the kids up"). Pure Java.
 */
public final class PhrasalVerbs {
    private PhrasalVerbs() {
    }

    /** One found: as written, its base form, and its meaning. */
    public static final class Found {
        public final String written, phrase, meaning;

        Found(String written, String phrase, String meaning) {
            this.written = written;
            this.phrase = phrase;
            this.meaning = meaning;
        }

        public String said() {
            return "“" + written + "” is the phrasal verb “" + phrase + "”: " + meaning;
        }
    }

    /** verb particle → meaning; a * after the particle: the object may come between ("turn it off"). */
    static final Map<String, String> TABLE = new LinkedHashMap<String, String>();

    static {
        String[] t = {
            "give up*", "stop trying, or quit something", "give in", "stop resisting and accept defeat", "give away*", "give something for free, or reveal a secret",
            "give back*", "return something", "look after", "take care of", "look for", "try to find", "look up*", "search for information",
            "look forward to", "be happy about something coming", "look into", "investigate", "look out", "be careful",
            "look down on", "think you are better than", "take off*", "remove clothing, or (a plane) leave the ground", "take over*", "take control of",
            "take up*", "start a new hobby or activity", "take after", "resemble a parent or relative", "take back*", "return something, or withdraw what you said",
            "turn on*", "switch on", "turn off*", "switch off", "turn up*", "arrive, or increase the volume", "turn down*", "refuse, or reduce the volume",
            "turn out", "end up being; prove to be", "turn into", "become", "put off*", "postpone", "put on*", "dress in, or switch on",
            "put up with", "tolerate", "put out*", "extinguish", "put away*", "put back where it belongs", "put down*", "insult, or put an animal to sleep",
            "pick up*", "lift, collect someone, or learn informally", "set up*", "arrange or establish", "set off", "start a journey, or make something explode",
            "break down", "stop working, or lose control of emotions", "break up", "end a relationship", "break into", "enter by force",
            "break out", "start suddenly (a war, a fire), or escape", "bring up*", "raise a child, or mention a topic", "bring about*", "cause to happen",
            "call off*", "cancel", "call back*", "return a phone call", "carry on", "continue", "carry out*", "do or complete a task",
            "come across", "find by chance", "come up with", "think of an idea", "come back", "return", "come over", "visit",
            "come in", "enter", "come on", "hurry up, or start working", "come along", "progress, or go with someone",
            "find out*", "discover information", "figure out*", "understand or solve", "work out*", "exercise, or solve", "fill in*", "complete a form, or replace someone",
            "fill out*", "complete a form", "get up", "rise from bed", "get along", "have a good relationship", "get over", "recover from",
            "get on", "board a vehicle, or make progress", "get off", "leave a vehicle", "get back", "return", "get by", "manage with little",
            "get away", "escape", "get rid of", "remove or throw away", "go on", "continue, or happen", "go off", "explode, ring, or go bad",
            "go out", "leave home for fun, or (a light) stop shining", "go over", "review", "go through", "experience something hard, or examine",
            "go back", "return", "go ahead", "proceed", "grow up", "become an adult", "hang out", "spend time casually", "hang up*", "end a phone call",
            "hold on", "wait", "hold up*", "delay, or rob", "keep up", "stay level with", "keep on", "continue", "let down*", "disappoint",
            "log in", "sign in to a system", "log out", "sign out of a system", "make up*", "invent a story, or reconcile", "make out*", "see or understand with difficulty",
            "mix up*", "confuse", "move on", "go to the next thing", "pass away", "die", "pass out", "faint", "pay back*", "return money owed",
            "point out*", "draw attention to", "pull over", "stop a vehicle at the side", "run out of", "have none left", "run into", "meet by chance",
            "run away", "escape", "see off*", "say goodbye at departure", "show up", "arrive", "show off*", "display proudly", "shut down*", "close or stop working",
            "sit down", "take a seat", "slow down", "reduce speed", "speak up", "talk louder, or say what you think", "stand up for", "defend",
            "stand out", "be noticeable", "stay up", "not go to bed", "switch on*", "turn on", "switch off*", "turn off", "think over*", "consider carefully",
            "throw away*", "discard", "try on*", "test clothing for fit", "try out*", "test", "wake up*", "stop sleeping", "warm up*", "prepare by gentle exercise, or heat",
            "watch out", "be careful", "wear out*", "become unusable, or exhaust", "write down*", "record on paper", "back up*", "support, or copy data",
            "blow up*", "explode, or become angry", "calm down*", "become calm", "catch up", "reach the same level", "check in", "register on arrival",
            "check out*", "leave a hotel, or look at", "cheer up*", "become happier", "clean up*", "make tidy", "count on", "rely on",
            "cut down on", "reduce", "cut off*", "disconnect", "deal with", "handle", "drop by", "visit briefly", "drop off*", "deliver, or fall asleep",
            "drop out", "leave school or a course", "end up", "finally be in a place or state", "fall apart", "break into pieces, or fail",
            "fall behind", "fail to keep up", "fall out", "argue and stop being friends", "fall for", "fall in love with, or be fooled by",
            "hand in*", "submit", "hand out*", "distribute", "kick off", "start", "knock out*", "make unconscious", "lay off*", "dismiss from work",
            "live up to", "meet expectations", "run over*", "hit with a vehicle, or review", "settle down", "become calm, or start a stable life",
            "sort out*", "organise or solve", "stick to", "keep doing as planned", "sum up*", "summarise", "tidy up*", "make neat",
            "shine your eye", "be alert (Nigerian English)", "off*", "", "on*", "",
        };
        for (int i = 0; i + 1 < t.length; i += 2) {
            if (!t[i + 1].isEmpty() && t[i].contains(" ")) {
                TABLE.put(t[i], t[i + 1]);
            }
        }
    }

    /** The phrasal verbs in a sentence, in order. */
    public static List<Found> in(String sentence) {
        List<Found> out = new ArrayList<Found>();
        if (sentence == null) {
            return out;
        }
        List<String> raw = new ArrayList<String>();
        for (String w : sentence.split("[^\\p{L}'’-]+")) {
            if (!w.isEmpty()) {
                raw.add(w);
            }
        }
        List<String> low = new ArrayList<String>();
        for (String w : raw) {
            low.add(w.toLowerCase(Locale.ROOT).replace('’', '\''));
        }
        boolean[] used = new boolean[low.size()];
        // longest first: "look forward to" before "look for"
        List<String> keys = new ArrayList<String>(TABLE.keySet());
        keys.sort((a, b) -> b.length() - a.length());
        for (String key : keys) {
            boolean split = key.endsWith("*");
            String[] parts = key.replace("*", "").split(" ");
            for (int i = 0; i < low.size(); i++) {
                if (used[i] || !base(low.get(i)).equals(parts[0])) {
                    continue;
                }
                int j = i + 1, p = 1;
                int end = -1;
                // the particle straight after, or (a split verb) after an object of one to three words
                if (matchesAt(low, j, parts, p)) {
                    end = j + parts.length - p - 1;
                } else if (split && parts.length == 2) {
                    for (int gap = 1; gap <= 3 && j + gap < low.size(); gap++) {
                        if (low.get(j + gap).equals(parts[1]) && object(low.subList(j, j + gap))) {
                            end = j + gap;
                            break;
                        }
                    }
                }
                if (end < 0) {
                    continue;
                }
                boolean free = true;
                for (int k = i; k <= end; k++) {
                    free &= !used[k];
                }
                if (!free) {
                    continue;
                }
                for (int k = i; k <= end; k++) {
                    used[k] = true;
                }
                out.add(new Found(String.join(" ", raw.subList(i, end + 1)), key.replace("*", ""), TABLE.get(key)));
            }
        }
        out.sort((a, b) -> sentence.toLowerCase(Locale.ROOT).indexOf(a.written.toLowerCase(Locale.ROOT))
                - sentence.toLowerCase(Locale.ROOT).indexOf(b.written.toLowerCase(Locale.ROOT)));
        return out;
    }

    private static boolean matchesAt(List<String> low, int at, String[] parts, int from) {
        if (at + parts.length - from > low.size()) {
            return false;
        }
        for (int k = from; k < parts.length; k++) {
            if (!low.get(at + k - from).equals(parts[k])) {
                return false;
            }
        }
        return true;
    }

    /** Words that can sit between a verb and its particle: a pronoun, or a short noun phrase. */
    private static boolean object(List<String> words) {
        if (words.size() == 1) {
            return words.get(0).matches("it|them|him|her|me|us|you|this|that|these|those|everything|something|[a-z]{3,}");
        }
        return words.get(0).matches("the|a|an|my|your|his|her|our|their|this|that|some|all");
    }

    /** A verb's plain form: gave → give, giving → give, looks → look, picked → pick. */
    static String base(String w) {
        String irr = Morph.irregularPast(w);
        if (irr == null) {
            irr = Morph.irregularParticiple(w);
        }
        if (irr != null) {
            return irr;
        }
        if (TABLE_VERBS.contains(w)) {
            return w;
        }
        for (String cut : new String[]{"ing", "ed", "es", "s"}) {
            if (w.endsWith(cut) && w.length() > cut.length() + 1) {
                String b = w.substring(0, w.length() - cut.length());
                if (TABLE_VERBS.contains(b)) {
                    return b;
                }
                if (TABLE_VERBS.contains(b + "e")) {
                    return b + "e";
                }
                if (b.length() > 2 && b.charAt(b.length() - 1) == b.charAt(b.length() - 2) && TABLE_VERBS.contains(b.substring(0, b.length() - 1))) {
                    return b.substring(0, b.length() - 1);
                }
            }
        }
        return w;
    }

    /** Every phrasal verb and its meaning ("give up" → "stop trying, or quit something"). */
    public static Map<String, String> all() {
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> e : TABLE.entrySet()) {
            out.put(e.getKey().replace("*", ""), e.getValue());
        }
        return out;
    }

    static final java.util.Set<String> TABLE_VERBS = new java.util.HashSet<String>();

    /** The phrasal verbs as plain units ("give up", "look forward to"), for the tokenizer. */
    public static List<String> TABLE_KEYS() {
        List<String> out = new ArrayList<String>();
        for (String k : TABLE.keySet()) {
            out.add(k.replace("*", ""));
        }
        return out;
    }

    static {
        for (String k : TABLE.keySet()) {
            TABLE_VERBS.add(k.split(" ")[0]);
        }
    }
}
