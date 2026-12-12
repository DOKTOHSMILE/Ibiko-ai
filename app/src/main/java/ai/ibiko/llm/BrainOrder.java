package ai.ibiko.llm;

/**
 * The brain reads the user and answers with one order. Ibiko carries out only an order it has a function for.
 */
public final class BrainOrder {
    public enum Kind {
        SAY, PHOTO, UNZIP, FINDZIP, NAME, GREET, TIME, SHELL, SEARCH, TOOL, IMAGE, SOCIAL, CANNOT,
        // the suit's controls, only ever from a brain's code (never from the user's words)
        CALC, MAKEFILE, STAGE, SOCIALINTEL, SCHEDULEPOST, NEWCHAT, SWITCH, PLANMODE, AUTOON, AUTOOFF, RETRY, SETTINGS,
        CAMPAIGN, ADVERT, VIDEOAD, HANDOVER, WORK, WRITEPLAN, THINKTOGETHER, READFILES, CARRYON, CONFIRM, CANCEL, STEER, IBIKOASK, IBIKONEARBY, IBIKOSTATUS, IBIKOCONNECT, IBIKOKNOW, IBIKOGET, IBIKOBRAIN, IBIKOTASK, IBIKORADIO
    }

    public final Kind kind;
    public final String arg;
    public final String speech;

    private BrainOrder(Kind kind, String arg, String speech) {
        this.kind = kind;
        this.arg = arg == null ? "" : arg;
        this.speech = speech == null ? "" : speech;
    }

    public static String prompt() {
        return prompt("");
    }

    /**
     * As {@link #prompt()}, with the connectors' tools the brain may use ({@code tools}: one "- name <argument>:
     * what it does" a line, or empty): it asks for one with "DO TOOL name argument".
     */
    public static String prompt(String tools) {
        String base = basePrompt();
        if (tools == null || tools.trim().isEmpty()) {
            return base;
        }
        return base.replace(" /no_think", "") + " When the answer needs the user's own data or something you don't know,"
                + " reply DO TOOL and one of these tools with its argument, for example DO TOOL github.issues owner/repo:"
                + tools + " /no_think";
    }

    /**
     * For one call that both answers and acts: the suit's functions and their machine codes, which only the brain
     * writes (on its reply's first line) after reading what the user means. See {@link ai.ibiko.suit.FunctionCode}.
     */
    public static String actions(String tools) {
        return ai.ibiko.suit.FunctionCode.instructions(tools, null);
    }

    /** The order a brain's code stands for. */
    public static BrainOrder fromCode(ai.ibiko.suit.FunctionCode.Call c) {
        if (c == null) {
            return null;
        }
        switch (c.code) {
            case SR: return new BrainOrder(Kind.SEARCH, c.args, "");
            case SH: return new BrainOrder(Kind.SHELL, c.args, "");
            case TL: return new BrainOrder(Kind.TOOL, c.args, "");
            case PH: return new BrainOrder(Kind.PHOTO, c.args, "");
            case IM: return new BrainOrder(Kind.IMAGE, c.args, "");
            case SO: return read("DO SOCIAL " + c.args);
            case TM: return new BrainOrder(Kind.TIME, "", "");
            case NM: return new BrainOrder(Kind.NAME, c.args, "");
            case UZ: return new BrainOrder(Kind.UNZIP, "", "");
            case FZ: return new BrainOrder(Kind.FINDZIP, "", "");
            case CA: return new BrainOrder(Kind.CALC, c.args, "");
            case MF: return new BrainOrder(Kind.MAKEFILE, c.args.isEmpty() ? "pdf" : c.args.trim().split("\\s+")[0], "");
            case AC: return new BrainOrder(Kind.STAGE, c.args, "");
            case SI: return new BrainOrder(Kind.SOCIALINTEL, c.args, "");
            case SP: return new BrainOrder(Kind.SCHEDULEPOST, c.args, "");
            case CM: return new BrainOrder(Kind.CAMPAIGN, c.args, "");
            case AD: return new BrainOrder(Kind.ADVERT, c.args, "");
            case VA: return new BrainOrder(Kind.VIDEOAD, c.args, "");
            case NC: return new BrainOrder(Kind.NEWCHAT, "", "");
            case SW: return new BrainOrder(Kind.SWITCH, c.args.trim().toLowerCase(java.util.Locale.US), "");
            case HO: return new BrainOrder(Kind.HANDOVER, c.args.trim().toLowerCase(java.util.Locale.US).replaceAll("[^a-z].*$", ""), "");
            case WK: return new BrainOrder(Kind.WORK, "", "");
            case WP: return new BrainOrder(Kind.WRITEPLAN, "", "");
            case TT: return new BrainOrder(Kind.THINKTOGETHER, "", "");
            case RF: return new BrainOrder(Kind.READFILES, "", "");
            case CO: return new BrainOrder(Kind.CARRYON, "", "");
            case ST: return new BrainOrder(Kind.STEER, c.args, "");
            case YS: return new BrainOrder(Kind.CONFIRM, "", "");
            case CX: return new BrainOrder(Kind.CANCEL, "", "");
            case PM: return new BrainOrder(Kind.PLANMODE, "", "");
            case AO: return new BrainOrder(Kind.AUTOON, "", "");
            case AF: return new BrainOrder(Kind.AUTOOFF, "", "");
            case RT: return new BrainOrder(Kind.RETRY, "", "");
            case OS: return new BrainOrder(Kind.SETTINGS, "", "");
            case IA: return new BrainOrder(Kind.IBIKOASK, c.args, "");
            case IN: return new BrainOrder(Kind.IBIKONEARBY, "", "");
            case IS: return new BrainOrder(Kind.IBIKOSTATUS, "", "");
            case IC: return new BrainOrder(Kind.IBIKOCONNECT, c.args, "");
            case IK: return new BrainOrder(Kind.IBIKOKNOW, c.args, "");
            case IG: return new BrainOrder(Kind.IBIKOGET, c.args, "");
            case IB: return new BrainOrder(Kind.IBIKOBRAIN, c.args, "");
            case IT: return new BrainOrder(Kind.IBIKOTASK, c.args, "");
            case IR: return new BrainOrder(Kind.IBIKORADIO, c.args, "");
            default: return null;
        }
    }

    /** The order on a reply's first line, written as the suit's code ("§SR weather"); null for a plain answer. */
    public static BrainOrder leading(String reply) {
        return fromCode(ai.ibiko.suit.FunctionCode.parse(reply));
    }

    /** The reply without its code line. */
    public static String withoutOrder(String reply) {
        return ai.ibiko.suit.FunctionCode.withoutCode(reply);
    }

    private static final java.util.regex.Pattern STALL = java.util.regex.Pattern.compile("(?i)\\b(?:i haven'?t|i have not|i'?ve not)"
            + " (?:yet )?(?:read|inspected|looked|opened|seen|checked|gone through)\\b|\\btell me (?:which|what|to go ahead|if)"
            + "|\\b(?:if you want|just tell me|just say|let me know if you(?:'d| would) like|shall i|should i (?:start|begin|go ahead))"
            + "|\\bplease ask me to\\b|\\bready to start\\b|\\bso i can start\\b");

    /** A reply that only says the work hasn't begun and asks leave to begin it. */
    public static boolean stalls(String reply) {
        return reply != null && reply.length() < 900 && STALL.matcher(reply).find();
    }

    /** A sentence that says something is already done ("Thread posted to your X account.", "I've pushed it."). */
    private static final java.util.regex.Pattern DONE = java.util.regex.Pattern.compile(
            "(?i)\\b(?:posted|shared|sent|published|tweeted|scheduled|pushed|merged|deployed|uploaded|created|saved|unzipped"
                    + "|installed|deleted|commented|replied|done|completed|finished|fixed)\\b");
    private static final java.util.regex.Pattern NOT_YET = java.util.regex.Pattern.compile(
            "(?i)\\b(?:will|i'll|let me|going to|about to|once|when|if|after|before|should|can|could|would|ready to|waiting)\\b|\\?");

    /**
     * The words a brain wrote beside an action, without any sentence that says the action is already done: Ibiko
     * carries the action out after the reply and says what really happened, so "Thread posted to your X account."
     * written before the post was even tried (and then refused) is never shown. A plain reply is left as it is.
     */
    public static String noClaim(String words, Kind kind) {
        if (words == null || kind == null) {
            return words;
        }
        switch (kind) {
            case SAY: case GREET: case TIME: case NAME: case CALC: case CANNOT: case RETRY: case NEWCHAT: case SWITCH:
                return words;
            default:
                break;
        }
        StringBuilder out = new StringBuilder();
        for (String sentence : words.split("(?<=[.!])\\s+")) {
            if (DONE.matcher(sentence).find() && !NOT_YET.matcher(sentence).find()) {
                continue; // a claim made before the work ran
            }
            out.append(out.length() == 0 ? "" : " ").append(sentence);
        }
        return out.toString().trim();
    }

    private static String basePrompt() {
        return "You are the brain. The user speaks only to you. Ibiko does not answer them."
                + " Read their words and reply with exactly one line."
                + " If they want a job this device can do, reply DO and one code:"
                + " DO PHOTO <subject>, DO UNZIP, DO FINDZIP, DO NAME <call me>,"
                + " DO GREET, DO TIME,"
                + " DO SHELL <one shell command that does what they asked> (when they want something run, built, tested,"
                + " installed, listed or checked on this device: write the real command yourself, e.g. \"which python\""
                + " becomes DO SHELL python3 --version; a full Linux with python3, node, git, gcc, pip and pkg is here when"
                + " Termux is installed),"
                + " DO IMAGE <what the picture shows, its style and colours> (an icon, a logo, an illustration, a 2D cartoon, a cartoon video, any picture to make),"
                + " DO SOCIAL SEARCH <network>: <words> (what people post), DO SOCIAL TRENDING <network>,"
                + " DO SOCIAL CONNECT <network> (sign in), DO SOCIAL POST <network>: <what about> (write a post),"
                + " DO SOCIAL HELP (how to use their social accounts). Networks: facebook, x, instagram, reddit."
                + " The app is Ibiko, one assistant. It is not a person and it has no other personas."
                + " If they ask who they are talking to, reply SAY and Ibiko."
                + " If they are just talking, reply SAY and one short sentence."
                + " If the job is not one of those codes, reply CANNOT and a short reason."
                + " No other words. /no_think";
    }

    public static BrainOrder read(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        String line = raw.trim();
        int nl = line.indexOf('\n');
        if (nl >= 0) {
            line = line.substring(0, nl).trim();
        }
        String upper = line.toUpperCase(java.util.Locale.US);
        if (upper.startsWith("CANNOT")) {
            String why = line.length() > 6 ? line.substring(6).trim() : "";
            return new BrainOrder(Kind.CANNOT, "", why);
        }
        if (upper.matches("^SAY\\b.*")) {
            // "SAY hello", "SAY: hello"; a bare "SAY" is the order word with nothing said (a small model's slip),
            // never the answer itself: no order, so the reply is asked for plainly instead
            String said = line.substring(3).replaceFirst("^[\\s:.,-]+", "").trim();
            return said.isEmpty() ? null : new BrainOrder(Kind.SAY, "", said);
        }
        if (upper.startsWith("DO ")) {
            String rest = line.substring(3).trim();
            int sp = rest.indexOf(' ');
            String code = (sp < 0 ? rest : rest.substring(0, sp)).toUpperCase(java.util.Locale.US);
            String arg = sp < 0 ? "" : rest.substring(sp + 1).trim();
            if ("PHOTO".equals(code) && !arg.isEmpty()) {
                return new BrainOrder(Kind.PHOTO, arg, "");
            }
            if ("UNZIP".equals(code)) {
                return new BrainOrder(Kind.UNZIP, "", "");
            }
            if ("FINDZIP".equals(code)) {
                return new BrainOrder(Kind.FINDZIP, "", "");
            }
            if ("NAME".equals(code) && !arg.isEmpty()) {
                return new BrainOrder(Kind.NAME, arg, "");
            }
            if ("GREET".equals(code)) {
                return new BrainOrder(Kind.GREET, "", "");
            }
            if ("TIME".equals(code)) {
                return new BrainOrder(Kind.TIME, "", "");
            }
            if ("SHELL".equals(code) && !arg.isEmpty()) {
                return new BrainOrder(Kind.SHELL, arg, "");
            }
            if ("SEARCH".equals(code) && !arg.isEmpty()) {
                return new BrainOrder(Kind.SEARCH, arg, ""); // look it up on the web: the model asked for it
            }
            if ("TOOL".equals(code) && !arg.isEmpty()) {
                return new BrainOrder(Kind.TOOL, arg, "");
            }
            if (("IMAGE".equals(code) || "BUILD".equals(code)) && !arg.isEmpty()) {
                return new BrainOrder(Kind.IMAGE, arg, ""); // an older brain's BUILD: a picture of it (there is no 3D)
            }
            if ("SOCIAL".equals(code) && !arg.isEmpty()) {
                return new BrainOrder(Kind.SOCIAL, arg.replaceFirst("^(?i)(search|trending|connect|post|help)\\b", "$1").toLowerCase(java.util.Locale.US)
                        .replaceFirst("^(search|post)\\s+(\\w+)\\s*:?\\s*", "$1 $2: ").trim(), "");
            }
            return new BrainOrder(Kind.CANNOT, code, "That isn't a function I have.");
        }
        return new BrainOrder(Kind.SAY, "", ActionTags.strip(raw).trim());
    }

    /**
     * The model's order wins when it names a function. If it only talked, a job this phone already has
     * (a name, a zip, the time) is still carried out.
     */
    public static BrainOrder decide(String user, String modelRaw) {
        BrainOrder order = read(modelRaw);
        if (order != null && order.kind != Kind.SAY) {
            return order;
        }
        String said = user == null ? "" : user.trim();
        if (ai.ibiko.brain.Onboarding.introduce(said) != null) {
            return read("DO NAME " + said);
        }
        String t = said.toLowerCase(java.util.Locale.US);
        if (t.contains("unzip") && t.contains("zip")) {
            return read("DO UNZIP");
        }
        if ((t.contains("find") || t.contains("search") || t.contains("where")) && t.contains("zip")) {
            return read("DO FINDZIP");
        }
        if (t.contains("what time") || t.contains("what's the time")) {
            return read("DO TIME");
        }
        // the same orders the model gives, recognised at once when the words leave no doubt
        BrainOrder social = socialOrder(said);
        if (social != null) {
            return social;
        }
        String picture = imageOf(said);
        if (picture != null) {
            return new BrainOrder(Kind.IMAGE, picture, ""); // a picture to make: "generate a call icon", "draw a lion"
        }
        String photo = pictureOf(said);
        if (photo != null) {
            return new BrainOrder(Kind.PHOTO, photo, "");
        }
        if (needsLookup(said)) {
            return new BrainOrder(Kind.SEARCH, said, "");
        }
        return order;
    }

    /** A social request in plain words, as the order the model would give for it; null when it isn't one. */
    static BrainOrder socialOrder(String said) {
        ai.ibiko.social.Platform link = ai.ibiko.social.SocialAsk.connect(said);
        if (link != null) {
            return new BrainOrder(Kind.SOCIAL, "connect " + link.name().toLowerCase(java.util.Locale.US), "");
        }
        if (ai.ibiko.social.SocialAsk.help(said)) {
            return new BrainOrder(Kind.SOCIAL, "help", "");
        }
        String[] under = ai.ibiko.social.PostDrafts.comment(said);
        if (under != null) {
            return new BrainOrder(Kind.SOCIAL, "comment " + under[0] + ": " + under[1] + " " + under[2], "");
        }
        String[] post = ai.ibiko.social.SocialAsk.compose(said);
        if (post != null) {
            return new BrainOrder(Kind.SOCIAL, "post " + post[0].toLowerCase(java.util.Locale.US).replace(" ", "") + ": " + post[1], "");
        }
        ai.ibiko.social.SocialAsk ask = ai.ibiko.social.SocialAsk.parse(said);
        if (ask != null) {
            String net = ask.platform == null ? "all" : ask.platform.name().toLowerCase(java.util.Locale.US);
            return new BrainOrder(Kind.SOCIAL, ask.trending ? "trending " + net : "search " + net + ": " + ask.query, "");
        }
        return null;
    }

    /** A real question, not a name, the time, or a picture. */
    static boolean needsLookup(String said) {
        if (said == null) {
            return false;
        }
        String low = said.trim().toLowerCase(java.util.Locale.US).replaceAll("[.!?]+$", "");
        if (low.length() < 16 || low.contains("my name") || low.startsWith("what time")
                || low.startsWith("what's the time") || low.startsWith("how are you")
                || low.startsWith("how's it")
                || ai.ibiko.llm.ModePrompt.introduce("create", said) != null) {
            return false;
        }
        return low.contains("?") || low.startsWith("what ") || low.startsWith("why ")
                || low.startsWith("how ") || low.startsWith("explain") || low.startsWith("where ")
                || low.startsWith("when ") || low.startsWith("who ");
    }

    /** "show me a banana", "draw me a banana", or just "banana". Null when it is not a picture. */
    static String pictureOf(String said) {
        if (said == null) {
            return null;
        }
        String drawn = DrawPrompt.subject(said);
        if (drawn != null) {
            return drawn;
        }
        String t = said.trim().toLowerCase(java.util.Locale.US).replaceAll("[.!?]+$", "");
        java.util.regex.Matcher show = java.util.regex.Pattern.compile(
                "^(?:please )?(?:show|see)(?: me)?(?: a| an| the| some)? (.+)$").matcher(t);
        if (show.matches()) {
            return tidyPicture(show.group(1));
        }
        java.util.regex.Matcher of = java.util.regex.Pattern.compile(
                "^(?:a |an |the )?(?:picture|photo|photograph|image) of (.+)$").matcher(t);
        if (of.matches()) {
            return tidyPicture(of.group(1));
        }
        if (t.matches("continue|again|more|next|stop|wait|pause|resume|cancel|hello|hey|hi|yes|no|okay|ok|thanks|please|why|how|what|who|help")) {
            return null;
        }
        java.util.regex.Matcher search = java.util.regex.Pattern.compile(
                "^(?:please )?(?:search|look up|lookup|fetch|get|find)(?: me)?(?: (?:a|an|the))?(?: (?:photo|photograph|picture|image))?(?: (?:of|for|if))?(?: (?:a|an|the))? (.+)$")
                .matcher(t);
        if (search.matches()) {
            return tidyPicture(search.group(1));
        }
        // a single word ("retry", "car") is not a photo search: it goes to the model with the chat so far, which
        // knows what it refers to
        return null;
    }

    private static String tidyPicture(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim().replaceAll("^(a|an|the|some) ", "");
        return s.isEmpty() || s.split(" ").length > 6 ? null : s;
    }

    private static final java.util.regex.Pattern IMAGE_ASK = java.util.regex.Pattern.compile("(?i)^(?:please |can you |could you )?"
            + "(?:generate|create|make|draw|design|paint|sketch|render)(?: me| us)? (?:a |an |the |some )?"
            + "(?:(?:[a-z0-9-]+ ){0,3}(?:image|picture|icon|logo|illustration|drawing|artwork"
            + "|poster|wallpaper|banner|sticker|avatar|emoji|cartoon|painting|sketch|graphic))s?\\b.*$");

    /** What to picture when the words plainly ask for a picture to be made ("generate a call icon"), else null. */
    public static String imageOf(String said) {
        String t = said == null ? "" : said.trim().replaceAll("[.!?]+$", "");
        if (IMAGE_ASK.matcher(t).matches()) {
            return t;
        }
        // "make an animated video of a fox", "create a 2D cartoon clip about saving money"
        boolean film = t.matches("(?is)^(?:please |can you |could you )?(?:generate|create|make|produce|animate|draw|design|render)\\b.*")
                && ai.ibiko.design.Cartoon.video(t);
        return film ? t : null;
    }
}
