package github.felkng.olha_minha_questao.service;

import github.felkng.olha_minha_questao.domain.entity.Area;
import github.felkng.olha_minha_questao.domain.entity.Folder;
import github.felkng.olha_minha_questao.domain.entity.FolderType;
import github.felkng.olha_minha_questao.domain.entity.Subject;
import github.felkng.olha_minha_questao.domain.entity.User;
import github.felkng.olha_minha_questao.domain.repository.AreaRepository;
import github.felkng.olha_minha_questao.domain.repository.FolderRepository;
import github.felkng.olha_minha_questao.domain.repository.SubjectRepository;
import github.felkng.olha_minha_questao.dto.flashcard.FlashcardResponseDTO;
import github.felkng.olha_minha_questao.dto.user.UserSummaryDTO;
import github.felkng.olha_minha_questao.exception.ResourceNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FlashcardDeckPdfServiceTest {

    @Mock
    private FolderRepository folderRepository;

    @Mock
    private FolderService folderService;

    @Mock
    private AreaRepository areaRepository;

    @Mock
    private SubjectRepository subjectRepository;

    @InjectMocks
    private FlashcardDeckPdfService pdfService;

    private Folder buildFlashcardFolder() {
        User owner = new User();
        owner.setId(1L);
        owner.setName("Felipe");

        return Folder.builder()
                .id(10L)
                .name("Revisão Final: Sistemas & Redes")
                .description("Resumo intensivo para a prova de domingo.")
                .color("#5aa6e2")
                .folderType(FolderType.FLASHCARD)
                .createdByUser(owner)
                .build();
    }

    private List<FlashcardResponseDTO> buildSampleFlashcards() {
        UserSummaryDTO author = UserSummaryDTO.builder().id(1L).name("Felipe").build();
        Instant now = Instant.now();

        FlashcardResponseDTO card1 = FlashcardResponseDTO.builder()
                .id(1L)
                .front("Qual a diferença entre **TCP** e *UDP*?")
                .back("`TCP` é orientado à conexão e garante entrega ordenada.\n`UDP` é não orientado à conexão e possui menor overhead.")
                .areaId(100L)
                .areaName("Redes de Computadores")
                .subjectId(200L)
                .subjectName("Camada de Transporte")
                .createdByUser(author)
                .createdAt(now)
                .updatedAt(now)
                .build();

        FlashcardResponseDTO card2 = FlashcardResponseDTO.builder()
                .id(2L)
                .front("Como evitar SQL Injection com `PreparedStatement` & parâmetros <seguros>?")
                .back("Usando placeholders `?`:\n```sql\nSELECT * FROM users WHERE id = ? AND age > 18;\n```\n| Método | Seguro? |\n| --- | --- |\n| PreparedStatement | Sim |\n| Concatenação | Não |")
                .areaId(101L)
                .areaName("Segurança da Informação")
                .subjectId(201L)
                .subjectName("Desenvolvimento Seguro")
                .createdByUser(author)
                .createdAt(now)
                .updatedAt(now)
                .build();

        FlashcardResponseDTO card3 = FlashcardResponseDTO.builder()
                .id(3L)
                .front("O que significa <mark>ACID</mark> em bancos de dados?")
                .back("<u>Atomicidade</u>, <u>Consistência</u>, <u>Isolamento</u> e <u>Durabilidade</u>.")
                .createdByUser(author)
                .createdAt(now)
                .updatedAt(now)
                .build();

        return List.of(card1, card2, card3);
    }

    @Test
    @DisplayName("Deve gerar PDF válido agrupado por área e matéria com sumário e metadados")
    void testGenerateDeckPdfGroupedWithToc() {
        Folder folder = buildFlashcardFolder();
        when(folderRepository.findById(10L)).thenReturn(Optional.of(folder));
        when(folderService.getFlashcardsInFolder(10L, null, null, null)).thenReturn(buildSampleFlashcards());

        FlashcardDeckPdfService.PdfDocument doc = pdfService.generateDeckPdf(
                10L,
                FlashcardDeckPdfService.GroupBy.AREA_SUBJECT,
                FlashcardDeckPdfService.Layout.SUMMARY,
                true,
                true,
                true,
                null,
                null,
                null
        );

        assertThat(doc).isNotNull();
        assertThat(doc.fileName()).isEqualTo("resumo-revisao-final-sistemas-redes.pdf");
        assertThat(doc.bytes()).isNotNull();
        assertThat(doc.bytes().length).isGreaterThan(1000);
        String header = new String(doc.bytes(), 0, 5, StandardCharsets.US_ASCII);
        assertThat(header).isEqualTo("%PDF-");
    }

    @Test
    @DisplayName("Deve gerar PDF em modo compacto, sem agrupamento, sem respostas e com filtros")
    void testGenerateDeckPdfCompactWithoutAnswersAndWithFilters() {
        Folder folder = buildFlashcardFolder();
        Area area = Area.builder().id(100L).name("Redes de Computadores").build();
        Subject subject = Subject.builder().id(200L).name("Camada de Transporte").area(area).build();

        when(folderRepository.findById(10L)).thenReturn(Optional.of(folder));
        when(folderService.getFlashcardsInFolder(10L, 100L, 200L, "TCP"))
                .thenReturn(List.of(buildSampleFlashcards().get(0)));
        when(areaRepository.findById(100L)).thenReturn(Optional.of(area));
        when(subjectRepository.findById(200L)).thenReturn(Optional.of(subject));

        FlashcardDeckPdfService.PdfDocument doc = pdfService.generateDeckPdf(
                10L,
                FlashcardDeckPdfService.GroupBy.NONE,
                FlashcardDeckPdfService.Layout.COMPACT,
                false,
                false,
                false,
                100L,
                200L,
                "TCP"
        );

        assertThat(doc.bytes()).isNotNull();
        assertThat(doc.bytes().length).isGreaterThan(1000);
        String header = new String(doc.bytes(), 0, 5, StandardCharsets.US_ASCII);
        assertThat(header).isEqualTo("%PDF-");
    }

    @Test
    @DisplayName("Deve gerar PDF válido mesmo quando o deck estiver vazio")
    void testGenerateDeckPdfEmpty() {
        Folder folder = buildFlashcardFolder();
        when(folderRepository.findById(10L)).thenReturn(Optional.of(folder));
        when(folderService.getFlashcardsInFolder(10L, null, null, null)).thenReturn(List.of());

        FlashcardDeckPdfService.PdfDocument doc = pdfService.generateDeckPdf(
                10L,
                FlashcardDeckPdfService.GroupBy.AREA_SUBJECT,
                FlashcardDeckPdfService.Layout.SUMMARY,
                true,
                true,
                true,
                null,
                null,
                null
        );

        assertThat(doc.bytes()).isNotNull();
        String header = new String(doc.bytes(), 0, 5, StandardCharsets.US_ASCII);
        assertThat(header).isEqualTo("%PDF-");
    }

    @Test
    @DisplayName("Deve lançar ResourceNotFoundException quando a pasta não existir")
    void testGenerateDeckPdfNotFound() {
        when(folderRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> pdfService.generateDeckPdf(
                999L,
                FlashcardDeckPdfService.GroupBy.AREA_SUBJECT,
                FlashcardDeckPdfService.Layout.SUMMARY,
                true,
                true,
                true,
                null,
                null,
                null
        )).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Deve lançar IllegalArgumentException quando a pasta não for do tipo FLASHCARD")
    void testGenerateDeckPdfWrongFolderType() {
        Folder questionFolder = Folder.builder()
                .id(20L)
                .name("Caderno de Questões")
                .folderType(FolderType.QUESTION)
                .build();
        when(folderRepository.findById(20L)).thenReturn(Optional.of(questionFolder));

        assertThatThrownBy(() -> pdfService.generateDeckPdf(
                20L,
                FlashcardDeckPdfService.GroupBy.AREA_SUBJECT,
                FlashcardDeckPdfService.Layout.SUMMARY,
                true,
                true,
                true,
                null,
                null,
                null
        )).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Deve escapar caracteres XML e converter markdown para XHTML válido")
    void testFormatRichTextToXhtml() {
        String html = pdfService.formatRichTextToXhtml("A & B < C **negrito** `x < y` <u>sub</u>");
        assertThat(html).contains("A &amp; B &lt; C");
        assertThat(html).contains("<strong>negrito</strong>");
        assertThat(html).contains("<code class=\"inline-code\">x &lt; y</code>");
        assertThat(html).contains("<u>sub</u>");
    }
}
