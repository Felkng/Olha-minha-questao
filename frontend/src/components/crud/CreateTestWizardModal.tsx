import React, { useEffect, useState } from 'react';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  Button,
  TextField,
  Stack,
  FormControl,
  InputLabel,
  Select,
  MenuItem,
  Typography,
  Stepper,
  Step,
  StepLabel,
  Box,
  Paper,
  IconButton,
  Alert,
  CircularProgress,
  RadioGroup,
  FormControlLabel,
  Radio,
  Accordion,
  AccordionSummary,
  AccordionDetails,
  Chip,
  Tooltip,
  Switch,
} from '@mui/material';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import DeleteOutlineIcon from '@mui/icons-material/DeleteOutline';
import AddIcon from '@mui/icons-material/Add';
import UploadFileIcon from '@mui/icons-material/UploadFile';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import WarningAmberIcon from '@mui/icons-material/WarningAmber';
import MenuBookIcon from '@mui/icons-material/MenuBook';
import EditIcon from '@mui/icons-material/Edit';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import ArrowForwardIcon from '@mui/icons-material/ArrowForward';
import ImageIcon from '@mui/icons-material/Image';
import AutoAwesomeIcon from '@mui/icons-material/AutoAwesome';
import DescriptionIcon from '@mui/icons-material/Description';
import {
  Area,
  Origin,
  TextualReference,
  AvailableProvaOption,
  ParserStatus,
  ExamImportJobDetail,
  ParsedAnswerKeyResponse,
  QuestionType,
  SimilarTestMatch,
} from '../../types';
import {
  getAreas,
  getOrigins,
  createTestWithQuestions,
  getParserStatus,
  parseAnswerKeyPdf,
  checkSimilarTests,
  cloneTest,
} from '../../services/api';
import { useExamImport } from '../../context/ExamImportContext';
import { useNotification } from '../../context/NotificationContext';
import { useAuth } from '../../context/AuthContext';
import { AISparkleIcon } from '../common/AISparkleIcon';
import { PALETTE_COLORS } from '../../theme/theme';
import { useAppTheme } from '../../theme/ThemeContext';
import { CreateOriginModal } from './CreateOriginModal';
import { CreateAreaModal } from './CreateAreaModal';
import { SimilarTestDecisionDialog } from './SimilarTestDecisionDialog';
import { sortQuestionsByIdentifier } from '../../utils/questionUtils';
import { validateExtractedExam } from '../../utils/examValidationUtils';
import { FormattedText, stripRichTextMarkup } from '../common/FormattedText';
import { QuestionFormFields } from './QuestionFormFields';
import {
  serializeAlternativesForApi,
  extractImagesFromDataTransfer,
  processImageFiles,
} from '../../utils/questionFormUtils';

interface CreateTestWizardModalProps {
  open: boolean;
  onClose: () => void;
  onCreated?: () => void;
  initialJob?: ExamImportJobDetail | null;
}

interface QuestionAltForm {
  identifier: string;
  text: string;
  images?: string[];
  isCorrect?: boolean;
}

interface QuestionForm {
  id: string; // temp unique client id
  identifier: string;
  originalIdentifier?: string;
  questionType: QuestionType;
  section?: string;
  areaId?: number | '';
  areaName?: string;
  enunciado: string;
  images?: string[];
  textualReferenceIndex?: number | null;
  textualReferenceIndices: number[];
  alternatives: QuestionAltForm[];
}

const STEPS = [
  'Dados da Prova',
  'Questões',
  'Gabarito Oficial',
  'Revisão Final',
];

export const CreateTestWizardModal: React.FC<CreateTestWizardModalProps> = ({
  open,
  onClose,
  onCreated,
  initialJob = null,
}) => {
  const { enqueueJob, markJobCompleted } = useExamImport();
  // Wizard state
  const [activeStep, setActiveStep] = useState(0);

  // Step 0: Test info
  const [name, setName] = useState('');
  const [year, setYear] = useState<number | ''>(new Date().getFullYear());
  const [originId, setOriginId] = useState<number | ''>('');
  const [areaId, setAreaId] = useState<number | ''>('');
  const [description, setDescription] = useState('');
  const [isPublic, setIsPublic] = useState<boolean>(true);
  const [creationMode, setCreationMode] = useState<'manual' | 'pdf'>('manual');
  const [examPdfFile, setExamPdfFile] = useState<File | null>(null);
  const [step0AnswerKeyFile, setStep0AnswerKeyFile] = useState<File | null>(null);
  const [checkingSimilar, setCheckingSimilar] = useState(false);
  const [similarMatches, setSimilarMatches] = useState<SimilarTestMatch[]>([]);
  const [cloningMatchId, setCloningMatchId] = useState<number | null>(null);

  // Submodals for creating origin and area
  const [openCreateOrigin, setOpenCreateOrigin] = useState(false);
  const [openCreateArea, setOpenCreateArea] = useState(false);

  // Step 1: Questions
  const [questions, setQuestions] = useState<QuestionForm[]>([]);
  const [parsingExam, setParsingExam] = useState(false);
  const [activeQuestionIndex, setActiveQuestionIndex] = useState<number | null>(null);
  const [parserStatus, setParserStatus] = useState<ParserStatus | null>(null);
  const [examExtractionInfo, setExamExtractionInfo] = useState<{
    engine: 'ai' | 'legacy';
    model?: string | null;
    fallbackReason?: string | null;
  } | null>(null);

  // Step 2: Answer key
  const [answerKeyPdfFile, setAnswerKeyPdfFile] = useState<File | null>(null);
  const [parsingAnswerKey, setParsingAnswerKey] = useState(false);
  const [matchedCount, setMatchedCount] = useState<number | null>(null);
  const [availableProvas, setAvailableProvas] = useState<AvailableProvaOption[]>([]);
  const [selectedProvaId, setSelectedProvaId] = useState<string>('');
  const [allProvasAnswers, setAllProvasAnswers] = useState<Record<string, import('../../types').ParsedAnswerKey[]>>({});
  const [allProvasSectionAnswers, setAllProvasSectionAnswers] = useState<
    Record<string, Record<string, import('../../types').ParsedAnswerKey[]>>
  >({});
  const [answerKeyExtractionInfo, setAnswerKeyExtractionInfo] = useState<{
    engine: 'ai' | 'legacy';
    model?: string | null;
    fallbackReason?: string | null;
  } | null>(null);

  // Textual References state
  const [textualReferences, setTextualReferences] = useState<TextualReference[]>([]);
  const [openTextualRefDialog, setOpenTextualRefDialog] = useState(false);
  const [editingRefIndex, setEditingRefIndex] = useState<number | null>(null);
  const [refTitle, setRefTitle] = useState('');
  const [refSubtitle, setRefSubtitle] = useState('');
  const [refAuthor, setRefAuthor] = useState('');
  const [refReference, setRefReference] = useState('');
  const [refCaption, setRefCaption] = useState('');
  const [refContent, setRefContent] = useState('');

  const { mode } = useAppTheme();
  const isDark = mode === 'dark';

  // Options
  const [origins, setOrigins] = useState<Origin[]>([]);
  const [areas, setAreas] = useState<Area[]>([]);

  // Submitting
  const [submitting, setSubmitting] = useState(false);
  const { notifyError, notifySuccess } = useNotification();
  const { requireAuth } = useAuth();
  const setErrorMessage = (msg: string | null) => {
    if (msg) {
      notifyError(msg);
    }
  };

  const applyAnswerKeyResponseToQuestions = (
    baseQuestions: QuestionForm[],
    res: ParsedAnswerKeyResponse
  ): { updated: QuestionForm[]; matches: number } => {
    const answers = res.answers || [];
    const ansMap: Record<string, string> = {};
    answers.forEach((ans) => {
      const iden = (ans.identifier || '').trim().toLowerCase();
      if (iden) {
        ansMap[iden] = ans.correctAlternative.toUpperCase();
      }
    });
    const sectionAnswers = res.sectionAnswers || {};

    let matches = 0;
    const updated = baseQuestions.map((q) => {
      const qIden = (q.identifier || '').trim().toLowerCase();
      const origIden = (q.originalIdentifier || q.identifier || '').trim().toLowerCase();

      let correctLetter: string | undefined = undefined;
      if (q.section && Object.keys(sectionAnswers).length > 0) {
        const qSecLower = q.section.toLowerCase();
        for (const [secKey, sList] of Object.entries(sectionAnswers)) {
          const secKeyLower = secKey.toLowerCase();
          if (
            secKeyLower === qSecLower ||
            (qSecLower.includes('ingl') && secKeyLower.includes('ingl')) ||
            (qSecLower.includes('espanh') && secKeyLower.includes('espanh')) ||
            (qSecLower.includes('franc') && secKeyLower.includes('franc'))
          ) {
            const found = sList.find(
              (item) =>
                (item.identifier || '').trim().toLowerCase() === origIden ||
                (item.identifier || '').trim().toLowerCase() === qIden
            );
            if (found) {
              correctLetter = found.correctAlternative.toUpperCase();
              break;
            }
          }
        }
      }
      if (!correctLetter) {
        correctLetter = ansMap[origIden] || ansMap[qIden];
      }
      if (correctLetter) {
        matches++;
        const isAnnulled = correctLetter === 'X' || correctLetter === 'ANULADA';
        return {
          ...q,
          alternatives: q.alternatives.map((alt) => ({
            ...alt,
            isCorrect: isAnnulled ? true : alt.identifier.toUpperCase() === correctLetter,
          })),
        };
      }
      return q;
    });
    return { updated, matches };
  };

  useEffect(() => {
    if (open) {
      loadOptions();
      if (initialJob) {
        resetForm();
        setName(initialJob.testName || '');
        setYear(initialJob.year || new Date().getFullYear());
        setOriginId(initialJob.originId ?? '');
        setAreaId(initialJob.areaId ?? '');
        setDescription(initialJob.description || '');
        setIsPublic(initialJob.isPublic ?? true);
        setCreationMode('pdf');

        const parsed = initialJob.partialResult;
        setExamExtractionInfo({
          engine: initialJob.extractionEngine === 'ai' ? 'ai' : 'legacy',
          model: initialJob.extractionModel,
          fallbackReason: initialJob.fallbackReason,
        });
        setTextualReferences(parsed?.textualReferences || []);

        let formattedQuestions: QuestionForm[] = (parsed?.questions || []).map((pq, idx) => {
          const qType: QuestionType = pq.questionType === 'DISCURSIVE' ? 'DISCURSIVE' : 'OBJECTIVE';
          const refIndices: number[] = Array.isArray(pq.textualReferenceIndices)
            ? pq.textualReferenceIndices.filter((n) => typeof n === 'number' && n >= 0)
            : [];
          if (
            pq.textualReferenceIndex !== undefined &&
            pq.textualReferenceIndex !== null &&
            !refIndices.includes(pq.textualReferenceIndex)
          ) {
            refIndices.unshift(pq.textualReferenceIndex);
          }
          const normalizedAreaName = pq.areaName
            ? pq.areaName.trim().replace(/\s+/g, ' ').toUpperCase()
            : '';
          return {
            id: `q_${Date.now()}_${idx}`,
            identifier: pq.identifier || (qType === 'DISCURSIVE' ? 'Discursiva' : `${idx + 1}`),
            originalIdentifier: pq.identifier || (qType === 'DISCURSIVE' ? 'Discursiva' : `${idx + 1}`),
            questionType: qType,
            section: pq.section,
            areaId: '',
            areaName: normalizedAreaName || undefined,
            enunciado: pq.enunciado || '',
            images: pq.images || [],
            textualReferenceIndex: refIndices.length > 0 ? refIndices[0] : null,
            textualReferenceIndices: refIndices,
            alternatives:
              qType === 'DISCURSIVE'
                ? []
                : pq.alternatives && pq.alternatives.length > 0
                  ? pq.alternatives.map((alt) => {
                      const extractedImages: string[] = [];
                      const cleanText = (alt.text || '')
                        .replace(/!\[.*?\]\((data:image\/[^)]+|https?:\/\/[^)]+)\)/g, (_, url) => {
                          extractedImages.push(url);
                          return '';
                        })
                        .trim();
                      const combinedImages = [...((alt as any).images || []), ...extractedImages];
                      return {
                        identifier: alt.identifier,
                        text: cleanText,
                        images: combinedImages,
                        isCorrect: false,
                      };
                    })
                  : [
                      { identifier: 'A', text: '', images: [], isCorrect: false },
                      { identifier: 'B', text: '', images: [], isCorrect: false },
                      { identifier: 'C', text: '', images: [], isCorrect: false },
                      { identifier: 'D', text: '', images: [], isCorrect: false },
                      { identifier: 'E', text: '', images: [], isCorrect: false },
                    ],
          };
        });

        if (initialJob.answerKeyResult) {
          const ak = initialJob.answerKeyResult;
          setAnswerKeyExtractionInfo({
            engine: ak.extractionEngine === 'ai' ? 'ai' : 'legacy',
            model: ak.extractionModel,
            fallbackReason: ak.fallbackReason,
          });
          setAvailableProvas(ak.availableProvas || []);
          setAllProvasAnswers(ak.allProvasAnswers || {});
          setAllProvasSectionAnswers(ak.allProvasSectionAnswers || {});
          if (ak.selectedProva) {
            setSelectedProvaId(ak.selectedProva);
          } else if (ak.availableProvas && ak.availableProvas.length > 0) {
            setSelectedProvaId(ak.availableProvas[0].id);
          }
          const applied = applyAnswerKeyResponseToQuestions(formattedQuestions, ak);
          formattedQuestions = applied.updated;
          setMatchedCount(applied.matches);
        }

        setQuestions(formattedQuestions);
        setActiveStep(1);
      } else {
        resetForm();
      }
    }
  }, [open, initialJob]);

  const loadOptions = async () => {
    try {
      const [oList, aList, status] = await Promise.all([
        getOrigins(),
        getAreas(),
        getParserStatus(),
      ]);
      setOrigins(oList);
      setAreas(aList);
      setParserStatus(status);
    } catch (err) {
      console.error('Erro ao carregar opções:', err);
    }
  };

  const resetForm = () => {
    setActiveStep(0);
    setName('');
    setYear(new Date().getFullYear());
    setOriginId('');
    setAreaId('');
    setDescription('');
    setCreationMode('manual');
    setExamPdfFile(null);
    setStep0AnswerKeyFile(null);
    setCheckingSimilar(false);
    setSimilarMatches([]);
    setCloningMatchId(null);
    setQuestions([]);
    setTextualReferences([]);
    setAvailableProvas([]);
    setSelectedProvaId('');
    setAllProvasAnswers({});
    setAllProvasSectionAnswers({});
    setAnswerKeyPdfFile(null);
    setMatchedCount(null);
    setExamExtractionInfo(null);
    setAnswerKeyExtractionInfo(null);
    setErrorMessage(null);
    setSubmitting(false);
  };

  // Find duplicate identifiers
  const getDuplicateIdentifiers = (): string[] => {
    const counts: Record<string, number> = {};
    questions.forEach((q) => {
      const iden = (q.identifier || '').trim().toLowerCase();
      if (iden) {
        counts[iden] = (counts[iden] || 0) + 1;
      }
    });
    return Object.keys(counts).filter((iden) => counts[iden] > 1);
  };

  const duplicates = getDuplicateIdentifiers();

  const [filterOnlyDuplicates, setFilterOnlyDuplicates] = useState(false);
  const [filterOnlyReview, setFilterOnlyReview] = useState(false);

  const examValidation = React.useMemo(
    () => validateExtractedExam(questions),
    [questions]
  );

  // Sincroniza areaName sugerida com áreas existentes no sistema (case-insensitive)
  useEffect(() => {
    if (areas.length === 0 || questions.length === 0) return;
    let changed = false;
    const synced = questions.map((q) => {
      if (!q.areaId && q.areaName) {
        const norm = q.areaName.trim().toUpperCase();
        const match = areas.find((a) => a.name.trim().toUpperCase() === norm);
        if (match) {
          changed = true;
          return { ...q, areaId: match.id, areaName: match.name };
        }
      }
      return q;
    });
    if (changed) {
      setQuestions(synced);
    }
  }, [areas, questions]);

  // Sections that actually contain duplicated/conflicting questions
  const conflictingSections = React.useMemo(() => {
    const s = new Set<string>();
    questions.forEach((q) => {
      const norm = (q.identifier || '').trim().toLowerCase();
      if (duplicates.includes(norm) && q.section && q.section.trim()) {
        s.add(q.section.trim());
      }
    });
    return Array.from(s);
  }, [questions, duplicates]);

  // Resolution 1: Keep only 1 conflicting section
  const handleKeepOnlySection = (sectionToKeep: string) => {
    const updated = questions.filter((q) => {
      const norm = (q.identifier || '').trim().toLowerCase();
      if (duplicates.includes(norm)) {
        return q.section === sectionToKeep;
      }
      return true;
    });
    setQuestions(updated);
  };

  // Resolution 2: Reindex duplicate occurrences sequentially at the end
  const handleReindexDuplicatesSequentially = () => {
    const highestNum = questions.reduce((max, q) => {
      const n = parseInt(q.identifier, 10);
      return !isNaN(n) ? Math.max(max, n) : max;
    }, 0);
    let nextId = highestNum + 1;
    const seen = new Set<string>();
    const updated = questions.map((q) => {
      const norm = (q.identifier || '').trim().toLowerCase();
      if (seen.has(norm)) {
        const oldId = q.identifier;
        const newId = `${nextId++}`;
        return {
          ...q,
          originalIdentifier: q.originalIdentifier || oldId,
          identifier: newId,
        };
      }
      seen.add(norm);
      return q;
    });
    setQuestions(updated);
  };

  // Resolution 3: Differentiate duplicates with section suffix
  const handleDifferentiateWithSectionSuffix = () => {
    const seen = new Set<string>();
    const updated = questions.map((q) => {
      const norm = (q.identifier || '').trim().toLowerCase();
      if (duplicates.includes(norm)) {
        let suffix = '';
        if (q.section) {
          if (q.section.toLowerCase().includes('ingl')) suffix = '-ING';
          else if (q.section.toLowerCase().includes('espanh')) suffix = '-ESP';
          else if (q.section.toLowerCase().includes('franc')) suffix = '-FRA';
          else suffix = `-${q.section.substring(0, 3).toUpperCase()}`;
        } else {
          suffix = seen.has(norm) ? '-2' : '-1';
        }
        seen.add(norm);
        return {
          ...q,
          originalIdentifier: q.originalIdentifier || q.identifier,
          identifier: `${q.identifier}${suffix}`,
        };
      }
      return q;
    });
    setQuestions(updated);
  };

  const enqueueExamNow = async () => {
    if (!examPdfFile) return;
    setParsingExam(true);
    setErrorMessage(null);
    try {
      await enqueueJob({
        examFile: examPdfFile,
        answerKeyFile: step0AnswerKeyFile,
        name: name.trim(),
        year: Number(year),
        originId: originId ? Number(originId) : null,
        areaId: areaId ? Number(areaId) : null,
        description: description.trim() || undefined,
        isPublic,
      });
      notifySuccess('Processamento da prova iniciado!');
      onClose();
    } catch (err: any) {
      console.error('Erro ao enfileirar PDF da prova:', err);
      setErrorMessage(
        err.response?.data?.message || 'Não foi possível iniciar o processamento do PDF. Verifique o arquivo e tente novamente.'
      );
    } finally {
      setParsingExam(false);
    }
  };

  const handleUseSimilarTest = async (match: SimilarTestMatch) => {
    setCloningMatchId(match.testId);
    setErrorMessage(null);
    try {
      const cloned = await cloneTest(match.testId, {
        name: name.trim() || match.name,
        year: year ? Number(year) : match.year,
        originId: originId ? Number(originId) : null,
        areaId: areaId ? Number(areaId) : null,
        description: description.trim() || undefined,
        isPublic,
      });
      window.dispatchEvent(
        new CustomEvent('omq:test-created', { detail: { testId: cloned.id } })
      );
      onClose();
      if (onCreated) onCreated();
    } catch (err: any) {
      console.error('Erro ao reutilizar prova existente:', err);
      setErrorMessage(
        err.response?.data?.message || 'Não foi possível reutilizar esta prova no momento. Tente novamente.'
      );
    } finally {
      setCloningMatchId(null);
    }
  };

  // Handlers for Step 0 -> Step 1
  const handleProceedFromStep0 = async () => {
    if (!name.trim() || !year) {
      setErrorMessage('Preencha o nome e o ano da prova.');
      return;
    }
    setErrorMessage(null);

    if (creationMode === 'pdf') {
      if (!examPdfFile) {
        setErrorMessage('Selecione o arquivo PDF da prova para iniciar o processamento.');
        return;
      }
      if (similarMatches.length > 0) {
        await enqueueExamNow();
        return;
      }
      setCheckingSimilar(true);
      try {
        const selectedOrigin = origins.find((o) => o.id === Number(originId));
        const matches = await checkSimilarTests(examPdfFile, {
          name: name.trim(),
          year: Number(year),
          originName: selectedOrigin?.name,
        });
        if (matches.length > 0) {
          setSimilarMatches(matches);
          return;
        }
      } finally {
        setCheckingSimilar(false);
      }
      await enqueueExamNow();
    } else {
      // If manual mode and no questions yet, create 1 empty question template
      if (questions.length === 0) {
        handleAddManualQuestion();
      }
      setActiveStep(1);
    }
  };

  // Add a manual question
  const handleAddManualQuestion = () => {
    const nextNum = questions.length + 1;
    const newQ: QuestionForm = {
      id: `q_${Date.now()}_${Math.random().toString(36).substr(2, 9)}`,
      identifier: `${nextNum}`,
      questionType: 'OBJECTIVE',
      enunciado: '',
      images: [],
      textualReferenceIndex: null,
      textualReferenceIndices: [],
      alternatives: [
        { identifier: 'A', text: '', images: [], isCorrect: false },
        { identifier: 'B', text: '', images: [], isCorrect: false },
        { identifier: 'C', text: '', images: [], isCorrect: false },
        { identifier: 'D', text: '', images: [], isCorrect: false },
        { identifier: 'E', text: '', images: [], isCorrect: false },
      ],
    };
    setQuestions((prev) => [...prev, newQ]);
    setActiveQuestionIndex(questions.length);
  };

  const handleAddDiscursiveQuestion = () => {
    const discursiveCount = questions.filter((q) => q.questionType === 'DISCURSIVE').length;
    const newQ: QuestionForm = {
      id: `q_${Date.now()}_${Math.random().toString(36).substr(2, 9)}`,
      identifier: discursiveCount === 0 ? 'Discursiva' : `Discursiva ${discursiveCount + 1}`,
      questionType: 'DISCURSIVE',
      section: 'PROVA DISCURSIVA',
      enunciado: '',
      images: [],
      textualReferenceIndex: null,
      textualReferenceIndices: [],
      alternatives: [],
    };
    setQuestions((prev) => [...prev, newQ]);
    setActiveQuestionIndex(questions.length);
  };

  // Remove question
  const handleRemoveQuestion = (index: number) => {
    const updated = [...questions];
    updated.splice(index, 1);
    setQuestions(updated);
    if (activeQuestionIndex === index) {
      setActiveQuestionIndex(null);
    } else if (activeQuestionIndex !== null && activeQuestionIndex > index) {
      setActiveQuestionIndex(activeQuestionIndex - 1);
    }
  };

  // Update question field
  const handleUpdateQuestion = (
    index: number,
    field: 'identifier' | 'enunciado' | 'textualReferenceIndex' | 'textualReferenceIndices' | 'questionType' | 'areaId' | 'areaName',
    val: any
  ) => {
    const updated = [...questions];
    const current = updated[index];
    if (field === 'textualReferenceIndices') {
      const list: number[] = Array.isArray(val) ? val : [];
      updated[index] = {
        ...current,
        textualReferenceIndices: list,
        textualReferenceIndex: list.length > 0 ? list[0] : null,
      };
    } else if (field === 'textualReferenceIndex') {
      const idxVal = val !== null && val !== undefined && val !== '' ? Number(val) : null;
      updated[index] = {
        ...current,
        textualReferenceIndex: idxVal,
        textualReferenceIndices: idxVal !== null ? [idxVal] : [],
      };
    } else if (field === 'questionType') {
      const nextType: QuestionType = val === 'DISCURSIVE' ? 'DISCURSIVE' : 'OBJECTIVE';
      updated[index] = {
        ...current,
        questionType: nextType,
        alternatives:
          nextType === 'DISCURSIVE'
            ? []
            : current.alternatives.length >= 2
              ? current.alternatives
              : [
                  { identifier: 'A', text: '', images: [], isCorrect: false },
                  { identifier: 'B', text: '', images: [], isCorrect: false },
                  { identifier: 'C', text: '', images: [], isCorrect: false },
                  { identifier: 'D', text: '', images: [], isCorrect: false },
                  { identifier: 'E', text: '', images: [], isCorrect: false },
                ],
      };
    } else {
      updated[index] = { ...current, [field]: val };
    }
    setQuestions(updated);
  };

  // Window paste fallback for active question
  useEffect(() => {
    if (!open || activeStep !== 1) return;

    const handleWindowPaste = (e: ClipboardEvent) => {
      const activeEl = document.activeElement;
      if (
        activeEl &&
        (activeEl.tagName === 'INPUT' ||
          activeEl.tagName === 'TEXTAREA' ||
          (activeEl as HTMLElement).isContentEditable)
      ) {
        return;
      }

      const targetIndex =
        activeQuestionIndex !== null && activeQuestionIndex >= 0 && activeQuestionIndex < questions.length
          ? activeQuestionIndex
          : questions.length === 1
          ? 0
          : null;

      if (targetIndex === null) return;

      const files = extractImagesFromDataTransfer(e.clipboardData);
      if (files.length > 0) {
        e.preventDefault();
        e.stopPropagation();
        processImageFiles(files, (dataUrls) => {
          setQuestions((prev) => {
            const copy = [...prev];
            if (!copy[targetIndex]) return prev;
            const curImgs = copy[targetIndex].images || [];
            copy[targetIndex] = { ...copy[targetIndex], images: [...curImgs, ...dataUrls] };
            return copy;
          });
        });
      }
    };

    window.addEventListener('paste', handleWindowPaste);
    return () => {
      window.removeEventListener('paste', handleWindowPaste);
    };
  }, [open, activeStep, activeQuestionIndex, questions.length]);

  // Set correct alternative for question
  const handleSetCorrectAlternative = (qIndex: number, altIdentifier: string) => {
    const updated = [...questions];
    const alts = updated[qIndex].alternatives.map((alt) => ({
      ...alt,
      isCorrect: alt.identifier.toUpperCase() === altIdentifier.toUpperCase(),
    }));
    updated[qIndex] = { ...updated[qIndex], alternatives: alts };
    setQuestions(updated);
  };

  // Toggle annulled state for question (all alternatives correct)
  const handleToggleAnnulled = (qIndex: number) => {
    const updated = [...questions];
    const q = updated[qIndex];
    const isCurrentlyAnnulled = q.alternatives.length > 0 && q.alternatives.every((a) => a.isCorrect);
    const alts = q.alternatives.map((alt) => ({
      ...alt,
      isCorrect: !isCurrentlyAnnulled,
    }));
    updated[qIndex] = { ...q, alternatives: alts };
    setQuestions(updated);
  };

  // Parse answer key PDF
  const handleUploadAnswerKeyPdf = async (file: File, provaToSelect?: string, isNewFile: boolean = false) => {
    setParsingAnswerKey(true);
    setErrorMessage(null);
    try {
      const targetProva = isNewFile ? undefined : (provaToSelect || selectedProvaId || undefined);
      const selectedOrigin = origins.find((o) => o.id === Number(originId));
      const objectiveCount = questions.filter((q) => q.questionType !== 'DISCURSIVE').length;
      const examSections = Array.from(
        new Set(questions.map((q) => q.section).filter((s): s is string => Boolean(s && s.trim())))
      ).join(', ');
      const res = await parseAnswerKeyPdf(file, targetProva, {
        userTitle: name.trim() || undefined,
        examDetectedTitle: initialJob?.partialResult?.detectedTitle || undefined,
        examBanca: selectedOrigin?.name || undefined,
        examYear: year,
        examQuestionCount: objectiveCount || undefined,
        examSections: examSections || undefined,
      });
      setAnswerKeyExtractionInfo({
        engine: res.extractionEngine === 'ai' ? 'ai' : 'legacy',
        model: res.extractionModel,
        fallbackReason: res.fallbackReason,
      });
      const answers = res.answers || [];
      const provas = res.availableProvas || [];
      setAvailableProvas(provas);
      setAllProvasAnswers(res.allProvasAnswers || {});
      setAllProvasSectionAnswers(res.allProvasSectionAnswers || {});
      if (res.selectedProva) {
        setSelectedProvaId(res.selectedProva);
      } else if (provas.length > 0) {
        setSelectedProvaId(provas[0].id);
      } else {
        setSelectedProvaId('');
      }

      if (!answers || answers.length === 0) {
        setErrorMessage('Não foi possível identificar correspondências de gabarito no PDF.');
        setParsingAnswerKey(false);
        return;
      }

      // Map answers by normalized identifier
      const ansMap: Record<string, string> = {};
      answers.forEach((ans) => {
        const iden = (ans.identifier || '').trim().toLowerCase();
        if (iden) {
          ansMap[iden] = ans.correctAlternative.toUpperCase();
        }
      });

      const sectionAnswers = res.sectionAnswers || {};

      let matches = 0;
      const updated = questions.map((q) => {
        const qIden = (q.identifier || '').trim().toLowerCase();
        const origIden = (q.originalIdentifier || q.identifier || '').trim().toLowerCase();

        let correctLetter: string | undefined = undefined;

        // 1. Tenta encontrar a resposta pela seção da questão (ex: LÍNGUA ESTRANGEIRA - INGLÊS / ESPANHOL)
        if (q.section && Object.keys(sectionAnswers).length > 0) {
          const qSecLower = q.section.toLowerCase();
          for (const [secKey, sList] of Object.entries(sectionAnswers)) {
            const secKeyLower = secKey.toLowerCase();
            if (
              secKeyLower === qSecLower ||
              (qSecLower.includes('ingl') && secKeyLower.includes('ingl')) ||
              (qSecLower.includes('espanh') && secKeyLower.includes('espanh')) ||
              (qSecLower.includes('franc') && secKeyLower.includes('franc'))
            ) {
              const found = sList.find(
                (item) =>
                  (item.identifier || '').trim().toLowerCase() === origIden ||
                  (item.identifier || '').trim().toLowerCase() === qIden
              );
              if (found) {
                correctLetter = found.correctAlternative.toUpperCase();
                break;
              }
            }
          }
        }

        // 2. Fallback para ansMap geral por originalIdentifier ou identifier
        if (!correctLetter) {
          correctLetter = ansMap[origIden] || ansMap[qIden];
        }

        if (correctLetter) {
          matches++;
          const isAnnulled = correctLetter === 'X' || correctLetter === 'ANULADA';
          return {
            ...q,
            alternatives: q.alternatives.map((alt) => ({
              ...alt,
              isCorrect: isAnnulled ? true : alt.identifier.toUpperCase() === correctLetter,
            })),
          };
        }
        // Se trocou de gabarito e a questão não está no novo gabarito, desmarca alternativas antigas
        return {
          ...q,
          alternatives: q.alternatives.map((alt) => ({
            ...alt,
            isCorrect: false,
          })),
        };
      });

      setQuestions(updated);
      setMatchedCount(matches);
    } catch (err: any) {
      console.error('Erro ao processar gabarito:', err);
      const serverMsg = err.response?.data?.message || err.message;
      if (err.response?.status === 429 && serverMsg) {
        setErrorMessage(serverMsg);
      } else {
        setErrorMessage(serverMsg ? `Falha ao processar o PDF do gabarito: ${serverMsg}` : 'Falha ao processar o PDF do gabarito.');
      }
    } finally {
      setParsingAnswerKey(false);
    }
  };

  // Submit test with all questions
  const handleSubmitAll = async () => {
    if (!name.trim() || !year) {
      setErrorMessage('Nome e ano da prova são obrigatórios.');
      return;
    }
    if (questions.length === 0) {
      setErrorMessage('A prova deve ter pelo menos 1 questão.');
      return;
    }
    if (duplicates.length > 0) {
      setErrorMessage(`Existem identificadores duplicados (${duplicates.join(', ')}). Corrija-os antes de salvar.`);
      return;
    }

    // Validate minimum alternatives, identifiers and enunciado
    for (let i = 0; i < questions.length; i++) {
      const q = questions[i];
      const qVal = examValidation.byQuestionId[q.id];
      const isDiscursive = q.questionType === 'DISCURSIVE';
      if (!q.enunciado.trim()) {
        setErrorMessage(`A questão ${q.identifier || i + 1} possui enunciado em branco.`);
        return;
      }
      if (!isDiscursive && q.alternatives.length < 2) {
        setErrorMessage(`A questão ${q.identifier || i + 1} deve conter no mínimo 2 alternativas.`);
        return;
      }
      if (!isDiscursive && qVal?.hasEmptyAlternativeIdentifier) {
        setErrorMessage(`A questão ${q.identifier || i + 1} possui alternativa sem identificador preenchido.`);
        return;
      }
      if (!isDiscursive && qVal && qVal.duplicateAlternativeIdentifiers.length > 0) {
        setErrorMessage(
          `A questão ${q.identifier || i + 1} possui identificadores de alternativas repetidos (${qVal.duplicateAlternativeIdentifiers.join(', ')}). Corrija antes de salvar.`
        );
        return;
      }
    }

    setSubmitting(true);
    setErrorMessage(null);

    try {
      const sortedQuestions = sortQuestionsByIdentifier(questions);
      const createdTest = await createTestWithQuestions({
        name: name.trim(),
        year: Number(year),
        originId: originId ? Number(originId) : null,
        areaId: areaId ? Number(areaId) : null,
        description: description.trim() || undefined,
        isPublic,
        textualReferences: textualReferences.map((ref) => {
          const cleanRef = (ref.reference || ref.source || '')
            .replace(/!\[.*?\]\([^)]+\)/g, '')
            .trim() || undefined;
          const cleanSource = (ref.source || ref.reference || '')
            .replace(/!\[.*?\]\([^)]+\)/g, '')
            .trim() || undefined;
          return {
            title: ref.title?.trim() || undefined,
            subtitle: ref.subtitle?.trim() || undefined,
            content: ref.content?.trim() || undefined,
            author: ref.author?.trim() || undefined,
            reference: cleanRef,
            caption: ref.caption?.trim() || undefined,
            source: cleanSource,
            mediaUrl: ref.mediaUrl?.trim() || undefined,
          };
        }),
        questions: sortedQuestions.map((q) => {
          const isDiscursive = q.questionType === 'DISCURSIVE';
          const refIndices = q.textualReferenceIndices && q.textualReferenceIndices.length > 0
            ? q.textualReferenceIndices
            : q.textualReferenceIndex !== undefined && q.textualReferenceIndex !== null
              ? [Number(q.textualReferenceIndex)]
              : [];
          const resolvedQAreaId = q.areaId ? Number(q.areaId) : null;
          const resolvedQAreaName = !resolvedQAreaId && q.areaName?.trim()
            ? q.areaName.trim().replace(/\s+/g, ' ').toUpperCase()
            : null;
          return {
            identifier: q.identifier.trim(),
            questionType: q.questionType || 'OBJECTIVE',
            enunciado: q.enunciado.trim(),
            images: q.images || [],
            year: Number(year),
            originId: originId ? Number(originId) : null,
            areaId: resolvedQAreaId ?? (resolvedQAreaName ? null : (areaId ? Number(areaId) : null)),
            areaName: resolvedQAreaName,
            textualReferenceIndex: refIndices.length > 0 ? refIndices[0] : null,
            textualReferenceIndices: refIndices,
            alternatives: isDiscursive ? [] : serializeAlternativesForApi(q.alternatives),
          };
        }),
      });

      if (initialJob) {
        await markJobCompleted(initialJob.id, createdTest?.id ?? null);
      }

      notifySuccess('Prova cadastrada com sucesso!');
      onClose();
      if (onCreated) onCreated();
    } catch (err: any) {
      console.error('Erro ao salvar prova com questões:', err);
      setErrorMessage(err.response?.data?.message || err.message || 'Erro ao cadastrar a prova.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <>
      <Dialog open={open} onClose={onClose} maxWidth="md" fullWidth>
      <DialogTitle sx={{ fontWeight: 800, pb: 1 }}>
        Cadastrar Nova Prova / Simulado
      </DialogTitle>

      <Box sx={{ px: 3, pt: 1, pb: 2 }}>
        <Stepper activeStep={activeStep} alternativeLabel>
          {STEPS.map((label) => (
            <Step key={label}>
              <StepLabel>{label}</StepLabel>
            </Step>
          ))}
        </Stepper>
      </Box>

      <DialogContent dividers sx={{ minHeight: 420, maxHeight: '65vh', overflowY: 'auto', overflowX: 'hidden' }}>
        {/* STEP 0: DADOS DA PROVA */}
        {activeStep === 0 && (
          <Stack spacing={2.5}>
            <TextField
              label="Nome da Prova (ex: ENEM 2024 - Caderno Azul)"
              value={name}
              onChange={(e) => setName(e.target.value)}
              fullWidth
              required
              size="small"
            />

            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems="center">
              <TextField
                label="Ano"
                type="number"
                value={year}
                onChange={(e) => setYear(e.target.value ? Number(e.target.value) : '')}
                sx={{ width: { xs: '100%', sm: '140px' } }}
                required
                size="small"
              />

              <Box sx={{ display: 'flex', gap: 0.5, flex: 1, width: '100%', alignItems: 'center' }}>
                <FormControl fullWidth size="small">
                  <InputLabel>Banca (Opcional)</InputLabel>
                  <Select
                    value={originId}
                    label="Banca (Opcional)"
                    onChange={(e) => setOriginId(e.target.value as number)}
                  >
                    <MenuItem value="">
                      <em>Nenhuma (Avulsa)</em>
                    </MenuItem>
                    {origins.map((o) => (
                      <MenuItem key={o.id} value={o.id}>
                        {o.name}
                      </MenuItem>
                    ))}
                  </Select>
                </FormControl>
                <Tooltip title="Cadastrar nova Banca">
                  <IconButton
                    color="primary"
                    onClick={() => requireAuth('cadastrar uma banca', () => setOpenCreateOrigin(true))}
                    sx={{ border: '1px solid', borderColor: 'divider', borderRadius: 1, p: '7px' }}
                  >
                    <AddIcon fontSize="small" />
                  </IconButton>
                </Tooltip>
              </Box>

              <Box sx={{ display: 'flex', gap: 0.5, flex: 1, width: '100%', alignItems: 'center' }}>
                <FormControl fullWidth size="small">
                  <InputLabel>Área (Opcional)</InputLabel>
                  <Select
                    value={areaId}
                    label="Área (Opcional)"
                    onChange={(e) => setAreaId(e.target.value as number)}
                  >
                    <MenuItem value="">
                      <em>Nenhuma</em>
                    </MenuItem>
                    {areas.map((a) => (
                      <MenuItem key={a.id} value={a.id}>
                        {a.name}
                      </MenuItem>
                    ))}
                  </Select>
                </FormControl>
                <Tooltip title="Cadastrar nova Área">
                  <IconButton
                    color="primary"
                    onClick={() => requireAuth('cadastrar uma área', () => setOpenCreateArea(true))}
                    sx={{ border: '1px solid', borderColor: 'divider', borderRadius: 1, p: '7px' }}
                  >
                    <AddIcon fontSize="small" />
                  </IconButton>
                </Tooltip>
              </Box>
            </Stack>

            <TextField
              label="Descrição (opcional)"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              fullWidth
              multiline
              rows={2}
              size="small"
            />

            <Paper
              elevation={0}
              sx={{
                p: 1.5,
                borderRadius: 1,
                border: '1px solid',
                borderColor: 'divider',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
              }}
            >
              <Box>
                <Typography variant="body2" sx={{ fontWeight: 700 }}>
                  Visibilidade: {isPublic ? 'Pública' : 'Privada'}
                </Typography>
                <Typography variant="caption" sx={{ color: 'text.secondary' }}>
                  {isPublic
                    ? 'Visível para todos os usuários da plataforma'
                    : 'Visível apenas para você'}
                </Typography>
              </Box>
              <FormControlLabel
                control={
                  <Switch
                    checked={isPublic}
                    onChange={(e) => setIsPublic(e.target.checked)}
                    color="primary"
                  />
                }
                label={isPublic ? 'Pública' : 'Privada'}
                sx={{ m: 0 }}
              />
            </Paper>

            <Paper variant="outlined" sx={{ p: 2, borderRadius: 1, bgcolor: 'background.default' }}>
              <Typography variant="subtitle2" sx={{ fontWeight: 700, mb: 1.5 }}>
                Como deseja adicionar as questões desta prova?
              </Typography>
              <RadioGroup
                value={creationMode}
                onChange={(e) => setCreationMode(e.target.value as 'manual' | 'pdf')}
              >
                <FormControlLabel
                  value="manual"
                  control={<Radio size="small" />}
                  label="Criar ou digitar as questões manualmente na próxima etapa"
                />
                <FormControlLabel
                  value="pdf"
                  control={<Radio size="small" />}
                  label="Importar questões automaticamente de um arquivo PDF da prova"
                />
              </RadioGroup>

              {creationMode === 'pdf' && (
                <Box sx={{ mt: 2, p: 2, border: '1px dashed #ccc', borderRadius: 1, textAlign: 'center' }}>
                  {parserStatus && (
                    <Box sx={{ mb: 1.5, display: 'flex', justifyContent: 'center' }}>
                      {parserStatus.aiEnabled ? (
                        <Chip
                          icon={<AISparkleIcon fontSize="small" />}
                          label="Leitura por IA ativa"
                          size="small"
                          variant="outlined"
                          color="primary"
                          sx={{
                            fontWeight: 700,
                            bgcolor: isDark ? 'rgba(217, 183, 99, 0.12)' : 'rgba(217, 183, 99, 0.1)',
                            '& .MuiChip-icon': { color: 'primary.main' },
                          }}
                        />
                      ) : (
                        <Chip
                          icon={<DescriptionIcon fontSize="small" />}
                          label="Leitor Clássico"
                          size="small"
                          variant="outlined"
                          sx={{ fontWeight: 600 }}
                        />
                      )}
                    </Box>
                  )}
                  <input
                    type="file"
                    accept=".pdf"
                    id="exam-pdf-upload"
                    style={{ display: 'none' }}
                    onChange={(e) => {
                      if (e.target.files && e.target.files[0]) {
                        setExamPdfFile(e.target.files[0]);
                        setSimilarMatches([]);
                      }
                    }}
                  />
                  <label htmlFor="exam-pdf-upload">
                    <Button
                      variant="outlined"
                      component="span"
                      startIcon={<UploadFileIcon />}
                      size="small"
                      sx={{ mb: 1 }}
                    >
                      {examPdfFile ? 'Alterar Arquivo PDF' : 'Selecionar Arquivo PDF da Prova'}
                    </Button>
                  </label>
                  {examPdfFile && (
                    <Typography variant="body2" color="primary" sx={{ fontWeight: 600 }}>
                      Prova selecionada: {examPdfFile.name} ({(examPdfFile.size / 1024 / 1024).toFixed(2)} MB)
                    </Typography>
                  )}

                  <Box sx={{ mt: 2, pt: 1.5, borderTop: '1px dashed', borderColor: 'divider' }}>
                    <input
                      type="file"
                      accept=".pdf"
                      id="step0-answer-key-pdf-upload"
                      style={{ display: 'none' }}
                      onChange={(e) => {
                        if (e.target.files && e.target.files[0]) {
                          setStep0AnswerKeyFile(e.target.files[0]);
                        }
                      }}
                    />
                    <label htmlFor="step0-answer-key-pdf-upload">
                      <Button
                        variant="text"
                        component="span"
                        startIcon={<UploadFileIcon />}
                        size="small"
                      >
                        {step0AnswerKeyFile
                          ? 'Alterar PDF do Gabarito (Opcional)'
                          : 'Anexar PDF do Gabarito (Opcional)'}
                      </Button>
                    </label>
                    {step0AnswerKeyFile && (
                      <Stack direction="row" spacing={1} justifyContent="center" alignItems="center" sx={{ mt: 0.5 }}>
                        <Typography variant="caption" color="success.main" sx={{ fontWeight: 600 }}>
                          Gabarito selecionado: {step0AnswerKeyFile.name}
                        </Typography>
                        <Button
                          size="small"
                          color="inherit"
                          onClick={() => setStep0AnswerKeyFile(null)}
                          sx={{ minWidth: 0, p: 0.25, fontSize: '0.7rem' }}
                        >
                          Remover
                        </Button>
                      </Stack>
                    )}
                    <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 0.75 }}>
                      O processamento acontece em segundo plano: você poderá acompanhar o progresso e as questões ao vivo pelo menu flutuante.
                    </Typography>
                  </Box>
                </Box>
              )}
            </Paper>

            {checkingSimilar && (
              <Box
                sx={{
                  display: 'flex',
                  alignItems: 'center',
                  gap: 2,
                  p: 2,
                  borderRadius: 1,
                  border: '1px solid',
                  borderColor: 'divider',
                  bgcolor: 'action.hover',
                }}
              >
                <CircularProgress size={20} />
                <Typography variant="body2" sx={{ fontWeight: 600 }}>
                  Verificando se esta prova já existe no sistema...
                </Typography>
              </Box>
            )}

            {parsingExam && (
              <Box
                sx={{
                  display: 'flex',
                  alignItems: 'center',
                  gap: 2,
                  p: 2,
                  borderRadius: 1,
                  border: '1px solid',
                  borderColor: parserStatus?.aiEnabled ? 'primary.main' : 'divider',
                  bgcolor: parserStatus?.aiEnabled
                    ? isDark
                      ? 'rgba(217, 183, 99, 0.08)'
                      : 'rgba(217, 183, 99, 0.06)'
                    : 'action.hover',
                }}
              >
                <CircularProgress
                  size={22}
                  color={parserStatus?.aiEnabled ? 'primary' : 'inherit'}
                />
                <Box>
                  <Stack direction="row" spacing={0.75} alignItems="center">
                    {parserStatus?.aiEnabled ? (
                      <AutoAwesomeIcon fontSize="small" color="primary" />
                    ) : (
                      <DescriptionIcon fontSize="small" color="action" />
                    )}
                    <Typography
                      variant="body2"
                      sx={{
                        fontWeight: 700,
                        color: 'text.primary',
                      }}
                    >
                      {parserStatus?.aiEnabled
                        ? 'Analisando a prova com IA...'
                        : 'Processando o PDF no leitor clássico...'}
                    </Typography>
                  </Stack>
                  <Typography variant="caption" color="text.secondary">
                    {parserStatus?.aiEnabled
                      ? 'Identificando questões, tabelas, blocos de código, símbolos lógicos e recortando figuras.'
                      : 'Extraindo texto e estrutura da prova pelo modo tradicional. Por favor, aguarde.'}
                  </Typography>
                </Box>
              </Box>
            )}
          </Stack>
        )}

        {/* STEP 1: QUESTÕES */}
        {activeStep === 1 && (
          <Stack spacing={2} sx={{ minWidth: 0, width: '100%' }}>
            {examExtractionInfo && (
              examExtractionInfo.engine === 'ai' ? (
                <Alert
                  severity="info"
                  icon={<AutoAwesomeIcon fontSize="small" />}
                  sx={{
                    py: 0.5,
                    bgcolor: isDark ? 'rgba(217, 183, 99, 0.1)' : 'rgba(217, 183, 99, 0.08)',
                    color: 'text.primary',
                    border: '1px solid',
                    borderColor: isDark ? 'rgba(217, 183, 99, 0.35)' : 'rgba(217, 183, 99, 0.4)',
                    '& .MuiAlert-icon': { color: 'primary.main' },
                  }}
                >
                  Prova analisada com <strong>IA</strong>.
                </Alert>
              ) : examExtractionInfo.fallbackReason ? (
                <Alert severity="warning" sx={{ py: 0.5 }}>
                  <strong>Leitor Clássico utilizado:</strong> a leitura por IA não estava disponível neste envio, então utilizamos o formato clássico.
                </Alert>
              ) : (
                <Alert severity="info" icon={<DescriptionIcon fontSize="small" />} sx={{ py: 0.5 }}>
                  Prova extraída no <strong>Leitor Clássico</strong>.
                </Alert>
              )
            )}
            {duplicates.length > 0 && (
              <Paper
                elevation={0}
                sx={{
                  p: 2.5,
                  borderRadius: 1,
                  border: `1.5px solid ${PALETTE_COLORS.primary}`,
                  backgroundColor: isDark ? 'rgba(217, 183, 99, 0.08)' : 'rgba(217, 183, 99, 0.12)',
                }}
              >
                <Stack spacing={2}>
                  <Box sx={{ display: 'flex', alignItems: 'flex-start', gap: 1.5 }}>
                    <WarningAmberIcon sx={{ color: PALETTE_COLORS.primary, fontSize: 30, mt: 0.3 }} />
                    <Box>
                      <Typography variant="subtitle1" sx={{ fontWeight: 800, color: PALETTE_COLORS.primary, fontSize: '1rem' }}>
                        Conflito de Questões com Mesmo Identificador ({duplicates.length} repetidas)
                      </Typography>
                      <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5, lineHeight: 1.5 }}>
                        Identificadores duplicados: <strong>{duplicates.join(', ')}</strong>. Comum em provas com múltiplos idiomas (ex: Inglês e Espanhol).
                        Cada questão na prova deve possuir uma numeração única. Resolva em lote abaixo ou altere individualmente:
                      </Typography>
                    </Box>
                  </Box>

                  {conflictingSections.length > 1 && (
                    <Box sx={{ pt: 0.5 }}>
                      <Typography variant="caption" sx={{ fontWeight: 700, color: 'text.secondary', display: 'block', mb: 1, textTransform: 'uppercase', letterSpacing: 0.5 }}>
                        Manter apenas questões da seção:
                      </Typography>
                      <Box sx={{ display: 'flex', gap: 1.5, flexWrap: 'wrap' }}>
                        {conflictingSections.map((sec) => (
                          <Button
                            key={sec}
                            size="small"
                            variant="contained"
                            onClick={() => handleKeepOnlySection(sec)}
                            sx={{
                              backgroundColor: PALETTE_COLORS.primary,
                              color: '#1a1e26',
                              fontWeight: 700,
                              fontSize: '0.8rem',
                              textTransform: 'none',
                              px: 2,
                              py: 0.8,
                              borderRadius: 1,
                              boxShadow: 'none',
                              '&:hover': {
                                backgroundColor: '#c4a350',
                                boxShadow: 'none',
                              },
                            }}
                          >
                            {sec}
                          </Button>
                        ))}
                      </Box>
                    </Box>
                  )}

                  <Box sx={{ display: 'flex', gap: 1.5, flexWrap: 'wrap', alignItems: 'center', pt: 1, borderTop: isDark ? '1px solid rgba(255,255,255,0.08)' : '1px solid rgba(0,0,0,0.06)' }}>
                    <Button
                      size="small"
                      variant="outlined"
                      onClick={handleReindexDuplicatesSequentially}
                      sx={{
                        borderColor: PALETTE_COLORS.secondary,
                        color: PALETTE_COLORS.secondary,
                        fontWeight: 700,
                        fontSize: '0.8rem',
                        textTransform: 'none',
                        px: 2,
                        py: 0.6,
                        borderRadius: 1,
                        '&:hover': {
                          borderColor: PALETTE_COLORS.secondary,
                          backgroundColor: 'rgba(90, 166, 226, 0.08)',
                        },
                      }}
                    >
                      Reindexar Duplicadas ao Final
                    </Button>

                    <Button
                      size="small"
                      variant="outlined"
                      onClick={handleDifferentiateWithSectionSuffix}
                      sx={{
                        borderColor: PALETTE_COLORS.secondary,
                        color: PALETTE_COLORS.secondary,
                        fontWeight: 700,
                        fontSize: '0.8rem',
                        textTransform: 'none',
                        px: 2,
                        py: 0.6,
                        borderRadius: 1,
                        '&:hover': {
                          borderColor: PALETTE_COLORS.secondary,
                          backgroundColor: 'rgba(90, 166, 226, 0.08)',
                        },
                      }}
                    >
                      Diferenciar com Sufixo da Seção
                    </Button>

                    <FormControlLabel
                      control={
                        <Switch
                          size="small"
                          checked={filterOnlyDuplicates}
                          onChange={(e) => setFilterOnlyDuplicates(e.target.checked)}
                          sx={{
                            '& .MuiSwitch-switchBase.Mui-checked': {
                              color: PALETTE_COLORS.secondary,
                            },
                            '& .MuiSwitch-switchBase.Mui-checked + .MuiSwitch-track': {
                              backgroundColor: PALETTE_COLORS.secondary,
                            },
                          }}
                        />
                      }
                      label={
                        <Typography variant="caption" sx={{ fontWeight: 700, color: 'text.secondary' }}>
                          Exibir apenas conflitantes
                        </Typography>
                      }
                      sx={{ ml: 'auto' }}
                    />
                  </Box>
                </Stack>
              </Paper>
            )}

            {examValidation.totalNeedsReviewCount > 0 && (
              <Paper
                elevation={0}
                sx={{
                  p: 2,
                  borderRadius: 1,
                  border: `1.5px solid ${
                    examValidation.totalBlockingErrorCount > 0
                      ? '#f44336'
                      : PALETTE_COLORS.secondary
                  }`,
                  backgroundColor:
                    examValidation.totalBlockingErrorCount > 0
                      ? 'rgba(244, 67, 54, 0.06)'
                      : isDark
                      ? 'rgba(90, 166, 226, 0.08)'
                      : 'rgba(90, 166, 226, 0.1)',
                }}
              >
                <Stack spacing={1.25}>
                  <Box sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 1 }}>
                    <Stack direction="row" spacing={1} alignItems="center">
                      <WarningAmberIcon
                        sx={{
                          color:
                            examValidation.totalBlockingErrorCount > 0
                              ? 'error.main'
                              : PALETTE_COLORS.secondary,
                          fontSize: 24,
                        }}
                      />
                      <Typography variant="subtitle2" sx={{ fontWeight: 800 }}>
                        Validador da Prova: {examValidation.totalNeedsReviewCount}{' '}
                        {examValidation.totalNeedsReviewCount === 1
                          ? 'questão precisa de revisão'
                          : 'questões precisam de revisão'}
                      </Typography>
                    </Stack>

                    <FormControlLabel
                      control={
                        <Switch
                          size="small"
                          checked={filterOnlyReview}
                          onChange={(e) => setFilterOnlyReview(e.target.checked)}
                          color="secondary"
                        />
                      }
                      label={
                        <Typography variant="caption" sx={{ fontWeight: 700, color: 'text.secondary' }}>
                          Exibir apenas para revisão
                        </Typography>
                      }
                      sx={{ m: 0 }}
                    />
                  </Box>

                  <Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap>
                    {examValidation.unequalAlternativesQuestionsCount > 0 &&
                      examValidation.majorityAlternativesCount !== null && (
                        <Chip
                          size="small"
                          color="secondary"
                          label={`${examValidation.unequalAlternativesQuestionsCount} com quantidade de alternativas diferente da maioria (${examValidation.majorityAlternativesCount})`}
                          sx={{ fontWeight: 700 }}
                        />
                      )}
                    {examValidation.duplicateAltIdQuestionsCount > 0 && (
                      <Chip
                        size="small"
                        color="error"
                        label={`${examValidation.duplicateAltIdQuestionsCount} com identificadores de alternativas repetidos`}
                        sx={{ fontWeight: 700 }}
                      />
                    )}
                    {examValidation.emptyAltContentQuestionsCount > 0 && (
                      <Chip
                        size="small"
                        color="secondary"
                        variant="outlined"
                        label={`${examValidation.emptyAltContentQuestionsCount} com alternativa vazia`}
                        sx={{ fontWeight: 600 }}
                      />
                    )}
                  </Stack>
                </Stack>
              </Paper>
            )}

            {/* Gerenciamento de Textos de Apoio / Referências Textuais */}
            <Paper variant="outlined" sx={{ p: 2, borderRadius: 1, bgcolor: isDark ? 'background.paper' : '#fbfbfb', minWidth: 0, maxWidth: '100%', overflow: 'hidden' }}>
              <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', mb: 1, minWidth: 0 }}>
                <Stack direction="row" spacing={1} alignItems="center" sx={{ minWidth: 0, flex: 1, mr: 1 }}>
                  <MenuBookIcon color="primary" sx={{ flexShrink: 0 }} />
                  <Typography variant="subtitle1" sx={{ fontWeight: 700 }} noWrap>
                    Textos de Apoio / Referências Textuais ({textualReferences.length})
                  </Typography>
                </Stack>
                <Button
                  variant="outlined"
                  size="small"
                  startIcon={<AddIcon />}
                  sx={{ flexShrink: 0 }}
                  onClick={() => {
                    setEditingRefIndex(null);
                    setRefTitle('');
                    setRefSubtitle('');
                    setRefAuthor('');
                    setRefReference('');
                    setRefCaption('');
                    setRefContent('');
                    setOpenTextualRefDialog(true);
                  }}
                >
                  Adicionar Texto
                </Button>
              </Box>
              <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5 }}>
                Textos de interpretação identificados no PDF ou cadastrados manualmente. Cada questão abaixo pode ser associada a um desses textos através do seletor.
              </Typography>

              {textualReferences.length === 0 ? (
                <Typography variant="caption" color="text.secondary" sx={{ fontStyle: 'italic', display: 'block' }}>
                  Nenhum texto de apoio adicionado. Se a prova possui textos longos de leitura ou interpretação, adicione-os aqui.
                </Typography>
              ) : (
                <Stack spacing={1} sx={{ minWidth: 0, width: '100%' }}>
                  {textualReferences.map((ref, rIdx) => (
                    <Accordion
                      key={rIdx}
                      disableGutters
                      sx={{
                        border: '1px solid',
                        borderColor: 'divider',
                        borderRadius: '6px !important',
                        mb: 1,
                        width: '100%',
                        maxWidth: '100%',
                        minWidth: 0,
                        overflow: 'hidden',
                        '&:before': { display: 'none' },
                        bgcolor: 'background.default',
                      }}
                    >
                      <AccordionSummary
                        expandIcon={<ExpandMoreIcon sx={{ flexShrink: 0 }} />}
                        sx={{
                          minHeight: 52,
                          maxWidth: '100%',
                          minWidth: 0,
                          overflow: 'hidden',
                          '& .MuiAccordionSummary-content': {
                            my: 0.5,
                            alignItems: 'center',
                            minWidth: 0,
                            maxWidth: '100%',
                            overflow: 'hidden',
                          },
                        }}
                      >
                        <Box sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', width: '100%', minWidth: 0, pr: 1 }}>
                          <Box sx={{ flex: 1, minWidth: 0, mr: 2, overflow: 'hidden' }}>
                            <Typography variant="subtitle2" sx={{ fontWeight: 700 }} noWrap>
                              {ref.title || ref.subtitle || `Texto ${rIdx + 1}`}
                            </Typography>
                            {ref.subtitle && ref.title && (
                              <Typography variant="caption" sx={{ fontStyle: 'italic', display: 'block', color: 'text.secondary' }} noWrap>
                                {ref.subtitle}
                              </Typography>
                            )}
                            <Typography variant="caption" color="text.secondary" noWrap sx={{ display: 'block' }}>
                              {[
                                ref.author,
                                ref.reference || ref.source,
                                ref.caption ? `Legenda: ${ref.caption}` : null,
                              ]
                                .filter(Boolean)
                                .join(' • ') || (ref.content ? stripRichTextMarkup(ref.content).substring(0, 80) + '...' : 'Sem conteúdo adicional')}
                            </Typography>
                          </Box>

                          <Stack direction="row" spacing={0.5} sx={{ flexShrink: 0 }} onClick={(e) => e.stopPropagation()}>
                            <Tooltip title="Editar Referência">
                              <IconButton
                                size="small"
                                onClick={() => {
                                  setEditingRefIndex(rIdx);
                                  setRefTitle(ref.title || '');
                                  setRefSubtitle(ref.subtitle || '');
                                  setRefAuthor(ref.author || '');
                                  setRefReference(ref.reference || ref.source || '');
                                  setRefCaption(ref.caption || '');
                                  setRefContent(ref.content || '');
                                  setOpenTextualRefDialog(true);
                                }}
                              >
                                <EditIcon fontSize="small" />
                              </IconButton>
                            </Tooltip>
                            <Tooltip title="Excluir Referência">
                              <IconButton
                                size="small"
                                color="error"
                                onClick={() => {
                                  const updated = textualReferences.filter((_, i) => i !== rIdx);
                                  setTextualReferences(updated);
                                  setQuestions((prev) =>
                                    prev.map((q) => {
                                      const nextIndices = (q.textualReferenceIndices || [])
                                        .filter((idx) => idx !== rIdx)
                                        .map((idx) => (idx > rIdx ? idx - 1 : idx));
                                      return {
                                        ...q,
                                        textualReferenceIndices: nextIndices,
                                        textualReferenceIndex: nextIndices.length > 0 ? nextIndices[0] : null,
                                      };
                                    })
                                  );
                                }}
                              >
                                <DeleteOutlineIcon fontSize="small" />
                              </IconButton>
                            </Tooltip>
                          </Stack>
                        </Box>
                      </AccordionSummary>

                      <AccordionDetails sx={{ pt: 1, pb: 2, px: 2, borderTop: '1px solid', borderColor: 'divider', minWidth: 0, maxWidth: '100%', overflow: 'hidden' }}>
                        {ref.subtitle && (
                          <Typography variant="subtitle2" sx={{ fontStyle: 'italic', fontWeight: 600, color: 'text.secondary', mb: 1, wordBreak: 'break-word' }}>
                            {ref.subtitle}
                          </Typography>
                        )}

                        {ref.caption && (
                          <Typography variant="caption" sx={{ display: 'block', fontWeight: 600, color: PALETTE_COLORS.secondary, mb: 1, wordBreak: 'break-word' }}>
                            {ref.caption}
                          </Typography>
                        )}

                        {ref.content && (
                          <Paper variant="outlined" sx={{ p: 2, bgcolor: isDark ? 'rgba(0,0,0,0.2)' : '#fff', borderRadius: 1, maxHeight: 360, overflowY: 'auto', wordBreak: 'break-word' }}>
                            <FormattedText text={ref.content} fontSize="0.92rem" lineHeight={1.65} />
                          </Paper>
                        )}

                        {(ref.author || ref.reference || ref.source) && (
                          <Box sx={{ mt: 1.5, pt: 1, borderTop: '1px dashed', borderColor: 'divider', wordBreak: 'break-word' }}>
                            {ref.author && (
                              <Typography variant="caption" sx={{ display: 'block', color: 'text.secondary', wordBreak: 'break-word' }}>
                                <strong>Autor:</strong> {ref.author}
                              </Typography>
                            )}
                            {(ref.reference || ref.source) && (
                              <Typography variant="caption" sx={{ display: 'block', color: 'text.secondary', mt: 0.5, wordBreak: 'break-all' }}>
                                <strong>Fonte / Referência:</strong>{' '}
                                {(() => {
                                  const url = ref.reference || ref.source || '';
                                  const isUrl = url.startsWith('http://') || url.startsWith('https://') || url.startsWith('www.');
                                  const fullUrl = url.startsWith('www.') ? `https://${url}` : url;
                                  return isUrl ? (
                                    <a href={fullUrl} target="_blank" rel="noopener noreferrer" style={{ color: PALETTE_COLORS.primary, textDecoration: 'underline', wordBreak: 'break-all' }}>
                                      {url}
                                    </a>
                                  ) : (
                                    url
                                  );
                                })()}
                              </Typography>
                            )}
                          </Box>
                        )}
                      </AccordionDetails>
                    </Accordion>
                  ))}
                </Stack>
              )}
            </Paper>

            <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 1 }}>
              <Typography variant="subtitle1" sx={{ fontWeight: 700 }}>
                Questões da Prova ({questions.length})
              </Typography>
              <Stack direction="row" spacing={1}>
                <Button
                  variant="outlined"
                  size="small"
                  color="secondary"
                  startIcon={<AddIcon />}
                  onClick={handleAddDiscursiveQuestion}
                >
                  Adicionar Discursiva
                </Button>
                <Button
                  variant="outlined"
                  size="small"
                  startIcon={<AddIcon />}
                  onClick={handleAddManualQuestion}
                >
                  Adicionar Objetiva
                </Button>
              </Stack>
            </Box>

            {questions
              .filter((q) => {
                if (filterOnlyDuplicates && !duplicates.includes((q.identifier || '').trim().toLowerCase())) {
                  return false;
                }
                if (filterOnlyReview && !examValidation.byQuestionId[q.id]?.needsReview) {
                  return false;
                }
                return true;
              })
              .map((q) => {
              const qIndex = questions.findIndex((item) => item.id === q.id);
              const isDuplicate = duplicates.includes((q.identifier || '').trim().toLowerCase());
              const qVal = examValidation.byQuestionId[q.id];
              const hasAltBlockingError = Boolean(
                qVal && (qVal.duplicateAlternativeIdentifiers.length > 0 || qVal.hasEmptyAlternativeIdentifier || qVal.lessThanTwoAlternatives)
              );
              const hasUnequalAlts = Boolean(qVal?.unequalAlternativesCount);
              return (
                <Accordion
                  key={q.id}
                  disableGutters
                  onChange={(_, isExpanded) => {
                    if (isExpanded) {
                      setActiveQuestionIndex(qIndex);
                    } else if (activeQuestionIndex === qIndex) {
                      setActiveQuestionIndex(null);
                    }
                  }}
                  onFocus={() => setActiveQuestionIndex(qIndex)}
                  sx={{
                    border:
                      isDuplicate || hasAltBlockingError
                        ? '1.5px solid #f44336'
                        : hasUnequalAlts
                        ? `1.5px solid ${PALETTE_COLORS.secondary}`
                        : '1px solid',
                    borderColor:
                      isDuplicate || hasAltBlockingError
                        ? 'error.main'
                        : hasUnequalAlts
                        ? 'secondary.main'
                        : 'divider',
                    borderRadius: '6px !important',
                    mb: 1.5,
                    width: '100%',
                    maxWidth: '100%',
                    minWidth: 0,
                    overflow: 'hidden',
                    '&:before': { display: 'none' },
                  }}
                >
                  <AccordionSummary
                    expandIcon={<ExpandMoreIcon sx={{ flexShrink: 0 }} />}
                    sx={{
                      minHeight: 52,
                      height: 52,
                      maxWidth: '100%',
                      minWidth: 0,
                      overflow: 'hidden',
                      '&.Mui-expanded': { minHeight: 52, height: 52 },
                      px: 2,
                      '& .MuiAccordionSummary-content': {
                        m: 0,
                        alignItems: 'center',
                        minWidth: 0,
                        maxWidth: '100%',
                        overflow: 'hidden',
                      },
                      '& .MuiAccordionSummary-content.Mui-expanded': {
                        m: 0,
                        minWidth: 0,
                        maxWidth: '100%',
                        overflow: 'hidden',
                      },
                    }}
                  >
                    <Box
                      sx={{
                        display: 'flex',
                        alignItems: 'center',
                        width: '100%',
                        gap: 1.5,
                        overflow: 'hidden',
                      }}
                    >
                      {/* Fixed width question identifier chip */}
                      <Chip
                        label={`#${q.identifier || qIndex + 1}`}
                        color={isDuplicate ? 'error' : 'primary'}
                        size="small"
                        sx={{
                          fontWeight: 700,
                          minWidth: 50,
                          maxWidth: 75,
                          height: 28,
                          justifyContent: 'center',
                          flexShrink: 0,
                        }}
                      />

                      {q.section && (
                        <Chip
                          label={q.section}
                          variant="outlined"
                          size="small"
                          sx={{
                            fontWeight: 600,
                            height: 24,
                            fontSize: '0.72rem',
                            flexShrink: 0,
                          }}
                        />
                      )}

                      {isDuplicate && (
                        <Chip
                          label="Duplicada"
                          color="error"
                          size="small"
                          sx={{
                            fontWeight: 700,
                            height: 24,
                            fontSize: '0.72rem',
                            flexShrink: 0,
                          }}
                        />
                      )}

                      {hasUnequalAlts && (
                        <Tooltip
                          title={`Esta questão possui ${q.alternatives.length} alternativa(s), diferente da maioria da prova (${qVal?.expectedAlternativesCount}). Clique para revisar.`}
                        >
                          <Chip
                            icon={<WarningAmberIcon sx={{ fontSize: '0.9rem !important' }} />}
                            label="Revisar alternativas"
                            color="secondary"
                            size="small"
                            sx={{
                              fontWeight: 700,
                              height: 24,
                              fontSize: '0.72rem',
                              flexShrink: 0,
                            }}
                          />
                        </Tooltip>
                      )}

                      {qVal && qVal.duplicateAlternativeIdentifiers.length > 0 && (
                        <Tooltip
                          title={`Identificadores de alternativas repetidos: ${qVal.duplicateAlternativeIdentifiers.join(', ')}`}
                        >
                          <Chip
                            label="Alt. repetida"
                            color="error"
                            size="small"
                            sx={{
                              fontWeight: 700,
                              height: 24,
                              fontSize: '0.72rem',
                              flexShrink: 0,
                            }}
                          />
                        </Tooltip>
                      )}

                      {qVal?.hasEmptyAlternativeIdentifier && (
                        <Chip
                          label="Alt. sem letra"
                          color="error"
                          size="small"
                          sx={{
                            fontWeight: 700,
                            height: 24,
                            fontSize: '0.72rem',
                            flexShrink: 0,
                          }}
                        />
                      )}

                      {/* Truncated Enunciado */}
                      <Typography
                        variant="body2"
                        sx={{
                          flex: 1,
                          minWidth: 0,
                          overflow: 'hidden',
                          textOverflow: 'ellipsis',
                          whiteSpace: 'nowrap',
                          color: 'text.primary',
                        }}
                      >
                        {q.enunciado ? stripRichTextMarkup(q.enunciado).substring(0, 100) + '...' : 'Questão sem enunciado'}
                      </Typography>

                      {q.questionType === 'DISCURSIVE' && (
                        <Chip
                          label="Discursiva"
                          size="small"
                          color="secondary"
                          sx={{ height: 22, fontSize: '0.72rem', fontWeight: 700, flexShrink: 0 }}
                        />
                      )}

                      {/* Quick Textual Reference Multi-Selector in Header */}
                      {textualReferences.length > 0 && (
                        <Box
                          onClick={(e) => e.stopPropagation()}
                          sx={{ flexShrink: 0, display: 'flex', alignItems: 'center', gap: 0.5 }}
                        >
                          <FormControl size="small" sx={{ minWidth: 145, maxWidth: 220 }}>
                            <Select
                              multiple
                              value={q.textualReferenceIndices || []}
                              displayEmpty
                              size="small"
                              sx={{
                                height: 30,
                                fontSize: '0.78rem',
                                borderRadius: '6px',
                                bgcolor: (q.textualReferenceIndices?.length || 0) > 0
                                  ? (isDark ? 'rgba(217, 183, 99, 0.15)' : 'rgba(217, 183, 99, 0.2)')
                                  : 'action.hover',
                                fontWeight: (q.textualReferenceIndices?.length || 0) > 0 ? 700 : 500,
                                '& .MuiSelect-select': {
                                  py: 0.5,
                                  pr: '24px !important',
                                  display: 'flex',
                                  alignItems: 'center',
                                  gap: 0.5,
                                },
                              }}
                              onChange={(e) => {
                                const raw = e.target.value;
                                const list = (Array.isArray(raw) ? raw : [raw])
                                  .filter((v) => v !== '' && v !== null && v !== undefined)
                                  .map(Number);
                                handleUpdateQuestion(qIndex, 'textualReferenceIndices', list);
                              }}
                              renderValue={(selected) => {
                                const arr = Array.isArray(selected) ? selected : [];
                                if (arr.length === 0) {
                                  return (
                                    <Box sx={{ display: 'flex', alignItems: 'center', gap: 0.5, color: 'text.secondary' }}>
                                      <MenuBookIcon sx={{ fontSize: '0.95rem' }} />
                                      <span style={{ fontSize: '0.75rem' }}>+ Textos</span>
                                    </Box>
                                  );
                                }
                                if (arr.length === 1) {
                                  const ref = textualReferences[arr[0]];
                                  return (
                                    <Box sx={{ display: 'flex', alignItems: 'center', gap: 0.5, color: PALETTE_COLORS.primary }}>
                                      <MenuBookIcon sx={{ fontSize: '0.95rem' }} />
                                      <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', maxWidth: 120 }}>
                                        {ref?.title || ref?.subtitle || `Texto ${arr[0] + 1}`}
                                      </span>
                                    </Box>
                                  );
                                }
                                return (
                                  <Box sx={{ display: 'flex', alignItems: 'center', gap: 0.5, color: PALETTE_COLORS.primary }}>
                                    <MenuBookIcon sx={{ fontSize: '0.95rem' }} />
                                    <span>{arr.length} textos</span>
                                  </Box>
                                );
                              }}
                            >
                              <MenuItem value="" sx={{ fontSize: '0.8rem' }}>
                                <em>Nenhum texto de apoio</em>
                              </MenuItem>
                              {textualReferences.map((ref, rIdx) => (
                                <MenuItem key={rIdx} value={rIdx} sx={{ fontSize: '0.8rem' }}>
                                  {ref.title || ref.subtitle || `Texto ${rIdx + 1}`}
                                </MenuItem>
                              ))}
                            </Select>
                          </FormControl>
                        </Box>
                      )}

                      {/* Alternatives count chip */}
                      <Chip
                        label={`${q.alternatives.length} alts`}
                        size="small"
                        color={hasUnequalAlts ? 'secondary' : 'default'}
                        variant={hasUnequalAlts ? 'filled' : 'outlined'}
                        sx={{ flexShrink: 0, minWidth: 60, height: 24, fontWeight: hasUnequalAlts ? 700 : 500 }}
                      />

                      {/* Delete question button */}
                      <IconButton
                        size="small"
                        color="error"
                        onClick={(e) => {
                          e.stopPropagation();
                          handleRemoveQuestion(qIndex);
                        }}
                        sx={{ flexShrink: 0, p: 0.5 }}
                      >
                        <DeleteOutlineIcon fontSize="small" />
                      </IconButton>
                    </Box>
                  </AccordionSummary>
                  <AccordionDetails>
                    <Box sx={{ mb: 2, display: 'flex', alignItems: 'center', gap: 1.5, flexWrap: 'wrap' }}>
                      <FormControl size="small" sx={{ minWidth: 190 }}>
                        <InputLabel>Tipo da Questão</InputLabel>
                        <Select
                          value={q.questionType || 'OBJECTIVE'}
                          label="Tipo da Questão"
                          onChange={(e) => handleUpdateQuestion(qIndex, 'questionType', e.target.value)}
                        >
                          <MenuItem value="OBJECTIVE">Objetiva (Alternativas)</MenuItem>
                          <MenuItem value="DISCURSIVE">Discursiva (Sem alternativas)</MenuItem>
                        </Select>
                      </FormControl>

                      <FormControl size="small" sx={{ minWidth: 220 }}>
                        <InputLabel>Área da Questão</InputLabel>
                        <Select
                          value={q.areaId ? String(q.areaId) : q.areaName ? '__NEW__' : ''}
                          label="Área da Questão"
                          onChange={(e) => {
                            const val = e.target.value;
                            if (val === '') {
                              setQuestions((prev) => {
                                const copy = [...prev];
                                copy[qIndex] = { ...copy[qIndex], areaId: '', areaName: undefined };
                                return copy;
                              });
                            } else if (val === '__NEW__') {
                              setQuestions((prev) => {
                                const copy = [...prev];
                                copy[qIndex] = {
                                  ...copy[qIndex],
                                  areaId: '',
                                  areaName: copy[qIndex].areaName || 'NOVA ÁREA',
                                };
                                return copy;
                              });
                            } else {
                              const selectedArea = areas.find((a) => a.id === Number(val));
                              setQuestions((prev) => {
                                const copy = [...prev];
                                copy[qIndex] = {
                                  ...copy[qIndex],
                                  areaId: Number(val),
                                  areaName: selectedArea?.name,
                                };
                                return copy;
                              });
                            }
                          }}
                        >
                          <MenuItem value="">
                            <em>Herdar área da prova</em>
                          </MenuItem>
                          {q.areaName && !q.areaId && (
                            <MenuItem value="__NEW__">
                              Nova área: {q.areaName}
                            </MenuItem>
                          )}
                          {areas.map((a) => (
                            <MenuItem key={a.id} value={String(a.id)}>
                              {a.name}
                            </MenuItem>
                          ))}
                        </Select>
                      </FormControl>

                      {!q.areaId && q.areaName && (
                        <TextField
                          label="Nome da Nova Área (será criada ao salvar)"
                          value={q.areaName}
                          onChange={(e) => {
                            const upper = e.target.value.toUpperCase();
                            setQuestions((prev) => {
                              const copy = [...prev];
                              copy[qIndex] = { ...copy[qIndex], areaId: '', areaName: upper };
                              return copy;
                            });
                          }}
                          size="small"
                          sx={{ minWidth: 230 }}
                          inputProps={{ maxLength: 100 }}
                        />
                      )}

                      {q.questionType === 'DISCURSIVE' && (
                        <Typography variant="caption" color="text.secondary">
                          Questões discursivas não precisam de alternativas ou gabarito objetivo.
                        </Typography>
                      )}
                    </Box>

                    {qVal && (qVal.blockingMessages.length > 0 || qVal.reviewMessages.length > 0) && (
                      <Alert
                        severity={qVal.hasBlockingError ? 'error' : 'info'}
                        sx={{
                          mb: 2,
                          py: 0.5,
                          ...(!qVal.hasBlockingError
                            ? {
                                border: '1px solid',
                                borderColor: 'secondary.main',
                                '& .MuiAlert-icon': { color: 'secondary.main' },
                              }
                            : {}),
                        }}
                      >
                        {[...qVal.blockingMessages, ...qVal.reviewMessages].join(' ')}
                      </Alert>
                    )}

                    <QuestionFormFields
                      hideAlternatives={q.questionType === 'DISCURSIVE'}
                      identifier={q.identifier}
                      onIdentifierChange={(val) => handleUpdateQuestion(qIndex, 'identifier', val)}
                      identifierError={isDuplicate}
                      identifierHelperText={isDuplicate ? 'Identificador duplicado' : ''}
                      showIdentifier={true}
                      enunciado={q.enunciado}
                      onEnunciadoChange={(val) => handleUpdateQuestion(qIndex, 'enunciado', val)}
                      images={q.images || []}
                      onImagesChange={(updater) => {
                        setQuestions((prev) => {
                          const copy = [...prev];
                          const curImages = copy[qIndex].images || [];
                          const newImages = typeof updater === 'function' ? updater(curImages) : updater;
                          copy[qIndex] = { ...copy[qIndex], images: newImages };
                          return copy;
                        });
                      }}
                      alternatives={q.alternatives}
                      onAlternativesChange={(updater) => {
                        setQuestions((prev) => {
                          const copy = [...prev];
                          const curAlts = copy[qIndex].alternatives;
                          const newAlts = typeof updater === 'function' ? updater(curAlts) : updater;
                          copy[qIndex] = { ...copy[qIndex], alternatives: newAlts };
                          return copy;
                        });
                      }}
                      correctAltIndex={
                        q.alternatives.length > 0 && q.alternatives.every((a) => a.isCorrect)
                          ? -1
                          : q.alternatives.findIndex((a) => a.isCorrect)
                      }
                      onCorrectAltIndexChange={(correctIdx) => {
                        setQuestions((prev) => {
                          const copy = [...prev];
                          const alts = copy[qIndex].alternatives.map((a, i) => ({
                            ...a,
                            isCorrect: i === correctIdx,
                          }));
                          copy[qIndex] = { ...copy[qIndex], alternatives: alts };
                          return copy;
                        });
                      }}
                      isAnnulled={q.alternatives.length > 0 && q.alternatives.every((a) => a.isCorrect)}
                      textualReferences={textualReferences.map((r, i) => ({
                        id: i,
                        title: r.title || `Texto ${i + 1}`,
                        content: r.content,
                      }))}
                      textualReferenceValue={
                        q.textualReferenceIndex !== undefined && q.textualReferenceIndex !== null
                          ? q.textualReferenceIndex
                          : null
                      }
                      onTextualReferenceChange={(val) =>
                        handleUpdateQuestion(qIndex, 'textualReferenceIndex', val)
                      }
                      textualReferenceValues={q.textualReferenceIndices || []}
                      onTextualReferencesChange={(vals) =>
                        handleUpdateQuestion(qIndex, 'textualReferenceIndices', vals)
                      }
                      showMetadata={false}
                    />
                  </AccordionDetails>
                </Accordion>
              );
            })}
          </Stack>
        )}

        {/* STEP 2: GABARITO OFICIAL */}
        {activeStep === 2 && (
          <Stack spacing={2.5}>
            <Paper variant="outlined" sx={{ p: 2, borderRadius: 1, bgcolor: 'background.default' }}>
              <Typography variant="subtitle2" sx={{ fontWeight: 700, mb: 1 }}>
                Importação Automática do Gabarito (Opcional)
              </Typography>
              <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
                Faça o upload do arquivo PDF do gabarito oficial. O sistema identificará os números das questões e associará automaticamente as alternativas corretas.
              </Typography>

              <Stack direction="row" spacing={2} alignItems="center">
                <input
                  type="file"
                  accept=".pdf"
                  id="answer-key-pdf-upload"
                  style={{ display: 'none' }}
                  onClick={(e) => {
                    (e.target as HTMLInputElement).value = '';
                  }}
                  onChange={(e) => {
                    if (e.target.files && e.target.files[0]) {
                      const file = e.target.files[0];
                      setAnswerKeyPdfFile(file);
                      setSelectedProvaId('');
                      setAvailableProvas([]);
                      setMatchedCount(null);
                      handleUploadAnswerKeyPdf(file, undefined, true);
                    }
                  }}
                />
                <label htmlFor="answer-key-pdf-upload">
                  <Button
                    variant="outlined"
                    component="span"
                    startIcon={<UploadFileIcon />}
                    size="small"
                    disabled={parsingAnswerKey}
                  >
                    {answerKeyPdfFile ? 'Alterar PDF do Gabarito' : 'Upload PDF do Gabarito'}
                  </Button>
                </label>
                {parsingAnswerKey && (
                  <Stack direction="row" spacing={1} alignItems="center">
                    <CircularProgress
                      size={18}
                      color={parserStatus?.aiEnabled ? 'primary' : 'inherit'}
                    />
                    {parserStatus?.aiEnabled ? (
                      <AutoAwesomeIcon fontSize="small" color="primary" />
                    ) : (
                      <DescriptionIcon fontSize="small" color="action" />
                    )}
                    <Typography
                      variant="caption"
                      sx={{
                        fontWeight: 600,
                        color: 'text.secondary',
                      }}
                    >
                      {parserStatus?.aiEnabled
                        ? 'Analisando gabarito com IA...'
                        : 'Extraindo respostas no leitor clássico...'}
                    </Typography>
                  </Stack>
                )}
                {matchedCount !== null && (
                  <Alert severity="success" sx={{ py: 0.5, px: 1.5 }}>
                    {matchedCount} questões associadas ao gabarito!
                  </Alert>
                )}
                {answerKeyExtractionInfo && !parsingAnswerKey && (
                  answerKeyExtractionInfo.engine === 'ai' ? (
                    <Chip
                      icon={<AutoAwesomeIcon fontSize="small" />}
                      label="Gabarito lido com IA"
                      size="small"
                      variant="outlined"
                      color="primary"
                      sx={{
                        fontWeight: 700,
                        bgcolor: isDark ? 'rgba(217, 183, 99, 0.12)' : 'rgba(217, 183, 99, 0.1)',
                        '& .MuiChip-icon': { color: 'primary.main' },
                      }}
                    />
                  ) : (
                    <Chip
                      icon={<DescriptionIcon fontSize="small" />}
                      label={
                        answerKeyExtractionInfo.fallbackReason
                          ? 'Gabarito via Leitor Clássico (automático)'
                          : 'Gabarito via Leitor Clássico'
                      }
                      color={answerKeyExtractionInfo.fallbackReason ? 'warning' : 'default'}
                      size="small"
                      variant="outlined"
                    />
                  )
                )}
              </Stack>

              {answerKeyExtractionInfo?.engine === 'legacy' && answerKeyExtractionInfo.fallbackReason && !parsingAnswerKey && (
                <Alert severity="warning" sx={{ mt: 1.5, py: 0.5 }}>
                  <strong>Leitor Clássico utilizado no gabarito:</strong> a leitura por IA não estava disponível neste envio, então utilizamos o formato clássico.
                </Alert>
              )}

              {availableProvas.length > 0 && (
                <Box sx={{ mt: 2 }}>
                  <FormControl fullWidth size="small">
                    <InputLabel>Caderno / Cargo Identificado no Gabarito</InputLabel>
                    <Select
                      value={selectedProvaId}
                      label="Caderno / Cargo Identificado no Gabarito"
                      onChange={(e) => {
                        const val = e.target.value as string;
                        setSelectedProvaId(val);
                        const cachedAnswers = allProvasAnswers[val];
                        const cachedSections = allProvasSectionAnswers[val];
                        if (cachedAnswers && cachedAnswers.length > 0) {
                          const clearedQuestions = questions.map((q) => ({
                            ...q,
                            alternatives: q.alternatives.map((alt) => ({ ...alt, isCorrect: false })),
                          }));
                          const applied = applyAnswerKeyResponseToQuestions(clearedQuestions, {
                            answers: cachedAnswers,
                            availableProvas,
                            selectedProva: val,
                            sectionAnswers: cachedSections,
                          });
                          setQuestions(applied.updated);
                          setMatchedCount(applied.matches);
                          setErrorMessage(null);
                        } else if (answerKeyPdfFile) {
                          handleUploadAnswerKeyPdf(answerKeyPdfFile, val);
                        }
                      }}
                    >
                      {availableProvas.map((p) => (
                        <MenuItem key={p.id} value={p.id}>
                          {p.name}
                        </MenuItem>
                      ))}
                    </Select>
                  </FormControl>
                  <Typography variant="caption" color="text.secondary" sx={{ mt: 0.5, display: 'block' }}>
                    O gabarito possui múltiplos cadernos/cargos. Selecione o correto para associar as respostas.
                  </Typography>
                </Box>
              )}
            </Paper>

            <Typography variant="subtitle1" sx={{ fontWeight: 700 }}>
              Atribuição das Respostas Corretas:
            </Typography>
            <Typography variant="body2" color="text.secondary">
              Selecione a alternativa correta clicando na letra correspondente para cada questão:
            </Typography>

            <Stack spacing={1.5}>
              {questions.map((q, qIndex) => {
                const isAnnulled = q.alternatives.length > 0 && q.alternatives.every((a) => a.isCorrect);
                const correctAlt = isAnnulled ? null : q.alternatives.find((a) => a.isCorrect);
                return (
                  <Paper
                    key={q.id}
                    variant="outlined"
                    sx={{
                      p: 1.5,
                      borderRadius: 1,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      flexWrap: 'wrap',
                      gap: 1.5,
                    }}
                  >
                    <Box sx={{ minWidth: 140 }}>
                      <Typography variant="subtitle2" sx={{ fontWeight: 700 }}>
                        Questão #{q.identifier || qIndex + 1}
                      </Typography>
                      <Typography variant="caption" color="text.secondary" noWrap sx={{ maxWidth: 200, display: 'block' }}>
                        {q.enunciado ? q.enunciado.substring(0, 30) + '...' : 'Sem enunciado'}
                      </Typography>
                    </Box>

                    {/* Quick Selection Buttons for Correct Alternative */}
                    <Stack direction="row" spacing={1} alignItems="center">
                      {q.alternatives.map((alt) => {
                        const isSelected = !isAnnulled && Boolean(alt.isCorrect);
                        return (
                          <Button
                            key={alt.identifier}
                            variant={isSelected ? 'contained' : 'outlined'}
                            size="small"
                            onClick={() => handleSetCorrectAlternative(qIndex, alt.identifier)}
                            sx={{
                              minWidth: 38,
                              height: 38,
                              fontWeight: 700,
                              borderRadius: '50%',
                              p: 0,
                              backgroundColor: isSelected ? PALETTE_COLORS.primary : 'transparent',
                              color: isSelected ? '#fff' : 'text.primary',
                            }}
                          >
                            {alt.identifier}
                          </Button>
                        );
                      })}
                      <Button
                        variant={isAnnulled ? 'contained' : 'outlined'}
                        size="small"
                        color="warning"
                        onClick={() => handleToggleAnnulled(qIndex)}
                        sx={{
                          height: 38,
                          fontWeight: 700,
                          borderRadius: 1,
                          px: 1.5,
                          textTransform: 'none',
                          backgroundColor: isAnnulled ? PALETTE_COLORS.warning : 'transparent',
                          color: isAnnulled ? '#1a1e24' : PALETTE_COLORS.warning,
                          borderColor: PALETTE_COLORS.warning,
                        }}
                      >
                        Anulada
                      </Button>
                    </Stack>

                    <Box sx={{ minWidth: 150, textAlign: 'right' }}>
                      {isAnnulled ? (
                        <Chip
                          label="Anulada (Pontuada)"
                          color="warning"
                          size="small"
                          sx={{ fontWeight: 700, color: '#1a1e24' }}
                        />
                      ) : correctAlt ? (
                        <Chip
                          icon={<CheckCircleIcon fontSize="small" />}
                          label={`Correta: ${correctAlt.identifier}`}
                          color="success"
                          size="small"
                          variant="outlined"
                        />
                      ) : (
                        <Chip
                          label="Não definida"
                          size="small"
                          color="default"
                          variant="outlined"
                        />
                      )}
                    </Box>
                  </Paper>
                );
              })}
            </Stack>
          </Stack>
        )}

        {/* STEP 3: REVISÃO FINAL */}
        {activeStep === 3 && (
          <Stack spacing={2.5}>
            <Paper variant="outlined" sx={{ p: 2, borderRadius: 1 }}>
              <Typography variant="subtitle2" sx={{ fontWeight: 700, mb: 1 }}>
                Resumo da Prova
              </Typography>
              <Stack spacing={0.5}>
                <Typography variant="body2">
                  <strong>Nome:</strong> {name}
                </Typography>
                <Typography variant="body2">
                  <strong>Ano:</strong> {year}
                </Typography>
                {originId && (
                  <Typography variant="body2">
                    <strong>Banca:</strong> {origins.find((o) => o.id === originId)?.name || originId}
                  </Typography>
                )}
                {areaId && (
                  <Typography variant="body2">
                    <strong>Área:</strong> {areas.find((a) => a.id === areaId)?.name || areaId}
                  </Typography>
                )}
                <Typography variant="body2">
                  <strong>Textos de Apoio:</strong> {textualReferences.length} cadastrado(s)
                </Typography>
                <Typography variant="body2">
                  <strong>Total de Questões:</strong> {questions.length}
                </Typography>
                <Typography variant="body2">
                  <strong>Questões com Gabarito Definido:</strong>{' '}
                  {questions.filter((q) => q.alternatives.some((a) => a.isCorrect)).length} / {questions.length}
                </Typography>
                {questions.filter((q) => q.alternatives.length > 0 && q.alternatives.every((a) => a.isCorrect)).length > 0 && (
                  <Typography variant="body2" sx={{ color: 'warning.main', fontWeight: 600 }}>
                    <strong>Questões Anuladas:</strong>{' '}
                    {questions.filter((q) => q.alternatives.length > 0 && q.alternatives.every((a) => a.isCorrect)).length}
                  </Typography>
                )}
              </Stack>
            </Paper>

            <Typography variant="subtitle2" sx={{ fontWeight: 700 }}>
              Lista de Questões a Serem Cadastradas:
            </Typography>

            <Stack spacing={1}>
              {questions.map((q, idx) => {
                const isAnnulled = q.alternatives.length > 0 && q.alternatives.every((a) => a.isCorrect);
                const correct = isAnnulled ? null : q.alternatives.find((a) => a.isCorrect);
                const qVal = examValidation.byQuestionId[q.id];
                return (
                  <Paper key={q.id} variant="outlined" sx={{ p: 1.5, borderRadius: 1 }}>
                    <Stack direction="row" spacing={1.5} alignItems="center">
                      <Chip label={`#${q.identifier || idx + 1}`} size="small" sx={{ fontWeight: 700 }} />
                      <Typography variant="body2" sx={{ flex: 1 }} noWrap>
                        {q.enunciado ? stripRichTextMarkup(q.enunciado).substring(0, 100) + '...' : 'Sem enunciado'}
                      </Typography>
                      {qVal?.unequalAlternativesCount && (
                        <Chip
                          label={`Revisar (${q.alternatives.length} alts)`}
                          size="small"
                          color="secondary"
                          sx={{ fontWeight: 700 }}
                        />
                      )}
                      {qVal && qVal.duplicateAlternativeIdentifiers.length > 0 && (
                        <Chip
                          label="Alt. repetida"
                          size="small"
                          color="error"
                          sx={{ fontWeight: 700 }}
                        />
                      )}
                      {(() => {
                        const totalAltImgs = q.alternatives.reduce((acc, a) => acc + (a.images?.length || 0), 0);
                        const totalImgs = (q.images?.length || 0) + totalAltImgs;
                        return totalImgs > 0 ? (
                          <Chip
                            icon={<ImageIcon fontSize="small" />}
                            label={`${totalImgs} fig.`}
                            size="small"
                            variant="outlined"
                          />
                        ) : null;
                      })()}
                      {(q.textualReferenceIndices || []).map((rIdx) =>
                        textualReferences[rIdx] ? (
                          <Chip
                            key={rIdx}
                            icon={<MenuBookIcon fontSize="small" />}
                            label={textualReferences[rIdx].title || `Texto ${rIdx + 1}`}
                            size="small"
                            variant="outlined"
                            color="primary"
                          />
                        ) : null
                      )}
                      {q.questionType === 'DISCURSIVE' ? (
                        <Chip
                          label="Discursiva"
                          size="small"
                          color="secondary"
                          sx={{ fontWeight: 700 }}
                        />
                      ) : isAnnulled ? (
                        <Chip
                          label="Anulada"
                          size="small"
                          color="warning"
                          sx={{ fontWeight: 700, color: '#1a1e24' }}
                        />
                      ) : correct ? (
                        <Chip
                          label={`Gabarito: ${correct.identifier}`}
                          size="small"
                          color="success"
                        />
                      ) : (
                        <Chip label="Sem gabarito" size="small" variant="outlined" color="warning" />
                      )}
                    </Stack>
                  </Paper>
                );
              })}
            </Stack>
          </Stack>
        )}
      </DialogContent>

      <DialogActions sx={{ p: 2, justifyContent: 'space-between' }}>
        <Button
          onClick={activeStep === 0 ? onClose : () => setActiveStep((prev) => prev - 1)}
          startIcon={activeStep > 0 ? <ArrowBackIcon /> : undefined}
          sx={{ color: 'text.secondary' }}
          disabled={submitting || parsingExam}
        >
          {activeStep === 0 ? 'Cancelar' : 'Voltar'}
        </Button>

        <Stack direction="row" spacing={1}>
          {activeStep < 3 ? (
            <Button
              variant="contained"
              endIcon={<ArrowForwardIcon />}
              onClick={() => {
                if (activeStep === 0) {
                  handleProceedFromStep0();
                } else if (activeStep === 1) {
                  if (duplicates.length > 0) {
                    setErrorMessage(`Existem identificadores duplicados (${duplicates.join(', ')}). Corrija-os.`);
                    return;
                  }
                  setErrorMessage(null);
                  setQuestions((prev) => sortQuestionsByIdentifier(prev));
                  setActiveStep(2);
                } else if (activeStep === 2) {
                  setActiveStep(3);
                }
              }}
              disabled={
                parsingExam ||
                checkingSimilar ||
                cloningMatchId !== null ||
                (activeStep === 0 && (!name.trim() || !year || (creationMode === 'pdf' && !examPdfFile)))
              }
              sx={{ fontWeight: 700, backgroundColor: PALETTE_COLORS.primary }}
            >
              {checkingSimilar
                ? 'Verificando...'
                : parsingExam
                  ? 'Enviando para fila...'
                  : activeStep === 0 && creationMode === 'pdf'
                    ? similarMatches.length > 0
                      ? 'Processar com IA mesmo assim'
                      : 'Iniciar Processamento'
                    : 'Próximo'}
            </Button>
          ) : (
            <Button
              variant="contained"
              onClick={handleSubmitAll}
              disabled={submitting || questions.length === 0 || duplicates.length > 0}
              sx={{ fontWeight: 700, backgroundColor: PALETTE_COLORS.primary }}
            >
              {submitting ? 'Salvando Prova e Questões...' : 'Finalizar e Criar Prova'}
            </Button>
          )}
        </Stack>
      </DialogActions>
    </Dialog>

    <SimilarTestDecisionDialog
      open={similarMatches.length > 0}
      matches={similarMatches}
      cloningMatchId={cloningMatchId}
      forcingAI={parsingExam}
      onClose={() => setSimilarMatches([])}
      onUseMatch={handleUseSimilarTest}
      onForceAI={async () => {
        setSimilarMatches([]);
        await enqueueExamNow();
      }}
    />

    <CreateOriginModal
      open={openCreateOrigin}
      onClose={() => setOpenCreateOrigin(false)}
      onCreated={(newOrigin) => {
        if (newOrigin) {
          setOrigins((prev) => [...prev, newOrigin]);
          setOriginId(newOrigin.id);
        }
        setOpenCreateOrigin(false);
      }}
    />

    <CreateAreaModal
      open={openCreateArea}
      onClose={() => setOpenCreateArea(false)}
      onCreated={(newArea) => {
        if (newArea) {
          setAreas((prev) => [...prev, newArea]);
          setAreaId(newArea.id);
        }
        setOpenCreateArea(false);
      }}
    />

    <Dialog
      open={openTextualRefDialog}
      onClose={() => setOpenTextualRefDialog(false)}
      maxWidth="md"
      fullWidth
    >
      <DialogTitle sx={{ fontWeight: 800 }}>
        {editingRefIndex !== null ? 'Editar Referência Textual' : 'Adicionar Referência Textual'}
      </DialogTitle>
      <DialogContent dividers>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <TextField
            label="Título (opcional)"
            placeholder="ex: Texto I - À moda brasileira"
            value={refTitle}
            onChange={(e) => setRefTitle(e.target.value)}
            fullWidth
            size="small"
          />
          <TextField
            label="Subtítulo (opcional)"
            placeholder="ex: Crônica sobre costumes e linguagem"
            value={refSubtitle}
            onChange={(e) => setRefSubtitle(e.target.value)}
            fullWidth
            size="small"
          />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField
              label="Autor (opcional)"
              placeholder="ex: TELLES, Lygia Fagundes"
              value={refAuthor}
              onChange={(e) => setRefAuthor(e.target.value)}
              fullWidth
              size="small"
            />
            <TextField
              label="Referência / URL (opcional)"
              placeholder="ex: https://site.com/artigo ou Fonte bibliográfica"
              value={refReference}
              onChange={(e) => setRefReference(e.target.value)}
              fullWidth
              size="small"
            />
          </Stack>
          <TextField
            label="Legenda (opcional)"
            placeholder="ex: Figura 1: Emissões de metano detectadas por satélite"
            value={refCaption}
            onChange={(e) => setRefCaption(e.target.value)}
            fullWidth
            size="small"
          />
          <TextField
            label="Conteúdo do Texto (opcional)"
            value={refContent}
            onChange={(e) => setRefContent(e.target.value)}
            fullWidth
            multiline
            rows={8}
            placeholder="Cole ou digite o texto de apoio aqui..."
          />
        </Stack>
      </DialogContent>
      <DialogActions sx={{ p: 2 }}>
        <Button onClick={() => setOpenTextualRefDialog(false)} sx={{ color: 'text.secondary' }}>
          Cancelar
        </Button>
        <Button
          variant="contained"
          onClick={() => {
            if (
              !refTitle.trim() &&
              !refSubtitle.trim() &&
              !refAuthor.trim() &&
              !refReference.trim() &&
              !refCaption.trim() &&
              !refContent.trim()
            ) {
              alert('Preencha ao menos um dos campos da referência textual.');
              return;
            }

            const refData: TextualReference = {
              title: refTitle.trim() || undefined,
              subtitle: refSubtitle.trim() || undefined,
              author: refAuthor.trim() || undefined,
              reference: refReference.trim() || undefined,
              caption: refCaption.trim() || undefined,
              content: refContent.trim() || undefined,
              source: refReference.trim() || undefined,
            };

            if (editingRefIndex !== null) {
              const updated = [...textualReferences];
              updated[editingRefIndex] = {
                ...updated[editingRefIndex],
                ...refData,
              };
              setTextualReferences(updated);
            } else {
              setTextualReferences([...textualReferences, refData]);
            }
            setOpenTextualRefDialog(false);
          }}
          sx={{ fontWeight: 700, backgroundColor: PALETTE_COLORS.primary }}
        >
          Salvar Referência
        </Button>
      </DialogActions>
    </Dialog>
  </>
  );
};
