package ai.ibiko.suit;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Exact arithmetic for the Cortex: language models guess at sums, so Ibiko works them out and hands the model the
 * result. Reads symbols ("12*(3+4)", "2^10", "15% of 2400") and words ("twelve times seven", "15 percent of 2,400",
 * "square root of 81", "what is 7 divided by 2"). Decimal, not floating point: 0.1 + 0.2 is 0.3. Pure Java.
 */
public final class Arithmetic {
    private static final MathContext MC = new MathContext(34, RoundingMode.HALF_EVEN);
    private static final String[] SMALL = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
            "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"};
    private static final String[] TENS = {"", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"};

    /** The longest sum read: far past anything a person writes, well short of what overflows the parser. */
    static final int MOST = 400;

    private final String s;
    private int at;

    private Arithmetic(String s) {
        this.s = s;
    }

    /** The result of an expression in symbols or words, or null when it isn't one (or divides by zero). */
    public static BigDecimal eval(String text) {
        try {
            return parse(text);
        } catch (ArithmeticException ex) {
            return null;
        }
    }

    /** Why an expression has no number for an answer ("1/0", "sqrt(-4)"), or null when it has one or isn't arithmetic. */
    public static String undefined(String text) {
        try {
            parse(text);
            return null;
        } catch (ArithmeticException ex) {
            String said = String.valueOf(ex.getMessage());
            if (said.startsWith("say:")) {
                return said.substring(4);
            }
            String m = said.toLowerCase(Locale.US);
            return m.contains("zero") || m.contains("undefined") ? "undefined: nothing can be divided by zero"
                    : m.contains("negative") ? "not a real number: a negative number has no real square root" : null;
        }
    }

    private static BigDecimal parse(String text) {
        String e = normalise(text);
        // the parser recurses on each bracket and sign: thousands of "(" or "-" overflowed the stack and closed the app
        if (e == null || e.isEmpty() || e.length() > MOST || !e.matches(".*\\d.*") || !e.matches("[0-9.+\\-*/^()%r!LNSCT ]+")
                || e.matches(".*\\d\\s+\\.?\\d.*")) { // "1 2 3 4" is four numbers, not 1234
            return null;
        }
        try {
            Arithmetic p = new Arithmetic(e.replace(" ", ""));
            BigDecimal v = p.sum();
            return p.at == p.s.length() ? v : null;
        } catch (NumberFormatException | IndexOutOfBoundsException | StackOverflowError ex) {
            return null;
        }
    }

    /** The expression a message asks for, if the message is only arithmetic ("what's 12 x 7?"); else null. */
    public static String asked(String message) {
        String m = message == null ? "" : message.trim().toLowerCase(Locale.US)
                .replaceAll("^(hey|please|pls|so)[,\\s]+", "")
                .replaceAll("^(what('?s| is)|calculate|compute|work out|how much is|solve|evaluate)\\s+", "")
                .replaceAll("[?.=\\s]+$", "").trim();
        if (eval(m) != null || undefined(m) != null) {
            return m; // "5!" is a factorial
        }
        m = m.replaceAll("[?!.=\\s]+$", "").trim(); // "what's 2 + 2!" is said with feeling
        return eval(m) != null || undefined(m) != null ? m : null;
    }

    /** The currency sign a sum is in ("₦2,000 x 3" is in ₦), or null when it isn't money. */
    public static String money(String text) {
        String t = text == null ? "" : text;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([₦$£€])\\s*\\d|(?<![A-Za-z])N(?=\\d)|\\d\\s*(naira|ngn)\\b|\\d\\s*(dollars?|usd)\\b"
                + "|\\d\\s*(pounds?|gbp)\\b|\\d\\s*(euros?|eur)\\b", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(t);
        if (!m.find()) {
            return null;
        }
        return m.group(1) != null ? m.group(1) : m.group(3) != null ? "$" : m.group(4) != null ? "£" : m.group(5) != null ? "€" : "₦";
    }

    /** A money result: the sign, thousands separated, kobo or cents to two places ("₦6,000", "$12.50"). */
    public static String showMoney(String sign, BigDecimal v) {
        BigDecimal r = v.setScale(2, RoundingMode.HALF_EVEN);
        String n = new java.text.DecimalFormat(r.stripTrailingZeros().scale() <= 0 ? "#,##0" : "#,##0.00",
                java.text.DecimalFormatSymbols.getInstance(Locale.US)).format(r.abs());
        return (r.signum() < 0 ? "-" : "") + sign + n;
    }

    /** The result as a person writes it: no trailing zeros, no exponent, thousands kept plain. */
    public static String show(BigDecimal v) {
        if (v == null) {
            return "";
        }
        BigDecimal x = v.stripTrailingZeros();
        if (x.precision() <= 40 && x.scale() <= 20 && x.scale() >= -40) {
            return x.scale() < 0 ? x.setScale(0).toPlainString() : x.toPlainString(); // exact, every digit
        }
        BigDecimal r = v.round(new MathContext(16, RoundingMode.HALF_EVEN)).stripTrailingZeros();
        if (r.precision() - r.scale() > 22 || r.precision() - r.scale() < -8) {
            // too long to write out: shown as about so-much times ten to a power, not as if every digit were known
            return "about " + r.unscaledValue().toString().replaceFirst("^(-?\\d)(\\d*)$", "$1.$2").replaceFirst("\\.$", "")
                    + " × 10^" + (r.precision() - r.scale() - 1);
        }
        return "about " + (r.scale() < 0 ? r.setScale(0).toPlainString() : r.toPlainString());
    }

    /** Words and symbols into one form: "fifteen percent of 2,400" becomes "15%*2400". */
    static String normalise(String text) {
        if (text == null) {
            return null;
        }
        String t = " " + text.toLowerCase(Locale.US).replace('×', '*').replace('÷', '/').replace('−', '-') + " ";
        t = t.replaceAll("(\\d),(\\d{3})", "$1$2").replaceAll("(\\d),(\\d{3})", "$1$2");
        // money: "₦2,000 x 3", "N5,000 + N2,500", "3000 naira" are worked out as numbers (see money())
        t = t.replaceAll("[₦$£€]\\s*(?=\\d)", " ").replaceAll("(?<![a-z])n(?=\\d)", " ")
                .replaceAll("(?<=\\d)\\s*(naira|dollars?|pounds?|euros?|ngn|usd|gbp|eur)\\b", " ");
        t = numberWords(t);
        t = t.replaceAll("\\b(\\d+)\\s*factorial\\b|\\bfactorial\\s*(?:of\\s*)?(\\d+)\\b", " $1$2! ");
        // functions, each a capital letter for the parser: log (base 10), ln, and sin, cos, tan of an angle in degrees
        t = t.replaceAll("\\b(?:natural log(?:arithm)?|ln)\\s*(?:of\\s+)?", " N ").replaceAll("\\blog(?:arithm)?\\s*(?:base\\s*10\\s*)?(?:of\\s+)?", " L ")
                .replaceAll("\\b(?:sine|sin)\\s*(?:of\\s+)?", " S ").replaceAll("\\b(?:cosine|cos)\\s*(?:of\\s+)?", " C ")
                .replaceAll("\\b(?:tangent|tan)\\s*(?:of\\s+)?", " T ").replaceAll("\\s*(?:°|\\bdeg(?:rees?)?\\b)", " ");
        t = t.replaceAll("\\bsquare root of\\b", " r ").replaceAll("\\bsqrt\\b", " r ").replaceAll("√", " r ");
        t = t.replaceAll("\\b(\\d+(?:\\.\\d+)?)\\s*(percent|per cent|%)\\s*of\\b", " $1%* ");
        t = t.replaceAll("\\b(percent|per cent)\\b", "%");
        t = t.replaceAll("\\bsquared\\b", "^2").replaceAll("\\bcubed\\b", "^3");
        t = t.replaceAll("\\bto the power of\\b|\\braised to\\b|\\bpower\\b", "^");
        t = t.replaceAll("\\bmultiplied by\\b|\\btimes\\b|\\bx\\b|\\bof\\b", "*");
        t = t.replaceAll("\\bdivided by\\b|\\bover\\b", "/");
        t = t.replaceAll("\\bplus\\b|\\badd\\b|\\band\\b", "+");
        t = t.replaceAll("\\bminus\\b|\\bless\\b|\\btake away\\b", "-");
        t = t.replaceAll("\\bmodulo\\b|\\bmod\\b", "%"); // "7 mod 3" is 7%3: a remainder (a number follows the %)
        return t.trim().replaceAll("\\s+", " ");
    }

    /** "twenty one" becomes "21" (up to thousands). */
    private static String numberWords(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "\\b((?:(?:zero|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen"
                        + "|seventeen|eighteen|nineteen|twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety|hundred|thousand)[\\s-]*)+)\\b")
                .matcher(t);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            long total = 0, part = 0;
            for (String w : m.group(1).trim().split("[\\s-]+")) {
                int small = java.util.Arrays.asList(SMALL).indexOf(w), ten = java.util.Arrays.asList(TENS).indexOf(w);
                if (small >= 0) {
                    part += small;
                } else if (ten >= 2) {
                    part += ten * 10L;
                } else if (w.equals("hundred")) {
                    part = Math.max(1, part) * 100;
                } else if (w.equals("thousand")) {
                    total += Math.max(1, part) * 1000;
                    part = 0;
                }
            }
            m.appendReplacement(out, " " + (total + part) + " ");
        }
        m.appendTail(out);
        return out.toString();
    }

    // sum := product (('+'|'-') product)*
    private BigDecimal sum() {
        BigDecimal v = product();
        while (at < s.length() && (s.charAt(at) == '+' || s.charAt(at) == '-')) {
            char op = s.charAt(at++);
            BigDecimal r = product();
            v = op == '+' ? v.add(r) : v.subtract(r); // exact: 34 digits rounded big sums
        }
        return v;
    }

    // product := power (('*'|'/'|'%') power)*   ("a % b" is the remainder; "15%" alone is a percent, see unary)
    private BigDecimal product() {
        BigDecimal v = power();
        while (at < s.length() && (s.charAt(at) == '*' || s.charAt(at) == '/' || s.charAt(at) == '%')) {
            char op = s.charAt(at++);
            BigDecimal r = power();
            if (op == '*') {
                v = r.precision() + v.precision() > 2000 ? v.multiply(r, MC) : v.multiply(r);
            } else if (op == '/') {
                v = v.divide(r, MC);
            } else {
                v = v.remainder(r, MC);
            }
        }
        return v;
    }

    // power := unary ('^' power)?   (right to left: 2^3^2 is 2^9)
    private BigDecimal power() {
        BigDecimal base = unary();
        if (at < s.length() && s.charAt(at) == '^') {
            at++;
            BigDecimal exp = power();
            if (exp.stripTrailingZeros().scale() > 0 || exp.abs().compareTo(BigDecimal.valueOf(999)) > 0) {
                return BigDecimal.valueOf(Math.pow(base.doubleValue(), exp.doubleValue()));
            }
            int n = exp.intValueExact();
            return n >= 0 ? base.pow(n, MC) : BigDecimal.ONE.divide(base.pow(-n, MC), MC);
        }
        return base;
    }

    // unary := ('-'|'+'|'r') unary | atom '%'?
    private BigDecimal unary() {
        char c = s.charAt(at);
        if (c == '-') {
            at++;
            return unary().negate();
        }
        if (c == '+') {
            at++;
            return unary();
        }
        if (c == 'r') {
            at++;
            BigDecimal v = unary();
            if (v.signum() < 0) {
                throw new ArithmeticException("square root of a negative number");
            }
            return v.sqrt(MC);
        }
        if ("LNSCT".indexOf(c) >= 0) {
            at++;
            double x = unary().doubleValue(), y;
            if (c == 'L' || c == 'N') {
                if (x <= 0) {
                    throw new ArithmeticException("say:undefined: a logarithm needs a number above zero");
                }
                y = c == 'L' ? Math.log10(x) : Math.log(x);
            } else {
                double deg = ((x % 360) + 360) % 360; // degrees, as a calculator in DEG mode
                if (c == 'T' && (deg == 90 || deg == 270)) {
                    throw new ArithmeticException("say:undefined: tan of 90° (or 270°) has no value");
                }
                double rad = Math.toRadians(deg);
                // the angles people know come out exact: sin 30 is 0.5, not 0.49999999999999994
                y = c == 'S' ? Math.sin(rad) : c == 'C' ? Math.cos(rad) : Math.tan(rad);
            }
            if (Math.abs(y) < 1e-12) {
                return BigDecimal.ZERO; // cos 90 is 0, not 6e-17
            }
            BigDecimal r = new BigDecimal(y).round(new MathContext(12, RoundingMode.HALF_EVEN)).stripTrailingZeros();
            return r.compareTo(BigDecimal.ZERO) == 0 ? BigDecimal.ZERO : r;
        }
        BigDecimal v = atom();
        while (at < s.length() && s.charAt(at) == '!') { // "5!" is 120
            at++;
            if (v.signum() < 0 || v.stripTrailingZeros().scale() > 0 || v.compareTo(BigDecimal.valueOf(300)) > 0) {
                throw new NumberFormatException("a factorial of a whole number up to 300");
            }
            BigDecimal f = BigDecimal.ONE;
            for (int i = 2; i <= v.intValue(); i++) {
                f = f.multiply(BigDecimal.valueOf(i));
            }
            v = f;
        }
        // "15%" followed by "*" (from "of") or at the end is a percent; "7 % 3" with a number after is a remainder
        if (at < s.length() && s.charAt(at) == '%' && (at + 1 == s.length() || s.charAt(at + 1) == '*' || s.charAt(at + 1) == ')')) {
            at++;
            v = v.divide(BigDecimal.valueOf(100), MC);
        }
        return v;
    }

    private BigDecimal atom() {
        if (s.charAt(at) == '(') {
            at++;
            BigDecimal v = sum();
            if (at >= s.length() || s.charAt(at) != ')') {
                throw new NumberFormatException("an open bracket");
            }
            at++;
            return v;
        }
        int from = at;
        while (at < s.length() && (Character.isDigit(s.charAt(at)) || s.charAt(at) == '.')) {
            at++;
        }
        return new BigDecimal(s.substring(from, at));
    }
}
