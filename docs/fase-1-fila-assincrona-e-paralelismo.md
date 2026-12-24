# Fase 1: Velocidade de Extração e Fila Assíncrona com Prioridade

## Objetivo

Reduzir drasticamente o tempo de extração de PDFs (de >3 minutos para ~20 a 45 segundos) e substituir o bloqueio síncrono por uma **fila assíncrona persistida no PostgreSQL**, permitindo processar múltiplas provas simultaneamente, controlar prioridade na fila e salvar progresso parcial bloco a bloco.

## 1. Otimizações no `pdfReaderWorker`

### 1.1 Redução de Latência no Gemini (`ai/config.py` e `ai/gemini_extractor.py`)
- Configurar `thinking_budget=0` no `GenerateContentConfig` (via `types.ThinkingConfig(thinking_budget=0)` quando suportado pelo SDK) para evitar raciocínio estendido desnecessário em transcrição visual.
- Ajustar padrões:
  - `AI_PAGES_PER_BATCH`: `3` (média de 8 a 12 questões por bloco).
  - `AI_MAX_WORKERS`: `3` (execução paralela de blocos com controle de taxa seguro).
  - `AI_MIN_REQUEST_INTERVAL_SECONDS`: `1.0`.
- Criar função modular:
  - `get_pdf_page_count(pdf_bytes: bytes) -> int`
  - `parse_exam_pdf_page_range(pdf_bytes: bytes, start_page: int, end_page: int) -> Dict[str, Any]`
    - Renderiza apenas o intervalo `[start_page, end_page]` (1-indexado, inclusivo).
    - Executa Gemini (com fallback `gemini-3.5-flash` -> `gemini-3.5-flash-lite` -> legado no intervalo se necessário).
    - Recorta imagens em alta resolução apenas das páginas daquele bloco.

### 1.2 Novos Endpoints Internos (`pdfReaderWorker/main.py`)
- `POST /inspect-pdf` (multipart `file`):
  - Retorna `{ "totalPages": 20, "fingerprint": { ... } }` em <500ms.
- `POST /parse-exam-batch` (multipart `file` + query params `start_page`, `end_page`):
  - Retorna `{ "questions": [...], "textualReferences": [...], "detectedTitle": ..., "extractionEngine": "ai"|"legacy", "extractionModel": ..., "fallbackReason": ... }`.

## 2. Persistência da Fila no PostgreSQL (`backend`)

### 2.1 Migration `V75__create_exam_import_job_and_answer_key_cache.sql`
```sql
CREATE TABLE exam_import_job (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT REFERENCES app_user(id) ON DELETE SET NULL,
    test_name VARCHAR(255) NOT NULL,
    year INTEGER NOT NULL,
    origin_id BIGINT REFERENCES origin(id) ON DELETE SET NULL,
    area_id BIGINT REFERENCES area(id) ON DELETE SET NULL,
    description TEXT,
    is_public BOOLEAN NOT NULL DEFAULT TRUE,
    status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    priority INTEGER NOT NULL DEFAULT 5,
    progress_percent INTEGER NOT NULL DEFAULT 0,
    completed_batches INTEGER NOT NULL DEFAULT 0,
    total_batches INTEGER NOT NULL DEFAULT 0,
    total_pages INTEGER NOT NULL DEFAULT 0,
    extraction_engine VARCHAR(32),
    extraction_model VARCHAR(120),
    fallback_reason TEXT,
    exam_pdf_path TEXT NOT NULL,
    answer_key_pdf_path TEXT,
    exam_file_name VARCHAR(255),
    answer_key_file_name VARCHAR(255),
    fingerprint_json TEXT,
    partial_result_json TEXT,
    answer_key_json TEXT,
    error_message TEXT,
    created_test_id BIGINT REFERENCES test(id) ON DELETE SET NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_exam_import_job_user_status ON exam_import_job(user_id, status);
CREATE INDEX idx_exam_import_job_queue_order ON exam_import_job(status, priority DESC, created_at ASC);

CREATE TABLE answer_key_cache (
    id BIGSERIAL PRIMARY KEY,
    file_hash VARCHAR(64) NOT NULL UNIQUE,
    payload_json TEXT NOT NULL,
    extraction_engine VARCHAR(32),
    extraction_model VARCHAR(120),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
```

### 2.2 Estados do Job (`ExamImportJobStatus`)
- `QUEUED`: aguardando slot na fila.
- `PROCESSING`: blocos sendo extraídos pelo `pdfReaderWorker`.
- `READY_FOR_REVIEW`: extração concluída (prova + gabarito opcional), pronto para o usuário revisar e salvar no wizard.
- `COMPLETED`: usuário salvou a prova definitiva (`created_test_id` preenchido).
- `FAILED`: erro irrecuperável (mensagem em `error_message`).
- `CANCELLED`: cancelado pelo usuário.

### 2.3 Orquestrador (`ExamImportQueueService.java`)
- Salva os arquivos enviados em `storage/imports/job_<id>/exam.pdf` e `answer_key.pdf`.
- `ThreadPoolTaskExecutor` dedicado (`corePoolSize=2`, `maxPoolSize=3`) consome a fila respeitando `priority DESC, created_at ASC`.
- Para cada job:
  1. Chama `POST /inspect-pdf` para descobrir `totalPages` e salvar `fingerprint_json`.
  2. Divide `1..totalPages` em blocos de 3 páginas (`total_batches`).
  3. Dispara blocos em paralelo (`CompletableFuture` com concorrência máxima de 3 blocos por job).
  4. A cada bloco finalizado:
     - Consolida as questões/textos no `partial_result_json` (ordenados por bloco).
     - Atualiza `completed_batches` e `progress_percent` no PostgreSQL (0% a 85% para prova; 85% a 100% para gabarito quando presente).
     - Verifica se o job foi `CANCELLED` antes de iniciar novos blocos.
  5. Se houver `answer_key_pdf_path`, processa o gabarito (usando `answer_key_cache` se disponível) e grava em `answer_key_json`.
  6. Marca o job como `READY_FOR_REVIEW` (`progress_percent = 100`).

### 2.4 Endpoints REST (`TestController.java`)
- `POST /api/v1/tests/import-jobs`: enfileira novo job (multipart: `examFile`, opcional `answerKeyFile`, campos de metadados e `priority`). Retorna `202 Accepted` com `ExamImportJobSummaryDTO`.
- `GET /api/v1/tests/import-jobs/my`: lista jobs do usuário logado (ordenados por ativos primeiro, prioridade e data).
- `GET /api/v1/tests/import-jobs/{id}`: retorna detalhes completos incluindo `partialResult` (questões já extraídas até o momento) e `answerKeyResult`.
- `PATCH /api/v1/tests/import-jobs/{id}/priority`: altera prioridade (`priority: number`) de um job em `QUEUED`.
- `POST /api/v1/tests/import-jobs/{id}/complete`: marca o job como `COMPLETED` associando `createdTestId`.
- `DELETE /api/v1/tests/import-jobs/{id}`: cancela job em andamento/fila ou remove job concluído da lista.

## Checklist da Fase 1

- [x] Adicionar `thinking_budget=0` e `parse_exam_pdf_page_range` no `pdfReaderWorker`.
- [x] Criar endpoints `/inspect-pdf` e `/parse-exam-batch` no `pdfReaderWorker/main.py`.
- [x] Criar migration `V75__create_exam_import_job_and_answer_key_cache.sql`.
- [x] Criar entidades `ExamImportJob`, `ExamImportJobStatus`, `AnswerKeyCache` e repositórios.
- [x] Implementar `ExamImportQueueService` com paralelismo de blocos e atualização incremental de progresso.
- [x] Expor endpoints `/api/v1/tests/import-jobs/*` no `TestController`.
- [x] Escrever testes unitários no worker (`test_ai_extractor.py`) e no backend (`ExamImportQueueServiceTest`).

## Critérios de Aceite

1. Uma prova de 20 páginas conclui em menos de 1 minuto (quando a API do Google estiver estável), com progresso incremental visível no banco a cada bloco de 3 páginas.
2. É possível enfileirar 2 provas simultaneamente e alterar a prioridade da segunda antes dela iniciar.
3. Cancelar um job em `QUEUED` ou `PROCESSING` interrompe os blocos restantes sem afetar outros jobs.
