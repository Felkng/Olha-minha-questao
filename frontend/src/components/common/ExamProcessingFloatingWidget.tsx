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
  const { visibleJobs, openMonitor, cancelOrRemoveJob } = useExamImport();
  const { mode } = useAppTheme();
  const isDark = mode === 'dark';

  if (visibleJobs.length === 0) {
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
    return 'Não foi possível concluir';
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
        borderRadius: 3,
        cursor: 'pointer',
        border: '1.5px solid',
        borderColor: isFailed
          ? 'error.main'
          : isReady
            ? 'success.main'
            : isDark
              ? 'rgba(167, 139, 250, 0.55)'
              : 'rgba(124, 58, 237, 0.35)',
        bgcolor: isDark ? 'rgba(24, 28, 36, 0.96)' : 'rgba(255, 255, 255, 0.98)',
        backdropFilter: 'blur(10px)',
        boxShadow: isDark
          ? '0 10px 30px rgba(0, 0, 0, 0.45)'
          : '0 10px 30px rgba(124, 58, 237, 0.16)',
        transition: 'transform 0.18s ease, box-shadow 0.18s ease',
        '&:hover': {
          transform: 'translateY(-2px)',
          boxShadow: isDark
            ? '0 14px 34px rgba(0, 0, 0, 0.6)'
            : '0 14px 34px rgba(124, 58, 237, 0.24)',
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
                sx={{ color: isDark ? '#c4b5fd' : '#7c3aed' }}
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
                sx={{
                  height: 20,
                  fontSize: '0.7rem',
                  fontWeight: 700,
                  bgcolor: isDark ? 'rgba(139, 92, 246, 0.22)' : 'rgba(124, 58, 237, 0.12)',
                  color: isDark ? '#ddd6fe' : '#6d28d9',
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
                    : isDark
                      ? '#c4b5fd'
                      : '#7c3aed',
              }}
            >
              {primaryJob.progressPercent}%
            </Typography>
          </Stack>
          <LinearProgress
            variant="determinate"
            value={Math.max(0, Math.min(100, primaryJob.progressPercent))}
            color={isFailed ? 'error' : isReady ? 'success' : 'secondary'}
            sx={{
              height: 7,
              borderRadius: 999,
              bgcolor: isDark ? 'rgba(255,255,255,0.08)' : 'rgba(0,0,0,0.07)',
              '& .MuiLinearProgress-bar': {
                borderRadius: 999,
                ...(isRunning && !isLegacy
                  ? {
                      background: 'linear-gradient(90deg, #9333ea 0%, #6366f1 50%, #3b82f6 100%)',
                    }
                  : {}),
              },
            }}
          />
        </Box>
      </Stack>
    </Paper>
  );
};
