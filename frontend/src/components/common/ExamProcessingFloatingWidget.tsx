import React from 'react';
import {
  Box,
  Chip,
  IconButton,
  LinearProgress,
  Paper,
  Stack,
  Tooltip,
  Typography,
} from '@mui/material';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import ErrorOutlineIcon from '@mui/icons-material/ErrorOutline';
import DescriptionIcon from '@mui/icons-material/Description';
import OpenInNewIcon from '@mui/icons-material/OpenInNew';
import CancelOutlinedIcon from '@mui/icons-material/CancelOutlined';
import { useExamImport } from '../../context/ExamImportContext';
import { useAppTheme } from '../../theme/ThemeContext';
import { AISparkleIcon } from './AISparkleIcon';

export const ExamProcessingFloatingWidget: React.FC = () => {
  const { visibleJobs, monitorOpen, openMonitor, cancelOrRemoveJob } = useExamImport();
  const { mode } = useAppTheme();
  const isDark = mode === 'dark';

  if (visibleJobs.length === 0 || monitorOpen) {
    return null;
  }

  const primaryJob =
    visibleJobs.find((j) => j.status === 'PROCESSING') ||
    visibleJobs.find((j) => j.status === 'QUEUED') ||
    visibleJobs.find((j) => j.status === 'READY_FOR_REVIEW') ||
    visibleJobs[0];

  const isRunning = primaryJob.status === 'PROCESSING' || primaryJob.status === 'QUEUED';
  const isReady = primaryJob.status === 'READY_FOR_REVIEW';
  const isFailed = primaryJob.status === 'FAILED';
  const isLegacy = primaryJob.extractionEngine === 'legacy';
  const otherCount = visibleJobs.length - 1;

  const statusText = (() => {
    if (primaryJob.status === 'PROCESSING') {
      if (primaryJob.textualMappingStatus === 'PROCESSING') {
        return 'Mapeando textos de apoio...';
      }
      if (primaryJob.answerKeyStatus === 'PROCESSING') {
        return 'Lendo gabarito oficial...';
      }
      return isLegacy
        ? 'Processando no formato clássico...'
        : 'Analisando prova com IA...';
    }
    if (primaryJob.status === 'QUEUED') {
      return 'Aguardando na fila...';
    }
    if (isReady) {
      return 'Pronta para revisão';
    }
    if ((primaryJob.failedBatches || 0) > 0) {
      return `${primaryJob.failedBatches} bloco(s) com falha · clique para reprocessar`;
    }
    if (primaryJob.textualMappingStatus === 'FAILED') {
      return 'Falha no mapeamento textual · clique para reprocessar';
    }
    if (primaryJob.answerKeyStatus === 'FAILED') {
      return 'Falha no gabarito · clique para reprocessar';
    }
    return 'Falha no processamento · clique para reprocessar';
  })();

  return (
    <Paper
      elevation={8}
      onClick={() => openMonitor(primaryJob.id)}
      role="button"
      tabIndex={0}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          openMonitor(primaryJob.id);
        }
      }}
      sx={{
        position: 'fixed',
        bottom: 24,
        right: 24,
        zIndex: 1300,
        width: { xs: 'calc(100vw - 32px)', sm: 340 },
        p: 2,
        borderRadius: 1,
        cursor: 'pointer',
        border: '1px solid',
        borderColor: isFailed
          ? 'error.main'
          : isReady
            ? 'success.main'
            : 'primary.main',
        bgcolor: isDark ? 'rgba(26, 30, 38, 0.97)' : 'rgba(255, 255, 255, 0.98)',
        backdropFilter: 'blur(8px)',
        boxShadow: isDark
          ? '0 8px 24px rgba(0, 0, 0, 0.45)'
          : '0 8px 24px rgba(0, 0, 0, 0.1)',
        transition: 'transform 0.18s ease, box-shadow 0.18s ease',
        '&:hover': {
          transform: 'translateY(-2px)',
          boxShadow: isDark
            ? '0 12px 28px rgba(0, 0, 0, 0.55)'
            : '0 12px 28px rgba(0, 0, 0, 0.14)',
        },
      }}
    >
      <Stack spacing={1.2}>
        <Stack direction="row" alignItems="center" justifyContent="space-between" spacing={1}>
          <Stack direction="row" alignItems="center" spacing={1} sx={{ minWidth: 0 }}>
            {isFailed ? (
              <ErrorOutlineIcon color="error" fontSize="small" />
            ) : isReady ? (
              <CheckCircleIcon color="success" fontSize="small" />
            ) : isLegacy ? (
              <DescriptionIcon color="action" fontSize="small" />
            ) : (
              <AISparkleIcon
                animated={isRunning}
                fontSize="small"
              />
            )}
            <Typography
              variant="subtitle2"
              noWrap
              sx={{ fontWeight: 700, color: 'text.primary' }}
              title={primaryJob.testName}
            >
              {primaryJob.testName}
            </Typography>
          </Stack>

          <Stack direction="row" spacing={0.5} alignItems="center" sx={{ flexShrink: 0 }}>
            {otherCount > 0 && (
              <Chip
                label={`+${otherCount} na fila`}
                size="small"
                variant="outlined"
                color="primary"
                sx={{
                  height: 20,
                  fontSize: '0.7rem',
                  fontWeight: 700,
                }}
              />
            )}
            {isRunning && (
              <Tooltip title="Cancelar processamento">
                <IconButton
                  size="small"
                  color="error"
                  onClick={(e) => {
                    e.stopPropagation();
                    cancelOrRemoveJob(primaryJob.id);
                  }}
                  sx={{ p: 0.35 }}
                >
                  <CancelOutlinedIcon sx={{ fontSize: 17 }} />
                </IconButton>
              </Tooltip>
            )}
            <OpenInNewIcon sx={{ fontSize: 16, color: 'text.secondary' }} />
          </Stack>
        </Stack>

        <Box>
          <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 0.5 }}>
            <Typography variant="caption" color="text.secondary" sx={{ fontWeight: 500 }}>
              {statusText}
              {primaryJob.extractedQuestionCount > 0
                ? ` (${primaryJob.extractedQuestionCount} questões)`
                : ''}
            </Typography>
            <Typography
              variant="caption"
              sx={{
                fontWeight: 800,
                color: isFailed
                  ? 'error.main'
                  : isReady
                    ? 'success.main'
                    : 'primary.main',
              }}
            >
              {primaryJob.progressPercent}%
            </Typography>
          </Stack>
          <LinearProgress
            variant="determinate"
            value={Math.max(0, Math.min(100, primaryJob.progressPercent))}
            color={isFailed ? 'error' : isReady ? 'success' : 'primary'}
            sx={{
              height: 6,
              borderRadius: 1,
              bgcolor: isDark ? 'rgba(255,255,255,0.08)' : 'rgba(0,0,0,0.07)',
              '& .MuiLinearProgress-bar': {
                borderRadius: 1,
              },
            }}
          />
        </Box>
      </Stack>
    </Paper>
  );
};
