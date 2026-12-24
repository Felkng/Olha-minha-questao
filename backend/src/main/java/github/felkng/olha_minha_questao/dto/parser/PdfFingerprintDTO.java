package github.felkng.olha_minha_questao.dto.parser;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class PdfFingerprintDTO {
    private String fileHash;
    private String examCode;
    private String detectedTitle;
    private Integer detectedYear;
    private String detectedBanca;
    private String detectedColor;
    private Integer questionCountEstimate;
    private Integer totalPages;
    private String textSignature;
}
