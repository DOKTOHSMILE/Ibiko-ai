# IBL — Ibiko Brain Language

IBL is a small language for writing down how to solve a task. A program is compiled to compact bytecode, then run on a
lightweight virtual machine. Every instruction calls an **existing** Ibiko capability, and each capability is
registered by a fixed name and permission level. IBL does not replace Java:
- Activities, storage, networking and the cognitive algorithms stay in Java.
- JNI and llama.cpp stay in C/C++.
- IBL only orchestrates.

It sits apart from the rest of Ibiko's stack:
- `.ibk` stores knowledge.
- Model weights stay in GGUF.
- A model may *propose* an IBL program, but the VM checks it, limits it and gates it before anything runs.

Code: `app/src/main/java/ai/ibiko/ibiko1/ibl/`
- `Ibl.java`: compiler, bytecode and VM.
- `Capabilities.java`: the standard capabilities and the `Brain` interface.

The brain hook is `Ibiko1.iblBrain()`, and the chat command is `Ibiko1.runIbl`. The shipped programs are in
`app/src/main/assets/ibl/` (`percentage`, `definition` and `router`).

## Pipeline

```
IBL source → compile (lines, clauses, blocks checked) → Program (instructions with jump targets)
           → bytecode ("IBL1" + instructions; read back with checks) → VM → capability registry → Ibiko's own code
```

## Syntax (v1)

```ibl
PROGRAM CalculatePercentage
    INPUT user_question
    UNDERSTAND user_question INTO task
    EXTRACT task.percentage INTO percentage
    EXTRACT task.base_value INTO base_value
    EXECUTE MATH.PERCENTAGE
        WITH percentage, base_value
        INTO result
    VERIFY result USING MATH.RECALCULATE
    IF result.verified == TRUE
        GENERATE EXPLANATION USING percentage, base_value, result INTO explanation
        ANSWER result WITH explanation
    ELSE
        CALL MODEL FOR "Explain and solve percentage calculation" INTO reply
        ANSWER reply
    END
END PROGRAM
```

- One statement per line. An indented line that starts with `INTO`, `WITH`, `USING`, `WHERE`, `FOR`, `AS`, `ON` or `FROM` continues the statement above it.
- **Control:** `PROGRAM`, `INPUT`, `SET x = v`, `IF … / ELSE / END`, `FOR EACH x IN list / END`, `EXIT`, `ANSWER x [WITH y]`, `RETURN x`, `MARK x AS STATUS`.
- **Capability verbs:** `UNDERSTAND`, `IDENTIFY`, `CLASSIFY`, `EXTRACT`, `PARSE`, `RESOLVE`, `ANALYZE`, `SCORE`, `RETRIEVE`, `SEARCH`, `LOOKUP`, `COMPARE`, `REASON`, `INFER`, `CHECK`, `VERIFY`, `GENERATE`, `CREATE`, `TEST`, `STORE`, `CAPTURE`, `VALIDATE`. `EXECUTE NAME` and `CALL NAME` call a named capability (`MATH.PERCENTAGE`, `MODEL`, `DEEPTHINK`).
- **Conditions:** `==`, `!=`, `>=`, `<=`, `>`, `<`, `x EXISTS`, `NOT`, `AND`, `OR`.
- **Values:** numbers, `"text"`, `TRUE`/`FALSE`, names and `name.field`.

## Opcodes (bytecode v1, `IBL1`)

| id | op | operands |
|---|---|---|
| 0 | HALT | — |
| 1 | INPUT | name |
| 2 | SET | name, value |
| 3 | CALL | capability, subject, WITH, USING, WHERE, FOR, INTO, IN, ON, FROM |
| 4 | JUMP | target |
| 5 | JUMP_IF_NOT | condition, target |
| 6 | ANSWER | value, WITH |
| 7 | RETURN | value |
| 8 | MARK | name, status |
| 9 | FOR_START | name, list, end target |
| 10 | FOR_NEXT | loop target |

The verbs all compile to `CALL` with the capability's name. New capabilities don't change the bytecode format.

## Safety

| Level | Capabilities | Rule |
|---|---|---|
| READ | understanding, maths, dictionary, facts, verify, reason, model | always allowed |
| WRITE | `STORE`, `CAPTURE` (learning records, kept as unverified *hypotheses*) | needs WRITE |
| ACT | anything outside the app (send, post, delete…): none are registered by default | needs ACT **and** the approver says yes, every time |

Other limits:
- An unknown capability stops the run. There is no reflection and no shell.
- A run stops after 10,000 steps.
- Damaged bytecode is refused: wrong header, an unknown opcode, or a jump outside the program.
- Chat runs at WRITE: a program can read and keep candidates, but never act outside the app.
- `VERIFY` says what it did:
  - recalculated (maths);
  - taken from Ibiko's own dictionary or knowledge;
  - checked against facts;
  - otherwise **unverified**. A model's answer alone is never counted as verified.

## JUDGE

`JUDGE response WITH facts USING "clear, accurate, supported" INTO verdict` (`ibl/Judge.java`)

Rules check whatever they can against the facts, **without a model**:
- **Accurate:** every amount and code the response states agrees with the facts. "$150" against "paid $120" fails. So does ORD-102 against ORD-101.
- **Supported:** every amount, code and name it states is found in the facts. "Mary approved…" fails when the facts don't mention Mary.

**What Ibiko already knows also counts** (`Judge.Known`, `Truth.question` over Ibiko's trusted sources):
- A sentence Truth finds FALSE fails "accurate", with the correction and its source. For example, "The capital of Nigeria is Lagos" fails even when the facts given never mention Nigeria.
- A sentence Truth finds TRUE counts as supported.

Only criteria rules can't check (clear, polite, relevant, complete…) go to a **model judge**:
- It is the selected model, asked through `Host.askModel` with a strict prompt: one criterion, reply PASS or FAIL plus one reason.
- An answer that isn't PASS/FAIL is ignored.
- With no model to ask, the criterion is left **not judged** rather than passed.

The verdict:
- `pass` is true only if at least one criterion was judged and every judged criterion passed.
- `score` is the share of judged criteria that passed. `criteria` gives each one's pass, how and reason.
- `method` says whether a model was involved. A model's PASS is evidence, not proof.

On a phone there is only one model, so the judge can be the same model that wrote the answer. That is weaker than a separate judge, so rule checks are always run first.

In the chat: `ibl judge: Response: Full refund of $150 issued. Facts: order ORD-101, paid $120. Criteria: accurate, supported`
→ `Fail (score 0%): accurate: it says 150, but the facts give 120; supported: not in the facts: 150 [checked by rules against the facts]`

## Trying it in the chat

- `ibl percentage: What is 15% of 840?` → `126`, `15% of 840: 15 ÷ 100 × 840 = 126.`, and each step. No model is used.
- `ibl definition: What does serendipity mean?` → from the dictionary.
- `ibl router: What is the capital of Nigeria?` → the built-in facts are checked first, with the model only as the last step.
- `ibl judge: Response: … Facts: … Criteria: …` → a pass/fail verdict with the reasons.
- `run this ibl:` followed by a program on the next lines runs that program.

## Status against the handoff (Ibiko_Cognitive_Architecture_Handoff.md)

Checked in this checkout, 30 Nov 2026:

| Component | Path | Role | Tests | Gap / next |
|---|---|---|---|---|
| Ibiko v1 brain | `ibiko1/Ibiko1.java` (`answer`) | the chat's own brain; the route is a chain of readers | RoutingAuditTest (45/45), IqProbeTest | routing is a fixed chain, not costed (Phase 1) |
| Model route | `LocalAsk.askLocal`, `ThinkTurns` | the API and device models; premeditation runs on the worker thread (#327) | — | no per-route timing log yet |
| Premeditation (shared) | `Ibiko1.premeditate` | foundation + foresight + Cognition.plan + language brief for every brain | CognitionTest, LanguageEngineTest | — |
| Verification | `formulas/Verify`, `formulas/Truth`, `cognition/*` | fact checks, truth ledger, three-pass review | CognitionTest | IBL `VERIFY` uses `Verify.check` |
| Learning | `cognition/LearningRecords` | records with provenance, status, history, expiry | CognitionTest, LearnedScreenTest | IBL `STORE` writes *hypothesis* records only |
| IBK text | `TextCode` | streamed decode, bounds-checked (#331) | TextCodeStreamTest (every shipped file byte-identical) | shared vocabulary / blocks (IBK2) not started |
| IBK encyclopedia | `Encyclopedia` | 512 shards, article-level decode | EncyclopediaTest | — |
| Model-wait fix | `Ibiko1Model.paced` | waits of 10 s or more are kept | Ibiko1ModelTest (`aRealWaitIsKeptAndOnlyShortPausesAreCut`) | regression test added here |
| PR #277 | — | knowledge in Ibiko v1 codes | — | merged |
| **IBL** | `ibiko1/ibl/` | this document, including JUDGE | IblTest (6), JudgeTest (3), LanguageEngineTest (real brain) | **v1 implemented**; not yet in the main route |

## In the main route (Phase 1/2)

`Ibiko1.iblRoute` tries a shipped procedure first. It sits after the conversation's own follow-ups (a pasted text's
questions, links, "tell me more") and before the maths and fact readers. It answers only when the program's answer was
**verified**, and it never calls a model. Anything it can't answer goes on down the usual readers unchanged.

It is measured by `IblRoutingBenchTest`: the same questions, with the route on and off, on the real brain. A type
stays routed only if it is at least as right **and** faster. Last run:

| type | usual: right, ms | IBL: right, ms | kept? |
|---|---|---|---|
| plain percentage ("What is 15% of 840?") | 4/4, 6 | 4/4, 7 | no: as right, not faster (within noise) |
| definition | 4/4, 11 | 4/4, 5 | no: faster, but the word readers say more (a plain word, the other senses) |
| simple fact ("capital of X", "who wrote X") | 4/4, 84 | 4/4, 69 (capitals 35 → 4 ms) | **yes** |

The first try routed every question. It broke 12 benchmark questions that need working out ("how many years ago did
Mandela die", "is the sun a star", word problems with a percentage). So only the plain, one-step forms route now, and
the full suite, including the benchmark ratchet and the routing audit, passes.

**Earlier plan for this slice:**
- Let `Ibiko1.answer` try a shipped IBL procedure first, for the task types it covers (percentage, definition, known fact).
- Log each route's time, then compare against the current chain on RoutingAuditTest and IqProbeTest.
- Keep the change only if it is as accurate and faster.
