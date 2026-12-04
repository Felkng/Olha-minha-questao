package github.felkng.olha_minha_questao.controller;

import github.felkng.olha_minha_questao.domain.entity.FolderType;
import github.felkng.olha_minha_questao.dto.folder.FolderRequestDTO;
import github.felkng.olha_minha_questao.dto.folder.FolderResponseDTO;
import github.felkng.olha_minha_questao.dto.folder.SavedQuestionResponseDTO;
import github.felkng.olha_minha_questao.dto.question.QuestionResponseDTO;
import github.felkng.olha_minha_questao.dto.test.TestResponseDTO;
import github.felkng.olha_minha_questao.service.FlashcardDeckPdfService;
import github.felkng.olha_minha_questao.service.FolderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/folders")
@RequiredArgsConstructor
public class FolderController {

    private final FolderService folderService;
    private final FlashcardDeckPdfService flashcardDeckPdfService;

    @GetMapping
    public ResponseEntity<List<FolderResponseDTO>> findAll(
            @RequestParam(required = false) FolderType type,
            @RequestParam(required = false) Long createdByUserId,
            @org.springframework.web.bind.annotation.RequestHeader(name = "X-User-Id", required = false) Long currentUserId) {
        return ResponseEntity.ok(folderService.findAll(type, createdByUserId, currentUserId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<FolderResponseDTO> findById(@PathVariable Long id) {
        return ResponseEntity.ok(folderService.findById(id));
    }

    @PostMapping
    public ResponseEntity<FolderResponseDTO> create(
            @Valid @RequestBody FolderRequestDTO dto,
            @org.springframework.web.bind.annotation.RequestHeader(name = "X-User-Id", required = false) Long userId) {
        FolderResponseDTO created = folderService.create(dto, userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<FolderResponseDTO> update(
            @PathVariable Long id,
            @Valid @RequestBody FolderRequestDTO dto,
            @org.springframework.web.bind.annotation.RequestHeader(name = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(folderService.update(id, dto, userId));
    }

    @org.springframework.web.bind.annotation.PatchMapping("/{id}/visibility")
    public ResponseEntity<FolderResponseDTO> toggleVisibility(
            @PathVariable Long id,
            @org.springframework.web.bind.annotation.RequestHeader(name = "X-User-Id", required = false) Long userId) {
        return ResponseEntity.ok(folderService.toggleVisibility(id, userId));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable Long id,
            @org.springframework.web.bind.annotation.RequestHeader(name = "X-User-Id", required = false) Long userId) {
        folderService.delete(id, userId);
        return ResponseEntity.noContent().build();
    }

    // Flashcards na Pasta
    @GetMapping("/{id}/flashcards")
    public ResponseEntity<List<github.felkng.olha_minha_questao.dto.flashcard.FlashcardResponseDTO>> getFlashcardsInFolder(
            @PathVariable Long id,
            @RequestParam(required = false) Long areaId,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) String search) {
        return ResponseEntity.ok(folderService.getFlashcardsInFolder(id, areaId, subjectId, search));
    }

    @GetMapping("/{id}/flashcards/pdf")
    public ResponseEntity<byte[]> exportFlashcardDeckPdf(
            @PathVariable Long id,
            @RequestParam(defaultValue = "AREA_SUBJECT") FlashcardDeckPdfService.GroupBy groupBy,
            @RequestParam(defaultValue = "SUMMARY") FlashcardDeckPdfService.Layout layout,
            @RequestParam(defaultValue = "true") boolean includeToc,
            @RequestParam(defaultValue = "true") boolean includeMetadata,
            @RequestParam(defaultValue = "true") boolean includeAnswers,
            @RequestParam(required = false) Long areaId,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) String search) {
        FlashcardDeckPdfService.PdfDocument pdf = flashcardDeckPdfService.generateDeckPdf(
                id,
                groupBy,
                layout,
                includeToc,
                includeMetadata,
                includeAnswers,
                areaId,
                subjectId,
                search
        );
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + pdf.fileName() + "\"")
                .body(pdf.bytes());
    }

    @PostMapping("/{id}/flashcards/{flashcardId}")
    public ResponseEntity<Void> addFlashcardToFolder(
            @PathVariable Long id,
            @PathVariable Long flashcardId,
            @RequestParam(required = false) String notes) {
        folderService.addFlashcardToFolder(id, flashcardId, notes);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @DeleteMapping("/{id}/flashcards/{flashcardId}")
    public ResponseEntity<Void> removeFlashcardFromFolder(
            @PathVariable Long id,
            @PathVariable Long flashcardId) {
        folderService.removeFlashcardFromFolder(id, flashcardId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/by-flashcard/{flashcardId}")
    public ResponseEntity<List<Long>> getFolderIdsForFlashcard(@PathVariable Long flashcardId) {
        return ResponseEntity.ok(folderService.getFolderIdsForFlashcard(flashcardId));
    }

    // Questões Salvas
    @GetMapping("/{id}/questions")
    public ResponseEntity<List<QuestionResponseDTO>> getQuestionsInFolder(@PathVariable Long id) {
        return ResponseEntity.ok(folderService.getQuestionsInFolder(id));
    }

    @PostMapping("/{id}/questions/{questionId}")
    public ResponseEntity<SavedQuestionResponseDTO> addQuestionToFolder(
            @PathVariable Long id,
            @PathVariable Long questionId,
            @RequestParam(required = false) String notes) {
        SavedQuestionResponseDTO saved = folderService.addQuestionToFolder(id, questionId, notes);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @DeleteMapping("/{id}/questions/{questionId}")
    public ResponseEntity<Void> removeQuestionFromFolder(
            @PathVariable Long id,
            @PathVariable Long questionId) {
        folderService.removeQuestionFromFolder(id, questionId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/by-question/{questionId}")
    public ResponseEntity<List<Long>> getFolderIdsForQuestion(@PathVariable Long questionId) {
        return ResponseEntity.ok(folderService.getFolderIdsForQuestion(questionId));
    }

    // Provas Salvas
    @GetMapping("/{id}/tests")
    public ResponseEntity<List<TestResponseDTO>> getTestsInFolder(@PathVariable Long id) {
        return ResponseEntity.ok(folderService.getTestsInFolder(id));
    }

    @PostMapping("/{id}/tests/{testId}")
    public ResponseEntity<Void> addTestToFolder(
            @PathVariable Long id,
            @PathVariable Long testId,
            @RequestParam(required = false) String notes) {
        folderService.addTestToFolder(id, testId, notes);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @DeleteMapping("/{id}/tests/{testId}")
    public ResponseEntity<Void> removeTestFromFolder(
            @PathVariable Long id,
            @PathVariable Long testId) {
        folderService.removeTestFromFolder(id, testId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/by-test/{testId}")
    public ResponseEntity<List<Long>> getFolderIdsForTest(@PathVariable Long testId) {
        return ResponseEntity.ok(folderService.getFolderIdsForTest(testId));
    }
}
