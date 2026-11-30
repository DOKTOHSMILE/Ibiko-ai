#!/usr/bin/env python3
"""Builds a balanced starter training file (about 40,000 chats) from the full TrainingSet files, plus everyday
conversation, so a trained adapter learns to talk as well as to know.

    python3 tools/build_starter_set.py <dir with ibiko-training.jsonl and ibiko-training-encyclopedia-cc-by-sa.jsonl> <out.jsonl>

Mix: built-in facts 15,000 (every kind), common dictionary words 9,000, synonyms/opposites of common words 4,000,
encyclopedia openings 9,000, every saying, phrasal verb, figure, percentage and correction, and conversation
(greetings, how are you, thanks, feelings, what Ibiko can do), each conversation example six times.
Held-back test lines are never used. Seeded: the same file each time."""
import collections, json, random, re, sys

src, out = sys.argv[1], sys.argv[2]
rnd = random.Random(11)

def read(path):
    for l in open(path, encoding="utf-8"):
        m = json.loads(l)["messages"]
        yield m[0]["content"], m[1]["content"]

def kind(q, a):
    if q.startswith("Is it true"): return "corrections"
    if "figure of speech" in q: return "figures"
    if "phrasal verb" in q: return "phrasal"
    if re.match(r"(What is|Calculate) [\d.]+(%| percent)", q): return "percent"
    if q.startswith("What is another word") or q.startswith("What is the opposite"): return "synonyms"
    if q.startswith("What does “") and re.search(r"” \((noun|verb|adjective|adverb|other)\) means", a): return "dictionary"
    if q.startswith("What does “"): return "sayings"
    return "facts"

PIDGIN = {"no wahala", "no be small thing", "e go better", "god dey", "how far", "wetin dey happen", "i no send you", "shine your eye",
          "e choke", "na so", "abeg no vex", "e don do", "as e dey hot", "sharp sharp", "small small", "e be like say", "make we go",
          "i dey", "na wa", "o ga o", "abeg", "wahala", "chop", "pikin", "wetin", "sabi", "una", "abi", "sef", "jare", "oya",
          "kpatakpata", "yawa", "take light"}  # standard English only: Pidgin sayings are left out
groups = collections.defaultdict(list)
for q, a in read(f"{src}/ibiko-training.jsonl"):
    said = re.search(r"“(.+?)”", q)
    if said and said.group(1).lower() in PIDGIN or "Pidgin" in a:
        continue
    groups[kind(q, a)].append((q, a))
ency = list(read(f"{src}/ibiko-training-encyclopedia-cc-by-sa.jsonl"))

# common words: how often each appears across the encyclopedia's text
freq = collections.Counter(w for _, a in ency for w in re.findall(r"[a-z]+", a.lower()))
def word(q): return re.search(r"“(.+?)”", q).group(1)
def common(pairs, n):
    single = [p for p in pairs if re.fullmatch(r"[a-z]{3,14}", word(p[0])) and freq[word(p[0])] >= 3]
    single.sort(key=lambda p: -freq[word(p[0])])
    return single[:n]

# facts: an even share of each question kind
by_kind = collections.defaultdict(list)
for q, a in groups["facts"]:
    by_kind[" ".join(q.split()[:3])].append((q, a))
facts, share = [], 15000 // max(1, len(by_kind))
for k, v in sorted(by_kind.items(), key=lambda kv: len(kv[1])):
    rnd.shuffle(v)
    facts += v[:share]
rest = [p for v in by_kind.values() for p in v[share:]]
rnd.shuffle(rest)
facts += rest[:15000 - len(facts)]

rnd.shuffle(ency)
ency = [p for p in ency if 60 <= len(p[1]) <= 400][:9000]

# conversation: what a person says, and a warm, short answer
CHAT = [
    (["Hi", "Hello", "Hey", "Hi there", "Hello Ibiko", "Hey Ibiko", "Good morning", "Good afternoon", "Good evening"],
     ["Hello! How can I help you today?", "Hi! What can I do for you?", "Hey! Good to see you. What's on your mind?"]),
    (["How are you?", "How are you doing today?", "How's it going?", "How have you been?"],
     ["I'm doing well, thanks for asking! How about you?", "All good here, thank you. How are you doing?", "I'm great, thanks! How's your day going?"]),
    (["I'm good thanks", "I'm fine, thank you", "Doing well", "Not bad", "I'm great", "I'm okay"],
     ["Glad to hear it! What would you like to do today?", "Great to hear. Anything I can help you with?", "Nice! What shall we work on?"]),
    (["I'm tired", "I'm not feeling great", "I'm stressed", "I'm sad today", "Today has been rough"],
     ["Sorry to hear that. Do you want to talk about it, or shall I help with something to take your mind off it?",
      "That sounds hard. I'm here if you want to talk, or I can help lighten your load a bit."]),
    (["Thank you", "Thanks", "Thanks a lot", "Thank you so much", "I appreciate it"],
     ["You're welcome! Anything else I can help with?", "Anytime! Let me know if you need anything else.", "My pleasure!"]),
    (["Bye", "Goodbye", "See you later", "Talk to you later", "Good night"],
     ["Goodbye! Come back anytime.", "Take care! Talk soon.", "Good night, rest well!"]),
    (["What can you do?", "What are you able to do?", "How can you help me?", "What do you know?"],
     ["I can answer questions, explain words and sayings, do maths with the working shown, check facts, help you write, "
      "plan and code, and run tasks on your phone. What would you like to start with?"]),
    (["Who are you?", "What is your name?", "What are you?", "Introduce yourself"],
     ["I'm Ibiko, your AI assistant. I can answer questions, help you write and plan, and check facts. How can I help?"]),
    (["Who made you?", "Who created you?", "Who built you?"],
     ["I'm Ibiko, built as an app for your phone. I run on your device and can use online models when you choose."]),
    (["Tell me a joke", "Make me laugh", "Say something funny"],
     ["Why did the scarecrow win an award? Because he was outstanding in his field!",
      "I told my phone a joke about charging. It didn't get it; it was too low on energy."]),
    (["Are you a human?", "Are you real?", "Are you a robot?"],
     ["I'm an AI, not a human. But I'm here to help as best I can."]),
    (["I don't understand", "That's confusing", "What do you mean?", "Explain again"],
     ["Sorry about that. Let me put it more simply. Which part should I explain again?"]),
    (["You're wrong", "That's not correct", "That's not right"],
     ["Thanks for telling me. What's the right answer? I'll check it and keep it if it holds up."]),
    (["Okay", "Ok", "Alright", "Cool", "Nice", "Great"],
     ["Great! Anything else on your mind?", "Alright. Let me know what you'd like next."]),
    (["Can you help me?", "I need help", "Please help me"],
     ["Of course. What do you need help with?", "Sure, tell me what's going on and we'll sort it out."]),
    (["I'm bored", "I have nothing to do"],
     ["Let's fix that! I can tell you an interesting fact, quiz you, or help you start something new. Which one?"]),
    (["Good job", "Well done", "You're smart", "You're helpful"],
     ["Thank you, that's kind! Happy to help.", "Thanks! Let me know whenever you need me."]),
    (["Sorry", "My bad", "I'm sorry"],
     ["No problem at all. What would you like to do next?"]),
    (["Happy new year", "Merry Christmas", "Happy Sallah", "Happy Easter"],
     ["Thank you, and the same to you! I hope it's a wonderful one."]),
]
chat = []
for asks, answers in CHAT:
    for i, q in enumerate(asks):
        for variant in {q, q.lower(), q.rstrip("?!.") + ("?" if q.endswith("?") else "")}:
            chat.append((variant, answers[i % len(answers)]))
# a two-turn exchange: how are you → I'm good → glad
multi = []
for a1 in CHAT[1][0]:
    for g in CHAT[2][0]:
        multi.append([{"role": "user", "content": a1}, {"role": "assistant", "content": CHAT[1][1][0]},
                      {"role": "user", "content": g}, {"role": "assistant", "content": CHAT[2][1][0]}])

parts = {
    "built-in facts": facts,
    "dictionary (common words)": common(groups["dictionary"], 9000),
    "synonyms and opposites (common words)": common(groups["synonyms"], 4000),
    "encyclopedia (CC BY-SA)": ency,
    "sayings": groups["sayings"], "phrasal verbs": groups["phrasal"], "figures of speech": groups["figures"],
    "percentages": groups["percent"], "truth corrections": groups["corrections"],
    "conversation": chat * 6,
}
lines = []
for name, pairs in parts.items():
    for q, a in pairs:
        lines.append(json.dumps({"messages": [{"role": "user", "content": q}, {"role": "assistant", "content": a}]}, ensure_ascii=False))
for m in multi * 6:
    lines.append(json.dumps({"messages": m}, ensure_ascii=False))
rnd.shuffle(lines)
open(out, "w", encoding="utf-8").write("\n".join(lines) + "\n")
for name, pairs in parts.items():
    print(f"{name}: {len(pairs)}")
print(f"conversation (two turns): {len(multi) * 6}")
print(f"in all: {len(lines)} chats")
