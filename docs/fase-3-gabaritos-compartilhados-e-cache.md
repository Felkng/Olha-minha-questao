# Fase 3: Gabaritos Compartilhados com Contexto e Cache Completo

## Objetivo

Resolver falhas de mapeamento em gabaritos compartilhados (que contêm vários cargos, áreas ou cores de caderno no mesmo PDF) e eliminar rechamadas desnecessárias à API do Google quando o usuário troca o cargo selecionado.

## 1. Contexto Rico da Prova no Prompt de Gabarito

### 1.1 Metadados Enviados ao `pdfReaderWorker`
Expandir `POST /parse-answer-key-pdf` (e a chamada interna feita pelo `ExamImportQueueService`) para aceitar parâmetros opcionais de contexto da prova:
- `prova_name`: seleção manual (se houver).
- `user_title`: título da prova digitado pelo usuário no wizard (ex: `"Analista de Sistemas - Desenvolvimento"`).
- `exam_detected_title`: cabeçalho/cargo detectado na própria prova PDF anexada (ex: `"PROVA 3 - ANALISTA DE SISTEMAS JÚNIOR - ÁREA INFRAESTRUTURA - AMARELA"`).
- `exam_banca`: nome da banca/origem selecionada pelo usuário (ex: `"CESGRANRIO"`).
- `exam_year`: ano da prova (ex: `2024`).
- `exam_question_count`: quantidade de questões extraídas da prova (ex: `40`).
- `exam_sections`: seções identificadas na prova (ex: `["LÍNGUA PORTUGUESA", "LÍNGUA INGLESA", "CONHECIMENTOS ESPECÍFICOS"]`).

### 1.2 Prompt Aprimorado (`pdfReaderWorker/ai/prompts.py`)
- Instruir o Gemini a cruzar **todos** os sinais de contexto (`user_title`, `exam_detected_title`, `exam_banca`, `exam_question_count`, `exam_sections`) com os títulos de tabela, colunas, códigos de prova e cores presentes no PDF do gabarito para definir com precisão o campo `selected_prova`.
- Combinar automaticamente blocos comuns (ex: *Conhecimentos Básicos Nível Superior*, questões 1 a 20) com o bloco específico do cargo (ex: *Prova 14 - Analista de Sistemas*, questões 21 a 70).

## 2. Extração Completa de Todos os Cargos em 1 Chamada

### 2.1 Expansão de Schema (`pdfReaderWorker/ai/schemas.py` e `stitcher.py`)
Adicionar em `AIAnswerKeyExtraction`:
```python
class AIProvaFullAnswers(BaseModel):
    prova_id: str
    prova_name: str
    answers: List[AIAnswerItem]
    section_answers: List[AISectionAnswers] = Field(default_factory=list)
```
- O modelo extrai **em uma única chamada** o gabarito completo de todos os cargos/cadernos presentes no documento em `all_provas_answers`, além de indicar `selected_prova` (o melhor match para a prova anexada).
- `format_answer_key_extraction` retorna:
  - `answers`: respostas da `selected_prova`.
  - `sectionAnswers`: seções da `selected_prova`.
  - `availableProvas`: lista `{ id, name }` de todos os cargos.
  - `selectedProva`: ID escolhido automaticamente.
  - `allProvasAnswers`: `Dict[prova_id, List[{ identifier, correctAlternative }]]`.
  - `allProvasSectionAnswers`: `Dict[prova_id, Dict[section, List[{ identifier, correctAlternative }]]]`.

## 3. Cache Persistente de Gabaritos no Backend

### 3.1 `AnswerKeyCache` (`ExamParserService.java` e `ExamImportQueueService.java`)
- Antes de enviar um PDF de gabarito ao `pdfReaderWorker`, calcular o hash `SHA-256` dos bytes do arquivo.
- Se o hash já existir em `answer_key_cache`:
  - Carregar o `payload_json` cacheado em **0ms**, sem chamar a API do Google.
  - Selecionar localmente o cargo mais compatível com o `provaName` / `userTitle` / `examDetectedTitle` informado!
- Se não existir no cache:
  - Chamar o worker uma única vez, salvar o JSON completo (com todos os cargos) em `answer_key_cache` e retornar o resultado.

## 4. Troca Instantânea de Cargo no Frontend

### [MODIFY] [CreateTestWizardModal.tsx](file:///home/felkng/Documents/personal_projects/olha_minha_questao/frontend/src/components/crud/CreateTestWizardModal.tsx)
- Armazenar `allProvasAnswers` e `allProvasSectionAnswers` retornados pelo backend.
- Quando o usuário alterar o `Select` de *"Caderno / Cargo Identificado no Gabarito"* (por exemplo, trocando de *Administrador* para *Analista de Sistemas*):
  - Verificar se `allProvasAnswers[novoId]` já está em memória.
  - Se sim: remapear todas as alternativas corretas das questões **instantaneamente no cliente, sem disparar nenhuma requisição HTTP ou chamada à IA**.
  - Somente se o gabarito tiver vindo do leitor legado (sem `allProvasAnswers`) manter o comportamento de reenvio ao backend.

## Checklist da Fase 3

- [ ] Atualizar `schemas.py`, `prompts.py`, `stitcher.py` e `gemini_extractor.py` para receber contexto da prova e retornar `allProvasAnswers` / `allProvasSectionAnswers`.
- [ ] Atualizar `ParsedAnswerKeyResponseDTO.java` e `ExamParserService.java` com cache por SHA-256 em `answer_key_cache` e seleção local de cargo.
- [ ] Atualizar `TestController.java` para aceitar os novos parâmetros de contexto opcionais no `/parse-answer-key-pdf`.
- [ ] Atualizar `frontend/src/types/index.ts`, `api.ts` e `CreateTestWizardModal.tsx` para troca instantânea de cargo sem chamar a IA novamente.
- [ ] Validar com testes unitários (`test_ai_extractor.py`) e teste real com gabarito compartilhado multi-cargos (`gabaritos.pdf` / `gabarito_definitivo.pdf`).

## Critérios de Aceite

1. Ao anexar uma prova junto com um gabarito compartilhado de múltiplos cargos, a IA seleciona automaticamente o cargo correto usando o título do usuário + cabeçalho da prova.
2. Ao trocar o cargo no dropdown do Step 2, a atualização das alternativas corretas acontece instantaneamente e os logs do `worker` confirmam **zero novas chamadas à API do Google**.
3. Enviar o mesmo PDF de gabarito novamente em outra prova reutiliza `answer_key_cache` sem custo de API.
