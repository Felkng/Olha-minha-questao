import os
import sys
import unittest
from unittest.mock import MagicMock, patch

sys.path.insert(0, os.path.dirname(__file__))

import fingerprint


class TestFingerprint(unittest.TestCase):
    def test_extract_pdf_fingerprint_extracts_metadata_and_signature(self):
        sample_page1 = """
        CONCURSO PUBLICO - CAMARA MUNICIPAL DE MARIANA/MG
        EDITAL 01/2025 - PROVA 3 - ANALISTA DE SISTEMAS
        Banca: INSTITUTO CONSULPLAN - Caderno AMARELA
        Questao 1: A trajetoria das mulheres no mercado de trabalho brasileiro.
        Questao 2: Analise a estrutura sintatica da oracao principal.
        """
        mock_page = MagicMock()
        mock_page.extract_text.return_value = sample_page1
        mock_pdf = MagicMock()
        mock_pdf.pages = [mock_page]
        mock_pdf.__enter__.return_value = mock_pdf

        with patch.object(fingerprint.pdfplumber, "open", return_value=mock_pdf):
            fp = fingerprint.extract_pdf_fingerprint(b"fake-exam-pdf-bytes")

        self.assertEqual(len(fp["fileHash"]), 64)
        self.assertEqual(fp["detectedBanca"], "CONSULPLAN")
        self.assertEqual(fp["detectedYear"], 2025)
        self.assertEqual(fp["detectedColor"], "AMARELA")
        self.assertIn("EDITAL", fp["examCode"] or "")
        self.assertIn("CAMARA", (fp["detectedTitle"] or "").upper())
        self.assertIn("trajetoria", fp["textSignature"])
        self.assertIn("mulheres", fp["textSignature"])
        self.assertGreaterEqual(fp["questionCountEstimate"], 2)


if __name__ == "__main__":
    unittest.main()
