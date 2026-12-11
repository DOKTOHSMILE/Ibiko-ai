package ai.ibiko.ibiko1;

import ai.ibiko.ibiko1.formulas.Confidence;
import ai.ibiko.ibiko1.formulas.Grammar;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What Ibiko v1 has read, kept as facts (subject, relation, object) by the {@link Grammar} formulas, and answered from
 * by the same formulas: a question is parsed into what it wants and what it is about, matched to a fact, and the
 * answer is formulated as a sentence of its own (the sentence formula below). Kept in a file on the device.
 *
 * <pre>
 * SAY  person / thing asked for an action:  "{who} {verb as written} {object}."     Bell invented the telephone.
 *      time or place of an action:          "{subject} was {verb} in {when}."       Microsoft was founded in 1975.
 *      birth:                               "{subject} was born on {date} / in {place}."
 *      what something is:                   "{subject} {is|was} {description}."     A quasar is an active galactic nucleus.
 *      a role:                              "{subject} is the {role} of {object}."  Abuja is the capital of Nigeria.
 * </pre>
 *
 * Each fact has a strength and the time it was last confirmed ({@link Confidence}): seen again it grows, contradicted
 * or corrected it falls and is dropped at 0, unconfirmed for 30 days it fades. Only a fact of strength 2 or more is
 * given as an answer; when two different answers are equally strong, Ibiko asks which is right. The file has six
 * columns (subject, relation, object, surface, strength, confirmed); an older four-column line loads as strength 1.
 */
public final class Facts {
    public static final int MOST = 80000;

    private final File file;
    private final List<Row> all = new ArrayList<Row>();
    /** The fact behind the last answer given, for the pilot's check or cancel. */
    private Row last;

    /** A fact with its strength and when it was last confirmed. */
    public static final class Row {
        public final Grammar.Triple fact;
        public int n;
        public long confirmed;
        /** Where it is in the list (for newest-first order among the facts an id pulls). */
        int pos;

        Row(Grammar.Triple fact, int n, long confirmed) {
            this.fact = fact;
            this.n = n;
            this.confirmed = confirmed;
        }
    }

    public Facts(File file) {
        this.file = file;
        load();
    }

    /**
     * The facts filed by word id ({@link ai.ibiko.learn.Symbols}): the id of the first word of each fact's subject and
     * of its object (as {@link #norm} reads them) points to the facts. A fact can only answer a question that names
     * its subject or object, and {@link #names} needs the same first word, so a question's word ids pull every fact
     * that could answer it and no others: the rest are never read. Rebuilt when the facts change.
     */
    private final java.util.Map<Integer, List<Row>> byFirst = new java.util.HashMap<Integer, List<Row>>();
    private int indexedSize = -1, indexedChanges = -1, changes;

    private void index() {
        if (indexedSize == all.size() && indexedChanges == changes) {
            return;
        }
        byFirst.clear();
        for (int i = 0; i < all.size(); i++) {
            Row r = all.get(i);
            r.pos = i;
            file(first(r.fact.subject), r);
            file(first(r.fact.object), r);
        }
        indexedSize = all.size();
        indexedChanges = changes;
    }

    private void file(int id, Row r) {
        if (id > 0) {
            List<Row> l = byFirst.computeIfAbsent(id, k -> new ArrayList<Row>());
            if (l.isEmpty() || l.get(l.size() - 1) != r) {
                l.add(r);
            }
        }
    }

    /** The id of the first word of a name as {@link #norm} reads it ("the Eiffel Tower" → the id of "eiffel"). */
    static int first(String name) {
        String n = norm(name);
        int sp = n.indexOf(' ');
        return n.isEmpty() ? 0 : ai.ibiko.learn.Symbols.id(sp < 0 ? n : n.substring(0, sp));
    }

    /** The facts that share a word id with {@code text}, newest first: the only ones worth reading for it. */
    private List<Row> pulled(String text) {
        index();
        java.util.Set<Row> got = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Row, Boolean>());
        for (String w : norm(text).split(" ")) {
            int id = ai.ibiko.learn.Symbols.known(w);
            List<Row> l = id <= 0 ? null : byFirst.get(id);
            if (l != null) {
                got.addAll(l);
            }
        }
        List<Row> out = new ArrayList<Row>(got);
        out.sort((a, b) -> Integer.compare(b.pos, a.pos));
        return out;
    }

    /** How many facts the last answer read (the rest were never looked at). */
    private int lastRead;

    public synchronized int lastRead() {
        return lastRead;
    }

    /** Facts strong enough to answer from (strength 2 or more). */
    public synchronized int strong() {
        int c = 0;
        for (Row r : all) {
            if (Confidence.answers(r.n)) {
                c++;
            }
        }
        return c;
    }

    public synchronized int size() {
        return all.size();
    }

    /** Reads a text for facts, seen once each; how many were new. */
    public synchronized int learn(String text, String topic) {
        return learn(text, topic, 1, System.currentTimeMillis());
    }

    /**
     * Reads a text for facts: a new one starts at {@code sightings} (2 for an encyclopedia or the pilot's own words), one
     * seen again grows, one it contradicts falls. How many were new.
     */
    /** Every fact a text says, as it would be kept: sentences, measures, dated events, reasons and ways. */
    static List<Grammar.Triple> triples(String text, String topic) {
        List<Grammar.Triple> out = new ArrayList<Grammar.Triple>();
        text = ai.ibiko.ibiko1.formulas.NumberSense.redact(text); // what is private (PINs, codes, phone numbers) is never kept
        for (Grammar.Triple t : Grammar.facts(text, topic)) {
            if (t.subject.length() < 2 || t.object.length() < 2 || t.subject.length() > 80) {
                continue;
            }
            out.add(t);
        }
        // how many, how long, how high, how big ("Lagos has about 15 million people"): kept as a measure of the thing,
        // (Lagos | population | 15,000,000), to compare and rank with what it has read
        for (ai.ibiko.ibiko1.formulas.Measures.Measure ms : ai.ibiko.ibiko1.formulas.Measures.read(text, topic)) {
            String subject = ms.subject.replaceFirst("(?i)^the\\s+", "").trim();
            Grammar.Triple t = new Grammar.Triple(subject, ms.what, ms.said(), ms.sentence.length() > 300 ? ms.sentence.substring(0, 300) : ms.sentence);
            out.add(t);
        }
        // what happened and when ("The country gained independence on 1 October 1960"): kept as a fact of its own,
        // (Nigeria | gained independence on | 1 October 1960), for the answers put together from what it has read
        for (ai.ibiko.ibiko1.formulas.Happenings.Happening h : ai.ibiko.ibiko1.formulas.Happenings.read(text, topic)) {
            String subject = h.subject.replaceAll("\\s*\\([^)]*\\)", "").replaceFirst("(?i)^the\\s+", "").trim();
            String action = h.action.replaceAll("\\s*\\([^)]*\\)", "").trim();
            if (subject.length() < 2 || subject.length() > 60 || action.length() < 3 || action.split(" ").length > 12) {
                continue;
            }
            Grammar.Triple t = new Grammar.Triple(subject, action + (h.when.full() ? " on" : " in"), h.when.said,
                    h.sentence.length() > 300 ? h.sentence.substring(0, 300) : h.sentence);
            out.add(t);
        }
        // why things are as they are ("Plants are green because of chlorophyll"): kept as a link, effect ← cause,
        // (plants are green | because of | chlorophyll), for why-questions and the reason behind the reason
        for (ai.ibiko.ibiko1.formulas.Causes.Link l : ai.ibiko.ibiko1.formulas.Causes.read(text, topic)) {
            Grammar.Triple t = new Grammar.Triple(l.effect, l.joiner, l.cause,
                    l.sentence.length() > 300 ? l.sentence.substring(0, 300) : l.sentence);
            out.add(t);
        }
        // how a thing is made, formed or done, and how it works ("Glass is made by melting sand"; steps in order): kept
        // as (glass | way made | by melting sand), the steps as (bread | way steps | mix … || knead …)
        for (ai.ibiko.ibiko1.formulas.Process.Way w : ai.ibiko.ibiko1.formulas.Process.read(text, topic)) {
            String object = w.steps.isEmpty() ? w.means : String.join(" || ", w.steps);
            String surface = w.steps.isEmpty() ? w.sentence : w.means;
            Grammar.Triple t = new Grammar.Triple(w.thing, "way " + w.doing, object.length() > 600 ? object.substring(0, 600) : object,
                    surface.length() > 300 ? surface.substring(0, 300) : surface);
            out.add(t);
        }
        return out;
    }

    public synchronized int learn(String text, String topic, int sightings, long now) {
        int added = 0;
        boolean changed = false;
        for (Grammar.Triple t : triples(text, topic)) {
            int was = all.size();
            changed |= see(t, sightings, now);
            added += all.size() > was ? 1 : 0;
        }
        while (all.size() > MOST) {
            changes++;
            all.remove(weakest());
        }
        if (changed) {
            save();
        }
        return added;
    }

    /**
     * What it has read happened to a thing (the dated facts about it), sure ones only: strength 2 or more (an
     * encyclopedia, the pilot's own words, or seen twice). A model's word alone is not yet something to reason from.
     */
    public synchronized List<ai.ibiko.ibiko1.formulas.Happenings.Happening> happenings(String subject) {
        List<ai.ibiko.ibiko1.formulas.Happenings.Happening> out = new ArrayList<ai.ibiko.ibiko1.formulas.Happenings.Happening>();
        for (Row r : all) {
            Grammar.Triple t = r.fact;
            if (r.n < 2 || !same(t.subject, subject) || !t.relation.matches(".+ (on|in)$")) {
                continue;
            }
            ai.ibiko.ibiko1.formulas.Happenings.When w = ai.ibiko.ibiko1.formulas.Happenings.date(t.object);
            if (w != null) {
                out.add(new ai.ibiko.ibiko1.formulas.Happenings.Happening(t.subject, t.relation.replaceFirst(" (on|in)$", ""), w,
                        t.surface == null ? "" : t.surface));
            }
        }
        return out;
    }

    /** The reasons it has read and been told (effect ← cause), sure ones only: strength 2 or more. */
    public synchronized List<ai.ibiko.ibiko1.formulas.Causes.Link> causes() {
        List<ai.ibiko.ibiko1.formulas.Causes.Link> out = new ArrayList<ai.ibiko.ibiko1.formulas.Causes.Link>();
        for (Row r : all) {
            Grammar.Triple t = r.fact;
            if (r.n >= 2 && t.relation.matches("because|because of|so that|in order to")) {
                out.add(new ai.ibiko.ibiko1.formulas.Causes.Link(t.subject, t.object, t.relation, t.surface));
            }
        }
        return out;
    }

    /** The ways it has read and been told (how a thing is made, formed, done, works), sure ones only. */
    public synchronized List<ai.ibiko.ibiko1.formulas.Process.Way> ways() {
        List<ai.ibiko.ibiko1.formulas.Process.Way> out = new ArrayList<ai.ibiko.ibiko1.formulas.Process.Way>();
        for (Row r : all) {
            Grammar.Triple t = r.fact;
            if (r.n < 2 || !t.relation.startsWith("way ")) {
                continue;
            }
            String doing = t.relation.substring(4);
            if (doing.equals("steps")) {
                out.add(new ai.ibiko.ibiko1.formulas.Process.Way(t.subject, doing, t.surface == null ? "" : t.surface,
                        new ArrayList<String>(java.util.Arrays.asList(t.object.split(" \\|\\| "))), t.object));
            } else {
                out.add(new ai.ibiko.ibiko1.formulas.Process.Way(t.subject, doing, t.object, null, t.surface));
            }
        }
        return out;
    }

    /** What a text says against what is held: the fact held (sure, strength 2 or more) and the one said. */
    public static final class Conflict {
        public final Grammar.Triple held, said;
        public final int strength;

        Conflict(Grammar.Triple held, Grammar.Triple said, int strength) {
            this.held = held;
            this.said = said;
            this.strength = strength;
        }
    }

    /**
     * T1–T3: what in a text goes against what it holds sure, before it is kept. T1 a fact with one answer (born, founded,
     * capital of, invented by) and another one held; T2 an event with another date held for it; T3 a measure (population,
     * length, height, area) more than a tenth off the one held. Nothing is changed: it is for asking which is right.
     */
    public synchronized List<Conflict> conflicts(String text, String topic) {
        List<Conflict> out = new ArrayList<Conflict>();
        for (Grammar.Triple t : triples(text, topic)) {
            for (Row r : all) {
                Grammar.Triple k = r.fact;
                if (r.n < 2 || !same(k.subject, t.subject) || !k.relation.equals(t.relation) || same(k.object, t.object)) {
                    continue;
                }
                boolean against = opposes(k, t)
                        || k.relation.endsWith(" on") && ai.ibiko.ibiko1.formulas.Happenings.date(k.object) != null
                        && ai.ibiko.ibiko1.formulas.Happenings.date(t.object) != null
                        || k.relation.matches("population|length|elevation|area") && apart(k.object, t.object) > 0.1;
                if (against) {
                    out.add(new Conflict(k, t, r.n));
                }
            }
        }
        return out;
    }

    /** How far apart two measures are, as a share of the larger; 0 when either isn't a number. */
    static double apart(String a, String b) {
        try {
            double x = measure(a), y = measure(b), most = Math.max(Math.abs(x), Math.abs(y));
            return most == 0 ? 0 : Math.abs(x - y) / most; // -10 and 10 are far apart
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The number in a measure, its sign kept ("-10 °C" is -10). */
    private static double measure(String m) {
        String n = m.replaceAll("[^0-9.\\-\u2212]", "").replace('\u2212', '-');
        boolean minus = n.startsWith("-");
        return (minus ? -1 : 1) * Double.parseDouble(n.replace("-", ""));
    }

    /** T4: settled by the person: {@code keep} is made sure, {@code drop} is forgotten. */
    public synchronized void settle(Grammar.Triple keep, Grammar.Triple drop, long now) {
        forget(drop);
        see(keep, 2, now);
        see(keep, 2, now); // the person's settled word: seen and confirmed
        save();
    }

    /** The strongest sure measure read of a thing ("population", "length", "elevation", "area"), as said; or null. */
    public synchronized String measure(String subject, String what) {
        Row best = null;
        for (Row r : all) {
            if (r.n >= 2 && r.fact.relation.equals(what) && same(r.fact.subject, subject) && (best == null || r.n > best.n)) {
                best = r;
            }
        }
        return best == null ? null : best.fact.object;
    }

    /** One fact seen: C1 first sight, C2 seen again, C3 what it contradicts falls. True when anything changed. */
    public synchronized boolean see(Grammar.Triple t, int sightings, long now) {
        Row same = null;
        for (int i = all.size() - 1; i >= 0; i--) {
            Row k = all.get(i);
            if (same(k.fact.subject, t.subject) && k.fact.relation.equals(t.relation) && same(k.fact.object, t.object)) {
                same = k;
            } else if (opposes(k.fact, t)) {
                k.n = Confidence.down(k.n);
                if (k.n == 0) {
                    changes++;
                    all.remove(i);
                }
            }
        }
        if (same != null) {
            same.n = Confidence.up(same.n);
            same.confirmed = now;
        } else {
            changes++;
            all.add(new Row(t, Confidence.first(sightings), now));
        }
        return true;
    }

    /**
     * Two facts that cannot both be true: the same subject and relation with a different object, for a relation that
     * has one answer (born on/in, founded in, invented by, capital of).
     */
    public static boolean opposes(Grammar.Triple a, Grammar.Triple b) {
        if (!same(a.subject, b.subject) || !a.relation.equals(b.relation) || same(a.object, b.object)) {
            return false;
        }
        String r = a.relation;
        if (r.matches("because|because of|so that|in order to") || r.startsWith("way ")) {
            return false; // a thing can have more than one reason: a second one adds, it doesn't contradict
        }
        return r.startsWith("born ") || r.endsWith(" in") && a.object.matches(".*\\d{3,4}.*") && b.object.matches(".*\\d{3,4}.*")
                || r.endsWith(" by") || r.endsWith(" of") && !r.equals("part of") && !r.equals("one of");
    }

    private int weakest() {
        int w = 0;
        for (int i = 1; i < all.size(); i++) {
            if (all.get(i).n < all.get(w).n) {
                w = i;
            }
        }
        return w;
    }

    public static boolean same(String a, String b) {
        return norm(a).equals(norm(b));
    }

    static String norm(String s) {
        // a plural's s goes ("cats" is "cat"), but never a name's ("James" stays James): names are written with a capital
        return (s == null ? "" : s).replaceAll("\\b(\\p{Ll}\\p{L}+?)s\\b", "$1").toLowerCase(Locale.US).replaceFirst("^(the|a|an)\\s+", "").replaceAll("[^\\p{L}\\p{N} ]", "")
                .replaceAll("\\s+", " ").trim();
    }

    /** True when a fact's subject names what was asked about ("Microsoft" for "Microsoft Corporation"). */
    static boolean names(String fact, String asked) {
        String f = norm(fact), a = norm(asked);
        return !a.isEmpty() && (f.equals(a) || f.startsWith(a + " ") || a.startsWith(f + " ") && f.length() > 3);
    }

    /**
     * The answer to a question as a sentence, from the strongest fact that answers it (C7), or null when no fact of
     * strength 2 answers it. Two different answers within 1 of each other: both are given and Ibiko asks which is
     * right (C8).
     */
    public synchronized String answer(String question) {
        Grammar.Parse p = Grammar.parse(question);
        last = null;
        if (p.intent != Grammar.Intent.QUESTION && p.intent != Grammar.Intent.COMMAND) {
            return null;
        }
        Row best = null, second = null;
        String bestSaid = null, secondSaid = null;
        // by word id: only the facts whose subject or object the question names are read (newest first, as before)
        List<Row> read = pulled(question);
        lastRead = read.size();
        for (Row r : read) {
            String said = match(p, r.fact);
            if (said == null) {
                continue;
            }
            if (best == null || r.n > best.n) {
                if (best != null && !said.equals(bestSaid)) {
                    second = best;
                    secondSaid = bestSaid;
                }
                best = r;
                bestSaid = said;
            } else if (!said.equals(bestSaid) && (second == null || r.n > second.n)) {
                second = r;
                secondSaid = said;
            }
        }
        if (best == null || !Confidence.answers(best.n)) {
            return null;
        }
        if (second != null && Confidence.tie(best.n, second.n)) {
            return "I've read two answers: " + bestSaid + " Or: " + secondSaid + " Which is right?";
        }
        last = best;
        return bestSaid;
    }

    /** True when a fact of strength 2 or more answers {@code question} plainly (the last answer is kept). */
    public synchronized boolean knows(String question) {
        Row keep = last;
        String a = answer(question);
        last = keep;
        return a != null && !a.startsWith("I've read two answers");
    }

    /** The fact behind the last answer, or null. */
    public synchronized Grammar.Triple lastAnswered() {
        return last == null ? null : last.fact;
    }

    /** C4: the pilot accepted the last answer. */
    public synchronized void accepted() {
        if (last != null) {
            last.n = Confidence.up(last.n);
            last.confirmed = System.currentTimeMillis();
            save();
        }
    }

    /** C5: the pilot corrected the last answer; it is dropped at 0. */
    public synchronized void corrected() {
        if (last != null) {
            last.n = Confidence.down(last.n);
            if (last.n == 0) {
                changes++;
                all.remove(last);
            }
            last = null;
            save();
        }
    }

    /**
     * The review pass: C6 decay of facts unconfirmed for 30 days (their clock restarts), and duplicates merged (the
     * same subject, relation and object written differently: strengths added, capped). How many changed.
     */
    public synchronized int review(long now) {
        int changed = 0;
        for (int i = all.size() - 1; i >= 0; i--) {
            Row r = all.get(i);
            int n = Confidence.decayed(r.n, r.confirmed, now);
            if (n != r.n) {
                changed++;
                r.n = n;
                r.confirmed = now;
                if (n == 0) {
                    changes++;
                    all.remove(i);
                }
            }
        }
        for (int i = all.size() - 1; i >= 0; i--) {
            Row r = all.get(i);
            for (int j = 0; j < i; j++) {
                Row k = all.get(j);
                if (same(k.fact.subject, r.fact.subject) && k.fact.relation.equals(r.fact.relation) && same(k.fact.object, r.fact.object)) {
                    k.n = Math.min(Confidence.CAP, k.n + r.n);
                    k.confirmed = Math.max(k.confirmed, r.confirmed);
                    changes++;
                    all.remove(i);
                    changed++;
                    break;
                }
            }
        }
        if (changed > 0) {
            save();
        }
        return changed;
    }

    /** The strength of a fact, 0 when not known. */
    public synchronized int strength(String subject, String relation, String object) {
        for (Row r : all) {
            if (same(r.fact.subject, subject) && r.fact.relation.equals(relation) && same(r.fact.object, object)) {
                return r.n;
            }
        }
        return 0;
    }

    /** Every fact with its strength, oldest first (copies). */
    public synchronized List<Row> rows() {
        List<Row> out = new ArrayList<Row>();
        for (Row r : all) {
            out.add(new Row(r.fact, r.n, r.confirmed));
        }
        return out;
    }

    /** The sentence formula: a fact that answers the parse, said as a sentence; or null. */
    static String match(Grammar.Parse p, Grammar.Triple t) {
        String rel = t.relation;
        switch (p.wants) {
            case PERSON:
            case THING:
                // who invented the telephone: (telephone, invent by, Bell) → "Bell invented the telephone."
                if (!p.verb.isEmpty() && !p.verb.equals("be") && p.subject.isEmpty() && rel.equals(p.verb + " by") && names(t.subject, p.object)) {
                    return sentence(t.object + " " + t.surface + " " + article(p.object, t.subject) + ".");
                }
                // who founded X (F2 reads "who did X found"? no: F3) / what is X
                if (p.verb.equals("be") && rel.equals("is") && names(t.subject, p.subject)) {
                    return sentence(noun(t.subject) + " " + t.surface + " " + t.object + ".");
                }
                if (p.verb.equals("be") && rel.endsWith(" of") && names(t.subject, p.subject)) {
                    return sentence(t.subject + " is the " + rel.substring(0, rel.length() - 3) + " of " + t.object + ".");
                }
                if (p.verb.equals("be") && rel.endsWith(" of") && p.subject.toLowerCase(Locale.US).startsWith(rel.substring(0, rel.length() - 3) + " of ")
                        && names(t.object, p.subject.substring(rel.length()))) {
                    return sentence(t.subject + " is the " + rel.substring(0, rel.length() - 3) + " of " + t.object + ".");
                }
                return null;
            case TIME:
                if (!p.verb.isEmpty() && names(t.subject, p.subject.isEmpty() ? p.object : p.subject)
                        && (rel.equals(p.verb + " in") || p.verb.equals("bear") && rel.equals("born on") || p.verb.equals("born") && rel.equals("born on"))) {
                    return sentence(t.subject + " was " + t.surface + (rel.startsWith("born") ? " on " : " in ") + t.object + ".");
                }
                return null;
            case PLACE:
                if (names(t.subject, p.subject) && (rel.equals("born in") && (p.verb.equals("bear") || p.verb.equals("born"))
                        || !p.verb.isEmpty() && rel.equals(p.verb + " in") && !t.object.matches("\\d{4}"))) {
                    return sentence(t.subject + " was " + t.surface + " in " + t.object + ".");
                }
                return null;
            default:
                return null;
        }
    }

    /** "the telephone" as the question had it, else the fact's own words. */
    private static String article(String asked, String fact) {
        String a = asked == null ? "" : asked.trim();
        return a.isEmpty() ? fact : (Character.isUpperCase(a.charAt(0)) ? a : "the " + a);
    }

    /** A common noun opening a sentence takes its article: "quasar" → "a quasar"; a name stays as it is. */
    static String noun(String subject) {
        String n = subject.trim();
        if (n.isEmpty() || Character.isUpperCase(n.charAt(0)) || Character.isDigit(n.charAt(0))) {
            return n;
        }
        return ("aeiou".indexOf(Character.toLowerCase(n.charAt(0))) >= 0 ? "an " : "a ") + n;
    }

    static String sentence(String s) {
        String t = s.replaceAll("\\s+", " ").trim();
        return t.isEmpty() ? t : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /** The answer to {@code question} from one fact, said as a sentence, or null. */
    public String answerFrom(String question, Grammar.Triple t) {
        return match(Grammar.parse(question), t);
    }

    /**
     * G8 (formulas/Truth): one sentence judged against the facts held firmly (strength 3 or more): TRUE when one says
     * the same, FALSE when one with a single answer says otherwise, UNKNOWN otherwise.
     */
    public synchronized ai.ibiko.ibiko1.formulas.Truth.Checked check(String sentence) {
        if (!ai.ibiko.ibiko1.formulas.Truth.claims(sentence)) {
            return ai.ibiko.ibiko1.formulas.Truth.Checked.unknown(sentence);
        }
        for (Grammar.Triple t : Grammar.facts(sentence, null)) {
            List<Row> pulled = pulled(t.subject); // the facts about this subject, by its word id
            pulled.sort((a, b) -> Integer.compare(a.pos, b.pos)); // oldest first, as before
            for (Row r : pulled) {
                if (r.n < 3) {
                    continue;
                }
                if (same(r.fact.subject, t.subject) && r.fact.relation.equals(t.relation) && same(r.fact.object, t.object)) {
                    return new ai.ibiko.ibiko1.formulas.Truth.Checked(ai.ibiko.ibiko1.formulas.Truth.Verdict.TRUE, sentence, null, "learned and seen again");
                }
                if (opposes(r.fact, t)) {
                    String q = question(r.fact);
                    String fix = q == null ? null : answerFrom(q, r.fact);
                    return new ai.ibiko.ibiko1.formulas.Truth.Checked(ai.ibiko.ibiko1.formulas.Truth.Verdict.FALSE, sentence,
                            fix != null ? fix : r.fact.subject + " " + r.fact.relation + " " + r.fact.object + ".", "learned and seen again");
                }
            }
        }
        return ai.ibiko.ibiko1.formulas.Truth.Checked.unknown(sentence);
    }

    /** Every fact, oldest first. */
    public synchronized List<Grammar.Triple> all() {
        List<Grammar.Triple> out = new ArrayList<Grammar.Triple>();
        for (Row r : all) {
            out.add(r.fact);
        }
        return out;
    }

    /** A question each fact answers, by the focus formulas in reverse ("Who invented the telephone?"), or null. */
    public static String question(Grammar.Triple t) {
        String r = t.relation;
        if (r.equals("is") || r.endsWith(" of")) {
            return "What is " + noun(t.subject) + "?";
        }
        if (r.equals("born in")) {
            return "Where was " + t.subject + " born?";
        }
        if (r.equals("born on")) {
            return "When was " + t.subject + " born?";
        }
        if (r.endsWith(" by")) {
            return "Who " + t.surface + " " + (Character.isUpperCase(t.subject.charAt(0)) ? t.subject : "the " + t.subject) + "?";
        }
        if (r.endsWith(" in")) {
            return (t.object.matches(".*\\d{4}.*") ? "When" : "Where") + " was " + t.subject + " " + t.surface + "?";
        }
        return null;
    }

    /** Forgets one fact. */
    public synchronized void forget(Grammar.Triple t) {
        for (int i = all.size() - 1; i >= 0; i--) {
            Grammar.Triple k = all.get(i).fact;
            if (same(k.subject, t.subject) && k.relation.equals(t.relation) && same(k.object, t.object)) {
                changes++;
                all.remove(i);
            }
        }
        last = null;
        save();
    }

    public synchronized void clear() {
        changes++;
        all.clear();
        last = null;
        save();
    }

    private void load() {
        if (file == null || !file.isFile()) {
            return;
        }
        try {
            long then = file.lastModified();
            for (String line : ai.ibiko.learn.CodeFile.lines(file)) {
                String[] p = line.split("\t", -1);
                if (p.length < 3) {
                    continue;
                }
                // older lines (3 or 4 columns) load as strength 1, confirmed when the file was last written
                int n = 1;
                long at = then;
                if (p.length >= 6) {
                    try {
                        n = Math.max(1, Math.min(Confidence.CAP, Integer.parseInt(p[4].trim())));
                        at = Long.parseLong(p[5].trim());
                    } catch (NumberFormatException e) {
                        n = 1;
                    }
                }
                changes++;
                all.add(new Row(new Grammar.Triple(p[0], p[1], p[2], p.length >= 4 ? p[3] : p[1]), n, at));
            }
        } catch (IOException e) {
            changes++;
            all.clear();
            ai.ibiko.learn.SafeFile.keepAside(file); // the next save writes what is left: the old file is kept first
        }
    }

    static String oneLine(String s) {
        return s == null ? "" : s.replaceAll("[\\t\\r\\n]+", " ");
    }

    private void save() {
        if (file == null) {
            return;
        }
        StringBuilder b = new StringBuilder();
        for (Row r : all) {
            Grammar.Triple t = r.fact;
            // a tab or a line break inside a fact would split its row: each field is kept on one line
            b.append(oneLine(t.subject)).append('\t').append(oneLine(String.valueOf(t.relation))).append('\t').append(oneLine(t.object))
                    .append('\t').append(oneLine(t.surface)).append('\t').append(r.n).append('\t').append(r.confirmed).append('\n');
        }
        try {
            if (file.getParentFile() != null) {
                file.getParentFile().mkdirs();
            }
            ai.ibiko.learn.CodeFile.write(file, b.toString()); // whole or not at all: a crash mid-save cut it
        } catch (IOException ignored) {
            // kept in memory for this run
        }
    }
}
