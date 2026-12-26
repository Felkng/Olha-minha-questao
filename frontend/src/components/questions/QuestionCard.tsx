import React, { useState, useEffect } from 'react';
import {
  Box,
  Paper,
  Typography,
  Chip,
  Button,
  Radio,
  Alert,
  Stack,
  Divider,
  IconButton,
  Tooltip,
} from '@mui/material';
import { useNotification } from '../../context/NotificationContext';
import CheckCircleOutlineIcon from '@mui/icons-material/CheckCircleOutline';
import HighlightOffIcon from '@mui/icons-material/HighlightOff';
import BookmarkBorderIcon from '@mui/icons-material/BookmarkBorder';
import BookmarkIcon from '@mui/icons-material/Bookmark';
import ShareOutlinedIcon from '@mui/icons-material/ShareOutlined';
import VisibilityOutlinedIcon from '@mui/icons-material/VisibilityOutlined';
import RestartAltIcon from '@mui/icons-material/RestartAlt';
import TrendingUpIcon from '@mui/icons-material/TrendingUp';
import PublicIcon from '@mui/icons-material/Public';
import LockOutlinedIcon from '@mui/icons-material/LockOutlined';
import EditOutlinedIcon from '@mui/icons-material/EditOutlined';
import DeleteOutlineIcon from '@mui/icons-material/DeleteOutline';
import MenuBookIcon from '@mui/icons-material/MenuBook';
import BorderColorIcon from '@mui/icons-material/BorderColor';
import PersonOutlineIcon from '@mui/icons-material/PersonOutline';
import FormatStrikethroughIcon from '@mui/icons-material/FormatStrikethrough';
import UndoIcon from '@mui/icons-material/Undo';
import { Link, useLocation } from 'react-router-dom';
import { DifficultyLevel, Question } from '../../types';
import { PALETTE_COLORS } from '../../theme/theme';
import { useAppTheme } from '../../theme/ThemeContext';
import { submitQuestionAttempt, deleteQuestion, toggleQuestionVisibility } from '../../services/api';
import { useAuth } from '../../context/AuthContext';
import { TextualReferenceDrawer } from './TextualReferenceDrawer';
import { QuestionHintSection } from './QuestionHintSection';
import { MistakeReviewPanel } from './MistakeReviewPanel';
import { DiscursiveAnswerSection } from './DiscursiveAnswerSection';
import { EditQuestionModal } from '../crud/EditQuestionModal';
import { FormattedText } from '../common/FormattedText';
import { ZoomableImage } from '../common/ZoomableImage';
import { getQuestionTextualReferences } from '../../utils/questionUtils';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogContentText,
  DialogActions,
} from '@mui/material';

interface QuestionCardProps {
  question: Question;
  onBookmarkClick?: (question: Question) => void;
  isSavedInAnyFolder?: boolean;
  showViewDetails?: boolean;
  onDelete?: (questionId: number) => void;
  onUpdated?: (updatedQuestion?: Question) => void;
}

const getSessionId = (): string => {
  let sId = sessionStorage.getItem('omq_session_id');
  if (!sId) {
    sId = 'session_' + Math.random().toString(36).substring(2, 12);
    sessionStorage.setItem('omq_session_id', sId);
  }
  return sId;
};

export const QuestionCard: React.FC<QuestionCardProps> = ({
  question: questionProp,
  onBookmarkClick,
  isSavedInAnyFolder = false,
  showViewDetails = true,
  onDelete,
  onUpdated,
}) => {
  const { mode } = useAppTheme();
  const isDark = mode === 'dark';
  const { user, isAdmin, attemptedQuestionIds, markQuestionAttempted } = useAuth();
  const location = useLocation();

  const [question, setQuestion] = useState<Question>(questionProp);
  useEffect(() => {
    setQuestion(questionProp);
  }, [questionProp]);

  const [selectedAlternativeId, setSelectedAlternativeId] = useState<number | null>(null);
  const [discardedAlternativeKeys, setDiscardedAlternativeKeys] = useState<Set<number | string>>(() => {
    try {
      const saved = localStorage.getItem(`omq_discarded_q_${question.id}`);
      if (saved) {
        const parsed = JSON.parse(saved);
        if (Array.isArray(parsed)) return new Set(parsed);
      }
    } catch {}
    return new Set();
  });
  const [isAnswered, setIsAnswered] = useState<boolean>(false);
  const [localBookmarked, setLocalBookmarked] = useState<boolean>(false);
  const [hasAttemptedBefore, setHasAttemptedBefore] = useState<boolean>(false);
  const { notifyPrimary } = useNotification();
  const [isTextualDrawerOpen, setIsTextualDrawerOpen] = useState<boolean>(false);
  const [activeTextualRefIndex, setActiveTextualRefIndex] = useState<number>(0);

  const isDiscursive = question.questionType === 'DISCURSIVE';
  const linkedReferences = getQuestionTextualReferences(question);
  const activeReference = linkedReferences[activeTextualRefIndex] || linkedReferences[0];

  // Redefine seleção e carrega alternativas descartadas quando o ID da questão mudar
  useEffect(() => {
    setSelectedAlternativeId(null);
    setIsAnswered(false);
    try {
      const saved = localStorage.getItem(`omq_discarded_q_${question.id}`);
      if (saved) {
        const parsed = JSON.parse(saved);
        if (Array.isArray(parsed)) {
          setDiscardedAlternativeKeys(new Set(parsed));
          return;
        }
      }
    } catch {}
    setDiscardedAlternativeKeys(new Set());
  }, [question.id]);

  // Privacy and Moderation
  const [isPublicState, setIsPublicState] = useState<boolean>(
    question.isPublic !== undefined ? question.isPublic : true
  );
  const [editModalOpen, setEditModalOpen] = useState<boolean>(false);
  const [deleteDialogOpen, setDeleteDialogOpen] = useState<boolean>(false);
  const [isDeleting, setIsDeleting] = useState<boolean>(false);

  const isOwner = Boolean(user?.id && question.createdByUser?.id && user.id === question.createdByUser.id);
  const canEdit = isOwner || isAdmin;
  const canDelete = isOwner || isAdmin;

  const handleToggleVisibility = async () => {
    try {
      const res = await toggleQuestionVisibility(question.id);
      setIsPublicState(Boolean(res.isPublic));
      if (onUpdated) onUpdated();
    } catch (err) {
      console.error('Erro ao alternar visibilidade da questão:', err);
    }
  };

  const handleConfirmDelete = async () => {
    setIsDeleting(true);
    try {
      await deleteQuestion(question.id);
      setDeleteDialogOpen(false);
      if (onDelete) onDelete(question.id);
    } catch (err) {
      console.error('Erro ao excluir questão:', err);
    } finally {
      setIsDeleting(false);
    }
  };

  const isAttemptedByCurrentUser = attemptedQuestionIds.has(question.id);

  const handleShare = () => {
    const questionUrl = `${window.location.origin}/questoes/${question.id}`;
    navigator.clipboard.writeText(questionUrl);
    notifyPrimary('Link da questão copiado para a área de transferência!');
  };

  // Dynamic statistics state
  const [difficultyLevel, setDifficultyLevel] = useState<DifficultyLevel>(
    question.difficultyLevel || 'SEM_DADOS'
  );
  const [accuracyPercentage, setAccuracyPercentage] = useState<number>(
    question.accuracyPercentage || 0
  );
  const [totalAttempts, setTotalAttempts] = useState<number>(question.totalAttempts || 0);

  useEffect(() => {
    setDifficultyLevel(question.difficultyLevel || 'SEM_DADOS');
    setAccuracyPercentage(question.accuracyPercentage || 0);
    setTotalAttempts(question.totalAttempts || 0);
    setIsPublicState(question.isPublic !== undefined ? question.isPublic : true);
  }, [
    question.difficultyLevel,
    question.accuracyPercentage,
    question.totalAttempts,
    question.isPublic,
  ]);

  const isBookmarked = isSavedInAnyFolder || localBookmarked;

  // Determina se a questão foi anulada (todas as alternativas corretas)
  const isAnnulled = Boolean(
    question.alternatives &&
      question.alternatives.length > 0 &&
      question.alternatives.every((a) => a.isCorrect)
  );

  // Determina se a alternativa selecionada está correta
  const isCorrectAnswer = Boolean(
    isAnnulled ||
      (selectedAlternativeId &&
        (question.correctAlternativeId === selectedAlternativeId ||
          question.alternatives.find((a) => a.id === selectedAlternativeId)?.isCorrect))
  );

  const handleSelect = (id?: number, altKey?: number | string) => {
    if (isAnswered || id === undefined) return;
    if (altKey !== undefined && discardedAlternativeKeys.has(altKey)) return;
    setSelectedAlternativeId((prev) => (prev === id ? null : id));
  };

  const handleToggleDiscard = (altKey: number | string, e?: React.MouseEvent) => {
    if (e) {
      e.preventDefault();
      e.stopPropagation();
    }
    if (isAnswered) return;

    setDiscardedAlternativeKeys((prev) => {
      const next = new Set(prev);
      if (next.has(altKey)) {
        next.delete(altKey);
      } else {
        next.add(altKey);
        // Se a alternativa descartada for a atualmente selecionada, desmarque-a
        const targetAlt = (question.alternatives || []).find(
          (a) => (a.id !== undefined ? a.id : a.identifier) === altKey
        );
        if (targetAlt && targetAlt.id === selectedAlternativeId) {
          setSelectedAlternativeId(null);
        }
      }
      try {
        if (next.size > 0) {
          localStorage.setItem(`omq_discarded_q_${question.id}`, JSON.stringify(Array.from(next)));
        } else {
          localStorage.removeItem(`omq_discarded_q_${question.id}`);
        }
      } catch {}
      return next;
    });
  };

  const handleVerify = async () => {
    if (selectedAlternativeId === null) return;
    setIsAnswered(true);

    try {
      const response = await submitQuestionAttempt(question.id, {
        selectedAlternativeId,
        isFirstAttempt: !hasAttemptedBefore,
        sessionId: getSessionId(),
      });
      setHasAttemptedBefore(true);
      markQuestionAttempted(question.id);
      if (response.difficultyLevel) {
        setDifficultyLevel(response.difficultyLevel);
      }
      if (response.accuracyPercentage !== undefined) {
        setAccuracyPercentage(response.accuracyPercentage);
      }
      if (response.totalAttempts !== undefined) {
        setTotalAttempts(response.totalAttempts);
      }
    } catch (err) {
      console.warn('Erro ao registrar tentativa da questão:', err);
    }
  };

  const handleReset = () => {
    setSelectedAlternativeId(null);
    setDiscardedAlternativeKeys(new Set());
    setIsAnswered(false);
    try {
      localStorage.removeItem(`omq_discarded_q_${question.id}`);
    } catch {}
  };

  const renderDifficultyBadge = (diff: DifficultyLevel) => {
    switch (diff) {
      case 'FACIL':
        return (
          <Chip
            size="small"
            label="Fácil (≥ 80%)"
            sx={{
              backgroundColor: isDark ? 'rgba(75, 241, 81, 0.15)' : 'rgba(75, 241, 81, 0.2)',
              color: PALETTE_COLORS.success,
              fontWeight: 700,
              border: `1px solid ${PALETTE_COLORS.success}`,
            }}
          />
        );
      case 'MEDIA':
        return (
          <Chip
            size="small"
            label="Média (50% - 79%)"
            sx={{
              backgroundColor: isDark ? 'rgba(243, 255, 61, 0.15)' : 'rgba(243, 255, 61, 0.25)',
              color: isDark ? PALETTE_COLORS.warning : '#7a7000',
              fontWeight: 700,
              border: `1px solid ${PALETTE_COLORS.warning}`,
            }}
          />
        );
      case 'DIFICIL':
        return (
          <Chip
            size="small"
            label="Difícil (< 50%)"
            sx={{
              backgroundColor: isDark ? 'rgba(250, 66, 75, 0.15)' : 'rgba(250, 66, 75, 0.2)',
              color: PALETTE_COLORS.danger,
              fontWeight: 700,
              border: `1px solid ${PALETTE_COLORS.danger}`,
            }}
          />
        );
      default:
        return (
          <Chip
            size="small"
            label="Sem dados"
            sx={{
              backgroundColor: isDark ? 'rgba(255, 255, 255, 0.05)' : 'rgba(0, 0, 0, 0.05)',
              color: 'text.secondary',
              fontWeight: 500,
              border: '1px solid',
              borderColor: 'divider',
            }}
          />
        );
    }
  };

  return (
    <Paper
      elevation={4}
      sx={{
        p: { xs: 2.5, md: 3.5 },
        mb: 3,
        transition: 'all 0.2s ease-in-out',
        position: 'relative',
        borderRadius: 1,
      }}
    >
      {/* Header: Identifier and Metadata Chips */}
      <Box
        sx={{
          display: 'flex',
          flexWrap: 'wrap',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: 1.5,
          mb: 2,
        }}
      >
        <Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap" sx={{ gap: 0.8 }}>
          {/* Question Identifier Badge */}
          <Chip
            label={`Questão ${question.identifier}`}
            sx={{
              backgroundColor: PALETTE_COLORS.primary,
              color: '#1a1e24',
              fontWeight: 700,
              fontSize: '0.85rem',
              height: 28,
            }}
          />

          {isAnnulled && (
            <Chip
              label="Anulada"
              size="small"
              sx={{
                backgroundColor: isDark ? 'rgba(255, 152, 0, 0.15)' : 'rgba(255, 152, 0, 0.2)',
                color: isDark ? PALETTE_COLORS.warning : '#b26a00',
                fontWeight: 700,
                border: `1px solid ${PALETTE_COLORS.warning}`,
              }}
            />
          )}

          {isAttemptedByCurrentUser && (
            <Chip
              label="Já respondida"
              size="small"
              icon={<CheckCircleOutlineIcon style={{ color: PALETTE_COLORS.success }} />}
              sx={{
                backgroundColor: isDark ? 'rgba(75, 241, 81, 0.15)' : 'rgba(75, 241, 81, 0.2)',
                color: PALETTE_COLORS.success,
                fontWeight: 700,
                border: `1px solid ${PALETTE_COLORS.success}`,
              }}
            />
          )}

          {renderDifficultyBadge(difficultyLevel)}

          {question.originName && (
            <Chip
              label={question.originName}
              variant="outlined"
              size="small"
              sx={{
                borderColor: PALETTE_COLORS.secondary,
                color: PALETTE_COLORS.secondary,
                fontWeight: 600,
              }}
            />
          )}

          {question.year && (
            <Chip
              label={question.year}
              variant="outlined"
              size="small"
              sx={{ borderColor: 'divider', color: 'text.secondary' }}
            />
          )}

          {question.areaName && (
            <Chip
              label={question.areaName}
              size="small"
              sx={{
                backgroundColor: isDark ? 'rgba(90, 166, 226, 0.15)' : 'rgba(90, 166, 226, 0.1)',
                color: PALETTE_COLORS.secondary,
                fontWeight: 500,
              }}
            />
          )}

          {question.testName && (
            <Chip
              label={question.testName}
              size="small"
              sx={{
                backgroundColor: isDark ? 'rgba(255, 255, 255, 0.05)' : 'rgba(0, 0, 0, 0.04)',
                color: 'text.secondary',
              }}
            />
          )}

          {question.createdByUser && (
            <Chip
              size="small"
              icon={<PersonOutlineIcon fontSize="small" />}
              label={`Adicionado por ${question.createdByUser.name}`}
              component={Link}
              to={`/perfil/${question.createdByUser.id}`}
              clickable
              sx={{
                backgroundColor: isDark ? 'rgba(90, 166, 226, 0.12)' : 'rgba(90, 166, 226, 0.15)',
                color: PALETTE_COLORS.secondary,
                fontWeight: 600,
                border: '1px solid',
                borderColor: isDark ? 'rgba(90, 166, 226, 0.3)' : 'rgba(90, 166, 226, 0.4)',
                '&:hover': {
                  backgroundColor: isDark ? 'rgba(90, 166, 226, 0.25)' : 'rgba(90, 166, 226, 0.3)',
                  textDecoration: 'none',
                },
              }}
            />
          )}

          {isDiscursive && (
            <Chip
              size="small"
              label="Discursiva"
              color="secondary"
              sx={{ fontWeight: 700 }}
            />
          )}

          {isPublicState !== undefined && (
            <Tooltip title={canEdit ? "Clique para alternar visibilidade (Pública/Privada)" : (isPublicState ? "Questão pública" : "Questão privada")}>
              <Chip
                size="small"
                icon={isPublicState ? <PublicIcon fontSize="inherit" /> : <LockOutlinedIcon fontSize="inherit" />}
                label={isPublicState ? 'Pública' : 'Privada'}
                onClick={canEdit ? handleToggleVisibility : undefined}
                clickable={canEdit}
                sx={{
                  backgroundColor: isPublicState
                    ? (isDark ? 'rgba(75, 241, 81, 0.12)' : 'rgba(75, 241, 81, 0.15)')
                    : (isDark ? 'rgba(250, 66, 75, 0.12)' : 'rgba(250, 66, 75, 0.15)'),
                  color: isPublicState ? PALETTE_COLORS.success : PALETTE_COLORS.danger,
                  border: '1px solid',
                  borderColor: isPublicState ? PALETTE_COLORS.success : PALETTE_COLORS.danger,
                  fontWeight: 700,
                  cursor: canEdit ? 'pointer' : 'default',
                }}
              />
            </Tooltip>
          )}
        </Stack>

        {/* Actions: View Details, Bookmark and Share */}
        <Box sx={{ display: 'flex', gap: 0.5, alignItems: 'center' }}>
          {showViewDetails && (
            <Tooltip title="Visualizar questão em detalhes">
              <IconButton
                size="small"
                component={Link}
                to={`/questoes/${question.id}`}
                state={{
                  from: location.pathname + location.search,
                  fromTitle: location.pathname.startsWith('/provas')
                    ? 'Voltar para a Prova'
                    : location.pathname.startsWith('/pastas')
                    ? 'Voltar para a Pasta'
                    : location.pathname.startsWith('/perfil')
                    ? 'Voltar para o Perfil'
                    : location.pathname.startsWith('/bancas')
                    ? 'Voltar para Bancas'
                    : location.pathname.startsWith('/areas')
                    ? 'Voltar para Áreas'
                    : 'Voltar para Questões',
                }}
                sx={{
                  color: 'text.secondary',
                  '&:hover': {
                    color: PALETTE_COLORS.primary,
                    backgroundColor: isDark ? 'rgba(255, 230, 0, 0.08)' : 'rgba(255, 230, 0, 0.15)',
                  },
                }}
              >
                <VisibilityOutlinedIcon fontSize="small" />
              </IconButton>
            </Tooltip>
          )}

          {canEdit && (
            <Tooltip title="Editar questão">
              <IconButton
                size="small"
                onClick={() => setEditModalOpen(true)}
                sx={{
                  color: 'text.secondary',
                  '&:hover': { color: PALETTE_COLORS.primary },
                }}
              >
                <EditOutlinedIcon fontSize="small" />
              </IconButton>
            </Tooltip>
          )}

          {canDelete && (
            <Tooltip title={isAdmin && !isOwner ? "Moderar / Excluir questão pública (Admin)" : "Excluir questão"}>
              <IconButton
                size="small"
                onClick={() => setDeleteDialogOpen(true)}
                sx={{
                  color: 'text.secondary',
                  '&:hover': { color: PALETTE_COLORS.danger },
                }}
              >
                <DeleteOutlineIcon fontSize="small" />
              </IconButton>
            </Tooltip>
          )}

          <Tooltip title={isBookmarked ? 'Gerenciar pastas salvas' : 'Salvar em uma pasta'}>
            <IconButton
              size="small"
              onClick={() => {
                if (onBookmarkClick) {
                  onBookmarkClick(question);
                } else {
                  setLocalBookmarked(!localBookmarked);
                }
              }}
              sx={{
                '&:hover': { color: PALETTE_COLORS.primary },
              }}
            >
              {isBookmarked ? (
                <BookmarkIcon fontSize="small" sx={{ color: PALETTE_COLORS.primary }} />
              ) : (
                <BookmarkBorderIcon fontSize="small" sx={{ color: 'text.secondary' }} />
              )}
            </IconButton>
          </Tooltip>

          <Tooltip title="Compartilhar questão (copiar link)">
            <IconButton
              size="small"
              onClick={handleShare}
              sx={{
                color: 'text.secondary',
                '&:hover': { color: PALETTE_COLORS.secondary },
              }}
            >
              <ShareOutlinedIcon fontSize="small" />
            </IconButton>
          </Tooltip>
        </Box>
      </Box>

      {/* Metrics Bar */}
      {totalAttempts > 0 && (
        <Box
          sx={{
            display: 'flex',
            alignItems: 'center',
            gap: 1.5,
            mb: 2,
            p: 1,
            px: 1.5,
            borderRadius: 1,
            backgroundColor: isDark ? 'rgba(255, 255, 255, 0.03)' : 'rgba(0, 0, 0, 0.02)',
          }}
        >
          <TrendingUpIcon fontSize="small" sx={{ color: PALETTE_COLORS.primary }} />
          <Typography variant="caption" sx={{ color: 'text.secondary', fontWeight: 600 }}>
            {accuracyPercentage.toFixed(0)}% de acerto na 1ª tentativa ({totalAttempts} {totalAttempts === 1 ? 'tentativa' : 'tentativas'})
          </Typography>
        </Box>
      )}

      {/* Textual References (Textos de Apoio) */}
      {linkedReferences.length > 0 && (
        <>
          <Stack spacing={1} sx={{ mb: 2.5 }}>
            {linkedReferences.map((refItem, refIdx) => (
              <Box
                key={refItem.id ?? refIdx}
                onClick={() => {
                  setActiveTextualRefIndex(refIdx);
                  setIsTextualDrawerOpen(true);
                }}
                sx={{
                  p: 1.25,
                  px: 2,
                  border: `1px solid ${isDark ? 'rgba(217, 183, 99, 0.3)' : 'rgba(217, 183, 99, 0.4)'}`,
                  borderRadius: '6px',
                  backgroundColor: isDark ? 'rgba(217, 183, 99, 0.08)' : 'rgba(217, 183, 99, 0.1)',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  cursor: 'pointer',
                  flexWrap: 'wrap',
                  gap: 1.5,
                  transition: 'all 0.2s ease',
                  '&:hover': {
                    backgroundColor: isDark ? 'rgba(217, 183, 99, 0.15)' : 'rgba(217, 183, 99, 0.18)',
                    borderColor: PALETTE_COLORS.primary,
                  },
                }}
              >
                <Box
                  sx={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 1,
                    flexGrow: 1,
                  }}
                >
                  <MenuBookIcon sx={{ color: PALETTE_COLORS.primary, fontSize: '1.2rem' }} />
                  <Typography variant="subtitle2" sx={{ fontWeight: 700, color: 'text.primary' }}>
                    Texto de Apoio: {refItem.title || refItem.subtitle || `Referência Textual ${refIdx + 1}`}
                  </Typography>
                </Box>

                <Button
                  size="small"
                  variant="contained"
                  startIcon={<BorderColorIcon sx={{ fontSize: '0.9rem' }} />}
                  onClick={(e) => {
                    e.stopPropagation();
                    setActiveTextualRefIndex(refIdx);
                    setIsTextualDrawerOpen(true);
                  }}
                  sx={{
                    backgroundColor: PALETTE_COLORS.primary,
                    color: '#1a1e24',
                    fontWeight: 700,
                    textTransform: 'none',
                    fontSize: '0.8rem',
                    borderRadius: '6px',
                    py: 0.4,
                    px: 1.8,
                    '&:hover': {
                      backgroundColor: isDark ? '#ffd700' : '#d4af37',
                    },
                  }}
                >
                  Abrir Texto
                </Button>
              </Box>
            ))}
          </Stack>

          {activeReference && (
            <TextualReferenceDrawer
              open={isTextualDrawerOpen}
              onClose={() => setIsTextualDrawerOpen(false)}
              reference={activeReference}
              references={linkedReferences}
              onSelectReference={(ref) => {
                const idx = linkedReferences.findIndex((item) =>
                  item.id !== undefined && ref.id !== undefined ? item.id === ref.id : item === ref
                );
                if (idx >= 0) {
                  setActiveTextualRefIndex(idx);
                }
              }}
              questionIdentifier={question.identifier}
            />
          )}
        </>
      )}

      {/* Question Statement (Enunciado) */}
      <FormattedText
        text={question.enunciado}
        hideInlineImages={Boolean(question.images && question.images.length > 0)}
        sx={{
          fontSize: '1.05rem',
          lineHeight: 1.7,
          color: 'text.primary',
          mb: 2.5,
          fontWeight: 400,
        }}
      />

      {/* Question Images (Diagrams, figures, charts) */}
      {question.images && question.images.length > 0 && (
        <Box
          sx={{
            mb: 3,
            display: 'flex',
            flexDirection: 'column',
            gap: 2,
            alignItems: 'center',
          }}
        >
          {question.images.map((imgUrl, imgIdx) => (
            <ZoomableImage
              key={imgIdx}
              src={imgUrl}
              alt={`Imagem ${imgIdx + 1} da Questão ${question.identifier}`}
            />
          ))}
        </Box>
      )}

      {/* Question Hint (AI Guide) */}
      <QuestionHintSection questionId={question.id} />

      <Divider sx={{ mb: 2.5 }} />

      {isDiscursive ? (
        <DiscursiveAnswerSection
          questionId={question.id}
          sessionId={getSessionId()}
          onGraded={() => markQuestionAttempted(question.id)}
        />
      ) : (
      <>
      {/* Alternatives List */}
      <Stack spacing={1.5} sx={{ mb: 3 }}>
        {question.alternatives.map((alt) => {
          const altKey = alt.id !== undefined ? alt.id : alt.identifier;
          const isDiscarded = discardedAlternativeKeys.has(altKey);
          const isSelected = selectedAlternativeId === alt.id;
          const isCorrect = Boolean(alt.isCorrect);

          // Cores condicionais pós-resposta (sem gradientes)
          let borderColor = 'divider';
          let backgroundColor = 'transparent';
          let letterBg = isDark ? 'rgba(255, 255, 255, 0.06)' : 'rgba(0, 0, 0, 0.05)';
          let letterColor = 'text.primary';

          if (!isAnswered) {
            if (isDiscarded) {
              borderColor = 'divider';
              backgroundColor = isDark ? 'rgba(255, 255, 255, 0.015)' : 'rgba(0, 0, 0, 0.02)';
              letterBg = isDark ? 'rgba(255, 255, 255, 0.03)' : 'rgba(0, 0, 0, 0.04)';
              letterColor = 'text.disabled';
            } else if (isSelected) {
              borderColor = PALETTE_COLORS.primary;
              backgroundColor = isDark ? 'rgba(217, 183, 99, 0.1)' : 'rgba(217, 183, 99, 0.12)';
              letterBg = PALETTE_COLORS.primary;
              letterColor = '#1a1e24';
            }
          } else {
            if (isCorrect) {
              borderColor = PALETTE_COLORS.success;
              backgroundColor = isDark ? 'rgba(75, 241, 81, 0.12)' : 'rgba(75, 241, 81, 0.15)';
              letterBg = PALETTE_COLORS.success;
              letterColor = '#0f2910';
            } else if (isSelected && !isCorrect) {
              borderColor = PALETTE_COLORS.danger;
              backgroundColor = isDark ? 'rgba(250, 66, 75, 0.12)' : 'rgba(250, 66, 75, 0.15)';
              letterBg = PALETTE_COLORS.danger;
              letterColor = '#ffffff';
            }
          }

          return (
            <Box
              key={alt.id ?? alt.identifier}
              onClick={() => handleSelect(alt.id, altKey)}
              onContextMenu={(e) => handleToggleDiscard(altKey, e)}
              sx={{
                display: 'flex',
                alignItems: 'center',
                p: 1.5,
                px: 2,
                borderRadius: 1,
                border: '1.5px solid',
                borderStyle: isDiscarded && !isAnswered ? 'dashed' : 'solid',
                borderColor,
                backgroundColor,
                cursor: isAnswered ? 'default' : isDiscarded ? 'not-allowed' : 'pointer',
                opacity: isDiscarded && !isAnswered ? 0.45 : 1,
                transition: 'all 0.15s ease-in-out',
                position: 'relative',
                userSelect: 'text',
                '&:hover': {
                  borderColor: isAnswered
                    ? borderColor
                    : isDiscarded
                    ? 'divider'
                    : PALETTE_COLORS.primary,
                  backgroundColor: isAnswered
                    ? backgroundColor
                    : isDiscarded
                    ? isDark
                      ? 'rgba(255, 255, 255, 0.025)'
                      : 'rgba(0, 0, 0, 0.03)'
                    : isDark
                    ? 'rgba(255, 255, 255, 0.03)'
                    : 'rgba(0, 0, 0, 0.02)',
                  '& .discard-action-btn': {
                    opacity: 1,
                  },
                },
              }}
            >
              <Radio
                checked={isSelected && !isDiscarded}
                disabled={isAnswered || isDiscarded}
                size="small"
                onClick={(e) => {
                  e.stopPropagation();
                  handleSelect(alt.id, altKey);
                }}
                sx={{
                  mr: 1,
                  p: 0.5,
                  color: isAnswered && isCorrect ? PALETTE_COLORS.success : undefined,
                  '&.Mui-checked': {
                    color: isAnswered
                      ? isCorrect
                        ? PALETTE_COLORS.success
                        : PALETTE_COLORS.danger
                      : PALETTE_COLORS.primary,
                  },
                }}
              />

              <Box
                sx={{
                  width: 28,
                  height: 28,
                  borderRadius: 1,
                  backgroundColor: letterBg,
                  color: letterColor,
                  fontWeight: 700,
                  fontSize: '0.85rem',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  mr: 2,
                  flexShrink: 0,
                  textDecoration: isDiscarded && !isAnswered ? 'line-through' : 'none',
                  transition: 'all 0.15s ease',
                }}
              >
                {alt.identifier}
              </Box>

              {alt.text && alt.text.match(/^!\[.*?\]\((data:image\/[^)]+)\)$/) ? (
                <Box
                  sx={{
                    flexGrow: 1,
                    my: 0.5,
                    maxWidth: '100%',
                    filter: isDiscarded && !isAnswered ? 'grayscale(80%)' : 'none',
                    position: 'relative',
                  }}
                >
                  <ZoomableImage
                    src={alt.text.match(/^!\[.*?\]\((data:image\/[^)]+)\)$/)![1]}
                    alt={`Figura da Alternativa ${alt.identifier}`}
                    maxHeight={260}
                  />
                  {isDiscarded && !isAnswered && (
                    <Box
                      sx={{
                        position: 'absolute',
                        top: '50%',
                        left: 0,
                        right: 0,
                        height: '2px',
                        backgroundColor: 'text.secondary',
                        transform: 'translateY(-50%)',
                        pointerEvents: 'none',
                      }}
                    />
                  )}
                </Box>
              ) : (
                <Box
                  sx={{
                    flexGrow: 1,
                    minWidth: 0,
                    textDecoration: isDiscarded && !isAnswered ? 'line-through' : 'none',
                  }}
                >
                  <FormattedText
                    text={alt.text}
                    inline
                    renderInlineImages
                    fontSize="0.95rem"
                    lineHeight={1.5}
                    color={isDiscarded && !isAnswered ? 'text.secondary' : 'text.primary'}
                    sx={{
                      textDecoration: isDiscarded && !isAnswered ? 'line-through' : 'none',
                    }}
                  />
                </Box>
              )}

              {/* Botão de Descartar / Restaurar Alternativa */}
              {!isAnswered && (
                <Tooltip
                  title={
                    isDiscarded
                      ? 'Restaurar alternativa (Botão direito)'
                      : 'Descartar alternativa (Botão direito)'
                  }
                  arrow
                  placement="top"
                >
                  <IconButton
                    size="small"
                    className="discard-action-btn"
                    onClick={(e) => handleToggleDiscard(altKey, e)}
                    aria-label={
                      isDiscarded
                        ? `Restaurar alternativa ${alt.identifier}`
                        : `Descartar alternativa ${alt.identifier}`
                    }
                    sx={{
                      ml: 1,
                      p: 0.6,
                      color: isDiscarded ? PALETTE_COLORS.primary : 'text.secondary',
                      opacity: isDiscarded ? 0.9 : 0.35,
                      backgroundColor: isDiscarded
                        ? isDark
                          ? 'rgba(217, 183, 99, 0.15)'
                          : 'rgba(217, 183, 99, 0.12)'
                        : 'transparent',
                      transition: 'all 0.15s ease-in-out',
                      '&:hover': {
                        opacity: 1,
                        color: isDiscarded ? PALETTE_COLORS.primary : PALETTE_COLORS.danger,
                        backgroundColor: isDiscarded
                          ? isDark
                            ? 'rgba(217, 183, 99, 0.25)'
                            : 'rgba(217, 183, 99, 0.2)'
                          : isDark
                          ? 'rgba(250, 66, 75, 0.12)'
                          : 'rgba(250, 66, 75, 0.08)',
                      },
                    }}
                  >
                    {isDiscarded ? (
                      <UndoIcon sx={{ fontSize: '1.1rem' }} />
                    ) : (
                      <FormatStrikethroughIcon sx={{ fontSize: '1.1rem' }} />
                    )}
                  </IconButton>
                </Tooltip>
              )}

              {isAnswered && isCorrect && (
                <CheckCircleOutlineIcon sx={{ color: PALETTE_COLORS.success, ml: 1 }} />
              )}
              {isAnswered && isSelected && !isCorrect && (
                <HighlightOffIcon sx={{ color: PALETTE_COLORS.danger, ml: 1 }} />
              )}
            </Box>
          );
        })}
      </Stack>

      {/* Answer feedback banner */}
      {isAnswered && (
        <Alert
          severity={isAnnulled ? 'warning' : isCorrectAnswer ? 'success' : 'error'}
          icon={isAnnulled ? <CheckCircleOutlineIcon sx={{ color: PALETTE_COLORS.warning }} /> : isCorrectAnswer ? <CheckCircleOutlineIcon /> : <HighlightOffIcon />}
          sx={{
            mb: 2.5,
            borderRadius: 1,
            border: '1px solid',
            borderColor: isAnnulled ? PALETTE_COLORS.warning : isCorrectAnswer ? PALETTE_COLORS.success : PALETTE_COLORS.danger,
            backgroundColor: isDark
              ? isAnnulled
                ? 'rgba(255, 152, 0, 0.1)'
                : isCorrectAnswer
                ? 'rgba(75, 241, 81, 0.1)'
                : 'rgba(250, 66, 75, 0.1)'
              : undefined,
          }}
        >
          {isAnnulled ? (
            <Typography variant="body2" sx={{ fontWeight: 600 }}>
              <strong>Questão Anulada:</strong> Esta questão foi anulada pela banca examinadora. Todos os candidatos pontuam independentemente da alternativa assinalada (+1 acerto).
            </Typography>
          ) : isCorrectAnswer ? (
            <Typography variant="body2" sx={{ fontWeight: 600 }}>
              Parabéns! Você acertou a questão. A alternativa {question.correctAlternativeIdentifier || question.alternatives.find((a) => a.isCorrect)?.identifier} é a correta.
            </Typography>
          ) : (
            <Typography variant="body2" sx={{ fontWeight: 600 }}>
              Resposta incorreta. A alternativa correta é a letra {question.correctAlternativeIdentifier || question.alternatives.find((a) => a.isCorrect)?.identifier}.
            </Typography>
          )}
        </Alert>
      )}

      {isAnswered && !isCorrectAnswer && !isAnnulled && (
        <MistakeReviewPanel
          questionId={question.id}
          selectedAlternativeId={selectedAlternativeId}
        />
      )}

      {/* Footer Actions */}
      <Box sx={{ display: 'flex', justifyContent: 'flex-end', gap: 1.5 }}>
        {isAnswered ? (
          <Button
            variant="outlined"
            startIcon={<RestartAltIcon />}
            onClick={handleReset}
            sx={{ borderColor: 'divider', color: 'text.secondary' }}
          >
            Refazer Questão
          </Button>
        ) : (
          <Button
            variant="contained"
            color="primary"
            disabled={selectedAlternativeId === null}
            onClick={handleVerify}
            sx={{
              px: 3,
              fontWeight: 700,
            }}
          >
            Responder
          </Button>
        )}
      </Box>
      </>
      )}

      {/* Modal de Edição */}
      <EditQuestionModal
        open={editModalOpen}
        question={question}
        onClose={() => setEditModalOpen(false)}
        onUpdated={(updatedQuestion) => {
          if (updatedQuestion) {
            setQuestion(updatedQuestion);
          }
          if (onUpdated) onUpdated(updatedQuestion);
        }}
      />

      {/* Confirmação de Exclusão */}
      <Dialog
        open={deleteDialogOpen}
        onClose={() => !isDeleting && setDeleteDialogOpen(false)}
      >
        <DialogTitle sx={{ fontWeight: 700 }}>
          {isAdmin && !isOwner ? 'Moderação: Excluir Questão' : 'Excluir Questão'}
        </DialogTitle>
        <DialogContent>
          <DialogContentText>
            {isAdmin && !isOwner
              ? 'Como Administrador, você está prestes a remover esta questão criada por outro usuário. Deseja continuar?'
              : 'Tem certeza que deseja excluir esta questão? Esta ação não pode ser desfeita.'}
          </DialogContentText>
        </DialogContent>
        <DialogActions sx={{ p: 2 }}>
          <Button
            onClick={() => setDeleteDialogOpen(false)}
            disabled={isDeleting}
            sx={{ color: 'text.secondary' }}
          >
            Cancelar
          </Button>
          <Button
            variant="contained"
            color="error"
            onClick={handleConfirmDelete}
            disabled={isDeleting}
            sx={{ fontWeight: 700 }}
          >
            {isDeleting ? 'Excluindo...' : 'Excluir Questão'}
          </Button>
        </DialogActions>
      </Dialog>
    </Paper>
  );
};
