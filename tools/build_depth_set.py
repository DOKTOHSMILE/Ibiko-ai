#!/usr/bin/env python3
"""Builds depth training data: long step-by-step reasoning and multi-turn conversations, in standard English.

    python3 tools/build_depth_set.py out.jsonl

Every number in every answer is computed here, so the working is always right. Reasoning answers follow one shape:
understand the question, plan, work it out step by step, check, answer. Conversations run four to eight turns: Ibiko asks
what it needs, plans with the person's own numbers, then adjusts when they push back."""
import itertools, json, math, random, sys
from fractions import Fraction

rnd = random.Random(29)
out = []
NAMES = ["Ada", "Tunde", "Ngozi", "Emeka", "Bisi", "Musa", "Chidi", "Funke", "Kemi", "Ibrahim", "Zainab", "Obinna", "Halima", "Segun"]
CITIES = ["Lagos", "Abuja", "Kano", "Ibadan", "Enugu", "Port Harcourt", "Benin City", "Kaduna", "Jos", "Owerri"]

def n(x):
    return f"{x:,}" if isinstance(x, int) else (f"{x:,.2f}".rstrip("0").rstrip(".") if x != int(x) else f"{int(x):,}")

def naira(x):
    return "₦" + n(round(x, 2))

def chat(*turns):
    msgs = []
    for i, t in enumerate(turns):
        msgs.append({"role": "user" if i % 2 == 0 else "assistant", "content": t})
    out.append({"messages": msgs})

def solve(understand, plan, steps, check, answer):
    body = "Understand: " + understand + "\n\nPlan: " + plan + "\n\nWork it out:\n" + "\n".join(
        f"{i}. {s}" for i, s in enumerate(steps, 1)) + "\n\nCheck: " + check + "\n\nAnswer: " + answer
    return body

# ================================================================ 1. long reasoning, checked
def shopping():
    who = rnd.choice(NAMES)
    items = rnd.sample([("bag of rice", 52000), ("paint of beans", 18500), ("bottle of oil", 9800), ("basket of tomatoes", 4200),
                        ("tuber of yam", 7500), ("paint of garri", 6300), ("carton of noodles", 8900), ("bag of sugar", 3600),
                        ("tin of milk", 5400), ("loaf of bread", 1800)], 4)
    qty = [rnd.randint(1, 4) for _ in items]
    disc = rnd.choice([5, 10, 15])
    vat = 7.5
    sub = sum(p * q for (_, p), q in zip(items, qty))
    off = sub * disc / 100
    after = sub - off
    tax = after * vat / 100
    total = after + tax
    def many(k, name):
        w = name.split(" ")
        return f"{k} {name}" if k == 1 else f"{k} {w[0]}s {' '.join(w[1:])}".replace("loafs", "loaves").replace("boxs", "boxes")
    lines = [f"{many(q, name)} at {naira(p)} each = {naira(p * q)}." for (name, p), q in zip(items, qty)]
    q = (f"{who} buys " + ", ".join(f"{many(q, name)} at {naira(p)} each" for (name, p), q in zip(items, qty))
         + f". The shop gives {disc}% off the whole bill, then adds {vat}% VAT. How much does {who} pay?")
    a = solve(f"we need the final bill: first the cost of everything, then the {disc}% discount, then {vat}% VAT on the discounted amount.",
              "add up each item's cost, take off the discount, then add VAT. The order matters: VAT is charged on the price after the discount.",
              lines + [f"Subtotal: {naira(sub)}.", f"Discount: {disc}% of {naira(sub)} = {naira(off)}, leaving {naira(after)}.",
                       f"VAT: {vat}% of {naira(after)} = {naira(tax)}.", f"Total: {naira(after)} + {naira(tax)} = {naira(total)}."],
              f"the total should be a little below the subtotal times 1.075 (because of the discount): {naira(sub)} × 1.075 = {naira(sub * 1.075)}, and {naira(total)} is below it. ✓",
              f"{who} pays {naira(total)}.")
    chat(q, a)

def journey():
    a_, b_ = rnd.sample(CITIES, 2)
    d1, s1 = rnd.choice(range(60, 301, 10)), rnd.choice([50, 60, 70, 80, 90, 100])
    d2, s2 = rnd.choice(range(40, 251, 10)), rnd.choice([40, 50, 60, 70, 80])
    stop = rnd.choice([15, 20, 30, 45, 60])
    start_h, start_m = rnd.choice(range(5, 12)), rnd.choice([0, 15, 30, 45])
    t1, t2 = d1 / s1, d2 / s2
    total_min = round((t1 + t2) * 60 + stop)
    end = start_h * 60 + start_m + total_min
    avg = (d1 + d2) / (total_min / 60)
    q = (f"A car leaves {a_} at {start_h}:{start_m:02d} am. It drives {d1} km at {s1} km/h, stops for {stop} minutes, then drives "
         f"{d2} km at {s2} km/h to reach {b_}. What time does it arrive, and what is its average speed for the whole trip?")
    ans = solve("we need the arrival time and the average speed over the whole journey, including the stop.",
                "time for each part = distance ÷ speed; add the stop; add the total to the start time; average speed = total distance ÷ total time.",
                [f"First part: {d1} ÷ {s1} = {t1:.3f} h = {t1 * 60:.0f} minutes.",
                 f"Second part: {d2} ÷ {s2} = {t2:.3f} h = {t2 * 60:.0f} minutes.",
                 f"Total time: {t1 * 60:.0f} + {stop} + {t2 * 60:.0f} = {total_min} minutes ({total_min // 60} h {total_min % 60} min).",
                 f"Arrival: {start_h}:{start_m:02d} + {total_min // 60} h {total_min % 60} min = {end // 60 % 24}:{end % 60:02d}.",
                 f"Average speed: {d1 + d2} km ÷ {total_min / 60:.3f} h = {avg:.1f} km/h."],
                f"the average ({avg:.1f} km/h) must be below both driving speeds because the stop adds time without distance. ✓",
                f"It arrives at {end // 60 % 24}:{end % 60:02d}, at an average of about {avg:.1f} km/h.")
    chat(q, ans)

def ages():
    a, b = rnd.sample(NAMES, 2)
    child = rnd.randint(4, 15)
    k = rnd.choice([2, 3, 4])
    parent = child * k
    yrs = rnd.randint(3, 12)
    if parent - child < 18:
        return
    # in yrs years, parent will be m times child? compute ratio as fraction
    ratio = Fraction(parent + yrs, child + yrs)
    q = f"{a} is {k} times as old as {b}. The difference in their ages is {parent - child} years. How old is each now, and how old will they be in {yrs} years?"
    ans = solve(f"two facts: {a}'s age is {k} times {b}'s, and {a} is {parent - child} years older.",
                f"let {b}'s age be x. Then {a} is {k}x, and {k}x − x = {parent - child}.",
                [f"{k}x − x = {k - 1}x = {parent - child}.", f"x = {parent - child} ÷ {k - 1} = {child}. So {b} is {child}.",
                 f"{a} is {k} × {child} = {parent}.", f"In {yrs} years: {a} will be {parent + yrs} and {b} will be {child + yrs}."],
                f"{parent} is {k} × {child} ✓ and {parent} − {child} = {parent - child} ✓.",
                f"{a} is {parent} and {b} is {child}; in {yrs} years they'll be {parent + yrs} and {child + yrs}.")
    chat(q, ans)

def probability():
    kind = rnd.choice(["dice", "bag", "coins"])
    if kind == "dice":
        target = rnd.randint(4, 10)
        ways = [(i, j) for i in range(1, 7) for j in range(1, 7) if i + j == target]
        p = Fraction(len(ways), 36)
        q = f"Two fair dice are rolled. What is the probability that the total is {target}?"
        ans = solve(f"we want the chance that two dice add up to {target}.",
                    "count the equally likely outcomes (6 × 6 = 36), count those that give the total, divide.",
                    ["There are 6 × 6 = 36 equally likely outcomes.",
                     f"Pairs that make {target}: " + ", ".join(f"({i},{j})" for i, j in ways) + f", which is {len(ways)} ways.",
                     f"Probability = {len(ways)}/36 = {p.numerator}/{p.denominator} ≈ {float(p):.3f}."],
                    f"7 is the most likely total with 6 ways; {target} has {len(ways)}, which fits the pattern of totals near 7 being likelier. ✓",
                    f"{p.numerator}/{p.denominator}, about {float(p) * 100:.1f}%.")
    elif kind == "bag":
        r, b = rnd.randint(2, 9), rnd.randint(2, 9)
        p = Fraction(r, r + b) * Fraction(r - 1, r + b - 1)
        q = f"A bag has {r} red balls and {b} blue balls. Two balls are taken out without putting the first back. What is the probability both are red?"
        ans = solve("both draws must be red, and the first draw changes what's left for the second.",
                    "multiply the chance the first is red by the chance the second is red given the first was.",
                    [f"First red: {r}/{r + b}.", f"Then {r - 1} red remain out of {r + b - 1}: {r - 1}/{r + b - 1}.",
                     f"Both: {r}/{r + b} × {r - 1}/{r + b - 1} = {r * (r - 1)}/{(r + b) * (r + b - 1)} = {p.numerator}/{p.denominator}."],
                    f"the answer ({float(p):.3f}) is below the chance of one red ({r / (r + b):.3f}), as it must be. ✓",
                    f"{p.numerator}/{p.denominator}, about {float(p) * 100:.1f}%.")
    else:
        k = rnd.randint(2, 5)
        m = rnd.randint(0, k)
        ways = math.comb(k, m)
        p = Fraction(ways, 2 ** k)
        q = f"A fair coin is tossed {k} times. What is the probability of getting exactly {m} heads?"
        ans = solve(f"we want exactly {m} heads in {k} tosses.",
                    f"there are 2^{k} equally likely sequences; count those with {m} heads using combinations.",
                    [f"Total sequences: 2^{k} = {2 ** k}.", f"Ways to choose which {m} tosses are heads: C({k},{m}) = {ways}.",
                     f"Probability = {ways}/{2 ** k} = {p.numerator}/{p.denominator}."],
                    f"adding the chances for 0 to {k} heads gives 1, and C({k},{m}) = C({k},{k - m}), so {m} and {k - m} heads are equally likely. ✓",
                    f"{p.numerator}/{p.denominator}, about {float(p) * 100:.1f}%.")
    chat(q, ans)

def ratio_share():
    names = rnd.sample(NAMES, 3)
    parts = [rnd.randint(1, 6) for _ in names]
    total = sum(parts) * rnd.choice(range(5000, 100001, 5000))
    unit = total / sum(parts)
    q = f"{', '.join(names[:2])} and {names[2]} share {naira(total)} in the ratio {':'.join(map(str, parts))}. How much does each get?"
    steps = [f"Total parts: {' + '.join(map(str, parts))} = {sum(parts)}.", f"One part: {naira(total)} ÷ {sum(parts)} = {naira(unit)}."]
    steps += [f"{nm}: {p} × {naira(unit)} = {naira(p * unit)}." for nm, p in zip(names, parts)]
    ans = solve("split the money so the shares keep the given ratio.", "find the value of one part, then multiply by each person's parts.", steps,
                f"{' + '.join(naira(p * unit) for p in parts)} = {naira(total)} ✓.",
                ", ".join(f"{nm} gets {naira(p * unit)}" for nm, p in zip(names, parts)) + ".")
    chat(q, ans)

def loan():
    p = rnd.choice(range(200000, 5000001, 100000))
    r = rnd.choice([10, 12, 15, 18, 20, 24])
    y = rnd.choice([1, 2, 3])
    simple = p * r / 100 * y
    comp = p * ((1 + r / 100) ** y) - p
    q = f"I'm borrowing {naira(p)} for {y} year{'s' if y > 1 else ''} at {r}% a year. How much interest would I pay with simple interest compared with interest compounded yearly?"
    ans = solve("compare two ways of charging interest on the same loan.",
                "simple interest = principal × rate × years; compound interest = principal × (1 + rate)^years − principal.",
                [f"Simple: {naira(p)} × {r}% × {y} = {naira(simple)}.",
                 f"Compound: {naira(p)} × (1.{r:02d})^{y} − {naira(p)} = {naira(p * (1 + r / 100) ** y)} − {naira(p)} = {naira(comp)}.",
                 f"Difference: {naira(comp - simple)}."],
                "for one year the two are equal; for longer, compound is higher because interest is charged on interest. " + ("✓ equal here." if y == 1 else "✓"),
                f"Simple interest: {naira(simple)}. Compound: {naira(comp)}" + ("." if y == 1 else f", which is {naira(comp - simple)} more.")
                + " Always ask the lender which method they use and whether there are fees on top.")
    chat(q, ans)

def logic_grid():
    people = rnd.sample(NAMES, 3)
    jobs = rnd.sample(["doctor", "teacher", "engineer", "lawyer", "farmer", "pilot"], 3)
    truth = dict(zip(people, jobs))
    # clues: one direct negative each for two people, chosen so the solution is unique
    for _ in range(50):
        clues = []
        for p in people[:2]:
            wrong = rnd.choice([j for j in jobs if j != truth[p]])
            clues.append((p, wrong))
        sols = [perm for perm in itertools.permutations(jobs) if all(dict(zip(people, perm))[p] != j for p, j in clues)]
        if len(sols) == 1:
            break
    else:
        return
    a, b, c = people
    q = (f"{a}, {b} and {c} are a {jobs[0]}, a {jobs[1]} and a {jobs[2]}, in some order. {clues[0][0]} is not the {clues[0][1]}. "
         f"{clues[1][0]} is not the {clues[1][1]}. Who has which job?")
    steps = [f"List every way to give out the jobs: there are 3 × 2 × 1 = 6."]
    for perm in itertools.permutations(jobs):
        d = dict(zip(people, perm))
        bad = [f"{p} would be the {j}" for p, j in clues if d[p] == j]
        steps.append(f"{a}–{d[a]}, {b}–{d[b]}, {c}–{d[c]}: " + ("ruled out, because " + " and ".join(bad) if bad else "fits every clue"))
    ans = solve("match three people to three jobs using two clues.", "check each possible arrangement against the clues and keep the one that fits.",
                steps, "exactly one arrangement fits, so the answer is certain. ✓",
                f"{a} is the {truth[a]}, {b} is the {truth[b]}, and {c} is the {truth[c]}.")
    chat(q, ans)

def area():
    l, w = rnd.randint(8, 40), rnd.randint(6, 30)
    tile = rnd.choice([0.25, 0.36, 0.5, 1.0])
    price = rnd.choice(range(2500, 15001, 500))
    waste = 10
    a_ = l * w
    tiles = math.ceil(a_ * (1 + waste / 100) / tile)
    q = f"A floor is {l} m by {w} m. Tiles cover {tile} m² each and cost {naira(price)} per tile. Allowing {waste}% extra for cutting and breakage, how many tiles do I need and what will they cost?"
    ans = solve("we need the number of tiles with an allowance for waste, and their cost.",
                "floor area, add the waste allowance, divide by the area of one tile, round up, multiply by the price.",
                [f"Area: {l} × {w} = {a_} m².", f"With {waste}% extra: {a_} × 1.1 = {a_ * 1.1:.1f} m².",
                 f"Tiles: {a_ * 1.1:.1f} ÷ {tile} = {a_ * 1.1 / tile:.1f}, rounded up to {tiles}.", f"Cost: {tiles} × {naira(price)} = {naira(tiles * price)}."],
                f"without waste you'd need {math.ceil(a_ / tile)} tiles; {tiles} is about 10% more. ✓",
                f"Buy {tiles} tiles, costing {naira(tiles * price)}.")
    chat(q, ans)

def sequence():
    a0, d = rnd.randint(-10, 30), rnd.randint(2, 15)
    k = rnd.randint(10, 60)
    term = a0 + (k - 1) * d
    s = k * (a0 + term) // 2
    if k * (a0 + term) % 2:
        return
    first = [a0 + i * d for i in range(5)]
    q = f"The sequence {', '.join(map(str, first))}, … keeps going the same way. What is the {k}th term, and what is the sum of the first {k} terms?"
    ans = solve("find the rule, then use it for the term and the sum.", "it goes up by the same amount each time, so it's arithmetic: term = first + (n − 1) × difference; sum = n × (first + last) ÷ 2.",
                [f"Difference: {first[1]} − {first[0]} = {d}, and it stays {d}.", f"{k}th term: {a0} + ({k} − 1) × {d} = {term}.",
                 f"Sum: {k} × ({a0} + {term}) ÷ 2 = {s}."],
                f"the 5th term from the rule is {a0} + 4 × {d} = {a0 + 4 * d}, matching the list. ✓", f"The {k}th term is {term}; the sum is {s}.")
    chat(q, ans)

GENS = [shopping, journey, ages, probability, ratio_share, loan, logic_grid, area, sequence]
for g in GENS:
    for _ in range(330):
        g()

# hand-written reasoning: explain-why answers
WHY = [
    ("Why is the sky blue?", "Sunlight contains every colour. As it passes through the air, it bumps into gas molecules much smaller than its wavelength, and these scatter short wavelengths, blue and violet, far more than long ones like red (this is called Rayleigh scattering). So blue light comes at us from every part of the sky. We see blue rather than violet because the Sun gives out less violet, some is absorbed high in the atmosphere, and our eyes are more sensitive to blue. At sunset, light travels through much more air, most of the blue is scattered away, and the reds and oranges remain."),
    ("Why do we have seasons?", "Because the Earth's axis is tilted about 23.5° compared with its orbit. For part of the year one hemisphere leans towards the Sun: sunlight hits it more directly and days are longer, so it's summer there. Six months later it leans away, and it's winter. It is not because the Earth gets closer to the Sun; in fact the Earth is closest in early January, during the northern winter. Near the equator, as in Nigeria, the tilt changes the angle of sunlight much less, so seasons are marked more by rain and dry seasons than by temperature."),
    ("Why does inflation happen?", "Inflation is a general rise in prices. The main causes: 1. Demand-pull: when people and the government have more money to spend than the economy can supply, prices rise. 2. Cost-push: when costs such as fuel, imports or wages rise, businesses pass them on. 3. Money supply: printing money faster than output grows reduces the value of each naira. 4. Exchange rates: when the naira weakens, imported goods and inputs cost more. 5. Expectations: if people expect prices to rise, they ask for higher wages and prices now, which makes it happen. Central banks fight inflation mainly by raising interest rates, which slows borrowing and spending."),
    ("Why does a ship float but a stone sinks?", "Whether something floats depends on density, not weight. Water pushes up on anything in it with a force equal to the weight of the water it pushes aside (Archimedes' principle). A stone is denser than water, so it sinks before it can push aside its own weight of water. A steel ship is shaped like a bowl full of air: its average density, steel plus all that air, is less than water's, so it settles until it has pushed aside water weighing as much as the ship, and floats."),
    ("Why do vaccines work?", "A vaccine shows your immune system a harmless version or piece of a germ, such as a weakened virus or a protein from its surface. The immune system responds as if it were a real infection: it makes antibodies and, importantly, memory cells. If the real germ arrives later, those memory cells recognise it and respond quickly and strongly, usually before you get seriously ill. When enough people are vaccinated, the germ struggles to spread, which also protects people who can't be vaccinated."),
    ("Why is it important to diversify investments?", "Because different investments don't all go up and down at the same time. If all your money is in one company or one asset, one bad event can wipe out a large part of it. Spreading money across different assets (cash, bonds, shares, property), sectors and even currencies means a loss in one is often offset by others. Diversification doesn't remove risk completely, and it can limit the highest gains, but it greatly reduces the chance of a disastrous loss."),
    ("Why do we sleep?", "Scientists are still learning, but sleep does several jobs: 1. The brain stores memories and strengthens what we learned during the day. 2. It clears waste products that build up in the brain while we're awake. 3. The body repairs tissue, builds muscle and releases growth hormone. 4. It balances hormones that control hunger, mood and stress. 5. It supports the immune system. That's why poor sleep affects concentration, mood, weight and health. Most adults need about 7 to 9 hours."),
    ("Why do prices of things rise when the naira falls?", "Nigeria imports many goods and the inputs used to make local goods, such as fuel, machinery, medicine and raw materials, and they're priced in dollars. When the naira falls, it takes more naira to buy the same dollar, so importers pay more and pass the cost on. Even local products rise because their transport, packaging and machines depend on imports. That's why a weaker naira often shows up as inflation a few months later."),
]
for q, a in WHY:
    chat(q, a)

# ================================================================ 2. multi-turn conversations (4–8 turns)
def budget_chat():
    income = rnd.choice(range(150000, 1500001, 50000))
    rent = round(income * rnd.uniform(.15, .35), -3)
    food = round(income * rnd.uniform(.15, .25), -3)
    transport = round(income * rnd.uniform(.05, .15), -3)
    other = round(income * rnd.uniform(.03, .08), -3)
    fixed = rent + food + transport + other
    left = income - fixed
    save = round(left * .5, -3)
    goal = rnd.choice([("a laptop", 600000), ("an emergency fund", 3 * fixed), ("a new phone", 350000), ("rent for next year", rent * 12)])
    months = math.ceil(goal[1] / save) if save else 0
    if left <= 0 or save <= 0:
        return
    cut = round(save * 1.3, -3)
    months2 = math.ceil(goal[1] / cut)
    chat("Can you help me sort out my money?",
         "Of course. To make it useful, tell me: your monthly income after tax, your main costs (rent, food, transport, anything else regular), and what you're saving towards.",
         f"I earn {naira(income)} a month. Rent is {naira(rent)}, food about {naira(food)}, transport {naira(transport)}, and data and other bills {naira(other)}. I want to save for {goal[0]}.",
         f"Thanks. Your regular costs add up to {naira(rent)} + {naira(food)} + {naira(transport)} + {naira(other)} = {naira(fixed)}, which leaves {naira(left)} a month. "
         f"I'd suggest saving half of that, {naira(save)}, as soon as you're paid, before spending anything else. {goal[0].capitalize()} at about {naira(goal[1])} would then take {months} months. "
         f"Keep the other {naira(left - save)} for personal spending and surprises.",
         "That's too slow. Can I get there faster?",
         f"Yes, by finding about 30% more to save. Raising savings to {naira(cut)} a month gets you there in {months2} months instead of {months}. Ways to find the extra {naira(cut - save)}: "
         f"cook more and buy food in bulk at the market (food is {naira(food)} now), cut subscriptions you rarely use, compare data plans, and look at whether any transport can be shared. "
         "A small side income, even a few hours a week, would speed it up further. Which of these seems most doable for you?",
         "Cooking more, I think.",
         "Good choice; it's usually the biggest win. Plan meals for the week, shop once with a list, cook in batches on Sunday, and take lunch to work. "
         f"Cutting food spending by even a quarter saves about {naira(round(food * .25, -3))} a month. Track it for the first month so you can see the difference.")

def study_chat():
    subj = rnd.sample(["maths", "physics", "chemistry", "biology", "English", "economics", "government", "literature"], 4)
    weak = rnd.choice(subj)
    weeks = rnd.choice([3, 4, 6, 8])
    hours = rnd.choice([2, 3, 4, 5])
    weak_h = max(1, round(hours * .4))
    chat("I have exams coming and I'm panicking.",
         "That's understandable, and a plan will help a lot. When do the exams start, which subjects are you writing, which feels weakest, and how many hours a day can you realistically study?",
         f"In {weeks} weeks. {', '.join(subj[:3])} and {subj[3]}. {weak.capitalize()} is my weakest. I can do about {hours} hours a day.",
         f"Good, {weeks} weeks is enough to make real progress. Here's the plan: weeks 1 to {weeks - 2}: spend {weak_h} hour{'s' if weak_h > 1 else ''} a day on {weak}, "
         f"and the other {hours - weak_h} hour{'s' if hours - weak_h > 1 else ''} rotating through {', '.join(s for s in subj if s != weak)}. "
         f"In the last two weeks, switch to past papers under timed conditions and spend time reviewing every mistake. Start each session with the hardest subject while you're fresh, and take a short break every hour.",
         f"What's the best way to actually study {weak}?",
         f"For {weak}, active practice beats re-reading. 1. Learn one topic, then close the book and write what you remember. 2. Do practice questions on it the same day. "
         "3. Keep an error notebook: every mistake, why it happened and the correct method. 4. Revisit topics after one day, one week and two weeks (spaced repetition). "
         "5. Teach a topic aloud as if to a friend; gaps show up quickly.",
         "Thanks, I feel calmer now.",
         "I'm glad. Remember to sleep well too, since memory is strengthened during sleep. You've got this. Tell me if you want a timetable for a specific week.")

def trip_chat():
    a_, b_ = rnd.sample(CITIES, 2)
    people = rnd.randint(2, 6)
    nights = rnd.randint(2, 5)
    hotel = rnd.choice(range(25000, 90001, 5000))
    rooms = math.ceil(people / 2)
    food = rnd.choice(range(8000, 20001, 1000))
    fare = rnd.choice(range(15000, 80001, 5000))
    total = rooms * hotel * nights + people * food * nights + people * fare * 2
    chat(f"I'm planning a trip from {a_} to {b_}.",
         "Nice! A few questions so I can plan it properly: how many people are going, for how many nights, roughly what budget per night for a hotel, and will you travel by road or air?",
         f"{people} of us, {nights} nights. Hotels around {naira(hotel)} a night, and the fare is about {naira(fare)} per person each way.",
         f"Here's an estimate. Rooms: with two per room you need {rooms}, so {rooms} × {naira(hotel)} × {nights} nights = {naira(rooms * hotel * nights)}. "
         f"Food: at about {naira(food)} per person a day, {people} × {naira(food)} × {nights} = {naira(people * food * nights)}. "
         f"Transport: {people} × {naira(fare)} × 2 ways = {naira(people * fare * 2)}. Total: about {naira(total)}, or {naira(total / people)} per person. Add 10% for local transport and surprises.",
         "Can we cut the cost?",
         f"Yes. Booking early or travelling midweek often lowers fares. A short-let apartment can be cheaper than {rooms} hotel rooms for a group and lets you cook some meals. "
         f"Eating at local restaurants rather than hotel restaurants could cut food costs by a third. Together these could realistically save {naira(round(total * .2, -3))} or more.")

def fitness_chat():
    days = rnd.choice([3, 4, 5])
    mins = rnd.choice([20, 30, 45])
    goal = rnd.choice(["lose weight", "get stronger", "have more energy"])
    chat("I want to start exercising.",
         "Great decision. Tell me: what's your main goal, how many days a week can you train and for how long, and do you have any injuries or health conditions I should know about?",
         f"I want to {goal}. I can do {days} days a week, {mins} minutes each. No injuries.",
         f"Here's a simple start. Do {days} sessions of {mins} minutes: begin with 5 minutes of brisk walking or marching on the spot, then a circuit of squats, push-ups (on your knees is fine), lunges and a plank, "
         f"40 seconds each with 20 seconds' rest, repeated for the rest of the session. "
         + ("Add a 20-minute walk on rest days, and eat more vegetables and protein with fewer sugary drinks: food matters most for weight loss." if goal == "lose weight"
            else "Each week add one or two repetitions, or slow the movements down, so the muscles keep being challenged." if goal == "get stronger"
            else "Aim for 7 to 9 hours of sleep and drink water through the day; energy improves fastest when sleep and movement work together."),
         "What if I miss a day?",
         "Then just do the next one. Consistency over weeks matters far more than any single session. If time is short, do 10 minutes rather than nothing; it keeps the habit alive. "
         "If you're new to exercise or have a health condition, it's wise to check with a doctor first.")

def pricing_chat():
    cost = rnd.choice(range(1000, 20001, 500))
    margin = rnd.choice([30, 40, 50, 60])
    price = cost * (1 + margin / 100)
    rival = round(price * rnd.uniform(.8, 1.1), -2)
    chat("How should I price my product?",
         "Let's work it out. What does one unit cost you to make or buy, including packaging and delivery? What do similar products sell for? And what margin are you aiming for?",
         f"It costs me {naira(cost)}. Competitors sell for about {naira(rival)}. I'd like a {margin}% markup.",
         f"A {margin}% markup on {naira(cost)} gives {naira(cost)} × {1 + margin / 100:.2f} = {naira(price)}. "
         + (f"That's above the competition at {naira(rival)}, so you'll need a clear reason to pay more: better quality, faster delivery or better service. "
            if price > rival else f"That's at or below the competition at {naira(rival)}, which leaves room to price closer to {naira(rival)} if your quality matches. ")
         + "Test the price with real customers before committing.",
         "And how many do I need to sell to cover my costs?",
         "Tell me your fixed monthly costs (rent, staff, data, and so on) and I'll work out the break-even number for you.",
         f"About {naira(cost * 20)} a month.",
         f"Each sale contributes {naira(price)} − {naira(cost)} = {naira(price - cost)} towards fixed costs. Break-even = {naira(cost * 20)} ÷ {naira(price - cost)} = {cost * 20 / (price - cost):.1f}, "
         f"so you need to sell {math.ceil(cost * 20 / (price - cost))} units a month. Every unit beyond that is profit.")

for g, k in [(budget_chat, 300), (study_chat, 250), (trip_chat, 250), (fitness_chat, 120), (pricing_chat, 250)]:
    for _ in range(k):
        g()

# de-duplicate identical chats
seen, uniq = set(), []
for c in out:
    key = json.dumps(c, ensure_ascii=False)
    if key not in seen:
        seen.add(key)
        uniq.append(c)
rnd.shuffle(uniq)
with open(sys.argv[1], "w", encoding="utf-8") as f:
    for c in uniq:
        f.write(json.dumps(c, ensure_ascii=False) + "\n")
turns = sum(len(c["messages"]) > 2 for c in uniq)
print(f"{len(uniq)} chats: {len(uniq) - turns} long reasoning answers, {turns} multi-turn conversations")
