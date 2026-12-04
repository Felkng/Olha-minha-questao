package github.felkng.olha_minha_questao.service;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import github.felkng.olha_minha_questao.domain.entity.Area;
import github.felkng.olha_minha_questao.domain.entity.Folder;
import github.felkng.olha_minha_questao.domain.entity.FolderType;
import github.felkng.olha_minha_questao.domain.entity.Subject;
import github.felkng.olha_minha_questao.domain.repository.AreaRepository;
import github.felkng.olha_minha_questao.domain.repository.FolderRepository;
import github.felkng.olha_minha_questao.domain.repository.SubjectRepository;
import github.felkng.olha_minha_questao.dto.flashcard.FlashcardResponseDTO;
import github.felkng.olha_minha_questao.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.text.Normalizer;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class FlashcardDeckPdfService {

    public enum GroupBy {
        AREA_SUBJECT,
        NONE
    }

    public enum Layout {
        SUMMARY,
        COMPACT
    }

    public record PdfDocument(byte[] bytes, String fileName) {
    }

    private static final String DEFAULT_ACCENT_COLOR = "#d9b763";
    private static final String NO_AREA_LABEL = "Sem Área";
    private static final String NO_SUBJECT_LABEL = "Sem Matéria";
    private static final ZoneId BRAZIL_ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DATE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.forLanguageTag("pt-BR")).withZone(BRAZIL_ZONE);
    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("pt-BR")).withZone(BRAZIL_ZONE);

    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#[0-9a-fA-F]{6}$");
    private static final Pattern CODE_BLOCK_PATTERN = Pattern.compile("```([a-zA-Z0-9_-]*)\\r?\\n([\\s\\S]*?)```");
    private static final Pattern INLINE_CODE_PATTERN = Pattern.compile("`([^`\\r\\n]+)`");
    private static final Pattern BOLD_ITALIC_PATTERN = Pattern.compile("\\*\\*\\*(?!\\s)([\\s\\S]+?)(?<!\\s)\\*\\*\\*");
    private static final Pattern BOLD_PATTERN = Pattern.compile("\\*\\*(?!\\s)([\\s\\S]+?)(?<!\\s)\\*\\*");
    private static final Pattern ITALIC_PATTERN = Pattern.compile("\\*(?!\\s|\\*)([^\\*\\r\\n]+?)(?<!\\s|\\*)\\*");
    private static final Pattern STRIKE_PATTERN = Pattern.compile("~~(?!\\s)([\\s\\S]+?)(?<!\\s)~~");
    private static final Pattern SEPARATOR_CELL_PATTERN = Pattern.compile("^:?-+:?$");
    private static final List<String> ALLOWED_INLINE_TAGS =
            List.of("u", "b", "strong", "i", "em", "s", "del", "sup", "sub", "mark", "code");

    private final FolderRepository folderRepository;
    private final FolderService folderService;
    private final AreaRepository areaRepository;
    private final SubjectRepository subjectRepository;

    @Transactional(readOnly = true)
    public PdfDocument generateDeckPdf(
            Long folderId,
            GroupBy groupBy,
            Layout layout,
            boolean includeToc,
            boolean includeMetadata,
            boolean includeAnswers,
            Long areaId,
            Long subjectId,
            String search
    ) {
        Folder folder = folderRepository.findById(folderId)
                .orElseThrow(() -> new ResourceNotFoundException("Pasta não encontrada com o id: " + folderId));

        if (folder.getFolderType() != FolderType.FLASHCARD) {
            throw new IllegalArgumentException("A exportação em PDF está disponível apenas para decks de flashcards.");
        }

        GroupBy effectiveGroupBy = groupBy != null ? groupBy : GroupBy.AREA_SUBJECT;
        Layout effectiveLayout = layout != null ? layout : Layout.SUMMARY;

        List<FlashcardResponseDTO> flashcards =
                folderService.getFlashcardsInFolder(folderId, areaId, subjectId, search);

        String areaFilterName = areaId != null
                ? areaRepository.findById(areaId).map(Area::getName).orElse("Área #" + areaId)
                : null;
        String subjectFilterName = subjectId != null
                ? subjectRepository.findById(subjectId).map(Subject::getName).orElse("Matéria #" + subjectId)
                : null;

        String xhtml = buildXhtml(
                folder,
                flashcards,
                effectiveGroupBy,
                effectiveLayout,
                includeToc,
                includeMetadata,
                includeAnswers,
                areaFilterName,
                subjectFilterName,
                search
        );

        byte[] pdfBytes = renderPdf(xhtml);
        String fileName = buildFileName(folder.getName());
        return new PdfDocument(pdfBytes, fileName);
    }

    private byte[] renderPdf(String xhtml) {
        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.withHtmlContent(xhtml, null);
            builder.toStream(outputStream);
            builder.run();
            return outputStream.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Erro ao renderizar PDF do deck de flashcards.", e);
        }
    }

    private String buildXhtml(
            Folder folder,
            List<FlashcardResponseDTO> flashcards,
            GroupBy groupBy,
            Layout layout,
            boolean includeToc,
            boolean includeMetadata,
            boolean includeAnswers,
            String areaFilterName,
            String subjectFilterName,
            String search
    ) {
        String accentColor = sanitizeColor(folder.getColor());
        boolean isCompact = layout == Layout.COMPACT;
        String generatedAt = DATE_TIME_FORMATTER.format(Instant.now());
        String deckName = folder.getName() != null ? folder.getName() : "Deck de Flashcards";

        Map<String, Map<String, List<FlashcardResponseDTO>>> grouped =
                groupBy == GroupBy.AREA_SUBJECT ? groupByAreaAndSubject(flashcards) : Map.of();

        long distinctAreas = flashcards.stream()
                .map(FlashcardResponseDTO::getAreaName)
                .filter(name -> name != null && !name.isBlank())
                .distinct()
                .count();
        long distinctSubjects = flashcards.stream()
                .map(FlashcardResponseDTO::getSubjectName)
                .filter(name -> name != null && !name.isBlank())
                .distinct()
                .count();

        StringBuilder sb = new StringBuilder(16384);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<!DOCTYPE html PUBLIC \"-//W3C//DTD XHTML 1.0 Strict//EN\" \"http://www.w3.org/TR/xhtml1/DTD/xhtml1-strict.dtd\">\n");
        sb.append("<html xmlns=\"http://www.w3.org/1999/xhtml\" lang=\"pt-BR\">\n");
        sb.append("<head>\n");
        sb.append("<meta http-equiv=\"Content-Type\" content=\"text/html; charset=UTF-8\" />\n");
        sb.append("<title>").append(escapeXml(deckName)).append("</title>\n");
        sb.append("<style type=\"text/css\">\n/*<![CDATA[*/\n");
        sb.append(buildCss(deckName, accentColor, generatedAt, isCompact));
        sb.append("\n/*]]>*/\n</style>\n");
        sb.append("</head>\n");
        sb.append("<body>\n");

        // Header do documento
        sb.append("<div class=\"doc-header\">\n");
        sb.append("  <div class=\"doc-kicker\">RESUMO DE FLASHCARDS</div>\n");
        sb.append("  <h1 class=\"doc-title\">").append(escapeXml(deckName)).append("</h1>\n");
        if (folder.getDescription() != null && !folder.getDescription().isBlank()) {
            sb.append("  <p class=\"doc-description\">").append(escapeXml(folder.getDescription().trim())).append("</p>\n");
        }

        sb.append("  <div class=\"doc-stats\">\n");
        sb.append("    <span class=\"stat-pill\"><strong>").append(flashcards.size()).append("</strong> ")
                .append(flashcards.size() == 1 ? "flashcard" : "flashcards").append("</span>\n");
        if (distinctAreas > 0) {
            sb.append("    <span class=\"stat-pill\"><strong>").append(distinctAreas).append("</strong> ")
                    .append(distinctAreas == 1 ? "área" : "áreas").append("</span>\n");
        }
        if (distinctSubjects > 0) {
            sb.append("    <span class=\"stat-pill\"><strong>").append(distinctSubjects).append("</strong> ")
                    .append(distinctSubjects == 1 ? "matéria" : "matérias").append("</span>\n");
        }
        if (!includeAnswers) {
            sb.append("    <span class=\"stat-pill stat-pill-accent\">Modo Revisão (somente perguntas)</span>\n");
        }
        if (includeMetadata && folder.getCreatedByUser() != null && folder.getCreatedByUser().getName() != null) {
            sb.append("    <span class=\"stat-pill\">Deck por: ").append(escapeXml(folder.getCreatedByUser().getName())).append("</span>\n");
        }
        sb.append("  </div>\n");

        boolean hasFilters = areaFilterName != null || subjectFilterName != null || (search != null && !search.isBlank());
        if (hasFilters) {
            sb.append("  <div class=\"filters-bar\"><strong>Filtros aplicados:</strong> ");
            List<String> parts = new ArrayList<>();
            if (areaFilterName != null) {
                parts.add("Área: " + escapeXml(areaFilterName));
            }
            if (subjectFilterName != null) {
                parts.add("Matéria: " + escapeXml(subjectFilterName));
            }
            if (search != null && !search.isBlank()) {
                parts.add("Busca: \"" + escapeXml(search.trim()) + "\"");
            }
            sb.append(String.join(" | ", parts));
            sb.append("</div>\n");
        }
        sb.append("</div>\n");

        if (flashcards.isEmpty()) {
            sb.append("<div class=\"empty-state\">Nenhum flashcard encontrado com os critérios selecionados.</div>\n");
        } else if (groupBy == GroupBy.AREA_SUBJECT) {
            if (includeToc) {
                appendToc(sb, grouped);
            }
            int cardIndex = 1;
            for (Map.Entry<String, Map<String, List<FlashcardResponseDTO>>> areaEntry : grouped.entrySet()) {
                String areaName = areaEntry.getKey();
                int areaCount = areaEntry.getValue().values().stream().mapToInt(List::size).sum();

                sb.append("<div class=\"area-heading\">\n");
                sb.append("  <table class=\"heading-table\"><tr>");
                sb.append("<td class=\"area-heading-title\">").append(escapeXml(areaName)).append("</td>");
                sb.append("<td class=\"area-heading-count\">").append(areaCount)
                        .append(areaCount == 1 ? " card" : " cards").append("</td>");
                sb.append("</tr></table>\n");
                sb.append("</div>\n");

                for (Map.Entry<String, List<FlashcardResponseDTO>> subjectEntry : areaEntry.getValue().entrySet()) {
                    String subjectName = subjectEntry.getKey();
                    List<FlashcardResponseDTO> cards = subjectEntry.getValue();

                    sb.append("<div class=\"subject-heading\">")
                            .append(escapeXml(subjectName))
                            .append(" <span class=\"subject-count\">(").append(cards.size()).append(")</span>")
                            .append("</div>\n");

                    for (FlashcardResponseDTO card : cards) {
                        appendCard(sb, card, cardIndex++, includeMetadata, includeAnswers);
                    }
                }
            }
        } else {
            int cardIndex = 1;
            for (FlashcardResponseDTO card : flashcards) {
                appendCard(sb, card, cardIndex++, includeMetadata, includeAnswers);
            }
        }

        sb.append("</body>\n</html>");
        return sb.toString();
    }

    private void appendToc(StringBuilder sb, Map<String, Map<String, List<FlashcardResponseDTO>>> grouped) {
        sb.append("<div class=\"toc-box\">\n");
        sb.append("  <div class=\"toc-title\">Sumário por Área e Matéria</div>\n");
        sb.append("  <table class=\"toc-table\">\n");
        for (Map.Entry<String, Map<String, List<FlashcardResponseDTO>>> areaEntry : grouped.entrySet()) {
            int areaCount = areaEntry.getValue().values().stream().mapToInt(List::size).sum();
            sb.append("    <tr class=\"toc-area-row\">");
            sb.append("<td class=\"toc-area-name\">").append(escapeXml(areaEntry.getKey())).append("</td>");
            sb.append("<td class=\"toc-count\">").append(areaCount)
                    .append(areaCount == 1 ? " card" : " cards").append("</td>");
            sb.append("</tr>\n");

            for (Map.Entry<String, List<FlashcardResponseDTO>> subjectEntry : areaEntry.getValue().entrySet()) {
                int subjectCount = subjectEntry.getValue().size();
                sb.append("    <tr class=\"toc-subject-row\">");
                sb.append("<td class=\"toc-subject-name\">").append(escapeXml(subjectEntry.getKey())).append("</td>");
                sb.append("<td class=\"toc-count\">").append(subjectCount).append("</td>");
                sb.append("</tr>\n");
            }
        }
        sb.append("  </table>\n");
        sb.append("</div>\n");
    }

    private void appendCard(
            StringBuilder sb,
            FlashcardResponseDTO card,
            int index,
            boolean includeMetadata,
            boolean includeAnswers
    ) {
        sb.append("<div class=\"flashcard\">\n");

        // Top metadata bar
        sb.append("  <table class=\"card-meta-table\"><tr>\n");
        sb.append("    <td class=\"card-meta-left\">");
        sb.append("<span class=\"card-number\">#").append(index).append("</span>");
        if (card.getAreaName() != null && !card.getAreaName().isBlank()) {
            sb.append("<span class=\"badge badge-area\">").append(escapeXml(card.getAreaName())).append("</span>");
        }
        if (card.getSubjectName() != null && !card.getSubjectName().isBlank()) {
            sb.append("<span class=\"badge badge-subject\">").append(escapeXml(card.getSubjectName())).append("</span>");
        }
        sb.append("</td>\n");

        if (includeMetadata) {
            List<String> metaParts = new ArrayList<>();
            if (card.getCreatedByUser() != null && card.getCreatedByUser().getName() != null) {
                metaParts.add("Por: " + escapeXml(card.getCreatedByUser().getName()));
            }
            Instant dateRef = card.getUpdatedAt() != null ? card.getUpdatedAt() : card.getCreatedAt();
            if (dateRef != null) {
                metaParts.add(DATE_FORMATTER.format(dateRef));
            }
            if (!metaParts.isEmpty()) {
                sb.append("    <td class=\"card-meta-right\">").append(String.join(" | ", metaParts)).append("</td>\n");
            }
        }
        sb.append("  </tr></table>\n");

        // Question (Front)
        sb.append("  <div class=\"card-question\">\n");
        sb.append("    <div class=\"section-label label-question\">PERGUNTA</div>\n");
        sb.append("    <div class=\"question-text\">").append(formatRichTextToXhtml(card.getFront())).append("</div>\n");
        sb.append("  </div>\n");

        // Answer (Back)
        if (includeAnswers) {
            sb.append("  <div class=\"card-answer\">\n");
            sb.append("    <div class=\"section-label label-answer\">RESPOSTA</div>\n");
            sb.append("    <div class=\"answer-text\">").append(formatRichTextToXhtml(card.getBack())).append("</div>\n");
            sb.append("  </div>\n");
        } else {
            sb.append("  <div class=\"card-review-space\">Espaço para resposta / revisão ativa</div>\n");
        }

        sb.append("</div>\n");
    }

    private Map<String, Map<String, List<FlashcardResponseDTO>>> groupByAreaAndSubject(
            List<FlashcardResponseDTO> flashcards
    ) {
        Comparator<String> labelComparator = (a, b) -> {
            boolean aNone = NO_AREA_LABEL.equals(a) || NO_SUBJECT_LABEL.equals(a);
            boolean bNone = NO_AREA_LABEL.equals(b) || NO_SUBJECT_LABEL.equals(b);
            if (aNone && !bNone) return 1;
            if (!aNone && bNone) return -1;
            return a.compareToIgnoreCase(b);
        };

        Map<String, List<FlashcardResponseDTO>> byArea = new LinkedHashMap<>();
        List<FlashcardResponseDTO> sorted = new ArrayList<>(flashcards);
        sorted.sort(Comparator
                .comparing((FlashcardResponseDTO c) -> normalizeLabel(c.getAreaName(), NO_AREA_LABEL), labelComparator)
                .thenComparing(c -> normalizeLabel(c.getSubjectName(), NO_SUBJECT_LABEL), labelComparator)
                .thenComparing(FlashcardResponseDTO::getId, Comparator.nullsLast(Comparator.naturalOrder())));

        for (FlashcardResponseDTO card : sorted) {
            String area = normalizeLabel(card.getAreaName(), NO_AREA_LABEL);
            byArea.computeIfAbsent(area, k -> new ArrayList<>()).add(card);
        }

        Map<String, Map<String, List<FlashcardResponseDTO>>> result = new LinkedHashMap<>();
        for (Map.Entry<String, List<FlashcardResponseDTO>> entry : byArea.entrySet()) {
            Map<String, List<FlashcardResponseDTO>> bySubject = new LinkedHashMap<>();
            for (FlashcardResponseDTO card : entry.getValue()) {
                String subject = normalizeLabel(card.getSubjectName(), NO_SUBJECT_LABEL);
                bySubject.computeIfAbsent(subject, k -> new ArrayList<>()).add(card);
            }
            result.put(entry.getKey(), bySubject);
        }
        return result;
    }

    private String normalizeLabel(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private String buildCss(String deckName, String accentColor, String generatedAt, boolean isCompact) {
        String pageMargin = isCompact ? "13mm 11mm 14mm 11mm" : "17mm 14mm 18mm 14mm";
        String bodyFontSize = isCompact ? "9pt" : "10pt";
        String cardPadding = isCompact ? "7px 10px" : "11px 14px";
        String cardMarginBottom = isCompact ? "7px" : "12px";
        String questionFontSize = isCompact ? "9.5pt" : "10.8pt";
        String answerFontSize = isCompact ? "9pt" : "10pt";

        String cssDeckName = escapeCssString(deckName);
        String cssGeneratedAt = escapeCssString("Gerado em " + generatedAt);

        return """
                @page {
                    size: A4;
                    margin: %s;
                    @top-left {
                        content: "%s";
                        font-family: Helvetica, Arial, sans-serif;
                        font-size: 8pt;
                        color: #64748b;
                    }
                    @top-right {
                        content: "Olha Minha Questão";
                        font-family: Helvetica, Arial, sans-serif;
                        font-size: 8pt;
                        color: #94a3b8;
                    }
                    @bottom-left {
                        content: "%s";
                        font-family: Helvetica, Arial, sans-serif;
                        font-size: 8pt;
                        color: #64748b;
                    }
                    @bottom-right {
                        content: "Página " counter(page) " de " counter(pages);
                        font-family: Helvetica, Arial, sans-serif;
                        font-size: 8pt;
                        color: #334155;
                        font-weight: bold;
                    }
                }
                @page :first {
                    @top-left { content: none; }
                    @top-right { content: none; }
                }
                body {
                    font-family: Helvetica, Arial, sans-serif;
                    font-size: %s;
                    line-height: 1.5;
                    color: #1e293b;
                    margin: 0;
                    padding: 0;
                }
                .doc-header {
                    background-color: #f8fafc;
                    border: 1px solid #cbd5e1;
                    border-left: 6px solid %s;
                    border-radius: 6px;
                    padding: 14px 16px;
                    margin-bottom: 16px;
                }
                .doc-kicker {
                    font-size: 7.5pt;
                    font-weight: bold;
                    letter-spacing: 1px;
                    color: #64748b;
                    margin-bottom: 4px;
                }
                .doc-title {
                    font-size: 18pt;
                    font-weight: bold;
                    color: #0f172a;
                    margin: 0 0 6px 0;
                    line-height: 1.25;
                }
                .doc-description {
                    font-size: 9.5pt;
                    color: #475569;
                    margin: 0 0 10px 0;
                }
                .doc-stats {
                    margin-top: 6px;
                }
                .stat-pill {
                    display: inline-block;
                    background-color: #ffffff;
                    border: 1px solid #cbd5e1;
                    border-radius: 4px;
                    padding: 2px 8px;
                    margin-right: 6px;
                    margin-bottom: 4px;
                    font-size: 8.2pt;
                    color: #334155;
                }
                .stat-pill-accent {
                    background-color: #fef9c3;
                    border-color: #eab308;
                    color: #713f12;
                    font-weight: bold;
                }
                .filters-bar {
                    margin-top: 8px;
                    padding-top: 8px;
                    border-top: 1px solid #e2e8f0;
                    font-size: 8.3pt;
                    color: #475569;
                }
                .toc-box {
                    background-color: #ffffff;
                    border: 1px solid #cbd5e1;
                    border-radius: 6px;
                    padding: 10px 14px;
                    margin-bottom: 16px;
                }
                .toc-title {
                    font-size: 10.5pt;
                    font-weight: bold;
                    color: #0f172a;
                    margin-bottom: 8px;
                    padding-bottom: 4px;
                    border-bottom: 1px solid #e2e8f0;
                }
                .toc-table {
                    width: 100%%;
                    border-collapse: collapse;
                }
                .toc-area-row td {
                    padding: 4px 0 2px 0;
                    font-weight: bold;
                    font-size: 9pt;
                    color: #0f172a;
                }
                .toc-subject-row td {
                    padding: 1px 0 2px 14px;
                    font-size: 8.5pt;
                    color: #475569;
                }
                .toc-count {
                    text-align: right;
                    color: #64748b;
                    width: 80px;
                }
                .area-heading {
                    background-color: #1e293b;
                    color: #ffffff;
                    border-left: 5px solid %s;
                    border-radius: 4px;
                    padding: 6px 10px;
                    margin-top: 14px;
                    margin-bottom: 8px;
                    page-break-after: avoid;
                }
                .heading-table {
                    width: 100%%;
                    border-collapse: collapse;
                }
                .area-heading-title {
                    font-size: 11pt;
                    font-weight: bold;
                    color: #ffffff;
                }
                .area-heading-count {
                    text-align: right;
                    font-size: 8.5pt;
                    color: #cbd5e1;
                    width: 80px;
                }
                .subject-heading {
                    font-size: 10pt;
                    font-weight: bold;
                    color: #334155;
                    border-bottom: 1.5px solid %s;
                    padding-bottom: 3px;
                    margin-top: 10px;
                    margin-bottom: 8px;
                    page-break-after: avoid;
                }
                .subject-count {
                    font-weight: normal;
                    color: #64748b;
                    font-size: 8.8pt;
                }
                .flashcard {
                    border: 1px solid #cbd5e1;
                    border-radius: 6px;
                    background-color: #ffffff;
                    padding: %s;
                    margin-bottom: %s;
                    page-break-inside: avoid;
                }
                .card-meta-table {
                    width: 100%%;
                    border-collapse: collapse;
                    margin-bottom: 6px;
                }
                .card-meta-left {
                    vertical-align: middle;
                }
                .card-meta-right {
                    text-align: right;
                    vertical-align: middle;
                    font-size: 7.5pt;
                    color: #64748b;
                }
                .card-number {
                    display: inline-block;
                    font-weight: bold;
                    font-size: 8pt;
                    color: #0f172a;
                    background-color: #e2e8f0;
                    border-radius: 3px;
                    padding: 1px 6px;
                    margin-right: 5px;
                }
                .badge {
                    display: inline-block;
                    font-size: 7.5pt;
                    border-radius: 3px;
                    padding: 1px 6px;
                    margin-right: 4px;
                }
                .badge-area {
                    background-color: #f1f5f9;
                    border: 1px solid #cbd5e1;
                    color: #334155;
                    font-weight: bold;
                }
                .badge-subject {
                    background-color: #ffffff;
                    border: 1px solid #94a3b8;
                    color: #475569;
                }
                .card-question {
                    border-left: 3px solid %s;
                    padding-left: 9px;
                    margin-bottom: 8px;
                }
                .card-answer {
                    background-color: #f8fafc;
                    border: 1px solid #e2e8f0;
                    border-radius: 4px;
                    padding: 7px 10px;
                }
                .section-label {
                    font-size: 7pt;
                    font-weight: bold;
                    letter-spacing: 0.7px;
                    margin-bottom: 3px;
                }
                .label-question {
                    color: #64748b;
                }
                .label-answer {
                    color: #0f766e;
                }
                .question-text {
                    font-size: %s;
                    font-weight: bold;
                    color: #0f172a;
                    word-wrap: break-word;
                }
                .answer-text {
                    font-size: %s;
                    color: #1e293b;
                    word-wrap: break-word;
                }
                .card-review-space {
                    border: 1px dashed #cbd5e1;
                    border-radius: 4px;
                    padding: 14px 10px;
                    font-size: 8pt;
                    color: #94a3b8;
                    text-align: center;
                }
                .empty-state {
                    border: 1px solid #cbd5e1;
                    border-radius: 6px;
                    padding: 20px;
                    text-align: center;
                    color: #64748b;
                    background-color: #f8fafc;
                }
                .code-block {
                    background-color: #0f172a;
                    color: #f1f5f9;
                    font-family: Courier, monospace;
                    font-size: 8.2pt;
                    padding: 8px 10px;
                    border-radius: 4px;
                    white-space: pre-wrap;
                    word-wrap: break-word;
                    margin: 6px 0;
                }
                .inline-code {
                    font-family: Courier, monospace;
                    font-size: 8.6pt;
                    background-color: #e2e8f0;
                    padding: 1px 4px;
                    border-radius: 3px;
                }
                .highlight-mark {
                    background-color: #fef08a;
                    padding: 0 2px;
                }
                .strike {
                    text-decoration: line-through;
                }
                .md-table {
                    width: 100%%;
                    border-collapse: collapse;
                    margin: 6px 0;
                    font-size: 8.5pt;
                }
                .md-table th, .md-table td {
                    border: 1px solid #cbd5e1;
                    padding: 4px 6px;
                    text-align: left;
                }
                .md-table th {
                    background-color: #e2e8f0;
                    font-weight: bold;
                    color: #0f172a;
                }
                """.formatted(
                pageMargin,
                cssDeckName,
                cssGeneratedAt,
                bodyFontSize,
                accentColor,
                accentColor,
                accentColor,
                cardPadding,
                cardMarginBottom,
                accentColor,
                questionFontSize,
                answerFontSize
        );
    }

    String formatRichTextToXhtml(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return "";
        }

        StringBuilder out = new StringBuilder();
        Matcher codeMatcher = CODE_BLOCK_PATTERN.matcher(rawText);
        int lastIdx = 0;

        while (codeMatcher.find()) {
            if (codeMatcher.start() > lastIdx) {
                String before = rawText.substring(lastIdx, codeMatcher.start());
                out.append(formatTextAndTables(before));
            }
            String codeContent = codeMatcher.group(2).replaceAll("\\r?\\n+$", "");
            out.append("<pre class=\"code-block\"><code>")
                    .append(escapeXml(codeContent))
                    .append("</code></pre>");
            lastIdx = codeMatcher.end();
        }

        if (lastIdx < rawText.length()) {
            out.append(formatTextAndTables(rawText.substring(lastIdx)));
        }

        return out.toString();
    }

    private String formatTextAndTables(String chunk) {
        String[] lines = chunk.split("\\r?\\n", -1);
        StringBuilder out = new StringBuilder();
        List<String> textBuffer = new ArrayList<>();

        int i = 0;
        while (i < lines.length) {
            if (isTableHeaderStart(lines, i)) {
                flushTextLines(out, textBuffer);
                List<String> tableLines = new ArrayList<>();
                tableLines.add(lines[i]);
                tableLines.add(lines[i + 1]);
                i += 2;
                while (i < lines.length && isPipeLine(lines[i])) {
                    tableLines.add(lines[i]);
                    i++;
                }
                out.append(renderMarkdownTable(tableLines));
            } else {
                textBuffer.add(lines[i]);
                i++;
            }
        }
        flushTextLines(out, textBuffer);
        return out.toString();
    }

    private boolean isPipeLine(String line) {
        String trimmed = line.trim();
        return !trimmed.isEmpty() && trimmed.contains("|") && (trimmed.startsWith("|") || trimmed.endsWith("|"));
    }

    private boolean isTableHeaderStart(String[] lines, int idx) {
        if (idx + 1 >= lines.length) {
            return false;
        }
        if (!isPipeLine(lines[idx])) {
            return false;
        }
        return isSeparatorRow(lines[idx + 1]);
    }

    private boolean isSeparatorRow(String line) {
        String trimmed = line.trim();
        if (!trimmed.contains("|")) {
            return false;
        }
        List<String> cells = parseTableCells(trimmed);
        return !cells.isEmpty() && cells.stream().allMatch(c -> SEPARATOR_CELL_PATTERN.matcher(c).matches());
    }

    private List<String> parseTableCells(String line) {
        String inner = line.trim();
        if (inner.startsWith("|")) {
            inner = inner.substring(1);
        }
        if (inner.endsWith("|")) {
            inner = inner.substring(0, inner.length() - 1);
        }
        String[] parts = inner.split("\\|", -1);
        List<String> cells = new ArrayList<>(parts.length);
        for (String p : parts) {
            cells.add(p.trim());
        }
        return cells;
    }

    private String renderMarkdownTable(List<String> tableLines) {
        List<String> headers = parseTableCells(tableLines.get(0));
        StringBuilder sb = new StringBuilder();
        sb.append("<table class=\"md-table\"><thead><tr>");
        for (String h : headers) {
            sb.append("<th>").append(formatInlineText(h)).append("</th>");
        }
        sb.append("</tr></thead><tbody>");
        for (int r = 2; r < tableLines.size(); r++) {
            List<String> cells = parseTableCells(tableLines.get(r));
            sb.append("<tr>");
            for (int c = 0; c < headers.size(); c++) {
                String val = c < cells.size() ? cells.get(c) : "";
                sb.append("<td>").append(formatInlineText(val)).append("</td>");
            }
            sb.append("</tr>");
        }
        sb.append("</tbody></table>");
        return sb.toString();
    }

    private void flushTextLines(StringBuilder out, List<String> textBuffer) {
        if (textBuffer.isEmpty()) {
            return;
        }
        String joined = String.join("\n", textBuffer).trim();
        textBuffer.clear();
        if (!joined.isEmpty()) {
            out.append(formatInlineText(joined));
        }
    }

    private String formatInlineText(String raw) {
        String escaped = escapeXml(raw);

        // Protege trechos de código inline para não aplicar markdown dentro deles
        List<String> codeTokens = new ArrayList<>();
        Matcher inlineCodeMatcher = INLINE_CODE_PATTERN.matcher(escaped);
        StringBuilder codeReplaced = new StringBuilder();
        while (inlineCodeMatcher.find()) {
            int tokenIdx = codeTokens.size();
            codeTokens.add("<code class=\"inline-code\">" + inlineCodeMatcher.group(1) + "</code>");
            inlineCodeMatcher.appendReplacement(codeReplaced, Matcher.quoteReplacement("@@CODE_TOKEN_" + tokenIdx + "@@"));
        }
        inlineCodeMatcher.appendTail(codeReplaced);
        String text = codeReplaced.toString();

        // Restaura tags HTML inline permitidas que foram escapadas (somente pares balanceados)
        text = text.replaceAll("(?i)&lt;br\\s*/?&gt;", "<br/>");
        for (String tag : ALLOWED_INLINE_TAGS) {
            Pattern pairPattern = Pattern.compile(
                    "(?i)&lt;" + tag + "&gt;([\\s\\S]*?)&lt;/" + tag + "&gt;"
            );
            String openTag = switch (tag) {
                case "mark" -> "<span class=\"highlight-mark\">";
                case "s", "del" -> "<span class=\"strike\">";
                case "code" -> "<code class=\"inline-code\">";
                default -> "<" + tag + ">";
            };
            String closeTag = switch (tag) {
                case "mark", "s", "del" -> "</span>";
                default -> "</" + tag + ">";
            };
            text = pairPattern.matcher(text).replaceAll(openTag + "$1" + closeTag);
        }

        // Aplica formatação Markdown inline
        text = BOLD_ITALIC_PATTERN.matcher(text).replaceAll("<strong><em>$1</em></strong>");
        text = BOLD_PATTERN.matcher(text).replaceAll("<strong>$1</strong>");
        text = ITALIC_PATTERN.matcher(text).replaceAll("<em>$1</em>");
        text = STRIKE_PATTERN.matcher(text).replaceAll("<span class=\"strike\">$1</span>");

        // Converte quebras de linha em <br/>
        text = text.replace("\n", "<br/>");

        // Restaura tokens de código inline
        for (int i = 0; i < codeTokens.size(); i++) {
            text = text.replace("@@CODE_TOKEN_" + i + "@@", codeTokens.get(i));
        }

        return text;
    }

    private String sanitizeColor(String color) {
        if (color != null && HEX_COLOR_PATTERN.matcher(color.trim()).matches()) {
            return color.trim();
        }
        return DEFAULT_ACCENT_COLOR;
    }

    private String escapeXml(String input) {
        if (input == null) {
            return "";
        }
        return input
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private String escapeCssString(String input) {
        if (input == null) {
            return "";
        }
        return input
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("]]>", "] ]>")
                .replace("\r", " ")
                .replace("\n", " ");
    }

    private String buildFileName(String deckName) {
        String normalized = Normalizer.normalize(deckName == null ? "deck" : deckName, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (normalized.isBlank()) {
            normalized = "deck";
        }
        if (normalized.length() > 60) {
            normalized = normalized.substring(0, 60).replaceAll("-+$", "");
        }
        return "resumo-" + normalized + ".pdf";
    }
}
