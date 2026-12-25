import React, { useEffect, useMemo, useState } from 'react';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  Button,
  Typography,
  Stack,
  Box,
  Paper,
  Chip,
  CircularProgress,
  Accordion,
  AccordionSummary,
  AccordionDetails,
  TextField,
  InputAdornment,
  Divider,
} from '@mui/material';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import VisibilityIcon from '@mui/icons-material/Visibility';
import AutoAwesomeIcon from '@mui/icons-material/AutoAwesome';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import SearchIcon from '@mui/icons-material/Search';
import MenuBookIcon from '@mui/icons-material/MenuBook';
import ImageIcon from '@mui/icons-material/Image';
import { SimilarTestMatch, TestEvaluation, Question } from '../../types';
import { getSimilarTestPreview } from '../../services/api';
import { FormattedText, stripRichTextMarkup } from '../common/FormattedText';
import { useAppTheme } from '../../theme/ThemeContext';
import { useNotification } from '../../context/NotificationContext';

interface SimilarTestDecisionDialogProps {
  open: boolean;
  matches: SimilarTestMatch[];
  cloningMatchId: number | null;
  forcingAI: boolean;
  onClose: () => void;
  onUseMatch: (match: SimilarTestMatch) => void;
  onForceAI: () => void;
}

const getStatusLabel = (status: SimilarTestMatch['matchStatus']): string => {
  if (status === 'ARCHIVED_DELETED') return 'Arquivada anteriormente';
  if (status === 'PRIVATE_MATCH') return 'Cópia independente';
  return 'Disponível no acervo';
};

export const SimilarTestDecisionDialog: React.FC<SimilarTestDecisionDialogProps> = ({
  open,
  matches,
  cloningMatchId,
  forcingAI,
  onClose,
  onUseMatch,
  onForceAI,
}) => {
  const { mode } = useAppTheme();
  const isDark = mode === 'dark';
  const { notifyError } = useNotification();

  const [previewMatch, setPreviewMatch] = useState<SimilarTestMatch | null>(null);
  const [previewCache, setPreviewCache] = useState<Record<number, TestEvaluation>>({});
  const [loadingPreview, setLoadingPreview] = useState(false);
  const [previewError, setPreviewErrorState] = useState<string | null>(null);
  const setPreviewError = (msg: string | null) => {
    setPreviewErrorState(msg);
    if (msg) {
      notifyError(msg);
    }
  };
  const [searchTerm, setSearchTerm] = useState('');

  useEffect(() => {
    if (!open) {
      setPreviewMatch(null);
      setPreviewError(null);
      setSearchTerm('');
    }
  }, [open]);

  const handleOpenPreview = async (match: SimilarTestMatch) => {
    setPreviewMatch(match);
    setPreviewError(null);
    setSearchTerm('');

    if (previewCache[match.testId]) {
      return;
    }

    setLoadingPreview(true);
    try {
      const data = await getSimilarTestPreview(match.testId);
      setPreviewCache((prev) => ({ ...prev, [match.testId]: data }));
    } catch (err) {
      console.error('Erro ao carregar pré-visualização da prova:', err);
      setPreviewError('Não foi possível carregar as questões desta prova no momento.');
    } finally {
      setLoadingPreview(false);
    }
  };

  const currentPreview = previewMatch ? previewCache[previewMatch.testId] : null;

  const filteredQuestions = useMemo(() => {
    if (!currentPreview?.questions) return [];
    const term = searchTerm.trim().toLowerCase();
    if (!term) return currentPreview.questions;
    return currentPreview.questions.filter((q) => {
      const iden = (q.identifier || '').toLowerCase();
      const text = stripRichTextMarkup(q.enunciado || '').toLowerCase();
      return iden.includes(term) || text.includes(term);
    });
  }, [currentPreview, searchTerm]);

  const renderQuestionPreview = (q: Question, idx: number) => {
    const isDiscursive = q.questionType === 'DISCURSIVE';
    const alts = q.alternatives || [];
    const isAnnulled = !isDiscursive && alts.length >= 2 && alts.every((a) => a.isCorrect);
    const correctAlt =
      !isDiscursive && !isAnnulled
        ? alts.find(
            (a) =>
              a.isCorrect ||
              (q.correctAlternativeId != null && a.id === q.correctAlternativeId) ||
              (q.correctAlternativeIdentifier &&
                a.identifier.toUpperCase() === q.correctAlternativeIdentifier.toUpperCase())
          )
        : null;

    const refs =
      q.textualReferences && q.textualReferences.length > 0
        ? q.textualReferences
        : q.textualReference
          ? [q.textualReference]
          : [];

    const plainSnippet = stripRichTextMarkup(q.enunciado || '').replace(/\s+/g, ' ').trim();

    return (
      <Accordion
        key={q.id || idx}
        defaultExpanded={idx === 0}
        variant="outlined"
        sx={{
          borderRadius: '6px !important',
          '&:before': { display: 'none' },
          mb: 1,
          overflow: 'hidden',
          maxWidth: '100%',
        }}
      >
        <AccordionSummary
          expandIcon={<ExpandMoreIcon />}
          sx={{
            '& .MuiAccordionSummary-content': {
              minWidth: 0,
              overflow: 'hidden',
              my: 1,
            },
          }}
        >
          <Stack
            direction="row"
            spacing={1}
            alignItems="center"
            sx={{ width: '100%', pr: 1, minWidth: 0, overflow: 'hidden' }}
          >
            <Chip
              label={`#${q.identifier || idx + 1}`}
              size="small"
              color="primary"
              sx={{ fontWeight: 700, flexShrink: 0 }}
            />
            <Typography
              variant="body2"
              noWrap
              sx={{
                flex: 1,
                minWidth: 0,
                overflow: 'hidden',
                textOverflow: 'ellipsis',
              }}
            >
              {plainSnippet || 'Sem enunciado'}
            </Typography>
            {q.images && q.images.length > 0 && (
              <Chip
                icon={<ImageIcon fontSize="small" />}
                label={`${q.images.length}`}
                size="small"
                variant="outlined"
                sx={{ flexShrink: 0 }}
              />
            )}
            {refs.length > 0 && (
              <Chip
                icon={<MenuBookIcon fontSize="small" />}
                label={refs.length === 1 ? '1 texto' : `${refs.length} textos`}
                size="small"
                variant="outlined"
                sx={{ flexShrink: 0 }}
              />
            )}
            {isDiscursive ? (
              <Chip label="Discursiva" size="small" color="secondary" sx={{ fontWeight: 700, flexShrink: 0 }} />
            ) : isAnnulled ? (
              <Chip label="Anulada" size="small" color="warning" sx={{ fontWeight: 700, flexShrink: 0 }} />
            ) : correctAlt ? (
              <Chip
                label={`Gabarito: ${correctAlt.identifier}`}
                size="small"
                color="success"
                sx={{ fontWeight: 700, flexShrink: 0 }}
              />
            ) : (
              <Chip label="Sem gabarito" size="small" variant="outlined" sx={{ flexShrink: 0 }} />
            )}
          </Stack>
        </AccordionSummary>

        <AccordionDetails
          sx={{
            pt: 0,
            minWidth: 0,
            overflowWrap: 'anywhere',
            wordBreak: 'break-word',
          }}
        >
          <Stack spacing={1.5} sx={{ minWidth: 0 }}>
            {refs.length > 0 && (
              <Stack spacing={1} sx={{ minWidth: 0 }}>
                {refs.map((ref, rIdx) => (
                  <Paper
                    key={ref.id || rIdx}
                    variant="outlined"
                    sx={{
                      p: 1.5,
                      borderRadius: 1,
                      bgcolor: isDark ? 'rgba(255,255,255,0.03)' : 'rgba(0,0,0,0.02)',
                      minWidth: 0,
                      overflowWrap: 'anywhere',
                    }}
                  >
                    <Typography variant="caption" sx={{ fontWeight: 700, color: 'primary.main', display: 'block', mb: 0.5 }}>
                      {ref.title || `Texto de Apoio ${rIdx + 1}`}
                    </Typography>
                    {ref.content && (
                      <Typography variant="body2" component="div" sx={{ fontSize: '0.85rem', overflowWrap: 'anywhere' }}>
                        <FormattedText text={ref.content} />
                      </Typography>
                    )}
                    {ref.mediaUrl && (
                      <Box sx={{ mt: 1 }}>
                        <img
                          src={ref.mediaUrl}
                          alt={ref.title || 'Imagem de apoio'}
                          style={{ maxWidth: '100%', maxHeight: 260, borderRadius: 6 }}
                        />
                      </Box>
                    )}
                  </Paper>
                ))}
              </Stack>
            )}

            <Box sx={{ fontSize: '0.92rem', minWidth: 0, overflowWrap: 'anywhere', '& pre': { overflowX: 'auto', maxWidth: '100%' } }}>
              <FormattedText text={q.enunciado || ''} />
            </Box>

            {q.images && q.images.length > 0 && (
              <Stack direction="row" spacing={1.5} flexWrap="wrap" useFlexGap>
                {q.images.map((imgUrl, imgIdx) => (
                  <Box
                    key={imgIdx}
                    sx={{
                      border: '1px solid',
                      borderColor: 'divider',
                      borderRadius: 1,
                      p: 0.5,
                      bgcolor: 'background.paper',
                    }}
                  >
                    <img
                      src={imgUrl}
                      alt={`Imagem da questão ${q.identifier || idx + 1}`}
                      style={{ maxWidth: '100%', maxHeight: 280, display: 'block', borderRadius: 1 }}
                    />
                  </Box>
                ))}
              </Stack>
            )}

            {!isDiscursive && alts.length > 0 && (
              <Stack spacing={0.75} sx={{ pt: 0.5 }}>
                {alts.map((alt) => {
                  const isRight =
                    isAnnulled ||
                    Boolean(alt.isCorrect) ||
                    (correctAlt != null && alt.id === correctAlt.id);
                  return (
                    <Box
                      key={alt.id || alt.identifier}
                      sx={{
                        p: 1,
                        borderRadius: 1,
                        border: '1px solid',
                        borderColor: isRight ? 'success.main' : 'divider',
                        bgcolor: isRight
                          ? isDark
                            ? 'rgba(34, 197, 94, 0.14)'
                            : 'rgba(34, 197, 94, 0.08)'
                          : 'transparent',
                        display: 'flex',
                        alignItems: 'flex-start',
                        gap: 1,
                      }}
                    >
                      <Chip
                        label={alt.identifier}
                        size="small"
                        color={isRight ? 'success' : 'default'}
                        sx={{ fontWeight: 700, minWidth: 28, height: 22 }}
                      />
                      <Box sx={{ flex: 1, minWidth: 0, fontSize: '0.88rem', overflowWrap: 'anywhere' }}>
                        <FormattedText text={alt.text || ''} />
                      </Box>
                    </Box>
                  );
                })}
              </Stack>
            )}
          </Stack>
        </AccordionDetails>
      </Accordion>
    );
  };

  return (
    <Dialog open={open} onClose={cloningMatchId !== null || forcingAI ? undefined : onClose} maxWidth="md" fullWidth>
      <DialogTitle sx={{ pb: 1 }}>
        {previewMatch ? (
          <Stack direction="row" spacing={1.5} alignItems="center">
            <Button
              size="small"
              startIcon={<ArrowBackIcon />}
              onClick={() => setPreviewMatch(null)}
              sx={{ minWidth: 'auto' }}
            >
              Voltar
            </Button>
            <Box sx={{ minWidth: 0, flex: 1 }}>
              <Typography variant="h6" sx={{ fontWeight: 800, lineHeight: 1.2 }} noWrap>
                {previewMatch.name}
              </Typography>
              <Stack direction="row" spacing={0.75} sx={{ mt: 0.5 }} flexWrap="wrap" useFlexGap>
                {previewMatch.year && <Chip label={String(previewMatch.year)} size="small" variant="outlined" />}
                {previewMatch.originName && <Chip label={previewMatch.originName} size="small" variant="outlined" />}
                <Chip label={`${previewMatch.questionCount} questões`} size="small" variant="outlined" />
                <Chip
                  label={`${previewMatch.similarityScore}% compatível`}
                  size="small"
                  color="success"
                  sx={{ fontWeight: 700 }}
                />
              </Stack>
            </Box>
          </Stack>
        ) : (
          <Box>
            <Typography variant="h6" sx={{ fontWeight: 800, color: 'primary.main' }}>
              Prova semelhante já encontrada no sistema
            </Typography>
            <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
              Encontramos uma prova muito parecida já processada anteriormente. Você pode visualizar as questões para conferir, reutilizá-la instantaneamente ou forçar um novo processamento com IA.
            </Typography>
          </Box>
        )}
      </DialogTitle>

      <Divider />

      <DialogContent sx={{ minHeight: 320, maxHeight: '65vh', overflowY: 'auto', overflowX: 'hidden' }}>
        {!previewMatch ? (
          <Stack spacing={1.5}>
            {matches.map((match) => (
              <Paper
                key={match.testId}
                variant="outlined"
                sx={{
                  p: 2,
                  borderRadius: 1,
                  borderColor: 'divider',
                  display: 'flex',
                  flexDirection: { xs: 'column', sm: 'row' },
                  alignItems: { xs: 'stretch', sm: 'center' },
                  justifyContent: 'space-between',
                  gap: 2,
                }}
              >
                <Box sx={{ minWidth: 0, flex: 1 }}>
                  <Typography variant="subtitle1" sx={{ fontWeight: 700 }}>
                    {match.name}
                  </Typography>
                  <Stack direction="row" spacing={0.75} flexWrap="wrap" useFlexGap sx={{ mt: 0.75 }}>
                    {match.year && <Chip label={String(match.year)} size="small" variant="outlined" />}
                    {match.originName && <Chip label={match.originName} size="small" variant="outlined" />}
                    <Chip label={`${match.questionCount} questões`} size="small" variant="outlined" />
                    <Chip
                      label={`${match.similarityScore}% compatível`}
                      size="small"
                      color="success"
                      sx={{ fontWeight: 700 }}
                    />
                    <Chip label={getStatusLabel(match.matchStatus)} size="small" variant="outlined" />
                  </Stack>
                </Box>

                <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} sx={{ flexShrink: 0 }}>
                  <Button
                    variant="outlined"
                    size="small"
                    disabled={cloningMatchId !== null || forcingAI}
                    startIcon={<VisibilityIcon fontSize="small" />}
                    onClick={() => handleOpenPreview(match)}
                    sx={{ fontWeight: 600, whiteSpace: 'nowrap' }}
                  >
                    Visualizar questões
                  </Button>
                  <Button
                    variant="contained"
                    size="small"
                    disabled={cloningMatchId !== null || forcingAI}
                    startIcon={
                      cloningMatchId === match.testId ? (
                        <CircularProgress size={14} color="inherit" />
                      ) : (
                        <CheckCircleIcon fontSize="small" />
                      )
                    }
                    onClick={() => onUseMatch(match)}
                    sx={{ fontWeight: 700, whiteSpace: 'nowrap' }}
                  >
                    {cloningMatchId === match.testId
                      ? 'Criando prova...'
                      : 'Usar esta prova (instantâneo)'}
                  </Button>
                </Stack>
              </Paper>
            ))}
          </Stack>
        ) : (
          <Stack spacing={2}>
            {loadingPreview && (
              <Box sx={{ display: 'flex', alignItems: 'center', justifyContent: 'center', py: 6, gap: 1.5 }}>
                <CircularProgress size={24} />
                <Typography variant="body2" color="text.secondary">
                  Carregando questões da prova...
                </Typography>
              </Box>
            )}

            {!loadingPreview && !previewError && currentPreview && (
              <>
                <TextField
                  size="small"
                  fullWidth
                  placeholder="Filtrar questões por número ou trecho do enunciado..."
                  value={searchTerm}
                  onChange={(e) => setSearchTerm(e.target.value)}
                  InputProps={{
                    startAdornment: (
                      <InputAdornment position="start">
                        <SearchIcon fontSize="small" />
                      </InputAdornment>
                    ),
                  }}
                />

                {filteredQuestions.length === 0 ? (
                  <Typography variant="body2" color="text.secondary" sx={{ textAlign: 'center', py: 4 }}>
                    Nenhuma questão encontrada para o filtro informado.
                  </Typography>
                ) : (
                  <Box>{filteredQuestions.map((q, idx) => renderQuestionPreview(q, idx))}</Box>
                )}
              </>
            )}
          </Stack>
        )}
      </DialogContent>

      <Divider />

      <DialogActions sx={{ p: 2, justifyContent: 'space-between', flexWrap: 'wrap', gap: 1 }}>
        <Button
          onClick={previewMatch ? () => setPreviewMatch(null) : onClose}
          disabled={cloningMatchId !== null || forcingAI}
          sx={{ color: 'text.secondary' }}
        >
          {previewMatch ? 'Voltar para a lista' : 'Cancelar'}
        </Button>

        <Stack direction="row" spacing={1}>
          <Button
            variant="outlined"
            disabled={cloningMatchId !== null || forcingAI}
            startIcon={
              forcingAI ? <CircularProgress size={14} color="inherit" /> : <AutoAwesomeIcon fontSize="small" />
            }
            onClick={onForceAI}
            sx={{ fontWeight: 600 }}
          >
            {forcingAI ? 'Enviando para fila...' : 'Forçar novo processamento com IA'}
          </Button>

          {previewMatch && (
            <Button
              variant="contained"
              disabled={cloningMatchId !== null || forcingAI}
              startIcon={
                cloningMatchId === previewMatch.testId ? (
                  <CircularProgress size={14} color="inherit" />
                ) : (
                  <CheckCircleIcon fontSize="small" />
                )
              }
              onClick={() => onUseMatch(previewMatch)}
              sx={{ fontWeight: 700 }}
            >
              {cloningMatchId === previewMatch.testId
                ? 'Criando prova...'
                : 'Usar esta prova (instantâneo)'}
            </Button>
          )}
        </Stack>
      </DialogActions>
    </Dialog>
  );
};
