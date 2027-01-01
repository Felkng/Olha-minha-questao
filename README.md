# Olha Minha Questão

![Live Demo](https://img.shields.io/badge/Live-olhaminhaquestao.com-2563EB?style=flat-square&logo=googlechrome&logoColor=white)
![Java 21](https://img.shields.io/badge/Java_21-Spring_Boot_4-6DB33F?style=flat-square&logo=springboot&logoColor=white)
![React](https://img.shields.io/badge/React_18-TypeScript-61DAFB?style=flat-square&logo=react&logoColor=black)
![Python](https://img.shields.io/badge/Python_3.11+-FastAPI-009688?style=flat-square&logo=fastapi&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL_16-Flyway-4169E1?style=flat-square&logo=postgresql&logoColor=white)
![LLM](https://img.shields.io/badge/LLM-Google_Gemini-8E75B2?style=flat-square&logo=google&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?style=flat-square&logo=docker&logoColor=white)

Plataforma *full-stack* em produção para preparação de concursos públicos e vestibulares, integrando **Spring Boot**, **React/TypeScript** e um microsserviço **Python (FastAPI)** com **LLMs (Google Gemini)** para extração estruturada de provas e gabaritos em PDF, tutoria pedagógica sob demanda e correção automatizada de questões discursivas.

**[Acessar aplicação em produção](http://olhaminhaquestao.com/)** | **[Documentação técnica de IA](docs/README.md)**

---

## O Problema & A Solução

Transformar cadernos de provas e gabaritos em PDF em bancos de questões interativos costuma ser manual, lento e sujeito a erros de formatação — enquanto usar LLMs de forma ingênua gera custos altos e baixa previsibilidade.

O **Olha Minha Questão** resolve isso unindo processamento assíncrono, *fallbacks* determinísticos e camadas de cache em banco de dados para entregar uma experiência rápida, resiliente e economicamente viável para quem estuda.

---

## Arquitetura do Sistema

```mermaid
flowchart TD
    Client["🌐 Navegador (Client)"]
    Frontend["⚛️ Frontend (React 18 + Vite + MUI)\nPort: 3000"]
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

### Decisões de Engenharia & Otimização de Custo de IA

| Desafio em Produção | Solução Implementada |
| :--- | :--- |
| **Custo e latência na leitura de PDFs** | Processamento assíncrono via fila (`exam_import_job` no PostgreSQL) em blocos paralelos com controle de prioridade e progresso em tempo real. |
| **Chamadas duplicadas à LLM** | **Match Fuzzy (fingerprint)** detecta provas similares antes de acionar a IA (permitindo clonagem instantânea); gabaritos usam hash **SHA-256** em `answer_key_cache`; dicas são persistidas em `question.ai_hint`. |
| **Indisponibilidade da API externa** | *Fallback* automático no worker: caso a chave não esteja configurada ou ocorra falha temporária, a extração migra para o parser clássico com **PyMuPDF / OCR**. |
| **Abuso e controle de cota** | *Rate limit* em memória por usuário/IP e por funcionalidade (padrão: `1 req / 30s`), retornando HTTP `429 Too Many Requests` + header `Retry-After`. Respostas em cache não consomem cota. |
| **Evolução de esquema** | 79+ migrações versionadas com **Flyway** e validação estruturada das saídas da LLM com **Pydantic**. |

---

## Principais Funcionalidades

### Inteligência Artificial (LLMs via Google Gemini)
* **Extração de Provas e Gabaritos em PDF:** identificação de enunciados, alternativas, questões objetivas e discursivas, múltiplos textos de apoio e recorte automático de imagens incorporadas.
* **Dicas Pedagógicas (`ai-hint`):** guia de raciocínio sob demanda sem entregar a resposta correta, com cache persistido no banco.
* **Revisão de Erros (`ai-review-mistake`):** análise personalizada do distrator escolhido, passo a passo da resolução correta e ponto-chave para revisão.
* **Correção Discursiva (`ai-grade-discursive`):** avaliação estruturada com nota geral (0–100), **Gramática e Coesão**, **Conteúdo e Contexto**, pontos fortes e sugestões de melhoria — integrada tanto em questões avulsas quanto em simulados completos.

### Ecossistema de Estudos
* **Banco de Questões Avançado:** filtros combináveis (status de resposta, dificuldade, banca, área, matéria, ano, prova), Modo Estudo e suporte a múltiplos textos de referência em *Drawer*.
* **Simulados & Modo Prova:** cronômetro, salvamento de sessão em andamento, **Modo Foco**, correção automática e exportação de resultados em CSV.
* **Flashcards & Exportação em PDF:** organização em decks/pastas, repetição ativa e geração de apostilas/resumos em PDF via **OpenHTMLtoPDF**.
* **Lousa Interativa (Whiteboard):** canvas de desenho por questão com persistência no backend.
* **Analytics & Administração:** painel de estatísticas (taxa de acerto por área/matéria/banca, frequência diária combinada) e painel `/admin` com RBAC (`ADMIN` / `GENERAL`).

---

## Stack Tecnológica

| Camada | Tecnologias |
| :--- | :--- |
| **Frontend** | React 18, TypeScript, Vite, Material UI (MUI v6), Emotion, React Router v7, Axios |
| **Backend** | Java 21, Spring Boot 4.x, Data JPA, Validation, Flyway (79+ migrations), MapStruct, Lombok, OpenHTMLtoPDF |
| **AI & PDF Worker** | Python 3.11+, FastAPI, Uvicorn, Google Gemini (`google-genai`), PyMuPDF (`fitz`), Pydantic |
| **Banco & Infra** | PostgreSQL 16, Docker, Docker Compose, Nginx (proxy reverso e entrega estática) |

---

## Como Executar Localmente

### Pré-requisitos
* [Docker](https://docs.docker.com/get-docker/) e [Docker Compose](https://docs.docker.com/compose/)
* *(Opcional)* `GEMINI_API_KEY` para habilitar as funcionalidades de LLM (sem ela, o sistema usa o parser clássico)
* *(Opcional)* `make` para atalhos do [Makefile](Makefile)

### 1. Clone e configure o ambiente
```bash
git clone [https://github.com/Felkng/Olha-minha-questao.git](https://github.com/Felkng/Olha-minha-questao.git)
cd Olha-minha-questao
cp .env.example .env
```

Principais variáveis no `.env`:
```env
POSTGRES_DB=olha_minha_questao
POSTGRES_USER=postgres
POSTGRES_PASSWORD=postgres

GEMINI_API_KEY=sua_chave_gemini_aqui
GEMINI_MODEL=gemini-3.5-flash-lite
GEMINI_FALLBACK_MODEL=gemini-3.1-flash-lite
EXTRACTION_MODE=auto
AI_PAGES_PER_BATCH=5
AI_MAX_WORKERS=3

AI_RATE_LIMIT_ENABLED=true
AI_RATE_LIMIT_MAX_REQUESTS=1
AI_RATE_LIMIT_WINDOW_SECONDS=30
```

### 2. Suba os serviços e popule o banco
```bash
make up     # ou: docker compose up -d
make seed   # popula dados iniciais no PostgreSQL
```

### 3. Acesse as aplicações
* **Frontend:** [http://localhost:3000](http://localhost:3000)
* **Backend API:** [http://localhost:8080](http://localhost:8080)
* **AI & PDF Worker Docs:** [http://localhost:8001/docs](http://localhost:8001/docs)

---

## Documentação Complementar

<details>
<summary><b>Comandos do Makefile</b></summary>

| Comando | Descrição |
| :--- | :--- |
| `make up` / `make down` | Inicia ou remove os contêineres Docker |
| `make build` | Reconstrói as imagens e reinicia os serviços |
| `make logs` | Exibe logs unificados em tempo real |
| `make status` | Lista o status dos contêineres |
| `make seed` | Executa o script de carga inicial no PostgreSQL |
| `make mvn-test` | Executa testes unitários e de integração do backend |
| `make mvn-package` | Gera o artefato `.jar` de produção |
| `make frontend-dev` / `make frontend-build` | Roda dev server local ou valida build de produção |

</details>

<details>
<summary><b>Estrutura de Diretórios</b></summary>

```text
olha_minha_questao/
├── backend/                  # Spring Boot (Java 21) + Flyway (V1..V79, seed.sql)
│   ├── src/main/java/        # Controllers, Services, RateLimit, Repositories, DTOs, Mappers
│   ├── src/test/             # Testes automatizados e PDFs de exemplo
│   └── Dockerfile            # Multi-stage build
├── frontend/                 # React 18 (TypeScript + Vite + MUI)
│   ├── src/components/       # Modais CRUD, Admin, Auth, Lousa, IA, Notificações, Simulados
│   ├── src/context/          # AuthContext, ExamImportContext, NotificationContext
│   ├── src/pages/            # Páginas e roteamento SPA
│   └── Dockerfile            # Multi-stage build com Nginx
├── pdfReaderWorker/          # Microsserviço de IA e PDF (Python + FastAPI)
│   ├── ai/                   # Extrator Gemini, tutor, prompts, schemas e cropper
│   ├── fingerprint.py        # Assinatura de PDFs para detecção de provas similares
│   ├── parser.py             # Extrator clássico de fallback
│   └── main.py               # Endpoints FastAPI
├── docs/                     # Documentação técnica das fases de importação com IA
└── docker-compose.yml        # Orquestração dos 4 serviços
```

</details>

<details>
<summary><b>Principais Endpoints da API</b></summary>

| Método | Endpoint | Descrição |
| :--- | :--- | :--- |
| `POST` | `/api/v1/auth/login` \| `/register` | Autenticação e cadastro |
| `GET` | `/api/v1/users/{id}/profile` | Perfil, estatísticas e frequência diária |
| `PUT` | `/api/v1/users/{id}` | Atualização cadastral e administração |
| `GET` | `/api/v1/questions` | Listagem paginada com filtros dinâmicos (`answeredStatus`) |
| `POST` | `/api/v1/questions` | Criação manual de questões |
| `POST` | `/api/v1/questions/{id}/attempts` | Registro de tentativa de resposta |
| `POST` | `/api/v1/questions/{id}/ai-hint` | Dica com LLM (cache + rate limit) |
| `POST` | `/api/v1/questions/{id}/ai-review-mistake` | Revisão de erro com LLM (rate limit) |
| `POST` | `/api/v1/questions/{id}/ai-grade-discursive` | Correção discursiva com LLM (rate limit) |
| `POST` | `/api/v1/tests/import-jobs` | Enfileiramento assíncrono de PDF para extração com LLM |
| `POST` | `/api/v1/tests/check-similar` | Detecção de provas similares via fingerprint |
| `POST` | `/api/v1/tests/{id}/clone` | Clonagem instantânea sem chamada à LLM |
| `GET` | `/api/v1/tests/{id}/evaluation` | Modo simulado com textos de referência |
| `POST` | `/api/v1/tests/{id}/submit` | Submissão e avaliação completa (objetivas + discursivas) |
| `GET` | `/api/v1/flashcards` \| `/folders` | Gestão de flashcards, pastas e decks |
| `GET`/`PUT` | `/api/v1/questions/{id}/board` | Consulta e salvamento da lousa de raciocínio |

</details>

---

## Licença

Este projeto está sob a licença [MIT](LICENSE).

Desenvolvido por [Felipe Ferreira (Felkng)](https://github.com/Felkng).
