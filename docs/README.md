# Roteiro Incremental: Importação Assíncrona de Provas com IA

Este diretório organiza a evolução do pipeline de importação de provas e gabaritos do **Olha Minha Questão** em 4 fases incrementais e independentes de validação.

## Visão Geral da Arquitetura

```mermaid
flowchart TD
    W["Wizard (Step 0: Dados + Prova PDF + Gabarito PDF)"] --> FP["POST /api/v1/tests/check-similar (Fingerprint Regex <500ms)"]
    FP -->|"Match Fuzzy >= 75%"| SIM["Card: Prova similar encontrada (Usar instantaneamente ou Forcar IA)"]
    SIM -->|"Usar prova"| CLONE["POST /api/v1/tests/{id}/clone (Clona questoes/textos sem IA)"]
    FP -->|"Sem match ou Forcar IA"| ENQ["POST /api/v1/tests/import-jobs (Enfileira com prioridade)"]
    ENQ --> DB[("PostgreSQL: exam_import_job + answer_key_cache")]
    DB --> QSVC["ExamImportQueueService (Executor de Fila por Prioridade)"]
    QSVC -->|"Blocos paralelos (~10 questoes / 3 pags)"| WK["pdfReaderWorker (Gemini thinking_budget=0)"]
    WK -->|"Progresso parcial por bloco"| DB
    QSVC -->|"Gabarito com contexto da prova"| AKC["Cache de todos os cargos em answer_key_cache"]
    DB -->|"Polling leve (2.5s)"| FLT["ExamProcessingFloatingWidget (AutoAwesomeIcon Animado + %)"]
    FLT -->|"Clique"| MON["ExamProcessingMonitorModal (Fila + Prioridade + Questoes ao Vivo)"]
```

## Decisões Arquiteturais Consolidadas

1. **Fila persistida no PostgreSQL**: sem adicionar Redis, RabbitMQ ou Celery. Os jobs ficam em `exam_import_job` com controle de prioridade (`priority DESC, created_at ASC`) e sobrevivem a recarregamentos de página ou reinicialização do container.
2. **Aceleração da extração**: uso de `thinking_budget=0` no Gemini + divisão em blocos de ~3 páginas (~10 questões por bloco) processados em paralelo com controle de taxa seguro para o Free Tier.
3. **Ícone de IA no Frontend**: utilização do `AutoAwesomeIcon` nativo do Material UI (`@mui/icons-material/AutoAwesome`) envolvido em um componente leve com animação CSS de brilho/pulso e rotação suave.
4. **Gabaritos compartilhados sem retrabalho**: extração completa de todos os cargos/cadernos em 1 única chamada à IA com contexto da prova anexada + cache por hash SHA-256 em `answer_key_cache`.
5. **Reaproveitamento seguro de provas privadas ou deletadas**: soft-delete (`deleted = true`) em `test` e `question` e clonagem independente (`source_test_id`) para o usuário que enviar uma prova similar, mantendo privacidade e autonomia de edição.

## Fases de Implementação

| Fase | Documento | Escopo Principal | Status |
| :--- | :--- | :--- | :--- |
| **Fase 1** | [fase-1-fila-assincrona-e-paralelismo.md](./fase-1-fila-assincrona-e-paralelismo.md) | `thinking_budget=0`, blocos paralelos (~10 questões), fila `exam_import_job` com prioridade e progresso parcial | [x] Concluída |
| **Fase 2** | [fase-2-ui-flutuante-e-estrela-ia.md](./fase-2-ui-flutuante-e-estrela-ia.md) | `AISparkleIcon` (MUI animado), `ExamImportContext`, menu flutuante global, modal com questões ao vivo e wizard assíncrono | [x] Concluída |
| **Fase 2.5** | [fase-2.5-questoes-discursivas.md](./fase-2.5-questoes-discursivas.md) | Ajuste de recorte para 1%, questões discursivas (IA + backend + frontend) e vínculo com múltiplos textos de apoio | [x] Concluída |
| **Fase 3** | [fase-3-gabaritos-compartilhados-e-cache.md](./fase-3-gabaritos-compartilhados-e-cache.md) | Prompt de gabarito com contexto da prova, extração de todos os cargos em 1 chamada, `answer_key_cache` e troca instantânea | [x] Concluída |
| **Fase 4** | [fase-4-soft-delete-e-match-fuzzy.md](./fase-4-soft-delete-e-match-fuzzy.md) | Soft-delete em `test`/`question`, `fingerprint.py` por regex, `ExamSimilarityService` fuzzy e clonagem instantânea | [x] Concluída |

## Como Utilizar esta Documentação

1. Implemente uma fase por vez, seguindo a ordem numérica (Fase 1 -> Fase 2 -> Fase 3 -> Fase 4).
2. Ao concluir cada item de uma fase, marque o checkbox `[x]` no documento correspondente e atualize a tabela acima.
3. Só avance para a próxima fase após executar os testes e critérios de aceite listados no final do documento da fase atual.
