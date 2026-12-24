import React, { useEffect, useState } from 'react';
import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Collapse,
  Divider,
  Paper,
  Stack,
  Typography,
} from '@mui/material';
import { AISparkleIcon } from '../common/AISparkleIcon';
import { FormattedText } from '../common/FormattedText';
import { MistakeReviewResponse } from '../../types';
import { reviewQuestionMistake } from '../../services/api';
import { useAppTheme } from '../../theme/ThemeContext';

interface MistakeReviewPanelProps {
  questionId: number;
  selectedAlternativeId?: number | null;
  selectedAlternativeLetter?: string | null;
}

export const MistakeReviewPanel: React.FC<MistakeReviewPanelProps> = ({
  questionId,
  selectedAlternativeId,
  selectedAlternativeLetter,
}) => {
  const { mode } = useAppTheme();
  const isDark = mode === 'dark';

  const [review, setReview] = useState<MistakeReviewResponse | null>(null);
  const [open, setOpen] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setReview(null);
    setOpen(false);
    setLoading(false);
    setError(null);
  }, [questionId, selectedAlternativeId, selectedAlternativeLetter]);

  const handleReview = async () => {
    if (review) {
      setOpen((prev) => !prev);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const res = await reviewQuestionMistake(questionId, {
        selectedAlternativeId: selectedAlternativeId ?? undefined,
        selectedAlternativeLetter: selectedAlternativeLetter ?? undefined,
      });
      setReview(res);
      setOpen(true);
    } catch (err: any) {
      setError(
        err.response?.data?.message || 'Não foi possível gerar a revisão no momento. Tente novamente em instantes.'
      );
    } finally {
      setLoading(false);
    }
  };

  if (!selectedAlternativeId && !selectedAlternativeLetter) {
    return null;
  }

  return (
    <Box sx={{ mt: 1.5, mb: 2 }}>
      <Button
        variant="outlined"
        size="small"
        color="primary"
        disabled={loading}
        startIcon={
          loading ? (
            <CircularProgress size={14} color="primary" />
          ) : (
            <AISparkleIcon animated={loading} fontSize="small" />
          )
        }
        onClick={handleReview}
        sx={{
          fontWeight: 600,
          borderColor: 'primary.main',
          color: 'text.primary',
          '&:hover': {
            bgcolor: isDark ? 'rgba(217, 183, 99, 0.08)' : 'rgba(217, 183, 99, 0.06)',
          },
        }}
      >
        {loading ? 'Analisando seu erro...' : open && review ? 'Ocultar revisão' : 'Revisar erro com IA'}
      </Button>

      {error && (
        <Alert severity="error" sx={{ mt: 1.25 }} onClose={() => setError(null)}>
          {error}
        </Alert>
      )}

      <Collapse in={open && Boolean(review)}>
        {review && (
          <Paper
            variant="outlined"
            sx={{
              mt: 1.5,
              p: 2,
              borderRadius: 1.5,
              borderColor: 'divider',
              bgcolor: isDark ? 'rgba(255, 255, 255, 0.02)' : 'rgba(0, 0, 0, 0.015)',
            }}
          >
            <Stack spacing={1.5}>
              <Box>
                <Typography variant="caption" sx={{ fontWeight: 700, color: 'secondary.main', display: 'block', mb: 0.4 }}>
                  Por que sua escolha pode ter parecido correta
                </Typography>
                <FormattedText text={review.whyUserChoseIt} fontSize="0.9rem" lineHeight={1.6} />
              </Box>

              <Divider />

              <Box>
                <Typography variant="caption" sx={{ fontWeight: 700, color: 'primary.main', display: 'block', mb: 0.4 }}>
                  Como resolver corretamente
                </Typography>
                <FormattedText text={review.correctReasoning} fontSize="0.9rem" lineHeight={1.6} />
              </Box>

              {review.keyTakeaway && (
                <>
                  <Divider />
                  <Box
                    sx={{
                      p: 1.25,
                      borderRadius: 1,
                      border: '1px solid',
                      borderColor: 'primary.main',
                      bgcolor: isDark ? 'rgba(217, 183, 99, 0.08)' : 'rgba(217, 183, 99, 0.06)',
                    }}
                  >
                    <Typography variant="caption" sx={{ fontWeight: 700, color: 'primary.main', display: 'block', mb: 0.25 }}>
                      Ponto-chave para lembrar
                    </Typography>
                    <Typography variant="body2" sx={{ fontWeight: 600 }}>
                      {review.keyTakeaway}
                    </Typography>
                  </Box>
                </>
              )}
            </Stack>
          </Paper>
        )}
      </Collapse>
    </Box>
  );
};
