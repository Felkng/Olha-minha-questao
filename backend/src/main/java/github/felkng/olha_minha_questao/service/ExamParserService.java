package github.felkng.olha_minha_questao.service;

import github.felkng.olha_minha_questao.domain.entity.AnswerKeyCache;
import github.felkng.olha_minha_questao.domain.entity.Area;
import github.felkng.olha_minha_questao.domain.repository.AnswerKeyCacheRepository;
import github.felkng.olha_minha_questao.domain.repository.AreaRepository;
import github.felkng.olha_minha_questao.dto.parser.AvailableProvaDTO;
import github.felkng.olha_minha_questao.dto.parser.ParsedAnswerKeyDTO;
import github.felkng.olha_minha_questao.dto.parser.ParsedAnswerKeyResponseDTO;
import github.felkng.olha_minha_questao.dto.parser.ParsedQuestionDTO;
import github.felkng.olha_minha_questao.exception.RateLimitExceededException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.time.Duration;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@Slf4j
public class ExamParserService {

    private final RestClient restClient;
    private final AnswerKeyCacheRepository answerKeyCacheRepository;
    private final AreaRepository areaRepository;
    private final ObjectMapper objectMapper;

    public ExamParserService(String workerUrl) {
        this(workerUrl, null, null, new ObjectMapper());
    }

    public ExamParserService(
            String workerUrl,
            AnswerKeyCacheRepository answerKeyCacheRepository,
            ObjectMapper objectMapper) {
        this(workerUrl, answerKeyCacheRepository, null, objectMapper);
    }

    @Autowired
    public ExamParserService(
            @Value("${app.pdf-worker.url:http://localhost:8001}") String workerUrl,
            AnswerKeyCacheRepository answerKeyCacheRepository,
            AreaRepository areaRepository,
            ObjectMapper objectMapper) {
        this.answerKeyCacheRepository = answerKeyCacheRepository;
        this.areaRepository = areaRepository;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(30).toMillis());
        factory.setReadTimeout((int) Duration.ofMinutes(5).toMillis());

        this.restClient = RestClient.builder()
                .baseUrl(workerUrl)
                .requestFactory(factory)
                .build();
    }

    public github.felkng.olha_minha_questao.dto.parser.ParserStatusDTO getParserStatus() {
        try {
            github.felkng.olha_minha_questao.dto.parser.ParserStatusDTO status = restClient.get()
                    .uri("/health")
                    .retrieve()
                    .body(github.felkng.olha_minha_questao.dto.parser.ParserStatusDTO.class);
            if (status != null) {
                status.setWorkerAvailable(true);
                return status;
            }
        } catch (Exception e) {
            log.warn("Nao foi possivel consultar /health do worker de PDF: {}", e.getMessage());
        }
        return github.felkng.olha_minha_questao.dto.parser.ParserStatusDTO.builder()
                .status("unavailable")
                .extractionMode("legacy")
                .aiEnabled(false)
                .model(null)
                .workerAvailable(false)
                .build();
    }

    public github.felkng.olha_minha_questao.dto.parser.ParsedExamResponseDTO parseExamPdf(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Arquivo PDF não fornecido ou vazio.");
        }

        try {
            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            ByteArrayResource resource = new ByteArrayResource(file.getBytes()) {
                @Override
                public String getFilename() {
                    return file.getOriginalFilename() != null ? file.getOriginalFilename() : "prova.pdf";
                }
            };
            body.add("file", resource);
            attachAvailableAreas(body);

            github.felkng.olha_minha_questao.dto.parser.ParsedExamResponseDTO response = restClient.post()
                    .uri("/parse-exam-pdf")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(github.felkng.olha_minha_questao.dto.parser.ParsedExamResponseDTO.class);

            if (response != null) {
                return response;
            }
            return new github.felkng.olha_minha_questao.dto.parser.ParsedExamResponseDTO();
        } catch (IOException e) {
            log.error("Erro ao ler bytes do arquivo PDF da prova", e);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Erro ao processar o arquivo PDF enviado.");
        } catch (Exception e) {
            log.error("Erro ao comunicar com o worker de PDF para prova", e);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Falha na extração do PDF da prova via Worker: " + e.getMessage());
        }
    }

    public ParsedAnswerKeyResponseDTO parseAnswerKeyPdf(MultipartFile file) {
        return parseAnswerKeyPdf(file, null, null);
    }

    public ParsedAnswerKeyResponseDTO parseAnswerKeyPdf(MultipartFile file, String provaName) {
        return parseAnswerKeyPdf(file, provaName, null);
    }

    public ParsedAnswerKeyResponseDTO parseAnswerKeyPdf(
            MultipartFile file,
            String provaName,
            Map<String, String> examContext) {
        return parseAnswerKeyPdf(file, provaName, examContext, null);
    }

    public ParsedAnswerKeyResponseDTO parseAnswerKeyPdf(
            MultipartFile file,
            String provaName,
            Map<String, String> examContext,
            Runnable beforeWorkerCall) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Arquivo PDF de gabarito não fornecido ou vazio.");
        }

        try {
            byte[] bytes = file.getBytes();
            String filename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "gabarito.pdf";
            return parseAnswerKeyPdfBytes(bytes, filename, provaName, examContext, beforeWorkerCall);
        } catch (IOException e) {
            log.error("Erro ao ler bytes do arquivo PDF do gabarito", e);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Erro ao processar o arquivo PDF do gabarito.");
        } catch (RateLimitExceededException | ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.error("Erro ao comunicar com o worker de PDF para gabarito", e);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Falha na extração do PDF do gabarito via Worker: " + e.getMessage());
        }
    }

    public github.felkng.olha_minha_questao.dto.parser.PdfInspectionDTO inspectPdf(byte[] pdfBytes, String filename) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        String safeName = (filename != null && !filename.isBlank()) ? filename : "prova.pdf";
        body.add("file", new ByteArrayResource(pdfBytes) {
            @Override
            public String getFilename() {
                return safeName;
            }
        });
        github.felkng.olha_minha_questao.dto.parser.PdfInspectionDTO response = restClient.post()
                .uri("/inspect-pdf")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(body)
                .retrieve()
                .body(github.felkng.olha_minha_questao.dto.parser.PdfInspectionDTO.class);
        return response != null ? response : new github.felkng.olha_minha_questao.dto.parser.PdfInspectionDTO();
    }

    public github.felkng.olha_minha_questao.dto.parser.ParsedExamResponseDTO parseExamPdfBatch(
            byte[] pdfBytes, String filename, int startPage, int endPage, int totalPages) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        String safeName = (filename != null && !filename.isBlank()) ? filename : "prova.pdf";
        body.add("file", new ByteArrayResource(pdfBytes) {
            @Override
            public String getFilename() {
                return safeName;
            }
        });
        attachAvailableAreas(body);
        String uri = "/parse-exam-batch?start_page=" + startPage + "&end_page=" + endPage + "&total_pages=" + totalPages;
        github.felkng.olha_minha_questao.dto.parser.ParsedExamResponseDTO response = restClient.post()
                .uri(uri)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(body)
                .retrieve()
                .body(github.felkng.olha_minha_questao.dto.parser.ParsedExamResponseDTO.class);
        return response != null ? response : new github.felkng.olha_minha_questao.dto.parser.ParsedExamResponseDTO();
    }

    public ParsedAnswerKeyResponseDTO parseAnswerKeyPdfBytes(
            byte[] pdfBytes, String filename, String provaName) {
        return parseAnswerKeyPdfBytes(pdfBytes, filename, provaName, null);
    }

    public ParsedAnswerKeyResponseDTO parseAnswerKeyPdfBytes(
            byte[] pdfBytes,
            String filename,
            String provaName,
            Map<String, String> examContext) {
        return parseAnswerKeyPdfBytes(pdfBytes, filename, provaName, examContext, null);
    }

    public ParsedAnswerKeyResponseDTO parseAnswerKeyPdfBytes(
            byte[] pdfBytes,
            String filename,
            String provaName,
            Map<String, String> examContext,
            Runnable beforeWorkerCall) {
        String fileHash = sha256Hex(pdfBytes);

        // 1. Check persistent answer_key_cache first (0ms, zero AI API calls)
        if (answerKeyCacheRepository != null && fileHash != null) {
            Optional<AnswerKeyCache> cachedOpt = answerKeyCacheRepository.findByFileHash(fileHash);
            if (cachedOpt.isPresent()) {
                try {
                    ParsedAnswerKeyResponseDTO cached = objectMapper.readValue(
                            cachedOpt.get().getPayloadJson(),
                            ParsedAnswerKeyResponseDTO.class
                    );
                    if (cached != null && ((cached.getAllProvasAnswers() != null && !cached.getAllProvasAnswers().isEmpty())
                            || (cached.getAnswers() != null && !cached.getAnswers().isEmpty()))) {
                        log.info("Gabarito servido do cache (hash={}...) sem chamar o worker.", fileHash.substring(0, 12));
                        applyBestProvaSelection(cached, provaName, examContext);
                        return cached;
                    }
                } catch (Exception e) {
                    log.warn("Falha ao desserializar cache de gabarito (hash={}): {}", fileHash, e.getMessage());
                }
            }
        }

        // 2. Enforce rate limit (or other pre-worker hook) only on cache miss
        if (beforeWorkerCall != null) {
            beforeWorkerCall.run();
        }

        // 3. Call worker with full exam context
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        String safeName = (filename != null && !filename.isBlank()) ? filename : "gabarito.pdf";
        body.add("file", new ByteArrayResource(pdfBytes) {
            @Override
            public String getFilename() {
                return safeName;
            }
        });

        StringBuilder uriBuilder = new StringBuilder("/parse-answer-key-pdf");
        Map<String, String> queryParams = new LinkedHashMap<>();
        if (provaName != null && !provaName.isBlank()) {
            queryParams.put("prova_name", provaName);
        }
        if (examContext != null) {
            for (Map.Entry<String, String> entry : examContext.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null && !entry.getValue().isBlank()) {
                    queryParams.put(entry.getKey(), entry.getValue());
                }
            }
        }
        if (!queryParams.isEmpty()) {
            uriBuilder.append("?");
            boolean first = true;
            for (Map.Entry<String, String> qp : queryParams.entrySet()) {
                if (!first) uriBuilder.append("&");
                uriBuilder.append(qp.getKey())
                        .append("=")
                        .append(java.net.URLEncoder.encode(qp.getValue(), StandardCharsets.UTF_8));
                first = false;
            }
        }

        ParsedAnswerKeyResponseDTO response = restClient.post()
                .uri(uriBuilder.toString())
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(body)
                .retrieve()
                .body(ParsedAnswerKeyResponseDTO.class);

        if (response == null) {
            return new ParsedAnswerKeyResponseDTO();
        }

        // 3. Persist AI extraction in answer_key_cache for instant reuse across cargos/exams
        if (answerKeyCacheRepository != null
                && fileHash != null
                && "ai".equalsIgnoreCase(response.getExtractionEngine())
                && ((response.getAllProvasAnswers() != null && !response.getAllProvasAnswers().isEmpty())
                    || (response.getAnswers() != null && !response.getAnswers().isEmpty()))) {
            try {
                if (answerKeyCacheRepository.findByFileHash(fileHash).isEmpty()) {
                    String json = objectMapper.writeValueAsString(response);
                    answerKeyCacheRepository.save(AnswerKeyCache.builder()
                            .fileHash(fileHash)
                            .payloadJson(json)
                            .extractionEngine(response.getExtractionEngine())
                            .extractionModel(response.getExtractionModel())
                            .build());
                }
            } catch (Exception e) {
                log.warn("Nao foi possivel salvar gabarito no cache: {}", e.getMessage());
            }
        }

        return response;
    }

    private void applyBestProvaSelection(
            ParsedAnswerKeyResponseDTO dto,
            String provaName,
            Map<String, String> examContext) {
        if (dto.getAllProvasAnswers() == null || dto.getAllProvasAnswers().isEmpty()) {
            return;
        }
        String query = buildSelectionQuery(provaName, examContext);
        if (query.isBlank()) {
            return;
        }

        // Direct exact match by ID or name
        for (AvailableProvaDTO p : dto.getAvailableProvas()) {
            if (p.getId() != null && (normalizeText(p.getId()).equals(normalizeText(provaName))
                    || normalizeText(p.getName()).equals(normalizeText(provaName)))) {
                selectProvaIntoDto(dto, p.getId());
                return;
            }
        }

        // Token-based fuzzy match against all available provas
        String normQuery = normalizeText(query);
        String[] queryTokens = normQuery.split("\\s+");
        String bestId = null;
        int bestScore = 0;

        for (AvailableProvaDTO p : dto.getAvailableProvas()) {
            String candidate = normalizeText((p.getId() != null ? p.getId() : "") + " " + (p.getName() != null ? p.getName() : ""));
            int score = 0;
            for (String token : queryTokens) {
                if (token.length() < 3) continue;
                if (candidate.contains(token)) {
                    score += token.length() >= 6 ? 3 : 2;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                bestId = p.getId();
            }
        }

        if (bestId != null && dto.getAllProvasAnswers().containsKey(bestId)) {
            selectProvaIntoDto(dto, bestId);
        }
    }

    private void selectProvaIntoDto(ParsedAnswerKeyResponseDTO dto, String provaId) {
        dto.setSelectedProva(provaId);
        List<ParsedAnswerKeyDTO> ans = dto.getAllProvasAnswers().get(provaId);
        if (ans != null) {
            dto.setAnswers(ans);
        }
        if (dto.getAllProvasSectionAnswers() != null && dto.getAllProvasSectionAnswers().containsKey(provaId)) {
            dto.setSectionAnswers(dto.getAllProvasSectionAnswers().get(provaId));
        }
    }

    private String buildSelectionQuery(String provaName, Map<String, String> examContext) {
        StringBuilder sb = new StringBuilder();
        if (provaName != null) sb.append(provaName).append(" ");
        if (examContext != null) {
            if (examContext.get("user_title") != null) sb.append(examContext.get("user_title")).append(" ");
            if (examContext.get("exam_detected_title") != null) sb.append(examContext.get("exam_detected_title")).append(" ");
        }
        return sb.toString().trim();
    }

    private String normalizeText(String raw) {
        if (raw == null) return "";
        String nfd = Normalizer.normalize(raw, Normalizer.Form.NFD);
        return nfd.replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase()
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    public Map<Integer, List<Integer>> mapTextualReferences(
            List<ParsedQuestionDTO> questions,
            List<github.felkng.olha_minha_questao.dto.parser.ParsedTextualReferenceDTO> textualReferences) {
        if (questions == null || questions.isEmpty() || textualReferences == null || textualReferences.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("questions", questions);
        payload.put("textualReferences", textualReferences);

        Map<String, Object> response = restClient.post()
                .uri("/ai/map-textual-references")
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(new ParameterizedTypeReference<Map<String, Object>>() {});

        Map<Integer, List<Integer>> result = new LinkedHashMap<>();
        if (response == null) {
            return result;
        }
        Object rawMappings = response.get("mappings");
        if (!(rawMappings instanceof List<?> mappingList)) {
            return result;
        }
        int numQuestions = questions.size();
        int numRefs = textualReferences.size();
        for (Object itemObj : mappingList) {
            if (!(itemObj instanceof Map<?, ?> item)) {
                continue;
            }
            Object qIdxObj = item.get("questionIndex");
            if (!(qIdxObj instanceof Number qNum)) {
                continue;
            }
            int qIdx = qNum.intValue();
            if (qIdx < 0 || qIdx >= numQuestions) {
                continue;
            }
            List<Integer> refIds = new java.util.ArrayList<>();
            Object rawRefs = item.get("textualReferenceIndices");
            if (rawRefs instanceof List<?> rList) {
                for (Object rObj : rList) {
                    if (rObj instanceof Number rNum) {
                        int rIdx = rNum.intValue();
                        if (rIdx >= 0 && rIdx < numRefs && !refIds.contains(rIdx)) {
                            refIds.add(rIdx);
                        }
                    }
                }
            }
            result.put(qIdx, refIds);
        }
        return result;
    }

    private void attachAvailableAreas(MultiValueMap<String, Object> body) {
        if (areaRepository == null) {
            return;
        }
        try {
            List<String> areaNames = areaRepository.findAllByOrderByNameAsc().stream()
                    .map(Area::getName)
                    .filter(n -> n != null && !n.isBlank())
                    .map(n -> n.trim().toUpperCase(java.util.Locale.ROOT))
                    .distinct()
                    .toList();
            if (!areaNames.isEmpty()) {
                body.add("available_areas", objectMapper.writeValueAsString(areaNames));
            }
        } catch (Exception e) {
            log.warn("Nao foi possivel carregar areas disponiveis para o worker: {}", e.getMessage());
        }
    }

    private String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(data));
        } catch (Exception e) {
            return null;
        }
    }
}
