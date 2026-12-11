package ai.ibiko.ibiko1;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import ai.ibiko.ibiko1.formulas.Grammar;
import ai.ibiko.ibiko1.formulas.Truth;
import ai.ibiko.ibiko1.language.PhrasalVerbs;

/**
 * A training set made from what Ibiko knows for certain, not from chats alone: the answers the pilot confirmed, the
 * built-in facts (each question asked of the real reader and kept only when it answers with the fact), the facts read
 * and the words learned, the sayings, the phrasal verbs, the figures of speech, percentages with their working, and
 * truth corrections ("Is it true that the capital of Nigeria is Lagos?" → "No…"). Every answer is checked by Truth over
 * Ibiko's trusted sources before it is kept: one it finds false is dropped. Questions are never repeated.
 *
 * <p>One chat a line ({"messages": [...]}), the format the Colab notebook (tools/train_adapter.ipynb) reads. Given a
 * second stream, about one example in twenty (chosen by the question, so the same each time) goes there instead: a test
 * set never trained on. Plain text: the trainer tokenizes it with the model's own tokenizer.
 */
public final class TrainingSet {
    /** How many examples one source gave: kept, dropped by the checks, and repeats skipped. */
    public static final class Count {
        public int kept, held, dropped, repeated;

        @Override
        public String toString() {
            return kept + " kept" + (held > 0 ? ", " + held + " held back" : "") + (dropped > 0 ? ", " + dropped + " dropped by the checks" : "")
                    + (repeated > 0 ? ", " + repeated + " repeats" : "");
        }
    }

    /** At most this many built-in facts of one kind (capital, population…), so no one kind drowns the rest. */
    public static int perKind = 1500;

    /** How far the export is: the part being made, the percent done, and how many examples are written so far. */
    public interface Progress {
        void at(String part, int percent, int written);
    }

    private Progress progress;
    private String part = "";
    private int from, to, written;
    private long lastShown;

    /** Tells {@code p} how far it is as it goes (null: nobody listens). */
    public TrainingSet listen(Progress p) {
        progress = p;
        return this;
    }

    /** A new part, taking the export from {@code fromPercent} to {@code toPercent}. */
    private void part(String name, int fromPercent, int toPercent) {
        part = name;
        from = fromPercent;
        to = toPercent;
        lastShown = 0;
        tick(0, 1);
    }

    /** {@code i} of {@code n} of this part done: shown at most every tenth of a second. */
    private void tick(int i, int n) {
        if (progress == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (i != 0 && i < n && now - lastShown < 100) {
            return;
        }
        lastShown = now;
        progress.at(part, from + (int) ((long) (to - from) * Math.min(i, n) / Math.max(1, n)), written);
    }

    private final OutputStream train, test;
    private final List<Truth.Witness> witnesses;
    private final Set<String> asked = new HashSet<String>();
    public final Map<String, Count> report = new LinkedHashMap<String, Count>();

    /**
     * @param train     where the training examples go
     * @param test      where the held-back examples go, or null to keep them all in {@code train}
     * @param witnesses Ibiko's trusted sources ({@link Ibiko1#witnesses()}); empty to skip the truth check
     */
    public TrainingSet(OutputStream train, OutputStream test, List<Truth.Witness> witnesses) {
        this.train = train;
        this.test = test;
        this.witnesses = witnesses == null ? new ArrayList<Truth.Witness>() : witnesses;
    }

    /** Every source the brain holds; how many examples were written in all. */
    public static TrainingSet write(Ibiko1 brain, OutputStream train, OutputStream test) throws IOException {
        TrainingSet set = new TrainingSet(train, test, brain.witnesses());
        set.confirmed(brain.knowledge());
        set.builtIn(Ibiko1.builtIn());
        set.facts(brain.facts());
        set.words(brain.lexicon());
        set.sayings(brain.expressions().all());
        set.phrasalVerbs();
        try {
            set.figures(TextCode.open(Plug.asset, "knowledge/language/figures.tsv"));
        } catch (RuntimeException ignored) {
            // none shipped here
        }
        set.percentages();
        set.corrections(Ibiko1.builtIn());
        return set;
    }

    /**
     * The same from the stores on disk, for the Settings export (no brain needed): the shipped sayings, and the built-in
     * facts as the truth check.
     */
    public static TrainingSet write(java.io.File brainDir, OutputStream out) throws IOException {
        return write(brainDir, out, null);
    }

    /** The same, telling {@code p} how far it is. */
    public static TrainingSet write(java.io.File brainDir, OutputStream out, Progress p) throws IOException {
        List<Truth.Witness> w = new ArrayList<Truth.Witness>();
        w.add(Ibiko1.builtIn()::check);
        TrainingSet set = new TrainingSet(out, null, w).listen(p);
        set.part("Confirmed answers", 0, 5);
        set.confirmed(Store.knowledge(brainDir));
        set.part("Built-in facts", 5, 45);
        set.builtIn(Ibiko1.builtIn());
        set.part("Facts read", 45, 65);
        set.facts(Store.facts(brainDir));
        set.part("Words learned", 65, 75);
        set.words(Store.lexicon(brainDir));
        set.part("Sayings", 75, 82);
        java.io.InputStream sayings = null;
        try {
            sayings = TextCode.open(Plug.asset, "knowledge/language/expressions.tsv");
        } catch (RuntimeException ignored) {
            // none shipped here
        }
        set.sayings(new ai.ibiko.ibiko1.formulas.Expressions(sayings).all());
        set.part("Phrasal verbs", 82, 85);
        set.phrasalVerbs();
        set.part("Figures of speech", 85, 88);
        try {
            set.figures(TextCode.open(Plug.asset, "knowledge/language/figures.tsv"));
        } catch (RuntimeException ignored) {
            // none shipped here
        }
        set.part("Percentages", 88, 90);
        set.percentages();
        set.part("Truth corrections", 90, 100);
        set.corrections(Ibiko1.builtIn());
        set.part("Done", 100, 100);
        return set;
    }

    public int total() {
        int n = 0;
        for (Count c : report.values()) {
            n += c.kept + c.held;
        }
        return n;
    }

    /** The report, one source a line. */
    public String summary() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Count> e : report.entrySet()) {
            b.append(e.getKey()).append(": ").append(e.getValue()).append('\n');
        }
        return b.append("in all: ").append(total()).append(" examples").toString();
    }

    // ---- the sources

    /** Answers the pilot confirmed: the most trusted, first. */
    public void confirmed(Knowledge knowledge) throws IOException {
        List<Knowledge.Fact> all = new ArrayList<Knowledge.Fact>(knowledge.confirmed());
        int i = 0;
        for (Knowledge.Fact f : all) {
            tick(i++, all.size());
            add("confirmed answers", f.question, f.answer);
        }
    }

    /** What to ask for each kind of built-in fact. */
    private static final Map<BuiltIn.About, String> ASK = new LinkedHashMap<BuiltIn.About, String>();

    static {
        ASK.put(BuiltIn.About.CAPITAL, "What is the capital of %s?");
        ASK.put(BuiltIn.About.CURRENCY, "What is the currency of %s?");
        ASK.put(BuiltIn.About.POPULATION, "What is the population of %s?");
        ASK.put(BuiltIn.About.CONTINENT, "Which continent is %s in?");
        ASK.put(BuiltIn.About.LANGUAGE, "What is the official language of %s?");
        ASK.put(BuiltIn.About.CALLING_CODE, "What is the calling code of %s?");
        ASK.put(BuiltIn.About.SYMBOL, "What is the chemical symbol of %s?");
        ASK.put(BuiltIn.About.NUMBER, "What is the atomic number of %s?");
        ASK.put(BuiltIn.About.MELT, "What is the melting point of %s?");
        ASK.put(BuiltIn.About.BOIL, "What is the boiling point of %s?");
        ASK.put(BuiltIn.About.STATE, "Which state is %s in?");
        ASK.put(BuiltIn.About.COUNTRY, "Which country is %s in?");
        ASK.put(BuiltIn.About.ELEVATION, "How high is %s?");
        ASK.put(BuiltIn.About.LENGTH, "How long is %s?");
        ASK.put(BuiltIn.About.BORN, "When was %s born?");
        ASK.put(BuiltIn.About.OCCUPATION, "What did %s do for a living?");
    }

    /** The built-in facts: each question asked of the real reader, kept only when its answer says the fact. */
    public void builtIn(BuiltIn facts) throws IOException {
        Map<BuiltIn.About, Integer> made = new LinkedHashMap<BuiltIn.About, Integer>();
        List<String> keys = new ArrayList<String>(facts.keys());
        int i = 0;
        for (String key : keys) {
            tick(i++, keys.size());
            for (Map.Entry<BuiltIn.About, String> ask : ASK.entrySet()) {
                List<String> values = facts.get(key, ask.getKey());
                Integer n = made.get(ask.getKey());
                if (values.isEmpty() || (n != null && n >= perKind)) {
                    continue;
                }
                String q = String.format(Locale.ROOT, ask.getValue(), facts.name(key));
                String a = facts.answer(q);
                String value = values.get(0).toLowerCase(Locale.ROOT);
                if (a == null || !a.toLowerCase(Locale.ROOT).contains(value.length() > 40 ? value.substring(0, 40) : value)) {
                    count("built-in facts").dropped++; // the reader doesn't answer it with the fact: not taught
                    continue;
                }
                if (add("built-in facts", q, a)) {
                    made.put(ask.getKey(), n == null ? 1 : n + 1);
                }
            }
        }
    }

    /** The facts Ibiko read: each asked by the focus formulas and answered by the sentence formula. */
    public void facts(Facts facts) throws IOException {
        List<Grammar.Triple> all = new ArrayList<Grammar.Triple>(facts.all());
        int i = 0;
        for (Grammar.Triple t : all) {
            tick(i++, all.size());
            String q = Facts.question(t);
            String a = q == null ? null : facts.answerFrom(q, t);
            if (a != null) {
                add("facts read", q, a);
            }
        }
    }

    public void words(Lexicon lexicon) throws IOException {
        List<Lexicon.Word> all = new ArrayList<Lexicon.Word>(lexicon.words());
        int i = 0;
        for (Lexicon.Word w : all) {
            tick(i++, all.size());
            add("words", "What does " + w.word + " mean?", w.said());
        }
    }

    /** The dictionary (WordNet): each word's most common meaning, and its synonyms and opposites. */
    public void dictionary(ai.ibiko.ibiko1.words.MeaningIndex index) throws IOException {
        if (index == null) {
            return;
        }
        Set<String> seen = new HashSet<String>();
        for (int id = 0; id < index.size(); id++) {
            ai.ibiko.ibiko1.words.MeaningIndex.Sense first = index.sense(id);
            if (first == null || first.word == null || !seen.add(first.word) || !first.word.matches("[a-z][a-z' -]{1,40}")) {
                continue;
            }
            String w = first.word;
            List<ai.ibiko.ibiko1.words.MeaningIndex.Sense> senses = index.senses(w);
            if (senses.isEmpty() || senses.get(0).definition == null || senses.get(0).definition.isEmpty()) {
                continue;
            }
            ai.ibiko.ibiko1.words.MeaningIndex.Sense s = senses.get(0);
            StringBuilder a = new StringBuilder("“" + w + "” (" + s.pos + ") means " + s.definition.replaceAll("[.;\\s]+$", "") + ".");
            if (senses.size() > 1 && senses.get(1).definition != null && !senses.get(1).definition.isEmpty()) {
                a.append(" It can also mean ").append(senses.get(1).definition.replaceAll("[.;\\s]+$", "")).append('.');
            }
            add("dictionary", "What does “" + w + "” mean?", a.toString());
            List<String> syn = new ArrayList<String>();
            for (String x : s.synonyms) {
                if (!x.equalsIgnoreCase(w) && syn.size() < 5) {
                    syn.add(x.replace('_', ' '));
                }
            }
            if (!syn.isEmpty()) {
                add("synonyms and opposites", "What is another word for “" + w + "”?",
                        "Other words for “" + w + "” are " + String.join(", ", syn) + ".");
            }
            if (!s.opposites.isEmpty()) {
                add("synonyms and opposites", "What is the opposite of “" + w + "”?",
                        "The opposite of “" + w + "” is “" + s.opposites.get(0).replace('_', ' ') + "”.");
            }
        }
    }

    /**
     * The encyclopedia (Simple English Wikipedia, CC BY-SA 4.0: share-alike, so the file made from it carries that
     * licence): each article's opening, as the answer to "What is X?".
     */
    public void encyclopedia(Encyclopedia e) throws IOException {
        for (int shard = 0; shard < Encyclopedia.SHARDS; shard++) {
            for (String key : e.subjects(shard)) {
                Encyclopedia.Article a = e.get(key);
                if (a == null || a.text == null || a.text.length() < 40) {
                    continue;
                }
                List<String> sentences = Truth.sentences(a.text);
                StringBuilder b = new StringBuilder();
                for (String s : sentences) {
                    if (b.length() > 0 && b.length() + s.length() > 400) {
                        break;
                    }
                    b.append(b.length() == 0 ? "" : " ").append(s);
                }
                if (b.length() > 0 && Character.isLowerCase(b.charAt(0))) {
                    b.insert(0, a.title + " "); // the opening is stored without its subject: "is a prefecture…"
                }
                if (b.length() >= 40) {
                    add("encyclopedia (CC BY-SA)", "Tell me about " + a.title + ".", b.toString());
                }
            }
        }
    }

    /** Sayings and idioms, Nigerian English ones too: phrase, meaning, note. */
    public void sayings(List<String[]> sayings) throws IOException {
        int i = 0;
        for (String[] s : sayings) {
            tick(i++, sayings.size());
            if (s[1] == null || s[1].trim().isEmpty()) {
                continue;
            }
            String meaning = s[1].trim().replaceAll("[.]+$", "");
            String note = s.length > 2 && s[2] != null && !s[2].trim().isEmpty() ? " " + capital(s[2].trim().replaceAll("[.]+$", "")) + "." : "";
            add("sayings", "What does “" + s[0] + "” mean?", "“" + capital(s[0]) + "” means " + meaning + "." + note);
        }
    }

    public void phrasalVerbs() throws IOException {
        for (Map.Entry<String, String> e : PhrasalVerbs.all().entrySet()) {
            add("phrasal verbs", "What does the phrasal verb “" + e.getKey() + "” mean?",
                    "“" + capital(e.getKey()) + "” means to " + e.getValue().replaceAll("[.]+$", "") + ".");
        }
    }

    /** knowledge/language/figures.tsv: kind, phrase, meaning. Only the rows that say what a phrase is and means. */
    public void figures(java.io.InputStream table) throws IOException {
        if (table == null) {
            return;
        }
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(table, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] f = line.split("\t", -1);
                if (line.startsWith("#") || f.length < 3 || f[2].trim().isEmpty()
                        || !f[0].matches("euphemism|hyperbole|metaphor|paradox|pun")) {
                    continue;
                }
                String kind = f[0], phrase = f[1].trim(), meaning = f[2].trim().replaceAll("[.]+$", "");
                add("figures of speech", "What does “" + phrase + "” mean, and what figure of speech is it?",
                        "“" + capital(phrase) + "” is " + (kind.matches("[aeiou].*") ? "an " : "a ") + kind + ". It means " + meaning + ".");
            }
        }
    }

    /** Percentages, worked out exactly, with the working shown. */
    public void percentages() throws IOException {
        String[] percents = {"5", "10", "12.5", "15", "20", "25", "30", "35", "40", "45", "50", "60", "75", "80", "90"};
        int[] bases = {40, 80, 120, 150, 240, 360, 400, 500, 640, 750, 840, 1200, 2500, 4000, 15000, 48000};
        int i = 0;
        for (String p : percents) {
            for (int base : bases) {
                BigDecimal r = new BigDecimal(p).multiply(BigDecimal.valueOf(base)).divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
                String result = grouped(r), b = grouped(BigDecimal.valueOf(base));
                String q = (i++ % 3 == 0 ? "Calculate " + p + " percent of " + b + "." : "What is " + p + "% of " + b + "?");
                add("percentages", q, p + "% of " + b + " is " + result + ". Working: " + p + " ÷ 100 × " + b + " = " + result + ".");
            }
        }
    }

    /**
     * Truth corrections: a capital stated wrongly is corrected, one stated rightly is confirmed, each only when the
     * built-in facts judge it so.
     */
    public void corrections(BuiltIn facts) throws IOException {
        List<String[]> capitals = new ArrayList<String[]>();
        for (String key : facts.keys()) {
            List<String> c = facts.get(key, BuiltIn.About.CAPITAL);
            if (c.size() == 1 && facts.get(key, BuiltIn.About.CURRENCY).size() > 0) { // a country, one capital
                capitals.add(new String[]{facts.name(key), c.get(0)});
            }
        }
        int n = capitals.size();
        for (int i = 0; i < n; i++) {
            tick(i, n);
            String country = capitals.get(i)[0], right = capitals.get(i)[1], wrong = capitals.get((i * 7 + 3) % n)[1];
            String rightly = "The capital of " + country + " is " + right + ".";
            if (!wrong.equalsIgnoreCase(right)) {
                String wrongly = "The capital of " + country + " is " + wrong + ".";
                Truth.Checked c = facts.check(wrongly);
                if (c.verdict == Truth.Verdict.FALSE) {
                    add("truth corrections", "Is it true that the capital of " + country + " is " + wrong + "?",
                            "No. " + rightly + (c.source == null ? "" : " (" + c.source + ")"));
                } else {
                    count("truth corrections").dropped++;
                }
            }
            if (i % 4 == 0) {
                Truth.Checked c = facts.check(rightly);
                if (c.verdict == Truth.Verdict.TRUE) {
                    add("truth corrections", "Is it true that the capital of " + country + " is " + right + "?", "Yes. " + rightly);
                } else {
                    count("truth corrections").dropped++;
                }
            }
        }
    }

    // ---- writing

    /** One example, unless it is a repeat or Truth finds something in it false; whether it was written. */
    boolean add(String source, String question, String answer) throws IOException {
        Count c = count(source);
        if (question == null || answer == null || question.trim().isEmpty() || answer.trim().isEmpty()) {
            c.dropped++;
            return false;
        }
        if (!asked.add(question.trim().toLowerCase(Locale.ROOT))) {
            c.repeated++;
            return false;
        }
        // a correction quotes the wrong claim by design; a built-in fact was just answered by the same facts the check
        // reads, so checking it again only cost time and memory
        if (!witnesses.isEmpty() && !source.equals("truth corrections") && !source.equals("built-in facts")) {
            try {
                for (Truth.Checked t : Truth.question(answer, witnesses)) {
                    if (t.verdict == Truth.Verdict.FALSE) {
                        c.dropped++;
                        return false;
                    }
                }
            } catch (RuntimeException unchecked) {
                c.dropped++; // every answer is checked before it is kept: one that couldn't be is not kept
                return false;
            }
        }
        boolean held = test != null && Math.floorMod(question.trim().toLowerCase(Locale.ROOT).hashCode(), 20) == 0;
        String l = "{\"messages\":[{\"role\":\"user\",\"content\":" + Training.quote(question.trim()) + "},{\"role\":\"assistant\",\"content\":"
                + Training.quote(answer.trim()) + "}]}\n";
        (held ? test : train).write(l.getBytes(StandardCharsets.UTF_8));
        written++;
        if (held) {
            c.held++;
        } else {
            c.kept++;
        }
        return true;
    }

    private Count count(String source) {
        Count c = report.get(source);
        if (c == null) {
            c = new Count();
            report.put(source, c);
        }
        return c;
    }

    static String grouped(BigDecimal d) {
        BigDecimal s = d.stripTrailingZeros();
        if (s.scale() < 0) {
            s = s.setScale(0);
        }
        java.text.DecimalFormat f = new java.text.DecimalFormat("#,##0.####", java.text.DecimalFormatSymbols.getInstance(Locale.US));
        return f.format(s);
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
