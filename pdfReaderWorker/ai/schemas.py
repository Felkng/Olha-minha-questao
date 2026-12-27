from typing import List, Optional
from pydantic import BaseModel, Field


class VisualRegion(BaseModel):
    page_number: int = Field(
        description="Numero absoluto da pagina no PDF (1-indexado) onde a figura/grafo/diagrama aparece."
    )
    box_2d: List[int] = Field(
        description=(
            "Coordenadas normalizadas [ymin, xmin, ymax, xmax] na escala de 0 a 1000 "
            "cobrindo exatamente a figura, grafo, diagrama ou tabela visual."
        )
    )
    kind: str = Field(
        default="figure",
        description="Tipo do elemento visual: 'figure', 'diagram', 'graph' ou 'table_image'.",
    )
    placeholder_id: Optional[str] = Field(
        default=None,
        description="Identificador opcional como 'IMG_1' usado no enunciado no formato [[IMG_1]].",
    )
    caption: Optional[str] = Field(
        default=None,
        description="Legenda curta da figura, se houver.",
    )


class AIAlternative(BaseModel):
    identifier: str = Field(
        description="Letra ou rotulo da alternativa em maiusculo (ex: A, B, C, D, E)."
    )
    text: str = Field(
        description=(
            "Texto completo da alternativa em Markdown (incluindo equacoes LaTeX $...$ quando houver), "
            "sem cabecalhos, rodapes, marcas d'agua ou imagens base64."
        )
    )
    visual_regions: List[VisualRegion] = Field(
        default_factory=list,
        description=(
            "Coordenadas de figuras, graficos, grafos ou diagramas que pertencem especificamente a esta alternativa "
            "(NUNCA use para equacoes ou texto)."
        ),
    )


class AIQuestion(BaseModel):
    identifier: str = Field(
        description="Numero da questao como string sem zeros a esquerda (ex: '1', '25') ou rotulo como 'Discursiva', 'Redacao', 'Discursiva 1'."
    )
    question_type: str = Field(
        default="OBJECTIVE",
        description="Tipo da questao: 'OBJECTIVE' para multipla escolha/Certo-Errado ou 'DISCURSIVE' para prova discursiva, redacao ou estudo de caso.",
    )
    area: Optional[str] = Field(
        default=None,
        description=(
            "Area do conhecimento ou disciplina principal da questao SEMPRE em MAIUSCULAS (UPPERCASE). "
            "Quando uma lista de areas cadastradas for fornecida, priorize reutilizar exatamente um nome dessa lista "
            "(ex: 'LINGUA PORTUGUESA', 'MATEMATICA', 'TECNOLOGIA DA INFORMACAO', 'DIREITO CONSTITUCIONAL')."
        ),
    )
    section: Optional[str] = Field(
        default=None,
        description=(
            "Secao ou disciplina da questao em maiusculo conforme aparece na prova "
            "(ex: 'LINGUA PORTUGUESA', 'LINGUA INGLESA', 'CONHECIMENTOS ESPECIFICOS', 'PROVA DISCURSIVA')."
        ),
    )
    enunciado: str = Field(
        description=(
            "Enunciado completo em Markdown (**negrito**, *italico*, <u>sublinhado</u>, "
            "<sup>/<sub>, blocos ```lang```, tabelas Markdown e equacoes LaTeX $...$ / $$...$$). "
            "NUNCA inclua imagens base64 (data:image/...)."
        )
    )
    alternatives: List[AIAlternative] = Field(
        default_factory=list,
        description=(
            "Lista completa e ordenada de TODAS as alternativas da questao encontradas neste lote "
            "(vazia apenas para questoes DISCURSIVE)."
        ),
    )
    textual_reference_id: Optional[str] = Field(
        default=None,
        description="ID do texto de apoio principal (ex: 'ref_1') caso a questao faca referencia a um texto extraido.",
    )
    textual_reference_ids: List[str] = Field(
        default_factory=list,
        description=(
            "Lista de TODOS os IDs locais de textos de apoio/motivadores associados a esta questao "
            "(ex: ['ref_3', 'ref_4', 'ref_5'] para uma redacao ou questao discursiva que usa Texto I, II e III)."
        ),
    )
    textual_reference_labels: List[str] = Field(
        default_factory=list,
        description=(
            "Rotulos dos textos de apoio citados por esta questao (ex: ['TEXTO I'], ['TEXTO I', 'TEXTO II'], "
            "['TEXTO BASE']). Preencha SEMPRE que a questao referenciar um texto de apoio, mesmo que esse texto "
            "esteja em paginas anteriores fora deste bloco."
        ),
    )
    visual_regions: List[VisualRegion] = Field(
        default_factory=list,
        description=(
            "Coordenadas de figuras, grafos, diagramas, graficos ou ilustracoes pertencentes a esta questao. "
            "NUNCA inclua equacoes matematicas ou tabelas simples aqui."
        ),
    )
    continues_from_previous: bool = Field(
        default=False,
        description=(
            "Marque true APENAS se este bloco no topo da primeira pagina do lote for a continuacao "
            "de uma questao iniciada na pagina anterior (fora deste lote)."
        ),
    )


class AITextualReference(BaseModel):
    id: str = Field(
        description="Identificador unico do texto de apoio neste lote (ex: 'ref_1', 'ref_2')."
    )
    label: Optional[str] = Field(
        default=None,
        description=(
            "Rotulo identificador do texto de apoio conforme aparece na prova "
            "(ex: 'TEXTO I', 'TEXTO II', 'TEXTO 1', 'TEXTO BASE')."
        ),
    )
    title: Optional[str] = Field(default=None, description="Titulo do texto de apoio.")
    subtitle: Optional[str] = Field(default=None, description="Subtitulo do texto, se houver.")
    content: Optional[str] = Field(
        default=None,
        description="Corpo completo do texto com paragrafos separados por linha em branco.",
    )
    author: Optional[str] = Field(default=None, description="Autor citado, se houver.")
    source: Optional[str] = Field(default=None, description="Fonte/obra citada, se houver.")
    reference: Optional[str] = Field(default=None, description="URL ou referencia bibliografica.")
    caption: Optional[str] = Field(default=None, description="Legenda associada, se houver.")
    question_range_start: Optional[int] = Field(
        default=None,
        description="Numero inicial da faixa de questoes quando o texto indicar explicitamente (ex: 'Texto para as questoes 1 a 10' -> 1).",
    )
    question_range_end: Optional[int] = Field(
        default=None,
        description="Numero final da faixa de questoes quando o texto indicar explicitamente (ex: 'Texto para as questoes 1 a 10' -> 10).",
    )
    referenced_question_ids: List[str] = Field(
        default_factory=list,
        description="Lista explicita de numeros de questoes quando o texto citar questoes nao contiguas (ex: ['1', '3', '5']).",
    )
    page_number: Optional[int] = Field(
        default=None,
        description="Numero absoluto da pagina no PDF (1-indexado) onde este texto de apoio aparece.",
    )
    text_box_2d: Optional[List[int]] = Field(
        default=None,
        description=(
            "Coordenadas normalizadas [ymin, xmin, ymax, xmax] (0 a 1000) cobrindo a regiao do texto de apoio "
            "na pagina quando o corpo do texto for extraido localmente do PDF."
        ),
    )
    visual_regions: List[VisualRegion] = Field(
        default_factory=list,
        description="Imagens, tirinhas, charges, fotos ou graficos que compoem este texto de apoio/motivador.",
    )
    continues_from_previous: bool = Field(
        default=False,
        description="Marque true se o texto no inicio do lote for continuacao do texto do lote anterior.",
    )


class ExamBatchExtraction(BaseModel):
    detected_title: Optional[str] = Field(
        default=None,
        description="Titulo/cargo da prova detectado na capa ou cabecalho principal, se visivel neste lote.",
    )
    textual_references: List[AITextualReference] = Field(
        default_factory=list,
        description="Textos de apoio/leitura encontrados neste lote de paginas.",
    )
    questions: List[AIQuestion] = Field(
        default_factory=list,
        description="Questoes extraidas em ordem de leitura neste lote de paginas.",
    )


class AIAnswerItem(BaseModel):
    identifier: str = Field(
        description="Numero da questao como string sem zeros a esquerda (ex: '1', '42')."
    )
    correct_alternative: str = Field(
        description="Alternativa correta em maiusculo ('A', 'B', 'C', 'D', 'E') ou 'X' se anulada."
    )


class AIAvailableProva(BaseModel):
    id: str = Field(description="Identificador curto da prova/cor/cargo (ex: 'PROVA 1', 'INFORMATICA - AMARELA').")
    name: str = Field(description="Nome descritivo completo da prova/cargo/cor.")


class AISectionAnswers(BaseModel):
    section: str = Field(description="Nome da secao/disciplina em maiusculo (ex: 'LINGUA INGLESA').")
    answers: List[AIAnswerItem] = Field(default_factory=list)


class AIProvaFullAnswers(BaseModel):
    prova_id: str = Field(
        description="Identificador curto da prova/cargo/cor (ex: 'PROVA 1', 'ANALISTA DE SISTEMAS - AMARELA')."
    )
    prova_name: str = Field(
        description="Nome descritivo completo da prova/cargo/cor exatamente como aparece no gabarito."
    )
    answers: List[AIAnswerItem] = Field(
        default_factory=list,
        description="Lista completa de respostas (incluindo conhecimentos basicos + especificos) deste cargo/caderno.",
    )
    section_answers: List[AISectionAnswers] = Field(
        default_factory=list,
        description="Respostas por secao deste cargo/caderno quando houver disciplinas com numeracao duplicada.",
    )


class AIAnswerKeyExtraction(BaseModel):
    available_provas: List[AIAvailableProva] = Field(
        default_factory=list,
        description="Todas as provas, cargos ou cores de caderno identificados no gabarito.",
    )
    selected_prova: Optional[str] = Field(
        default=None,
        description="ID da prova selecionada (dentre available_provas/all_provas_answers) mais compativel com o contexto da prova.",
    )
    answers: List[AIAnswerItem] = Field(
        default_factory=list,
        description="Lista ordenada de respostas (identifier e correct_alternative) da prova selecionada.",
    )
    section_answers: List[AISectionAnswers] = Field(
        default_factory=list,
        description="Respostas agrupadas por secao da prova selecionada quando houver numeracao repetida.",
    )
    all_provas_answers: List[AIProvaFullAnswers] = Field(
        default_factory=list,
        description=(
            "Gabarito completo de TODOS os cargos/provas/cores presentes neste PDF, para permitir "
            "troca instantanea de cargo sem nova leitura."
        ),
    )
