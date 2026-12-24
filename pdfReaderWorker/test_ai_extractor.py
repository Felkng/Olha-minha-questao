import base64
import io
import os
import sys
import unittest
from unittest.mock import patch

from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(__file__))

import parser
from ai.config import AIConfig, get_ai_config, should_use_ai
from ai.image_cropper import (
    crop_visual_region_from_image,
    materialize_question_images,
    materialize_reference_images,
)
from ai.schemas import (
    AIAlternative,
    AIAnswerItem,
    AIAnswerKeyExtraction,
    AIAvailableProva,
    AIProvaFullAnswers,
    AIQuestion,
    AISectionAnswers,
    AITextualReference,
    ExamBatchExtraction,
    VisualRegion,
)
from ai.stitcher import format_answer_key_extraction, stitch_exam_batches


class TestAIConfig(unittest.TestCase):
    def test_should_use_ai_modes(self):
        with patch.dict(os.environ, {"EXTRACTION_MODE": "auto", "GEMINI_API_KEY": ""}, clear=False):
            self.assertFalse(should_use_ai(get_ai_config()))

        with patch.dict(os.environ, {"EXTRACTION_MODE": "auto", "GEMINI_API_KEY": "test-key"}, clear=False):
            cfg = get_ai_config()
            self.assertTrue(should_use_ai(cfg))
            self.assertEqual(cfg.pages_per_batch, 5)
            self.assertEqual(cfg.max_workers, 3)

        with patch.dict(os.environ, {"EXTRACTION_MODE": "legacy", "GEMINI_API_KEY": "test-key"}, clear=False):
            self.assertFalse(should_use_ai(get_ai_config()))

        with patch.dict(os.environ, {"EXTRACTION_MODE": "ai", "GEMINI_API_KEY": ""}, clear=False):
            self.assertTrue(should_use_ai(get_ai_config()))


class TestImageCropper(unittest.TestCase):
    def test_crop_visual_region_trims_and_encodes_png(self):
        page = Image.new("RGB", (1000, 1000), color="white")
        draw = ImageDraw.Draw(page)
        draw.rectangle([250, 300, 750, 600], outline="black", width=5)

        data_url = crop_visual_region_from_image(page, [280, 220, 620, 780])
        self.assertIsNotNone(data_url)
        assert data_url is not None
        self.assertTrue(data_url.startswith("data:image/png;base64,"))

        raw = base64.b64decode(data_url.split(",", 1)[1])
        cropped = Image.open(io.BytesIO(raw))
        self.assertGreaterEqual(cropped.width, 450)
        self.assertGreaterEqual(cropped.height, 250)

    def test_crop_visual_region_rejects_invalid_box(self):
        page = Image.new("RGB", (500, 500), color="white")
        self.assertIsNone(crop_visual_region_from_image(page, [500, 100, 400, 200]))
        self.assertIsNone(crop_visual_region_from_image(page, [10, 10, 15, 15]))
        self.assertIsNone(crop_visual_region_from_image(page, []))

    def test_materialize_question_images_replaces_placeholder(self):
        page = Image.new("RGB", (1000, 1000), color="white")
        draw = ImageDraw.Draw(page)
        draw.ellipse([300, 300, 600, 550], outline="black", width=4)

        class FakePage:
            def render(self, scale=3.5):
                class FakeBitmap:
                    def to_pil(self_inner):
                        return page
                return FakeBitmap()

        class FakePdfDoc:
            def __len__(self):
                return 1
            def __getitem__(self, idx):
                return FakePage()
            def close(self):
                pass

        questions = [
            {
                "identifier": "1",
                "enunciado": "Observe o grafo abaixo:\n\n[[IMG_1]]\n\nQual o grau do vertice A?",
                "alternatives": [],
                "images": [],
                "_visual_regions": [
                    {
                        "page_number": 1,
                        "box_2d": [280, 280, 570, 620],
                        "kind": "graph",
                        "placeholder_id": "IMG_1",
                        "caption": "Grafo G",
                    }
                ],
            }
        ]

        with patch("ai.image_cropper.pdfium.PdfDocument", return_value=FakePdfDoc()):
            materialize_question_images(questions, b"fake-pdf-bytes", crop_scale=3.5)

        q = questions[0]
        self.assertNotIn("_visual_regions", q)
        self.assertEqual(len(q["images"]), 1)
        self.assertTrue(q["images"][0].startswith("data:image/png;base64,"))
        self.assertIn("![Grafo G](data:image/png;base64,", q["enunciado"])
        self.assertNotIn("[[IMG_1]]", q["enunciado"])

    def test_materialize_reference_images_replaces_placeholder_and_sets_media_url(self):
        page = Image.new("RGB", (1000, 1000), color="white")
        draw = ImageDraw.Draw(page)
        draw.rectangle([200, 200, 700, 600], outline="black", width=5)

        class FakePage:
            def render(self, scale=3.5):
                class FakeBitmap:
                    def to_pil(self_inner):
                        return page
                return FakeBitmap()

        class FakePdfDoc:
            def __len__(self):
                return 1
            def __getitem__(self, idx):
                return FakePage()
            def close(self):
                pass

        refs = [
            {
                "id": "ref_1",
                "title": "Texto I",
                "content": "[[IMG_1]]",
                "mediaUrl": None,
                "_visual_regions": [
                    {
                        "page_number": 1,
                        "box_2d": [190, 190, 610, 710],
                        "kind": "figure",
                        "placeholder_id": "IMG_1",
                        "caption": "Cena do filme",
                    }
                ],
            }
        ]

        with patch("ai.image_cropper.pdfium.PdfDocument", return_value=FakePdfDoc()):
            materialize_reference_images(refs, b"fake-pdf-bytes", crop_scale=3.5)

        ref = refs[0]
        self.assertNotIn("_visual_regions", ref)
        self.assertTrue(ref["mediaUrl"].startswith("data:image/png;base64,"))
        self.assertIn("![Cena do filme](data:image/png;base64,", ref["content"])
        self.assertNotIn("[[IMG_1]]", ref["content"])


class TestStitcher(unittest.TestCase):
    def test_stitch_batches_merges_continuations_and_duplicates(self):
        batch1 = ExamBatchExtraction(
            detected_title="ANALISTA DE SISTEMAS - DESENVOLVIMENTO",
            textual_references=[
                AITextualReference(
                    id="ref_1",
                    title="Texto I",
                    content="Primeiro paragrafo do texto.",
                )
            ],
            questions=[
                AIQuestion(
                    identifier="01",
                    section="Lingua Portuguesa",
                    enunciado="Sobre o texto I, analise:\n∀x ∈ A, P(x) → Q(x).",
                    alternatives=[
                        AIAlternative(identifier="a", text="Correta"),
                        AIAlternative(identifier="B", text="Incorreta"),
                    ],
                    textual_reference_id="ref_1",
                ),
                AIQuestion(
                    identifier="2",
                    section="Conhecimentos Especificos",
                    enunciado="Considere o codigo:\n```python\ndef f(n):\n    return n * n\n```",
                    alternatives=[
                        AIAlternative(identifier="A", text="O(1)"),
                        AIAlternative(identifier="B", text="O(n)"),
                    ],
                ),
            ],
        )

        batch2 = ExamBatchExtraction(
            textual_references=[
                AITextualReference(
                    id="ref_1",
                    content="Segundo paragrafo continuado.",
                    author="MACHADO DE ASSIS",
                    continues_from_previous=True,
                )
            ],
            questions=[
                AIQuestion(
                    identifier="2",
                    enunciado="",
                    alternatives=[
                        AIAlternative(identifier="C", text="O(n<sup>2</sup>)"),
                        AIAlternative(identifier="D", text="O(log n)"),
                    ],
                    continues_from_previous=True,
                ),
                AIQuestion(
                    identifier="1",
                    section="Lingua Espanhola",
                    enunciado="Pregunta en espanol sobre el texto.",
                    alternatives=[
                        AIAlternative(identifier="A", text="Opcion A"),
                        AIAlternative(identifier="B", text="Opcion B"),
                    ],
                ),
            ],
        )

        result = stitch_exam_batches([batch1, batch2])

        self.assertEqual(result["detectedTitle"], "ANALISTA DE SISTEMAS - DESENVOLVIMENTO")
        self.assertEqual(len(result["textualReferences"]), 1)
        self.assertIn("Primeiro paragrafo", result["textualReferences"][0]["content"])
        self.assertIn("Segundo paragrafo", result["textualReferences"][0]["content"])
        self.assertEqual(result["textualReferences"][0]["author"], "MACHADO DE ASSIS")

        questions = result["questions"]
        self.assertEqual(len(questions), 3)

        # Question 2 was stitched across batch 1 and batch 2
        q2 = [q for q in questions if q["identifier"] == "2"][0]
        self.assertEqual([a["identifier"] for a in q2["alternatives"]], ["A", "B", "C", "D"])
        self.assertEqual(q2["alternatives"][2]["text"], "O(n<sup>2</sup>)")

        # Question 1 appears in two distinct sections -> marked as duplicate group
        self.assertEqual(len(result["duplicateGroups"]), 1)
        self.assertEqual(result["duplicateGroups"][0]["identifier"], "1")
        self.assertEqual(result["duplicateGroups"][0]["count"], 2)
        self.assertEqual(questions[0]["textualReferenceIndex"], 0)
        self.assertTrue(questions[0]["isDuplicate"])

    def test_stitch_discursive_question_with_multiple_references(self):
        batch = ExamBatchExtraction(
            textual_references=[
                AITextualReference(id="ref_1", title="Texto I", content="Texto motivador 1."),
                AITextualReference(id="ref_2", title="Texto II", content="Texto motivador 2."),
                AITextualReference(id="ref_3", title="Texto III", content="Texto motivador 3."),
            ],
            questions=[
                AIQuestion(
                    identifier="Discursiva",
                    question_type="DISCURSIVE",
                    section="PROVA DISCURSIVA",
                    enunciado="Com base nos Textos I, II e III, redija uma dissertacao.",
                    alternatives=[],
                    textual_reference_ids=["ref_1", "ref_2", "ref_3"],
                )
            ],
        )

        result = stitch_exam_batches([batch])
        self.assertEqual(len(result["questions"]), 1)
        q = result["questions"][0]
        self.assertEqual(q["questionType"], "DISCURSIVE")
        self.assertEqual(q["alternatives"], [])
        self.assertEqual(q["textualReferenceIndex"], 0)
        self.assertEqual(q["textualReferenceIndices"], [0, 1, 2])

    def test_format_answer_key_extraction(self):
        extraction = AIAnswerKeyExtraction(
            available_provas=[
                AIAvailableProva(id="PROVA 1", name="PROVA 1 - INFORMATICA"),
                AIAvailableProva(id="PROVA 2", name="PROVA 2 - DIREITO"),
            ],
            selected_prova="PROVA 1",
            answers=[
                AIAnswerItem(identifier="02", correct_alternative="anulada"),
                AIAnswerItem(identifier="1", correct_alternative="c"),
                AIAnswerItem(identifier="10", correct_alternative="E"),
            ],
            section_answers=[
                AISectionAnswers(
                    section="Lingua Inglesa",
                    answers=[AIAnswerItem(identifier="1", correct_alternative="B")],
                )
            ],
            all_provas_answers=[
                AIProvaFullAnswers(
                    prova_id="PROVA 1",
                    prova_name="PROVA 1 - INFORMATICA",
                    answers=[
                        AIAnswerItem(identifier="1", correct_alternative="C"),
                        AIAnswerItem(identifier="2", correct_alternative="X"),
                    ],
                ),
                AIProvaFullAnswers(
                    prova_id="PROVA 2",
                    prova_name="PROVA 2 - DIREITO",
                    answers=[
                        AIAnswerItem(identifier="1", correct_alternative="A"),
                        AIAnswerItem(identifier="2", correct_alternative="D"),
                    ],
                ),
            ],
        )

        formatted = format_answer_key_extraction(extraction)
        self.assertEqual(formatted["selectedProva"], "PROVA 1")
        self.assertEqual(len(formatted["availableProvas"]), 2)
        self.assertIn("PROVA 1", formatted["allProvasAnswers"])
        self.assertIn("PROVA 2", formatted["allProvasAnswers"])
        self.assertEqual(
            formatted["allProvasAnswers"]["PROVA 2"],
            [
                {"identifier": "1", "correctAlternative": "A"},
                {"identifier": "2", "correctAlternative": "D"},
            ],
        )
        self.assertEqual(
            formatted["answers"],
            [
                {"identifier": "1", "correctAlternative": "C"},
                {"identifier": "2", "correctAlternative": "X"},
                {"identifier": "10", "correctAlternative": "E"},
            ],
        )
        self.assertEqual(
            formatted["sectionAnswers"],
            {"LINGUA INGLESA": [{"identifier": "1", "correctAlternative": "B"}]},
        )


class TestParserRoutingAndFallback(unittest.TestCase):
    def test_auto_mode_falls_back_to_legacy_on_ai_error(self):
        ai_cfg = AIConfig(
            api_key="fake-key",
            model="gemini-3.5-flash",
            fallback_model="gemini-3.5-flash-lite",
            extraction_mode="auto",
            pages_per_batch=6,
            max_workers=1,
            min_request_interval_seconds=0.0,
            request_timeout_seconds=30,
            max_retries=0,
            render_scale_for_ai=2.0,
            render_scale_for_crop=3.5,
        )
        legacy_result = {
            "questions": [{"identifier": "1", "enunciado": "Legacy", "alternatives": []}],
            "textualReferences": [],
            "detectedTitle": None,
            "duplicateGroups": [],
        }

        with (
            patch.object(parser, "get_ai_config", return_value=ai_cfg),
            patch.object(parser, "parse_exam_pdf_ai", side_effect=RuntimeError("429 quota")),
            patch.object(parser, "parse_exam_pdf_legacy", return_value=legacy_result) as mock_legacy,
        ):
            res = parser.parse_exam_pdf(b"dummy")
            self.assertEqual(res["extractionEngine"], "legacy")
            self.assertIsNone(res["extractionModel"])
            self.assertIn("429 quota", res["fallbackReason"])
            mock_legacy.assert_called_once_with(b"dummy")

    def test_forced_ai_mode_propagates_error(self):
        ai_cfg = AIConfig(
            api_key="fake-key",
            model="gemini-3.5-flash",
            fallback_model="gemini-3.5-flash-lite",
            extraction_mode="ai",
            pages_per_batch=6,
            max_workers=1,
            min_request_interval_seconds=0.0,
            request_timeout_seconds=30,
            max_retries=0,
            render_scale_for_ai=2.0,
            render_scale_for_crop=3.5,
        )

        with (
            patch.object(parser, "get_ai_config", return_value=ai_cfg),
            patch.object(parser, "parse_exam_pdf_ai", side_effect=RuntimeError("API down")),
        ):
            with self.assertRaises(RuntimeError):
                parser.parse_exam_pdf(b"dummy")

    def test_answer_key_auto_fallback_on_error(self):
        ai_cfg = AIConfig(
            api_key="fake-key",
            model="gemini-3.5-flash",
            fallback_model="gemini-3.5-flash-lite",
            extraction_mode="auto",
            pages_per_batch=6,
            max_workers=1,
            min_request_interval_seconds=0.0,
            request_timeout_seconds=30,
            max_retries=0,
            render_scale_for_ai=2.0,
            render_scale_for_crop=3.5,
        )
        legacy_key = {
            "answers": [{"identifier": "1", "correctAlternative": "A"}],
            "sectionAnswers": {},
            "availableProvas": [],
            "selectedProva": None,
        }

        with (
            patch.object(parser, "get_ai_config", return_value=ai_cfg),
            patch.object(parser, "parse_answer_key_pdf_ai", side_effect=RuntimeError("timeout")),
            patch.object(parser, "parse_answer_key_pdf_legacy", return_value=legacy_key) as mock_legacy,
        ):
            res = parser.parse_answer_key_pdf(b"dummy", prova_name="PROVA 1")
            self.assertEqual(res["extractionEngine"], "legacy")
            self.assertIsNone(res["extractionModel"])
            self.assertIn("timeout", res["fallbackReason"])
            mock_legacy.assert_called_once_with(b"dummy", prova_name="PROVA 1")

    def test_parse_exam_pdf_batch_uses_page_range_ai(self):
        ai_cfg = AIConfig(
            api_key="fake-key",
            model="gemini-3.5-flash",
            fallback_model="gemini-3.5-flash-lite",
            extraction_mode="auto",
            pages_per_batch=3,
            max_workers=3,
            min_request_interval_seconds=0.0,
            request_timeout_seconds=30,
            max_retries=0,
            render_scale_for_ai=2.0,
            render_scale_for_crop=3.5,
        )
        batch_out = {
            "questions": [{"identifier": "11", "enunciado": "Q11", "alternatives": []}],
            "textualReferences": [],
            "detectedTitle": None,
            "duplicateGroups": [],
            "extractionEngine": "ai",
            "extractionModel": "gemini-3.5-flash",
            "fallbackReason": None,
        }

        with (
            patch.object(parser, "get_ai_config", return_value=ai_cfg),
            patch.object(parser, "parse_exam_pdf_page_range_ai", return_value=batch_out) as mock_batch,
        ):
            res = parser.parse_exam_pdf_batch(b"dummy", start_page=4, end_page=6, total_pages=12)
            self.assertEqual(res["extractionEngine"], "ai")
            self.assertEqual(len(res["questions"]), 1)
            mock_batch.assert_called_once_with(
                b"dummy", start_page=4, end_page=6, total_pages=12, config=ai_cfg
            )

    def test_parse_exam_pdf_batch_fallback_is_scoped_to_page_range(self):
        ai_cfg = AIConfig(
            api_key="fake-key",
            model="gemini-3.5-flash",
            fallback_model="gemini-3.5-flash-lite",
            extraction_mode="auto",
            pages_per_batch=5,
            max_workers=3,
            min_request_interval_seconds=0.0,
            request_timeout_seconds=30,
            max_retries=0,
            render_scale_for_ai=2.0,
            render_scale_for_crop=3.5,
        )
        scoped_legacy = {
            "questions": [{"identifier": "1", "enunciado": "Scoped Q1", "alternatives": []}],
            "textualReferences": [],
            "detectedTitle": None,
            "duplicateGroups": [],
        }

        with (
            patch.object(parser, "get_ai_config", return_value=ai_cfg),
            patch.object(parser, "parse_exam_pdf_page_range_ai", side_effect=RuntimeError("429 PerDay")),
            patch.object(parser, "parse_exam_pdf_legacy", return_value=scoped_legacy) as mock_legacy,
        ):
            res = parser.parse_exam_pdf_batch(b"dummy", start_page=1, end_page=5, total_pages=20)
            self.assertEqual(res["extractionEngine"], "legacy")
            self.assertIn("429 PerDay", res["fallbackReason"])
            mock_legacy.assert_called_once_with(b"dummy", page_range=(1, 5))


if __name__ == "__main__":
    unittest.main()
