package ai.ibiko.ibiko1;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Everyday talk answered as a person would: "lol", "bye", "tell me a joke", "I passed my exam!", "I feel like giving up",
 * Each rule matches the whole message, so a real question ("good morning, what is the capital of Ghana?") is
 * never taken for small talk. Two tiers:
 * <ul>
 *   <li>{@link #reply}: asked early, before the word and encyclopedia readers ("Can we be friends?" is not the TV show);
 *   <li>{@link #statement}: asked only when a statement would otherwise be stored ("ok", "yes", "it's raining here"), so
 *       a yes or no that answers Ibiko's own question is still read as that answer first.
 * </ul>
 * Replies rotate, so the same message doesn't always get the same words. Pure Java.
 */
public final class SmallTalk {
    private SmallTalk() {
    }

    private static final class Rule {
        final Pattern says;
        final String[] replies;
        int next;

        Rule(String says, String... replies) {
            this.says = Pattern.compile("^(?:" + says + ")$");
            this.replies = replies;
        }

        synchronized String reply() {
            return replies[next++ % replies.length];
        }
    }

    static final String[] JOKES = {
        "Why did the scarecrow win an award? Because he was outstanding in his field!",
        "Why don't skeletons fight each other? They don't have the guts.",
        "I told my phone a joke about charging. It didn't get it: it was too low on energy.",
        "Why did the maths book look sad? It had too many problems.",
        "What do you call a fish with no eyes? A fsh.",
        "Why did the bicycle fall over? It was two tired.",
        "Why can't you trust an atom? They make up everything.",
        "What did one wall say to the other? I'll meet you at the corner.",
    };

    static final String[] FACTS = {
        "Here's one: honey never spoils. Pots of honey thousands of years old have been found in Egyptian tombs, still good to eat.",
        "Here's one: an octopus has three hearts and blue blood.",
        "Here's one: Nigeria has more than 500 languages, one of the most of any country in the world.",
        "Here's one: light from the Sun takes about 8 minutes to reach the Earth.",
        "Here's one: your brain uses about a fifth of your body's energy, though it is only about 2% of your weight.",
        "Here's one: bananas are berries, but strawberries are not.",
        "Here's one: the Niger River flows about 4,180 km, through five countries, before it reaches the sea in Nigeria.",
        "Here's one: a day on Venus is longer than its year.",
    };

    private static final List<Rule> EARLY = new ArrayList<Rule>();
    private static final List<Rule> LATE = new ArrayList<Rule>();

    static {
        String me = "(?: ibiko)?";
        EARLY.add(new Rule("(?:good ?night|goodnite|nite|night night|sleep well|gn)" + me,
                "Good night! Sleep well.", "Good night, rest well. Talk tomorrow!"));
        EARLY.add(new Rule("(?:bye|bye bye|goodbye|good bye|see you(?: later| tomorrow| soon| next time)?|see ya|talk to you (?:later|tomorrow|soon)|ttyl|"
                + "later|catch you later|i have to go|i(?:'m| am) (?:leaving|off|going)(?: now)?|gotta go|i(?:'ll| will) be back|take care)" + me,
                "Bye for now! Come back anytime.", "Take care! Talk soon.", "See you! I'll be here."));
        EARLY.add(new Rule("(?:happy|merry) (?:new year|christmas|xmas|easter|sallah|eid|eid mubarak|sunday|monday|tuesday|wednesday|thursday|friday|"
                + "saturday|weekend|holidays?|independence day|valentine'?s(?: day)?|new month)(?: to you)?" + me + "|compliments of the season|eid mubarak",
                "Thank you, and the same to you! I hope it's a wonderful one."));
        EARLY.add(new Rule("(?:it'?s|it is|today is|today'?s) my birthday(?: today)?",
                "Happy birthday! I hope today is full of good things. How are you celebrating?"));
        EARLY.add(new Rule("i (?:just )?(?:passed|won|graduated|got promoted|got admitted|got married|got engaged|"
                + "got (?:a|the|my|an) (?:new )?(?:job|promotion|admission|visa|scholarship|offer|contract|car|house)|finished my \\w+|made it)(?: .{0,40})?",
                "Congratulations! That's great news, and you worked for it. How are you celebrating?",
                "That's wonderful, well done! I'm happy for you."));
        EARLY.add(new Rule("(?:congrats|congratulations|well done|good job|great job|nice work)" + me,
                "Thank you, that's kind of you!", "Thanks! Happy to help."));
        EARLY.add(new Rule("(?:lol|lmao|lmfao|rofl|ha(?:ha)+h?|he(?:he)+|that'?s (?:so |very |really )?funny|so funny|funny|you'?re funny)",
                "Glad that made you smile!", "Ha! I'm glad you liked it.", "Happy to make you laugh!"));
        EARLY.add(new Rule("(?:tell me|say|give me|do you know|share) (?:a|another|one more|some|any)(?: good| funny)? jokes?(?: please)?|"
                + "(?:make me laugh|another one|one more|say something funny|joke|jokes)(?: please)?", JOKES));
        EARLY.add(new Rule("(?:tell me|teach me|share) (?:something|a fact|a fun fact|an interesting fact|something interesting|something new|"
                + "something cool|something fun)(?: please)?|(?:fun fact|teach me something|surprise me|random fact)(?: please)?", FACTS));
        EARLY.add(new Rule("i love you(?: so much| too| ibiko| very much)?",
                "That's sweet of you! I'm always happy to be here for you."));
        EARLY.add(new Rule("(?:you'?re|you are|be) my (?:best )?friend|can we be friends|will you be my friend|are we friends|let'?s be friends",
                "Of course! I'm happy to be your friend. Tell me about yourself; I'll remember."));
        EARLY.add(new Rule("(?:you'?re|you are) (?:so |very |really )?(?:helpful|smart|clever|amazing|awesome|great|the best|good|brilliant|nice|kind|cool)" + me
                + "|(?:i like you|i appreciate you|good bot|nice one)",
                "Thank you, that's kind! Happy to help.", "Thanks! That means a lot."));
        EARLY.add(new Rule("(?:you'?re|you are) (?:so |very |really )?(?:stupid|dumb|useless|bad|annoying|slow|terrible|rubbish|wrong)|you suck|you don'?t know anything",
                "Sorry I let you down. Tell me what I got wrong and I'll do better.",
                "I hear you. Show me where I went wrong and I'll learn from it."));
        // "let's …": an invitation, answered as one (it used to be kept as a statement: "Noted.")
        EARLY.add(new Rule("let'?s (?:go for a )?(?:drive|ride|road ?trip|go for a ride|hit the road)(?: .{0,30})?",
                "I can't drive, but I can ride along! Where are you going? I can check the distance, the weather there, or find a good stop on the way.",
                "Sounds good! Where to? I can help with the route, the weather or places to stop."));
        EARLY.add(new Rule("let'?s (?:go|go out|go somewhere|hang out)(?: now| today| out)?",
                "I'd love to come along, in your pocket at least! Where are you thinking of going?"));
        EARLY.add(new Rule("let'?s (?:talk|chat|gist|have a chat|have a conversation)(?: .{0,30})?",
                "Sure! What's on your mind?", "I'm all ears. What shall we talk about?"));
        EARLY.add(new Rule("let'?s (?:play|play a game|play something)(?: .{0,30})?",
                "Let's play! I can quiz you on general knowledge, give you riddles, or play a word game. Which one?"));
        EARLY.add(new Rule("let'?s (?:start|begin|do it|do this|get started|get to work|go ahead|continue)",
                "Ready when you are! What are we starting?"));
        EARLY.add(new Rule("let'?s (?:eat|have lunch|have dinner|have breakfast|get food)",
                "Enjoy your meal! If you need ideas for what to cook, just ask."));
        EARLY.add(new Rule("let'?s learn(?: something)?(?: new)?",
                "Great idea! Pick a topic, or I can tell you an interesting fact to start. What would you like to learn?"));
        EARLY.add(new Rule("(?:sorry|i'?m sorry|my bad|my apologies|forgive me|pardon)" + me,
                "No problem at all.", "It's all good, don't worry."));
        EARLY.add(new Rule("(?:nice|good|great|pleased|glad) to meet you(?: too)?" + me,
                "Nice to meet you too! What should I call you?"));
        EARLY.add(new Rule("(?:can you help me|i need (?:your )?help|please help(?: me)?|help me|i need (?:some )?advice|"
                + "can i ask you something|i have a question)(?: please)?",
                "Of course. What do you need help with?", "Sure, tell me what's going on and I'll do my best."));
        EARLY.add(new Rule("how (?:was|is) your day(?: today)?|how was your (?:night|weekend|morning)|how'?s your day(?: going)?",
                "Busy and good: lots of questions to think about! How was yours?"));
        EARLY.add(new Rule("what (?:are you|you) (?:up to|doing)(?: now| today)?|wyd",
                "Just here, ready to help. What are you up to?"));
        EARLY.add(new Rule("what'?s new|anything new|what is new",
                "Not much on my side: just learning from our chats. What's new with you?"));
        EARLY.add(new Rule("(?:motivate me|encourage me|i need motivation|give me (?:some )?motivation|inspire me)(?: please)?",
                "You've already handled every hard day you've had so far. Pick one small step you can do in the next hour, and do just that. Progress, not perfection.",
                "Start where you are, with what you have. Small steps every day add up to big results. What's one thing you can do today?"));
        EARLY.add(new Rule("i (?:feel like|want to|wanna|am going to|'?m going to) (?:give up|giving up|quit|quitting)(?: .{0,30})?|i(?:'m| am) giving up|i can'?t do this(?: anymore)?",
                "Don't give up yet. Feeling this way means you've been trying hard. Rest if you need to, then take one small step. What's the hardest part right now?"));
        EARLY.add(new Rule("i can'?t sleep|i'?m not able to sleep|i couldn'?t sleep|i have insomnia",
                "Sorry you can't sleep. Try putting the phone down soon, dimming the lights and breathing slowly for a few minutes. Want a few more tips, or shall we just talk for a bit?"));
        EARLY.add(new Rule("what (?:should|can|shall) i (?:eat|cook|have)(?: for (?:breakfast|lunch|dinner|supper))?(?: today| tonight| now)?",
                "How about something quick, like jollof rice, beans and plantain, or noodles with egg? Tell me what you have at home and I'll suggest a recipe."));
        EARLY.add(new Rule("i(?:'m| am) (?:learning|studying) (?:to code|coding|programming|python|java|javascript|kotlin|web development|html)(?: .{0,30})?",
                "That's great! I can explain ideas, check your code or give you small exercises. What are you working on?"));
        EARLY.add(new Rule("i want to (?:start|open|run) (?:a|my own|my) (?:business|company|shop|startup)(?: .{0,30})?",
                "That's exciting! What kind of business? I can help you think through the idea, the costs, your customers and a simple plan."));
        EARLY.add(new Rule("(?:really|seriously|are you serious|is that so|is that true|for real)",
                "Yes, really. Want me to explain more?"));
        EARLY.add(new Rule("(?:i don'?t believe you|i doubt (?:it|that)|that can'?t be (?:true|right)|you'?re lying|liar)",
                "Fair enough: check me. Tap the steps above my answer to see where it came from, or tell me what you know and I'll compare."));

        LATE.add(new Rule("(?:ok|okay|k|kk|alright|all right|got it|understood|noted|sure|fine|cool|okay cool|ok cool|great|nice|good|perfect|awesome|"
                + "i see|i understand|makes sense|that makes sense|right|true|exactly)" + "(?: thanks?| thank you)?",
                "Great! What would you like to do next?", "Alright. Anything else on your mind?"));
        LATE.add(new Rule("(?:wow|whoa|woah|interesting|hmm+|oh+|ah+|amazing|that'?s (?:interesting|amazing|cool|nice|great|crazy|wild)|no way)",
                "Right? Want to know more about it, or shall we move on to something else?"));
        LATE.add(new Rule("(?:yes|yeah|yep|yup|yes please|of course|ofc)",
                "Okay! What would you like to do?"));
        LATE.add(new Rule("(?:no|nope|nah|no thanks|no thank you|not really|not now)",
                "No problem. Let me know if you need anything."));
        LATE.add(new Rule("(?:maybe|perhaps|not sure|i'?m not sure|i don'?t know|idk|dunno)",
                "That's fine. Take your time; I'm here when you're ready."));
        LATE.add(new Rule("(?:that'?s|this is|you'?re|it'?s) (?:wrong|not right|not correct|incorrect)",
                "Thanks for telling me. What's the right answer? I'll check it and keep it if it holds up."));
        LATE.add(new Rule("(?:it'?s|it is) (?:raining|pouring)(?: here| today| outside| now)*|the weather is (?:rainy|wet)(?: today| here)*",
                "Stay dry! A good time to stay in."));
        LATE.add(new Rule("(?:it'?s|it is|the weather is) (?:very |so |really )?(?:hot|sunny|warm)(?: here| today| outside| now)*",
                "Stay cool and drink plenty of water."));
        LATE.add(new Rule("(?:it'?s|it is|the weather is) (?:very |so |really )?(?:cold|chilly|freezing|windy)(?: here| today| outside| now)*",
                "Keep warm!"));
        LATE.add(new Rule("my phone is (?:very |so |really )?(?:slow|lagging|hanging)",
                "Try closing apps you aren't using and restarting the phone; freeing some storage helps too. Want more tips?"));
        LATE.add(new Rule("my day (?:was|has been|is) (?:very |so |really )?(?:long|stressful|hard|tough|bad|rough|busy|tiring|exhausting)",
                "Sounds like a long one. Rest a bit; you've earned it. Want to tell me about it?"));
        LATE.add(new Rule("my day (?:was|has been|is) (?:very |so |really )?(?:good|great|nice|fine|okay|ok|awesome|amazing)",
                "Glad your day went well! What made it good?"));
        LATE.add(new Rule("i(?:'m| am) going to (?:the )?(?:church|mosque|market|work|school|class|office|gym|bed|sleep|shop|shops|bank|hospital|party)(?: now| today| tonight)?",
                "Alright, have a good time! I'll be here when you're back."));
        LATE.add(new Rule("i (?:went|have been|'ve been) to (?:the )?(?:church|mosque|market|work|school|class|office|gym|shop|shops|bank|hospital|party|beach|cinema|mall)(?: today| yesterday| this morning)?",
                "How was it?"));
        LATE.add(new Rule("i(?:'m| am) back",
                "Welcome back! What's next?"));
    }

    /** Lower case, plain apostrophes, no closing marks or emoji, no "o" / "ibiko" at the end, single spaces. */
    static String plain(String said) {
        String t = said == null ? "" : said.toLowerCase(Locale.ROOT).replace('’', '\'').replace('‘', '\'');
        t = t.replaceAll("[\\p{So}\\p{Cn}\\uFE0F]+", " ").replaceAll("[.!?,…~\\s]+$", "").replaceAll("^[\\s,]+", "");
        return t.replaceAll("\\s+", " ").trim();
    }

    /** The early tier: small talk that must not reach the word or encyclopedia readers. Null when it isn't. */
    public static String reply(String said) {
        String r = help(said);
        if (r == null) {
            r = match(EARLY, said);
        }
        if (r == null && said != null && said.trim().contains("\n")) {
            // "I want to buy a car\nHow do I make money?": the last line asks; the lines before it are the context
            String[] lines = said.trim().split("\\s*\\n\\s*");
            String last = lines[lines.length - 1];
            r = help(last + " " + String.join(" ", java.util.Arrays.copyOf(lines, lines.length - 1)));
            if (r == null) {
                r = match(EARLY, last);
            }
        }
        return r;
    }

    private static final Pattern CAN_YOU_DO = Pattern.compile("^(?:can|could|do) you (cook|bake|fry|boil|grill|roast|prepare|drive|clean|wash|"
            + "iron|sweep|carry|walk|swim|eat|drink|dance|play football|lift)\\b ?(.{0,60})$");
    private static final Pattern WHAT_ABOUT = Pattern.compile("^(?:(?:how|what) about ([a-z][a-z ]{1,40}?),? )?what (?:can|could) you do "
            + "(?:about|with|for) (?:it|that|them|this|([a-z][a-z ]{1,40}))$");
    private static final Pattern MONEY = Pattern.compile("^(?:.*\\b)?(?:how (?:do|can|could|should|would) i|ways to|tips (?:to|for)|help me|"
            + "i want to|i need to) (?:make|earn|raise) (?:more |extra |some |quick |good )?(?:money|income|cash)\\b(.*)$");
    private static final Pattern SAVE = Pattern.compile("^(?:how (?:do|can|could|should) i|ways to|tips (?:to|for)|help me) save (?:more )?money\\b.*$");

    /**
     * Answers that take the person's own words: what Ibiko can't do with its hands ("can you cook spaghetti?"), what it
     * can do about a thing ("how about clothes, what can you do about it?"), and practical advice on money. Null when
     * the message is none of these.
     */
    static String help(String said) {
        String t = plain(said);
        java.util.regex.Matcher m = CAN_YOU_DO.matcher(t);
        if (m.matches() && !m.group(2).matches(".*\\b(code|file|files|text|data|list|document|app|project|repo|photo|image|chat)\\b.*")) {
            String verb = m.group(1), what = m.group(2).trim();
            boolean food = verb.matches("cook|bake|fry|boil|grill|roast|prepare");
            return "I can't " + verb + (what.isEmpty() ? "" : " " + what) + " myself: I'm an AI on your phone, with no hands. "
                    + (food ? "But I can walk you through it. Ask me \"how do I " + verb + (what.isEmpty() ? " it" : " " + what)
                    + "?\" and I'll find simple steps." : "But I can help you plan it, find options or look things up. What do you need?");
        }
        m = WHAT_ABOUT.matcher(t);
        if (m.matches() && (m.group(1) != null || m.group(2) != null)) {
            String thing = (m.group(2) != null ? m.group(2) : m.group(1)).trim();
            return "With " + thing + ", I can help in a few ways: look things up and compare options and prices, make a plan or a"
                    + " shopping list, give tips (for clothes: what to wear, washing and care, sizing), or write a message or post"
                    + " about it. What would you like to do?";
        }
        m = MONEY.matcher(t);
        if (m.matches()) {
            boolean car = t.matches(".*\\b(car|vehicle|motor)\\b.*");
            return "Here are practical ways to make more money:\n"
                    + "1. Sell a skill you already have: hair, tailoring, phone repair, tutoring, cooking, design or writing. Start with"
                    + " people you know and ask them to tell others.\n"
                    + "2. Sell things online or in your area: items you no longer use, or buy small goods in bulk and resell.\n"
                    + "3. Take extra work: weekend jobs, deliveries, or freelance work online (Upwork, Fiverr) if you have a skill.\n"
                    + "4. Learn a skill that pays more: coding, data analysis, digital marketing or a trade. Free courses can get you started.\n"
                    + "5. Cut spending at the same time: every naira you don't spend is one you keep.\n"
                    + (car ? "For the car: decide the price you're aiming for, save a fixed amount every month in a separate account,"
                    + " and work out how many months it will take; I can do that maths with you.\n" : "")
                    + "Be careful of anything that promises quick, guaranteed money: that's how most scams start. What skills or"
                    + " resources do you have? I'll help you pick the best option.";
        }
        if (SAVE.matcher(t).matches()) {
            return "Here's how to save more:\n1. Pay yourself first: move a fixed amount to savings as soon as you're paid.\n"
                    + "2. Write down what you spend for one month; most people find money leaking on small things.\n"
                    + "3. Cook more and buy food in bulk at the market.\n4. Cut subscriptions and data plans you don't use.\n"
                    + "5. Keep savings in a separate account so it isn't easy to spend.\nTell me your income and main costs and I'll make you a budget.";
        }
        return null;
    }

    /**
     * The late tier, for a statement that would otherwise be kept as a fact: acknowledgements, yes and no on their own,
     * the weather, the pilot's day; and how the pilot is ("I'm good, thanks" after "How about you?"). Null when it isn't.
     */
    public static String statement(String said) {
        String early = reply(said);
        if (early != null) {
            return early;
        }
        String t = plain(said);
        if (t.isEmpty() || t.length() > 60) {
            return null;
        }
        boolean thanked = t.matches(".*\\b(thanks?|thank you|thank u|thx)\\b.*");
        if (FEEL_BAD.matcher(t).matches()) {
            return "Sorry to hear that. Do you want to talk about it, or shall I help with something to take your mind off it?";
        }
        if (FEEL_GOOD.matcher(t).matches()) {
            return (thanked ? "Glad to hear it, and thanks for asking." : "Glad to hear it!") + " What would you like to do today?";
        }
        if (THANKS.matcher(t).matches()) {
            return "You're welcome! Anything else I can help with?";
        }
        return match(LATE, said);
    }

    private static final String TAIL = "(?:,? (?:thanks?|thank you|thank u|too|and you|how about you|ibiko|thanks for asking))*";
    static final Pattern FEEL_GOOD = Pattern.compile("^(?:(?:i'?m|i am|am|i'?ve been|i feel|feeling|doing|all|everything(?:'s| is)) )?"
            + "(?:very |really |pretty |so |quite |super )?(?:good|fine|great|well|ok|okay|alright|all right|excellent|fantastic|wonderful|"
            + "happy|not bad|doing well|doing good|doing great|doing fine|blessed|"
            + "happy today|good today|great today)" + TAIL + "$");
    static final Pattern FEEL_BAD = Pattern.compile("^(?:(?:i'?m|i am|am|i feel|feeling) )?(?:very |really |so |a bit |quite |kind of |kinda )?"
            + "(?:tired|sad|sick|ill|bored|stressed|exhausted|not (?:so |too |very )?(?:good|great|well|fine|okay|ok)|unwell|down|upset|angry|"
            + "frustrated|worried|lonely|depressed|anxious)(?: today| right now| now| (?:about|at|with|because of) .{1,40})?" + TAIL + "$");
    static final Pattern THANKS = Pattern.compile("^(?:thanks?|thank you|thank u|thx|ty|many thanks|thanks a lot|thanks so much|thank you so much|"
            + "i appreciate (?:it|that))(?: (?:so much|a lot|very much|ibiko|sir|ma|again))*$");

    private static String match(List<Rule> rules, String said) {
        String t = plain(said);
        if (t.isEmpty() || t.length() > 80) {
            return null;
        }
        for (Rule r : rules) {
            if (r.says.matcher(t).matches()) {
                return r.reply();
            }
        }
        return null;
    }
}
