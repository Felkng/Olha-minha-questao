# AGENTS.md

Regras obrigatórias para agentes de IA que atuam neste repositório.

## Regra de Interface (Front-end sem Detalhes Técnicos)

- **Nunca expor escolhas técnicas na interface do usuário (front-end).**
  - Nomes de modelos de IA, provedores, bibliotecas, técnicas internas ou infraestrutura **não devem aparecer** em textos visíveis ao usuário (labels, badges, alertas, mensagens de erro, tooltips ou placeholders).
  - **Exemplos proibidos na UI**:
    - `"Leitura por IA ativa (gemini-3.5-flash)"` -> usar `"Leitura por IA ativa"`
    - `"Analisando a prova com IA (Gemini)..."` -> usar `"Analisando a prova com IA..."`
    - `"Leitor Clássico (Regex / OCR)"` -> usar `"Leitor Clássico"`
    - `"Verifique se o Worker está ativo"` -> usar `"Não foi possível processar o arquivo no momento. Tente novamente em instantes."`
    - Nomes como `Gemini`, `OpenAI`, `Regex`, `OCR`, `PDFium`, `pdfplumber`, `Worker`, `FastAPI`, `Spring`, `PostgreSQL`, `Redis`, `API Key`, etc.
- **Revisão obrigatória em toda alteração de front-end**:
  - Antes de finalizar qualquer tarefa que toque em `frontend/`, sempre revisar os arquivos alterados (e textos adjacentes) procurando termos técnicos vazados para o usuário final e substituí-los por linguagem natural de produto.
- **Logs e metadados internos**:
  - Detalhes técnicos (como nome do modelo ou motivo técnico de erro) podem continuar existindo nos logs do backend/worker e em campos internos para diagnóstico, mas nunca devem ser renderizados literalmente para o usuário final na interface.
