package ai.ibiko.ibiko1.ibl;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * IBL, the Ibiko Brain Language (docs/IBIKO_BRAIN_LANGUAGE.md): a small language in which a way of solving a task is
 * written down, compiled to compact bytecode, checked and run on Ibiko's own capabilities (understanding, knowledge,
 * maths, verification, learning, and the model when it is needed). It does not replace Java: every instruction calls
 * a capability the app registers, and a program can only reach what is registered, at the level it is allowed.
 *
 * <pre>
 * PROGRAM CalculatePercentage
 *     INPUT user_question
 *     UNDERSTAND user_question INTO task
 *     EXTRACT task.percentage INTO percentage
 *     EXECUTE MATH.PERCENTAGE WITH percentage, task.base_value INTO result
 *     VERIFY result USING MATH.RECALCULATE
 *     IF result.verified == TRUE
 *         ANSWER result WITH explanation
 *     ELSE
 *         CALL MODEL FOR "Solve it" WITH user_question INTO reply
 *         ANSWER reply
 *     END
 * END PROGRAM
 * </pre>
 *
 * A statement is one line; an indented line that starts with INTO, WITH, USING, WHERE, FOR or AS continues the one
 * before. Words: PROGRAM, INPUT, SET, IF/ELSE/END, FOR EACH … IN … / END, EXIT, ANSWER, RETURN, MARK … AS, and the
 * capability verbs (UNDERSTAND, EXTRACT, CLASSIFY, PARSE, RESOLVE, ANALYZE, SCORE, RETRIEVE, SEARCH, LOOKUP, COMPARE,
 * REASON, INFER, CHECK, VERIFY, JUDGE, GENERATE, CREATE, TEST, STORE, CAPTURE, VALIDATE, EXECUTE, CALL). Conditions: a == b,
 * !=, >=, <=, >, <, x EXISTS, NOT, AND, OR. Values: numbers, "strings", TRUE, FALSE, names and name.field.
 */
public final class Ibl {
    private Ibl() {
    }

    // ------------------------------------------------------------------------------------------- the instruction set

    /** The opcodes: one byte each in the bytecode. */
    public enum Op {
        HALT, INPUT, SET, CALL, JUMP, JUMP_IF_NOT, ANSWER, RETURN, MARK, FOR_START, FOR_NEXT
    }

    /** The capability verbs (each a CALL of the capability with its own name). */
    static final List<String> VERBS = Arrays.asList("UNDERSTAND", "EXTRACT", "CLASSIFY", "PARSE", "RESOLVE", "ANALYZE", "SCORE", "RETRIEVE",
            "SEARCH", "LOOKUP", "COMPARE", "REASON", "INFER", "CHECK", "VERIFY", "GENERATE", "CREATE", "TEST", "STORE", "CAPTURE",
            "VALIDATE", "EXECUTE", "CALL", "IDENTIFY", "JUDGE");

    /** One instruction: its opcode and its operands (names, expressions, a jump target). */
    public static final class Instr {
        public final Op op;
        public final String[] args;
        public int target = -1;

        Instr(Op op, String... args) {
            this.op = op;
            this.args = args;
        }

        @Override
        public String toString() {
            return op + (args.length == 0 ? "" : " " + String.join(" | ", args)) + (target >= 0 ? " -> " + target : "");
        }
    }

    /** A compiled program: its name and its instructions. */
    public static final class Program {
        public final String name;
        public final List<Instr> code;

        Program(String name, List<Instr> code) {
            this.name = name;
            this.code = code;
        }

        /** The bytecode: "IBL1", the name, then each instruction (opcode byte, operand count, operands, jump target). */
        public byte[] bytes() {
            try {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                DataOutputStream o = new DataOutputStream(b);
                o.writeBytes("IBL1");
                o.writeUTF(name);
                o.writeInt(code.size());
                for (Instr i : code) {
                    o.writeByte(i.op.ordinal());
                    o.writeByte(i.args.length);
                    for (String a : i.args) {
                        o.writeUTF(a);
                    }
                    o.writeInt(i.target);
                }
                return b.toByteArray();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        /** A program read back from its bytecode; a damaged one is refused. */
        public static Program of(byte[] bytes) throws IOException {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
            byte[] magic = new byte[4];
            in.readFully(magic);
            if (!"IBL1".equals(new String(magic, "US-ASCII"))) {
                throw new IOException("not IBL bytecode");
            }
            String name = in.readUTF();
            int n = in.readInt();
            if (n < 0 || n > 10_000) {
                throw new IOException("a program of " + n + " instructions: damaged");
            }
            List<Instr> code = new ArrayList<Instr>(n);
            for (int k = 0; k < n; k++) {
                int op = in.readUnsignedByte(), argc = in.readUnsignedByte();
                if (op >= Op.values().length) {
                    throw new IOException("unknown opcode " + op);
                }
                String[] args = new String[argc];
                for (int a = 0; a < argc; a++) {
                    args[a] = in.readUTF();
                }
                Instr i = new Instr(Op.values()[op], args);
                i.target = in.readInt();
                if (i.target < -1 || i.target > n) {
                    throw new IOException("a jump outside the program");
                }
                code.add(i);
            }
            return new Program(name, code);
        }
    }

    /** A program that can't be compiled: which line, and why. */
    public static final class CompileError extends Exception {
        public final int line;

        CompileError(int line, String why) {
            super("line " + line + ": " + why);
            this.line = line;
        }
    }

    // ---------------------------------------------------------------------------------------------------- compiling

    private static final Pattern CLAUSE = Pattern.compile("(?i)\\s+(INTO|WITH|USING|WHERE|FOR|AS|IN|ON|FROM)\\s+");

    /** A line without its {@code //} comment; a {@code //} inside a quoted string ("http://…") is kept. */
    public static String withoutComment(String line) {
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"' && (i == 0 || line.charAt(i - 1) != '\\')) {
                quoted = !quoted;
            } else if (!quoted && c == '/' && i + 1 < line.length() && line.charAt(i + 1) == '/') {
                return line.substring(0, i);
            }
        }
        return line;
    }

    /** Compiles a program's text to its instructions. */
    public static Program compile(String source) throws CompileError {
        List<String> lines = new ArrayList<String>();
        List<Integer> numbers = new ArrayList<Integer>();
        String[] raw = source.split("\\r?\\n");
        for (int i = 0; i < raw.length; i++) {
            String t = withoutComment(raw[i]).replaceAll("^\\s*#.*$", "").trim();
            if (t.isEmpty()) {
                continue;
            }
            if (t.matches("(?i)^(INTO|WITH|USING|WHERE|FOR|AS|ON|FROM)\\b.*") && !t.matches("(?i)^FOR\\s+EACH\\b.*") && !lines.isEmpty()) {
                lines.set(lines.size() - 1, lines.get(lines.size() - 1) + " " + t);
            } else {
                lines.add(t);
                numbers.add(i + 1);
            }
        }
        String name = "program";
        List<Instr> code = new ArrayList<Instr>();
        java.util.Deque<int[]> blocks = new java.util.ArrayDeque<int[]>(); // {kind 0=if 1=for, index, elseJump}
        for (int k = 0; k < lines.size(); k++) {
            String l = lines.get(k);
            int line = numbers.get(k);
            String head = l.split("\\s+")[0].toUpperCase(Locale.ROOT);
            String rest = l.substring(l.split("\\s+")[0].length()).trim();
            switch (head) {
                case "PROGRAM":
                    name = rest.isEmpty() ? name : rest;
                    break;
                case "INPUT":
                    for (String v : rest.split("\\s*,\\s*")) {
                        code.add(new Instr(Op.INPUT, name(v, line)));
                    }
                    break;
                case "SET": {
                    Matcher m = Pattern.compile("(?i)^([\\w.]+)\\s*(?:=|TO)\\s*(.+)$").matcher(rest);
                    if (!m.matches()) {
                        throw new CompileError(line, "SET needs a name and a value (SET x = 1)");
                    }
                    code.add(new Instr(Op.SET, m.group(1), m.group(2)));
                    break;
                }
                case "IF":
                    code.add(new Instr(Op.JUMP_IF_NOT, condition(rest, line)));
                    blocks.push(new int[]{0, code.size() - 1, -1});
                    break;
                case "ELSE": {
                    int[] b = blocks.peek();
                    if (b == null || b[0] != 0 || b[2] >= 0) {
                        throw new CompileError(line, "ELSE without its IF");
                    }
                    code.add(new Instr(Op.JUMP));
                    b[2] = code.size() - 1;
                    code.get(b[1]).target = code.size();
                    break;
                }
                case "END":
                    if (rest.toUpperCase(Locale.ROOT).startsWith("PROGRAM")) {
                        if (!blocks.isEmpty()) {
                            throw new CompileError(line, "END PROGRAM with a block still open");
                        }
                        break;
                    }
                    int[] b = blocks.poll();
                    if (b == null) {
                        throw new CompileError(line, "END without IF or FOR EACH");
                    }
                    if (b[0] == 0) {
                        if (b[2] >= 0) {
                            code.get(b[2]).target = code.size();
                        } else {
                            code.get(b[1]).target = code.size();
                        }
                    } else {
                        Instr next = new Instr(Op.FOR_NEXT);
                        next.target = b[1];
                        code.add(next);
                        code.get(b[1]).target = code.size();
                    }
                    break;
                case "FOR": {
                    Matcher m = Pattern.compile("(?i)^EACH\\s+(\\w+)\\s+IN\\s+([\\w.]+)$").matcher(rest);
                    if (!m.matches()) {
                        throw new CompileError(line, "FOR EACH needs a name and a list (FOR EACH x IN items)");
                    }
                    code.add(new Instr(Op.FOR_START, m.group(1), m.group(2)));
                    blocks.push(new int[]{1, code.size() - 1, -1});
                    break;
                }
                case "EXIT":
                    code.add(new Instr(Op.HALT));
                    break;
                case "ANSWER":
                case "RETURN": {
                    Map<String, String> c = clauses(rest);
                    code.add(new Instr(head.equals("ANSWER") ? Op.ANSWER : Op.RETURN, c.get(""), c.getOrDefault("WITH", "")));
                    break;
                }
                case "MARK": {
                    Map<String, String> c = clauses(rest);
                    if (!c.containsKey("AS")) {
                        throw new CompileError(line, "MARK needs AS (MARK x AS TRUSTED)");
                    }
                    code.add(new Instr(Op.MARK, c.get(""), c.get("AS")));
                    break;
                }
                default:
                    if (!VERBS.contains(head)) {
                        throw new CompileError(line, "unknown instruction “" + head + "”");
                    }
                    Map<String, String> c = clauses(rest);
                    String what = c.get("");
                    String capability = head;
                    if (head.equals("EXECUTE") || head.equals("CALL")) {
                        String[] w = what.split("\\s+", 2);
                        capability = w[0].toUpperCase(Locale.ROOT);
                        what = w.length > 1 ? w[1] : "";
                    }
                    code.add(new Instr(Op.CALL, capability, what, c.getOrDefault("WITH", ""), c.getOrDefault("USING", ""),
                            c.getOrDefault("WHERE", ""), c.getOrDefault("FOR", ""), c.getOrDefault("INTO", ""), c.getOrDefault("IN", ""),
                            c.getOrDefault("ON", ""), c.getOrDefault("FROM", "")));
            }
        }
        if (!blocks.isEmpty()) {
            throw new CompileError(numbers.isEmpty() ? 0 : numbers.get(numbers.size() - 1), "a block is never closed with END");
        }
        code.add(new Instr(Op.HALT));
        return new Program(name, code);
    }

    private static String name(String v, int line) throws CompileError {
        if (!v.trim().matches("[A-Za-z_][\\w]*")) {
            throw new CompileError(line, "“" + v + "” is not a name");
        }
        return v.trim();
    }

    private static String condition(String c, int line) throws CompileError {
        if (c.isEmpty()) {
            throw new CompileError(line, "IF needs a condition");
        }
        return c;
    }

    /** "x WITH a, b INTO y" → {"": "x", WITH: "a, b", INTO: "y"} (quoted text is not split). */
    static Map<String, String> clauses(String s) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        StringBuilder masked = new StringBuilder(s);
        boolean quoted = false;
        for (int i = 0; i < masked.length(); i++) {
            if (masked.charAt(i) == '"') {
                quoted = !quoted;
            } else if (quoted) {
                masked.setCharAt(i, '_');
            }
        }
        Matcher m = CLAUSE.matcher(" " + masked + " ");
        String key = "";
        int at = 0;
        String padded = " " + s + " ";
        while (m.find()) {
            out.put(key, padded.substring(at, m.start()).trim());
            key = m.group(1).toUpperCase(Locale.ROOT);
            at = m.end();
        }
        out.put(key, padded.substring(at).trim());
        out.putIfAbsent("", "");
        return out;
    }

    // ------------------------------------------------------------------------------------------------------ running

    /** How far a capability reaches: reading only, changing Ibiko's own memory, or acting outside it. */
    public enum Level { READ, WRITE, ACT }

    /** One capability a program can call. */
    public interface Capability {
        /** @param a the call: what it is about, its WITH, USING, WHERE, FOR values, and the variables */
        Object call(Call a) throws Exception;
    }

    /** A call's operands, evaluated. */
    public static final class Call {
        public final Object subject;
        public final List<Object> with;
        public final Object using, where, forWhat, in, on, from;
        public final String subjectName;
        /** The WHERE clause as written ("word == target_word"), for capabilities that read a condition. */
        public String whereText = "";
        public final Map<String, Object> vars;

        Call(Object subject, String subjectName, List<Object> with, Object using, Object where, Object forWhat, Object in, Object on,
                Object from, Map<String, Object> vars) {
            this.subject = subject;
            this.subjectName = subjectName;
            this.with = with;
            this.using = using;
            this.where = where;
            this.forWhat = forWhat;
            this.in = in;
            this.on = on;
            this.from = from;
            this.vars = vars;
        }
    }

    /** The capabilities registered, each with its level. */
    public static final class Registry {
        final Map<String, Capability> caps = new HashMap<String, Capability>();
        final Map<String, Level> levels = new HashMap<String, Level>();

        public Registry add(String name, Level level, Capability c) {
            caps.put(name.toUpperCase(Locale.ROOT), c);
            levels.put(name.toUpperCase(Locale.ROOT), level);
            return this;
        }

        public boolean has(String name) {
            return caps.containsKey(name.toUpperCase(Locale.ROOT));
        }
    }

    /** Asks the person before an action outside Ibiko (sending, posting, deleting): true to go ahead. */
    public interface Approver {
        boolean approve(String capability, String what);
    }

    /** What a run gave: the answer (or null), the variables, each step taken, and why it stopped. */
    public static final class Result {
        public final Object answer, explanation;
        public final Map<String, Object> vars;
        public final List<String> trace;
        public final String stopped;

        Result(Object answer, Object explanation, Map<String, Object> vars, List<String> trace, String stopped) {
            this.answer = answer;
            this.explanation = explanation;
            this.vars = vars;
            this.trace = trace;
            this.stopped = stopped;
        }

        public boolean answered() {
            return answer != null;
        }
    }

    /** The most steps a run may take: a loop that never ends is stopped, not left to hang Ibiko. */
    public static final int MOST_STEPS = 10_000;

    /**
     * Runs a program on the registered capabilities. A capability above {@code allowed} is refused (the program stops
     * and says so); one at {@link Level#ACT} is also asked of {@code approver}, every time.
     */
    public static Result run(Program p, Map<String, Object> inputs, Registry r, Level allowed, Approver approver) {
        Map<String, Object> vars = new LinkedHashMap<String, Object>();
        List<String> trace = new ArrayList<String>();
        Map<Integer, Integer> loops = new HashMap<Integer, Integer>();
        int pc = 0, steps = 0;
        try {
            while (pc < p.code.size()) {
                if (++steps > MOST_STEPS) {
                    return new Result(null, null, vars, trace, "stopped: more than " + MOST_STEPS + " steps");
                }
                Instr i = p.code.get(pc);
                switch (i.op) {
                    case HALT:
                        return new Result(null, null, vars, trace, "ended without an answer");
                    case INPUT:
                        vars.put(i.args[0], inputs == null ? null : inputs.get(i.args[0]));
                        pc++;
                        break;
                    case SET:
                        put(vars, i.args[0], value(i.args[1], vars));
                        pc++;
                        break;
                    case JUMP:
                        pc = i.target;
                        break;
                    case JUMP_IF_NOT:
                        pc = truth(i.args[0], vars) ? pc + 1 : i.target;
                        break;
                    case ANSWER: {
                        Object a = value(i.args[0], vars), e = i.args[1].isEmpty() ? null : value(i.args[1], vars);
                        trace.add("ANSWER " + show(a));
                        return new Result(a, e, vars, trace, "answered");
                    }
                    case RETURN: {
                        Object a = value(i.args[0], vars);
                        trace.add("RETURN " + show(a));
                        return new Result(a, null, vars, trace, "returned");
                    }
                    case MARK: {
                        Object o = value(i.args[0], vars);
                        if (o instanceof Map) {
                            @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) o;
                            m.put("status", i.args[1].toLowerCase(Locale.ROOT));
                        } else {
                            put(vars, i.args[0] + "_status", i.args[1].toLowerCase(Locale.ROOT));
                        }
                        trace.add("MARK " + i.args[0] + " AS " + i.args[1]);
                        pc++;
                        break;
                    }
                    case FOR_START: {
                        Object list = value(i.args[1], vars);
                        List<?> items = list instanceof List ? (List<?>) list : list == null ? new ArrayList<Object>() : Arrays.asList(list);
                        int k = loops.getOrDefault(pc, 0);
                        if (k < items.size()) {
                            vars.put(i.args[0], items.get(k));
                            loops.put(pc, k + 1);
                            pc++;
                        } else {
                            loops.remove(pc);
                            pc = i.target;
                        }
                        break;
                    }
                    case FOR_NEXT:
                        pc = i.target;
                        break;
                    case CALL: {
                        String cap = i.args[0];
                        Capability c = r.caps.get(cap);
                        if (c == null) {
                            return new Result(null, null, vars, trace, "stopped: no capability " + cap);
                        }
                        Level need = r.levels.get(cap);
                        if (need.ordinal() > allowed.ordinal()) {
                            trace.add("REFUSED " + cap + " (needs " + need + ", allowed " + allowed + ")");
                            return new Result(null, null, vars, trace, "stopped: " + cap + " needs " + need.name().toLowerCase(Locale.ROOT)
                                    + " permission");
                        }
                        String subjectName = i.args[1];
                        Object subject = subjectName.isEmpty() ? null : value(subjectName, vars);
                        if (need == Level.ACT && (approver == null || !approver.approve(cap, show(subject)))) {
                            trace.add("NOT APPROVED " + cap);
                            return new Result(null, null, vars, trace, "stopped: " + cap + " was not approved");
                        }
                        List<Object> with = new ArrayList<Object>();
                        for (String w : split(i.args[2])) {
                            with.add(value(w, vars));
                        }
                        Call call = new Call(subject, subjectName, with, v(i.args[3], vars), i.args[4].contains("==") ? null : v(i.args[4], vars),
                                v(i.args[5], vars), v(i.args[7], vars), v(i.args[8], vars), v(i.args[9], vars), vars);
                        call.whereText = i.args[4];
                        Object out = c.call(call);
                        String into = i.args[6];
                        trace.add(cap + (subjectName.isEmpty() ? "" : " " + subjectName) + (into.isEmpty() ? "" : " → " + into + " = " + show(out)));
                        if (!into.isEmpty()) {
                            put(vars, into, out);
                        } else if (out instanceof Map && !subjectName.isEmpty() && subjectName.matches("[\\w.]+")) {
                            @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) out;
                            Object had = value(subjectName, vars);
                            if (had instanceof Map) {
                                @SuppressWarnings("unchecked") Map<String, Object> target = (Map<String, Object>) had;
                                target.putAll(m); // VERIFY result: the verdict is kept on result (result.verified)
                            } else {
                                Map<String, Object> wrapped = new LinkedHashMap<String, Object>(m);
                                wrapped.putIfAbsent("value", had); // a number verified: 126, with .verified beside it
                                put(vars, subjectName, wrapped);
                            }
                        } else if (!subjectName.isEmpty() && subjectName.matches("[A-Za-z_]\\w*") && out != null && !vars.containsKey(subjectName)) {
                            put(vars, subjectName, out); // EXTRACT pronouns: the list is kept as pronouns
                        }
                        pc++;
                        break;
                    }
                    default:
                        return new Result(null, null, vars, trace, "stopped: unknown instruction");
                }
            }
        } catch (Exception e) {
            trace.add("ERROR " + e.getMessage());
            return new Result(null, null, vars, trace, "stopped: " + e.getMessage());
        }
        return new Result(null, null, vars, trace, "ended without an answer");
    }

    private static Object v(String s, Map<String, Object> vars) {
        return s == null || s.isEmpty() ? null : value(s, vars);
    }

    static List<String> split(String s) {
        List<String> out = new ArrayList<String>();
        if (s == null || s.trim().isEmpty()) {
            return out;
        }
        StringBuilder cur = new StringBuilder();
        boolean q = false;
        for (char c : s.toCharArray()) {
            if (c == '"') {
                q = !q;
            }
            if (c == ',' && !q) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString().trim());
        return out;
    }

    @SuppressWarnings("unchecked")
    static void put(Map<String, Object> vars, String name, Object value) {
        String[] parts = name.split("\\.");
        if (parts.length == 1) {
            vars.put(name, value);
            return;
        }
        Object o = vars.get(parts[0]);
        if (!(o instanceof Map)) {
            o = new LinkedHashMap<String, Object>();
            vars.put(parts[0], o);
        }
        Map<String, Object> m = (Map<String, Object>) o;
        for (int k = 1; k < parts.length - 1; k++) {
            Object n = m.get(parts[k]);
            if (!(n instanceof Map)) {
                n = new LinkedHashMap<String, Object>();
                m.put(parts[k], n);
            }
            m = (Map<String, Object>) n;
        }
        m.put(parts[parts.length - 1], value);
    }

    /** A value: a number, "text", TRUE/FALSE, or a name (with .fields). Unknown names are null. */
    static Object value(String s, Map<String, Object> vars) {
        String t = s.trim();
        if (t.startsWith("\"") && t.endsWith("\"") && t.length() >= 2) {
            return t.substring(1, t.length() - 1);
        }
        if (t.matches("-?\\d+(\\.\\d+)?")) {
            return Double.parseDouble(t);
        }
        if (t.equalsIgnoreCase("TRUE")) {
            return Boolean.TRUE;
        }
        if (t.equalsIgnoreCase("FALSE")) {
            return Boolean.FALSE;
        }
        if (t.equalsIgnoreCase("NULL") || t.isEmpty()) {
            return null;
        }
        Object o = vars.get(t);
        if (o != null || vars.containsKey(t) || !t.contains(".")) {
            return o;
        }
        String[] parts = t.split("\\.");
        o = vars.get(parts[0]);
        for (int k = 1; k < parts.length && o != null; k++) {
            o = o instanceof Map ? ((Map<?, ?>) o).get(parts[k]) : null;
        }
        return o;
    }

    private static final Pattern COMPARE = Pattern.compile("^(.+?)\\s*(==|!=|>=|<=|>|<)\\s*(.+)$");

    /** A condition: comparisons, EXISTS, NOT, AND, OR (OR binds loosest). */
    static boolean truth(String c, Map<String, Object> vars) {
        String t = c.trim();
        String[] or = t.split("(?i)\\s+OR\\s+");
        if (or.length > 1) {
            for (String part : or) {
                if (truth(part, vars)) {
                    return true;
                }
            }
            return false;
        }
        String[] and = t.split("(?i)\\s+AND\\s+");
        if (and.length > 1) {
            for (String part : and) {
                if (!truth(part, vars)) {
                    return false;
                }
            }
            return true;
        }
        if (t.toUpperCase(Locale.ROOT).startsWith("NOT ")) {
            return !truth(t.substring(4), vars);
        }
        if (t.toUpperCase(Locale.ROOT).endsWith(" EXISTS")) {
            Object o = value(t.substring(0, t.length() - 7), vars);
            return o != null && !(o instanceof String && ((String) o).isEmpty()) && !(o instanceof List && ((List<?>) o).isEmpty());
        }
        Matcher m = COMPARE.matcher(t);
        if (m.matches()) {
            Object a = value(m.group(1), vars), b = value(m.group(3), vars);
            String op = m.group(2);
            if (a instanceof Number && b instanceof Number) {
                double x = ((Number) a).doubleValue(), y = ((Number) b).doubleValue();
                switch (op) {
                    case "==": return Math.abs(x - y) < 1e-9;
                    case "!=": return Math.abs(x - y) >= 1e-9;
                    case ">=": return x >= y;
                    case "<=": return x <= y;
                    case ">": return x > y;
                    default: return x < y;
                }
            }
            boolean same = a == null ? b == null : b != null && String.valueOf(a).equalsIgnoreCase(String.valueOf(b));
            if (op.equals("==")) {
                return same;
            }
            if (op.equals("!=")) {
                return !same;
            }
            return false;
        }
        Object o = value(t, vars);
        return o instanceof Boolean ? (Boolean) o : o != null;
    }

    /** A value as said: a number without ".0", a verified value as its value, an answer as its text. */
    public static String show(Object o) {
        if (o instanceof Map) {
            Map<?, ?> m = (Map<?, ?>) o;
            if (m.get("pass") instanceof Boolean && m.containsKey("reason")) { // a JUDGE verdict
                Object score = m.get("score");
                return (Boolean.TRUE.equals(m.get("pass")) ? "Pass" : "Fail") + (score instanceof Number
                        ? " (score " + Math.round(((Number) score).doubleValue() * 100) + "%)" : "") + ": " + m.get("reason")
                        + (m.get("method") == null ? "" : " [" + m.get("method") + "]");
            }
            if (m.containsKey("value")) {
                return show(m.get("value"));
            }
            if (m.get("answer") != null) {
                return show(m.get("answer"));
            }
        }
        if (o instanceof Double && (Double) o == Math.rint((Double) o) && !Double.isInfinite((Double) o) && Math.abs((Double) o) < 9e15) { // past that, not an exact whole number
            return String.valueOf(((Double) o).longValue());
        }
        String s = String.valueOf(o);
        return s.length() > 120 ? s.substring(0, 117) + "…" : s;
    }
}
