# Fase 2: Menu Flutuante Global, Estrela de IA Animada e Wizard Assíncrono

## Objetivo

Remover a espera síncrona travada no modal de criação de prova, permitindo que o usuário anexe a prova e o gabarito, inicie o processamento em segundo plano e acompanhe múltiplas provas em tempo real através de um **menu flutuante global** com o ícone de IA animado do Material UI e um **modal de visualização ao vivo das questões**.

## 1. Componente de Estrela de IA Animada

### [NEW] `frontend/src/components/common/AISparkleIcon.tsx`
- Utiliza o ícone nativo `AutoAwesomeIcon` do `@mui/icons-material/AutoAwesome`.
- Props: `animated?: boolean`, `fontSize?: 'small' | 'medium' | 'large'`, `sx?: SxProps<Theme>`.
- Quando `animated={true}`:
  - Aplica animação CSS (`@keyframes`) combinando pulso de brilho/escala (`1.0 -> 1.15 -> 1.0`), leve oscilação/rotação suave e `drop-shadow` em tom violeta/índigo (`#7c3aed` / `#a78bfa`), deixando imediatamente visível que a IA está trabalhando.

## 2. Contexto Global da Fila de Importação

### [NEW] `frontend/src/context/ExamImportContext.tsx`
- Registrado no `App.tsx` (dentro de `AuthProvider`).
- Estado gerenciado:
  - `jobs: ExamImportJobSummary[]`
  - `monitorOpen: boolean`
  - `selectedJobId: number | null`
  - `reviewJob: ExamImportJobDetail | null` (para abrir o `CreateTestWizardModal` já preenchido a partir de qualquer tela)
- **Polling inteligente**:
  - Consulta `GET /api/v1/tests/import-jobs/my` ao autenticar.
  - Ativa intervalo de `2500ms` **apenas enquanto existir algum job em `QUEUED` ou `PROCESSING`**.
  - Interrompe o polling automaticamente quando todos os jobs estiverem em `READY_FOR_REVIEW`, `COMPLETED` ou `FAILED`.

## 3. Menu Flutuante Global

### [NEW] `frontend/src/components/common/ExamProcessingFloatingWidget.tsx`
- Renderizado globalmente no [MainLayout.tsx](file:///home/felkng/Documents/personal_projects/olha_minha_questao/frontend/src/layouts/MainLayout.tsx), posicionado com `position: fixed`, `bottom: 24`, `right: 24`, `zIndex: 1300`.
- Visível sempre que houver jobs em `QUEUED`, `PROCESSING` ou `READY_FOR_REVIEW` não descartados.
- **Visual à primeira vista**:
  - `<AISparkleIcon animated={isProcessingWithAi} />` (ou ícone clássico quando em fallback legado).
  - Título da prova principal em processamento (truncado com ellipsis) + chip `+N na fila` quando houver múltiplos jobs.
  - `LinearProgress` com `variant="determinate"` mostrando o progresso contínuo e o valor numérico em porcentagem (`64%`).
  - Indicador visual de concluído (`Pronta para revisão`) quando atingir `100%`.
- **Interação**: clicar em qualquer área do card flutuante abre o `ExamProcessingMonitorModal`.

## 4. Modal de Monitoramento e Questões ao Vivo

### [NEW] `frontend/src/components/crud/ExamProcessingMonitorModal.tsx`
- Dividido em duas áreas (responsivo):
  1. **Fila de Processamento**:
     - Lista todos os jobs com status, modo de leitura (`Leitura com IA` vs `Leitor Clássico`, sem expor nomes técnicos de modelos conforme `AGENTS.md`), barra de progresso e porcentagem.
     - Controles de **prioridade** (botões `Subir prioridade` / `Descer prioridade` chamando `PATCH /api/v1/tests/import-jobs/{id}/priority`) para jobs em `QUEUED`.
     - Botão **Cancelar** para jobs em andamento/fila.
     - Botão principal **"Revisar e Salvar Prova"** quando o status for `READY_FOR_REVIEW`.
  2. **Prévia das Questões em Tempo Real**:
     - Ao selecionar um job, consulta `GET /api/v1/tests/import-jobs/{id}` (atualizando enquanto o job estiver em `PROCESSING`).
     - Exibe contador (`24 questões extraídas até o momento · Bloco 2 de 4`) e lista renderizada com `FormattedText` mostrando enunciado, imagens recortadas, tabelas, blocos de código e alternativas à medida que chegam!

## 5. Adaptação do `CreateTestWizardModal.tsx`

- **Modo Manual (`creationMode === 'manual'`)**: preservado 100% como funciona hoje (permite criar provas personalizadas sem anexar PDFs).
- **Modo PDF (`creationMode === 'pdf'`)**:
  - Step 0 passa a oferecer área de upload para:
    - **PDF da Prova** (obrigatório)
    - **PDF do Gabarito** (opcional, já enviado junto no mesmo job!)
  - Botão de ação no Step 0 muda para **"Iniciar Processamento em Segundo Plano"**.
  - Ao clicar: enfileira via `enqueueImportJob(...)`, fecha o modal imediatamente e exibe feedback apontando para o menu flutuante.
- **Modo Revisão de Job Concluído**:
  - Aceita prop opcional `initialJob?: ExamImportJobDetail`.
  - Quando aberto a partir de um job `READY_FOR_REVIEW`, pré-carrega metadados, textos de apoio, questões e gabarito já associado, iniciando diretamente no **Step 1 (Questões)** para o usuário revisar e clicar em salvar (que também chama `POST /api/v1/tests/import-jobs/{id}/complete`).

## Checklist da Fase 2

- [x] Criar `AISparkleIcon.tsx` usando `AutoAwesomeIcon` do Material UI com animação CSS.
- [x] Adicionar tipos e funções de API em `frontend/src/types/index.ts` e `frontend/src/services/api.ts`.
- [x] Criar `ExamImportContext.tsx` e registrá-lo no `App.tsx`.
- [x] Criar `ExamProcessingFloatingWidget.tsx` e integrá-lo no `MainLayout.tsx`.
- [x] Criar `ExamProcessingMonitorModal.tsx` com controle de prioridade e prévia ao vivo das questões.
- [x] Atualizar `CreateTestWizardModal.tsx` para envio assíncrono (prova + gabarito) e abertura a partir de um job pronto.
- [x] Validar build TypeScript/Vite (`npm run build`).

## Critérios de Aceite

1. O usuário consegue anexar prova + gabarito no Step 0, iniciar o processamento e continuar navegando por outras páginas enquanto o menu flutuante exibe a estrela animada, o título da prova e a porcentagem.
2. Clicar no menu flutuante abre o modal exibindo as questões sendo preenchidas conforme os blocos terminam.
3. É possível enfileirar 2 ou mais provas, alterar a prioridade na fila e abrir qualquer prova concluída para revisão e salvamento final.
4. Criar uma prova manual sem PDF continua funcionando exatamente como antes.
