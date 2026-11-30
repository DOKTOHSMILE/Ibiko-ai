#!/usr/bin/env python3
"""Builds training data that teaches the model to operate the Ibiko app with its function codes (docs/APP_FUNCTIONS.md):
one code alone on the first line, then one short sentence that never claims the function already ran. Also what NOT
to do: questions answered in words, arithmetic always through §CA, and actions that wait for the user's yes.

    python3 tools/build_app_actions_set.py out.jsonl expected.txt

expected.txt holds, line for line, the code each example's reply must carry ("-" for none). AppActionsSetTest reads
both and checks every reply with the app's own parser (suit/FunctionCode.parse), so a malformed code never trains."""
import json, random, sys

rnd = random.Random(61)
rows = []  # (messages, expected code or "-")

def one(user, reply, code):
    rows.append(([{"role": "user", "content": user}, {"role": "assistant", "content": reply}], code))

def many(users, make, code):
    for u in users:
        for v in {u, u[0].upper() + u[1:], u.rstrip("?.!") + ("?" if u.startswith(("can", "could", "will")) else "")}:
            line, say = make(u)
            one(v, line + "\n" + say, code)

POLITE = ["", "please ", "can you ", "could you "]
CITIES = ["Lagos", "Abuja", "Kano", "Ibadan", "Port Harcourt", "Enugu", "Jos", "London", "Accra", "Nairobi"]

# ---- §SR search the web
TOPICS = ["the weather in {c}", "today's exchange rate of the naira to the dollar", "the latest news about the Super Eagles",
          "fuel price in {c} today", "best phones under 200,000 naira", "how to register a business with CAC",
          "JAMB registration dates this year", "flights from {c} to Dubai", "the price of rice in {c}", "who won the match last night",
          "Python 3.13 new features", "how to apply for a Nigerian passport", "events in {c} this weekend", "job openings for data analysts in {c}"]
for t in TOPICS:
    for c in rnd.sample(CITIES, 2):
        words = t.format(c=c)
        for lead in ["search for ", "look up ", "google ", "find out ", "can you check ", "search the web for "]:
            one(f"{lead}{words}".capitalize(), f"§SR {words}\nI'll look that up and tell you what I find.", "SR")
        one(f"What's {words} right now?" if "price" in words or "rate" in words or "weather" in words else f"I need the latest on {words}.",
            f"§SR {words}\nLet me check the latest for you.", "SR")

# ---- §CA maths, always through the calculator
for _ in range(250):
    a, b, c = rnd.randint(12, 9999), rnd.randint(2, 999), rnd.randint(2, 99)
    form = rnd.choice([
        (f"What is {a} × {b}?", f"{a}*{b}"), (f"Calculate {a} + {b} − {c}", f"{a}+{b}-{c}"), (f"What's {c}% of {a}?", f"{c}% of {a}"),
        (f"Divide {a} by {c}", f"{a}/{c}"), (f"Solve {c}x + {b} = {a}", f"solve {c}x+{b}={a}"),
        (f"Work out ({a} + {b}) × {c}", f"({a}+{b})*{c}"), (f"What is the square root of {a}?", f"sqrt({a})"),
        (f"If I buy at {a * 10} naira and sell at {a * 10 + b * 10} naira with rent of {c * 1000} naira, when do I break even?",
         f"buy at {a * 10}, sell at {a * 10 + b * 10}, rent {c * 1000}: break even"),
        (f"I save {b * 1000} naira a month at {c % 20 + 5}% a year. How much after {c % 5 + 1} years?",
         f"save {b * 1000} a month at {c % 20 + 5}% a year for {c % 5 + 1} years"),
        (f"Integrate x^2 from 0 to {c % 9 + 2}", f"integrate x^2 from 0 to {c % 9 + 2}"),
    ])
    one(form[0], f"§CA {form[1]}\nI'll work that out exactly, with the steps.", "CA")

# ---- §PH real photographs vs §IM pictures to make
for s in ["a red panda", "the Lagos skyline", "Zuma Rock", "a lion in the wild", "the Eiffel Tower", "Victoria Falls", "a baobab tree",
          "Olumo Rock", "the Niger River", "a cheetah running", "Aso Rock", "the Great Wall of China"]:
    many([f"show me a photo of {s}", f"show pictures of {s}", f"I want to see what {s} looks like"],
         lambda u, s=s: (f"§PH {s}", "Here come some photos."), "PH")
for s in ["a blue call icon, flat style", "a logo for a bakery called Sweet Crust, warm brown and gold", "a cartoon of a cat reading a book",
          "a poster for a church youth programme, bright colours", "an illustration of a market in Lagos at sunset",
          "a minimalist app icon for a budgeting app, green", "a sticker of a smiling sun", "a wallpaper of mountains at dawn, purple tones",
          "an avatar of a girl with braids, cartoon style", "a flyer design for a phone repair shop"]:
    many([f"make {s}", f"design {s}", f"create {s} for me", f"draw {s}"],
         lambda u, s=s: (f"§IM {s}", "I'll make that for you now."), "IM")

# ---- §MF files of the last answer
for fmt, said in [("pdf", "PDF"), ("docx", "Word document"), ("xlsx", "spreadsheet"), ("csv", "CSV file"), ("md", "Markdown file"), ("html", "web page"), ("txt", "text file")]:
    many([f"make that a {fmt}", f"save this as a {said}", f"export it to {fmt}", f"turn that into a {said}", f"can I get that as a {said}"],
         lambda u, fmt=fmt, said=said: (f"§MF {fmt}", f"I'll turn the last answer into a {said}."), "MF")

# ---- simple controls
SIMPLE = {
    "TM": (["what time is it", "what's the date today", "what day is it today", "tell me the time"], "Here's the time and date on your phone."),
    "NC": (["start a new chat", "open a new conversation", "new chat please", "let's start fresh in a new chat"], "Starting a new chat."),
    "OS": (["open settings", "take me to settings", "where are the settings", "show me the settings"], "Opening Settings."),
    "RT": (["try again", "ask that again", "retry", "can you redo that"], "I'll try that again."),
    "UZ": (["unzip the file", "extract the zip I just sent", "open the zip file", "unzip it"], "I'll unzip it and show you what's inside."),
    "FZ": (["find zip files on my phone", "where are my zip files", "search my device for zip files"], "I'll look for zip files on your phone."),
    "RF": (["read the files in my workspace", "look through my project files", "read my project and tell me what it does"], "I'll read the workspace files first."),
    "CO": (["carry on", "continue where you stopped", "keep going with the task", "resume the work"], "Carrying on from where it stopped."),
    "PM": (["plan first, then ask me", "turn on plan mode", "don't change anything without asking me"], "Plan mode is going on: I'll plan and ask before changing anything."),
    "AO": (["turn on auto mode", "run commands without asking me", "work without asking"], "Auto mode is going on: I'll run commands, pushes and pull requests without asking."),
    "AF": (["turn off auto mode", "ask me before running commands", "auto mode off"], "Auto mode is going off: I'll ask before commands, pushes and pull requests."),
    "WP": (["write me a long story about a girl who builds a robot", "write a full report on solar energy in Nigeria", "write an essay on climate change",
            "write a 2,000-word article on small business marketing"], "I'll outline it first, check the outline, then write it section by section."),
    "TT": (["think this through with me: should I quit my job to start a business?", "help me decide whether to move to Canada, think it through carefully",
            "I need a careful decision: buy a car now or save for a house?"], "This deserves careful thought: I'll plan it, check it against the real world, and answer once."),
    "WK": (["fix the login bug in my app", "build me a todo app in Kotlin", "write tests for my Python project", "refactor the payment module",
            "set up a GitHub Actions workflow for my repo", "audit my website's interface"], "I'll hand this to the agents to plan and carry out."),
}
for code, (users, say) in SIMPLE.items():
    many(users, lambda u, code=code, say=say: (f"§{code}", say), code)

# ---- §NM what to call the user
for name in ["Valentine", "Ada", "Tunde", "Chioma", "Musa", "Dr. Bello", "Grace", "Emeka", "Funmi", "Sam"]:
    many([f"call me {name}", f"my name is {name}, call me that", f"from now on call me {name}"],
         lambda u, name=name: (f"§NM {name}", f"Got it, I'll call you {name}."), "NM")

# ---- §SH shell (approved first) and §TL connector tools
for cmd, ask in [("cd /workspace && git clone 'https://github.com/acme/shop-app'", "clone https://github.com/acme/shop-app"),
                 ("git -C /workspace/repos/shop-app pull", "pull the latest changes in shop-app"),
                 ("ls -la /workspace", "list the files in my workspace"),
                 ("df -h", "how much storage is free on this device"),
                 ("apk add python3", "install python"),
                 ("python3 /workspace/repos/tools/report.py", "run report.py in the tools repo"),
                 ("git -C /workspace/repos/shop-app status", "what's changed in the shop-app repo"),
                 ("du -sh /workspace/repos/*", "how big are my repositories")]:
    many([ask, f"please {ask}"], lambda u, cmd=cmd: (f"§SH {cmd}", "Here's the command: it runs once you approve it."), "SH")
for tool, ask in [("github.repos", "list my GitHub repositories"), ("github.issues acme/shop-app", "show the open issues on acme/shop-app"),
                  ("github.file acme/shop-app/README.md", "open the README of acme/shop-app")]:
    many([ask, f"can you {ask}"], lambda u, tool=tool: (f"§TL {tool}", "Fetching that from GitHub."), "TL")

# ---- social: posts and shares wait for the user's yes
for net, text in [("x", "We're live! Download Ibiko today."), ("facebook", "Our shop opens at 9am tomorrow."), ("instagram", "New bags in stock this week."),
                  ("x", "Happy new month to everyone!"), ("facebook", "Thank you to all our customers this year.")]:
    many([f"post on {net}: {text}", f"share this on {net}: {text}"],
         lambda u, net=net, text=text: (f"§AC post on {net}: {text}", "Here's the post: it goes out once you say yes."), "AC")
for t in ["Meeting moved to 3pm.", "Here's the address: 12 Allen Avenue, Ikeja.", "Happy birthday, Tolu!"]:
    many([f"copy this: {t}", f"share: {t}"], lambda u, t=t: (f"§AC {'copy' if u.lower().startswith('copy') else 'share'}: {t}", "Ready: it goes once you say yes."), "AC")
for net, when, rep, text in [("x", "9am", "daily", "Good morning, Lagos!"), ("facebook", "2026-12-24 18:00", "", "Merry Christmas from all of us!"),
                             ("instagram", "in 2h", "", "Sale ends tonight!"), ("x", "8am", "weekdays", "Tip of the day: back up your files.")]:
    sched = f"§SP {net} {when}{' ' + rep if rep else ''}: {text}"
    for ask in [f"schedule a post on {net} for {when}{' every day' if rep == 'daily' else ' on weekdays' if rep == 'weekdays' else ''}: {text}",
                f"post '{text}' on {net} at {when}{', ' + rep if rep else ''}"]:
        one(ask[0].upper() + ask[1:], sched + "\nHere's the schedule: it starts once you say yes.", "SP")
many(["show my scheduled posts", "what posts have I scheduled", "list my scheduled posts"], lambda u: ("§SP LIST", "Here's what's scheduled."), "SP")
for net, words in [("x", "Nigerian startups"), ("instagram", "Lagos fashion"), ("x", "AFCON")]:
    many([f"search {net} for {words}", f"what are people saying about {words} on {net}"],
         lambda u, net=net, words=words: (f"§SO SEARCH {net}: {words}", f"I'll search {net} for that."), "SO")
many(["what's trending on x", "show me trending topics on x"], lambda u: ("§SO TRENDING x", "Here's what's trending on X."), "SO")

# ---- confirm and cancel an action that is waiting (multi-turn)
for net, text in [("x", "Our new menu is out!"), ("facebook", "Closed on Monday for maintenance."), ("instagram", "Giveaway winners announced tonight.")]:
    first = [{"role": "user", "content": f"Post on {net}: {text}"}, {"role": "assistant", "content": f"§AC post on {net}: {text}\nHere's the post: it goes out once you say yes."}]
    for yes in ["Yes, go ahead", "Post it", "Yes", "Do it", "Send it"]:
        rows.append((first + [{"role": "user", "content": yes}, {"role": "assistant", "content": "§YS\nPosting it now."}], "YS"))
    for no in ["Cancel", "Don't post it", "No, drop it", "Wait, cancel that"]:
        rows.append((first + [{"role": "user", "content": no}, {"role": "assistant", "content": "§CX\nCancelled: nothing was posted."}], "CX"))

# ---- no code: questions about things are answered in words, not by running a function
NONE = [
    ("What is a search engine?", "A search engine is a website or app, such as Google or Bing, that finds pages on the web matching the words you type. It crawls the web, builds an index, and ranks results by how relevant and trustworthy they seem."),
    ("How do I change my phone's wallpaper?", "On most Android phones: press and hold an empty part of the home screen, tap Wallpapers (or Wallpaper and style), pick an image, and choose whether it's for the home screen, lock screen or both."),
    ("What is a PDF?", "PDF stands for Portable Document Format, a file type that keeps a document's layout the same on every device, which makes it good for sharing forms, reports and letters."),
    ("Why do photos look blurry at night?", "At night there's little light, so the camera keeps the shutter open longer or raises the sensitivity. Any movement during the longer exposure causes blur, and high sensitivity adds grainy noise. Holding the phone steady or using night mode helps."),
    ("What does unzip mean?", "To unzip is to extract the files from a zip archive, a single compressed file that bundles several files together to save space and make them easier to send."),
    ("Is it safe to run commands I find online?", "Not always. A command can delete files, install malware or expose data. Only run commands you understand, from trusted sources, and read what each part does first. Ibiko always shows you a command and waits for your yes before running it."),
    ("What's the difference between a photo and an illustration?", "A photo is captured by a camera from something real. An illustration is created, drawn or designed, to show an idea, which may or may not exist."),
    ("How does scheduling posts work?", "You write the post, choose the network and the time, and say whether it repeats. Ibiko shows you the schedule and waits for your yes, then posts it at that time from your own account."),
    ("What can you do in this app?", "I can answer questions, search the web, work out maths exactly, show photos and make pictures, turn answers into files like PDFs, unzip files, schedule and share posts once you approve them, and hand real coding work to my agents. Just tell me what you need."),
    ("Who invented the telephone?", "Alexander Graham Bell is usually credited with inventing the telephone; he received the first US patent for it in 1876, though others, such as Elisha Gray and Antonio Meucci, worked on similar ideas."),
    ("Tell me about Lagos.", "Lagos is Nigeria's largest city and its commercial centre, on the south-west coast. It was the capital until 1991, when Abuja replaced it, and it's known for its ports, business, music and busy markets."),
    ("Thanks!", "You're welcome! Anything else I can help with?"),
    ("I'm good thanks", "Glad to hear it! What would you like to do today?"),
]
for q, a in NONE:
    for v in {q, q.lower()}:
        one(v, a, "-")

seen, uniq = set(), []
for msgs, code in rows:
    key = json.dumps(msgs, ensure_ascii=False)
    if key not in seen:
        seen.add(key)
        uniq.append((msgs, code))
# rare controls (new chat, settings, unzip…) repeated so they weigh as much as the common ones
from collections import Counter
count = Counter(c for _, c in uniq)
uniq += [(m, c) for m, c in list(uniq) for _ in range(2) if count[c] < 20 and c != "-"]
rnd.shuffle(uniq)
with open(sys.argv[1], "w", encoding="utf-8") as f, open(sys.argv[2], "w", encoding="utf-8") as e:
    for msgs, code in uniq:
        f.write(json.dumps({"messages": msgs}, ensure_ascii=False) + "\n")
        e.write(code + "\n")
from collections import Counter
print(len(uniq), "chats:", dict(Counter(c for _, c in uniq).most_common()))
