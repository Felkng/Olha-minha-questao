# Fase 4: Soft-Delete, Fingerprint por Regex, Match Fuzzy e Clonagem de Provas

## Objetivo

Evitar desperdício de processamento de IA quando uma mesma prova é enviada novamente (seja após ter sido deletada, seja por outro usuário, inclusive se a prova original for privada), preservando provas e questões com **pseudo-delete (soft-delete)** e usando **comparação fuzzy rápida** baseada em metadados extraídos por texto e regex.

## 1. Modelo de Dados e Soft-Delete

### 1.1 Migration `V77__add_soft_delete_and_fingerprint_to_test_and_question.sql`
```sql
ALTER TABLE test
    ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN deleted_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN source_file_hash VARCHAR(64),
    ADD COLUMN exam_code VARCHAR(120),
    ADD COLUMN fingerprint_title TEXT,
    ADD COLUMN fingerprint_banca VARCHAR(120),
    ADD COLUMN fingerprint_text_signature TEXT,
    ADD COLUMN source_test_id BIGINT REFERENCES test(id) ON DELETE SET NULL;

CREATE INDEX idx_test_deleted ON test(deleted);
CREATE INDEX idx_test_source_file_hash ON test(source_file_hash);

ALTER TABLE question
    ADD COLUMN deleted BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN deleted_at TIMESTAMP WITH TIME ZONE;

CREATE INDEX idx_question_deleted ON question(deleted);
```

### 1.2 Comportamento do Pseudo-Delete (`TestService.java` e `QuestionService.java`)
- Ao excluir uma prova (`TestService.delete(id, userId, deleteQuestions)`):
  - **Não** executa `DELETE` físico em `test` nem em `question`.
  - Marca `test.deleted = true` e `test.deletedAt = Instant.now()`.
  - Marca todas as questões pertencentes à prova com `question.deleted = true` e `question.deletedAt = Instant.now()`, preservando `question.test_id`, alternativas, imagens e textos de apoio intactos no banco.
- **Isolamento nas consultas ativas**:
  - Todas as listagens normais de provas (`findTestCards`, `findAll`, `findById`, estatísticas, busca) e questões (`QuestionRepository`, `QuestionService`) filtram estritamente `deleted = false`.
  - O usuário final enxerga a prova e suas questões como normalmente excluídas, enquanto o motor de similaridade consegue consultá-las para reaproveitamento.

## 2. Extração Rápida de Fingerprint via Texto e Regex

### [NEW] `pdfReaderWorker/fingerprint.py`
Executado em <500ms sem chamar nenhum modelo de IA (usando `pdfplumber` + regex, com fallback leve para as 2 primeiras páginas via OCR apenas se for PDF 100% escaneado):
- `fileHash`: SHA-256 dos bytes do PDF.
- `examCode`: regex para códigos de concurso/caderno (`CP-T/\d+`, `PROVA\s*\d+`, `EDITAL\s*[\d/]+`, `CADERNO\s+[A-Z0-9]+`).
- `detectedTitle`: título/cargo principal extraído das primeiras páginas.
- `detectedYear`: ano (4 dígitos entre `1990` e `2035`) detectado no cabeçalho/capa.
- `detectedBanca`: detecção por lista de bancas brasileiras (`CESGRANRIO`, `FGV`, `FCC`, `CEBRASPE`, `CESPE`, `VUNESP`, `IBFC`, `IDECAN`, `QUADRIX`, `AOCP`, `FUNDATEC`, `FUVEST`, `ENEM`, `MARINHA`, `EXÉRCITO`, `ITA`, `IME`).
- `detectedColor`: cor do caderno (`AMARELA`, `AZUL`, `BRANCA`, `VERDE`, `ROSA`, `CINZA`, `CINZENTA`).
- `questionCountEstimate`: contagem rápida via regex de marcadores de questão.
- `textSignature`: concatenação normalizada (sem acentos, minúscula, sem stopwords curtas) dos primeiros ~120 tokens das questões iniciais (ex: Q1 a Q3), robusta contra renomeação de arquivo ou pequenas diferenças de metadados.

Integrado no endpoint `POST /inspect-pdf` do `pdfReaderWorker`.

## 3. Motor de Similaridade Fuzzy e Clonagem (`backend`)

### [NEW] `ExamSimilarityService.java`
- **`POST /api/v1/tests/check-similar`** (multipart `file` + metadados opcionais `name`, `year`, `originName`):
  1. Chama `/inspect-pdf` no worker para obter o fingerprint do PDF enviado.
  2. Busca todas as provas do banco (incluindo `deleted = true` e `isPublic = false`) que possuam fingerprint ou questões salvas.
  3. Calcula pontuação de compatibilidade (`0` a `100`):
     - Mesmo `source_file_hash` -> **100%** (match exato).
     - Caso contrário, calcula score fuzzy ponderado:
       - Similaridade de `textSignature` (coeficiente Jaccard + Dice sobre tokens normalizados): **55%**
       - Similaridade de `fingerprintTitle` / `name` (Levenshtein normalizado): **20%**
       - Match de `examCode`: **15%**
       - Match de `year` e `banca`: **10%**
  4. Retorna lista ordenada de candidatos com `score >= 75` contendo apenas dados seguros (sem expor identidade/notas de outro usuário):
     - `testId`, `name`, `year`, `originName`, `areaName`, `questionCount`, `similarityScore`, `status` (`ACTIVE_PUBLIC` | `ARCHIVED_DELETED` | `PRIVATE_MATCH`).

- **`POST /api/v1/tests/{sourceTestId}/clone`**:
  - Recebe os metadados desejados pelo usuário atual (`name`, `year`, `originId`, `areaId`, `isPublic`).
  - Clona em uma transação única todos os `TextualReference`, `Question` (mesmo que estejam com `deleted = true` na prova de origem), `Alternative`, `correctAlternative` e vínculos de `QuestionImage` / `AlternativeImage` para uma **nova prova independente** pertencente ao usuário atual, com `deleted = false` e `sourceTestId = sourceTest.id`.
  - Mantém a prova privada original intocada e isolada, dando ao novo usuário autonomia total para editar, responder ou excluir sua própria cópia sem afetar o criador original.

## 4. Experiência no Frontend (`CreateTestWizardModal.tsx`)

- No Step 0 (modo PDF), assim que o usuário clica em **"Processar Prova"** (ou ao selecionar o PDF):
  1. Chama `POST /api/v1/tests/check-similar` (<1s).
  2. Se encontrar prova similar (`score >= 75%`), exibe um card/alerta claro mostrando:
     - Nome, ano, banca, quantidade de questões e porcentagem de compatibilidade (ex: `96% compatível`).
     - Indicação discreta caso a prova venha do arquivo histórico (deletada) ou de uma prova existente.
     - Dois botões de ação:
       - **"Usar esta prova (instantâneo, sem IA)"**: chama `POST /api/v1/tests/{sourceTestId}/clone` e redireciona/abre a prova pronta em segundos.
       - **"Forçar novo processamento com IA"**: ignora o match e enfileira uma extração totalmente nova na fila assíncrona (Fase 1).
  3. Se o usuário salvar uma prova criada via fila de IA, o backend persiste automaticamente o `fingerprint` (`source_file_hash`, `exam_code`, `fingerprint_title`, `fingerprint_banca`, `fingerprint_text_signature`) na tabela `test` para futuros matches!

## Checklist da Fase 4

- [ ] Criar migration `V77__add_soft_delete_and_fingerprint_to_test_and_question.sql`.
- [ ] Atualizar entidades `Test` e `Question` e migrar `TestService.delete` / repositórios para soft-delete (`deleted = false` nas queries ativas).
- [ ] Criar `pdfReaderWorker/fingerprint.py` e integrá-lo ao `/inspect-pdf`.
- [ ] Implementar `ExamSimilarityService.java` (match exato + fuzzy + clonagem segura de provas ativas, deletadas ou privadas).
- [ ] Expor `POST /api/v1/tests/check-similar` e `POST /api/v1/tests/{sourceTestId}/clone` no `TestController`.
- [ ] Integrar o card de prova similar + opção de forçar IA no Step 0 do `CreateTestWizardModal.tsx`.
- [ ] Escrever testes unitários (`test_fingerprint.py`, `ExamSimilarityServiceTest`, atualização de `TestServiceTest`).

## Critérios de Aceite

1. Excluir uma prova oculta a prova e suas questões de todas as listagens, mas mantém os registros no PostgreSQL com `deleted = true`.
2. Reenviar o mesmo PDF (ou o mesmo conteúdo com nome diferente) detecta a prova deletada/privada com score >= 75% e oferece reaproveitamento instantâneo.
3. Clonar a prova gera uma cópia completa (questões, alternativas, gabaritos, textos de apoio e imagens) em menos de 2 segundos sem chamar a IA.
4. Clicar em "Forçar novo processamento com IA" ignora a cópia existente e dispara uma nova extração completa na fila assíncrona.
