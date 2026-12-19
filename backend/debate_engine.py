import os
import json
import re
import asyncio
from typing import Dict, Any, List, Optional
from dotenv import load_dotenv
from groq import Groq
import ollama

load_dotenv()

GROQ_API_KEY = os.getenv("GROQ_API_KEY", "")
OLLAMA_HOST = os.getenv("OLLAMA_HOST", "http://localhost:11434")
OLLAMA_KEEP_ALIVE = os.getenv("OLLAMA_KEEP_ALIVE", "2m")
OLLAMA_TIMEOUT_SECONDS = float(os.getenv("OLLAMA_TIMEOUT_SECONDS", "600"))

MODEL_CONFIG = {
    "groq": {
        "alpha": "openai/gpt-oss-20b",
        "beta": "qwen/qwen3.8-27b",
        "gamma": "allam-2-7b",
        "judge": "openai/gpt-oss-120b"
    },
    "ollama": {
        "alpha": "llama3.2:3b",
        "beta": "qwen2.5:3b",
        "gamma": "gemma2:2b",
        "judge": "llama3.2:3b"
    }
}

NUMERIC_ACCURACY_GUIDANCE = (
    "For numerical questions, identify the quantities and units, show the equation, and check the arithmetic "
    "independently before giving the result. State assumptions, distinguish estimates from exact values, and "
    "say when the supplied information is insufficient instead of guessing."
)

class DebateEngine:
    def __init__(self, mode: str = "groq", debate_mode: Optional[str] = "standard"):
        self.mode = "ollama" if str(mode).lower() == "ollama" else "groq"
        requested_debate_mode = str(debate_mode or "standard").lower()
        self.debate_mode = requested_debate_mode if requested_debate_mode in {"quick", "standard", "deep"} else "standard"
        self.models = MODEL_CONFIG[self.mode]
        self.groq_client = None

        if self.mode == "groq":
            api_key = os.getenv("GROQ_API_KEY", "")
            if not api_key:
                raise ValueError("GROQ_API_KEY is not configured in backend/.env")
            self.groq_client = Groq(api_key=api_key)

    async def _generate_ollama_async(
        self,
        model_name: str,
        messages: List[Dict[str, str]],
        max_tokens: int,
        temperature: float = 0.2,
        context_window: int = 2048,
    ) -> str:
        """Runs Ollama inside a thread to prevent blocking the async event loop."""
        def call():
            client = ollama.Client(
                host=OLLAMA_HOST,
                timeout=OLLAMA_TIMEOUT_SECONDS,
                trust_env=False,
            )
            res = client.chat(
                model=model_name,
                messages=messages,
                options={
                    "temperature": temperature,
                    "num_predict": max_tokens, # Small token budget = fast responses
                    "num_ctx": context_window,
                },
                keep_alive=OLLAMA_KEEP_ALIVE
            )
            return res["message"]["content"].strip()

        return await asyncio.to_thread(call)

    async def _generate(
        self,
        model_key: str,
        messages: List[Dict[str, str]],
        max_tokens: int = 250,
        temperature: Optional[float] = None
    ) -> str:
        model_name = self.models[model_key]

        if self.mode == "groq":
            try:
                generation_options = {
                    "model": model_name,
                    "messages": messages,
                    "temperature": 0.7 if temperature is None else temperature,
                }
                if model_name.startswith("openai/gpt-oss-"):
                    generation_options.update({
                        "max_completion_tokens": max(max_tokens, 1024),
                        "reasoning_effort": "low",
                        "reasoning_format": "hidden",
                    })
                else:
                    generation_options["max_tokens"] = max_tokens

                response = self.groq_client.chat.completions.create(**generation_options)
                msg = response.choices[0].message
                text = msg.content or ""

                text = re.sub(r"<thought>.*?</thought>", "", text, flags=re.DOTALL)
                text = re.sub(r"<think>.*?</think>", "", text, flags=re.DOTALL)
                text = text.strip()
                if not text:
                    raise RuntimeError(f"Groq returned no user-facing answer for {model_name}.")
                return text
            except Exception as e:
                raise RuntimeError(f"Groq Cloud Error ({model_name}): {str(e)}")

        elif self.mode == "ollama":
            try:
                return await self._generate_ollama_async(
                    model_name,
                    messages,
                    max_tokens,
                    temperature=0.2 if temperature is None else temperature,
                    context_window=4096 if model_key == "judge" else 2048,
                )
            except Exception as e:
                raise RuntimeError(
                    f"Ollama Local Error ({model_name}): {str(e)}. "
                    f"Ensure Ollama is running and '{model_name}' has been pulled."
                )

    async def run_round_1(self, question: str) -> Dict[str, str]:
        response_guidance = {
            "quick": ("one or two concise sentences", 120),
            "standard": ("two or three sentences", 180),
            "deep": ("four to six substantive sentences, including relevant evidence and important caveats", 360),
        }
        length, max_tokens = response_guidance[self.debate_mode]
        prompt = (
            f"You are a debate contestant. Deliver a direct, authoritative argument in {length} "
            f"addressing this question.\n\n{NUMERIC_ACCURACY_GUIDANCE}\n\nQuestion: {question}"
        )
        msg = [{"role": "user", "content": prompt}]

        # Parallel Execution: Run all 3 agents simultaneously
        alpha_task = self._generate("alpha", msg, max_tokens=max_tokens)
        beta_task  = self._generate("beta",  msg, max_tokens=max_tokens)
        gamma_task = self._generate("gamma", msg, max_tokens=max_tokens)

        ans_a, ans_b, ans_c = await asyncio.gather(alpha_task, beta_task, gamma_task)
        return {"alpha": ans_a, "beta": ans_b, "gamma": ans_c}

    async def run_round_2(self, question: str, r1: Dict[str, str]) -> Dict[str, str]:
        rebuttal_guidance = {
            "quick": ("one concise sentence", 120),
            "standard": ("2 concise sentences", 180),
            "deep": ("3 to 4 sentences, addressing the strongest counterargument and relevant nuance", 300),
        }
        rebuttal_length, max_tokens = rebuttal_guidance[self.debate_mode]

        def make_rebuttal(own: str, opp1: str, opp2: str) -> List[Dict[str, str]]:
            return [
                {
                    "role": "system",
                    "content": (
                        f"You are in a formal debate rebuttal round. Directly refute opposing arguments in "
                        f"{rebuttal_length} without introduction. Return only the final rebuttal; never "
                        "include internal reasoning, planning, or a description of how you will answer.\n\n"
                        f"{NUMERIC_ACCURACY_GUIDANCE}"
                    )
                },
                {
                    "role": "user",
                    "content": (
                        f"Motion: {question}\n\n"
                        f"Your argument: {own}\n\n"
                        f"Opponent 1: {opp1}\n\n"
                        f"Opponent 2: {opp2}\n\n"
                        f"Provide a rebuttal in {rebuttal_length}:"
                    )
                }
            ]

        # Parallel Execution: Run all 3 rebuttals simultaneously
        task_a = self._generate("alpha", make_rebuttal(r1["alpha"], r1["beta"], r1["gamma"]), max_tokens=max_tokens)
        task_b = self._generate("beta",  make_rebuttal(r1["beta"],  r1["alpha"], r1["gamma"]), max_tokens=max_tokens)
        task_c = self._generate("gamma", make_rebuttal(r1["gamma"], r1["alpha"], r1["beta"]), max_tokens=max_tokens)

        reb_a, reb_b, reb_c = await asyncio.gather(task_a, task_b, task_c)
        return {"alpha": reb_a, "beta": reb_b, "gamma": reb_c}

    async def run_judge_evaluation(self, question: str, r1: Dict[str, str], r2: Dict[str, str]) -> Dict[str, Any]:
        system_prompt = (
            "You are the Supreme Resolution Arbiter. Your task is NOT to write a meta-review, "
            "critique, or commentary about the agents. Do NOT say 'Agent A argued this' or 'We need to assess'.\n\n"
            "Instead, do two things:\n"
            "1. Score Agent A, B, and C (1-10) across: factual, clarity, depth, originality.\n"
            "2. Under 'synthesis', write the DIRECT, ULTIMATE, DEFINITIVE ANSWER to the user's motion. "
            "Deliver a unified, high-level, master resolution that answers the user's question directly by "
            "weaving together the strongest evidence and perspectives.\n\n"
            f"{NUMERIC_ACCURACY_GUIDANCE}\n\n"
            "Return ONLY a valid JSON object without markdown or codeblocks:\n"
            "{\n"
            '  "scores": {\n'
            '    "A": {"factual": 8, "clarity": 9, "depth": 8, "originality": 7},\n'
            '    "B": {"factual": 9, "clarity": 8, "depth": 9, "originality": 8},\n'
            '    "C": {"factual": 8, "clarity": 8, "depth": 7, "originality": 9}\n'
            '  },\n'
            '  "winner": "B",\n'
            '  "synthesis": "<Write the direct, unified, comprehensive answer to the topic here without mentioning the debate or the agents>"\n'
            "}"
        )
        user_content = (
            f"Debate Topic: {question}\n\n"
            f"[Agent A Case]: {r1['alpha']}\n[Agent A Rebuttal]: {r2['alpha']}\n\n"
            f"[Agent B Case]: {r1['beta']}\n[Agent B Rebuttal]: {r2['beta']}\n\n"
            f"[Agent C Case]: {r1['gamma']}\n[Agent C Rebuttal]: {r2['gamma']}\n\n"
            f"Now output the JSON containing the scores and the definitive synthesized answer to '{question}':"
        )

        raw = await self._generate("judge", [
            {"role": "system", "content": system_prompt},
            {"role": "user", "content": user_content}
        ], temperature=0.15 if self.mode == "ollama" else 0.3,
            max_tokens={"quick": 900, "standard": 1500, "deep": 2400}[self.debate_mode])

        scores = {
            "A": {"factual": 8, "clarity": 9, "depth": 8, "originality": 7},
            "B": {"factual": 9, "clarity": 8, "depth": 9, "originality": 8},
            "C": {"factual": 7, "clarity": 8, "depth": 8, "originality": 9}
        }
        synthesis = ""
        winner = "B"

        cleaned = re.sub(r"```json|```", "", raw).strip()
        s_idx = cleaned.find("{")
        e_idx = cleaned.rfind("}")
        if s_idx != -1 and e_idx != -1 and e_idx > s_idx:
            try:
                parsed = json.loads(cleaned[s_idx:e_idx+1])
                if isinstance(parsed, dict) and isinstance(parsed.get("scores"), dict):
                    scores = parsed["scores"]
                if isinstance(parsed, dict) and "synthesis" in parsed:
                    synthesis = str(parsed["synthesis"]).strip()
                if isinstance(parsed, dict):
                    candidate_winner = str(parsed.get("winner", "")).upper()
                    if candidate_winner in scores:
                        winner = candidate_winner
            except json.JSONDecodeError:
                pass

        if not synthesis:
            synth_match = re.search(r'"synthesis"\s*:\s*"([^"\\]*(?:\\.[^"\\]*)*)"', raw)
            if synth_match:
                synthesis = synth_match.group(1).encode().decode('unicode_escape')

        if synthesis:
            synthesis = re.sub(r"^We need to act as.*?\.\s*", "", synthesis, flags=re.IGNORECASE)
            synthesis = re.sub(
                r"^(First, assess each|In this debate|Agent A:|Agent B:|Agent C:).*?\.\s*",
                "",
                synthesis,
                flags=re.IGNORECASE
            )
            synthesis = synthesis.strip()

        if not synthesis or len(synthesis) < 20 or "We need to act as" in synthesis:
            raise RuntimeError("The judge model did not return a usable synthesis. Try again or use a deeper debate mode.")

        return {
            "scores": scores,
            "winner": winner,
            "synthesis": synthesis
        }