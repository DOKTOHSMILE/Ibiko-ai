# Training Ibiko's model: an adapter from what Ibiko knows

The device's model (Qwen3 1.7B, Q4_K_M or the Fast Q4_0) is a frozen 4-bit network. It can't be trained on a phone:
training needs the full-precision weights and a GPU. What evolves instead is a **LoRA adapter**: a small file (a few to
a few dozen MB) trained off the device and laid over the frozen weights when the model loads (`llm/Adapters`,
`ibiko_llm.cpp` `Engine::adapter`). The two together answer like the trained model; the downloaded file never changes.

The loop:

1. **Ibiko learns as it runs.** Ibiko v1 answers from its own memory (IBK); what it doesn't hold, it asks the device's
   model with what it already knows passed in. Every answer you check is kept, every one you cancel is marked false.
2. **Export.** Settings › Usage › Export saves `Downloads/Ibiko/ibiko-training-<date>.jsonl`: your confirmed answers
   first, then the model answers Ibiko kept. One `{"messages": [...]}` a line, the chat format training tools read.
3. **Train** (on a computer with a GPU, or a free Colab GPU), below.
4. **Install.** Settings › Usage › Install adapter, pick the `.gguf`. It is used from the model's next start. Holding
   the button puts the previous adapter back. One that doesn't fit the model is set aside and the model runs as it was.

## Step 3: train

**The easy way: the Colab notebook** `tools/train_adapter.ipynb`. Open it in Colab
(https://colab.research.google.com/github/DOKTOHSMILE/Ibiko-ai/blob/main/tools/train_adapter.ipynb; Colab asks you to
sign in to GitHub for a private repository, or upload the file with File › Upload notebook), choose a T4 GPU, Run all.
It asks for the exported file, cleans it (broken lines, failures and repeats dropped), shows a few held-back answers
before training, trains the adapter on Ibiko's answers only, shows the same answers after, converts it with llama.cpp's
converter (pinned) and downloads `ibiko.adapter.gguf`.

The same steps by hand:

The adapter must be trained on the same weights as the model on the device: `Qwen/Qwen3-1.7B` for both the default and
the Fast model (they are two 4-bit layouts of the same weights).

```bash
pip install "unsloth" "trl" "datasets"        # or: transformers peft trl datasets
```

```python
from unsloth import FastLanguageModel
from datasets import load_dataset
from trl import SFTTrainer, SFTConfig

model, tok = FastLanguageModel.from_pretrained("Qwen/Qwen3-1.7B", max_seq_length=2048, load_in_4bit=True)
model = FastLanguageModel.get_peft_model(model, r=16, lora_alpha=16, lora_dropout=0,
        target_modules=["q_proj", "k_proj", "v_proj", "o_proj", "gate_proj", "up_proj", "down_proj"])
data = load_dataset("json", data_files="ibiko-training.jsonl", split="train")
data = data.map(lambda e: {"text": tok.apply_chat_template(e["messages"], tokenize=False)})
SFTTrainer(model=model, tokenizer=tok, train_dataset=data,
           args=SFTConfig(dataset_text_field="text", num_train_epochs=2, learning_rate=2e-4,
                          per_device_train_batch_size=4, output_dir="out")).train()
model.save_pretrained("ibiko-lora")             # the PEFT adapter (adapter_model.safetensors)
```

Then turn it into a GGUF adapter with llama.cpp's converter (from a llama.cpp checkout on the computer; the copy in this
app is the library only):

```bash
python convert_lora_to_gguf.py ibiko-lora --base Qwen/Qwen3-1.7B --outfile ibiko.adapter.gguf --outtype f16
```

Copy `ibiko.adapter.gguf` to the device and install it (step 4).

## What to expect

- A few hundred good examples change the style and the facts it repeats; they don't make the model smarter in general.
- Train on answers you checked. Answers from API models fall under the provider's terms: check them before training.
- Keep the previous adapter (the app does, once). If replies get worse, hold Install adapter to go back.

Status: the device side (export, install, load, take back, refusing a wrong file) is built and tested in the JVM and
in a desktop build of the engine. The notebook is checked here (valid notebook, every code cell compiles, the cleaning
step on lines shaped as Ibiko exports them) but was not run: there is no GPU here, and its downloads (the base model,
llama.cpp's converter) were not fetched. The first run on Colab is its real test.

## A training set from what Ibiko knows (`TrainingSet`)

Export no longer waits on your chats alone. It also writes examples built from Ibiko's own checked knowledge
(`ibiko1/TrainingSet.java`), and it runs off the main thread:

- built-in facts: each question is asked of the real reader, and kept only when it answers with the fact;
- sayings (Nigerian English too), phrasal verbs, figures of speech;
- percentages worked out exactly, with the working;
- truth corrections ("Is it true that the capital of X is Y?" → "No. The capital of X is Z."), kept only when the
  built-in facts judge them so.

Every answer is checked by Truth before it is kept; one it finds false is dropped. No question appears twice.

Last build: 13,132 examples (built-in facts 11,991, truth corrections 226, figures 211, sayings 319, phrasal verbs 145,
percentages 240), 666 of them held back as a test set.

On a computer: `IBIKO_TRAINING_OUT=out ./gradlew :app:testDebugUnitTest --tests '*TrainingSetTest*'` writes
`train.jsonl`, `test.jsonl` (about 1 in 20, never trained on) and `report.txt`. The data stays plain text: the
trainer tokenizes it with the model's own tokenizer, and the `.ibk` stores are decoded, not rewritten.

## Mixing in a ready-made dataset (Colab)

Section 2 of the notebook has `MIX`, `MIX_CONFIG`, `MIX_SPLIT` and `MIX_SIZE`. With `MIX = "HuggingFaceTB/smoltalk"`
(the default, made for 1–2B models) the notebook streams `MIX_SIZE` chats from Hugging Face, converts them to Ibiko's
format and adds them to the training examples only, never to the held-back or evaluation questions. It reads
`messages` (smoltalk, UltraChat, Tulu), ShareGPT `conversations`, Dolly's `instruction`/`response` and GSM8K's
`question`/`answer`. Keep Ibiko's own file the larger part (about 60–70%), check each dataset's licence on its page, and
never train on test benchmarks. Set `MIX = ""` to train on Ibiko's file alone. Upload `ibiko-eval.jsonl` with the
training file to see whether the mix helped.

## Operating the app (`tools/build_app_actions_set.py`)

Teaches the model to drive Ibiko with its function codes (docs/APP_FUNCTIONS.md): the code alone on the first line,
then one short sentence that never claims the function already ran. It covers searching (§SR), exact maths (§CA, always
for arithmetic), photos (§PH) versus pictures to make (§IM), files (§MF), posts, shares and schedules that wait for the
user's yes (§AC, §SP, then §YS or §CX), shell commands the user approves (§SH), connector tools (§TL), agent work (§WK),
long writing (§WP), careful decisions (§TT) and the app's controls (new chat, settings, retry, unzip, plan and auto
mode…). Questions about things get plain answers with no code. Mode codes (§SW, §HO) are left out: there is one
assistant. `AppActionsSetTest` checks every reply with the app's own parser (`FunctionCode.parse`):
`IBIKO_ACTIONS_SET=out.jsonl IBIKO_ACTIONS_EXPECTED=expected.txt ./gradlew :app:testDebugUnitTest --tests '*AppActionsSetTest*'`.
In `build_final_set.py`, pass it as `+ibiko-app-actions.jsonl` so its deliberate repeats are kept.

## Teaching Ibiko v1 from a training file (no model needed)

Ibiko v1 isn't a neural network, so it isn't trained with Colab; it can be taught. Settings › Ibiko v1 and learning ›
**Teach Ibiko v1 from a training file** reads a JSONL file (such as `ibiko-training-final.jsonl`) and keeps its
question-and-answer chats in `brain/taught.tsv` (`ibiko1/Taught.java`). Ibiko v1 answers from them offline, after the
answers you confirmed yourself and after its own readers (maths, facts, language…). A question matches a taught one
when most of their words match both ways, every name in it is in the taught question, and its numbers are exactly the
same ("4,385 × 27" never gets the answer to another sum). Lines that operate the app (function codes) and longer
conversations are left out. On the final training file: 29,793 answers taught in about 1.5 s, loaded in about 1 s, and
under 1 ms a question. "Forget what it was taught from files" removes them; what you confirmed stays.

### Finding taught answers by meaning (all-MiniLM-L6-v2)

When the words of a question don't match a taught one, Ibiko v1 compares meanings with a trained sentence encoder:
all-MiniLM-L6-v2 (Apache 2.0, about 22M parameters; Mozilla's GGUF Q8_0, 25 MB, pinned by URL and SHA-256 in
`SentenceEncoder`, downloaded at the first start with the app's other files on phones whose processor runs it). It runs on Ibiko's own llama.cpp engine (`ibiko::Embedder`, JNI
`neural/SentenceEncoder`): one 384-number vector a sentence, a few milliseconds each, nothing generated. Each taught
question's vector is made once in the background (on a desktop CPU about 8 ms a question; on a phone expect several
minutes for ~26,000) and kept in `brain/taught.vec`.

Measured on the final training file (`SentenceEncoderTest`, desktop build): 15 of 16 reworded questions had the right
answer closest; unrelated questions reached at most 0.708. The cut-off is 0.75, so no unrelated question is answered
and about half the reworded ones are, the rest going on to the usual readers; numbers, names and the kind of question
must still match. Ibiko's older averaged word vectors are not used for this: they put "I'm feeling really down" closest
to "I'm so happy today".

### Understanding by meaning (Intents) and the confirmed answers

`ibiko1/Intents.java`: a short message (8 words or fewer, no numbers) that is close in meaning to an example of
something Ibiko v1 answers well is read as that plain form before anything else reads it ("what's today?" → "what
time is it", "much appreciated" → "thank you", "know any good jokes?" → "tell me a joke"). Measured
(`SentenceEncoderTest.intents`): real questions reached at most 0.527 against the examples, paraphrases mostly
0.67–0.98; the cut-off is 0.65. It is skipped while Ibiko waits for an answer to its own question. The answers the pilot
confirmed are found by meaning too (`Knowledge.byMeaning`, same 0.75 cut-off as taught answers).

The engine library in `app/src/main/jniLibs/arm64-v8a/` is the one packed into the APK (`pickFirst`): it must be
rebuilt and replaced whenever `app/src/main/cpp` changes, or the APK keeps the old engine.
