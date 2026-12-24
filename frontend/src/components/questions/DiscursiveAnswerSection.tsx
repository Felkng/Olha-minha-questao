import React, { useEffect, useState } from 'react';
import {
  Alert,
  Box,
  Button,
  Chip,
  CircularProgress,
  Divider,
  LinearProgress,
  Paper,
  Stack,
  TextField,
  Typography,
} from '@mui/material';
import RestartAltIcon from '@mui/icons-material/RestartAlt';
import { AISparkleIcon } from '../common/AISparkleIcon';
import { DiscursiveGradeResponse } from '../../types';
import { gradeDiscursiveQuestion, getLatestDiscursiveAttempt } from '../../services/api';
import { useAppTheme } from '../../theme/ThemeContext';
import { useAuth } from '../../context/AuthContext';

interface DiscursiveGradeCardProps {
  grade: DiscursiveGradeResponse;
  answerText?: string | null;
}

export const DiscursiveGradeCard: React.FC<DiscursiveGradeCardProps> = ({ grade, answerText }) => {
  const { mode } = useAppTheme();
  const isDark = mode === 'dark';

  const scoreColor =
    grade.score >= 70 ? 'success' : grade.score >= 50 ? 'warning' : 'error';

  return (
    <Paper
      variant="outlined"
      sx={{
        p: 2.5,
        borderRadius: 1.5,
        borderColor: 'divider',
        bgcolor: isDark ? 'rgba(255, 255, 255, 0.02)' : 'rgba(0, 0, 0, 0.015)',
      }}
    >
      <Stack spacing={2}>
        <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" alignItems={{ xs: 'flex-start', sm: 'center' }} spacing={1.5}>
          <Box>
            <Typography variant="subtitle1" sx={{ fontWeight: 800 }}>
              Resultado da Correção
            </Typography>
            <Typography variant="body2" color="text.secondary">
              {grade.summary}
            </Typography>
          </Box>
          <Chip
            label={`${grade.score} / 100`}
            color={scoreColor}
            sx={{ fontWeight: 800, fontSize: '0.95rem', height: 32, px: 1 }}
          />
        </Stack>

        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
          <Box sx={{ flex: 1 }}>
            <Stack direction="row" justifyContent="space-between" sx={{ mb: 0.4 }}>
              <Typography variant="caption" color="text.secondary" sx={{ fontWeight: 600 }}>
                Gramática e Coesão
              </Typography>
              <Typography variant="caption" sx={{ fontWeight: 700 }}>
                {grade.grammarScore}/100
              </Typography>
            </Stack>
            <LinearProgress
              variant="determinate"
              value={Math.max(0, Math.min(100, grade.grammarScore))}
              color="primary"
              sx={{ height: 6, borderRadius: 1 }}
            />
          </Box>
          <Box sx={{ flex: 1 }}>
            <Stack direction="row" justifyContent="space-between" sx={{ mb: 0.4 }}>
              <Typography variant="caption" color="text.secondary" sx={{ fontWeight: 600 }}>
                Conteúdo e Contexto
              </Typography>
              <Typography variant="caption" sx={{ fontWeight: 700 }}>
                {grade.contentScore}/100
              </Typography>
            </Stack>
            <LinearProgress
              variant="determinate"
              value={Math.max(0, Math.min(100, grade.contentScore))}
              color="secondary"
              sx={{ height: 6, borderRadius: 1 }}
            />
          </Box>
        </Stack>

        {answerText && (
          <>
            <Divider />
            <Box>
              <Typography variant="caption" sx={{ fontWeight: 700, color: 'text.secondary', display: 'block', mb: 0.5 }}>
                Sua resposta enviada
              </Typography>
              <Paper
                variant="outlined"
                sx={{
                  p: 1.5,
                  borderRadius: 1,
                  bgcolor: 'background.paper',
                  whiteSpace: 'pre-wrap',
                  fontSize: '0.9rem',
                  lineHeight: 1.6,
                }}
              >
                {answerText}
              </Paper>
            </Box>
          </>
        )}

        {grade.strengths && grade.strengths.length > 0 && (
          <>
            <Divider />
            <Box>
              <Typography variant="caption" sx={{ fontWeight: 700, color: 'primary.main', display: 'block', mb: 0.5 }}>
                Pontos fortes
              </Typography>
              <Stack component="ul" spacing={0.5} sx={{ m: 0, pl: 2.2 }}>
                {grade.strengths.map((item, idx) => (
                  <Typography key={idx} component="li" variant="body2">
                    {item}
                  </Typography>
                ))}
              </Stack>
            </Box>
          </>
        )}

        {grade.grammarFeedback && grade.grammarFeedback.length > 0 && (
          <Box>
            <Typography variant="caption" sx={{ fontWeight: 700, color: 'secondary.main', display: 'block', mb: 0.5 }}>
              Correções gramaticais e de escrita
            </Typography>
            <Stack component="ul" spacing={0.5} sx={{ m: 0, pl: 2.2 }}>
              {grade.grammarFeedback.map((item, idx) => (
                <Typography key={idx} component="li" variant="body2">
                  {item}
                </Typography>
              ))}
            </Stack>
          </Box>
        )}

        {grade.contentFeedback && grade.contentFeedback.length > 0 && (
          <Box>
            <Typography variant="caption" sx={{ fontWeight: 700, color: 'secondary.main', display: 'block', mb: 0.5 }}>
              Análise contextual e atendimento aos critérios
            </Typography>
            <Stack component="ul" spacing={0.5} sx={{ m: 0, pl: 2.2 }}>
              {grade.contentFeedback.map((item, idx) => (
                <Typography key={idx} component="li" variant="body2">
                  {item}
                </Typography>
              ))}
            </Stack>
          </Box>
        )}

        {grade.suggestedImprovements && (
          <>
            <Divider />
            <Box>
              <Typography variant="caption" sx={{ fontWeight: 700, color: 'primary.main', display: 'block', mb: 0.4 }}>
                Como melhorar sua nota
              </Typography>
              <Typography variant="body2" sx={{ lineHeight: 1.6 }}>
                {grade.suggestedImprovements}
              </Typography>
            </Box>
          </>
        )}
      </Stack>
    </Paper>
  );
};

interface DiscursiveAnswerSectionProps {
  questionId: number;
  sessionId?: string;
  onGraded?: (grade: DiscursiveGradeResponse) => void;
}

export const DiscursiveAnswerSection: React.FC<DiscursiveAnswerSectionProps> = ({
  questionId,
  sessionId,
  onGraded,
}) => {
  const { user } = useAuth();
  const [answerText, setAnswerText] = useState('');
  const [grading, setGrading] = useState(false);
  const [loadingSaved, setLoadingSaved] = useState(false);
  const [grade, setGrade] = useState<DiscursiveGradeResponse | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    setAnswerText('');
    setGrading(false);
    setGrade(null);
    setError(null);

    if (user?.id) {
      setLoadingSaved(true);
      getLatestDiscursiveAttempt(questionId)
        .then((saved) => {
          if (!active || !saved) return;
          setAnswerText(saved.answerText || '');
          if (saved.feedback) {
            setGrade(saved.feedback);
          }
        })
        .finally(() => {
          if (active) setLoadingSaved(false);
        });
    }

    return () => {
      active = false;
    };
  }, [questionId, user?.id]);

  const wordCount = answerText.trim() ? answerText.trim().split(/\s+/).length : 0;

  const handleGrade = async () => {
    if (!answerText.trim()) return;
    setGrading(true);
    setError(null);
    try {
      const res = await gradeDiscursiveQuestion(questionId, {
        answerText: answerText.trim(),
        sessionId,
      });
      setGrade(res);
      if (onGraded) onGraded(res);
    } catch (err: any) {
      setError(
        err.response?.data?.message || 'Não foi possível corrigir a resposta no momento. Tente novamente em instantes.'
      );
    } finally {
      setGrading(false);
    }
  };

  const handleReset = () => {
    setGrade(null);
    setError(null);
  };

  return (
    <Stack spacing={2}>
      <Box>
        <Typography variant="subtitle2" sx={{ fontWeight: 700, mb: 1 }}>
          Sua resposta discursiva
        </Typography>
        <TextField
          multiline
          minRows={6}
          maxRows={18}
          fullWidth
          disabled={grading || loadingSaved || Boolean(grade)}
          value={answerText}
          onChange={(e) => setAnswerText(e.target.value)}
          placeholder="Escreva aqui sua resposta em texto corrido com base no enunciado e nos textos de apoio..."
        />
        <Stack direction="row" justifyContent="space-between" sx={{ mt: 0.75 }}>
          <Typography variant="caption" color="text.secondary">
            {wordCount} {wordCount === 1 ? 'palavra' : 'palavras'} · {answerText.length} caracteres
          </Typography>
        </Stack>
      </Box>

      {error && (
        <Alert severity="error" onClose={() => setError(null)}>
          {error}
        </Alert>
      )}

      {grade ? (
        <>
          <DiscursiveGradeCard grade={grade} />
          <Box sx={{ display: 'flex', justifyContent: 'flex-end' }}>
            <Button
              variant="outlined"
              startIcon={<RestartAltIcon />}
              onClick={handleReset}
              sx={{ borderColor: 'divider', color: 'text.secondary' }}
            >
              Editar e Corrigir Novamente
            </Button>
          </Box>
        </>
      ) : (
        <Box sx={{ display: 'flex', justifyContent: 'flex-end' }}>
          <Button
            variant="contained"
            color="primary"
            disabled={grading || answerText.trim().length < 5}
            startIcon={
              grading ? (
                <CircularProgress size={16} color="inherit" />
              ) : (
                <AISparkleIcon animated={grading} fontSize="small" sx={{ color: 'inherit' }} />
              )
            }
            onClick={handleGrade}
            sx={{ px: 3, fontWeight: 700 }}
          >
            {grading ? 'Corrigindo com IA...' : 'Responder e Corrigir com IA'}
          </Button>
        </Box>
      )}
    </Stack>
  );
};
