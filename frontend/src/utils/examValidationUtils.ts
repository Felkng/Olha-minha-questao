import { QuestionType } from '../types';

export interface ValidatableAlternative {
  identifier: string;
  text: string;
  images?: string[];
  isCorrect?: boolean;
}

export interface ValidatableQuestion {
  id: string;
  identifier: string;
  questionType: QuestionType;
  enunciado: string;
  alternatives: ValidatableAlternative[];
}

export interface QuestionValidationResult {
  questionId: string;
  unequalAlternativesCount: boolean;
  expectedAlternativesCount: number | null;
  actualAlternativesCount: number;
  duplicateAlternativeIdentifiers: string[];
  hasEmptyAlternativeIdentifier: boolean;
  lessThanTwoAlternatives: boolean;
  emptyEnunciado: boolean;
  emptyAlternativeCount: number;
  needsReview: boolean;
  hasBlockingError: boolean;
  reviewMessages: string[];
  blockingMessages: string[];
}

export interface ExamValidationSummary {
  majorityAlternativesCount: number | null;
  byQuestionId: Record<string, QuestionValidationResult>;
  unequalAlternativesQuestionsCount: number;
  duplicateAltIdQuestionsCount: number;
  emptyAltContentQuestionsCount: number;
  totalNeedsReviewCount: number;
  totalBlockingErrorCount: number;
}

/**
 * Calcula a quantidade majoritária (moda) de alternativas entre as questões objetivas.
 * Em caso de empate, prefere a maior quantidade (ex: 5 sobre 4).
 */
export function computeMajorityAlternativesCount(questions: ValidatableQuestion[]): number | null {
  const objective = questions.filter((q) => q.questionType !== 'DISCURSIVE');
  if (objective.length < 2) {
    return null;
  }

  const freq: Record<number, number> = {};
  for (const q of objective) {
    const count = q.alternatives.length;
    if (count > 0) {
      freq[count] = (freq[count] || 0) + 1;
    }
  }

  let bestCount: number | null = null;
  let bestFreq = 0;

  for (const [countStr, countFreq] of Object.entries(freq)) {
    const countNum = Number(countStr);
    if (countFreq > bestFreq || (countFreq === bestFreq && (bestCount === null || countNum > bestCount))) {
      bestFreq = countFreq;
      bestCount = countNum;
    }
  }

  return bestCount;
}

export function findDuplicateAlternativeIdentifiers(alternatives: ValidatableAlternative[]): string[] {
  const counts: Record<string, number> = {};
  const originalLabel: Record<string, string> = {};

  for (const alt of alternatives) {
    const norm = (alt.identifier || '').trim().toUpperCase();
    if (!norm) continue;
    counts[norm] = (counts[norm] || 0) + 1;
    if (!originalLabel[norm]) {
      originalLabel[norm] = norm;
    }
  }

  return Object.keys(counts)
    .filter((k) => counts[k] > 1)
    .map((k) => originalLabel[k]);
}

export function validateExtractedExam(questions: ValidatableQuestion[]): ExamValidationSummary {
  const majorityCount = computeMajorityAlternativesCount(questions);
  const byQuestionId: Record<string, QuestionValidationResult> = {};

  let unequalAlternativesQuestionsCount = 0;
  let duplicateAltIdQuestionsCount = 0;
  let emptyAltContentQuestionsCount = 0;
  let totalNeedsReviewCount = 0;
  let totalBlockingErrorCount = 0;

  for (const q of questions) {
    const isDiscursive = q.questionType === 'DISCURSIVE';
    const actualCount = q.alternatives.length;
    const emptyEnunciado = !(q.enunciado || '').trim();

    const duplicateAlternativeIdentifiers = isDiscursive
      ? []
      : findDuplicateAlternativeIdentifiers(q.alternatives);
    const hasEmptyAlternativeIdentifier = isDiscursive
      ? false
      : q.alternatives.some((a) => !(a.identifier || '').trim());
    const lessThanTwoAlternatives = !isDiscursive && actualCount < 2;
    const unequalAlternativesCount =
      !isDiscursive && majorityCount !== null && actualCount !== majorityCount;
    const emptyAlternativeCount = isDiscursive
      ? 0
      : q.alternatives.filter(
          (a) => !(a.text || '').trim() && (!a.images || a.images.length === 0)
        ).length;

    const blockingMessages: string[] = [];
    const reviewMessages: string[] = [];

    if (emptyEnunciado) {
      blockingMessages.push('O enunciado da questão está em branco.');
    }
    if (lessThanTwoAlternatives) {
      blockingMessages.push('Questões objetivas precisam ter no mínimo 2 alternativas.');
    }
    if (hasEmptyAlternativeIdentifier) {
      blockingMessages.push('Há alternativa sem identificador preenchido.');
    }
    if (duplicateAlternativeIdentifiers.length > 0) {
      blockingMessages.push(
        `Identificadores de alternativas repetidos: ${duplicateAlternativeIdentifiers.join(', ')}.`
      );
    }

    if (unequalAlternativesCount && majorityCount !== null) {
      reviewMessages.push(
        `Possui ${actualCount} alternativa(s), diferente da maioria da prova (${majorityCount}).`
      );
    }
    if (emptyAlternativeCount > 0) {
      reviewMessages.push(
        `${emptyAlternativeCount} alternativa(s) sem texto ou imagem preenchidos.`
      );
    }

    const hasBlockingError = blockingMessages.length > 0;
    const needsReview = hasBlockingError || reviewMessages.length > 0;

    if (unequalAlternativesCount) unequalAlternativesQuestionsCount++;
    if (duplicateAlternativeIdentifiers.length > 0) duplicateAltIdQuestionsCount++;
    if (emptyAlternativeCount > 0) emptyAltContentQuestionsCount++;
    if (needsReview) totalNeedsReviewCount++;
    if (hasBlockingError) totalBlockingErrorCount++;

    byQuestionId[q.id] = {
      questionId: q.id,
      unequalAlternativesCount,
      expectedAlternativesCount: majorityCount,
      actualAlternativesCount: actualCount,
      duplicateAlternativeIdentifiers,
      hasEmptyAlternativeIdentifier,
      lessThanTwoAlternatives,
      emptyEnunciado,
      emptyAlternativeCount,
      needsReview,
      hasBlockingError,
      reviewMessages,
      blockingMessages,
    };
  }

  return {
    majorityAlternativesCount: majorityCount,
    byQuestionId,
    unequalAlternativesQuestionsCount,
    duplicateAltIdQuestionsCount,
    emptyAltContentQuestionsCount,
    totalNeedsReviewCount,
    totalBlockingErrorCount,
  };
}
