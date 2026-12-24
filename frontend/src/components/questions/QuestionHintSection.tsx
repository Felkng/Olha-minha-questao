import React, { useEffect, useState } from 'react';
import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Collapse,
  IconButton,
  Paper,
  Stack,
  Typography,
} from '@mui/material';
import CloseIcon from '@mui/icons-material/Close';
import { AISparkleIcon } from '../common/AISparkleIcon';
import { FormattedText } from '../common/FormattedText';
import { getQuestionAiHint } from '../../services/api';
import { useAppTheme } from '../../theme/ThemeContext';

interface QuestionHintSectionProps {
  questionId: number;
}

export const QuestionHintSection: React.FC<QuestionHintSectionProps> = ({ questionId }) => {
  const { mode } = useAppTheme();
  const isDark = mode === 'dark';

  const [hint, setHint] = useState<string | null>(null);
  const [open, setOpen] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setHint(null);
    setOpen(false);
    setLoading(false);
    setError(null);
  }, [questionId]);

  const handleToggleHint = async () => {
    if (hint) {
      setOpen((prev) => !prev);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const res = await getQuestionAiHint(questionId);
      setHint(res.hint);
      setOpen(true);
    } catch (err: any) {
      setError(
        err.response?.data?.message || 'Não foi possível gerar uma dica no momento. Tente novamente em instantes.'
      );
    } finally {
      setLoading(false);
    }
  };

  return (
    <Box sx={{ mb: 2 }}>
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
        onClick={handleToggleHint}
        sx={{
          fontWeight: 600,
          borderColor: 'divider',
          color: 'text.primary',
          '&:hover': {
            borderColor: 'primary.main',
            bgcolor: isDark ? 'rgba(217, 183, 99, 0.08)' : 'rgba(217, 183, 99, 0.06)',
          },
        }}
      >
        {loading ? 'Gerando dica...' : open && hint ? 'Ocultar dica' : 'Dica'}
      </Button>

      {error && (
        <Alert severity="error" sx={{ mt: 1.25 }} onClose={() => setError(null)}>
          {error}
        </Alert>
      )}

      <Collapse in={open && Boolean(hint)}>
        <Paper
          variant="outlined"
          sx={{
            mt: 1.25,
            p: 2,
            borderRadius: 1.5,
            borderColor: 'primary.main',
            bgcolor: isDark ? 'rgba(217, 183, 99, 0.06)' : 'rgba(217, 183, 99, 0.06)',
          }}
        >
          <Stack direction="row" justifyContent="space-between" alignItems="flex-start" spacing={1}>
            <Box sx={{ minWidth: 0, flex: 1 }}>
              <Typography variant="caption" sx={{ fontWeight: 700, color: 'primary.main', display: 'block', mb: 0.5 }}>
                Guia de raciocínio
              </Typography>
              <FormattedText text={hint || ''} fontSize="0.9rem" lineHeight={1.6} />
            </Box>
            <IconButton size="small" onClick={() => setOpen(false)} aria-label="Fechar dica">
              <CloseIcon fontSize="small" />
            </IconButton>
          </Stack>
        </Paper>
      </Collapse>
    </Box>
  );
};
