export interface FormAlternative {
  id?: number;
  identifier: string;
  text: string;
  images?: string[];
  isCorrect?: boolean;
}

/**
 * Regex para capturar tags de imagens markdown:
 * ![...](url) onde url pode ser data:image/..., http(s)://... ou /api/v1/images/...
 */
export const MARKDOWN_IMAGE_REGEX = /!\[.*?\]\((data:image\/[^)]+|https?:\/\/[^)]+|\/api\/v1\/images\/[^)]+)\)/g;

/**
 * Extrai URLs de imagens markdown embutidas no texto da alternativa,
 * combinando-as com imagens já presentes na lista sem gerar duplicatas,
 * e retorna o texto limpo sem as tags de imagem.
 */
export function extractAlternativeImagesAndText(
  rawText: string = '',
  existingImages: string[] = []
): { cleanText: string; images: string[] } {
  const extractedImages: string[] = [];
  const cleanText = (rawText || '')
    .replace(MARKDOWN_IMAGE_REGEX, (_, url) => {
      extractedImages.push(url);
      return '';
    })
    .trim();

  const combinedImages = [...existingImages];
  for (const img of extractedImages) {
    if (!combinedImages.includes(img)) {
      combinedImages.push(img);
    }
  }

  return {
    cleanText,
    images: combinedImages,
  };
}

/**
 * Converte as alternativas do formulário para o formato exigido pela API,
 * embutindo as imagens de `images` como tags markdown ![Imagem](url) no texto da alternativa.
 */
export function serializeAlternativesForApi(
  alternatives: FormAlternative[],
  isAnnulled: boolean = false,
  correctAltIndex?: number
): { id?: number; identifier: string; text: string; isCorrect: boolean; images?: string[] }[] {
  return alternatives.map((alt, idx) => {
    const cleanText = (alt.text || '').trim();
    const existingImagesInText = new Set<string>();
    let match;
    const regex = new RegExp(MARKDOWN_IMAGE_REGEX.source, 'g');
    while ((match = regex.exec(cleanText)) !== null) {
      existingImagesInText.add(match[1]);
    }

    const newMdImages = (alt.images || [])
      .filter((img) => !existingImagesInText.has(img))
      .map((img) => `![Imagem](${img})`)
      .join('\n');

    const combined = [cleanText, newMdImages].filter(Boolean).join('\n');
    const isCorrect = isAnnulled
      ? true
      : correctAltIndex !== undefined
      ? idx === correctAltIndex
      : Boolean(alt.isCorrect);

    return {
      id: alt.id,
      identifier: alt.identifier.trim(),
      text: combined || (alt.images && alt.images.length > 0 ? '[Imagem]' : `[Opção ${alt.identifier.trim()}]`),
      isCorrect,
      images: alt.images && alt.images.length > 0 ? alt.images : undefined,
    };
  });
}

/**
 * Lê arquivos de imagem (FileList ou array de File) e devolve as strings DataURL Base64.
 */
export function processImageFiles(
  files: FileList | File[],
  onImagesLoaded: (dataUrls: string[]) => void
) {
  const imageFiles = Array.from(files).filter((file) => file.type.startsWith('image/'));
  if (imageFiles.length === 0) return;

  const results: string[] = [];
  let remaining = imageFiles.length;

  imageFiles.forEach((file) => {
    const reader = new FileReader();
    reader.onload = (e) => {
      if (e.target?.result) {
        results.push(e.target.result as string);
      }
      remaining--;
      if (remaining === 0) {
        onImagesLoaded(results);
      }
    };
    reader.readAsDataURL(file);
  });
}

/**
 * Extrai arquivos do tipo imagem a partir de um objeto DataTransfer (Clipboard ou Drag & Drop).
 */
export function extractImagesFromDataTransfer(data: DataTransfer | null): File[] {
  if (!data) return [];
  const imageFiles: File[] = [];

  if (data.files && data.files.length > 0) {
    for (let i = 0; i < data.files.length; i++) {
      const file = data.files[i];
      if (file.type.startsWith('image/')) {
        imageFiles.push(file);
      }
    }
  }

  if (imageFiles.length === 0 && data.items && data.items.length > 0) {
    for (let i = 0; i < data.items.length; i++) {
      const item = data.items[i];
      if (item.type.startsWith('image/')) {
        const file = item.getAsFile();
        if (file) {
          imageFiles.push(file);
        }
      }
    }
  }

  return imageFiles;
}
