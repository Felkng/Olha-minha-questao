import { Question } from '../types';

export interface DetailedQuestionResultLike {
  questionId: number;
  selectedAlternativeId?: number;
  selectedAlternativeLetter?: string;
  correctAlternativeId?: number;
  isCorrect: boolean;
  discursiveScore?: number | null;
  discursiveAnswer?: string | null;
}

export interface DiscursiveScoreItem {
  questionId: number;
  identifier: string;
  score: number | null;
  hasAnswer: boolean;
}

export interface ExamScoreBreakdown {
  objectiveTotal: number;
  objectiveCorrect: number;
  objectivePercentage: number;
  discursiveItems: DiscursiveScoreItem[];
}

export interface AggregateErrorScore {
  totalObjective: number;
  correctCount: number;
  wrongCount: number;
  blankCount: number;
  netPoints: number;
  netPercentage: number;
}

const TRUE_FALSE_IDENTIFIER_PAIRS = [
  new Set(['C', 'E']),
  new Set(['V', 'F']),
];

const TRUE_FALSE_TEXT_PAIRS = [
  new Set(['certo', 'errado']),
  new Set(['certa', 'errada']),
  new Set(['verdadeiro', 'falso']),
  new Set(['verdadeira', 'falsa']),
  new Set(['correto', 'incorreto']),
  new Set(['correta', 'incorreta']),
  new Set(['sim', 'nao']),
];

const normalizeLabel = (value?: string): string =>
  (value || '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]/g, '')
    .trim();

export const isTrueFalseQuestion = (question: Question): boolean => {
  if (question.questionType === 'DISCURSIVE') {
    return false;
  }
  const alts = question.alternatives || [];
  if (alts.length !== 2) {
    return false;
  }

  const idSet = new Set(alts.map((a) => (a.identifier || '').trim().toUpperCase()));
  if (TRUE_FALSE_IDENTIFIER_PAIRS.some((pair) => pair.size === idSet.size && [...pair].every((v) => idSet.has(v)))) {
    return true;
  }

  const textSet = new Set(alts.map((a) => normalizeLabel(a.text)));
  return TRUE_FALSE_TEXT_PAIRS.some((pair) => pair.size === textSet.size && [...pair].every((v) => textSet.has(v)));
};

export const isTrueFalseExam = (questions: Question[]): boolean => {
  const objective = (questions || []).filter((q) => q.questionType !== 'DISCURSIVE');
  if (objective.length === 0) {
    return false;
  }
  const tfCount = objective.filter(isTrueFalseQuestion).length;
  return tfCount / objective.length >= 0.8;
};

export const computeAggregateErrorScore = (
  questions: Question[],
  detailedResults: DetailedQuestionResultLike[],
  localAnswers?: Record<number, number>
): AggregateErrorScore => {
  const objective = (questions || []).filter((q) => q.questionType !== 'DISCURSIVE');
  let correctCount = 0;
  let wrongCount = 0;
  let blankCount = 0;

  for (const q of objective) {
    const detail = detailedResults.find((d) => d.questionId === q.id);
    const alts = q.alternatives || [];
    const isAnnulled = alts.length > 0 && alts.every((a) => a.isCorrect);

    const userSelectedId = localAnswers?.[q.id] ?? detail?.selectedAlternativeId;
    const selectedAlt = alts.find(
      (a) =>
        (userSelectedId && a.id === userSelectedId) ||
        (detail?.selectedAlternativeLetter &&
          a.identifier.toUpperCase() === detail.selectedAlternativeLetter.toUpperCase())
    );
    const hasSelection = Boolean(selectedAlt || userSelectedId || detail?.selectedAlternativeLetter);

    if (isAnnulled) {
      correctCount++;
      continue;
    }

    if (!hasSelection) {
      blankCount++;
      continue;
    }

    const fallbackCorrectAlt = alts.find((a) => a.isCorrect);
    const correctAltId = detail?.correctAlternativeId ?? fallbackCorrectAlt?.id;
    const isCorrect =
      detail?.isCorrect !== undefined
        ? detail.isCorrect
        : Boolean(selectedAlt && correctAltId && selectedAlt.id === correctAltId);

    if (isCorrect) {
      correctCount++;
    } else {
      wrongCount++;
    }
  }

  const totalObjective = objective.length;
  const netPoints = correctCount - wrongCount;
  const netPercentage =
    totalObjective > 0 ? Math.round((Math.max(0, netPoints) / totalObjective) * 100) : 0;

  return {
    totalObjective,
    correctCount,
    wrongCount,
    blankCount,
    netPoints,
    netPercentage,
  };
};

export const computeExamScoreBreakdown = (
  questions: Question[],
  detailedResults: DetailedQuestionResultLike[],
  localAnswers?: Record<number, number>,
  localDiscursiveAnswers?: Record<number, string>
): ExamScoreBreakdown => {
  let objectiveTotal = 0;
  let objectiveCorrect = 0;
  const discursiveItems: DiscursiveScoreItem[] = [];

  for (const q of questions || []) {
    const detail = detailedResults.find((d) => d.questionId === q.id);

    if (q.questionType === 'DISCURSIVE') {
      const answerText = detail?.discursiveAnswer ?? localDiscursiveAnswers?.[q.id] ?? '';
      const hasAnswer = Boolean(answerText && answerText.trim().length > 0);
      const score =
        detail?.discursiveScore !== undefined && detail?.discursiveScore !== null
          ? detail.discursiveScore
          : null;
      discursiveItems.push({
        questionId: q.id,
        identifier: q.identifier || String(q.id),
        score,
        hasAnswer,
      });
      continue;
    }

    objectiveTotal++;
    const alts = q.alternatives || [];
    const isAnnulled = alts.length > 0 && alts.every((a) => a.isCorrect);
    if (isAnnulled) {
      objectiveCorrect++;
      continue;
    }

    const userSelectedId = localAnswers?.[q.id] ?? detail?.selectedAlternativeId;
    const selectedAlt = alts.find(
      (a) =>
        (userSelectedId && a.id === userSelectedId) ||
        (detail?.selectedAlternativeLetter &&
          a.identifier.toUpperCase() === detail.selectedAlternativeLetter.toUpperCase())
    );
    const fallbackCorrectAlt = alts.find((a) => a.isCorrect);
    const correctAltId = detail?.correctAlternativeId ?? fallbackCorrectAlt?.id;
    const isCorrect =
      detail?.isCorrect !== undefined
        ? detail.isCorrect
        : Boolean(selectedAlt && correctAltId && selectedAlt.id === correctAltId);

    if (isCorrect) {
      objectiveCorrect++;
    }
  }

  const objectivePercentage =
    objectiveTotal > 0
      ? Math.round((objectiveCorrect * 10000) / objectiveTotal) / 100
      : 0;

  return {
    objectiveTotal,
    objectiveCorrect,
    objectivePercentage,
    discursiveItems,
  };
};
