package ai.ibiko.ibiko1.ibl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * JUDGE: whether a response passes the criteria, given the facts. What rules can check is checked first, without a
 * model: the amounts, numbers, codes and names the response states must be the facts' own (accurate), and every one of
 * them must be found in the facts (supported). Only what rules can't judge (clear, polite, relevant, complete…) goes to
 * a model judge, which should not be the model that wrote the response. A model's verdict is evidence, not proof: it
 * says which it was. Pure Java.
 *
 * <pre>
 * JUDGE response WITH facts USING "clear, accurate, supported" INTO verdict
 * → {pass: true, score: 1.0, criteria: {accurate: {pass, how: "checked", reason}, …}}
 * </pre>
 */
public final class Judge {
    private Judge() {
    }

    /** A model asked to judge one criterion: "PASS: reason" or "FAIL: reason", or null when no model can be asked. */
    public interface ModelJudge {
        String judge(String criterion, String facts, String response);
    }

    /**
     * What Ibiko already knows for certain (formulas/Truth over its trusted sources): each sentence of a text as
     * {verdict TRUE/FALSE/UNKNOWN, sentence, correction, source}. Empty when nothing is known about it.
     */
    public interface Known {
        List<String[]> check(String text);
    }

    /** One criterion judged: pass (true/false, or null when it couldn't be judged), how, and why. */
    public static final class Verdict {
        public final String criterion, how, reason;
        public final Boolean pass;

        Verdict(String criterion, Boolean pass, String how, String reason) {
            this.criterion = criterion;
            this.pass = pass;
            this.how = how;
            this.reason = reason;
        }

        Map<String, Object> map() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("pass", pass);
            m.put("how", how);
            m.put("reason", reason);
            return m;
        }
    }

    private static final Pattern AMOUNT = Pattern.compile("([$€£₦]|NGN\\s?|USD\\s?)?\\s?(\\d{1,3}(?:,\\d{3})+|\\d+)(\\.\\d+)?\\s?(%|percent)?");
    private static final Pattern CODE = Pattern.compile("\\b[A-Z]{2,}-?\\d+[A-Z0-9-]*\\b");
    private static final Pattern NAME = Pattern.compile("\\b\\p{Lu}\\p{Ll}+(?:\\s\\p{Lu}\\p{Ll}+)*\\b");

    /** Whether a word is an ordinary word (a capital at a sentence's start doesn't make it a name); set by the app. */
    public static volatile java.util.function.Predicate<String> ordinary = w -> false;

    static final Set<String> COMMON = new java.util.HashSet<String>(java.util.Arrays.asList((
            "the a an this that these those it its we i you your our my his her their they he she there here full partial "
            + "refund refunds order orders payment your yes no all some any each every most many much more less please thank "
            + "thanks sorry dear hello hi good great we've i've you've it's that's there's what when where why how who which "
            + "if when while because so but and or not never always today tomorrow yesterday now then also only just "
            + "after before during since until total amount price cost fee balance account customer item items product "
            + "delivery shipping your invoice receipt request approved issued sent paid due done").split(" ")));

    private static boolean ordinaryWord(String w) {
        String l = w.toLowerCase(Locale.ROOT);
        return COMMON.contains(l) || ordinary.test(l);
    }

    /** Judges a response against facts on the criteria ("clear? accurate? supported?"). */
    public static Map<String, Object> judge(String response, String facts, String criteria, ModelJudge model) {
        return judge(response, facts, criteria, model, null);
    }

    /**
     * As {@link #judge(String, String, String, ModelJudge)}, and against what Ibiko knows for certain too: a sentence
     * Truth finds FALSE fails "accurate" (with the correction and its source), one it finds TRUE counts as supported.
     */
    public static Map<String, Object> judge(String response, String facts, String criteria, ModelJudge model, Known known) {
        String r = response == null ? "" : response, f = facts == null ? "" : facts;
        List<String[]> truth = new ArrayList<String[]>();
        if (known != null && !r.isEmpty()) {
            try {
                truth = known.check(r);
            } catch (RuntimeException ignored) {
                // what Ibiko knows can't be read now: the given facts alone
            }
        }
        List<Verdict> verdicts = new ArrayList<Verdict>();
        for (String c : criteria(criteria)) {
            verdicts.add(one(c, r, f, model, truth));
        }
        int judged = 0, passed = 0;
        Map<String, Object> each = new LinkedHashMap<String, Object>();
        boolean byModel = false;
        for (Verdict v : verdicts) {
            each.put(v.criterion, v.map());
            if (v.pass != null) {
                judged++;
                passed += v.pass ? 1 : 0;
                byModel |= v.how.equals("model");
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("pass", judged > 0 && passed == judged);
        out.put("score", judged == 0 ? 0.0 : (double) passed / judged);
        out.put("criteria", each);
        out.put("method", judged == 0 ? "nothing could be judged" : byModel ? "checked by rules, the rest by a model judge (evidence, not proof)"
                : "checked by rules against the facts");
        List<String> failed = new ArrayList<String>();
        for (Verdict v : verdicts) {
            if (Boolean.FALSE.equals(v.pass)) {
                failed.add(v.criterion + ": " + v.reason);
            }
        }
        out.put("reason", failed.isEmpty() ? (judged == 0 ? "no criterion could be judged" : "passed every criterion judged") : String.join("; ", failed));
        return out;
    }

    static List<String> criteria(String s) {
        List<String> out = new ArrayList<String>();
        for (String c : (s == null || s.trim().isEmpty() ? "accurate, supported" : s).split("[,;/?]|\\band\\b")) {
            String t = c.trim().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L} -]", "").trim();
            if (!t.isEmpty() && !out.contains(t)) {
                out.add(t);
            }
        }
        return out;
    }

    private static Verdict one(String criterion, String response, String facts, ModelJudge model, List<String[]> truth) {
        if (criterion.matches("accura\\w*|correct\\w*|factual\\w*|consistent\\w*|right|true")) {
            for (String[] t : truth) {
                if ("FALSE".equals(t[0])) {
                    return new Verdict(criterion, false, "checked against what Ibiko knows", "“" + t[1] + "” is wrong"
                            + (t[2] == null ? "" : ": " + t[2].replaceAll("[.]+$", "")) + (t[3] == null ? "" : " (" + t[3] + ")"));
                }
            }
            return accurate(criterion, response, facts);
        }
        if (criterion.matches("support\\w*|grounded|faithful\\w*|evidence\\w*|backed")) {
            StringBuilder confirmed = new StringBuilder(facts);
            for (String[] t : truth) {
                if ("TRUE".equals(t[0])) {
                    confirmed.append(" • ").append(t[1]); // a sentence Ibiko knows is true backs itself
                }
            }
            return supported(criterion, response, confirmed.toString());
        }
        String said = model == null ? null : model.judge(criterion, facts, response);
        if (said == null || !said.trim().toUpperCase(Locale.ROOT).matches("^(PASS|FAIL)\\b.*")) {
            return new Verdict(criterion, null, "not judged", "rules can't judge “" + criterion + "”, and no model judge answered");
        }
        String t = said.trim();
        return new Verdict(criterion, t.toUpperCase(Locale.ROOT).startsWith("PASS"), "model",
                t.replaceFirst("(?i)^(PASS|FAIL)\\s*[:.\\-–]?\\s*", "").trim());
    }

    /** Every amount and code the response states agrees with the facts (none contradicts them). */
    private static Verdict accurate(String criterion, String response, String facts) {
        Set<String> factAmounts = amounts(facts), factCodes = codes(facts);
        for (String a : amounts(response)) {
            if (!factAmounts.contains(a) && !factAmounts.isEmpty()) {
                return new Verdict(criterion, false, "checked", "it says " + a + ", but the facts give " + String.join(", ", factAmounts));
            }
        }
        for (String c : codes(response)) {
            if (!factCodes.contains(c) && !factCodes.isEmpty()) {
                return new Verdict(criterion, false, "checked", "it names " + c + ", but the facts have " + String.join(", ", factCodes));
            }
        }
        if (amounts(response).isEmpty() && codes(response).isEmpty()) {
            return new Verdict(criterion, true, "checked", "it states no amount or code the facts could contradict");
        }
        return new Verdict(criterion, true, "checked", "its amounts and codes are the facts' own");
    }

    /** Every specific the response states (amount, code, name) is found in the facts. */
    private static Verdict supported(String criterion, String response, String facts) {
        List<String> missing = new ArrayList<String>();
        Set<String> fa = amounts(facts), fc = codes(facts);
        for (String a : amounts(response)) {
            if (!fa.contains(a)) {
                missing.add(a);
            }
        }
        for (String c : codes(response)) {
            if (!fc.contains(c)) {
                missing.add(c);
            }
        }
        String lf = facts.toLowerCase(Locale.ROOT);
        Matcher n = NAME.matcher(response);
        while (n.find()) {
            String name = n.group();
            int at = n.start();
            String before = response.substring(0, at).trim();
            boolean starts = before.isEmpty() || before.matches("(?s).*[.!?:\"“]$");
            if (starts && !name.contains(" ") && ordinaryWord(name)) {
                continue; // "Full refund …": a sentence's first word, not a name
            }
            if (!lf.contains(name.toLowerCase(Locale.ROOT)) && name.length() > 2) {
                missing.add(name);
            }
        }
        if (!missing.isEmpty()) {
            return new Verdict(criterion, false, "checked", "not in the facts: " + String.join(", ", missing));
        }
        return new Verdict(criterion, true, "checked", "every amount, code and name it states is in the facts");
    }

    /** Amounts as plain numbers ("$1,200.00" → "1200", "15%" → "15%"). */
    static Set<String> amounts(String s) {
        Set<String> out = new LinkedHashSet<String>();
        Matcher m = AMOUNT.matcher(s == null ? "" : s.replaceAll(CODE.pattern(), " "));
        while (m.find()) {
            String digits = m.group(2).replace(",", "");
            String frac = m.group(3) == null ? "" : m.group(3).replaceAll("0+$", "").replaceAll("\\.$", "");
            out.add(digits + frac + (m.group(4) == null ? "" : "%"));
        }
        return out;
    }

    static Set<String> codes(String s) {
        Set<String> out = new LinkedHashSet<String>();
        Matcher m = CODE.matcher(s == null ? "" : s);
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }
}
