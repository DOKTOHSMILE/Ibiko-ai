#!/usr/bin/env python3
"""Builds expert training data in standard English: ethical hacking and defensive security, strategic planning, and
step-by-step thinking (reasoning worked out in the open, every number checked here).

    python3 tools/build_expert_set.py out.jsonl

Security is taught the way a professional course teaches it: what an attack is, how it works at a high level, how to
defend against it, and how an authorised tester checks for it, always with written permission and a defined scope.
No working exploit code, malware or steps for attacking systems the user doesn't own. Each topic is asked several ways.
The reasoning problems are generated with their answers computed here, so the working is always right."""
import itertools, json, random, sys

rnd = random.Random(17)
out = []

def chat(q, a):
    out.append({"messages": [{"role": "user", "content": q}, {"role": "assistant", "content": a}]})

ETHICS = ("Only test systems you own or have written permission to test, within an agreed scope; testing anything else "
          "is illegal in most countries, including under Nigeria's Cybercrimes Act 2015.")

# ---------------------------------------------------------------- ethical hacking and defensive security
# name: (what it is, how it works at a high level, how to defend, how an authorised tester checks)
SEC = {
    "SQL injection": (
        "an attack where input sent to an application changes the meaning of a database query",
        "the application builds a SQL query by joining strings with user input, so specially crafted input can add its own SQL and read or change data it shouldn't",
        "use parameterised queries or prepared statements everywhere, validate input, give the database account the least privileges it needs, and never show raw database errors to users",
        "review the code for queries built by string concatenation, then test each input with harmless characters such as a single quote and watch for errors or changed behaviour, using a tool like sqlmap only inside the agreed scope"),
    "cross-site scripting (XSS)": (
        "an attack where a website shows attacker-controlled script to other users",
        "user input is placed into a page without encoding, so the browser runs it as code in the victim's session, which can steal session tokens or change what the page does",
        "encode output for its context (HTML, attribute, JavaScript, URL), use a framework that escapes by default, set a Content Security Policy, and mark session cookies HttpOnly",
        "find every place user input is reflected or stored, submit a harmless marker such as a unique string inside HTML tags, and check whether it appears unencoded in the page"),
    "cross-site request forgery (CSRF)": (
        "an attack that tricks a logged-in user's browser into sending an unwanted request to a site",
        "the browser automatically sends cookies with requests, so a malicious page can trigger an action such as changing an email address if the site doesn't check where the request came from",
        "use anti-CSRF tokens, set cookies with SameSite=Lax or Strict, and require re-authentication for sensitive actions",
        "check whether state-changing requests carry an unpredictable token and whether the server rejects them when the token is missing or wrong"),
    "broken access control": (
        "a flaw where users can reach data or actions they shouldn't, such as another user's records",
        "the server trusts the client to hide buttons or IDs instead of checking permissions on every request, so changing an ID in a URL can expose someone else's data",
        "enforce authorisation on the server for every request, deny by default, use unpredictable identifiers, and log access failures",
        "log in as two test users with different roles and try to reach one user's resources from the other's session, changing IDs and HTTP methods"),
    "insecure direct object reference (IDOR)": (
        "a kind of broken access control where an object is fetched by an ID without checking who is asking",
        "an endpoint like /invoice?id=1043 returns the invoice for any ID, so incrementing the number reveals other customers' invoices",
        "check ownership on the server for every object, and prefer random identifiers such as UUIDs as a second layer",
        "with two test accounts, request one account's object IDs using the other's session and confirm the server refuses"),
    "phishing": (
        "a social engineering attack that tricks people into giving away passwords, money or access, usually by email, SMS or chat",
        "the attacker impersonates a trusted sender, such as a bank or a boss, and creates urgency so the victim clicks a link to a fake login page or sends money",
        "train people to check the sender and the link before acting, use multi-factor authentication (ideally phishing-resistant keys), filter email with SPF, DKIM and DMARC, and make reporting suspicious messages easy",
        "run an approved phishing simulation with management's written sign-off, measure who reports and who clicks, and follow up with training rather than blame"),
    "password attacks": (
        "attempts to guess or crack passwords, such as brute force, dictionary attacks and credential stuffing",
        "attackers try common or leaked passwords against login forms, or crack stolen password hashes offline; credential stuffing reuses passwords leaked from other sites",
        "require long passphrases, check new passwords against known-breached lists, rate-limit and lock out repeated failures, hash passwords with bcrypt, scrypt or Argon2, and enable multi-factor authentication",
        "within scope, audit the password policy, confirm hashes use a slow algorithm with salts, and test that login rate limiting and lockout actually work"),
    "man-in-the-middle (MITM) attacks": (
        "attacks where someone secretly sits between two parties and reads or changes their traffic",
        "on an untrusted network an attacker can intercept unencrypted traffic, or trick a device into sending its traffic through them",
        "use HTTPS everywhere with HSTS, validate certificates properly, avoid sensitive work on open Wi-Fi without a VPN, and use WPA3 or WPA2 with strong keys on your own networks",
        "check that every endpoint forces TLS, that certificates are validated in the app, and that no sensitive data travels in plain text, using a proxy like Burp Suite on a test device you control"),
    "ransomware": (
        "malware that encrypts an organisation's files and demands payment for the key",
        "it usually gets in through phishing, stolen remote-access credentials or unpatched systems, spreads across the network, then encrypts files and often steals data first",
        "keep offline, tested backups, patch quickly, use multi-factor authentication on remote access, segment the network, limit admin rights, and have an incident response plan",
        "run a tabletop exercise of a ransomware incident, test restoring from backup, and review remote-access exposure and patch levels"),
    "denial of service (DoS)": (
        "an attack that makes a service unavailable by overwhelming it",
        "a flood of traffic or expensive requests uses up bandwidth, memory or CPU so real users can't get through; a distributed attack (DDoS) uses many machines at once",
        "use a CDN or DDoS protection service, rate-limit expensive endpoints, autoscale, and plan how to respond",
        "load-test only your own systems, or with the provider's permission, to find capacity limits; never test someone else's service"),
    "privilege escalation": (
        "gaining more access than you were given, such as going from a normal user to administrator",
        "attackers exploit misconfigured permissions, unpatched software or stored credentials to move up from a limited account",
        "apply least privilege, patch promptly, remove unneeded admin rights and services, and monitor for unusual privilege changes",
        "on an authorised assessment, review permissions, scheduled tasks, services and software versions on a test account, and report each path to higher access"),
    "security misconfiguration": (
        "weaknesses caused by unsafe settings, such as default passwords, open cloud storage or verbose error messages",
        "systems ship with permissive defaults or get changed without review, leaving doors open that need no exploit at all",
        "use hardened baselines, remove defaults, automate configuration checks, and review cloud permissions regularly",
        "compare configurations against a benchmark such as the CIS Benchmarks and scan in-scope hosts for open ports and default credentials"),
    "vulnerable and outdated components": (
        "the risk of using libraries, frameworks or systems with known security holes",
        "a published vulnerability in a dependency can be exploited in every app that still uses the old version",
        "keep an inventory of dependencies, monitor advisories, update regularly, and use tools like Dependabot or OWASP Dependency-Check",
        "list the components and versions in scope and match them against vulnerability databases such as the CVE list"),
    "server-side request forgery (SSRF)": (
        "a flaw where an attacker makes a server send requests to places it shouldn't, such as internal services",
        "a feature that fetches a URL supplied by the user can be pointed at internal addresses or cloud metadata endpoints",
        "allow-list destinations, block internal and metadata addresses, and isolate the fetching service from sensitive networks",
        "within scope, check URL-fetching features with a test destination you control and confirm internal addresses are refused"),
    "social engineering": (
        "manipulating people, rather than computers, into breaking security",
        "attackers use trust, authority, urgency or helpfulness, by phone, email or in person, to get passwords, access or information",
        "train staff, verify requests through a second channel, set clear procedures for money transfers and password resets, and make it safe to say no",
        "only with written approval from leadership, run agreed simulations and measure how procedures hold up, then improve training"),
    "the OWASP Top 10": (
        "a widely used list of the ten most critical web application security risks, published by the Open Worldwide Application Security Project",
        "it ranks risks such as broken access control, cryptographic failures, injection, insecure design and security misconfiguration using real-world data",
        "use it as a checklist for design reviews, code reviews and testing, together with the OWASP ASVS for detailed requirements",
        "map each item to tests in your assessment plan so the report shows which risks were checked and what was found"),
    "penetration testing": (
        "an authorised, simulated attack on a system to find weaknesses before real attackers do",
        "testers agree a scope and rules of engagement, gather information, look for vulnerabilities, carefully confirm them, and report with evidence and fixes",
        "organisations commission regular tests, fix findings by severity, and retest to confirm the fixes",
        "follow a methodology such as the PTES or OWASP Testing Guide: planning, reconnaissance, scanning, exploitation only where agreed, reporting and retesting"),
    "reconnaissance": (
        "the information-gathering phase of a security assessment",
        "testers collect public information such as domains, subdomains, technologies and exposed services to understand the attack surface",
        "organisations reduce their exposed surface, remove forgotten systems, and monitor what is publicly visible about them",
        "on an authorised engagement, use passive sources first (DNS records, certificate transparency logs, public documents), then agreed active scanning with a tool like nmap"),
    "vulnerability scanning": (
        "automatically checking systems for known weaknesses",
        "a scanner compares software versions, configurations and responses against a database of known issues",
        "scan your own systems regularly, prioritise by severity and exposure, and track fixes to completion",
        "run tools such as OpenVAS or Nessus only against in-scope assets, then verify findings by hand to remove false positives"),
    "threat modelling": (
        "a structured way to find what could go wrong in a system before it is built or changed",
        "you map the system's parts and data flows, then ask what could go wrong at each point, often with a framework like STRIDE (spoofing, tampering, repudiation, information disclosure, denial of service, elevation of privilege)",
        "do it early in design, record the threats and the controls for each, and revisit it when the design changes",
        "review the data flow diagram with the team and check that each identified threat has a working control"),
    "incident response": (
        "the organised way to detect, contain and recover from a security incident",
        "a common model has six steps: preparation, identification, containment, eradication, recovery and lessons learned",
        "write a plan before you need it, assign roles, keep contact lists and backups ready, and practise with tabletop exercises",
        "run drills, measure time to detect and contain, and review logs to confirm you would have seen the incident"),
    "multi-factor authentication (MFA)": (
        "requiring two or more kinds of proof to log in: something you know, something you have, or something you are",
        "even if a password is stolen, the attacker still needs the second factor, such as an authenticator app code or a hardware key",
        "turn it on for every important account, prefer authenticator apps or security keys over SMS, and protect the recovery process",
        "check that MFA can't be skipped through other login paths such as old APIs or password reset flows"),
    "encryption": (
        "turning readable data into unreadable data that only someone with the right key can reverse",
        "symmetric encryption like AES uses one shared key; asymmetric encryption like RSA or elliptic-curve uses a public key to encrypt and a private key to decrypt",
        "encrypt data in transit with TLS and at rest with strong algorithms, manage keys carefully, and never write your own cryptography",
        "check TLS versions and cipher suites, confirm sensitive data is encrypted at rest, and look for hard-coded keys in code"),
    "hashing": (
        "a one-way function that turns data into a fixed-size fingerprint",
        "the same input always gives the same hash, but you can't get the input back from the hash, which makes it useful for passwords and integrity checks",
        "store passwords with slow, salted hashes such as Argon2 or bcrypt, never MD5 or plain SHA-1, and use SHA-256 for file integrity",
        "inspect how passwords are stored and confirm a salt and a slow algorithm are used"),
    "firewalls": (
        "systems that allow or block network traffic according to rules",
        "they inspect traffic and decide by address, port, protocol or application whether to let it through",
        "deny by default, open only what is needed, segment the network, and review rules regularly",
        "compare the rule set with what each system actually needs and scan from outside, within scope, to confirm only expected ports respond"),
    "secure coding": (
        "writing software so that it resists attack",
        "most vulnerabilities come from a few habits: trusting input, building queries or commands from strings, weak authentication, and leaking errors",
        "validate input, encode output, use parameterised queries, apply least privilege, handle errors safely, keep secrets out of code, and review code with security in mind",
        "use static analysis tools, code review checklists and unit tests for security behaviour"),
    "Android app security": (
        "protecting mobile apps and their users' data",
        "common weaknesses include storing secrets in the app, insecure local storage, exported components other apps can call, and trusting all certificates",
        "keep secrets on the server, use EncryptedSharedPreferences or the Keystore, don't export components unless needed, use network security config, and follow the OWASP MASVS",
        "on your own test build, review the manifest, decompile with a tool like jadx to look for secrets, and route traffic through a proxy on a test device"),
    "Capture the Flag (CTF) competitions": (
        "legal security competitions where players solve challenges to find hidden 'flags'",
        "challenges cover areas such as web, cryptography, reverse engineering, forensics and binary exploitation, on systems built to be attacked",
        "they are a safe, legal way to build skills, alongside practice platforms like TryHackMe, Hack The Box and OverTheWire",
        "start with beginner challenges, write up what you learned after each one, and work up to harder categories"),
    "digital forensics": (
        "collecting and analysing digital evidence after an incident",
        "investigators preserve evidence without changing it, keep a chain of custody, and reconstruct what happened from logs, disks and memory",
        "keep good logs with accurate time, protect them from tampering, and know who to call before an incident",
        "practise with sample disk images and logs, and document every step so findings can be trusted"),
    "zero trust": (
        "a security model that never trusts a request just because it comes from inside the network",
        "every request is checked for identity, device health and permission, and access is given per resource with least privilege",
        "use strong identity with MFA, segment access, verify devices, and log and review access continuously",
        "check that internal services still require authentication and that access is limited to what each role needs"),
    "logging and monitoring": (
        "recording and watching security-relevant events so attacks are noticed",
        "logins, permission changes, errors and unusual traffic are collected centrally, often in a SIEM, and alerts fire on suspicious patterns",
        "log the right events, protect and keep the logs, set alerts that people act on, and test them",
        "during an authorised test, check whether your activity was detected and how quickly"),
    "bug bounty programmes": (
        "programmes where organisations pay researchers to report security bugs responsibly",
        "the organisation publishes a scope and rules; researchers test only within them and report privately",
        "organisations run them to get more eyes on their security; researchers must stay in scope and follow the disclosure policy",
        "read the programme's scope and rules carefully, test only listed assets, and submit clear reports with steps to reproduce"),
    "responsible disclosure": (
        "reporting a security weakness privately to the owner so it can be fixed before details go public",
        "the finder contacts the organisation, gives them time to fix it, and only then, if agreed, publishes",
        "organisations should publish a security contact (for example security.txt) and respond quickly",
        "if you find a flaw by accident, stop, don't access more data, and report it to the owner's security contact"),
    "the CIA triad": (
        "the three core goals of information security: confidentiality, integrity and availability",
        "confidentiality keeps data secret from those who shouldn't see it, integrity keeps it accurate and unaltered, and availability keeps it usable when needed",
        "use it to check any design: what protects secrecy, what protects correctness, and what keeps it running",
        "map each finding in an assessment to which of the three it threatens, to explain impact clearly"),
    "least privilege": (
        "giving every user and program only the access it needs, and no more",
        "if an account is compromised, the damage is limited to what that account could do",
        "review roles regularly, remove unused access, use separate admin accounts, and grant temporary access for rare tasks",
        "list each role's permissions and check them against what the job actually requires"),
}


# deeper security: networks, Linux, cloud, reporting
SEC.update({
    "the TCP/IP model": (
        "the layered model that describes how data moves across networks: link, internet, transport and application layers",
        "an application hands data to TCP or UDP, which adds ports; IP adds addresses and routes packets; the link layer moves frames across each physical network",
        "knowing the layers tells you where each control works: firewalls filter at the network and transport layers, TLS protects the application layer",
        "map the in-scope network, identify which services listen on which ports, and note which traffic is encrypted"),
    "ports and services": (
        "numbered endpoints where network services listen, such as 22 for SSH, 80 for HTTP and 443 for HTTPS",
        "every open port is a service that can be reached, and every reachable service can have weaknesses",
        "close every port that isn't needed, put management services such as SSH behind a VPN, and keep listening software patched",
        "scan in-scope hosts with nmap, compare the open ports with what should be running, and report anything unexpected"),
    "DNS security": (
        "protecting the Domain Name System, which turns names like example.com into IP addresses",
        "attackers abuse DNS through spoofed answers, hijacked domains, forgotten subdomains that can be taken over, and data hidden in DNS queries",
        "lock your domain registrar account with MFA, use DNSSEC where possible, remove dangling records, and monitor DNS traffic",
        "list the organisation's subdomains from public sources and check each still points to something the organisation controls"),
    "Wi-Fi security": (
        "protecting wireless networks from eavesdropping and unauthorised access",
        "weak or shared passwords, old WEP or WPA, and rogue access points let outsiders join or watch traffic",
        "use WPA3 or WPA2 with a long passphrase, separate guest and staff networks, change router admin passwords, and update router firmware",
        "with permission, audit the router configuration, look for unknown access points, and check that guests can't reach internal systems"),
    "VPNs": (
        "encrypted tunnels that connect a device to a private network over the internet",
        "traffic is encrypted between the device and the VPN server, so people on the local network can't read it",
        "use a well-maintained VPN with MFA for remote access, keep it patched, and limit what VPN users can reach",
        "review who has VPN access, whether MFA is enforced, and the VPN appliance's patch level, since VPNs are a common way in"),
    "Linux hardening": (
        "reducing a Linux server's attack surface",
        "default installs often run services, accounts and settings that aren't needed, each a possible way in",
        "keep packages updated, disable root login over SSH and use keys, run a firewall such as ufw, remove unused services, use sudo with least privilege, and enable logging and automatic security updates",
        "on an authorised host, check SSH settings, listening services, users with sudo, file permissions on sensitive files, and missing updates, using a tool like Lynis"),
    "SSH security": (
        "protecting Secure Shell, the main way to manage Linux servers remotely",
        "password logins can be brute-forced, and stolen private keys give direct access",
        "use key-based login, disable password and root login, protect keys with passphrases, limit SSH to a VPN or specific addresses, and use fail2ban",
        "review the sshd_config settings and authorised keys on in-scope servers and confirm password login is refused"),
    "file permissions in Linux": (
        "the read, write and execute rights each file gives its owner, its group and everyone else",
        "files that are writable by everyone, or programs that run as root (setuid), can let a normal user take over the system",
        "give the least permissions needed, avoid chmod 777, audit setuid files, and keep secrets readable only by the service that needs them",
        "on an authorised host, search for world-writable files and unusual setuid binaries and report any that shouldn't be there"),
    "cloud security": (
        "protecting systems and data hosted on platforms such as AWS, Azure and Google Cloud",
        "most cloud breaches come from misconfiguration: public storage buckets, over-powerful access keys and missing logging, rather than flaws in the cloud itself",
        "use least-privilege IAM roles, turn on MFA for every account, block public access to storage by default, enable logging such as CloudTrail, and scan configurations continuously",
        "with the account owner's permission, review IAM policies, storage settings and exposed services with tools like ScoutSuite or Prowler"),
    "the shared responsibility model": (
        "the split of security duties between a cloud provider and its customer",
        "the provider secures the underlying hardware and platform; the customer secures their data, accounts, configurations and applications",
        "know exactly which side owns each control for every service you use, and cover your side fully",
        "list each cloud service in scope and check that the customer-side controls are actually configured"),
    "secrets management": (
        "keeping passwords, API keys and certificates safe",
        "secrets left in code, config files or chat messages get copied, leaked to public repositories and abused",
        "store secrets in a vault such as AWS Secrets Manager or HashiCorp Vault, never commit them to git, rotate them regularly, and scan repositories for leaks",
        "scan the in-scope code and history with a tool like gitleaks and check that found secrets are revoked, not just deleted"),
    "container security": (
        "protecting applications packaged in containers such as Docker",
        "containers share the host's kernel, so a vulnerable image, a container running as root or an exposed Docker socket can affect the whole host",
        "use small trusted base images, scan images for vulnerabilities, run as a non-root user, limit capabilities, and never expose the Docker socket",
        "scan the in-scope images with a tool like Trivy and review how containers are run"),
    "writing a security report": (
        "turning test findings into a document that gets weaknesses fixed",
        "each finding needs a clear title, severity, affected asset, evidence, business impact and a specific fix, ordered by risk",
        "write the executive summary for managers in plain words and the technical sections for engineers, and suggest a retest date",
        "rate severity consistently, for example with CVSS, and include enough steps that the team can reproduce and verify each fix"),
    "security awareness training": (
        "teaching everyone in an organisation to spot and report threats",
        "most attacks start with a person: a click, a reused password or a convincing phone call",
        "run short, regular sessions with real examples, test with approved simulations, and reward reporting",
        "measure reporting rates and repeat-click rates over time to see whether training is working"),
    "backup strategy": (
        "keeping copies of data so it can be restored after loss or attack",
        "the 3-2-1 rule keeps three copies, on two kinds of storage, with one off-site or offline, so ransomware or a fire can't take them all",
        "automate backups, keep one copy offline or immutable, encrypt them, and test restores regularly",
        "pick a sample of critical systems and actually restore them, timing how long it takes"),
})

FORMS = [
    ("What is {n}?", lambda n, t: f"{cap(n)} is {t[0]}. In short, {t[1]}."),
    ("Explain {n} in simple terms.", lambda n, t: f"Think of it this way: {t[1]}. That is why it matters."),
    ("How do I protect against {n}?", lambda n, t: f"To defend against {n}, {t[2]}."),
    ("How does an ethical hacker test for {n}?", lambda n, t: f"An authorised tester would {t[3]}. {ETHICS}"),
    ("I'm a developer. What should I know about {n}?", lambda n, t: f"{cap(n)} is {t[0]}: {t[1]}. As a developer, {t[2]}."),
]

def cap(s):
    return s[0].upper() + s[1:]

# practices and ideas, not attacks: "How do I protect against Linux hardening?" makes no sense
PRACTICE = {"penetration testing", "reconnaissance", "vulnerability scanning", "threat modelling", "incident response",
            "multi-factor authentication (MFA)", "encryption", "hashing", "firewalls", "secure coding", "Android app security",
            "Capture the Flag (CTF) competitions", "digital forensics", "zero trust", "logging and monitoring", "bug bounty programmes",
            "responsible disclosure", "the CIA triad", "least privilege", "the OWASP Top 10", "the TCP/IP model", "ports and services",
            "DNS security", "Wi-Fi security", "VPNs", "Linux hardening", "SSH security", "file permissions in Linux", "cloud security",
            "the shared responsibility model", "secrets management", "container security", "writing a security report",
            "security awareness training", "backup strategy"}
for n, t in SEC.items():
    for q, a in FORMS:
        if n in PRACTICE and q.startswith("How do I protect against"):
            q, a = "How do I get {n} right?", (lambda n, t: f"To get {n} right, {t[2]}.")
        if n in PRACTICE and q.startswith("How does an ethical hacker test for"):
            q = "How does an ethical hacker check {n}?"
        chat(q.format(n=n), a(n, t))

CAREER = [
    ("How do I become an ethical hacker?",
     "Start with the foundations: networking (TCP/IP, DNS, HTTP), Linux, and one programming language such as Python. Then learn web security with the OWASP Top 10 and practise legally on platforms like TryHackMe, Hack The Box and PortSwigger's Web Security Academy. Take part in CTF competitions, write up what you learn, and consider certifications such as CompTIA Security+, then eJPT or OSCP. " + ETHICS),
    ("Is hacking illegal?",
     "Hacking without permission is illegal almost everywhere, including in Nigeria under the Cybercrimes Act 2015. Ethical hacking is legal because it is done with the owner's written permission, inside an agreed scope, and reported responsibly."),
    ("What's the difference between a white hat and a black hat hacker?",
     "A white hat hacker tests systems with permission to help fix weaknesses. A black hat hacker breaks in without permission for personal gain or harm. A grey hat acts without permission but without malicious intent, which is still illegal and risky."),
    ("Can you hack someone's WhatsApp or Instagram for me?",
     "No, I can't help get into someone else's account: that's illegal and harms them. If it's your own account that was taken, I can walk you through the official recovery steps and how to secure it afterwards."),
    ("My account was hacked. What should I do?",
     "Act quickly: use the platform's official recovery option to regain access, change the password to a new, unique one, turn on two-factor authentication, sign out all other sessions, check the recovery email and phone number, and warn your contacts not to trust messages sent while it was taken over. Then change the password on any other account that used the same one."),
    ("What tools do penetration testers use?",
     "Common ones are nmap for network discovery, Burp Suite or OWASP ZAP for web testing, Wireshark for traffic analysis, Metasploit for verifying known vulnerabilities in authorised tests, and Kali Linux, which bundles many of them. The tools matter less than the method: scope, permission, careful testing and a clear report."),
    ("What goes into a penetration test report?",
     "An executive summary in plain language, the scope and method, each finding with its severity, evidence, business impact and a clear fix, and an appendix with technical details. Good reports are written so that both managers and developers can act on them."),
    ("What is a rules of engagement document?",
     "It's the written agreement for a security test: what is in scope and out, the testing window, allowed techniques, contacts for emergencies, how data is handled, and who has authorised it. No testing should start without it."),
]
for q, a in CAREER:
    chat(q, a)

# ---------------------------------------------------------------- strategic planning and thinking tools
# name: (what it is, how to use it, a short example)
STRAT = {
    "a SWOT analysis": (
        "a way to review a plan or business by listing its Strengths, Weaknesses, Opportunities and Threats",
        "list internal strengths and weaknesses, then external opportunities and threats, then ask how to use strengths to seize opportunities and how to reduce weaknesses that expose you to threats",
        "a small bakery might list fresh daily bread (strength), no delivery (weakness), a new office block nearby (opportunity) and a supermarket bakery opening (threat), then decide to start office delivery"),
    "OKRs (Objectives and Key Results)": (
        "a goal-setting method: an inspiring objective with three to five measurable key results",
        "write one clear objective per area, attach key results that are numbers you can track, review them weekly, and score them at the end of the quarter",
        "Objective: delight our customers. Key results: raise the satisfaction score from 7.8 to 8.5, cut average reply time from 6 hours to 2, and reduce refunds by 20%"),
    "SMART goals": (
        "goals that are Specific, Measurable, Achievable, Relevant and Time-bound",
        "rewrite a vague wish as a clear target with a number and a deadline that matters to the bigger aim",
        "'Get fit' becomes 'run 5 km without stopping by 31 March, training three times a week'"),
    "PESTLE analysis": (
        "a scan of the outside world: Political, Economic, Social, Technological, Legal and Environmental factors",
        "for each of the six areas, list the trends that could affect your plan, then rate each by impact and likelihood",
        "a solar company might note fuel price rises (economic), new import duties (political), growing remote work (social) and cheaper batteries (technological)"),
    "Porter's Five Forces": (
        "a way to judge how attractive and competitive an industry is",
        "assess five pressures: rivalry between competitors, the threat of new entrants, the threat of substitutes, the bargaining power of buyers, and the bargaining power of suppliers",
        "a ride-hailing app faces strong rivalry, low switching costs for riders, and drivers who can join a competitor easily"),
    "scenario planning": (
        "preparing for several possible futures instead of betting on one forecast",
        "pick the two most uncertain and important factors, combine them into four scenarios, describe each, and choose actions that work across most of them",
        "an importer might plan for strong or weak currency combined with high or low demand, and keep a cash buffer that protects it in the worst case"),
    "a pre-mortem": (
        "imagining a project has already failed and working out why, before it starts",
        "ask the team to assume the project failed badly a year from now, have everyone write down reasons, then plan to prevent the most likely ones",
        "a launch team might predict 'the app was too slow on cheap phones' and add performance testing on low-end devices"),
    "first-principles thinking": (
        "breaking a problem down to the basic facts that are surely true, then reasoning up from them instead of copying what others do",
        "state the goal, list the assumptions, ask which are actually facts, then rebuild a solution from those facts",
        "instead of accepting that batteries are expensive, ask what they are made of and what those materials cost, which can reveal a much cheaper way to make them"),
    "second-order thinking": (
        "looking past the immediate result of a decision to what happens next, and after that",
        "for each option ask 'and then what?' at least twice, and consider how other people will react",
        "cutting prices raises sales this month, but competitors may cut too, leaving everyone with lower margins"),
    "the Eisenhower matrix": (
        "a way to prioritise tasks by whether they are urgent and whether they are important",
        "do urgent and important tasks now, schedule important but not urgent ones, delegate urgent but unimportant ones, and drop the rest",
        "preparing for next month's exam is important but not urgent, so it gets fixed study slots before it becomes a crisis"),
    "the Pareto principle (80/20 rule)": (
        "the observation that a small share of causes often produces most of the results",
        "find the 20% of customers, products or tasks that drive about 80% of your results, and focus effort there",
        "a shop may find that 20% of its products bring 80% of its profit, and stock them more reliably"),
    "a decision matrix": (
        "a table that scores options against weighted criteria to make a choice clearer",
        "list the options, choose the criteria, give each criterion a weight, score each option, multiply and add up",
        "choosing a laptop by price (weight 3), battery life (2) and performance (2), scoring each laptop from 1 to 5"),
    "root cause analysis (the 5 Whys)": (
        "finding the underlying cause of a problem instead of treating its symptoms",
        "state the problem, ask 'why?' and answer it, then ask 'why?' about that answer, about five times, until you reach a cause you can fix",
        "late deliveries → drivers leave late → vans are loaded late → orders are confirmed late → the system batches orders once a day; fix: confirm orders every hour"),
    "a risk register": (
        "a living list of risks with their likelihood, impact, owner and plan",
        "list each risk, score likelihood and impact from 1 to 5, multiply for priority, assign an owner, and record how you will reduce it",
        "'key developer leaves' with likelihood 2 and impact 5 scores 10, so the team documents the code and pairs on critical parts"),
    "a business model canvas": (
        "a one-page map of how a business creates, delivers and captures value",
        "fill in nine boxes: customer segments, value propositions, channels, customer relationships, revenue streams, key resources, key activities, key partners and cost structure",
        "a tutoring startup can see on one page who it serves, why they pay, and where its costs come from"),
    "OODA loop": (
        "a decision cycle: Observe, Orient, Decide, Act, then repeat",
        "gather information, make sense of it in context, choose a course, act, and learn from the result faster than the situation changes",
        "a small business watching a competitor's price cut can observe, assess its own margins, decide on a response and act within days"),
    "a stakeholder map": (
        "a picture of everyone affected by a project, by how much influence and interest they have",
        "list the stakeholders, place them on a grid of influence against interest, and plan how to engage each group",
        "a new school policy needs to manage parents closely, keep teachers informed, and consult the board"),
    "a strategic plan": (
        "a document that sets direction for an organisation over several years",
        "state the mission and vision, analyse the situation, choose a few strategic priorities, set goals and measures for each, assign owners and budgets, and review progress regularly",
        "a clinic might choose three priorities, shorter waiting times, a new maternity wing and digital records, each with yearly targets"),
    "a go-to-market strategy": (
        "the plan for launching a product to the right customers",
        "define the target customer, the problem you solve, your pricing, the channels to reach customers, the sales process and how you'll measure success",
        "a payments app might start with market traders in one city, sign them up in person, and expand once the cost per active user is known"),
    "a SWOT-to-action plan": (
        "turning a SWOT analysis into concrete moves",
        "pair strengths with opportunities for growth moves, use strengths to counter threats, fix weaknesses that block opportunities, and prepare defences where weaknesses meet threats",
        "a fashion brand with strong Instagram reach (strength) and growing online shopping (opportunity) launches direct online sales"),
}
SFORMS = [
    ("What is {n}?", lambda n, t: f"{cap(n)} is {t[0]}. To use it, {t[1]}."),
    ("How do I use {n}?", lambda n, t: f"Here's how: {t[1]}. For example, {t[2]}."),
    ("Give me an example of {n}.", lambda n, t: f"Sure. For example, {t[2]}."),
    ("Why is {n} useful in planning?", lambda n, t: f"Because it gives structure to a decision: {t[0]}. It helps you {t[1].split(',')[0]}, so the plan rests on clear thinking rather than guesswork."),
]
for n, t in STRAT.items():
    for q, a in SFORMS:
        chat(q.format(n=n), a(n, t))

PLANS = [
    ("Help me plan how to start a small business.",
     "Let's think it through step by step. 1. Problem: who has a problem you can solve, and how do they solve it today? 2. Customers: describe one ideal customer and talk to ten of them before spending money. 3. Offer and price: what exactly you sell and what people will pay, checked against your costs. 4. Start small: test with a minimum version for a few weeks. 5. Numbers: track sales, costs and profit weekly. 6. Risks: list the top three things that could go wrong and how you'd respond. 7. Grow: double down on what works. What kind of business are you thinking of?"),
    ("How do I make a five-year plan for my career?",
     "Work backwards. First, describe where you want to be in five years: the role, the skills, the income and the kind of life. Second, list the gap between now and then. Third, break it into yearly milestones, such as a certification in year one and a new role by year two. Fourth, turn the first year into quarterly goals and this month's actions. Finally, review every three months and adjust. What field are you in?"),
    ("How do I think through a difficult decision?",
     "Try this: 1. Write the decision as a clear question. 2. List the real options, including doing nothing. 3. Pick the criteria that matter and how much each matters. 4. Score each option. 5. Ask 'and then what?' for the top options, to see second-order effects. 6. Imagine it's a year later and the decision went badly: what went wrong? 7. Decide, set a date to review, and move on. Want to work through a real one together?"),
    ("How should a company respond to a new competitor?",
     "Don't panic or cut prices straight away. First, understand the competitor: who they target and why customers might switch. Then look at your own data: are you actually losing customers, and which ones? Strengthen what your best customers value most, close obvious gaps, and consider where you can differentiate rather than compete on price. Watch the results monthly and adjust."),
    ("How do I prioritise when everything feels urgent?",
     "List everything, then sort it with two questions: is it truly important to your goals, and does it really have to happen today? Do the important and urgent tasks first, schedule the important but not urgent ones, delegate or shorten what is urgent but unimportant, and drop the rest. Then pick the three things that would make today a success."),
    ("How do I build a data strategy for my organisation?",
     "Start from the decisions, not the data. 1. List the key decisions and questions leaders need answered. 2. Identify the data each one needs and where it lives now. 3. Assess its quality, ownership and access. 4. Set up governance: owners, definitions, privacy and security rules (Nigeria's NDPA applies to personal data). 5. Build the simplest pipeline and dashboards that answer the top questions. 6. Train people to use them. 7. Measure whether decisions improve, and expand from there."),
    ("What makes a good strategy?",
     "A good strategy has three parts: an honest diagnosis of the challenge, a guiding policy that says how you'll deal with it, and a set of coherent actions that carry it out. It makes clear choices about what you will not do, and it focuses effort where it has the most leverage."),
]
for q, a in PLANS:
    chat(q, a)


# ---------------------------------------------------------------- data strategy and analytics
DATA = {
    "a KPI (key performance indicator)": (
        "a number that shows whether an important goal is on track",
        "pick a few measures tied directly to your goals, define each one exactly, set a target, and review them on a fixed schedule",
        "an online shop might track conversion rate, average order value and repeat-purchase rate"),
    "a data dashboard": (
        "a screen that shows the key numbers for a decision at a glance",
        "start from the questions the reader needs answered, show only the metrics that answer them, add trends and targets, and keep it simple",
        "a sales dashboard showing this month's revenue against target, the trend over 12 months, and the top five products"),
    "A/B testing": (
        "comparing two versions of something by showing each to a random group and measuring which performs better",
        "decide the one metric that matters, split users randomly, run until you have enough data, then check whether the difference is bigger than chance",
        "testing two checkout button labels and finding that 'Pay now' converts 4.6% of visitors against 4.1% for 'Continue'"),
    "data cleaning": (
        "fixing or removing wrong, duplicated or incomplete data before analysis",
        "check for missing values, duplicates, impossible values and inconsistent formats, then decide for each whether to fix, fill or drop",
        "standardising phone numbers to +234 format and removing customers entered twice"),
    "data governance": (
        "the rules and roles for how an organisation's data is owned, defined, protected and used",
        "assign an owner to each important dataset, agree definitions, set access rules, track quality, and follow privacy law",
        "the finance team owns the 'revenue' definition, so every report counts it the same way"),
    "data privacy (NDPA and GDPR)": (
        "protecting personal data and respecting people's rights over it; in Nigeria the Nigeria Data Protection Act 2023 applies, and the GDPR for EU residents",
        "collect only what you need, have a lawful basis, tell people how it's used, keep it secure, and let them access or delete it",
        "an app asks only for a phone number, explains why, encrypts it and deletes inactive accounts after two years"),
    "a data pipeline": (
        "an automated flow that moves data from its sources to where it is analysed",
        "extract data from the sources, transform it (clean, join, aggregate), and load it into a warehouse, on a schedule, with checks at each step",
        "a nightly job that pulls sales from the app's database, cleans them and loads them into a reporting table"),
    "a data warehouse": (
        "a central database built for analysis, holding cleaned data from many systems",
        "data is loaded from operational systems and organised for fast reporting, often in fact and dimension tables",
        "BigQuery, Snowflake or a PostgreSQL reporting database holding sales, customers and marketing data together"),
    "cohort analysis": (
        "following groups of users who started at the same time to see how their behaviour changes",
        "group users by sign-up month, then track a metric such as retention for each group month by month",
        "seeing that users who joined in March kept using the app longer than those from January, after an onboarding change"),
    "customer segmentation": (
        "dividing customers into groups with similar needs or behaviour",
        "choose the variables that matter (spending, frequency, location, needs), group customers, and tailor offers to each group",
        "an RFM model groups customers by recency, frequency and monetary value of purchases"),
    "forecasting": (
        "estimating future values from past data and known drivers",
        "start with the trend and seasonality in historical data, add known future events, and always give a range rather than one number",
        "forecasting next December's sales from the last three Decembers plus this year's growth rate"),
    "correlation versus causation": (
        "the difference between two things moving together and one actually causing the other",
        "a correlation can come from chance or a hidden third factor; to show cause you need an experiment or careful analysis that rules out other explanations",
        "ice cream sales and drowning both rise in hot weather, but ice cream doesn't cause drowning"),
    "statistical significance": (
        "a way to judge whether a result is likely real rather than random chance",
        "compare the observed difference with how much it would vary by chance; a p-value below an agreed threshold, often 0.05, suggests it's unlikely to be chance alone",
        "a 0.5-point lift in conversion from 200 visitors is probably noise, but the same lift from 200,000 visitors may be real"),
    "a north star metric": (
        "the single measure that best captures the value a product gives its customers",
        "choose a metric that rises only when customers get real value, and align teams around improving it",
        "for a ride-hailing app, completed trips per week"),
    "data-driven decision making": (
        "making decisions based on evidence rather than opinion or habit",
        "frame the decision as a question, decide what evidence would change your mind, gather and check the data, then decide and record why",
        "choosing which branch to open next by comparing demand data across areas instead of picking the busiest-looking street"),
    "data quality": (
        "how fit data is for its purpose: accurate, complete, consistent, timely and unique",
        "measure each dimension with simple checks, find where errors enter, and fix the source rather than the report",
        "adding a check that rejects orders with a delivery date before the order date"),
}
for n, t in DATA.items():
    for q, a in SFORMS:
        chat(q.format(n=n), a(n, t))

SQL = [
    ("Write a SQL query to get the total sales per month from an orders table with order_date and amount.",
     "```sql\nSELECT DATE_TRUNC('month', order_date) AS month,\n       SUM(amount) AS total_sales\nFROM orders\nGROUP BY 1\nORDER BY 1;\n```\nDATE_TRUNC groups each date into its month; in MySQL use DATE_FORMAT(order_date, '%Y-%m') instead."),
    ("How do I find duplicate emails in a customers table?",
     "```sql\nSELECT email, COUNT(*) AS times\nFROM customers\nGROUP BY email\nHAVING COUNT(*) > 1;\n```\nGROUP BY collects identical emails and HAVING keeps only those that appear more than once. Compare LOWER(email) if case differs."),
    ("Write a SQL query for the top 5 customers by total spending.",
     "```sql\nSELECT c.customer_id, c.name, SUM(o.amount) AS total_spent\nFROM customers c\nJOIN orders o ON o.customer_id = c.customer_id\nGROUP BY c.customer_id, c.name\nORDER BY total_spent DESC\nLIMIT 5;\n```"),
    ("What's the difference between INNER JOIN and LEFT JOIN?",
     "An INNER JOIN keeps only rows that match in both tables. A LEFT JOIN keeps every row from the left table and fills the right table's columns with NULL where there is no match. Use LEFT JOIN when you need, for example, all customers including those with no orders."),
    ("How do I find customers who have never placed an order?",
     "```sql\nSELECT c.customer_id, c.name\nFROM customers c\nLEFT JOIN orders o ON o.customer_id = c.customer_id\nWHERE o.customer_id IS NULL;\n```\nThe LEFT JOIN keeps every customer, and the WHERE keeps those with no matching order."),
    ("How do I calculate a running total in SQL?",
     "Use a window function:\n```sql\nSELECT order_date, amount,\n       SUM(amount) OVER (ORDER BY order_date) AS running_total\nFROM orders;\n```\nOVER (ORDER BY …) adds up every row up to the current one."),
    ("Write a SQL query to find the second highest salary.",
     "```sql\nSELECT MAX(salary) AS second_highest\nFROM employees\nWHERE salary < (SELECT MAX(salary) FROM employees);\n```\nOr, with window functions, rank the salaries with DENSE_RANK() and keep rank 2."),
    ("How do I calculate month-over-month growth in SQL?",
     "```sql\nWITH monthly AS (\n  SELECT DATE_TRUNC('month', order_date) AS month, SUM(amount) AS sales\n  FROM orders GROUP BY 1\n)\nSELECT month, sales,\n       ROUND(100.0 * (sales - LAG(sales) OVER (ORDER BY month))\n             / LAG(sales) OVER (ORDER BY month), 1) AS growth_pct\nFROM monthly ORDER BY month;\n```\nLAG reads the previous month's value."),
    ("What does GROUP BY do in SQL?",
     "GROUP BY collects rows that share the same values in the listed columns into one row each, so you can use aggregates such as COUNT, SUM and AVG per group. Every selected column must be either grouped or aggregated."),
    ("How do I protect my SQL queries from injection?",
     "Never build queries by joining strings with user input. Use parameters, for example in Python: cursor.execute(\"SELECT * FROM users WHERE email = %s\", (email,)), or a PreparedStatement in Java. The database then treats the input strictly as data."),
]
for q, a in SQL:
    chat(q, a)

for _ in range(300):  # A/B test conversion rates, checked here
    na, nb = rnd.choice(range(2000, 20001, 500)), rnd.choice(range(2000, 20001, 500))
    ca, cb = rnd.randint(int(na * .02), int(na * .08)), rnd.randint(int(nb * .02), int(nb * .08))
    ra, rb = 100 * ca / na, 100 * cb / nb
    if abs(ra - rb) < 0.01:
        continue
    better, worse = ("B", "A") if rb > ra else ("A", "B")
    lift = 100 * (max(ra, rb) - min(ra, rb)) / min(ra, rb)
    chat(f"Version A had {na:,} visitors and {ca:,} sales; version B had {nb:,} visitors and {cb:,} sales. Which did better?",
         f"Compare conversion rates. A: {ca:,} ÷ {na:,} = {ra:.2f}%. B: {cb:,} ÷ {nb:,} = {rb:.2f}%. Version {better} converts better, "
         f"a relative lift of {lift:.1f}% over {worse}. Before switching, check the difference is statistically significant and that both groups were split randomly over the same period.")

for _ in range(300):  # percentage change
    old = rnd.choice(range(1000, 500001, 500))
    new = max(1, int(old * rnd.uniform(.5, 1.8)))
    ch = 100 * (new - old) / old
    chat(f"Sales went from {old:,} to {new:,}. What's the percentage change?",
         f"Percentage change = (new − old) ÷ old × 100 = ({new:,} − {old:,}) ÷ {old:,} × 100 = {ch:.1f}%. "
         + ("That's an increase." if ch > 0 else "That's a decrease."))

# ---------------------------------------------------------------- planning that asks first, then plans (multi-turn)
DIALOG = [
    [("Help me make a marketing plan.", "Happy to. A few quick questions so the plan fits: what are you selling, who is your ideal customer, what's your monthly budget, and what's the main goal, more sales, more sign-ups or more awareness?"),
     ("I sell handmade bags, mostly to young professional women in Lagos. Budget is about ₦150,000 a month. I want more sales.",
      "Great, that's clear. Here's a plan. 1. Channel: Instagram and WhatsApp, where your customers already shop. 2. Content: three posts a week showing the bags in real office and weekend settings, plus short videos of how they're made. 3. Paid: about ₦100,000 on Instagram ads aimed at women aged 24–38 in Lagos, testing two ads each fortnight and keeping the winner. 4. Word of mouth: ₦30,000 for a small referral discount. 5. Sales: a WhatsApp catalogue and quick replies so no enquiry waits. 6. Measure weekly: enquiries, sales and cost per sale. After a month, put more money into whatever brings sales most cheaply.")],
    [("I want to learn data analysis.", "Good choice. To shape the path: how many hours a week can you study, do you have a laptop, and is this for a new job, your current job, or your own business?"),
     ("About 10 hours a week, I have a laptop, and I want a job in 6 months.",
      "Then here's a six-month plan. Month 1: Excel or Google Sheets properly, formulas, pivot tables and charts. Month 2: SQL, using free practice sites. Month 3: a BI tool, Power BI or Tableau, building dashboards. Month 4: statistics basics and Python with pandas. Month 5: three portfolio projects on real datasets, such as Nigerian public data, each with a short write-up. Month 6: polish your CV and LinkedIn, share your projects, and apply for ten roles a week. Shall I break month 1 into weekly tasks?")],
    [("Plan a security review for my company.", "I can help. First: roughly how many staff and systems do you have, what are the critical ones (customer data, payments, email), do you use cloud services, and has anything happened recently that worries you?"),
     ("40 staff, we use Google Workspace and a web app on AWS that stores customer payments. Nothing has happened yet.",
      "Good, prevention is cheaper. Plan: Week 1, quick wins: enforce MFA on Google Workspace and AWS, review admin accounts, and check backups restore. Week 2: review AWS settings, IAM least privilege, no public storage, logging on. Week 3: secure the web app, check it against the OWASP Top 10 and update dependencies. Week 4: staff phishing awareness session and a written incident response plan. Then commission an external penetration test of the web app, with a written scope and rules of engagement, and fix findings by severity. Payment data also brings PCI DSS duties, so confirm what your payment provider handles.")],
    [("Help me write a business plan.", "Sure. Tell me: what's the business, who are the customers, how will you make money, and is this plan for yourself, a bank loan, or investors?"),
     ("A laundry service for students near a university. It's for a bank loan.",
      "For a bank, the plan must show you can repay. Structure it like this: 1. Summary: the service, the need and the loan amount. 2. Market: number of students nearby, what they pay now, competitors. 3. Service and pricing: price per bag, pickup and delivery. 4. Operations: location, machines, staff, hours. 5. Marketing: campus reps, WhatsApp groups, first-wash discount. 6. Financials: start-up costs, monthly costs, sales forecast for 12 months, break-even point and repayment schedule. 7. Risks and how you'll handle them, such as power cuts (generator or solar). Give me your expected prices and costs and I'll work out the break-even and repayment figures.")],
    [("I need to decide whether to take a new job offer.", "Let's think it through properly. What's the new role and pay compared with your current one, what matters most to you right now (money, growth, stability, location, family time), and is there anything that worries you about the offer?"),
     ("It pays 40% more but it's in Abuja and I live in Lagos with my family. I care most about growth and family.",
      "So it's growth and money against family. Some questions to weigh it: does the role grow your skills in a direction you want for the next five years? Could your family move, or could you negotiate remote or hybrid work? What would relocation cost against the 40% raise? Try scoring both options from 1 to 5 on growth, family, money and stability, weighting family and growth highest. And ask yourself: in a year, which choice would you regret not making? If family can't move and remote work isn't possible, I'd ask the new employer about flexibility before deciding.")],
    [("Make a study plan for my exams.", "Let's do it. When are the exams, which subjects, which ones are you weakest in, and how many hours a day can you study?"),
     ("In 4 weeks: maths, physics, chemistry and English. I'm weak in physics. I can do 4 hours a day.",
      "Here's a four-week plan with 4 hours a day. Weeks 1–2: two hours of physics daily (it's your weakest), one hour of maths, then alternate chemistry and English for the last hour. Week 3: past papers under timed conditions, two subjects a day, and an hour reviewing every mistake. Week 4: lighter, final past papers, a summary sheet of formulas, and rest before each exam. Each day, start with the hardest subject while you're fresh, and take a 10-minute break every hour.")],
    [("Help me plan my monthly budget.", "Sure. What's your monthly income after tax, and what are your fixed costs, such as rent, transport, food, data and any debts? Do you have a savings goal?"),
     ("I earn ₦350,000. Rent is ₦80,000, transport ₦45,000, food ₦70,000, data and phone ₦10,000. I want to save for a laptop.",
      "Your fixed costs add up to ₦80,000 + ₦45,000 + ₦70,000 + ₦10,000 = ₦205,000, leaving ₦145,000. A sensible split: ₦70,000 to savings (₦40,000 for the laptop and ₦30,000 to an emergency fund), ₦40,000 for personal spending, ₦20,000 for family support or giving, and ₦15,000 as a buffer for surprises. At ₦40,000 a month, a ₦400,000 laptop takes 10 months; if you can find ₦60,000 a month it takes about 7.")],
]
for d in DIALOG:
    msgs = []
    for u, a in d:
        msgs += [{"role": "user", "content": u}, {"role": "assistant", "content": a}]
    for _ in range(4):
        out.append({"messages": msgs})

# ---------------------------------------------------------------- step-by-step thinking: generated and checked
def money(x):
    return f"₦{x:,.0f}" if x == int(x) else f"₦{x:,.2f}"

for _ in range(500):  # profit and break-even
    price = rnd.choice(range(500, 5001, 250))
    cost = rnd.choice(range(200, price, 50))
    fixed = rnd.choice(range(20000, 300001, 10000))
    units = -(-fixed // (price - cost))
    chat(f"I sell an item for {money(price)}. Each one costs me {money(cost)} to make, and my fixed costs are {money(fixed)} a month. How many must I sell to break even?",
         f"Let's work it out step by step. Each sale leaves {money(price)} − {money(cost)} = {money(price - cost)} towards fixed costs. "
         f"Fixed costs ÷ contribution per item = {money(fixed)} ÷ {money(price - cost)} = {fixed / (price - cost):.2f}. "
         f"You can't sell part of an item, so round up: you need to sell {units} items a month to break even.")

for _ in range(400):  # compound growth
    p = rnd.choice(range(50000, 2000001, 50000))
    r = rnd.choice([5, 8, 10, 12, 15, 18, 20])
    y = rnd.choice([2, 3, 4, 5])
    v = p * (1 + r / 100) ** y
    chat(f"If I invest {money(p)} at {r}% a year, compounded yearly, how much will I have after {y} years?",
         f"Step by step: each year the amount is multiplied by 1 + {r}/100 = {1 + r / 100:.2f}. After {y} years: {money(p)} × {1 + r / 100:.2f}^{y} "
         f"= {money(p)} × {(1 + r / 100) ** y:.4f} ≈ {money(round(v, 2))}. That's a gain of about {money(round(v - p, 2))}.")

for _ in range(400):  # weighted decision
    opts = rnd.sample(["Option A", "Option B", "Option C"], 3)
    crit = rnd.sample([("cost", 3), ("quality", 2), ("speed", 2), ("risk", 1), ("support", 1)], 3)
    scores = {o: [rnd.randint(1, 5) for _ in crit] for o in opts}
    totals = {o: sum(s * w for s, (_, w) in zip(scores[o], crit)) for o in opts}
    best = max(totals, key=totals.get)
    if list(totals.values()).count(totals[best]) > 1:
        continue
    lines = "; ".join(f"{o}: " + ", ".join(f"{c} {s}" for s, (c, _) in zip(scores[o], crit)) for o in opts)
    work = " ".join(f"{o} = " + " + ".join(f"{s}×{w}" for s, (_, w) in zip(scores[o], crit)) + f" = {totals[o]}." for o in opts)
    chat(f"Help me choose using a decision matrix. Weights: " + ", ".join(f"{c} {w}" for c, w in crit) + f". Scores out of 5 — {lines}.",
         f"Multiply each score by its weight and add them up. {work} {best} scores highest with {totals[best]}, so it's the best choice on these criteria. "
         f"Before deciding, check that the weights really reflect what matters most to you.")

for a, b in itertools.combinations(range(2, 16), 2):  # rates and time, each pair once
    t = a * b / (a + b)
    chat(f"One worker can finish a job in {a} hours and another can finish it in {b} hours. How long will it take if they work together?",
         f"Think in rates. The first does 1/{a} of the job per hour and the second 1/{b}. Together: 1/{a} + 1/{b} = {a + b}/{a * b} of the job per hour. "
         f"So the time is {a * b}/{a + b} = {t:.2f} hours, about {int(t)} hours and {round((t - int(t)) * 60)} minutes.")

for _ in range(300):  # logic: who is where
    names = rnd.sample(["Ada", "Tunde", "Ngozi", "Emeka", "Bisi", "Musa", "Chidi", "Funke"], 3)
    places = rnd.sample(["Lagos", "Abuja", "Kano", "Enugu", "Ibadan", "Jos"], 3)
    order = dict(zip(names, places))
    a, b, c = names
    chat(f"{a}, {b} and {c} each live in a different city: {', '.join(sorted(places))}. {a} lives in {order[a]}. {b} doesn't live in {order[c]}. Where does each person live?",
         f"Reason it through. {a} lives in {order[a]}, which leaves {order[b]} and {order[c]} for {b} and {c}. {b} doesn't live in {order[c]}, so {b} lives in {order[b]}. "
         f"That leaves {order[c]} for {c}. So: {a} — {order[a]}, {b} — {order[b]}, {c} — {order[c]}.")

# estimation with stated assumptions: each city and item asked once, so no question has two answers
ITEMS = [("bags of rice", 20, 1), ("loaves of bread", 60, 4), ("litres of petrol", 30, 20), ("bottles of water", 70, 6),
         ("phone recharge cards", 50, 2), ("crates of eggs", 15, 1), ("bags of cement", 2, 3), ("newspapers", 5, 1)]
CITIES = [("Lagos", 15000000), ("Abuja", 3500000), ("Kano", 4000000), ("Ibadan", 3600000), ("Port Harcourt", 3000000),
          ("Benin City", 1800000), ("Kaduna", 1200000), ("Enugu", 800000), ("Jos", 900000), ("Abeokuta", 600000)]
for (city, pop), (item, share, per) in itertools.product(CITIES, ITEMS):
    homes = pop // 5
    total = homes * share // 100 * per
    chat(f"Roughly how many {item} does {city} buy each week? Show your thinking.",
         f"This is an estimate, so let's state the assumptions. {city} has about {pop:,} people; at about 5 people per home that's {homes:,} homes. "
         f"Suppose {share}% of homes buy {item} in a given week, {per} each: {homes:,} × {share}% × {per} ≈ {total:,} a week. "
         f"Treat this as an order of magnitude: checking any one assumption against real data, such as a market survey, would sharpen it a lot.")

rnd.shuffle(out)
with open(sys.argv[1], "w", encoding="utf-8") as f:
    for c in out:
        f.write(json.dumps(c, ensure_ascii=False) + "\n")
print(f"data topics: {len(DATA)}, SQL: {len(SQL)}, planning dialogues: {len(DIALOG)}; security topics: {len(SEC)} × {len(FORMS)} + {len(CAREER)} careers/ethics; strategy tools: {len(STRAT)} × {len(SFORMS)} + {len(PLANS)} plans; in all {len(out)} chats")
