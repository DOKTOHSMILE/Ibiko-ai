#!/usr/bin/env python3
"""Merges the starter set, the conversation set and extra supplement files into one training file, with checks.

    python3 tools/build_final_set.py out.jsonl starter.jsonl conversation.jsonl [supplement.jsonl ...] [+keep-whole.jsonl ...]

Each supplement line is kept only if it is a valid user/assistant chat, not Pidgin, not a question already in the file,
and not a placeholder answer (a "write a function" answer with no code). A template repeated many times (the same
question with other numbers) is kept at most CAP times, so it can't drown the rest. Prints a report by source."""
import collections, json, random, re, sys

CAP = 300
PIDGIN = re.compile(r"\b(wetin|abeg|dey|wahala|una|sabi|pikin|oya|na wa|how far|kampe|jare|sef)\b", re.I)
rnd = random.Random(21)
out, starter, conversation, extras = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4:]

def chats(path):
    for line in open(path, encoding="utf-8"):
        try:
            m = json.loads(line)["messages"]
        except Exception:
            continue
        if len(m) >= 2 and all(isinstance(x, dict) and x.get("role") in ("user", "assistant") and isinstance(x.get("content"), str)
                               and x["content"].strip() for x in m) and m[-1]["role"] == "assistant":
            yield m

def template(q):
    return re.sub(r"-?\d[\d,.]*", "#", q)[:60]

seen, lines, report = set(), [], collections.Counter()
def add(m, source):
    key = m[0]["content"].strip().lower()
    if len(m) == 2 and key in seen:
        report[source + " (repeat, skipped)"] += 1
        return
    seen.add(key)
    lines.append(m)
    report[source] += 1

for m in chats(starter):
    if any(PIDGIN.search(x["content"]) for x in m):
        report["starter (Pidgin, skipped)"] += 1
        continue
    add(m, "starter")
for m in chats(conversation):
    lines.append(m)  # repeats are on purpose: conversation must weigh in training
    report["conversation"] += 1
for path in extras:
    if path.startswith("+"):  # "+file": its repeats and variants are on purpose (e.g. app actions): kept as they are
        for m in chats(path[1:]):
            lines.append(m)
            report[path[1:].rsplit("/", 1)[-1] + " (kept whole)"] += 1
        continue
    name = path.rsplit("/", 1)[-1]
    per = collections.defaultdict(list)
    for m in chats(path):
        text = " ".join(x["content"] for x in m)
        if PIDGIN.search(text):
            report[name + " (Pidgin, skipped)"] += 1
        elif re.match(r"(?i)write an? (python|java|c\+\+|kotlin|javascript) (function|method)", m[0]["content"]) and "```" not in m[-1]["content"] \
                and not re.search(r"\b(def |return |public |static |\{)", m[-1]["content"]):
            report[name + " (no code in a coding answer, skipped)"] += 1
        else:
            per[template(m[0]["content"])].append(m)
    for t, ms in per.items():
        rnd.shuffle(ms)
        if len(ms) > CAP:
            report[name + " (template over %d, skipped)" % CAP] += len(ms) - CAP
        for m in ms[:CAP]:
            add(m, name)
rnd.shuffle(lines)
with open(out, "w", encoding="utf-8") as f:
    for m in lines:
        f.write(json.dumps({"messages": m}, ensure_ascii=False) + "\n")
for k, v in sorted(report.items()):
    print(f"{k}: {v}")
print(f"in all: {len(lines)} chats")
