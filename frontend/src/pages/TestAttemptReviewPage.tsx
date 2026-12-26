import React, { useEffect, useState } from 'react';
import {
  Box,
  Typography,
  Paper,
  Button,
  Chip,
  Stack,
  Alert,
  ToggleButton,
  ToggleButtonGroup,
} from '@mui/material';
import { DetailPageSkeleton } from '../components/skeletons';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import CheckCircleOutlineIcon from '@mui/icons-material/CheckCircleOutline';
import HighlightOffIcon from '@mui/icons-material/HighlightOff';
import MenuBookIcon from '@mui/icons-material/MenuBook';
import EmojiEventsIcon from '@mui/icons-material/EmojiEvents';
import ShareIcon from '@mui/icons-material/Share';
import RestartAltIcon from '@mui/icons-material/RestartAlt';
import { useParams, useNavigate } from 'react-router-dom';
import { TestAttemptDetail, TestEvaluation, TextualReference } from '../types';
import { getTestAttemptDetail, getTestEvaluation } from '../services/api';
import { PALETTE_COLORS } from '../theme/theme';
import { useAppTheme } from '../theme/ThemeContext';
import { TextualReferenceDrawer } from '../components/questions/TextualReferenceDrawer';
import { MistakeReviewPanel } from '../components/questions/MistakeReviewPanel';
import { DiscursiveGradeCard } from '../components/questions/DiscursiveAnswerSection';
import { ShareResultsModal } from '../components/simulations/ShareResultsModal';
import { FormattedText } from '../components/common/FormattedText';
import { ZoomableImage } from '../components/common/ZoomableImage';
import { sortQuestionsByIdentifier, getQuestionTextualReferences } from '../utils/questionUtils';
import { isTrueFalseExam, computeAggregateErrorScore, computeExamScoreBreakdown } from '../utils/scoringUtils';

export const TestAttemptReviewPage: React.FC = () => {
  const { testId, attemptId } = useParams<{ testId: string; attemptId: string }>();
  const navigate = useNavigate();
  const { mode } = useAppTheme();
  const isDark = mode === 'dark';

  const [attempt, setAttempt] = useState<TestAttemptDetail | null>(null);
  const [evaluation, setEvaluation] = useState<TestEvaluation | null>(null);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);
  const [shareModalOpen, setShareModalOpen] = useState<boolean>(false);
  const [scoringMode, setScoringMode] = useState<'normal' | 'aggregate'>('normal');

  const [activeDrawerRef, setActiveDrawerRef] = useState<TextualReference | null>(null);
  const [activeDrawerRefs, setActiveDrawerRefs] = useState<TextualReference[]>([]);
  const [activeDrawerQuestionId, setActiveDrawerQuestionId] = useState<string | undefined>(undefined);

  useEffect(() => {
    if (attemptId && testId) {
      loadData(Number(testId), Number(attemptId));
    }
  }, [testId, attemptId]);

  const loadData = async (tId: number, aId: number) => {
    setLoading(true);
    setError(null);
    try {
      const [attemptData, evalData] = await Promise.all([
        getTestAttemptDetail(aId),
        getTestEvaluation(tId),
      ]);
      setAttempt(attemptData);
      setEvaluation({
        ...evalData,
        questions: sortQuestionsByIdentifier(evalData.questions || []),
      });
    } catch (err: any) {
      console.error('Erro ao carregar detalhes da tentativa:', err);
      setError('Não foi possível carregar os dados desta tentativa.');
    } finally {
      setLoading(false);
    }
  };

  if (loading) {
    return <DetailPageSkeleton />;
  }

  if (error || !attempt || !evaluation) {
    return (
      <Box sx={{ mb: 6 }}>
        <Alert severity="error" sx={{ mb: 3 }}>
          {error || 'Tentativa de simulado não encontrada.'}
        </Alert>
        <Button
          variant="outlined"
          startIcon={<ArrowBackIcon />}
          onClick={() => navigate(-1)}
          sx={{ fontWeight: 700 }}
        >
          Voltar
        </Button>
      </Box>
    );
  }

  const minutes = Math.floor((attempt.timeSpentSeconds || 0) / 60);
  const seconds = (attempt.timeSpentSeconds || 0) % 60;
  const timeFormatted = `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`;

  const formattedDate = attempt.createdAt
    ? new Date(attempt.createdAt).toLocaleDateString('pt-BR', {
        day: '2-digit',
        month: '2-digit',
        year: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
      })
    : '';

  return (
    <Box sx={{ mb: 8 }}>
      {/* Botão de Voltar */}
      <Button
        variant="text"
        startIcon={<ArrowBackIcon />}
        onClick={() => navigate(-1)}
        sx={{ mb: 3, fontWeight: 700, color: 'text.secondary' }}
      >
        Voltar para a Prova / Histórico
      </Button>

      {/* Scorecard Paper */}
      <Paper
        elevation={6}
        sx={{
          p: { xs: 3, md: 5 },
          mb: 4,
          borderRadius: 1,
          textAlign: 'center',
          border: '1.5px solid',
          borderColor: attempt.scorePercentage >= 60 ? PALETTE_COLORS.success : PALETTE_COLORS.primary,
          background: isDark
            ? 'linear-gradient(180deg, rgba(217, 183, 99, 0.08) 0%, rgba(26, 30, 36, 0.95) 100%)'
            : 'linear-gradient(180deg, rgba(217, 183, 99, 0.12) 0%, #ffffff 100%)',
        }}
      >
        <Box
          sx={{
            width: 64,
            height: 64,
            borderRadius: '50%',
            backgroundColor: PALETTE_COLORS.primary,
            color: '#1a1e24',
            display: 'inline-flex',
            alignItems: 'center',
            justifyContent: 'center',
            mb: 2,
          }}
        >
          <EmojiEventsIcon sx={{ fontSize: 36 }} />
        </Box>

        <Typography variant="h4" sx={{ fontWeight: 800, mb: 1 }}>
          Revisão de Simulado Realizado
        </Typography>
        <Typography variant="body1" sx={{ color: 'text.secondary', mb: isTrueFalseExam(evaluation.questions) ? 2.5 : 4 }}>
          {attempt.testName} {attempt.testYear ? `(${attempt.testYear})` : ''} • Realizado em {formattedDate}
        </Typography>

        {(() => {
          const trueFalseExam = isTrueFalseExam(evaluation.questions);
          const breakdown = computeExamScoreBreakdown(evaluation.questions, attempt.detailedResults);
          const hasDiscursive = breakdown.discursiveItems.length > 0;
          const singleDiscursive = breakdown.discursiveItems.length === 1 ? breakdown.discursiveItems[0] : null;
          const hasObjective = breakdown.objectiveTotal > 0;
          const aggregateScore = trueFalseExam
            ? computeAggregateErrorScore(evaluation.questions, attempt.detailedResults)
            : null;
          const isAggregateView = trueFalseExam && scoringMode === 'aggregate' && aggregateScore !== null;
          const displayPercentage = isAggregateView
            ? aggregateScore.netPercentage
            : hasDiscursive && hasObjective
              ? breakdown.objectivePercentage
              : attempt.scorePercentage;

          const getDiscursiveColor = (score: number | null, hasAnswer: boolean) => {
            if (!hasAnswer || score === null) return 'text.secondary';
            if (score >= 70) return PALETTE_COLORS.success;
            if (score >= 50) return PALETTE_COLORS.warning;
            return PALETTE_COLORS.danger;
          };

          const mainColCount = (hasObjective ? 2 : 0) + (singleDiscursive ? 1 : 0) + 1;

          return (
            <>
              {trueFalseExam && (
                <Box sx={{ mb: 3 }}>
                  <ToggleButtonGroup
                    value={scoringMode}
                    exclusive
                    size="small"
                    color="primary"
                    onChange={(_, val) => {
                      if (val) setScoringMode(val);
                    }}
                  >
                    <ToggleButton value="normal" sx={{ px: 2.5, fontWeight: 700 }}>
                      Pontuação Normal
                    </ToggleButton>
                    <ToggleButton value="aggregate" sx={{ px: 2.5, fontWeight: 700 }}>
                      Erros Agregados (-1 por erro)
                    </ToggleButton>
                  </ToggleButtonGroup>
                </Box>
              )}

              <Box
                sx={{
                  display: 'grid',
                  gridTemplateColumns: {
                    xs: '1fr 1fr',
                    sm: `repeat(${mainColCount}, 1fr)`,
                  },
                  gap: 2,
                  maxWidth: mainColCount >= 4 ? 820 : 680,
                  mx: 'auto',
                }}
              >
                {hasObjective && (
                  <Paper
                    elevation={0}
                    sx={{
                      p: 2.5,
                      borderRadius: 1,
                      border: '1px solid',
                      borderColor: 'divider',
                      backgroundColor: 'background.paper',
                    }}
                  >
                    <Typography variant="caption" sx={{ color: 'text.secondary', fontWeight: 700, display: 'block', mb: 0.5 }}>
                      {isAggregateView
                        ? 'APROVEITAMENTO LÍQUIDO'
                        : hasDiscursive
                          ? 'APROVEITAMENTO (OBJETIVAS)'
                          : 'APROVEITAMENTO'}
                    </Typography>
                    <Typography
                      variant="h4"
                      sx={{
                        fontWeight: 800,
                        color: displayPercentage >= 60 ? PALETTE_COLORS.success : PALETTE_COLORS.primary,
                      }}
                    >
                      {displayPercentage}%
                    </Typography>
                  </Paper>
                )}

                {hasObjective && (
                  <Paper
                    elevation={0}
                    sx={{
                      p: 2.5,
                      borderRadius: 1,
                      border: '1px solid',
                      borderColor: 'divider',
                      backgroundColor: 'background.paper',
                    }}
                  >
                    <Typography variant="caption" sx={{ color: 'text.secondary', fontWeight: 700, display: 'block', mb: 0.5 }}>
                      {isAggregateView
                        ? 'PONTUAÇÃO LÍQUIDA'
                        : hasDiscursive
                          ? 'ACERTOS (OBJETIVAS)'
                          : 'ACERTOS'}
                    </Typography>
                    <Typography
                      variant="h4"
                      sx={{
                        fontWeight: 800,
                        color: isAggregateView && aggregateScore.netPoints < 0 ? PALETTE_COLORS.danger : 'text.primary',
                      }}
                    >
                      {isAggregateView
                        ? `${aggregateScore.netPoints} / ${aggregateScore.totalObjective}`
                        : hasDiscursive
                          ? `${breakdown.objectiveCorrect} / ${breakdown.objectiveTotal}`
                          : `${attempt.correctAnswers} / ${attempt.totalQuestions}`}
                    </Typography>
                  </Paper>
                )}

                {singleDiscursive && (
                  <Paper
                    elevation={0}
                    sx={{
                      p: 2.5,
                      borderRadius: 1,
                      border: '1px solid',
                      borderColor: 'divider',
                      backgroundColor: 'background.paper',
                    }}
                  >
                    <Typography variant="caption" sx={{ color: 'text.secondary', fontWeight: 700, display: 'block', mb: 0.5 }}>
                      NOTA DISCURSIVA
                    </Typography>
                    <Typography
                      variant="h4"
                      sx={{
                        fontWeight: 800,
                        color: getDiscursiveColor(singleDiscursive.score, singleDiscursive.hasAnswer),
                      }}
                    >
                      {singleDiscursive.hasAnswer && singleDiscursive.score !== null
                        ? `${singleDiscursive.score} / 100`
                        : 'Sem resposta'}
                    </Typography>
                  </Paper>
                )}

                <Paper
                  elevation={0}
                  sx={{
                    p: 2.5,
                    borderRadius: 1,
                    border: '1px solid',
                    borderColor: 'divider',
                    backgroundColor: 'background.paper',
                    gridColumn: { xs: mainColCount % 2 === 1 ? 'span 2' : 'span 1', sm: 'span 1' },
                  }}
                >
                  <Typography variant="caption" sx={{ color: 'text.secondary', fontWeight: 700, display: 'block', mb: 0.5 }}>
                    TEMPO GASTO
                  </Typography>
                  <Typography variant="h4" sx={{ fontWeight: 800, color: 'text.primary' }}>
                    {timeFormatted}
                  </Typography>
                </Paper>
              </Box>

              {breakdown.discursiveItems.length > 1 && (
                <Box sx={{ mt: 2.5, maxWidth: 820, mx: 'auto' }}>
                  <Typography
                    variant="caption"
                    sx={{ color: 'text.secondary', fontWeight: 700, display: 'block', mb: 1, textTransform: 'uppercase' }}
                  >
                    Notas das Questões Discursivas
                  </Typography>
                  <Box
                    sx={{
                      display: 'grid',
                      gridTemplateColumns: { xs: '1fr 1fr', sm: 'repeat(auto-fit, minmax(170px, 1fr))' },
                      gap: 1.5,
                    }}
                  >
                    {breakdown.discursiveItems.map((dItem) => (
                      <Paper
                        key={dItem.questionId}
                        elevation={0}
                        sx={{
                          p: 2,
                          borderRadius: 1,
                          border: '1px solid',
                          borderColor: 'divider',
                          backgroundColor: 'background.paper',
                        }}
                      >
                        <Typography variant="caption" sx={{ color: 'text.secondary', fontWeight: 700, display: 'block', mb: 0.5 }}>
                          Questão {dItem.identifier}
                        </Typography>
                        <Typography
                          variant="h5"
                          sx={{
                            fontWeight: 800,
                            color: getDiscursiveColor(dItem.score, dItem.hasAnswer),
                          }}
                        >
                          {dItem.hasAnswer && dItem.score !== null ? `${dItem.score} / 100` : 'Sem resposta'}
                        </Typography>
                      </Paper>
                    ))}
                  </Box>
                </Box>
              )}

              {isAggregateView && (
                <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 2 }}>
                  Acertos (+{aggregateScore.correctCount}) · Erros (-{aggregateScore.wrongCount}) · Em branco ({aggregateScore.blankCount})
                </Typography>
              )}
            </>
          );
        })()}

        {/* Action Buttons in Scorecard */}
        <Stack direction="row" spacing={2} justifyContent="center" flexWrap="wrap" gap={1.5} sx={{ mt: 3 }}>
          <Button
            variant="outlined"
            startIcon={<ShareIcon />}
            onClick={() => setShareModalOpen(true)}
            sx={{
              px: 3,
              py: 1.2,
              fontWeight: 800,
              borderColor: PALETTE_COLORS.primary,
              color: PALETTE_COLORS.primary,
              borderRadius: 1,
              '&:hover': {
                borderColor: PALETTE_COLORS.primary,
                backgroundColor: 'rgba(217, 183, 99, 0.1)',
              },
            }}
          >
            Compartilhar Resultados (CSV)
          </Button>
          <Button
            variant="contained"
            startIcon={<RestartAltIcon />}
            onClick={() => navigate(`/provas/${testId}/avaliacao`)}
            sx={{
              px: 3,
              py: 1.2,
              fontWeight: 800,
              borderRadius: 1,
              backgroundColor: PALETTE_COLORS.primary,
              color: '#1a1e24',
              '&:hover': {
                backgroundColor: '#c4a251',
              },
            }}
          >
            Refazer Simulado
          </Button>
        </Stack>
      </Paper>

      {/* Detailed Question Review */}
      <Typography variant="h5" sx={{ fontWeight: 800, mb: 3 }}>
        Gabarito & Respostas do Simulado
      </Typography>

      {evaluation.questions.map((q, idx) => {
        const detail = attempt.detailedResults.find((d) => d.questionId === q.id);
        const userSelectedId = detail?.selectedAlternativeId;
        const selectedAlt = q.alternatives.find(
          (a) => (userSelectedId && a.id === userSelectedId) ||
                 (detail?.selectedAlternativeLetter && a.identifier.toUpperCase() === detail.selectedAlternativeLetter.toUpperCase())
        );
        const effectiveUserSelectedId = selectedAlt ? selectedAlt.id : userSelectedId;
        const hasDiscursiveAnswer = Boolean(detail?.discursiveAnswer?.trim());
        const hasUserSelection = Boolean(effectiveUserSelectedId || detail?.selectedAlternativeLetter || hasDiscursiveAnswer);

        const isAnnulled = Boolean(q.alternatives && q.alternatives.length > 0 && q.alternatives.every((a) => a.isCorrect));
        const fallbackCorrectAlt = q.alternatives.find((a) => a.isCorrect);
        const correctAltId = detail?.correctAlternativeId ?? fallbackCorrectAlt?.id;
        const isCorrect = isAnnulled || (detail?.isCorrect !== undefined
          ? detail.isCorrect
          : Boolean(effectiveUserSelectedId && correctAltId && effectiveUserSelectedId === correctAltId));

        const isDiscursiveQ = q.questionType === 'DISCURSIVE';
        const discursiveScore = detail?.discursiveScore;
        const cardAccentColor = isDiscursiveQ
          ? !hasDiscursiveAnswer || discursiveScore === undefined || discursiveScore === null
            ? PALETTE_COLORS.danger
            : discursiveScore >= 70
              ? PALETTE_COLORS.success
              : discursiveScore >= 50
                ? PALETTE_COLORS.warning
                : PALETTE_COLORS.danger
          : isAnnulled
            ? PALETTE_COLORS.warning
            : isCorrect
              ? PALETTE_COLORS.success
              : PALETTE_COLORS.danger;
        const badgeTextColor =
          cardAccentColor === PALETTE_COLORS.warning
            ? '#1a1e24'
            : cardAccentColor === PALETTE_COLORS.success
              ? '#0f2910'
              : '#ffffff';

        return (
          <Paper
            key={q.id}
            elevation={4}
            sx={{
              p: 3,
              mb: 3,
              borderRadius: 1,
              border: '1.5px solid',
              borderColor: cardAccentColor,
            }}
          >
            <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', mb: 2 }}>
              <Chip
                label={`Questão ${idx + 1} (${q.identifier})`}
                sx={{
                  fontWeight: 700,
                  backgroundColor: cardAccentColor,
                  color: badgeTextColor,
                }}
              />
              {isDiscursiveQ ? (
                <Chip
                  label={
                    hasDiscursiveAnswer && discursiveScore !== undefined && discursiveScore !== null
                      ? `Nota: ${discursiveScore} / 100`
                      : 'Não Respondida'
                  }
                  variant="outlined"
                  color={
                    !hasDiscursiveAnswer || discursiveScore === undefined || discursiveScore === null
                      ? 'error'
                      : discursiveScore >= 70
                        ? 'success'
                        : discursiveScore >= 50
                          ? 'warning'
                          : 'error'
                  }
                  sx={{ fontWeight: 700 }}
                />
              ) : isAnnulled ? (
                <Chip
                  label="Anulada (Pontuada para todos)"
                  color="warning"
                  variant="outlined"
                  sx={{ fontWeight: 700 }}
                />
              ) : (
                <Chip
                  icon={isCorrect ? <CheckCircleOutlineIcon /> : <HighlightOffIcon />}
                  label={isCorrect ? 'Acertou' : hasUserSelection ? 'Errou' : 'Não Respondida'}
                  variant="outlined"
                  color={isCorrect ? 'success' : 'error'}
                />
              )}
            </Box>

            {(() => {
              const questionRefs = getQuestionTextualReferences(q);
              if (questionRefs.length === 0) return null;
              return (
                <Stack direction="row" spacing={1} useFlexGap flexWrap="wrap" sx={{ mb: 2 }}>
                  {questionRefs.map((refItem, refIdx) => (
                    <Button
                      key={refItem.id ?? refIdx}
                      size="small"
                      variant="outlined"
                      startIcon={<MenuBookIcon />}
                      onClick={() => {
                        setActiveDrawerRef(refItem);
                        setActiveDrawerRefs(questionRefs);
                        setActiveDrawerQuestionId(q.identifier);
                      }}
                      sx={{
                        fontWeight: 700,
                        borderColor: PALETTE_COLORS.primary,
                        color: PALETTE_COLORS.primary,
                        borderRadius: 1,
                        textTransform: 'none',
                      }}
                    >
                      Ver Texto de Apoio: {refItem.title || refItem.subtitle || `Referência ${refIdx + 1}`}
                    </Button>
                  ))}
                </Stack>
              );
            })()}

            <FormattedText
              text={q.enunciado}
              hideInlineImages={Boolean(q.images && q.images.length > 0)}
              sx={{ mb: 2.5, lineHeight: 1.6 }}
            />

            {q.images && q.images.length > 0 && (
              <Box
                sx={{
                  mb: 3,
                  display: 'flex',
                  flexDirection: 'column',
                  gap: 2,
                  alignItems: 'center',
                }}
              >
                {q.images.map((imgUrl, imgIdx) => (
                  <ZoomableImage
                    key={imgIdx}
                    src={imgUrl}
                    alt={`Imagem ${imgIdx + 1} da Questão ${q.identifier}`}
                  />
                ))}
              </Box>
            )}

            {q.questionType === 'DISCURSIVE' ? (
              detail?.discursiveFeedback ? (
                <DiscursiveGradeCard
                  grade={detail.discursiveFeedback}
                  answerText={detail.discursiveAnswer}
                />
              ) : (
                <Alert severity="info">
                  Questão discursiva sem resposta registrada nesta tentativa.
                </Alert>
              )
            ) : (
            <>
            <Stack spacing={1}>
              {q.alternatives.map((alt) => {
                const isUserSelection = (effectiveUserSelectedId && effectiveUserSelectedId === alt.id) ||
                  Boolean(detail?.selectedAlternativeLetter && alt.identifier.toUpperCase() === detail.selectedAlternativeLetter.toUpperCase());
                const isCorrectAlt = isAnnulled ? false : (correctAltId ? correctAltId === alt.id : alt.isCorrect);

                let bgColor = 'transparent';
                let borderCol = 'divider';

                if (isAnnulled) {
                  if (isUserSelection) {
                    bgColor = isDark ? 'rgba(255, 152, 0, 0.12)' : 'rgba(255, 152, 0, 0.15)';
                    borderCol = PALETTE_COLORS.warning;
                  }
                } else if (isCorrectAlt) {
                  bgColor = isDark ? 'rgba(75, 241, 81, 0.12)' : 'rgba(75, 241, 81, 0.15)';
                  borderCol = PALETTE_COLORS.success;
                } else if (isUserSelection && !isCorrect) {
                  bgColor = isDark ? 'rgba(250, 66, 75, 0.12)' : 'rgba(250, 66, 75, 0.15)';
                  borderCol = PALETTE_COLORS.danger;
                }

                return (
                  <Box
                    key={alt.id}
                    sx={{
                      p: 1.5,
                      borderRadius: 1,
                      border: '1px solid',
                      borderColor: borderCol,
                      backgroundColor: bgColor,
                      display: 'flex',
                      alignItems: 'center',
                      gap: 1.5,
                    }}
                  >
                    <Box
                      sx={{
                        width: 28,
                        height: 28,
                        borderRadius: 1,
                        fontWeight: 700,
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        backgroundColor: isAnnulled
                          ? isUserSelection
                            ? PALETTE_COLORS.warning
                            : 'divider'
                          : isCorrectAlt
                          ? PALETTE_COLORS.success
                          : isUserSelection
                          ? PALETTE_COLORS.danger
                          : 'divider',
                        color: isAnnulled
                          ? isUserSelection
                            ? '#1a1e24'
                            : 'text.secondary'
                          : isCorrectAlt
                          ? '#0f2910'
                          : isUserSelection
                          ? '#ffffff'
                          : 'text.secondary',
                      }}
                    >
                      {alt.identifier}
                    </Box>
                    <Box sx={{ flexGrow: 1, minWidth: 0 }}>
                      <FormattedText
                        text={alt.text}
                        inline
                        renderInlineImages
                        fontSize="0.875rem"
                        lineHeight={1.5}
                      />
                    </Box>
                    {!isAnnulled && isCorrectAlt && (
                      <Chip size="small" label="Correta" color="success" sx={{ fontWeight: 600 }} />
                    )}
                    {isUserSelection && (
                      <Chip
                        size="small"
                        label={isAnnulled ? 'Sua Escolha (+1 ponto)' : isCorrect ? 'Sua Escolha' : 'Sua Escolha (Incorreta)'}
                        color={isAnnulled ? 'warning' : isCorrect ? 'success' : 'error'}
                        sx={{ fontWeight: 600 }}
                      />
                    )}
                  </Box>
                );
              })}
            </Stack>
            {!isAnnulled && !isCorrect && hasUserSelection && (
              <MistakeReviewPanel
                questionId={q.id}
                selectedAlternativeId={effectiveUserSelectedId}
                selectedAlternativeLetter={detail?.selectedAlternativeLetter}
              />
            )}
            </>
            )}
          </Paper>
        );
      })}

      {/* Painel lateral para textos de apoio */}
      <TextualReferenceDrawer
        open={Boolean(activeDrawerRef)}
        onClose={() => {
          setActiveDrawerRef(null);
          setActiveDrawerRefs([]);
          setActiveDrawerQuestionId(undefined);
        }}
        reference={activeDrawerRef}
        references={activeDrawerRefs}
        onSelectReference={(ref) => setActiveDrawerRef(ref)}
        questionIdentifier={activeDrawerQuestionId}
      />

      {attempt && evaluation && (
        <ShareResultsModal
          open={shareModalOpen}
          onClose={() => setShareModalOpen(false)}
          testName={attempt.testName || evaluation.name}
          testYear={attempt.testYear || evaluation.year}
          scorePercentage={attempt.scorePercentage}
          correctAnswers={attempt.correctAnswers}
          totalQuestions={attempt.totalQuestions}
          timeSpentSeconds={attempt.timeSpentSeconds}
          questions={evaluation.questions}
          detailedResults={attempt.detailedResults}
        />
      )}
    </Box>
  );
};
