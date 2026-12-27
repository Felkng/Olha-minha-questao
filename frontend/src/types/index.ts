export type DifficultyLevel = 'FACIL' | 'MEDIA' | 'DIFICIL' | 'SEM_DADOS';
export type FolderType = 'QUESTION' | 'TEST' | 'FLASHCARD';

export interface PageResponse<T> {
  content: T[];
  totalPages: number;
  totalElements: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
}

export interface Alternative {
  id?: number;
  identifier: string;
  text: string;
  isCorrect?: boolean;
  images?: string[];
}

export interface Origin {
  id: number;
  name: string;
  description?: string;
}

export interface Area {
  id: number;
  name: string;
  description?: string;
}

export interface Subject {
  id: number;
  name: string;
  description?: string;
  areaId: number;
  areaName?: string;
}

export type UserRole = 'GENERAL' | 'ADMIN';

export interface UserSummary {
  id: number;
  name: string;
  email: string;
  role: UserRole;
  isBlocked?: boolean;
  createdAt?: string;
}

export interface UserUpdateRequest {
  name?: string;
  email?: string;
  currentPassword?: string;
  newPassword?: string;
  role?: 'ADMIN' | 'GENERAL';
  isBlocked?: boolean;
}

export interface AuthResponse {
  user: UserSummary;
  token?: string;
}

export interface DailyActivity {
  date: string;
  count: number;
  questionsCount?: number;
  flashcardSessionsCount?: number;
  flashcardsCount?: number;
}

export interface UserFlashcardStats {
  totalSessions: number;
  totalCardsStudied: number;
  totalCorrect: number;
  totalWrong: number;
  totalSkipped: number;
  totalTimeSpentSeconds: number;
  generalAccuracyPercentage: number;
  performanceByArea?: CategoryPerformance[];
  performanceBySubject?: CategoryPerformance[];
}

export interface CategoryPerformance {
  id: number;
  name: string;
  totalQuestions: number;
  correctAnswers: number;
  accuracyPercentage: number;
}

export interface UserComparison {
  userRank: number;
  totalUsers: number;
  topPercentage: number;
  percentileRank: number;
  userAccuracy: number;
  globalAverageAccuracy: number;
  userTotalResolved: number;
  globalAverageResolved: number;
}

export interface UserProfile {
  id: number;
  name: string;
  email: string;
  role: UserRole;
  createdAt: string;
  totalResolved: number;
  totalCorrectAnswers?: number;
  generalAccuracyPercentage?: number;
  easyAccuracy: number;
  mediumAccuracy: number;
  hardAccuracy: number;
  dailyActivities: DailyActivity[];
  performanceByArea?: CategoryPerformance[];
  performanceBySubject?: CategoryPerformance[];
  performanceByOrigin?: CategoryPerformance[];
  comparison?: UserComparison;
  flashcardStats?: UserFlashcardStats;
}

export interface TextualReference {
  id?: number | string;
  title?: string;
  subtitle?: string;
  author?: string;
  reference?: string; // URL de onde foi tirado ou citação
  caption?: string;   // Legenda
  content?: string;
  source?: string;
  mediaUrl?: string;
  testId?: number;
}

export interface Test {
  id: number;
  name: string;
  year?: number;
  originId?: number;
  originName?: string;
  areaId?: number;
  areaName?: string;
  questionCount?: number;
  createdByUser?: UserSummary;
  isPublic?: boolean;
  textualReferences?: TextualReference[];
}

export type QuestionType = 'OBJECTIVE' | 'DISCURSIVE';

export interface Question {
  id: number;
  enunciado: string;
  identifier: string;
  questionType?: QuestionType;
  year?: number;
  origin?: Origin;
  area?: Area;
  subject?: Subject;
  test?: Test;
  textualReference?: TextualReference;
  textualReferences?: TextualReference[];
  textualReferenceId?: number;
  originId?: number;
  originName?: string;
  areaId?: number;
  areaName?: string;
  subjectId?: number;
  subjectName?: string;
  testId?: number;
  testName?: string;
  alternatives: Alternative[];
  correctAlternativeId?: number;
  correctAlternativeIdentifier?: string;
  difficultyLevel?: DifficultyLevel;
  accuracyPercentage?: number;
  totalAttempts?: number;
  createdByUser?: UserSummary;
  isPublic?: boolean;
  images?: string[];
}

export interface FilterState {
  search: string;
  type: 'all' | 'questions' | 'tests';
  originId: number | '';
  areaId: number | '';
  subjectId?: number | '';
  year: number | '';
  testId: number | '';
  difficulty?: string;
  standaloneOnly?: boolean;
  answeredStatus?: '' | 'ANSWERED' | 'UNANSWERED';
  sort?: string;
}

export interface Folder {
  id: number;
  name: string;
  description?: string;
  color: string;
  folderType: FolderType;
  isPublic?: boolean;
  questionCount?: number;
  testCount?: number;
  flashcardCount?: number;
  createdAt?: string;
  updatedAt?: string;
  createdByUser?: UserSummary;
}

export interface Flashcard {
  id: number;
  front: string;
  back: string;
  areaId?: number;
  areaName?: string;
  subjectId?: number;
  subjectName?: string;
  folderId?: number;
  folderName?: string;
  folderColor?: string;
  createdByUser?: UserSummary;
  isPublic: boolean;
  createdAt: string;
  updatedAt?: string;
}

export interface FlashcardRequest {
  front: string;
  back: string;
  areaId?: number;
  subjectId?: number;
  folderId?: number;
  isPublic?: boolean;
}

export type FlashcardItemStatus = 'CORRECT' | 'WRONG' | 'SKIPPED';

export interface FlashcardSessionItem {
  id?: number;
  flashcardId: number;
  flashcardFront?: string;
  flashcardBack?: string;
  areaName?: string;
  subjectName?: string;
  status: FlashcardItemStatus;
}

export interface FlashcardSessionRequest {
  folderId?: number;
  areaId?: number;
  subjectId?: number;
  totalCards?: number;
  timeSpentSeconds?: number;
  completed?: boolean;
  cardIds?: number[];
  items: FlashcardSessionItem[];
}

export interface FlashcardSession {
  id: number;
  user?: UserSummary;
  folderId?: number;
  folderName?: string;
  areaId?: number;
  areaName?: string;
  subjectId?: number;
  subjectName?: string;
  totalCards: number;
  correctCount: number;
  wrongCount: number;
  skippedCount: number;
  timeSpentSeconds?: number;
  accuracyPercentage: number;
  completed?: boolean;
  cardIds?: number[];
  createdAt: string;
  updatedAt?: string;
  items: FlashcardSessionItem[];
}

export type QuestionSessionItemStatus = 'CORRECT' | 'WRONG' | 'SKIPPED';

export interface QuestionSessionItem {
  id?: number;
  questionId: number;
  questionIdentifier?: string;
  questionEnunciado?: string;
  selectedAlternativeId?: number;
  selectedAlternativeIdentifier?: string;
  correctAlternativeIdentifier?: string;
  areaName?: string;
  subjectName?: string;
  status: QuestionSessionItemStatus;
}

export interface QuestionSessionRequest {
  folderId?: number;
  originId?: number;
  areaId?: number;
  subjectId?: number;
  title?: string;
  questionIds: number[];
  totalQuestions: number;
  timeSpentSeconds?: number;
  completed?: boolean;
  items: {
    questionId: number;
    selectedAlternativeId?: number;
    status: QuestionSessionItemStatus;
  }[];
}

export interface QuestionSession {
  id: number;
  user?: UserSummary;
  folderId?: number;
  folderName?: string;
  originId?: number;
  originName?: string;
  areaId?: number;
  areaName?: string;
  subjectId?: number;
  subjectName?: string;
  title?: string;
  questionIds: number[];
  totalQuestions: number;
  correctCount: number;
  wrongCount: number;
  skippedCount: number;
  timeSpentSeconds: number;
  accuracyPercentage: number;
  completed: boolean;
  createdAt: string;
  updatedAt?: string;
  items: QuestionSessionItem[];
}

export interface TestSessionItem {
  id?: number;
  questionId: number;
  selectedAlternativeId?: number;
  discursiveAnswer?: string;
  timeSpentSeconds?: number;
}

export interface TestSessionRequest {
  questionIds?: number[];
  timerMinutes?: number;
  timeSpentSeconds?: number;
  activeQuestionIndex?: number;
  completed?: boolean;
  items?: TestSessionItem[];
}

export interface TestSession {
  id: number;
  userId?: number;
  testId: number;
  testName: string;
  testYear?: number;
  originName?: string;
  areaName?: string;
  totalQuestions: number;
  answeredCount: number;
  questionIds: number[];
  timerMinutes: number;
  timeSpentSeconds: number;
  activeQuestionIndex: number;
  completed: boolean;
  testAttemptId?: number;
  createdAt: string;
  updatedAt?: string;
  items: TestSessionItem[];
}

export interface SavedQuestion {
  id: number;
  folderId: number;
  folderName: string;
  folderColor?: string;
  question: Question;
  notes?: string;
  createdAt: string;
}

export interface SavedTest {
  id: number;
  folderId: number;
  folderName: string;
  folderColor?: string;
  test: Test;
  notes?: string;
  createdAt: string;
}

export interface TestCard {
  id: number;
  name: string;
  year: number;
  originId?: number;
  originName?: string;
  areaId?: number;
  areaName?: string;
  questionCount: number;
  difficultyLevel: DifficultyLevel;
  averageScore: number;
  totalAttempts: number;
  createdByUser?: UserSummary;
  isPublic?: boolean;
}

export interface OriginCard {
  id: number;
  name: string;
  description?: string;
  questionCount: number;
  testCount: number;
}

export interface AreaCard {
  id: number;
  name: string;
  description?: string;
  questionCount: number;
  testCount: number;
}

export interface TestEvaluation {
  id: number;
  name: string;
  year: number;
  originId?: number;
  originName?: string;
  areaId?: number;
  areaName?: string;
  questionCount: number;
  questions: Question[];
}

export interface QuestionAttemptRequest {
  selectedAlternativeId?: number;
  isFirstAttempt?: boolean;
  timeSpentSeconds?: number;
  sessionId?: string;
}

export interface QuestionAttemptResponse {
  isCorrect: boolean;
  correctAlternativeId?: number;
  accuracyPercentage: number;
  difficultyLevel: DifficultyLevel;
  totalAttempts: number;
}

export interface QuestionHintResponse {
  hint: string;
}

export interface MistakeReviewResponse {
  whyUserChoseIt: string;
  correctReasoning: string;
  keyTakeaway: string;
}

export interface DiscursiveGradeResponse {
  score: number;
  grammarScore: number;
  contentScore: number;
  summary: string;
  strengths: string[];
  grammarFeedback: string[];
  contentFeedback: string[];
  suggestedImprovements: string;
}

export interface TestSubmissionRequest {
  userId?: number;
  timeSpentSeconds: number;
  sessionId?: string;
  testSessionId?: number;
  answers: {
    questionId: number;
    selectedAlternativeId?: number;
    selectedAlternativeLetter?: string;
    discursiveAnswer?: string;
    timeSpentSeconds?: number;
  }[];
}

export interface TestSubmissionResponse {
  testId: number;
  totalQuestions: number;
  correctAnswers: number;
  scorePercentage: number;
  timeSpentSeconds: number;
  difficultyLevel: DifficultyLevel;
  detailedResults: {
    questionId: number;
    selectedAlternativeId?: number;
    selectedAlternativeLetter?: string;
    correctAlternativeId?: number;
    isCorrect: boolean;
    difficultyLevel: DifficultyLevel;
    discursiveAnswer?: string;
    discursiveScore?: number;
    discursiveFeedback?: DiscursiveGradeResponse;
  }[];
}

export interface PlatformSummary {
  totalQuestions: number;
  totalTests: number;
  totalFlashcards?: number;
  activeUsersLast5Days: number;
  totalAttempts: number;
  totalOrigins: number;
  totalAreas: number;
}

export interface TestAttemptSummary {
  id: number;
  testId: number;
  testName: string;
  testYear?: number;
  originName?: string;
  areaName?: string;
  userId?: number;
  totalQuestions: number;
  correctAnswers: number;
  scorePercentage: number;
  timeSpentSeconds: number;
  sessionId?: string;
  createdAt: string;
}

export interface TestAttemptDetail {
  id: number;
  testId: number;
  testName: string;
  testYear?: number;
  originName?: string;
  areaName?: string;
  userId?: number;
  totalQuestions: number;
  correctAnswers: number;
  scorePercentage: number;
  timeSpentSeconds: number;
  sessionId?: string;
  createdAt: string;
  detailedResults: {
    questionId: number;
    selectedAlternativeId?: number;
    selectedAlternativeLetter?: string;
    correctAlternativeId?: number;
    isCorrect: boolean;
    difficultyLevel: DifficultyLevel;
    discursiveAnswer?: string;
    discursiveScore?: number;
    discursiveFeedback?: DiscursiveGradeResponse;
  }[];
}

export interface ActiveTestSession {
  sessionId?: number;
  testId: number;
  testName: string;
  answers: Record<number, number>;
  discursiveAnswers?: Record<number, string>;
  timeSpent: number;
  timerMinutes?: number;
  activeQuestionIndex: number;
  totalQuestions: number;
  lastUpdatedTimestamp: number;
}

export interface QuestionBoardResponse {
  id?: number;
  questionId: number;
  userId?: number;
  storagePath?: string;
  fileName?: string;
  xmlContent?: string | null;
  updatedAt?: string;
}

export type BoardTool =
  | 'select'
  | 'pan'
  | 'brush'
  | 'rectangle'
  | 'square'
  | 'triangle'
  | 'star'
  | 'circle'
  | 'text'
  | 'eraser';

export interface BoardPoint {
  x: number;
  y: number;
}

export interface BoardBaseElement {
  id: string;
  color: string;
  rotation?: number; // em graus
  flipX?: boolean;
  flipY?: boolean;
}

export interface BoardBrushElement extends BoardBaseElement {
  type: 'brush';
  width: number;
  points: BoardPoint[];
}

export interface BoardRectElement extends BoardBaseElement {
  type: 'rectangle';
  width: number;
  x: number;
  y: number;
  w: number;
  h: number;
}

export interface BoardSquareElement extends BoardBaseElement {
  type: 'square';
  width: number;
  x: number;
  y: number;
  size: number;
}

export interface BoardTriangleElement extends BoardBaseElement {
  type: 'triangle';
  width: number;
  x1: number;
  y1: number;
  x2: number;
  y2: number;
  x3: number;
  y3: number;
}

export interface BoardCircleElement extends BoardBaseElement {
  type: 'circle';
  width: number;
  cx: number;
  cy: number;
  radius: number;
}

export interface BoardStarElement extends BoardBaseElement {
  type: 'star';
  width: number;
  cx: number;
  cy: number;
  spikes: number;
  outerRadius: number;
  innerRadius: number;
}

export interface BoardTextElement extends BoardBaseElement {
  type: 'text';
  fontSize: number;
  x: number;
  y: number;
  text: string;
}

export type BoardElement =
  | BoardBrushElement
  | BoardRectElement
  | BoardSquareElement
  | BoardTriangleElement
  | BoardCircleElement
  | BoardStarElement
  | BoardTextElement;

export interface ParsedAlternative {
  identifier: string;
  text: string;
  images?: string[];
}

export interface ParsedQuestion {
  identifier: string;
  questionType?: QuestionType;
  enunciado: string;
  alternatives: ParsedAlternative[];
  images?: string[];
  section?: string;
  areaName?: string;
  textualReferenceIndex?: number | null;
  textualReferenceIndices?: number[];
  isDuplicate?: boolean;
}

export interface DuplicateQuestionGroup {
  identifier: string;
  count: number;
  sections: string[];
}

export interface ParserStatus {
  status: string;
  extractionMode: string;
  aiEnabled: boolean;
  model?: string | null;
  workerAvailable: boolean;
}

export interface ParsedExamResponse {
  questions: ParsedQuestion[];
  textualReferences: TextualReference[];
  detectedTitle?: string;
  duplicateGroups?: DuplicateQuestionGroup[];
  extractionEngine?: 'ai' | 'legacy';
  extractionModel?: string | null;
  fallbackReason?: string | null;
}

export interface ParsedAnswerKey {
  identifier: string;
  correctAlternative: string;
}

export interface AvailableProvaOption {
  id: string;
  name: string;
}

export interface ParsedAnswerKeyResponse {
  answers: ParsedAnswerKey[];
  availableProvas: AvailableProvaOption[];
  selectedProva?: string;
  sectionAnswers?: Record<string, ParsedAnswerKey[]>;
  allProvasAnswers?: Record<string, ParsedAnswerKey[]>;
  allProvasSectionAnswers?: Record<string, Record<string, ParsedAnswerKey[]>>;
  extractionEngine?: 'ai' | 'legacy';
  extractionModel?: string | null;
  fallbackReason?: string | null;
}

export type ExamImportJobStatus =
  | 'QUEUED'
  | 'PROCESSING'
  | 'READY_FOR_REVIEW'
  | 'COMPLETED'
  | 'FAILED'
  | 'CANCELLED';

export type ExamImportBatchStatus = 'PENDING' | 'PROCESSING' | 'COMPLETED' | 'FAILED';

export interface ExamImportBatchSummary {
  batchIndex: number;
  startPage: number;
  endPage: number;
  status: ExamImportBatchStatus;
  questionCount: number;
  attemptCount: number;
  userFriendlyError?: string | null;
}

export interface ExamImportJobSummary {
  id: number;
  userId?: number | null;
  testName: string;
  year: number;
  originId?: number | null;
  areaId?: number | null;
  description?: string | null;
  isPublic: boolean;
  status: ExamImportJobStatus;
  priority: number;
  progressPercent: number;
  completedBatches: number;
  failedBatches?: number;
  totalBatches: number;
  totalPages: number;
  extractedQuestionCount: number;
  extractionEngine?: 'ai' | 'legacy' | null;
  extractionModel?: string | null;
  fallbackReason?: string | null;
  examFileName?: string | null;
  answerKeyFileName?: string | null;
  hasAnswerKey: boolean;
  answerKeyStatus?: string | null;
  answerKeyError?: string | null;
  textualMappingStatus?: string | null;
  textualMappingError?: string | null;
  textualReferenceCount?: number;
  errorMessage?: string | null;
  userFriendlyError?: string | null;
  canRetry?: boolean;
  createdTestId?: number | null;
  createdAt: string;
  updatedAt: string;
}

export interface ExamImportJobDetail extends ExamImportJobSummary {
  batches?: ExamImportBatchSummary[];
  partialResult?: ParsedExamResponse | null;
  answerKeyResult?: ParsedAnswerKeyResponse | null;
}

export interface SimilarTestMatch {
  testId: number;
  name: string;
  year?: number;
  originName?: string;
  areaName?: string;
  questionCount: number;
  similarityScore: number;
  matchStatus: 'ACTIVE_PUBLIC' | 'ARCHIVED_DELETED' | 'PRIVATE_MATCH';
}

export interface CloneTestRequest {
  name?: string;
  year?: number;
  originId?: number | null;
  areaId?: number | null;
  description?: string;
  isPublic?: boolean;
}

export interface TestWithQuestionsRequest {
  name: string;
  year: number;
  originId?: number | null;
  areaId?: number | null;
  description?: string;
  isPublic?: boolean;
  textualReferences?: {
    title?: string;
    subtitle?: string;
    content?: string;
    author?: string;
    reference?: string;
    caption?: string;
    source?: string;
    mediaUrl?: string;
  }[];
  questions: {
    enunciado: string;
    identifier?: string;
    questionType?: QuestionType;
    year?: number;
    originId?: number | null;
    areaId?: number | null;
    areaName?: string | null;
    subjectId?: number | null;
    correctAlternativeId?: number | null;
    textualReferenceId?: number | null;
    textualReferenceIndices?: number[];
    textualReferenceIndex?: number | null;
    isPublic?: boolean;
    images?: string[];
    alternatives: {
      identifier: string;
      text: string;
      isCorrect?: boolean;
    }[];
  }[];
}

export interface LatestDiscursiveAttempt {
  attemptId: number;
  answerText: string;
  score?: number;
  feedback?: DiscursiveGradeResponse;
  createdAt?: string;
}

export interface QuestionAttemptHistory {
  id: number;
  questionId: number;
  questionEnunciado: string;
  questionIdentifier?: string;
  questionType?: QuestionType;
  year?: number;
  originId?: number;
  originName?: string;
  subjectId?: number;
  subjectName?: string;
  areaId?: number;
  areaName?: string;
  selectedAlternativeId?: number;
  selectedAlternativeLetter?: string;
  selectedAlternativeText?: string;
  correctAlternativeId?: number;
  correctAlternativeLetter?: string;
  correctAlternativeText?: string;
  isCorrect: boolean;
  isFirstAttempt: boolean;
  timeSpentSeconds?: number;
  sessionId?: string;
  discursiveAnswer?: string;
  discursiveScore?: number;
  discursiveFeedback?: DiscursiveGradeResponse;
  createdAt: string;
}


