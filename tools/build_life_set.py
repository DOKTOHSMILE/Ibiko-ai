#!/usr/bin/env python3
"""Builds everyday life training data in standard English: cooking (simple and Nigerian dishes), money, work and study,
phones and computers, home, health basics (always with when to see a doctor), relationships and daily life.

    python3 tools/build_life_set.py out.jsonl

Every answer is written by hand and practical: steps, amounts and times, not definitions. Each topic is asked several
ways, so Ibiko v1 (taught from the file) and a trained model both meet the words people actually use."""
import json, sys

# (ways people ask, the answer)
GUIDES = [
    # ---- cooking
    (["How do I cook spaghetti?", "How to cook spaghetti", "How do you make spaghetti?", "Steps to cook pasta"],
     "1. Boil a big pot of water and add a teaspoon of salt.\n2. Add the spaghetti and stir for the first minute so it doesn't stick.\n"
     "3. Cook for 8 to 10 minutes (check the packet), until it's soft but still slightly firm.\n4. Drain it, keeping a cup of the cooking water.\n"
     "5. Mix with your sauce, adding a little of the water if it's dry. For a quick sauce: fry onion, tomato paste and pepper in oil, add seasoning, then the spaghetti."),
    (["How do I cook jollof rice?", "How to make jollof rice", "Jollof rice recipe", "Steps to cook Nigerian jollof"],
     "For about 4 people: 3 cups of rice, 4 tomatoes, 2 red bell peppers, 1 scotch bonnet, 2 onions, half a cup of oil, 2 tbsp tomato paste, stock or 2 stock cubes, thyme, curry powder, bay leaf, salt.\n"
     "1. Blend the tomatoes, peppers, scotch bonnet and one onion.\n2. Fry the other onion, sliced, in the oil, add the tomato paste and fry for 3 minutes.\n"
     "3. Add the blended mix and cook for 15 to 20 minutes until the oil rises to the top.\n4. Add stock, seasoning, thyme, curry and bay leaf; taste for salt.\n"
     "5. Add the washed rice and enough water or stock to just cover it. Cover tightly, cook on low heat for 25 to 30 minutes, stirring once or twice, until soft.\n"
     "Tip: low heat and a tight lid give the best taste; a little burn at the bottom is the famous party-jollof flavour."),
    (["How do I cook fried rice?", "How to make Nigerian fried rice", "Fried rice recipe"],
     "1. Parboil the rice in stock with curry powder and thyme until almost soft, then drain.\n2. Cut carrots, green beans, green peas, sweet corn, onion and liver or chicken into small pieces.\n"
     "3. Fry the vegetables quickly in a little oil (2 to 3 minutes) so they stay crunchy; set aside.\n4. Fry the rice in batches with a little oil and curry until each grain is coated.\n"
     "5. Mix the rice and vegetables, add seasoning, taste, and serve with chicken or plantain."),
    (["How do I cook beans?", "How to make beans porridge", "How to cook beans and plantain"],
     "1. Pick out stones, wash the beans, then boil for about 10 minutes and drain the water (it reduces gas).\n2. Add fresh water and cook until soft, 45 to 60 minutes (less in a pressure pot).\n"
     "3. Add chopped onion, palm oil, crayfish, pepper, stock cube and salt; add diced ripe plantain if you like.\n4. Cook for 10 more minutes, stirring so it doesn't burn, until thick."),
    (["How do I fry plantain?", "How to make dodo", "How to fry dodo"],
     "Use ripe plantain (yellow with black spots). Peel, cut into slices or cubes, sprinkle a little salt, and fry in hot oil for 2 to 3 minutes on each side until golden brown. Drain on a paper towel."),
    (["How do I cook egusi soup?", "How to make egusi soup", "Egusi soup recipe"],
     "1. Cook your meat or fish with onion, stock cubes and salt; keep the stock.\n2. Heat palm oil, add chopped onion, then the ground egusi mixed with a little water, and fry for 5 to 10 minutes, stirring.\n"
     "3. Add the meat stock, ground crayfish, pepper and seasoning; cook for 10 to 15 minutes.\n4. Add the meat, fish or stockfish, then washed bitter leaf or spinach, and cook 5 more minutes. Serve with eba, pounded yam or fufu."),
    (["How do I boil eggs?", "How long to boil an egg?", "How to make hard boiled eggs"],
     "Put the eggs in a pot, cover with cold water and bring to the boil. Then boil 6 minutes for soft yolk or 10 minutes for hard. Put them in cold water straight away so they peel easily."),
    (["How do I make pancakes?", "Pancake recipe", "How to make simple pancakes"],
     "Mix 1 cup flour, 1 tablespoon sugar, a pinch of salt and 1 teaspoon baking powder. Whisk in 1 egg, 1 cup milk and 1 tablespoon melted butter or oil until smooth. "
     "Pour a small ladle into a hot, lightly oiled pan; flip when bubbles appear (about 1 to 2 minutes), cook the other side and serve."),
    (["How do I make tea?", "How to make a cup of tea"],
     "Boil water, pour it over a tea bag in a cup and leave it for 3 to 5 minutes. Remove the bag, then add milk and sugar if you like."),
    (["How do I cook rice so it isn't sticky?", "How to cook white rice", "How to make fluffy rice"],
     "Wash the rice 2 or 3 times until the water is clearer. Use about 1.5 cups of water for each cup of rice (a bit more for parboiled rice), add salt, bring to the boil, "
     "then cover and cook on low heat for 15 to 20 minutes without stirring. Leave it covered for 5 minutes before serving."),
    (["How do I make a healthy breakfast?", "Healthy breakfast ideas", "What is a good breakfast?"],
     "Good options: oats with milk and banana; boiled eggs with wholemeal bread; moi moi or akara with pap; yoghurt with fruit; or sweet potato with eggs and vegetables. "
     "Aim for some protein (eggs, beans, milk), some fibre (oats, fruit, wholemeal) and water."),
    # ---- money
    (["How do I save money?", "Tips to save money", "How can I save more money every month?"],
     "1. Pay yourself first: move a fixed amount to savings as soon as you're paid.\n2. Write down every expense for one month to see where money leaks.\n"
     "3. Cook more and buy food in bulk at the market.\n4. Cancel subscriptions and data plans you don't use.\n5. Keep savings in a separate account that's not easy to spend.\n"
     "Start small, even 10% of your income, and raise it as you get used to it."),
    (["How do I make a budget?", "How to create a monthly budget", "Help me budget my salary"],
     "1. Write your monthly income after tax.\n2. List fixed costs: rent, transport, food, data, school fees, debts.\n3. Subtract them; what's left is for savings and spending.\n"
     "4. Decide savings first (aim for 10–20%), then a limit for personal spending.\n5. Track spending weekly and adjust. Tell me your numbers and I'll do the maths with you."),
    (["How do I buy a car?", "How can I afford a car?", "Tips for buying a car"],
     "1. Set your total budget, including registration, insurance and a repair buffer (about 10–15% extra).\n2. Choose a reliable, common model: parts are cheaper and easier to find.\n"
     "3. For a used car, check the papers, the engine (cold start), rust, tyres and service history, and take a trusted mechanic.\n"
     "4. Test drive it and check every light, the AC and the brakes.\n5. Pay safely: never pay in full before you see the car and the papers. "
     "If you're saving for it, I can work out how many months it will take."),
    (["How do I get out of debt?", "How to pay off debt", "I have too much debt"],
     "1. List every debt with its amount and interest rate.\n2. Keep paying the minimum on all of them.\n3. Put any extra money on the most expensive debt (highest interest) first; when it's gone, move to the next.\n"
     "4. Stop adding new debt and cut spending while you pay it down.\n5. Talk to lenders early if you can't pay: many will agree to a plan. Avoid loan apps with very high charges."),
    (["How do I avoid scams?", "How can I spot a scam?", "Is this a scam?"],
     "Warning signs: promises of quick or guaranteed money, pressure to act now, requests for your PIN, OTP or password, payment by gift cards or crypto, and messages from 'banks' with odd links. "
     "Never share your OTP or PIN with anyone, check the sender, call the company on its official number, and if it sounds too good to be true, it is."),
    # ---- work and study
    (["How do I write a CV?", "How to write a good CV", "Help me write my CV"],
     "Keep it to 1–2 pages: your name and contact details; a 2–3 line summary of who you are and what you offer; work experience (newest first) with results, not just duties; "
     "education; skills; and certificates. Use clear headings, no spelling mistakes, and tailor it to each job. Tell me the job you want and I'll help you write each part."),
    (["How do I prepare for a job interview?", "Job interview tips", "How to pass an interview"],
     "1. Research the company and the role.\n2. Prepare short stories of your achievements (situation, what you did, the result).\n3. Practise common questions: tell me about yourself, your strengths and weaknesses, why this job.\n"
     "4. Dress neatly, arrive 15 minutes early (or test your internet for online interviews).\n5. Prepare 2 questions to ask them, and send a thank-you message afterwards."),
    (["How do I find a job?", "How can I get a job?", "Tips for job hunting"],
     "1. Decide the kind of role you want and fix your CV for it.\n2. Use LinkedIn and job boards, and tell people you know: many jobs come through referrals.\n"
     "3. Apply to several jobs every week and keep a list of where you applied.\n4. Learn one skill employers ask for in those adverts.\n5. Follow up politely a week after applying."),
    (["How do I study effectively?", "Best way to study for exams", "How can I remember what I study?"],
     "1. Study in short focused blocks (25–45 minutes) with short breaks.\n2. Test yourself: close the book and write what you remember, or do past questions.\n"
     "3. Review topics again after one day, one week and two weeks.\n4. Teach a topic aloud as if to a friend.\n5. Sleep well: memory is strengthened during sleep."),
    (["How do I start learning to code?", "How to learn programming", "Where should I start with coding?"],
     "Start with one language, Python is the friendliest. Learn the basics (variables, conditions, loops, functions) with a free course, then build small projects: a calculator, "
     "a to-do list, a budget tracker. Practise a little every day and read other people's code. I can give you exercises and check your code."),
    (["How do I be more productive?", "How to manage my time better", "Time management tips"],
     "1. Write tomorrow's 3 most important tasks the night before.\n2. Do the hardest one first, before checking social media.\n3. Work in focused blocks with your phone away.\n"
     "4. Say no to things that don't serve your goals.\n5. Review your week every Sunday."),
    # ---- phones and computers
    (["How do I make my phone faster?", "My phone is slow, what can I do?", "How to speed up my Android phone"],
     "1. Restart the phone.\n2. Free storage: delete unused apps, old videos and WhatsApp media (keep at least 15% free).\n3. Update the phone and your apps.\n"
     "4. Close or uninstall apps that run in the background.\n5. Use lite versions of heavy apps. If it's still slow, back up and do a factory reset."),
    (["How do I save battery on my phone?", "How to make my battery last longer", "My battery drains fast"],
     "Lower the screen brightness, use dark mode, turn off location, Bluetooth and Wi-Fi when you don't need them, close apps running in the background, and turn on battery saver. "
     "Check Settings › Battery to see which app uses the most, and avoid letting the phone get very hot."),
    (["How do I protect my WhatsApp from hackers?", "How to secure my WhatsApp", "How do I stop my WhatsApp being hacked?"],
     "Turn on two-step verification (Settings › Account › Two-step verification) and set a PIN. Never share the 6-digit code WhatsApp sends you, not even with 'friends' or 'support'. "
     "Check Linked devices and log out of any you don't recognise."),
    (["How do I back up my phone?", "How to back up my photos", "How do I keep my files safe?"],
     "Turn on Google Photos backup for pictures and videos, Google backup for contacts and settings (Settings › Google › Backup), and WhatsApp chat backup. "
     "For important documents, keep a second copy on a computer or USB drive too."),
    (["How do I create a strong password?", "What is a good password?", "How to make a safe password"],
     "Use a long passphrase of 4 or more unrelated words, like 'mango-river-blue-ticket', a different one for each important account, and a password manager to remember them. "
     "Turn on two-factor authentication wherever it's offered."),
    # ---- home and daily life
    (["How do I wash clothes properly?", "How to wash clothes", "Laundry tips"],
     "Sort clothes by colour (whites, darks, colours) and fabric. Check the labels for temperature. Use the right amount of detergent, turn dark clothes inside out, "
     "and don't overload the machine or bucket. Dry in shade for coloured clothes so they don't fade."),
    (["How do I remove stains from clothes?", "How to remove an oil stain", "How do I get a stain out?"],
     "Act fast and don't rub, blot. For oil, sprinkle a little powder or baking soda, wait, then wash with dish soap. For blood, use cold water. For ink, dab with methylated spirit or hand sanitiser. "
     "Always check the stain is gone before drying, because heat sets it."),
    (["How do I iron clothes?", "Ironing tips"],
     "Set the iron to the fabric on the label (low for synthetics, high for cotton and linen). Iron while slightly damp, start with the collar and cuffs, then sleeves, then the body. Hang them straight away."),
    (["How do I keep my house clean?", "Cleaning routine tips", "How to keep my room tidy"],
     "Do a little daily: make the bed, wash dishes after eating, and put things back. Once a week: sweep and mop, clean the bathroom, change bedsheets and take out all rubbish. "
     "Fifteen minutes a day keeps it from piling up."),
    (["How do I get rid of mosquitoes?", "How to stop mosquitoes in my room", "Mosquito control tips"],
     "Sleep under a treated net, fit nets on windows, empty standing water (buckets, tyres, flower pots) where they breed, use repellent at night, and keep grass short around the house. "
     "Mosquitoes spread malaria, so see a doctor quickly if you have fever, chills or headache."),
    # ---- health basics (always with when to see a doctor)
    (["How do I lose weight?", "Tips to lose weight", "How can I lose belly fat?"],
     "1. Eat a bit less than you burn: smaller portions, fewer sugary drinks and fried snacks.\n2. Fill half your plate with vegetables and add protein (beans, eggs, fish).\n"
     "3. Walk at least 30 minutes a day and add strength exercises 2–3 times a week.\n4. Sleep 7–9 hours and drink water.\n5. Aim for 0.5–1 kg a week: slow loss lasts. Check with a doctor first if you have a health condition."),
    (["What should I do when I have a headache?", "How to get rid of a headache", "Headache remedies"],
     "Drink water, rest in a quiet dark room, eat if you skipped a meal, and reduce screen time. Paracetamol at the dose on the packet can help. "
     "See a doctor urgently if it's sudden and severe, comes with fever, stiff neck, confusion or weakness, or follows a head injury."),
    (["What should I do if I have malaria symptoms?", "Symptoms of malaria", "Do I have malaria?"],
     "Malaria often shows as fever, chills, sweating, headache, body pains and tiredness. Get tested at a clinic or pharmacy (a quick test) before treatment, "
     "and take the full course of the medicine prescribed. Go to a hospital urgently for confusion, fits, vomiting everything, very high fever, or in a child or pregnant woman."),
    (["How do I sleep better?", "Tips for better sleep", "I can't sleep well"],
     "Keep the same sleep and wake times, stop screens an hour before bed, keep the room dark and cool, avoid coffee after afternoon, and don't eat heavy meals late. "
     "If you can't sleep after 20 minutes, get up and do something calm, then try again. See a doctor if poor sleep lasts weeks."),
    (["How do I reduce stress?", "How to deal with stress", "I'm stressed, what should I do?"],
     "Slow breathing (in for 4, hold 4, out for 6) calms the body fast. Break problems into small steps and do the first one. Walk, sleep enough, and talk to someone you trust. "
     "If stress or sadness stays for weeks or you have thoughts of harming yourself, please talk to a doctor or a counsellor straight away."),
    (["What should I do in an emergency?", "Emergency numbers in Nigeria", "Who do I call in an emergency?"],
     "In Nigeria, call 112 (the national emergency number) for police, fire or ambulance. Stay calm, say exactly where you are and what happened, and follow their instructions. "
     "For a serious injury, keep the person still and press on bleeding with a clean cloth."),
    # ---- relationships and life
    (["How do I make friends?", "How to make new friends", "I don't have friends"],
     "Go where the same people meet regularly: a club, a class, church or mosque groups, a gym, volunteering. Be the one to say hello and ask questions about them. "
     "Follow up: suggest meeting again. Friendship grows from small, repeated time together."),
    (["How do I handle a disagreement?", "How to resolve a conflict", "How do I talk to someone I'm angry with?"],
     "Wait until you're calm. Talk privately, describe the problem rather than attacking the person ('I felt hurt when…'), listen to their side without interrupting, "
     "and look for a solution you can both accept. It's fine to agree to disagree on small things."),
    (["How do I set goals?", "How to set goals and achieve them", "Help me set goals"],
     "Make each goal specific and measurable with a deadline ('save ₦500,000 by December'), break it into monthly and weekly steps, write it down, track progress every week, "
     "and celebrate small wins. Tell me one goal and I'll help you plan it."),
    (["How do I become more confident?", "How to build self confidence", "I'm not confident"],
     "Confidence grows from doing. Pick small challenges and complete them, prepare well before big moments, stand straight and speak slowly, and keep a list of things you've done well. "
     "Compare yourself with who you were last year, not with other people."),
    (["How do I write a formal letter?", "Formal letter format", "How to write an application letter"],
     "Your address and the date at the top right, the recipient's name and address on the left, then 'Dear Sir/Madam' (or their name), a clear subject line, "
     "a short first paragraph saying why you're writing, details in the next, a closing line about what you'd like, then 'Yours faithfully' (or 'Yours sincerely' if you used their name) and your name. "
     "Tell me what it's for and I'll draft it."),
]

out = []
for asks, answer in GUIDES:
    for q in asks:
        out.append({"messages": [{"role": "user", "content": q}, {"role": "assistant", "content": answer}]})
        lower = q[0].lower() + q[1:]
        if lower != q:
            out.append({"messages": [{"role": "user", "content": lower}, {"role": "assistant", "content": answer}]})
with open(sys.argv[1], "w", encoding="utf-8") as f:
    for c in out:
        f.write(json.dumps(c, ensure_ascii=False) + "\n")
print(f"{len(GUIDES)} guides, {len(out)} chats")
