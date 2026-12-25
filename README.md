# 🎯 Olha Minha Questão

> Plataforma completa e moderna para gerenciamento, resolução de questões, execução de simulados, flashcards e tutoria com **Inteligência Artificial (LLMs)** voltada à preparação para concursos públicos e vestibulares.

## 📌 Sobre o Projeto

O **Olha Minha Questão** é um ecossistema projetado para otimizar o estudo para concursos e vestibulares. A plataforma combina um frontend moderno em **React/TypeScript**, um backend escalável em **Spring Boot (Java 21)** e um microsserviço dedicado em **Python (FastAPI)** integrado a **LLMs (Google Gemini)** para leitura inteligente de provas e gabaritos em PDF, geração de dicas pedagógicas, revisão de erros e correção automatizada de respostas discursivas.

Além dos recursos de IA, o sistema conta com **banco de questões com filtros avançados (incluindo respondidas e não respondidas)**, **simulados temporizados com modo foco**, **flashcards com decks e exportação de resumos em PDF**, **lousa interativa de raciocínio**, **estatísticas detalhadas de desempenho** e **painel administrativo completo**.

## 🤖 Inteligência Artificial & LLMs

O grande diferencial da plataforma está na integração nativa com **Large Language Models (LLMs)** via **Google Gemini** (`google-genai`), presente em quatro pilares principais:

### 📄 Leitura e Extração de Provas e Gabaritos em PDF com LLM
- **Extração Estruturada por LLM**: leitura automática de cadernos de provas em PDF identificando enunciados, alternativas, questões **objetivas e discursivas**, seções e múltiplos **textos de apoio**, com recorte automático de imagens incorporadas.
- **Fila Assíncrona e Processamento em Blocos Paralelos**: os PDFs são enfileirados em `exam_import_job` no PostgreSQL com controle de prioridade e processados em blocos paralelos com progresso em tempo real no widget flutuante.
- **Fallback Clássico Automático**: caso a chave de IA não esteja configurada ou ocorra indisponibilidade temporária, o worker realiza fallback para a extração clássica com PyMuPDF/OCR.
- **Gabaritos com Contexto e Cache Compartilhado**: extração de todos os cargos/cadernos de um gabarito em PDF em uma única chamada à LLM, com persistência por hash SHA-256 em `answer_key_cache` para reutilização instantânea sem novas chamadas externas.
- **Detecção de Provas Similares (Match Fuzzy)**: antes de acionar a LLM, o sistema compara a assinatura do PDF com provas já cadastradas e permite clonar instantaneamente a estrutura existente sem custo de IA.

### 💡 Dicas Inteligentes por Questão (`ai-hint`)
- Geração sob demanda de um **guia de raciocínio pedagógico** que orienta o estudante sobre como abordar a questão sem entregar diretamente a alternativa correta.
- **Cache persistido no banco (`question.ai_hint`)**: após gerada uma vez, a dica é servida instantaneamente nas próximas consultas sem consumir novas requisições à LLM.

### 🔍 Revisão Inteligente de Erros (`ai-review-mistake`)
- Ao errar uma questão objetiva, o estudante pode solicitar uma análise personalizada conduzida por LLM contendo:
  - **Por que sua escolha pode ter parecido correta** (análise do distrator).
  - **Como resolver corretamente** (raciocínio passo a passo até o gabarito).
  - **Ponto-chave para lembrar** em revisões futuras.

### ✍️ Correção Automatizada de Textos e Questões Discursivas (`ai-grade-discursive`)
- Avaliação estruturada de respostas discursivas e redações por LLM com base no enunciado e nos textos de apoio, retornando:
  - **Nota geral (0 a 100)**, além de notas separadas para **Gramática e Coesão** e **Conteúdo e Contexto**.
  - **Pontos fortes**, **correções gramaticais e de escrita**, **análise contextual** e **sugestões de melhoria**.
- Disponível tanto na resolução individual de questões (com histórico da última tentativa) quanto de forma integrada durante a submissão de simulados completos.

### 🛡️ Rate Limit e Proteção de Cota
- Controle em memória configurável (padrão de **1 requisição a cada 30 segundos por usuário e por IP**, contabilizado de forma independente para cada funcionalidade de IA).
- Respostas atendidas via cache no banco (dicas já geradas e gabaritos em `answer_key_cache`) não consomem a cota do usuário.
- Retorno padronizado com HTTP `429 Too Many Requests`, header `Retry-After` e notificação toast amigável no frontend.

> Para detalhes técnicos aprofundados sobre a arquitetura de importação assíncrona com IA, consulte [docs/README.md](docs/README.md).

## ✨ Outras Funcionalidades

### 📚 Banco de Questões e Filtros
- Busca e filtros combináveis por **Status (Já respondidas / Não respondidas)**, **Dificuldade**, **Tipo**, **Banca/Origem**, **Área de Conhecimento**, **Matéria**, **Ano**, **Prova** e **Questões Avulsas**.
- **Modo Estudo** e **Estudo Aleatório** respeitando todos os filtros ativos na busca.
- Suporte a múltiplos **Textos de Referência** compartilhados com visualizador em *Drawer* e formatação rica com imagens ampliáveis.

### ⏱️ Simulados & Modo Prova
- Provas completas com cronômetro, salvamento de sessão em andamento e alternância entre **Modo Completo** e **Modo Foco**.
- Correção automática de questões objetivas e discursivas, revisão detalhada de tentativas e **exportação de resultados em CSV**.

### 🗂️ Flashcards & Decks de Estudo
- Criação de flashcards individuais e organização em **Decks / Pastas** personalizados.
- Modo de prática com repetição ativa, cronômetro e métricas de acerto integradas ao perfil.
- **Exportação de Resumos em PDF** (layouts *Apostila/Resumo* e *Compacto*, com agrupamento por área/matéria e sumário opcional via OpenHTMLtoPDF).

### 🎨 Lousa Interativa de Raciocínio (Whiteboard)
- Canvas de desenho integrado por questão com caneta, cores, espessuras, borracha e persistência no backend.

### 📊 Painel de Estatísticas & Desempenho
- **Landing Page Interativa**: contadores em tempo real de questões, provas e usuários ativos.
- **Dashboard do Usuário**: taxa de acerto global e por área/matéria/banca, frequência diária combinada (questões + flashcards), ranking comparativo e histórico completo de simulados.

### 👤 Gestão de Usuários, Permissões & Experiência
- Controle de acesso baseado em papéis (`ADMIN` e `GENERAL`).
- Qualquer usuário logado pode cadastrar questões, provas, bancas e áreas; usuários deslogados são guiados por um modal para login ou criação de conta gratuita.
- **Painel Administrativo (`/admin`)**: gerenciamento de usuários com modal de edição completa (nome, e-mail, cargo, bloqueio e redefinição de senha sem exigir a senha atual), além de moderação de questões e provas.
- **Sistema Global de Notificações**: toasts no canto inferior direito com barra de progresso automática, pausa ao passar o mouse e fechamento manual.

## 🏗️ Arquitetura do Sistema

```mermaid
flowchart TD
    Client["🌐 Navegador (Client)"]
    Frontend["⚛️ Frontend (React + Vite + MUI)\nPort: 3000"]
    Backend["☕ Backend (Spring Boot + Java 21)\nPort: 8080"]
    Worker["🐍 AI & PDF Worker (Python + FastAPI)\nPort: 8001"]
    LLM["🤖 LLM API (Google Gemini)"]
    Database[("🐘 PostgreSQL 16\nFila, Cache e Dados\nPort: 5434")]

    Client -->|HTTP / Nginx Proxy| Frontend
    Frontend -->|API REST / JSON| Backend
    Backend -->|JPA / Flyway| Database
    Backend -->|HTTP / Multipart / JSON| Worker
    Worker -->|google-genai| LLM
```

## 🛠️ Tecnologias Utilizadas

### Frontend
- **React 18** com **TypeScript**
- **Vite** (build e servidor de desenvolvimento)
- **Material UI (MUI v6)** & Emotion (temas claro/escuro e componentes)
- **React Router v7**
- **Axios** (comunicação HTTP com interceptores)

### Backend
- **Java 21** & **Spring Boot 4.x** (Web MVC, Data JPA, Validation)
- **Flyway** (79+ migrações versionadas no PostgreSQL)
- **MapStruct** & **Lombok**
- **OpenHTMLtoPDF** (geração de apostilas/resumos de flashcards em PDF)

### AI & PDF Worker
- **Python 3.11+**, **FastAPI** & **Uvicorn**
- **Google Gemini (`google-genai`)** para extração de PDFs, dicas, revisão de erros e correção discursiva
- **PyMuPDF (`fitz`)** para renderização, recorte de imagens e fallback clássico
- **Pydantic** para validação estruturada das respostas da LLM

### Banco de Dados & Infraestrutura
- **PostgreSQL 16**
- **Docker** & **Docker Compose**
- **Nginx** (proxy reverso `/api/` e entrega do frontend em produção)

## 🚀 Como Executar

### Pré-requisitos
- [Docker](https://docs.docker.com/get-docker/) e [Docker Compose](https://docs.docker.com/compose/) instalados.
- *(Opcional)* Chave de API do Google Gemini (`GEMINI_API_KEY`) para habilitar os recursos de LLM.
- *(Opcional)* `make` para utilizar os atalhos do [Makefile](Makefile).

### Configuração de Variáveis de Ambiente (`.env`)

Crie um arquivo `.env` na raiz do projeto (baseado em `.env.example`) com as variáveis desejadas:

```env
# Banco de Dados
POSTGRES_DB=olha_minha_questao
POSTGRES_USER=postgres
POSTGRES_PASSWORD=postgres

# LLM / Inteligência Artificial (Worker)
GEMINI_API_KEY=sua_chave_gemini_aqui
GEMINI_MODEL=gemini-3.5-flash-lite
GEMINI_FALLBACK_MODEL=gemini-3.1-flash-lite
EXTRACTION_MODE=auto
AI_PAGES_PER_BATCH=5
AI_MAX_WORKERS=3
AI_MIN_REQUEST_INTERVAL_SECONDS=1.0

# Rate Limit das Rotas de IA (Backend)
AI_RATE_LIMIT_ENABLED=true
AI_RATE_LIMIT_MAX_REQUESTS=1
AI_RATE_LIMIT_WINDOW_SECONDS=30

# CORS
CORS_ALLOWED_ORIGINS=http://localhost:3000,http://localhost:5173
```

### Executando com Docker (Recomendado)

1. **Clone o repositório:**
   ```bash
   git clone https://github.com/Felkng/Olha-minha-questao.git
   cd Olha-minha-questao
   ```

2. **Inicie os serviços:**
   ```bash
   make up
   # ou: docker compose up -d
   ```

3. **Popule o banco com dados iniciais (Seed):**
   ```bash
   make seed
   # ou: docker compose exec -T db psql -U postgres -d olha_minha_questao < backend/src/main/resources/db/seed.sql
   ```

4. **Acesse as aplicações:**
   - **Frontend:** [http://localhost:3000](http://localhost:3000)
   - **Backend API:** [http://localhost:8080](http://localhost:8080)
   - **AI & PDF Worker Docs:** [http://localhost:8001/docs](http://localhost:8001/docs)

### ⚙️ Comandos do Makefile

| Comando | Descrição |
| :--- | :--- |
| `make up` | Inicia todos os serviços em segundo plano via Docker |
| `make down` | Para e remove os contêineres Docker |
| `make build` | Reconstrói as imagens e reinicia os serviços |
| `make logs` | Exibe os logs unificados em tempo real |
| `make status` | Lista o status dos contêineres |
| `make seed` | Executa o script de carga inicial no PostgreSQL |
| `make mvn-test` | Executa a suíte de testes unitários e de integração do backend |
| `make mvn-package` | Gera o artefato `.jar` de produção |
| `make frontend-dev` | Inicia o servidor local do frontend com Hot Reload |
| `make frontend-build` | Compila e valida o build de produção do frontend |

## 📂 Estrutura de Diretórios

```
olha_minha_questao/
├── backend/                  # Aplicação Spring Boot (Java 21)
│   ├── src/main/java/        # Controllers, Services, RateLimit, Repositories, DTOs, Mappers
│   ├── src/main/resources/   # Configurações e migrações Flyway (V1..V79, seed.sql)
│   ├── src/test/             # Testes automatizados e PDFs de exemplo
│   ├── Dockerfile            # Multi-stage Docker build do Spring Boot
│   └── pom.xml               # Dependências Maven
├── frontend/                 # Aplicação React (TypeScript + Vite + MUI)
│   ├── src/
│   │   ├── components/       # Modais CRUD, Admin, Auth, Lousa, IA, Notificações, Simulados
│   │   ├── context/          # AuthContext, ExamImportContext, NotificationContext
│   │   ├── pages/            # Páginas e roteamento SPA
│   │   ├── services/         # Cliente Axios e integração com a API
│   │   ├── theme/            # Paleta de cores e tema claro/escuro
│   │   └── types/            # Interfaces e tipos TypeScript
│   ├── Dockerfile            # Multi-stage build com Nginx
│   └── package.json          # Dependências Node.js
├── pdfReaderWorker/          # Microsserviço de IA e PDF (Python + FastAPI)
│   ├── ai/                   # Extrator Gemini, tutor (dica/revisão/correção), prompts, schemas, cropper
│   ├── fingerprint.py        # Assinatura de PDFs para detecção de provas similares
│   ├── parser.py             # Extrator clássico de fallback
│   ├── main.py               # Endpoints FastAPI
│   └── Dockerfile            # Container Python
├── docs/                     # Documentação técnica das fases de importação com IA
├── docker-compose.yml        # Orquestração dos 4 serviços
├── Makefile                  # Atalhos para comandos frequentes
└── README.md                 # Documentação principal do projeto
```

## 📡 Principais Endpoints da API

| Método | Endpoint | Descrição |
| :--- | :--- | :--- |
| `POST` | `/api/v1/auth/login` | Autenticação de usuário |
| `POST` | `/api/v1/auth/register` | Cadastro de novos usuários |
| `GET` | `/api/v1/users/{id}/profile` | Perfil, estatísticas e frequência diária do usuário |
| `PUT` | `/api/v1/users/{id}` | Atualização de dados cadastrais, senha e campos administrativos |
| `GET` | `/api/v1/questions` | Listagem paginada com filtros dinâmicos (incluindo `answeredStatus`) |
| `POST` | `/api/v1/questions` | Criação manual de questões |
| `POST` | `/api/v1/questions/{id}/attempts` | Registro de tentativa de resposta |
| `POST` | `/api/v1/questions/{id}/ai-hint` | Geração de dica com LLM (com cache e rate limit) |
| `POST` | `/api/v1/questions/{id}/ai-review-mistake` | Revisão personalizada de erro com LLM (com rate limit) |
| `POST` | `/api/v1/questions/{id}/ai-grade-discursive` | Correção de resposta discursiva com LLM (com rate limit) |
| `GET` | `/api/v1/tests` | Listagem de provas e simulados |
| `POST` | `/api/v1/tests/import-jobs` | Enfileiramento assíncrono de prova/gabarito em PDF para extração com LLM |
| `POST` | `/api/v1/tests/check-similar` | Verificação rápida de provas similares por fingerprint |
| `POST` | `/api/v1/tests/{id}/clone` | Clonagem instantânea de prova similar sem chamadas à LLM |
| `GET` | `/api/v1/tests/{id}/evaluation` | Modo simulado com questões e textos de referência |
| `POST` | `/api/v1/tests/{id}/submit` | Submissão e avaliação de simulado completo (objetivas + discursivas) |
| `GET` | `/api/v1/flashcards` | Listagem e gerenciamento de flashcards e sessões de estudo |
| `GET` | `/api/v1/folders` | Gerenciamento de pastas de questões, provas e decks de flashcards |
| `GET` | `/api/v1/questions/{id}/board` | Consulta da lousa de raciocínio da questão |
| `PUT` | `/api/v1/questions/{id}/board` | Salvamento dos traços da lousa de raciocínio |

## 📄 Licença

Este projeto está sob a licença [MIT](LICENSE).
