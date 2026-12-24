# Fase 2.5: Ajuste de Recorte (1%) e Suporte a Questões Discursivas

## Objetivo

1. Ajustar a margem de recorte de figuras e tabelas no `pdfReaderWorker` para `1%` (`pad_ratio = 0.01`).
2. Habilitar o suporte a **Questões Discursivas** (redações, estudos de caso e questões abertas) de ponta a ponta:
   - Extração automática pela IA, incluindo vínculo com **múltiplos textos motivadores/de apoio** (ex: `Texto I`, `Texto II`, `Texto III`).
   - Persistência no banco de dados sem exigir alternativas nem gabarito objetivo.
   - Cadastro, revisão e exibição no frontend com identificação clara (`Discursiva`) e acesso a todos os textos de apoio vinculados.
   - O módulo de correção de questões discursivas será tratado em uma fase futura.

## 1. Worker Python (`pdfReaderWorker`)

- `ai/image_cropper.py`: `pad_ratio = 0.01` (1% de folga antes do auto-trim).
- `ai/schemas.py`: novos campos em `AIQuestion`: `question_type` (`"OBJECTIVE"` | `"DISCURSIVE"`) e `textual_reference_ids: List[str]`.
- `ai/prompts.py`: instruir a extração de provas discursivas, redações e estudos de caso com `question_type="DISCURSIVE"`, `alternatives=[]` e todos os textos motivadores vinculados em `textual_reference_ids`.
- `ai/stitcher.py`: mapear `questionType` e `textualReferenceIndices` (mantendo `textualReferenceIndex` com o primeiro índice para retrocompatibilidade).

## 2. Banco de Dados e Backend (`backend`)

- Migration `V76__add_question_type_and_multiple_references.sql`:
  - Adiciona `question_type VARCHAR(20) NOT NULL DEFAULT 'OBJECTIVE'` em `question`.
  - Cria tabela `question_textual_reference (question_id, textual_reference_id, display_order)` e faz backfill de `question.textual_reference_id`.
- Enum `QuestionType { OBJECTIVE, DISCURSIVE }`.
- `TestService` e `QuestionService`: dispensam validação de mínimo de 2 alternativas quando `questionType == DISCURSIVE`.
- `ExamImportQueueService.mergeBatchResults`: propaga `questionType` e `textualReferenceIndices` entre blocos.

## 3. Frontend (`frontend`)

Seguindo integralmente as regras do `AGENTS.md`:
- Seletor de tipo (**Objetiva** vs **Discursiva**) e seleção múltipla de textos de apoio no `CreateTestWizardModal.tsx`.
- Botão para adicionar questão discursiva manualmente no wizard.
- Badge `Discursiva` no `CreateTestWizardModal.tsx`, `ExamProcessingMonitorModal.tsx` e `QuestionCard.tsx`, sem alerta de `"Sem gabarito"` e com acesso a todos os textos motivadores no `TextualReferenceDrawer`.

## Checklist da Fase 2.5

- [x] Reduzir `pad_ratio` para `0.01` em `image_cropper.py`.
- [x] Atualizar `schemas.py`, `prompts.py` e `stitcher.py` para questões `DISCURSIVE` e múltiplos `textualReferenceIndices`.
- [x] Criar migration `V76__add_question_type_and_multiple_references.sql`.
- [x] Adicionar `QuestionType` e relacionamento `textualReferences` em `Question.java`, DTOs, Mappers, `TestService`, `QuestionService` e `ExamImportQueueService`.
- [x] Atualizar `CreateTestWizardModal.tsx`, `ExamProcessingMonitorModal.tsx` e `QuestionCard.tsx` para questões discursivas e múltiplos textos de apoio.
- [x] Rodar testes unitários do worker, auditoria `AGENTS.md` e rebuild completo (`worker`, `app`, `frontend`).
