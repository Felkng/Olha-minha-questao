import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  Button,
  Box,
  Typography,
  Stack,
  Paper,
  Chip,
  Alert,
  CircularProgress,
  TextField,
  Collapse,
  FormControl,
  InputLabel,
  Select,
  MenuItem,
  Divider,
} from '@mui/material';
import FactCheckOutlinedIcon from '@mui/icons-material/FactCheckOutlined';
import UploadFileIcon from '@mui/icons-material/UploadFile';
import ContentPasteIcon from '@mui/icons-material/ContentPaste';
import UndoIcon from '@mui/icons-material/Undo';
import BlockIcon from '@mui/icons-material/Block';
import { AvailableProvaOption, ParsedAnswerKey, Question, Test, TestCard } from '../../types';
import {
  BulkAnswerKeyItemPayload,
  getTestEvaluation,
  parseAnswerKeyPdf,
  updateTestAnswerKeyBulk,
} from '../../services/api';
import { PALETTE_COLORS } from '../../theme/theme';
import { useAppTheme } from '../../theme/ThemeContext';
import { useNotification } from '../../context/NotificationContext';
import { sortQuestionsByIdentifier } from '../../utils/questionUtils';
import { stripRichTextMarkup } from '../common/FormattedText';

interface AnswerKeySelection {
  letter: string;
  annulled: boolean;
}

export interface BulkAnswerKeyModalProps {
  open: boolean;
  test: Test | TestCard | null;
  initialQuestions?: Question[];
  onClose: () => void;
  onUpdated?: () => void;
}

function getCurrentSelectionForQuestion(q: Question): AnswerKeySelection {
  const alts = q.alternatives || [];
  const isAnnulled = alts.length >= 2 && alts.every((a) => Boolean(a.isCorrect));
  if (isAnnulled) {
    return { letter: '', annulled: true };
  }
  const correctAlt =
    alts.find((a) => a.id !== undefined && a.id === q.correctAlternativeId) ||
    alts.find((a) => Boolean(a.isCorrect));
  const letter = (correctAlt?.identifier || q.correctAlternativeIdentifier || '').trim().toUpperCase();
  return { letter, annulled: false };
}

function selectionsEqual(a?: AnswerKeySelection, b?: AnswerKeySelection): boolean {
  if (!a && !b) return true;
  if (!a || !b) return false;
  if (a.annulled && b.annulled) return true;
  if (a.annulled !== b.annulled) return false;
  return a.letter.trim().toUpperCase() === b.letter.trim().toUpperCase();
}

function formatSelectionLabel(sel?: AnswerKeySelection): string {
  if (!sel) return 'Sem gabarito';
  if (sel.annulled) return 'Anulada';
  return sel.letter || 'Sem gabarito';
}

/**
 * Faz o parse de gabarito colado em texto livre, aceitando formatos como:
 * "1-A, 2-C, 3-B, 4-X", "1: A\n2: C", "01 A 02 B", "Q1 - D", "5 - ANULADA"
 */
function parsePastedAnswerKeyText(raw: string): Record<string, string> {
  const result: Record<string, string> = {};
  const normalized = (raw || '').trim();
  if (!normalized) return result;

  const pairRegex = /(?:^|[\s,;|])(?:q(?:uest[aã]o)?\s*#?|#)?(\d+[a-z]?|[ivxlcdm]+)\s*(?:[:.\-=>)]\s*|\s+)(anulada|anulado|x|[a-e])\b/gi;
  let match: RegExpExecArray | null;
  while ((match = pairRegex.exec(normalized)) !== null) {
    const iden = match[1].replace(/^0+(?=\d)/, '').trim().toLowerCase();
    const val = match[2].trim().toUpperCase();
    if (iden && val) {
      result[iden] = val === 'ANULADO' ? 'ANULADA' : val;
    }
  }
  return result;
}

export const BulkAnswerKeyModal: React.FC<BulkAnswerKeyModalProps> = ({
  open,
  test,
  initialQuestions,
  onClose,
  onUpdated,
}) => {
  const { mode } = useAppTheme();
  const isDark = mode === 'dark';
  const { notifyError, notifySuccess, notifyPrimary } = useNotification();

  const [questions, setQuestions] = useState<Question[]>([]);
  const [loadingQuestions, setLoadingQuestions] = useState<boolean>(false);
  const [originalMap, setOriginalMap] = useState<Record<number, AnswerKeySelection>>({});
  const [draftMap, setDraftMap] = useState<Record<number, AnswerKeySelection>>({});
  const [saving, setSaving] = useState<boolean>(false);

  // Paste text panel
  const [showPasteBox, setShowPasteBox] = useState<boolean>(false);
  const [pastedText, setPastedText] = useState<string>('');

  // PDF upload state
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const [parsingPdf, setParsingPdf] = useState<boolean>(false);
  const [pdfFile, setPdfFile] = useState<File | null>(null);
  const [availableProvas, setAvailableProvas] = useState<AvailableProvaOption[]>([]);
  const [allProvasAnswers, setAllProvasAnswers] = useState<Record<string, ParsedAnswerKey[]>>({});
  const [selectedProvaId, setSelectedProvaId] = useState<string>('');

  const initializeFromQuestions = (qList: Question[]) => {
    const sorted = sortQuestionsByIdentifier(qList);
    setQuestions(sorted);
    const initial: Record<number, AnswerKeySelection> = {};
    sorted.forEach((q) => {
      if (q.questionType !== 'DISCURSIVE' && q.alternatives && q.alternatives.length > 0) {
        initial[q.id] = getCurrentSelectionForQuestion(q);
      }
    });
    setOriginalMap(initial);
    setDraftMap(initial);
  };

  useEffect(() => {
    if (!open || !test) return;

    setShowPasteBox(false);
    setPastedText('');
    setPdfFile(null);
    setAvailableProvas([]);
    setAllProvasAnswers({});
    setSelectedProvaId('');

    if (initialQuestions && initialQuestions.length > 0) {
      initializeFromQuestions(initialQuestions);
      return;
    }

    let active = true;
    setLoadingQuestions(true);
    getTestEvaluation(test.id)
      .then((res) => {
        if (!active) return;
        initializeFromQuestions(res.questions || []);
      })
      .catch((err) => {
        console.error('Erro ao carregar questões da prova:', err);
        if (active) {
          notifyError('Não foi possível carregar as questões da prova.');
        }
      })
      .finally(() => {
        if (active) setLoadingQuestions(false);
      });

    return () => {
      active = false;
    };
  }, [open, test?.id]);

  const objectiveQuestions = useMemo(
    () =>
      questions.filter(
        (q) => q.questionType !== 'DISCURSIVE' && q.alternatives && q.alternatives.length > 0
      ),
    [questions]
  );

  const discursiveCount = questions.length - objectiveQuestions.length;

  const changedQuestions = useMemo(
    () =>
      objectiveQuestions.filter(
        (q) => !selectionsEqual(originalMap[q.id], draftMap[q.id])
      ),
    [objectiveQuestions, originalMap, draftMap]
  );

  const handleSelectLetter = (questionId: number, letter: string) => {
    setDraftMap((prev) => ({
      ...prev,
      [questionId]: { letter: letter.trim().toUpperCase(), annulled: false },
    }));
  };

  const handleToggleAnnulled = (questionId: number) => {
    setDraftMap((prev) => {
      const current = prev[questionId];
      if (current?.annulled) {
        const orig = originalMap[questionId];
        return {
          ...prev,
          [questionId]: orig && !orig.annulled ? orig : { letter: '', annulled: false },
        };
      }
      return {
        ...prev,
        [questionId]: { letter: '', annulled: true },
      };
    });
  };

  const handleResetChanges = () => {
    setDraftMap(originalMap);
  };

  const applyAnswerKeyMap = (ansMap: Record<string, string>) => {
    let matchedCount = 0;
    setDraftMap((prev) => {
      const next = { ...prev };
      objectiveQuestions.forEach((q) => {
        const rawIden = (q.identifier || '').trim().toLowerCase();
        const normalizedIden = rawIden.replace(/^0+(?=\d)/, '');
        const foundVal = ansMap[rawIden] || ansMap[normalizedIden];
        if (!foundVal) return;

        if (foundVal === 'X' || foundVal === 'ANULADA') {
          next[q.id] = { letter: '', annulled: true };
          matchedCount++;
          return;
        }

        const hasMatchingAlt = q.alternatives.some(
          (a) => a.identifier.trim().toUpperCase() === foundVal
        );
        if (hasMatchingAlt) {
          next[q.id] = { letter: foundVal, annulled: false };
          matchedCount++;
        }
      });
      return next;
    });
    return matchedCount;
  };

  const handleApplyPastedText = () => {
    const parsed = parsePastedAnswerKeyText(pastedText);
    const keysCount = Object.keys(parsed).length;
    if (keysCount === 0) {
      notifyError('Não foi possível reconhecer pares de questão e gabarito no texto informado.');
      return;
    }
    const matched = applyAnswerKeyMap(parsed);
    if (matched === 0) {
      notifyError('Nenhuma questão da prova correspondeu aos números encontrados no texto.');
      return;
    }
    notifyPrimary(`Gabarito aplicado em ${matched} questão(ões) na prévia. Revise e clique em Salvar Gabarito.`);
    setShowPasteBox(false);
  };

  const applyParsedAnswersList = (answersList: ParsedAnswerKey[]) => {
    const ansMap: Record<string, string> = {};
    answersList.forEach((item) => {
      const iden = (item.identifier || '').trim().replace(/^0+(?=\d)/, '').toLowerCase();
      const val = (item.correctAlternative || '').trim().toUpperCase();
      if (iden && val) {
        ansMap[iden] = val;
      }
    });
    return applyAnswerKeyMap(ansMap);
  };

  const handleUploadAnswerKeyPdf = async (file: File, provaToSelect?: string) => {
    if (!test) return;
    setParsingPdf(true);
    setPdfFile(file);
    try {
      const res = await parseAnswerKeyPdf(file, provaToSelect, {
        userTitle: test.name,
        examBanca: test.originName || undefined,
        examYear: test.year,
        examQuestionCount: objectiveQuestions.length || undefined,
      });

      const answers = res.answers || [];
      const provas = res.availableProvas || [];
      setAvailableProvas(provas);
      setAllProvasAnswers(res.allProvasAnswers || {});
      if (res.selectedProva) {
        setSelectedProvaId(res.selectedProva);
      } else if (provas.length > 0) {
        setSelectedProvaId(provas[0].id);
      } else {
        setSelectedProvaId('');
      }

      if (answers.length === 0) {
        notifyError('Não foi possível identificar respostas no arquivo de gabarito enviado.');
        return;
      }

      const matched = applyParsedAnswersList(answers);
      if (matched === 0) {
        notifyError('Nenhuma questão da prova correspondeu ao gabarito lido do arquivo.');
        return;
      }
      notifySuccess(`Gabarito lido e aplicado em ${matched} questão(ões) na prévia. Revise e salve.`);
    } catch (err: any) {
      console.error('Erro ao ler arquivo de gabarito:', err);
      notifyError('Não foi possível ler o arquivo de gabarito no momento. Tente novamente.');
    } finally {
      setParsingPdf(false);
    }
  };

  const handleProvaChange = (provaId: string) => {
    setSelectedProvaId(provaId);
    if (allProvasAnswers[provaId] && allProvasAnswers[provaId].length > 0) {
      const matched = applyParsedAnswersList(allProvasAnswers[provaId]);
      if (matched > 0) {
        notifyPrimary(`Gabarito do caderno selecionado aplicado em ${matched} questão(ões).`);
      }
    } else if (pdfFile) {
      handleUploadAnswerKeyPdf(pdfFile, provaId);
    }
  };

  const handleSave = async () => {
    if (!test || changedQuestions.length === 0) return;

    const payloadItems: BulkAnswerKeyItemPayload[] = [];
    changedQuestions.forEach((q) => {
      const sel = draftMap[q.id];
      if (!sel) return;
      if (sel.annulled) {
        payloadItems.push({ questionId: q.id, annulled: true });
      } else if (sel.letter) {
        payloadItems.push({
          questionId: q.id,
          correctAlternativeIdentifier: sel.letter,
          annulled: false,
        });
      }
    });

    if (payloadItems.length === 0) {
      notifyError('Selecione uma alternativa válida ou marque como anulada antes de salvar.');
      return;
    }

    setSaving(true);
    try {
      const res = await updateTestAnswerKeyBulk(test.id, payloadItems);
      notifySuccess(
        `Gabarito atualizado em ${res.updatedCount} questão(ões)! As pontuações foram recalculadas.`
      );
      if (onUpdated) onUpdated();
      onClose();
    } catch (err: any) {
      console.error('Erro ao atualizar gabarito em lote:', err);
      notifyError(
        err?.response?.data?.message || 'Não foi possível salvar o gabarito no momento.'
      );
    } finally {
      setSaving(false);
    }
  };

  return (
    <Dialog
      open={open}
      onClose={() => !saving && onClose()}
      maxWidth="md"
      fullWidth
      PaperProps={{ sx: { borderRadius: 1.5 } }}
    >
      <DialogTitle sx={{ pb: 1.5 }}>
        <Stack direction="row" justifyContent="space-between" alignItems="center" flexWrap="wrap" gap={1}>
          <Stack direction="row" spacing={1.25} alignItems="center">
            <FactCheckOutlinedIcon sx={{ color: PALETTE_COLORS.primary }} />
            <Box>
              <Typography variant="h6" sx={{ fontWeight: 800, lineHeight: 1.2 }}>
                Editar Gabarito da Prova
              </Typography>
              {test && (
                <Typography variant="caption" color="text.secondary">
                  {test.name} ({test.year})
                </Typography>
              )}
            </Box>
          </Stack>

          <Stack direction="row" spacing={1} alignItems="center">
            {changedQuestions.length > 0 && (
              <Chip
                size="small"
                label={`${changedQuestions.length} alterada(s)`}
                sx={{
                  fontWeight: 700,
                  backgroundColor: PALETTE_COLORS.primary,
                  color: '#1a1e24',
                }}
              />
            )}
            {changedQuestions.length > 0 && (
              <Button
                size="small"
                variant="text"
                startIcon={<UndoIcon />}
                onClick={handleResetChanges}
                disabled={saving}
                sx={{ textTransform: 'none', fontWeight: 600 }}
              >
                Desfazer
              </Button>
            )}
          </Stack>
        </Stack>
      </DialogTitle>

      <DialogContent dividers>
        {/* Quick fill toolbar: PDF upload & Paste text */}
        <Paper
          variant="outlined"
          sx={{
            p: 2,
            mb: 2.5,
            borderRadius: 1,
            backgroundColor: isDark ? 'rgba(255, 255, 255, 0.02)' : 'rgba(0, 0, 0, 0.015)',
          }}
        >
          <Stack direction="row" spacing={1.5} alignItems="center" flexWrap="wrap" useFlexGap>
            <input
              ref={fileInputRef}
              type="file"
              accept="application/pdf"
              style={{ display: 'none' }}
              onChange={(e) => {
                const file = e.target.files?.[0];
                if (file) {
                  handleUploadAnswerKeyPdf(file);
                }
                e.target.value = '';
              }}
            />
            <Button
              variant="outlined"
              size="small"
              startIcon={
                parsingPdf ? <CircularProgress size={15} color="inherit" /> : <UploadFileIcon />
              }
              disabled={parsingPdf || saving || loadingQuestions}
              onClick={() => fileInputRef.current?.click()}
              sx={{
                fontWeight: 700,
                textTransform: 'none',
                borderColor: PALETTE_COLORS.primary,
                color: PALETTE_COLORS.primary,
              }}
            >
              {parsingPdf
                ? 'Lendo gabarito...'
                : pdfFile
                  ? 'Enviar outro PDF de Gabarito'
                  : 'Importar PDF de Gabarito'}
            </Button>

            <Button
              variant="outlined"
              size="small"
              startIcon={<ContentPasteIcon />}
              disabled={saving || loadingQuestions}
              onClick={() => setShowPasteBox((prev) => !prev)}
              sx={{ fontWeight: 700, textTransform: 'none' }}
            >
              {showPasteBox ? 'Ocultar Colagem Rápida' : 'Colar Gabarito em Texto'}
            </Button>

            {availableProvas.length > 1 && (
              <FormControl size="small" sx={{ minWidth: 220 }}>
                <InputLabel>Caderno / Prova no PDF</InputLabel>
                <Select
                  label="Caderno / Prova no PDF"
                  value={selectedProvaId}
                  onChange={(e) => handleProvaChange(String(e.target.value))}
                  disabled={parsingPdf || saving}
                >
                  {availableProvas.map((p) => (
                    <MenuItem key={p.id} value={p.id}>
                      {p.name}
                    </MenuItem>
                  ))}
                </Select>
              </FormControl>
            )}
          </Stack>

          <Collapse in={showPasteBox}>
            <Box sx={{ mt: 2 }}>
              <TextField
                multiline
                minRows={3}
                maxRows={6}
                fullWidth
                size="small"
                value={pastedText}
                onChange={(e) => setPastedText(e.target.value)}
                placeholder="Cole o gabarito aqui. Exemplos: 1-A, 2-C, 3-B, 4-X ou uma questão por linha (1: A)"
              />
              <Stack direction="row" justifyContent="flex-end" spacing={1} sx={{ mt: 1 }}>
                <Button
                  size="small"
                  onClick={() => setShowPasteBox(false)}
                  sx={{ textTransform: 'none' }}
                >
                  Cancelar
                </Button>
                <Button
                  size="small"
                  variant="contained"
                  onClick={handleApplyPastedText}
                  disabled={!pastedText.trim()}
                  sx={{
                    textTransform: 'none',
                    fontWeight: 700,
                    backgroundColor: PALETTE_COLORS.primary,
                    color: '#1a1e24',
                  }}
                >
                  Aplicar na Grade
                </Button>
              </Stack>
            </Box>
          </Collapse>
        </Paper>

        {discursiveCount > 0 && (
          <Alert severity="info" sx={{ mb: 2, borderRadius: 1 }}>
            Esta prova possui {discursiveCount} questão(ões) discursiva(s), que não possuem gabarito de alternativas e foram omitidas da grade abaixo.
          </Alert>
        )}

        {loadingQuestions ? (
          <Box sx={{ py: 6, textAlign: 'center' }}>
            <CircularProgress size={36} sx={{ color: PALETTE_COLORS.primary }} />
            <Typography variant="body2" color="text.secondary" sx={{ mt: 1.5 }}>
              Carregando questões da prova...
            </Typography>
          </Box>
        ) : objectiveQuestions.length === 0 ? (
          <Alert severity="warning" sx={{ borderRadius: 1 }}>
            Nenhuma questão objetiva encontrada nesta prova.
          </Alert>
        ) : (
          <Stack spacing={1.25}>
            {objectiveQuestions.map((q) => {
              const orig = originalMap[q.id];
              const current = draftMap[q.id] || orig;
              const isChanged = !selectionsEqual(orig, current);
              const previewText = stripRichTextMarkup(q.enunciado || '').trim();

              return (
                <Paper
                  key={q.id}
                  variant="outlined"
                  sx={{
                    p: 1.5,
                    borderRadius: 1,
                    borderColor: isChanged ? PALETTE_COLORS.primary : 'divider',
                    borderWidth: isChanged ? 1.5 : 1,
                    backgroundColor: isChanged
                      ? isDark
                        ? 'rgba(217, 183, 99, 0.08)'
                        : 'rgba(217, 183, 99, 0.07)'
                      : 'transparent',
                  }}
                >
                  <Stack
                    direction={{ xs: 'column', sm: 'row' }}
                    alignItems={{ xs: 'stretch', sm: 'center' }}
                    justifyContent="space-between"
                    spacing={1.5}
                  >
                    <Box sx={{ minWidth: 0, flex: 1 }}>
                      <Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap">
                        <Chip
                          size="small"
                          label={`#${q.identifier}`}
                          sx={{
                            fontWeight: 800,
                            backgroundColor: isChanged ? PALETTE_COLORS.primary : 'action.selected',
                            color: isChanged ? '#1a1e24' : 'text.primary',
                          }}
                        />
                        {isChanged && (
                          <Chip
                            size="small"
                            variant="outlined"
                            label={`${formatSelectionLabel(orig)} -> ${formatSelectionLabel(current)}`}
                            sx={{
                              fontWeight: 700,
                              borderColor: PALETTE_COLORS.primary,
                              color: PALETTE_COLORS.primary,
                            }}
                          />
                        )}
                      </Stack>
                      {previewText && (
                        <Typography
                          variant="caption"
                          color="text.secondary"
                          sx={{
                            display: '-webkit-box',
                            WebkitLineClamp: 1,
                            WebkitBoxOrient: 'vertical',
                            overflow: 'hidden',
                            mt: 0.5,
                          }}
                        >
                          {previewText}
                        </Typography>
                      )}
                    </Box>

                    <Stack direction="row" spacing={0.75} alignItems="center" flexWrap="wrap" useFlexGap>
                      {q.alternatives.map((alt) => {
                        const letter = alt.identifier.trim().toUpperCase();
                        const isSelected = !current?.annulled && current?.letter === letter;
                        return (
                          <Button
                            key={alt.id ?? letter}
                            size="small"
                            variant={isSelected ? 'contained' : 'outlined'}
                            onClick={() => handleSelectLetter(q.id, letter)}
                            disabled={saving}
                            sx={{
                              minWidth: 36,
                              px: 1,
                              py: 0.4,
                              fontWeight: 800,
                              borderRadius: 1,
                              backgroundColor: isSelected ? PALETTE_COLORS.success : 'transparent',
                              color: isSelected ? '#0f2910' : 'text.primary',
                              borderColor: isSelected ? PALETTE_COLORS.success : 'divider',
                              '&:hover': {
                                backgroundColor: isSelected
                                  ? PALETTE_COLORS.success
                                  : isDark
                                    ? 'rgba(255, 255, 255, 0.08)'
                                    : 'rgba(0, 0, 0, 0.05)',
                                borderColor: isSelected ? PALETTE_COLORS.success : PALETTE_COLORS.primary,
                              },
                            }}
                          >
                            {letter}
                          </Button>
                        );
                      })}

                      <Divider orientation="vertical" flexItem sx={{ mx: 0.25 }} />

                      <Button
                        size="small"
                        variant={current?.annulled ? 'contained' : 'outlined'}
                        startIcon={<BlockIcon sx={{ fontSize: '0.9rem !important' }} />}
                        onClick={() => handleToggleAnnulled(q.id)}
                        disabled={saving}
                        sx={{
                          px: 1.25,
                          py: 0.4,
                          fontWeight: 700,
                          textTransform: 'none',
                          borderRadius: 1,
                          backgroundColor: current?.annulled ? PALETTE_COLORS.warning : 'transparent',
                          color: current?.annulled ? '#1a1e24' : 'text.secondary',
                          borderColor: current?.annulled ? PALETTE_COLORS.warning : 'divider',
                          '&:hover': {
                            backgroundColor: current?.annulled
                              ? PALETTE_COLORS.warning
                              : 'rgba(255, 152, 0, 0.12)',
                            borderColor: PALETTE_COLORS.warning,
                          },
                        }}
                      >
                        Anulada
                      </Button>
                    </Stack>
                  </Stack>
                </Paper>
              );
            })}
          </Stack>
        )}
      </DialogContent>

      <DialogActions sx={{ px: 3, py: 2, justifyContent: 'space-between', flexWrap: 'wrap', gap: 1 }}>
        <Typography variant="caption" color="text.secondary">
          As respostas anteriores dos alunos serão preservadas e as pontuações recalculadas automaticamente.
        </Typography>

        <Stack direction="row" spacing={1}>
          <Button onClick={onClose} disabled={saving} sx={{ color: 'text.secondary' }}>
            Cancelar
          </Button>
          <Button
            variant="contained"
            onClick={handleSave}
            disabled={saving || changedQuestions.length === 0}
            startIcon={saving ? <CircularProgress size={16} color="inherit" /> : <FactCheckOutlinedIcon />}
            sx={{
              fontWeight: 800,
              px: 2.5,
              borderRadius: 1,
              backgroundColor: PALETTE_COLORS.primary,
              color: '#1a1e24',
              '&:hover': { backgroundColor: '#c4a251' },
            }}
          >
            {saving
              ? 'Salvando e recalculando...'
              : `Salvar Gabarito${changedQuestions.length > 0 ? ` (${changedQuestions.length})` : ''}`}
          </Button>
        </Stack>
      </DialogActions>
    </Dialog>
  );
};
