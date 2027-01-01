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
