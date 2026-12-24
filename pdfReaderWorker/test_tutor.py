import unittest
from unittest.mock import patch

from ai.config import AIConfig
from ai.tutor import (
    DiscursiveGradeSchema,
    MistakeReviewSchema,
    QuestionHintSchema,
    generate_question_hint,
    grade_discursive_answer,
    review_question_mistake,
)


def _fake_config() -> AIConfig:
    return AIConfig(
        api_key="test-key",
        model="gemini-3.5-flash-lite",
        fallback_model="gemini-3.1-flash-lite",
        extraction_mode="auto",
        pages_per_batch=5,
        max_workers=2,
        min_request_interval_seconds=0.0,
        request_timeout_seconds=30,
        max_retries=0,
        render_scale_for_ai=2.0,
        render_scale_for_crop=3.5,
    )


class TestAiTutor(unittest.TestCase):
    @patch("ai.tutor.get_ai_config", side_effect=_fake_config)
    @patch("ai.tutor._create_genai_client", return_value=object())
    @patch("ai.tutor._call_gemini_structured")
    def test_generate_question_hint(self, mock_call, _mock_client, _mock_cfg):
        mock_call.return_value = (
            QuestionHintSchema(hint="Observe o princípio constitucional citado no enunciado."),
            "gemini-3.5-flash-lite",
        )
        res = generate_question_hint(
            {
                "enunciado": "Qual princípio rege a administração pública?",
                "questionType": "OBJECTIVE",
                "alternatives": [
                    {"identifier": "A", "text": "Legalidade", "isCorrect": True},
                    {"identifier": "B", "text": "Privacidade", "isCorrect": False},
                ],
            }
        )
        self.assertIn("princípio", res["hint"])
        mock_call.assert_called_once()

    @patch("ai.tutor.get_ai_config", side_effect=_fake_config)
    @patch("ai.tutor._create_genai_client", return_value=object())
    @patch("ai.tutor._call_gemini_structured")
    def test_review_question_mistake(self, mock_call, _mock_client, _mock_cfg):
        mock_call.return_value = (
            MistakeReviewSchema(
                whyUserChoseIt="A alternativa B usa um termo parecido que gera confusão.",
                correctReasoning="Pelo art. 37 da CF, o princípio aplicável é a legalidade.",
                keyTakeaway="Lembre do mnemônico LIMPE.",
            ),
            "gemini-3.5-flash-lite",
        )
        res = review_question_mistake(
            {
                "enunciado": "Sobre o art. 37...",
                "selectedAlternativeIdentifier": "B",
                "selectedAlternativeText": "Privacidade",
                "correctAlternativeIdentifier": "A",
                "correctAlternativeText": "Legalidade",
            }
        )
        self.assertEqual(res["keyTakeaway"], "Lembre do mnemônico LIMPE.")

    @patch("ai.tutor.get_ai_config", side_effect=_fake_config)
    @patch("ai.tutor._create_genai_client", return_value=object())
    @patch("ai.tutor._call_gemini_structured")
    def test_grade_discursive_answer(self, mock_call, _mock_client, _mock_cfg):
        mock_call.return_value = (
            DiscursiveGradeSchema(
                score=86,
                grammarScore=90,
                contentScore=82,
                summary="Boa dissertação, clara e coerente.",
                strengths=["Boa estrutura argumentativa"],
                grammarFeedback=["Revisar vírgula no segundo parágrafo"],
                contentFeedback=["Aprofundar exemplo prático"],
                suggestedImprovements="Inclua uma proposta de intervenção mais detalhada.",
            ),
            "gemini-3.5-flash-lite",
        )
        res = grade_discursive_answer(
            {
                "enunciado": "Disserte sobre ações afirmativas.",
                "userAnswerText": "As ações afirmativas promovem equidade social...",
            }
        )
        self.assertEqual(res["score"], 86)
        self.assertEqual(res["grammarScore"], 90)
        self.assertEqual(res["contentScore"], 82)
        self.assertEqual(len(res["strengths"]), 1)

    @patch("ai.tutor.get_ai_config", side_effect=_fake_config)
    def test_grade_discursive_empty_answer_returns_zero_without_ai(self, _mock_cfg):
        res = grade_discursive_answer({"enunciado": "Tema", "userAnswerText": "   "})
        self.assertEqual(res["score"], 0)


if __name__ == "__main__":
    unittest.main()
