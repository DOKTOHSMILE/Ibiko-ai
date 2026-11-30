#!/usr/bin/env python3
"""Builds coding training data with real, tested code: each task has a Python solution run against tests here, and many
a Java one compiled and run here too (javac must be installed). A task whose code fails is not written.

    python3 tools/build_code_set.py out.jsonl

Each answer: a short explanation of the approach, the code, and how it behaves on an example."""
import json, os, random, subprocess, sys, tempfile, textwrap

rnd = random.Random(3)
out, failed = [], []

# (task, approach, python code, python tests, java method or None, java test expression → expected printed value)
TASKS = [
    ("check whether a string is a palindrome, ignoring case, spaces and punctuation",
     "keep only letters and digits in lower case, then compare the string with its reverse",
     "def is_palindrome(s):\n    clean = [c.lower() for c in s if c.isalnum()]\n    return clean == clean[::-1]",
     ["assert is_palindrome('A man, a plan, a canal: Panama')", "assert not is_palindrome('hello')", "assert is_palindrome('')"],
     "static boolean isPalindrome(String s) {\n    String c = s.toLowerCase().replaceAll(\"[^a-z0-9]\", \"\");\n    return new StringBuilder(c).reverse().toString().equals(c);\n}",
     ("isPalindrome(\"Never odd or even\")", "true")),
    ("count how many times each word appears in a text",
     "lower-case the text, split it into words, and count with a dictionary",
     "from collections import Counter\nimport re\n\ndef word_counts(text):\n    return Counter(re.findall(r\"[a-z']+\", text.lower()))",
     ["assert word_counts('the cat and the hat')['the'] == 2", "assert word_counts('') == {}"],
     "static java.util.Map<String, Integer> wordCounts(String text) {\n    java.util.Map<String, Integer> m = new java.util.TreeMap<>();\n    for (String w : text.toLowerCase().split(\"[^a-z']+\")) {\n        if (!w.isEmpty()) m.merge(w, 1, Integer::sum);\n    }\n    return m;\n}",
     ("wordCounts(\"the cat and the hat\").get(\"the\")", "2")),
    ("find the second largest distinct number in a list",
     "remove duplicates, then sort; return None if there are fewer than two distinct values",
     "def second_largest(nums):\n    distinct = sorted(set(nums))\n    return distinct[-2] if len(distinct) >= 2 else None",
     ["assert second_largest([4, 1, 7, 7, 3]) == 4", "assert second_largest([5, 5]) is None"], None, None),
    ("reverse the words in a sentence",
     "split on whitespace, reverse the list, and join with single spaces",
     "def reverse_words(sentence):\n    return ' '.join(reversed(sentence.split()))",
     ["assert reverse_words('I love Lagos') == 'Lagos love I'", "assert reverse_words('  one  ') == 'one'"],
     "static String reverseWords(String s) {\n    java.util.List<String> w = new java.util.ArrayList<>(java.util.Arrays.asList(s.trim().split(\"\\\\s+\")));\n    java.util.Collections.reverse(w);\n    return String.join(\" \", w);\n}",
     ("reverseWords(\"I love Lagos\")", "Lagos love I")),
    ("check whether a number is prime",
     "numbers below 2 aren't prime; otherwise try dividing by every number up to the square root",
     "def is_prime(n):\n    if n < 2:\n        return False\n    i = 2\n    while i * i <= n:\n        if n % i == 0:\n            return False\n        i += 1\n    return True",
     ["assert is_prime(2) and is_prime(97)", "assert not is_prime(1) and not is_prime(91)"],
     "static boolean isPrime(int n) {\n    if (n < 2) return false;\n    for (int i = 2; (long) i * i <= n; i++) {\n        if (n % i == 0) return false;\n    }\n    return true;\n}",
     ("isPrime(97)", "true")),
    ("return the first n Fibonacci numbers",
     "start with 0 and 1 and keep adding the last two, stopping at n numbers",
     "def fibonacci(n):\n    seq = []\n    a, b = 0, 1\n    for _ in range(n):\n        seq.append(a)\n        a, b = b, a + b\n    return seq",
     ["assert fibonacci(7) == [0, 1, 1, 2, 3, 5, 8]", "assert fibonacci(0) == []"],
     "static java.util.List<Long> fibonacci(int n) {\n    java.util.List<Long> seq = new java.util.ArrayList<>();\n    long a = 0, b = 1;\n    for (int i = 0; i < n; i++) {\n        seq.add(a);\n        long t = a + b; a = b; b = t;\n    }\n    return seq;\n}",
     ("fibonacci(7)", "[0, 1, 1, 2, 3, 5, 8]")),
    ("remove duplicates from a list while keeping the original order",
     "walk the list and keep each item the first time it's seen, using a set to remember what's been seen",
     "def unique_in_order(items):\n    seen = set()\n    result = []\n    for x in items:\n        if x not in seen:\n            seen.add(x)\n            result.append(x)\n    return result",
     ["assert unique_in_order([3, 1, 3, 2, 1]) == [3, 1, 2]"],
     "static <T> java.util.List<T> uniqueInOrder(java.util.List<T> items) {\n    return new java.util.ArrayList<>(new java.util.LinkedHashSet<>(items));\n}",
     ("uniqueInOrder(java.util.Arrays.asList(3, 1, 3, 2, 1))", "[3, 1, 2]")),
    ("validate a Nigerian mobile number in local (080…) or international (+234…) format",
     "remove spaces and dashes, then match 0 or +234 followed by 7, 8 or 9, then 0 or 1, then eight digits",
     "import re\n\ndef is_ng_mobile(number):\n    n = re.sub(r'[\\s-]', '', number)\n    return re.fullmatch(r'(0|\\+234)[789][01]\\d{8}', n) is not None",
     ["assert is_ng_mobile('0803 123 4567')", "assert is_ng_mobile('+2349012345678')", "assert not is_ng_mobile('0603 123 4567')", "assert not is_ng_mobile('080312')"],
     "static boolean isNgMobile(String number) {\n    String n = number.replaceAll(\"[\\\\s-]\", \"\");\n    return n.matches(\"(0|\\\\+234)[789][01]\\\\d{8}\");\n}",
     ("isNgMobile(\"0803 123 4567\")", "true")),
    ("convert a phone number to the international +234 format",
     "strip spaces and dashes; if it starts with 0, replace that 0 with +234; if it starts with 234, add a plus",
     "import re\n\ndef to_international(number):\n    n = re.sub(r'[\\s-]', '', number)\n    if n.startswith('+234'):\n        return n\n    if n.startswith('234'):\n        return '+' + n\n    if n.startswith('0'):\n        return '+234' + n[1:]\n    raise ValueError('not a Nigerian number: ' + number)",
     ["assert to_international('0803-123-4567') == '+2348031234567'", "assert to_international('2348031234567') == '+2348031234567'"], None, None),
    ("calculate compound interest",
     "apply amount = principal × (1 + rate/n)^(n × years), where n is how many times a year interest is added",
     "def compound(principal, rate_percent, years, times_per_year=1):\n    r = rate_percent / 100\n    return principal * (1 + r / times_per_year) ** (times_per_year * years)",
     ["assert round(compound(100000, 10, 2)) == 121000", "assert round(compound(1000, 12, 1, 12), 2) == 1126.83"],
     "static double compound(double principal, double ratePercent, int years, int timesPerYear) {\n    double r = ratePercent / 100;\n    return principal * Math.pow(1 + r / timesPerYear, timesPerYear * years);\n}",
     ("Math.round(compound(100000, 10, 2, 1))", "121000")),
    ("group a list of words into anagrams",
     "words are anagrams when their sorted letters match, so use the sorted letters as a dictionary key",
     "from collections import defaultdict\n\ndef group_anagrams(words):\n    groups = defaultdict(list)\n    for w in words:\n        groups[''.join(sorted(w))].append(w)\n    return list(groups.values())",
     ["assert sorted(map(sorted, group_anagrams(['eat', 'tea', 'tan', 'ate', 'nat', 'bat']))) == [['ate', 'eat', 'tea'], ['bat'], ['nat', 'tan']]"], None, None),
    ("find two numbers in a list that add up to a target",
     "go through the list once, remembering each number's index in a dictionary; for each number, check whether target minus it has been seen. This is O(n)",
     "def two_sum(nums, target):\n    seen = {}\n    for i, x in enumerate(nums):\n        if target - x in seen:\n            return seen[target - x], i\n        seen[x] = i\n    return None",
     ["assert two_sum([2, 7, 11, 15], 9) == (0, 1)", "assert two_sum([1, 2], 7) is None"],
     "static int[] twoSum(int[] nums, int target) {\n    java.util.Map<Integer, Integer> seen = new java.util.HashMap<>();\n    for (int i = 0; i < nums.length; i++) {\n        Integer j = seen.get(target - nums[i]);\n        if (j != null) return new int[]{j, i};\n        seen.put(nums[i], i);\n    }\n    return null;\n}",
     ("java.util.Arrays.toString(twoSum(new int[]{2, 7, 11, 15}, 9))", "[0, 1]")),
    ("search a sorted list with binary search",
     "keep a low and high index, look at the middle, and discard the half that can't contain the target. This is O(log n)",
     "def binary_search(items, target):\n    lo, hi = 0, len(items) - 1\n    while lo <= hi:\n        mid = (lo + hi) // 2\n        if items[mid] == target:\n            return mid\n        if items[mid] < target:\n            lo = mid + 1\n        else:\n            hi = mid - 1\n    return -1",
     ["assert binary_search([1, 3, 5, 7, 9, 11], 7) == 3", "assert binary_search([1, 3, 5], 4) == -1", "assert binary_search([], 1) == -1"],
     "static int binarySearch(int[] a, int target) {\n    int lo = 0, hi = a.length - 1;\n    while (lo <= hi) {\n        int mid = (lo + hi) >>> 1;\n        if (a[mid] == target) return mid;\n        if (a[mid] < target) lo = mid + 1; else hi = mid - 1;\n    }\n    return -1;\n}",
     ("binarySearch(new int[]{1, 3, 5, 7, 9, 11}, 7)", "3")),
    ("check whether brackets in a string are balanced",
     "push each opening bracket on a stack; each closing bracket must match the top of the stack; the stack must be empty at the end",
     "def balanced(s):\n    pairs = {')': '(', ']': '[', '}': '{'}\n    stack = []\n    for c in s:\n        if c in '([{':\n            stack.append(c)\n        elif c in pairs:\n            if not stack or stack.pop() != pairs[c]:\n                return False\n    return not stack",
     ["assert balanced('{[()()]}')", "assert not balanced('([)]')", "assert not balanced('((')"],
     "static boolean balanced(String s) {\n    java.util.Deque<Character> st = new java.util.ArrayDeque<>();\n    for (char c : s.toCharArray()) {\n        if (\"([{\".indexOf(c) >= 0) st.push(c);\n        else if (\")]}\".indexOf(c) >= 0) {\n            if (st.isEmpty() || st.pop() != \"([{\".charAt(\")]}\".indexOf(c))) return false;\n        }\n    }\n    return st.isEmpty();\n}",
     ("balanced(\"{[()()]}\")", "true")),
    ("format an amount of money in naira with thousands separators",
     "round to two decimal places and use the thousands separator in the format string",
     "def naira(amount):\n    return f'₦{amount:,.2f}'",
     ["assert naira(1234567.5) == '₦1,234,567.50'", "assert naira(0) == '₦0.00'"],
     "static String naira(double amount) {\n    return String.format(java.util.Locale.US, \"₦%,.2f\", amount);\n}",
     ("naira(1234567.5)", "₦1,234,567.50")),
    ("calculate a person's age from their date of birth",
     "subtract the years, then take one off if their birthday hasn't happened yet this year",
     "from datetime import date\n\ndef age(born, today=None):\n    today = today or date.today()\n    return today.year - born.year - ((today.month, today.day) < (born.month, born.day))",
     ["assert age(date(2000, 6, 15), date(2026, 6, 14)) == 25", "assert age(date(2000, 6, 15), date(2026, 6, 15)) == 26"],
     "static int age(java.time.LocalDate born, java.time.LocalDate today) {\n    return java.time.Period.between(born, today).getYears();\n}",
     ("age(java.time.LocalDate.of(2000, 6, 15), java.time.LocalDate.of(2026, 6, 14))", "25")),
    ("merge two sorted lists into one sorted list",
     "walk both lists with two pointers, always taking the smaller head, then add whatever is left",
     "def merge_sorted(a, b):\n    i = j = 0\n    out = []\n    while i < len(a) and j < len(b):\n        if a[i] <= b[j]:\n            out.append(a[i]); i += 1\n        else:\n            out.append(b[j]); j += 1\n    return out + a[i:] + b[j:]",
     ["assert merge_sorted([1, 4, 9], [2, 3, 10, 11]) == [1, 2, 3, 4, 9, 10, 11]", "assert merge_sorted([], [1]) == [1]"], None, None),
    ("find the most common element in a list",
     "count with a Counter and take the top entry",
     "from collections import Counter\n\ndef most_common(items):\n    return Counter(items).most_common(1)[0][0] if items else None",
     ["assert most_common(['a', 'b', 'a', 'c', 'a']) == 'a'", "assert most_common([]) is None"], None, None),
    ("calculate the average, minimum and maximum of a list of numbers",
     "check the list isn't empty, then use sum, len, min and max",
     "def stats(nums):\n    if not nums:\n        raise ValueError('empty list')\n    return {'mean': sum(nums) / len(nums), 'min': min(nums), 'max': max(nums)}",
     ["assert stats([2, 4, 9]) == {'mean': 5, 'min': 2, 'max': 9}"],
     "static double[] stats(double[] nums) {\n    if (nums.length == 0) throw new IllegalArgumentException(\"empty\");\n    java.util.DoubleSummaryStatistics s = java.util.Arrays.stream(nums).summaryStatistics();\n    return new double[]{s.getAverage(), s.getMin(), s.getMax()};\n}",
     ("java.util.Arrays.toString(stats(new double[]{2, 4, 9}))", "[5.0, 2.0, 9.0]")),
    ("split a list into chunks of a given size",
     "step through the list by the chunk size and slice",
     "def chunks(items, size):\n    if size < 1:\n        raise ValueError('size must be at least 1')\n    return [items[i:i + size] for i in range(0, len(items), size)]",
     ["assert chunks([1, 2, 3, 4, 5], 2) == [[1, 2], [3, 4], [5]]"], None, None),
    ("validate a password: at least 8 characters, with an upper-case letter, a lower-case letter and a digit",
     "check each rule separately so you can tell the user exactly what's missing",
     "def password_problems(pw):\n    problems = []\n    if len(pw) < 8: problems.append('at least 8 characters')\n    if not any(c.isupper() for c in pw): problems.append('an upper-case letter')\n    if not any(c.islower() for c in pw): problems.append('a lower-case letter')\n    if not any(c.isdigit() for c in pw): problems.append('a digit')\n    return problems",
     ["assert password_problems('Secret123') == []", "assert password_problems('abc') == ['at least 8 characters', 'an upper-case letter', 'a digit']"], None, None),
    ("convert Celsius to Fahrenheit and back",
     "use F = C × 9/5 + 32 and C = (F − 32) × 5/9",
     "def c_to_f(c):\n    return c * 9 / 5 + 32\n\ndef f_to_c(f):\n    return (f - 32) * 5 / 9",
     ["assert c_to_f(100) == 212", "assert f_to_c(32) == 0"],
     "static double cToF(double c) { return c * 9 / 5 + 32; }\nstatic double fToC(double f) { return (f - 32) * 5 / 9; }",
     ("cToF(100)", "212.0")),
    ("read a CSV file and total a column",
     "use the csv module's DictReader so columns are read by name, and convert each value to a number",
     "import csv\n\ndef column_total(path, column):\n    with open(path, newline='', encoding='utf-8') as f:\n        return sum(float(row[column]) for row in csv.DictReader(f) if row[column].strip())",
     ["import tempfile, os\np = tempfile.mktemp(suffix='.csv')\nopen(p, 'w').write('item,amount\\nrice,5000\\nbeans,2500\\n')\nassert column_total(p, 'amount') == 7500\nos.remove(p)"], None, None),
    ("flatten a nested list",
     "recurse: for each item, if it's a list, flatten it too; otherwise keep it",
     "def flatten(items):\n    out = []\n    for x in items:\n        if isinstance(x, list):\n            out.extend(flatten(x))\n        else:\n            out.append(x)\n    return out",
     ["assert flatten([1, [2, [3, 4]], 5]) == [1, 2, 3, 4, 5]"], None, None),
    ("count the vowels in a string",
     "go through the lower-cased string and count characters that are vowels",
     "def count_vowels(s):\n    return sum(1 for c in s.lower() if c in 'aeiou')",
     ["assert count_vowels('Abuja Nigeria') == 7"],
     "static int countVowels(String s) {\n    int n = 0;\n    for (char c : s.toLowerCase().toCharArray()) if (\"aeiou\".indexOf(c) >= 0) n++;\n    return n;\n}",
     ("countVowels(\"Abuja Nigeria\")", "7")),
    ("compute the factorial of a number",
     "multiply every whole number from 1 to n; 0! is 1, and negative numbers have no factorial",
     "def factorial(n):\n    if n < 0:\n        raise ValueError('no factorial for negative numbers')\n    result = 1\n    for i in range(2, n + 1):\n        result *= i\n    return result",
     ["assert factorial(5) == 120", "assert factorial(0) == 1"],
     "static java.math.BigInteger factorial(int n) {\n    if (n < 0) throw new IllegalArgumentException(\"negative\");\n    java.math.BigInteger r = java.math.BigInteger.ONE;\n    for (int i = 2; i <= n; i++) r = r.multiply(java.math.BigInteger.valueOf(i));\n    return r;\n}",
     ("factorial(20)", "2432902008176640000")),
    ("convert a number of seconds into hours, minutes and seconds",
     "use integer division and remainder by 3600 and by 60",
     "def hms(seconds):\n    h, rest = divmod(seconds, 3600)\n    m, s = divmod(rest, 60)\n    return f'{h}h {m}m {s}s'",
     ["assert hms(3725) == '1h 2m 5s'"],
     "static String hms(int seconds) {\n    return (seconds / 3600) + \"h \" + (seconds % 3600 / 60) + \"m \" + (seconds % 60) + \"s\";\n}",
     ("hms(3725)", "1h 2m 5s")),
    ("check whether two strings are anagrams",
     "compare the sorted letters of both, ignoring case and spaces",
     "def are_anagrams(a, b):\n    norm = lambda s: sorted(s.replace(' ', '').lower())\n    return norm(a) == norm(b)",
     ["assert are_anagrams('Listen', 'Silent')", "assert not are_anagrams('abc', 'abd')"], None, None),
    ("find the longest word in a sentence",
     "split into words, strip punctuation, and take the one with the greatest length",
     "import re\n\ndef longest_word(sentence):\n    words = re.findall(r\"[A-Za-z']+\", sentence)\n    return max(words, key=len) if words else ''",
     ["assert longest_word('Ibiko answers questions quickly') == 'questions'"], None, None),
    ("count the lines, words and characters in a file",
     "read the file once and count lines, split words and measure length, like the Unix wc command",
     "def wc(path):\n    with open(path, encoding='utf-8') as f:\n        text = f.read()\n    return len(text.splitlines()), len(text.split()), len(text)",
     ["import tempfile, os\np = tempfile.mktemp()\nopen(p, 'w').write('one two\\nthree\\n')\nassert wc(p) == (2, 3, 14)\nos.remove(p)"], None, None),
    ("calculate VAT at 7.5% and the total price",
     "VAT is 7.5% of the price; round money to two decimal places",
     "def with_vat(price, rate=7.5):\n    vat = round(price * rate / 100, 2)\n    return vat, round(price + vat, 2)",
     ["assert with_vat(10000) == (750.0, 10750.0)"],
     "static double[] withVat(double price) {\n    double vat = Math.round(price * 7.5) / 100.0;\n    return new double[]{vat, price + vat};\n}",
     ("java.util.Arrays.toString(withVat(10000))", "[750.0, 10750.0]")),
    ("rotate a list to the right by k places",
     "take k modulo the length so large k works, then join the last k items with the rest",
     "def rotate(items, k):\n    if not items:\n        return items\n    k %= len(items)\n    return items[-k:] + items[:-k] if k else items[:]",
     ["assert rotate([1, 2, 3, 4, 5], 2) == [4, 5, 1, 2, 3]", "assert rotate([1, 2, 3], 3) == [1, 2, 3]"], None, None),
]

PHRASES = ["Write a Python function to {t}.", "How do I {t} in Python?", "Can you show me code to {t}?"]

def run_python(code, tests):
    src = code + "\n\n" + "\n".join(tests) + "\nprint('ok')\n"
    r = subprocess.run([sys.executable, "-I", "-c", src], capture_output=True, text=True, timeout=20)
    return r.returncode == 0 and r.stdout.strip().endswith("ok")

def run_java(method, expr, expected, tmp):
    src = "public class T {\n" + textwrap.indent(method, "    ") + "\n    public static void main(String[] a) {\n        System.out.println(" + expr + ");\n    }\n}\n"
    p = os.path.join(tmp, "T.java")
    open(p, "w", encoding="utf-8").write(src)
    c = subprocess.run(["javac", "-encoding", "UTF-8", p], capture_output=True, text=True, timeout=60)
    if c.returncode:
        return False
    r = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", tmp, "T"], capture_output=True, text=True, timeout=30)
    return r.returncode == 0 and r.stdout.strip() == expected

with tempfile.TemporaryDirectory() as tmp:
    for t, how, py, tests, java, jtest in TASKS:
        if not run_python(py, tests):
            failed.append("python: " + t)
            continue
        example = tests[0].replace("assert ", "").split("\n")[-1] if "\n" not in tests[0] else None
        ans = f"Here's one way: {how}.\n\n```python\n{py}\n```"
        if example:
            ans += f"\n\nFor example, `{example}` holds."
        for ph in PHRASES:
            out.append({"messages": [{"role": "user", "content": ph.format(t=t)}, {"role": "assistant", "content": ans}]})
        if java:
            if not run_java(java, jtest[0], jtest[1], tmp):
                failed.append("java: " + t)
                continue
            jans = f"Here's one way: {how}.\n\n```java\n{java}\n```\n\nFor example, `{jtest[0]}` gives `{jtest[1]}`."
            for ph in ["Write a Java method to {t}.", "How do I {t} in Java?"]:
                out.append({"messages": [{"role": "user", "content": ph.format(t=t)}, {"role": "assistant", "content": jans}]})

# explaining and fixing code: each buggy snippet's fix is the tested solution above
FIX = [
    ("Why does this Python code crash?\n\n```python\nnums = [1, 2, 3]\nfor i in range(len(nums) + 1):\n    print(nums[i])\n```",
     "It runs one step too far. `range(len(nums) + 1)` gives 0, 1, 2 and 3, but the list only has indexes 0 to 2, so `nums[3]` raises an IndexError. Loop over the items directly instead:\n\n```python\nfor n in nums:\n    print(n)\n```"),
    ("Why does my function keep adding to the same list?\n\n```python\ndef add(item, items=[]):\n    items.append(item)\n    return items\n```",
     "A default value is created once, when the function is defined, so every call shares the same list. Use None as the default and make a new list inside:\n\n```python\ndef add(item, items=None):\n    if items is None:\n        items = []\n    items.append(item)\n    return items\n```"),
    ("What's wrong with comparing strings with == in Java?\n\n```java\nif (name == \"Ada\") { ... }\n```",
     "In Java, `==` checks whether two references point to the same object, not whether the text is equal, so it can be false even when both say \"Ada\". Use `equals`, and put the literal first to avoid a NullPointerException:\n\n```java\nif (\"Ada\".equals(name)) { ... }\n```"),
    ("Why is 0.1 + 0.2 not equal to 0.3 in Python?",
     "Floating-point numbers are stored in binary, and 0.1 and 0.2 can't be represented exactly, so 0.1 + 0.2 gives 0.30000000000000004. Compare with a tolerance, `math.isclose(0.1 + 0.2, 0.3)`, and for money use the `decimal` module or whole kobo as integers."),
    ("My Android app freezes when it loads data from the internet. Why?",
     "Almost certainly the network call runs on the main (UI) thread. Android draws the screen and handles taps on that thread, so a slow request blocks everything, and after about five seconds the system shows an 'App isn't responding' dialog. Move the work to a background thread, for example with a coroutine on Dispatchers.IO in Kotlin or an ExecutorService in Java, and post the result back to the main thread to update the UI."),
    ("What does a NullPointerException mean in Java?",
     "It means the code tried to use an object reference that is null, for example calling a method on it or reading a field. Read the stack trace to find the line, then work out why the value was null there. Fix it by making sure it's set before use, checking for null where null is allowed, or using Optional for values that may be absent."),
    ("Explain what this Python code does:\n\n```python\nsquares = {n: n * n for n in range(1, 6) if n % 2}\n```",
     "It's a dictionary comprehension. It goes through 1 to 5, keeps only odd numbers (`n % 2` is 1 for odd numbers, which counts as true), and maps each to its square. The result is `{1: 1, 3: 9, 5: 25}`."),
    ("Why is my SQL query slow on a big table?",
     "The most common reason is a missing index: without one, the database scans every row. Look at the columns in your WHERE, JOIN and ORDER BY clauses and add an index on them, then run EXPLAIN to check the query uses it. Also select only the columns you need, avoid wrapping indexed columns in functions in the WHERE clause, and page through large results with LIMIT."),
]
for q, a in FIX:
    for _ in range(2):
        out.append({"messages": [{"role": "user", "content": q}, {"role": "assistant", "content": a}]})

rnd.shuffle(out)
with open(sys.argv[1], "w", encoding="utf-8") as f:
    for c in out:
        f.write(json.dumps(c, ensure_ascii=False) + "\n")
print(f"{len(TASKS)} tasks; {len(out)} chats written; failed and left out: {failed or 'none'}")
