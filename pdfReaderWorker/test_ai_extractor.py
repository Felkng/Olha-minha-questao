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
from ai.gemini_extractor import (
    _EmptyResponseError,
    _MaxTokensTruncatedError,
    _RecitationBlockedError,
    _extract_batch_with_split,
)
from ai.image_cropper import (
    crop_visual_region_from_image,
    hydrate_reference_text_from_pdf,
    materialize_question_images,
    materialize_reference_images,
)
from ai.prompts import build_exam_batch_user_prompt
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
from ai.textual_mapper import (
    AIQuestionReferenceMapping,
    AITextualMappingResponse,
    build_textual_mapping_payload,
    sanitize_mapping_response,
)


class TestAIConfig(unittest.TestCase):
    def test_should_use_ai_modes(self):
        with patch.dict(os.environ, {"EXTRACTION_MODE": "auto", "GEMINI_API_KEY": ""}, clear=False):
            self.assertFalse(should_use_ai(get_ai_config()))

        with patch.dict(os.environ, {"EXTRACTION_MODE": "auto", "GEMINI_API_KEY": "test-key"}, clear=False):
            cfg = get_ai_config()
            self.assertTrue(should_use_ai(cfg))
            self.assertEqual(cfg.pages_per_batch, 2)
            self.assertEqual(cfg.max_output_tokens, 65536)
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
        self.assertNotIn("data:image/png;base64,", q["enunciado"])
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

    def test_hydrate_reference_text_from_pdf_extracts_cropped_text_and_falls_back_when_scanned(self):
        class FakeCropped:
            def __init__(self, txt):
                self._txt = txt
            def extract_text(self):
                return self._txt

        class FakePage:
            width = 600.0
            height = 800.0
            def __init__(self, txt):
                self._txt = txt
            def crop(self, bbox):
                return FakeCropped(self._txt)
            def extract_text(self):
                return self._txt

        class FakePdf:
            def __init__(self, pages):
                self.pages = pages
            def __enter__(self):
                return self
            def __exit__(self, *args):
                pass

        refs = [
            {
                "id": "ref_1",
                "label": "TEXTO I",
                "content": None,
                "_page_number": 1,
                "_text_box_2d": [100, 50, 500, 950],
                "_visual_regions": [],
            },
            {
                "id": "ref_2",
                "label": "TEXTO II",
                "content": None,
                "_page_number": 2,
                "_text_box_2d": [100, 50, 500, 950],
                "_visual_regions": [],
            },
        ]

        fake_pdf = FakePdf([
            FakePage("Primeiro para-\ngrafo do texto.\n\nSegundo paragrafo."),
            FakePage(""),
        ])
        with patch("pdfplumber.open", return_value=fake_pdf):
            hydrate_reference_text_from_pdf(refs, b"fake-pdf")

        self.assertNotIn("_page_number", refs[0])
        self.assertNotIn("_text_box_2d", refs[0])
        self.assertEqual(refs[0]["content"], "Primeiro paragrafo do texto.\n\nSegundo paragrafo.")
        # Scanned page (empty text) falls back to visual region crop placeholder
        self.assertEqual(refs[1]["content"], "[[IMG_1]]")
        self.assertEqual(len(refs[1]["_visual_regions"]), 1)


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

    def test_stitch_normalizes_area_uppercase_and_strips_base64(self):
        batch = ExamBatchExtraction(
            questions=[
                AIQuestion(
                    identifier="5",
                    area="tecnologia da informacao",
                    section="CONHECIMENTOS ESPECIFICOS",
                    enunciado="Calcule $x^2 + 1$. ![lixo](data:image/png;base64,AAAA1111) Fim.",
                    alternatives=[
                        AIAlternative(identifier="A", text="$2$ data:image/jpeg;base64,BBBB2222"),
                        AIAlternative(identifier="B", text="$3$"),
                    ],
                )
            ]
        )
        result = stitch_exam_batches([batch])
        q = result["questions"][0]
        self.assertEqual(q["areaName"], "TECNOLOGIA DA INFORMACAO")
        self.assertNotIn("data:image/", q["enunciado"])
        self.assertIn("$x^2 + 1$", q["enunciado"])
        self.assertNotIn("data:image/", q["alternatives"][0]["text"])
        self.assertIn("$2$", q["alternatives"][0]["text"])

    def test_textual_mapper_payload_extracts_reference_images_and_sanitizes_indices(self):
        img = Image.new("RGB", (200, 120), color="white")
        buf = io.BytesIO()
        img.save(buf, format="PNG")
        b64_uri = "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode("ascii")

        refs = [
            {"id": "ref_1", "label": "TEXTO I", "title": "Tirinha", "mediaUrl": b64_uri, "content": f"![Tirinha]({b64_uri})"},
            {"id": "ref_2", "label": "TEXTO II", "title": "Artigo", "content": "Texto em prosa."},
        ]
        questions = [
            {"identifier": "1", "enunciado": "Sobre a tirinha, assinale:", "alternatives": []},
            {"identifier": "2", "enunciado": "Calcule 2 + 2.", "alternatives": []},
        ]

        compact, ref_images = build_textual_mapping_payload(questions, refs)
        self.assertEqual(len(ref_images), 1)
        self.assertEqual(ref_images[0][0], 0)
        self.assertTrue(compact["textual_references"][0]["hasAttachedImage"])
        self.assertNotIn("data:image/", compact["textual_references"][0]["content"])

        raw_resp = AITextualMappingResponse(
            mappings=[
                AIQuestionReferenceMapping(question_index=0, textual_reference_indices=[0, 0, 99]),
                AIQuestionReferenceMapping(question_index=1, textual_reference_indices=[]),
                AIQuestionReferenceMapping(question_index=5, textual_reference_indices=[1]),
            ]
        )
        sanitized = sanitize_mapping_response(raw_resp, num_questions=2, num_refs=2)
        self.assertEqual(
            sanitized,
            [
                {"questionIndex": 0, "textualReferenceIndices": [0]},
                {"questionIndex": 1, "textualReferenceIndices": []},
            ],
        )

    def test_build_exam_batch_user_prompt_includes_available_areas(self):
        prompt = build_exam_batch_user_prompt(
            [1, 2], 10, available_areas=["matematica", "LINGUA PORTUGUESA", "MATEMATICA"]
        )
        self.assertIn("AREAS JA CADASTRADAS NO SISTEMA", prompt)
        self.assertIn("- MATEMATICA", prompt)
        self.assertIn("- LINGUA PORTUGUESA", prompt)
        self.assertEqual(prompt.count("- MATEMATICA"), 1)

    def test_extract_batch_with_split_on_max_tokens(self):
        ai_cfg = AIConfig(
            api_key="fake-key",
            model="gemini-3.5-flash",
            fallback_model="gemini-3.5-flash-lite",
            extraction_mode="auto",
            pages_per_batch=2,
            max_output_tokens=65536,
            max_workers=1,
            min_request_interval_seconds=0.0,
            request_timeout_seconds=30,
            max_retries=0,
            render_scale_for_ai=2.0,
            render_scale_for_crop=3.5,
        )
        ext_p1 = ExamBatchExtraction(
            questions=[AIQuestion(identifier="1", enunciado="Q1", alternatives=[])]
        )
        ext_p2 = ExamBatchExtraction(
            questions=[AIQuestion(identifier="2", enunciado="Q2", alternatives=[])]
        )

        def fake_call(**kwargs):
            imgs = kwargs["page_images"]
            if len(imgs) > 1:
                raise _MaxTokensTruncatedError("MAX_TOKENS")
            return (ext_p1 if imgs[0][0] == 1 else ext_p2), "gemini-3.5-flash"

        with patch("ai.gemini_extractor._call_gemini_structured", side_effect=fake_call):
            exts, model = _extract_batch_with_split(
                client=object(),
                config=ai_cfg,
                batch_pages=[(1, b"p1"), (2, b"p2")],
                total_pages=2,
                available_areas=["MATEMATICA"],
            )
            self.assertEqual(len(exts), 2)
            self.assertEqual(exts[0].questions[0].identifier, "1")
            self.assertEqual(exts[1].questions[0].identifier, "2")
            self.assertEqual(model, "gemini-3.5-flash")

    def test_extract_batch_with_split_on_empty_response(self):
        ai_cfg = AIConfig(
            api_key="fake-key",
            model="gemini-3.5-flash",
            fallback_model="gemini-3.5-flash-lite",
            extraction_mode="auto",
            pages_per_batch=2,
            max_output_tokens=65536,
            max_workers=1,
            min_request_interval_seconds=0.0,
            request_timeout_seconds=30,
            max_retries=0,
            render_scale_for_ai=2.0,
            render_scale_for_crop=3.5,
        )
        ext_p1 = ExamBatchExtraction(
            questions=[AIQuestion(identifier="11", enunciado="Q11", alternatives=[])]
        )
        ext_p2 = ExamBatchExtraction(
            questions=[AIQuestion(identifier="12", enunciado="Q12", alternatives=[])]
        )

        def fake_call(**kwargs):
            imgs = kwargs["page_images"]
            if len(imgs) > 1:
                raise _EmptyResponseError("Resposta vazia recebida da API Gemini.")
            return (ext_p1 if imgs[0][0] == 5 else ext_p2), "gemini-3.5-flash"

        with patch("ai.gemini_extractor._call_gemini_structured", side_effect=fake_call):
            exts, model = _extract_batch_with_split(
                client=object(),
                config=ai_cfg,
                batch_pages=[(5, b"p5"), (6, b"p6")],
                total_pages=12,
                available_areas=["INFORMATICA"],
            )
            self.assertEqual(len(exts), 2)
            self.assertEqual(exts[0].questions[0].identifier, "11")
            self.assertEqual(exts[1].questions[0].identifier, "12")
            self.assertEqual(model, "gemini-3.5-flash")

    def test_extract_batch_recovers_from_recitation_with_split_and_higher_temperature(self):
        ai_cfg = AIConfig(
            api_key="fake-key",
            model="gemini-3.5-flash",
            fallback_model="gemini-3.5-flash-lite",
            extraction_mode="auto",
            pages_per_batch=2,
            max_output_tokens=65536,
            max_workers=1,
            min_request_interval_seconds=0.0,
            request_timeout_seconds=30,
            max_retries=0,
            render_scale_for_ai=2.0,
            render_scale_for_crop=3.5,
        )
        empty_cover = ExamBatchExtraction(detected_title="PROVA ANALISTA", questions=[], textual_references=[])
        page2_ext = ExamBatchExtraction(
            textual_references=[
                AITextualReference(
                    id="ref_1",
                    label="TEXTO I",
                    title="Texto I",
                    content="Texto de apoio.",
                    question_range_start=1,
                    question_range_end=5,
                )
            ],
            questions=[
                AIQuestion(
                    identifier="1",
                    enunciado="Segundo o Texto I...",
                    textual_reference_id="ref_1",
                    textual_reference_labels=["TEXTO I"],
                    alternatives=[],
                )
            ],
        )
        seen_temps = []

        def fake_call(**kwargs):
            imgs = kwargs["page_images"]
            temp = kwargs.get("temperature", 0.0)
            seen_temps.append((len(imgs), imgs[0][0], temp))
            if len(imgs) > 1:
                raise _RecitationBlockedError("RECITATION")
            if imgs[0][0] == 1 and temp == 0.0:
                raise _RecitationBlockedError("RECITATION")
            return (empty_cover if imgs[0][0] == 1 else page2_ext), "gemini-3.5-flash"

        with patch("ai.gemini_extractor._call_gemini_structured", side_effect=fake_call):
            exts, _ = _extract_batch_with_split(
                client=object(),
                config=ai_cfg,
                batch_pages=[(1, b"p1"), (2, b"p2")],
                total_pages=16,
            )
            self.assertEqual(len(exts), 2)
            self.assertEqual(exts[0].questions, [])
            self.assertEqual(exts[1].questions[0].identifier, "1")
            self.assertIn((1, 1, 0.2), seen_temps)

        stitched = stitch_exam_batches(exts)
        self.assertEqual(stitched["textualReferences"][0]["label"], "TEXTO I")
        self.assertEqual(stitched["textualReferences"][0]["questionRangeStart"], 1)
        self.assertEqual(stitched["textualReferences"][0]["questionRangeEnd"], 5)
        self.assertEqual(stitched["questions"][0]["textualReferenceLabels"], ["TEXTO I"])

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
            max_output_tokens=65536,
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
            max_output_tokens=65536,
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
            max_output_tokens=65536,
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
            max_output_tokens=65536,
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
                b"dummy",
                start_page=4,
                end_page=6,
                total_pages=12,
                config=ai_cfg,
                available_areas=None,
            )

    def test_parse_exam_pdf_batch_does_not_silently_fallback_to_legacy_when_ai_enabled(self):
        ai_cfg = AIConfig(
            api_key="fake-key",
            model="gemini-3.5-flash",
            fallback_model="gemini-3.5-flash-lite",
            extraction_mode="auto",
            pages_per_batch=2,
            max_output_tokens=65536,
            max_workers=2,
            min_request_interval_seconds=0.0,
            request_timeout_seconds=30,
            max_retries=0,
            render_scale_for_ai=2.0,
            render_scale_for_crop=3.5,
        )

        with (
            patch.object(parser, "get_ai_config", return_value=ai_cfg),
            patch.object(parser, "parse_exam_pdf_page_range_ai", side_effect=RuntimeError("503 UNAVAILABLE")),
            patch.object(parser, "parse_exam_pdf_legacy") as mock_legacy,
        ):
            with self.assertRaises(RuntimeError):
                parser.parse_exam_pdf_batch(b"dummy", start_page=1, end_page=2, total_pages=12)
            mock_legacy.assert_not_called()

    def test_parse_exam_pdf_batch_uses_scoped_legacy_when_legacy_mode_selected(self):
        legacy_cfg = AIConfig(
            api_key="",
            model="gemini-3.5-flash",
            fallback_model="gemini-3.5-flash-lite",
            extraction_mode="legacy",
            pages_per_batch=2,
            max_output_tokens=65536,
            max_workers=2,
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
            patch.object(parser, "get_ai_config", return_value=legacy_cfg),
            patch.object(parser, "parse_exam_pdf_legacy", return_value=scoped_legacy) as mock_legacy,
        ):
            res = parser.parse_exam_pdf_batch(b"dummy", start_page=1, end_page=2, total_pages=12)
            self.assertEqual(res["extractionEngine"], "legacy")
            mock_legacy.assert_called_once_with(b"dummy", page_range=(1, 2))


if __name__ == "__main__":
    unittest.main()
