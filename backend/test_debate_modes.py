import unittest
from unittest.mock import patch

from debate_engine import DebateEngine, OLLAMA_KEEP_ALIVE


class DebateModeTests(unittest.IsolatedAsyncioTestCase):
    async def test_each_mode_changes_round_guidance_and_token_budgets(self):
        expected = {
            "quick": (120, 120, 900),
            "standard": (180, 180, 1500),
            "deep": (360, 300, 2400),
        }

        for mode, budgets in expected.items():
            with self.subTest(mode=mode):
                engine = DebateEngine(mode="ollama", debate_mode=mode)
                calls = []

                async def fake_generate(model_key, messages, max_tokens=250, temperature=None):
                    calls.append((model_key, messages, max_tokens))
                    if model_key == "judge":
                        return '{"scores": {}, "synthesis": "A sufficiently complete synthesis for this test."}'
                    return f"{model_key} argument"

                engine._generate = fake_generate
                round1 = await engine.run_round_1("Should cities make transit free?")
                round2 = await engine.run_round_2("Should cities make transit free?", round1)
                await engine.run_judge_evaluation("Should cities make transit free?", round1, round2)

                round1_calls = [call for call in calls if call[0] != "judge" and "formal debate rebuttal" not in str(call[1])]
                rebuttal_calls = [call for call in calls if "formal debate rebuttal" in str(call[1])]
                judge_call = next(call for call in calls if call[0] == "judge")
                self.assertEqual({call[2] for call in round1_calls}, {budgets[0]})
                self.assertEqual({call[2] for call in rebuttal_calls}, {budgets[1]})
                self.assertEqual(judge_call[2], budgets[2])
                self.assertEqual(engine.debate_mode, mode)
                self.assertIn("check the arithmetic independently", str(round1_calls[0][1]))
                self.assertIn("check the arithmetic independently", str(judge_call[1]))

    def test_unknown_mode_uses_standard(self):
        engine = DebateEngine(mode="ollama", debate_mode="unsupported")
        self.assertEqual(engine.debate_mode, "standard")

    async def test_judge_uses_the_winner_it_returns(self):
        engine = DebateEngine(mode="ollama")

        async def fake_generate(*args, **kwargs):
            return (
                '{"scores": {"A": {"factual": 9}, "B": {"factual": 7}, "C": {"factual": 6}}, '
                '"winner": "A", "synthesis": "A sufficiently complete answer for this test."}'
            )

        engine._generate = fake_generate
        result = await engine.run_judge_evaluation(
            "Which option is best?",
            {"alpha": "A", "beta": "B", "gamma": "C"},
            {"alpha": "A2", "beta": "B2", "gamma": "C2"},
        )

        self.assertEqual(result["winner"], "A")

    async def test_judge_does_not_fabricate_a_synthesis_for_invalid_output(self):
        engine = DebateEngine(mode="ollama")

        async def fake_generate(*args, **kwargs):
            return "not valid JSON"

        engine._generate = fake_generate
        with self.assertRaisesRegex(RuntimeError, "did not return a usable synthesis"):
            await engine.run_judge_evaluation(
                "A question",
                {"alpha": "A", "beta": "B", "gamma": "C"},
                {"alpha": "A2", "beta": "B2", "gamma": "C2"},
            )

    async def test_ollama_transport_ignores_system_proxies_and_uses_configured_keep_alive(self):
        engine = DebateEngine(mode="ollama")
        client_options = {}
        chat_options = {}
        option_history = []

        class FakeClient:
            def __init__(self, **kwargs):
                client_options.update(kwargs)

            def chat(self, **kwargs):
                chat_options.update(kwargs)
                option_history.append(kwargs["options"].copy())
                return {"message": {"content": "local response"}}

        with patch("debate_engine.ollama.Client", FakeClient):
            result = await engine._generate_ollama_async(
                "configured-model:1b",
                [{"role": "user", "content": "test"}],
                max_tokens=120,
            )
            await engine._generate("judge", [{"role": "user", "content": "test"}], max_tokens=120)

        self.assertEqual(result, "local response")
        self.assertFalse(client_options["trust_env"])
        self.assertEqual(chat_options["keep_alive"], OLLAMA_KEEP_ALIVE)
        self.assertEqual(option_history[0]["temperature"], 0.2)
        self.assertEqual(option_history[0]["num_ctx"], 2048)
        self.assertEqual(option_history[1]["num_ctx"], 4096)


if __name__ == "__main__":
    unittest.main()
