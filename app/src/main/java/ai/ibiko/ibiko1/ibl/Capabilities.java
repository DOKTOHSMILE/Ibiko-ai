package ai.ibiko.ibiko1.ibl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ai.ibiko.ibiko1.ibl.Ibl.Call;
import ai.ibiko.ibiko1.ibl.Ibl.Level;

/**
 * The capabilities IBL programs run on: Ibiko's own understanding (language/), maths, knowledge, verification and
 * learning, and the model only when it is called. Each is registered with how far it reaches: reading, changing
 * Ibiko's own memory, or acting outside it. Pure Java: the brain is reached through {@link Brain}.
 */
public final class Capabilities {
    private Capabilities() {
    }

    /** What the brain answers (the phone's dictionary, facts and model; small stand-ins in tests). */
    public interface Brain {
        /** A word's meaning from the dictionary, or null. */
        String define(String word);

        /** A fact from what Ibiko holds, or null. */
        String fact(String question);

        /** Whether a statement is checked true (TRUE), checked false (FALSE), or can't be checked (null). */
        Boolean check(String statement);

        /** The model's answer to a request with its context, or null when no model can be asked now. */
        String model(String request, String context);

        /** Keeps something learned as a candidate (not trusted until confirmed); false when it wasn't kept. */
        boolean learn(String content);

        /**
         * A model's verdict on one criterion rules can't check ("clear"): "PASS: why" or "FAIL: why", or null when no
         * model judge can be asked. It should not be the model that wrote the response.
         */
        default String judge(String criterion, String facts, String response) {
            return null;
        }

        /** What Ibiko knows for certain about each sentence of a text ({@link Judge.Known}); empty by default. */
        default List<String[]> known(String text) {
            return new ArrayList<String[]>();
        }
    }

    private static final Pattern PERCENT = Pattern.compile("(-?\\d+(?:\\.\\d+)?)\\s*(?:%|percent|per cent)\\s*(?:of\\s+)?(-?\\d+(?:[.,]\\d+)*)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?");
    private static final Pattern DEFINE = Pattern.compile("(?i)^\\s*(?:what does|what's the meaning of|what is the meaning of|define|meaning of)\\s+"
            + "[\"“']?([\\p{L}'-]+)[\"”']?(?:\\s+mean)?\\s*[?.!]*\\s*$");
    private static final Pattern PRONOUN = Pattern.compile("(?i)\\b(he|she|it|they|him|her|them|his|hers|its|their)\\b");
    private static final Pattern NAME = Pattern.compile("\\b\\p{Lu}[\\p{L}]+\\b");

    /** The standard set, on a brain. */
    public static Ibl.Registry standard(final Brain brain) {
        Ibl.Registry r = new Ibl.Registry();
        r.add("UNDERSTAND", Level.READ, a -> understand(String.valueOf(a.subject)));
        r.add("IDENTIFY", Level.READ, a -> understand(String.valueOf(a.subject)).get("type"));
        r.add("CLASSIFY", Level.READ, a -> a.subject instanceof Map ? ((Map<?, ?>) a.subject).get("type")
                : understand(String.valueOf(a.subject)).get("type"));
        r.add("EXTRACT", Level.READ, a -> extract(a));
        r.add("PARSE", Level.READ, a -> {
            ai.ibiko.ibiko1.language.SentenceForm.Form f = ai.ibiko.ibiko1.language.SentenceForm.read(String.valueOf(a.subject));
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("structure", f.structure.name().toLowerCase(Locale.ROOT));
            m.put("function", f.function.name().toLowerCase(Locale.ROOT));
            m.put("tense", f.tense == null ? null : f.tense.name);
            m.put("said", f.said());
            return m;
        });
        r.add("RESOLVE", Level.READ, a -> {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            Object list = a.vars.get("entity_list");
            List<?> candidates = list instanceof List ? (List<?>) list : new ArrayList<Object>();
            m.put("pronoun", a.subject);
            m.put("candidates", candidates);
            m.put("confidence", candidates.isEmpty() ? 0.0 : 1.0 / candidates.size()); // two people: 0.5, ambiguous
            return m;
        });
        r.add("ANALYZE", Level.READ, a -> a.subject);
        r.add("SCORE", Level.READ, a -> a.subject);
        r.add("PERCENTAGE", Level.READ, a -> percentage(num(a.with.get(0)), num(a.with.get(1))));
        r.add("MATH.PERCENTAGE", Level.READ, a -> percentage(num(a.with.get(0)), num(a.with.get(1))));
        r.add("RETRIEVE", Level.READ, a -> retrieve(a, brain));
        r.add("SEARCH", Level.READ, a -> retrieve(a, brain));
        r.add("LOOKUP", Level.READ, a -> retrieve(a, brain));
        r.add("VERIFY", Level.READ, a -> verify(a, brain));
        r.add("CHECK", Level.READ, a -> verify(a, brain));
        r.add("REASON", Level.READ, a -> {
            Object k = a.using != null ? a.using : a.subject;
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("answer", k instanceof Map ? ((Map<?, ?>) k).get("answer") : k);
            // the conclusion keeps where its evidence came from, so VERIFY can say how sure it is
            Object from = k instanceof Map ? ((Map<?, ?>) k).get("source") : null;
            m.put("source", from != null ? from : "reasoned from what was retrieved");
            return m;
        });
        r.add("INFER", Level.READ, a -> a.using != null ? a.using : a.subject);
        r.add("COMPARE", Level.READ, a -> {
            Object x = a.subject, y = a.with.isEmpty() ? null : a.with.get(0);
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("same", x == null ? y == null : String.valueOf(x).equalsIgnoreCase(String.valueOf(y)));
            if (x != null && y != null && num(x) != null && num(y) != null) {
                m.put("difference", num(x) - num(y));
            }
            return m;
        });
        r.add("GENERATE", Level.READ, a -> explain(a));
        r.add("JUDGE", Level.READ, a -> {
            StringBuilder facts = new StringBuilder();
            for (Object w : a.with) {
                facts.append(facts.length() == 0 ? "" : " • ").append(Ibl.show(w));
            }
            Object criteria = a.using != null ? a.using : a.forWhat;
            return Judge.judge(Ibl.show(a.subject), facts.toString(), criteria == null ? null : String.valueOf(criteria), brain::judge,
                    brain::known);
        });
        r.add("MODEL", Level.READ, a -> {
            String request = a.forWhat != null ? String.valueOf(a.forWhat) : String.valueOf(a.subject);
            StringBuilder context = new StringBuilder();
            for (Object w : a.with) {
                context.append(Ibl.show(w)).append('\n');
            }
            String said = brain.model(request, context.toString().trim());
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("answer", said);
            m.put("source", "model");
            m.put("available", said != null);
            a.vars.put("model", m); // model.answer, model.result
            m.put("result", said);
            return m;
        });
        r.add("DEEPTHINK", Level.READ, a -> {
            String said = brain.model("Think it through step by step, check it, then answer: " + Ibl.show(a.vars.get("user_question")), "");
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("answer", said);
            a.vars.put("revised_answer", m);
            return m;
        });
        r.add("CREATE", Level.READ, a -> {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("steps", a.from != null ? a.from : a.subject);
            m.put("status", "candidate");
            a.vars.put("procedure", m);
            return m;
        });
        r.add("TEST", Level.READ, a -> {
            // a procedure is trusted only on examples it was actually run on: none given, none passed
            Map<String, Object> m = a.subject instanceof Map ? new LinkedHashMap<String, Object>(cast(a.subject)) : new LinkedHashMap<String, Object>();
            Object examples = a.on;
            m.put("accuracy", examples instanceof List && !((List<?>) examples).isEmpty() ? m.getOrDefault("accuracy", 0.0) : 0.0);
            a.vars.put("procedure", m);
            return m;
        });
        r.add("STORE", Level.WRITE, a -> {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("stored", brain.learn(Ibl.show(a.subject)));
            return m;
        });
        r.add("CAPTURE", Level.WRITE, a -> {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("stored", brain.learn(Ibl.show(a.subject)));
            return m;
        });
        r.add("VALIDATE", Level.READ, a -> verify(a, brain));
        return r;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Object o) {
        return (Map<String, Object>) o;
    }

    /** What a question is, for the main route to pick a procedure. */
    public static Map<String, Object> understandForRoute(String text) {
        return understand(text);
    }

    /** What a question is, and the parts a program asks for. */
    static Map<String, Object> understand(String text) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("text", text);
        List<Object> numbers = new ArrayList<Object>();
        Matcher n = NUMBER.matcher(text.replaceAll("(?<=\\d),(?=\\d{3})", ""));
        while (n.find()) {
            numbers.add(Double.parseDouble(n.group()));
        }
        m.put("numbers", numbers);
        Matcher j = Pattern.compile("(?is)response:\\s*(.+?)\\s*facts:\\s*(.+?)(?:\\s*criteria:\\s*(.+))?$").matcher(text.trim());
        if (j.find()) {
            m.put("type", "judge");
            m.put("response", j.group(1).trim());
            m.put("facts", j.group(2).trim());
            m.put("criteria", j.group(3) == null ? "accurate, supported" : j.group(3).trim());
            return m;
        }
        Matcher p = PERCENT.matcher(text);
        Matcher d = DEFINE.matcher(text);
        if (p.find()) {
            m.put("type", "percentage");
            m.put("percentage", Double.parseDouble(p.group(1)));
            m.put("base_value", Double.parseDouble(p.group(2).replace(",", "")));
        } else if (d.matches()) {
            m.put("type", "definition");
            m.put("target_word", d.group(1).toLowerCase(Locale.ROOT));
        } else {
            ai.ibiko.ibiko1.language.Pragmatics.Reading r = ai.ibiko.ibiko1.language.Pragmatics.read(text, null);
            m.put("type", r.act.equals("question") ? "question" : r.act);
        }
        m.put("act", ai.ibiko.ibiko1.language.Pragmatics.read(text, null).act);
        return m;
    }

    private static Object extract(Call a) {
        if (a.subject != null) {
            return a.subject; // EXTRACT task.percentage: the part named
        }
        String text = null;
        for (Object v : a.vars.values()) {
            if (v instanceof String) {
                text = (String) v;
                break;
            }
        }
        if (text == null) {
            return null;
        }
        String what = a.subjectName.toLowerCase(Locale.ROOT);
        List<Object> out = new ArrayList<Object>();
        if (what.startsWith("pronoun")) {
            Matcher m = PRONOUN.matcher(text);
            while (m.find()) {
                out.add(m.group(1).toLowerCase(Locale.ROOT));
            }
        } else if (what.startsWith("entit") || what.startsWith("name")) {
            Matcher m = NAME.matcher(text);
            boolean first = true;
            while (m.find()) {
                if (!first || !m.group().matches("The|A|An|I|It|He|She|They|What|Who")) {
                    out.add(m.group());
                }
                first = false;
            }
        } else if (what.startsWith("number")) {
            out.addAll(cast(understand(text)).get("numbers") instanceof List ? (List<?>) understand(text).get("numbers") : new ArrayList<Object>());
        } else {
            return understand(text).get(what);
        }
        return out;
    }

    private static Map<String, Object> percentage(Double p, Double base) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        if (p == null || base == null) {
            m.put("value", null);
            m.put("error", "a percentage and a number are needed");
            return m;
        }
        BigDecimal v = BigDecimal.valueOf(p).multiply(BigDecimal.valueOf(base)).divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP).stripTrailingZeros();
        m.put("value", v.doubleValue());
        m.put("percentage", p);
        m.put("base_value", base);
        return m;
    }

    private static Object retrieve(Call a, Brain brain) {
        String source = a.subjectName.toLowerCase(Locale.ROOT);
        String key = null;
        Matcher w = Pattern.compile("^\\s*\\w+\\s*==\\s*(.+)$").matcher(a.whereText == null ? "" : a.whereText);
        if (w.matches()) {
            key = Ibl.show(Ibl.value(w.group(1), a.vars));
        }
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        if (source.contains("dictionary")) {
            String def = key == null ? null : brain.define(key);
            if (def == null) {
                return null; // IF definition EXISTS: it doesn't
            }
            m.put("answer", def);
            m.put("source", "dictionary");
            m.put("confidence", 1.0);
            return m;
        }
        if (source.contains("procedure")) {
            return null; // learned procedures are kept by the app; none here yet
        }
        Object q = a.vars.get("user_question");
        String question = key != null ? key : q == null ? null : String.valueOf(q);
        String fact = question == null ? null : brain.fact(question);
        m.put("answer", fact);
        m.put("source", fact == null ? "none" : "Ibiko's knowledge");
        m.put("confidence", fact == null ? 0.0 : 0.95);
        return m;
    }

    private static Map<String, Object> verify(Call a, Brain brain) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        String using = a.using == null ? (a.vars.containsKey("__using") ? "" : "") : String.valueOf(a.using);
        Object s = a.subject;
        if ("MATH.RECALCULATE".equalsIgnoreCase(String.valueOf(a.using)) || "MATH.RECALCULATE".equalsIgnoreCase(using)
                || s instanceof Map && ((Map<?, ?>) s).containsKey("percentage")) {
            Map<?, ?> r = s instanceof Map ? (Map<?, ?>) s : null;
            Double p = r == null ? null : num(r.get("percentage")), base = r == null ? null : num(r.get("base_value")), v = r == null ? null : num(r.get("value"));
            boolean ok = p != null && base != null && v != null && (base == 0
                    ? Math.abs(v) < 1e-9 // any percent of 0 is 0
                    : Math.abs(v * 100 / base - p) < 1e-6 * Math.max(1, Math.abs(p)));
            m.put("verified", ok);
            m.put("method", "recalculated: " + Ibl.show(v) + " is " + Ibl.show(p) + "% of " + Ibl.show(base));
            return m;
        }
        String claim = s instanceof Map ? String.valueOf(((Map<?, ?>) s).get("answer")) : String.valueOf(s);
        if (s instanceof Map && ("dictionary".equals(((Map<?, ?>) s).get("source")) || "Ibiko's knowledge".equals(((Map<?, ?>) s).get("source")))
                && ((Map<?, ?>) s).get("answer") != null) {
            m.put("verified", true);
            m.put("method", "taken from Ibiko's own " + ((Map<?, ?>) s).get("source"));
            return m;
        }
        Boolean checked = claim == null || "null".equals(claim) ? null : brain.check(claim);
        m.put("verified", Boolean.TRUE.equals(checked));
        m.put("method", checked == null ? "could not be checked: unverified" : checked ? "checked against what Ibiko holds" : "contradicted by what Ibiko holds");
        return m;
    }

    private static String explain(Call a) {
        Object using = a.using;
        List<Object> parts = new ArrayList<Object>();
        if (using != null) {
            parts.add(using);
        }
        for (String n : Ibl.split(a.vars.containsKey("__") ? "" : "")) {
            parts.add(n);
        }
        Object p = a.vars.get("percentage"), base = a.vars.get("base_value"), r = a.vars.get("result");
        if (p != null && base != null && r != null) {
            return grouped(p) + "% of " + grouped(base) + ": " + grouped(p) + " ÷ 100 × " + grouped(base) + " = " + grouped(r) + ".";
        }
        return Ibl.show(using);
    }

    /** A number as people write it: 1,250 and 87.5, not 1250.0. */
    static String grouped(Object o) {
        Double d = num(o);
        if (d == null) {
            return Ibl.show(o);
        }
        java.text.DecimalFormat f = new java.text.DecimalFormat("#,##0.##########", java.text.DecimalFormatSymbols.getInstance(Locale.US));
        return f.format(d);
    }

    static Double num(Object o) {
        if (o instanceof Number) {
            return ((Number) o).doubleValue();
        }
        if (o instanceof Map && ((Map<?, ?>) o).get("value") instanceof Number) {
            return ((Number) ((Map<?, ?>) o).get("value")).doubleValue();
        }
        try {
            return o == null ? null : Double.parseDouble(String.valueOf(o).replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
