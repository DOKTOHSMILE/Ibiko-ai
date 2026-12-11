package ai.ibiko.llm;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Whether a code a small model on the device wrote fits what the user said. A 1-4B model reads the list of the suit's
 * codes and picks one too readily: plan mode for "Hello", a share for "Can you write Java?", automatic commands for a
 * question. A code from the device's model is carried out only when the user's own words ask for that kind of thing;
 * otherwise it is dropped and the rest of the reply is shown as an answer. Harmless look-ups (search, time, sums, a
 * tool, thinking together, passing to the job) always fit. API models are trusted to read meaning and are not checked.
 * Pure Java.
 */
public final class CodeFit {
    private CodeFit() {
    }

    private static Pattern p(String regex) {
        return Pattern.compile("(?is).*\\b(" + regex + ")\\b.*");
    }

    static final Pattern SHARE = p("share|post|tweet|publish|copy( it| this| that)?|send (it|this|that) to|whatsapp|twitter|facebook"
            + "|instagram|linkedin|telegram|tiktok|schedule");
    static final Pattern SOCIAL = p("social|post|tweet|trend\\w*|followers?|comments?|sentiment|profile|whatsapp|twitter|facebook"
            + "|instagram|linkedin|telegram|tiktok|x\\.com");
    static final Pattern CAMPAIGN = p("campaigns?|ads?|advert\\w*|marketing|promot\\w*|posts?|brand|business|competitors?|rivals?|approve\\w*|pause|resume"
            + "|hold|leads?|customers?|sales?|sell\\w*|goal|plan\\w*");
    static final Pattern PICTURE = p("draw|picture|image|photo\\w*|logo|icon|illustration|artwork|paint\\w*|sketch|wallpaper|poster");
    static final Pattern FILE = p("pdf|docx?|word (document|file)|excel|spreadsheet|xlsx|csv|markdown|txt|file|download|export|save (it|this|that)");
    static final Pattern SHELL = p("run|install|command|terminal|shell|bash|execute|ls|git|clone|pull|fetch|push|pip|npm|python3?|node|gcc|version|compile|uninstall");
    static final Pattern WORK = p("code|coding|program|app|website|web ?page|page|site|html|css|javascript|java|kotlin|python|script"
            + "|build|fix|bug|repo|repository|project|function|class|test|deploy|refactor|audit|commit|push|pull request|landing");
    static final Pattern WRITING = p("write|story|essay|report|article|script|book|chapter|letter|speech|proposal|plan");
    static final Pattern FILES = p("files?|folder|repo|repository|project|workspace|codebase|source");
    static final Pattern CARRY = p("continue|carry on|go on|keep going|resume|finish (it|the job|the work)|where (you|we) (stopped|left off)");
    static final Pattern NEW_CHAT = p("new chat|start over|fresh chat|new conversation|clear (the )?chat");
    static final Pattern NAME = p("call me|my name is|i am called|i'?m called");
    static final Pattern ZIP = p("zip|archive|unzip|extract");
    static final Pattern PLAN = p("plan mode|plan first|make a plan|planning mode|ask (me )?before");
    static final Pattern AUTO = p("auto( mode)?|without asking|don'?t ask|stop asking|ask (me )?(first|before)|always ask");
    static final Pattern AGAIN = p("again|retry|try again|redo|one more time");
    static final Pattern SETTINGS = p("settings?|preferences|options");
    static final Pattern MESH = p("ibikos?|nearby|near me|next to me|other (phones?|devices?)|in reach|peers?|mesh|network");
    static final Pattern YES_NO = Pattern.compile("(?is)^\\s*(yes|yeah|yep|ok(ay)?|sure|go ahead|do it|send it|confirm|no|nope|cancel|"
            + "stop|don'?t|never mind)\\b.*");

    /** Whether the order fits the user's words, or the reading of those words. */
    public static boolean fits(BrainOrder order, String userSaid) {
        if (order == null) {
            return true;
        }
        ai.ibiko.suit.Comprehension c = ai.ibiko.suit.Comprehension.of(userSaid);
        if (c.refused && !open(order.kind)) {
            return false; // "don't post" is not a request to post
        }
        boolean words = words(order, userSaid);
        if (c.want != null) {
            boolean same = same(order, c.want) || same(order, c.also);
            if (same) {
                if (order.kind == BrainOrder.Kind.SHELL && !commandNamed(order.arg, userSaid == null ? "" : userSaid.toLowerCase(Locale.US))) {
                    return false; // a command that shares no word with the request was not asked for
                }
                return guarded(order.kind) ? words : true; // plan, auto, and yes stay on the user's own words
            }
            if (!open(order.kind)) {
                return false; // they asked for a different function
            }
        } else if (c.act == ai.ibiko.suit.Comprehension.Act.QUESTION && !open(order.kind)) {
            return false; // "how do I clone" wants an explanation, not the command the word happens to name
        }
        return words;
    }

    /** A look-up, a sum, the time, a tool, or handing the message on: always allowed. */
    private static boolean open(BrainOrder.Kind kind) {
        switch (kind) {
            case SEARCH: case TIME: case CALC: case TOOL: case THINKTOGETHER: case HANDOVER: case SWITCH: case SAY:
            case GREET: case CANNOT: case IBIKONEARBY: case IBIKOSTATUS:
                return true;
            default:
                return false;
        }
    }

    /** Mode changes and a yes or a no are never inferred. The user's words have to say them. */
    private static boolean guarded(BrainOrder.Kind kind) {
        switch (kind) {
            case PLANMODE: case AUTOON: case AUTOOFF: case CONFIRM: case CANCEL: case NEWCHAT:
                return true;
            default:
                return false;
        }
    }

    private static boolean same(BrainOrder order, ai.ibiko.suit.FunctionCode code) {
        if (order == null || code == null) {
            return false;
        }
        switch (order.kind) {
            case SEARCH: return code == ai.ibiko.suit.FunctionCode.SR;
            case SHELL: return code == ai.ibiko.suit.FunctionCode.SH;
            case TOOL: return code == ai.ibiko.suit.FunctionCode.TL;
            case PHOTO: return code == ai.ibiko.suit.FunctionCode.PH;
            case IMAGE: return code == ai.ibiko.suit.FunctionCode.IM;
            case SOCIAL: return code == ai.ibiko.suit.FunctionCode.SO;
            case TIME: return code == ai.ibiko.suit.FunctionCode.TM;
            case NAME: return code == ai.ibiko.suit.FunctionCode.NM;
            case UNZIP: return code == ai.ibiko.suit.FunctionCode.UZ;
            case FINDZIP: return code == ai.ibiko.suit.FunctionCode.FZ;
            case CALC: return code == ai.ibiko.suit.FunctionCode.CA;
            case MAKEFILE: return code == ai.ibiko.suit.FunctionCode.MF;
            case STAGE: return code == ai.ibiko.suit.FunctionCode.AC;
            case SOCIALINTEL: return code == ai.ibiko.suit.FunctionCode.SI;
            case SCHEDULEPOST: return code == ai.ibiko.suit.FunctionCode.SP;
            case CAMPAIGN: return code == ai.ibiko.suit.FunctionCode.CM;
            case NEWCHAT: return code == ai.ibiko.suit.FunctionCode.NC;
            case SWITCH: return code == ai.ibiko.suit.FunctionCode.SW;
            case HANDOVER: return code == ai.ibiko.suit.FunctionCode.HO;
            case WORK: return code == ai.ibiko.suit.FunctionCode.WK;
            case WRITEPLAN: return code == ai.ibiko.suit.FunctionCode.WP;
            case THINKTOGETHER: return code == ai.ibiko.suit.FunctionCode.TT;
            case READFILES: return code == ai.ibiko.suit.FunctionCode.RF;
            case CARRYON: return code == ai.ibiko.suit.FunctionCode.CO;
            case STEER: return code == ai.ibiko.suit.FunctionCode.ST;
            case CONFIRM: return code == ai.ibiko.suit.FunctionCode.YS;
            case CANCEL: return code == ai.ibiko.suit.FunctionCode.CX;
            case PLANMODE: return code == ai.ibiko.suit.FunctionCode.PM;
            case AUTOON: return code == ai.ibiko.suit.FunctionCode.AO;
            case AUTOOFF: return code == ai.ibiko.suit.FunctionCode.AF;
            case RETRY: return code == ai.ibiko.suit.FunctionCode.RT;
            case SETTINGS: return code == ai.ibiko.suit.FunctionCode.OS;
            case IBIKOASK: return code == ai.ibiko.suit.FunctionCode.IA;
            case IBIKONEARBY: return code == ai.ibiko.suit.FunctionCode.IN;
            case IBIKOSTATUS: return code == ai.ibiko.suit.FunctionCode.IS;
            case IBIKOCONNECT: return code == ai.ibiko.suit.FunctionCode.IC;
            case IBIKOKNOW: return code == ai.ibiko.suit.FunctionCode.IK;
            case IBIKOGET: return code == ai.ibiko.suit.FunctionCode.IG;
            case IBIKOBRAIN: return code == ai.ibiko.suit.FunctionCode.IB;
            case IBIKOTASK: return code == ai.ibiko.suit.FunctionCode.IT;
            case IBIKORADIO: return code == ai.ibiko.suit.FunctionCode.IR;
            default: return false;
        }
    }

    /** Whether the order fits the user's words (always true for a null order or an empty message's harmless codes). */
    static final Pattern SHELL_ASKED = p("command|terminal|shell|bash|execute|install|uninstall");

    /**
     * A command fits only when the request shares a word with it ("clone" for git clone, "notes" for mkdir notes) or
     * asks for a command outright: "run through this with me" shares nothing with rm -rf, so it can't start it.
     */
    static boolean commandNamed(String command, String said) {
        String c = command == null ? "" : command.trim().toLowerCase(Locale.US);
        if (c.isEmpty() || SHELL_ASKED.matcher(said).matches()) {
            return true;
        }
        for (String part : c.split("[^a-z0-9]+")) {
            if (part.length() >= 3 && Pattern.compile("(?s).*\\b" + Pattern.quote(part) + "\\b.*").matcher(said).matches()) {
                return true;
            }
        }
        return false;
    }

    private static boolean words(BrainOrder order, String userSaid) {
        if (order == null) {
            return true;
        }
        String t = userSaid == null ? "" : userSaid.toLowerCase(Locale.US);
        switch (order.kind) {
            case SEARCH: case TIME: case CALC: case TOOL: case THINKTOGETHER: case HANDOVER: case SWITCH: case SAY: case GREET:
            case CANNOT: case IBIKONEARBY: case IBIKOSTATUS:
                return true;
            case IBIKOCONNECT:
                return MESH.matcher(t).matches() || p("connect|pair|link").matcher(t).matches();
            case IBIKOASK: case IBIKOKNOW: case IBIKOGET: case IBIKOBRAIN: case IBIKOTASK: case IBIKORADIO:
                // the pilot's words go to other phones only when the pilot named them
                return MESH.matcher(t).matches();
            case STAGE: case SCHEDULEPOST:
                return SHARE.matcher(t).matches();
            case SOCIAL: case SOCIALINTEL:
                return SOCIAL.matcher(t).matches();
            case CAMPAIGN:
                return CAMPAIGN.matcher(t).matches();
            case PHOTO: case IMAGE:
                return PICTURE.matcher(t).matches();
            case MAKEFILE:
                return FILE.matcher(t).matches();
            case SHELL:
                return SHELL.matcher(t).matches() && commandNamed(order.arg, t);
            case WORK:
                return WORK.matcher(t).matches();
            case WRITEPLAN:
                return WRITING.matcher(t).matches();
            case READFILES:
                return FILES.matcher(t).matches();
            case CARRYON:
                return CARRY.matcher(t).matches();
            case NEWCHAT:
                return NEW_CHAT.matcher(t).matches();
            case NAME:
                return NAME.matcher(t).matches();
            case UNZIP: case FINDZIP:
                return ZIP.matcher(t).matches();
            case PLANMODE:
                return PLAN.matcher(t).matches();
            case AUTOON: case AUTOOFF:
                return AUTO.matcher(t).matches();
            case RETRY:
                return AGAIN.matcher(t).matches();
            case SETTINGS:
                return SETTINGS.matcher(t).matches();
            case STEER:
                return p("tell the (job|task)|steer|focus on|skip the").matcher(t).matches();
            case CONFIRM: case CANCEL:
                // a yes or a no of the user's own; "say yes or no" (the question read back, or heard by the mic) is neither
                return YES_NO.matcher(t).matches() && !t.matches("(?is).*\\byes\\b.*\\bor\\b.*\\bno\\b.*");
            default:
                return false;
        }
    }
}
