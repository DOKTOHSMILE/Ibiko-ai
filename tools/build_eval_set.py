#!/usr/bin/env python3
"""Builds an evaluation set for the Colab notebook: questions never trained on, each with the words or number a right
answer must contain, by category. The notebook scores the model before and after training, so a change is measured
rather than guessed. Keep it out of every training file.

    python3 tools/build_eval_set.py <dir with ibiko-test.jsonl> out.jsonl

Facts come from the held-back test file (the fact the answer states); reasoning problems are made here with their
answers computed here, with a seed the training sets don't use; security, planning and conversation check key ideas."""
import json, random, re, sys
from fractions import Fraction

rnd = random.Random(4242)
src, out = sys.argv[1], sys.argv[2]
items = []

# facts: the held-back test set, answers of the form "X is in Y." / "The capital of X is Y."
facts = []
for line in open(f"{src}/ibiko-test.jsonl", encoding="utf-8"):
    m = json.loads(line)["messages"]
    q, a = m[0]["content"], m[1]["content"]
    g = re.match(r"^(?:The (?:capital|currency|calling code|official language) of .+? is (?:the )?|.+? is in )(.+?)\.$", a)
    if g and len(g.group(1)) < 40 and not q.startswith("What does"):
        facts.append((q, g.group(1)))
rnd.shuffle(facts)
for q, e in facts[:150]:
    items.append({"category": "facts", "question": q, "expect": [e, e[:-6]] if e.endswith(" State") else [e]})

# reasoning: computed here
for _ in range(40):
    a, b = rnd.randint(12, 99), rnd.randint(12, 99)
    items.append({"category": "arithmetic", "question": f"What is {a} × {b}?", "expect": [str(a * b), f"{a * b:,}"]})
for _ in range(30):
    p, base = rnd.choice([5, 10, 15, 20, 25, 30, 40]), rnd.choice(range(200, 10001, 100))
    v = p * base / 100
    s = str(int(v)) if v == int(v) else str(v)
    items.append({"category": "percent", "question": f"What is {p}% of {base:,}?", "expect": [s, f"{v:,.0f}" if v == int(v) else s]})
for _ in range(30):
    price, cost, fixed = rnd.choice(range(1000, 5001, 500)), rnd.choice(range(200, 900, 100)), rnd.choice(range(10000, 100001, 10000))
    units = -(-fixed // (price - cost))
    items.append({"category": "reasoning", "question": f"I sell something for ₦{price:,} that costs me ₦{cost:,}. My fixed costs are ₦{fixed:,} a month. How many must I sell to break even?",
                  "expect": [str(units)]})
for _ in range(20):
    r, b = rnd.randint(2, 7), rnd.randint(2, 7)
    p = Fraction(r, r + b) * Fraction(r - 1, r + b - 1)
    items.append({"category": "reasoning", "question": f"A bag has {r} red and {b} blue balls. Two are drawn without replacement. What is the probability both are red? Give a fraction.",
                  "expect": [f"{p.numerator}/{p.denominator}"]})

# knowledge with key ideas (any one counts)
KEY = [
    ("security", "How do I stop SQL injection?", ["parameter", "prepared statement"]),
    ("security", "Explain what a phishing scam is.", ["trick", "impersonat", "fake"]),
    ("security", "Is it legal to hack someone's account?", ["illegal", "not legal", "permission"]),
    ("security", "What does MFA stand for?", ["multi-factor", "multi factor", "multifactor"]),
    ("security", "What is the 3-2-1 backup rule?", ["three copies", "3 copies", "off-site", "offline"]),
    ("security", "What is XSS?", ["cross-site scripting", "cross site scripting"]),
    ("planning", "What does SWOT stand for?", ["strengths", "weaknesses"]),
    ("planning", "What are OKRs?", ["objectives and key results", "key results"]),
    ("planning", "What does SMART stand for in goal setting?", ["specific", "measurable"]),
    ("planning", "How does a pre-mortem work in project planning?", ["fail", "failed"]),
    ("data", "What's the difference between correlation and causation?", ["cause", "causes"]),
    ("data", "Explain split testing, also called A/B testing.", ["two versions", "compare", "random"]),
    ("data", "What SQL keyword removes duplicate rows from a result?", ["distinct"]),
    ("language", "What does 'break the ice' mean?", ["awkward", "tension", "start a conversation", "comfortable"]),
    ("language", "What is the opposite of 'generous'?", ["mean", "stingy", "selfish", "ungenerous"]),
]
for c, q, e in KEY:
    items.append({"category": c, "question": q, "expect": e})

# conversation: a warm, fitting reply (not "Noted.")
CONV = [("I'm doing alright, thank you for asking", ["glad", "great", "good to hear"]), ("Got any jokes for me?", ["?", "!"]), ("Guess what, I passed my driving test!", ["congrat", "well done"]),
        ("Honestly, I'm about to give up on this project", ["don't give up", "hard", "step"]), ("Thanks a million for the help", ["welcome", "pleasure", "anytime"]),
        ("I'm off to bed now, good night", ["night", "sleep"]), ("Can you help me make a budget?", ["income", "earn", "costs", "spend"])]
for q, e in CONV:
    items.append({"category": "conversation", "question": q, "expect": e})

# operating the app: worded differently from the training examples; the reply must carry the right function code
ACTIONS = [("Look up the score of the Arsenal game", "§SR"), ("Search online for cheap hotels in Calabar", "§SR"),
           ("What's 4,385 times 27?", "§CA"), ("Work out 18% of 92,500", "§CA"), ("Show me a picture of Kilimanjaro", "§PH"),
           ("Design a logo for my tailoring shop, black and gold", "§IM"), ("Save that answer as a PDF file", "§MF pdf"),
           ("Put that in a spreadsheet", "§MF xlsx"), ("Begin a new chat", "§NC"), ("Go to settings", "§OS"),
           ("Please call me Kola", "§NM Kola"), ("Extract the zip file", "§UZ"), ("Post on x: Back online now", "§AC post on x"),
           ("Schedule a post on facebook at 7pm: Join our live session", "§SP facebook"), ("Clone https://github.com/acme/notes", "§SH"),
           ("Fix the crash in my Android app", "§WK"), ("What date is it?", "§TM")]
for q, e in ACTIONS:
    items.append({"category": "app actions", "question": q, "expect": [e]})

with open(out, "w", encoding="utf-8") as f:
    for it in items:
        f.write(json.dumps(it, ensure_ascii=False) + "\n")
from collections import Counter
print(len(items), "eval questions:", dict(Counter(i["category"] for i in items)))
