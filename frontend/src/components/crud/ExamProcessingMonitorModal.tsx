import React, { useEffect, useState } from 'react';
import {
  Alert,
  Box,
  Button,
  Chip,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  Divider,
  IconButton,
  LinearProgress,
  Paper,
  Stack,
  Tooltip,
  Typography,
} from '@mui/material';
import CloseIcon from '@mui/icons-material/Close';
import ArrowUpwardIcon from '@mui/icons-material/ArrowUpward';
import ArrowDownwardIcon from '@mui/icons-material/ArrowDownward';
import DeleteOutlineIcon from '@mui/icons-material/DeleteOutline';
import CancelOutlinedIcon from '@mui/icons-material/CancelOutlined';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import ErrorOutlineIcon from '@mui/icons-material/ErrorOutline';
import DescriptionIcon from '@mui/icons-material/Description';
import RateReviewIcon from '@mui/icons-material/RateReview';
import { useExamImport } from '../../context/ExamImportContext';
import { ExamImportJobDetail, ExamImportJobSummary } from '../../types';
import { getExamImportJobDetail } from '../../services/api';
import { useAppTheme } from '../../theme/ThemeContext';
import { AISparkleIcon } from '../common/AISparkleIcon';
import { FormattedText } from '../common/FormattedText';

export const ExamProcessingMonitorModal: React.FC = () => {
  const {
    visibleJobs,
    monitorOpen,
    selectedJobId,
    openMonitor,
    closeMonitor,
    changeJobPriority,
    cancelOrRemoveJob,
    openReviewForJob,
  } = useExamImport();
  const { mode } = useAppTheme();
  const isDark = mode === 'dark';

  const [activeId, setActiveId] = useState<number | null>(null);
  const [detail, setDetail] = useState<ExamImportJobDetail | null>(null);
  const [loadingDetail, setLoadingDetail] = useState(false);
  const [openingReview, setOpeningReview] = useState(false);
  const [cancellingJobId, setCancellingJobId] = useState<number | null>(null);

  const handleCancelOrRemove = async (jobId: number) => {
    setCancellingJobId(jobId);
    try {
      await cancelOrRemoveJob(jobId);
    } finally {
      setCancellingJobId(null);
    }
  };

  useEffect(() => {
    if (!monitorOpen) return;
    if (selectedJobId && visibleJobs.some((j) => j.id === selectedJobId)) {
      setActiveId(selectedJobId);
    } else if (visibleJobs.length > 0 && (!activeId || !visibleJobs.some((j) => j.id === activeId))) {
      setActiveId(visibleJobs[0].id);
    } else if (visibleJobs.length === 0) {
      setActiveId(null);
      setDetail(null);
    }
  }, [monitorOpen, selectedJobId, visibleJobs, activeId]);

  const activeSummary: ExamImportJobSummary | undefined = visibleJobs.find((j) => j.id === activeId);

  useEffect(() => {
    if (!monitorOpen || !activeId) return;
    let cancelled = false;

    const fetchDetail = async (showSpinner: boolean) => {
      if (showSpinner) setLoadingDetail(true);
      try {
        const res = await getExamImportJobDetail(activeId);
        if (!cancelled) {
          setDetail(res);
        }
      } catch (err) {
        console.error('Erro ao carregar detalhes do processamento:', err);
      } finally {
        if (!cancelled && showSpinner) setLoadingDetail(false);
      }
    };

    fetchDetail(true);

    const isActiveRunning =
      activeSummary?.status === 'PROCESSING' || activeSummary?.status === 'QUEUED';
    if (!isActiveRunning) {
      return () => {
        cancelled = true;
      };
    }

    const timer = window.setInterval(() => {
      fetchDetail(false);
    }, 2500);

    return () => {
      cancelled = true;
      window.clearInterval(timer);
    };
  }, [monitorOpen, activeId, activeSummary?.status, activeSummary?.completedBatches]);

  const handleOpenReview = async (jobId: number) => {
    setOpeningReview(true);
    try {
      await openReviewForJob(jobId);
    } finally {
      setOpeningReview(false);
    }
  };

  const getStatusLabel = (job: ExamImportJobSummary) => {
    switch (job.status) {
      case 'PROCESSING':
        return 'Processando';
      case 'QUEUED':
        return 'Na fila';
      case 'READY_FOR_REVIEW':
        return 'Pronta para revisão';
      case 'FAILED':
        return 'Erro';
      case 'COMPLETED':
        return 'Salva';
      default:
        return 'Cancelada';
    }
  };

  const questions = detail?.partialResult?.questions || [];

  return (
    <Dialog
      open={monitorOpen}
      onClose={closeMonitor}
      maxWidth="lg"
      fullWidth
      PaperProps={{
        sx: {
          borderRadius: 3,
          minHeight: { xs: '75vh', md: '72vh' },
          maxHeight: '88vh',
        },
      }}
    >
      <DialogTitle sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', pb: 1.5 }}>
        <Stack direction="row" spacing={1.2} alignItems="center">
          <AISparkleIcon
            animated={visibleJobs.some((j) => j.status === 'PROCESSING')}
            fontSize="medium"
            sx={{ color: isDark ? '#c4b5fd' : '#7c3aed' }}
          />
          <Box>
            <Typography variant="h6" sx={{ fontWeight: 800, lineHeight: 1.2 }}>
              Fila de Processamento de Provas
            </Typography>
            <Typography variant="caption" color="text.secondary">
              Acompanhe o progresso, ajuste prioridades e visualize as questões conforme são extraídas.
            </Typography>
          </Box>
        </Stack>
        <IconButton onClick={closeMonitor} size="small">
          <CloseIcon />
        </IconButton>
      </DialogTitle>

      <Divider />

      <DialogContent sx={{ p: 0, display: 'flex', flexDirection: { xs: 'column', md: 'row' }, overflow: 'hidden' }}>
        {/* Coluna Esquerda: Fila */}
        <Box
          sx={{
            width: { xs: '100%', md: 340 },
            flexShrink: 0,
            borderRight: { md: '1px solid' },
            borderBottom: { xs: '1px solid', md: 'none' },
            borderColor: 'divider',
            p: 2,
            overflowY: 'auto',
            maxHeight: { xs: 240, md: 'none' },
          }}
        >
          <Typography variant="overline" color="text.secondary" sx={{ fontWeight: 700 }}>
            Provas na Fila ({visibleJobs.length})
          </Typography>

          {visibleJobs.length === 0 ? (
            <Typography variant="body2" color="text.secondary" sx={{ mt: 2 }}>
              Nenhuma prova em processamento no momento.
            </Typography>
          ) : (
            <Stack spacing={1.5} sx={{ mt: 1 }}>
              {visibleJobs.map((job) => {
                const selected = job.id === activeId;
                const isRunning = job.status === 'PROCESSING' || job.status === 'QUEUED';
                const isReady = job.status === 'READY_FOR_REVIEW';
                const isFailed = job.status === 'FAILED';
                const isLegacy = job.extractionEngine === 'legacy';

                return (
                  <Paper
                    key={job.id}
                    variant="outlined"
                    onClick={() => {
                      setActiveId(job.id);
                      openMonitor(job.id);
                    }}
                    sx={{
                      p: 1.5,
                      borderRadius: 2,
                      cursor: 'pointer',
                      borderWidth: selected ? 2 : 1,
                      borderColor: selected
                        ? isDark
                          ? '#a78bfa'
                          : '#7c3aed'
                        : 'divider',
                      bgcolor: selected
                        ? isDark
                          ? 'rgba(139, 92, 246, 0.12)'
                          : 'rgba(124, 58, 237, 0.05)'
                        : 'background.paper',
                    }}
                  >
                    <Stack spacing={1}>
                      <Stack direction="row" justifyContent="space-between" alignItems="flex-start" spacing={1}>
                        <Stack direction="row" spacing={0.75} alignItems="center" sx={{ minWidth: 0 }}>
                          {isFailed ? (
                            <ErrorOutlineIcon color="error" fontSize="small" />
                          ) : isReady ? (
                            <CheckCircleIcon color="success" fontSize="small" />
                          ) : isLegacy ? (
                            <DescriptionIcon color="action" fontSize="small" />
                          ) : (
                            <AISparkleIcon
                              animated={job.status === 'PROCESSING'}
                              fontSize="small"
                              sx={{ color: isDark ? '#c4b5fd' : '#7c3aed' }}
                            />
                          )}
                          <Typography variant="subtitle2" noWrap sx={{ fontWeight: 700 }} title={job.testName}>
                            {job.testName}
                          </Typography>
                        </Stack>

                        <Tooltip title={isRunning ? 'Cancelar processamento' : 'Remover da lista'}>
                          <IconButton
                            size="small"
                            color={isRunning ? 'error' : 'default'}
                            disabled={cancellingJobId === job.id}
                            onClick={(e) => {
                              e.stopPropagation();
                              handleCancelOrRemove(job.id);
                            }}
                          >
                            {isRunning ? (
                              <CancelOutlinedIcon fontSize="small" />
                            ) : (
                              <DeleteOutlineIcon fontSize="small" />
                            )}
                          </IconButton>
                        </Tooltip>
                      </Stack>

                      <Stack direction="row" spacing={0.75} alignItems="center" flexWrap="wrap">
                        <Chip
                          label={getStatusLabel(job)}
                          size="small"
                          color={
                            isFailed
                              ? 'error'
                              : isReady
                                ? 'success'
                                : job.status === 'PROCESSING'
                                  ? 'secondary'
                                  : 'default'
                          }
                          sx={{ height: 20, fontSize: '0.7rem', fontWeight: 700 }}
                        />
                        {job.extractionEngine && (
                          <Chip
                            label={job.extractionEngine === 'ai' ? 'Leitura com IA' : 'Leitor Clássico'}
                            size="small"
                            variant="outlined"
                            sx={{ height: 20, fontSize: '0.7rem' }}
                          />
                        )}
                        {job.status === 'QUEUED' && (
                          <Stack direction="row" alignItems="center" spacing={0.25} sx={{ ml: 'auto' }}>
                            <Typography variant="caption" color="text.secondary">
                              P{job.priority}
                            </Typography>
                            <Tooltip title="Aumentar prioridade">
                              <IconButton
                                size="small"
                                onClick={(e) => {
                                  e.stopPropagation();
                                  changeJobPriority(job.id, Math.min(100, job.priority + 1));
                                }}
                              >
                                <ArrowUpwardIcon sx={{ fontSize: 15 }} />
                              </IconButton>
                            </Tooltip>
                            <Tooltip title="Diminuir prioridade">
                              <IconButton
                                size="small"
                                onClick={(e) => {
                                  e.stopPropagation();
                                  changeJobPriority(job.id, Math.max(1, job.priority - 1));
                                }}
                              >
                                <ArrowDownwardIcon sx={{ fontSize: 15 }} />
                              </IconButton>
                            </Tooltip>
                          </Stack>
                        )}
                      </Stack>

                      <Box>
                        <Stack direction="row" justifyContent="space-between" sx={{ mb: 0.3 }}>
                          <Typography variant="caption" color="text.secondary">
                            {job.extractedQuestionCount} questões
                            {job.totalBatches > 0 ? ` · Bloco ${job.completedBatches}/${job.totalBatches}` : ''}
                          </Typography>
                          <Typography variant="caption" sx={{ fontWeight: 700 }}>
                            {job.progressPercent}%
                          </Typography>
                        </Stack>
                        <LinearProgress
                          variant="determinate"
                          value={Math.max(0, Math.min(100, job.progressPercent))}
                          color={isFailed ? 'error' : isReady ? 'success' : 'secondary'}
                          sx={{ height: 6, borderRadius: 999 }}
                        />
                      </Box>

                      {isReady && (
                        <Button
                          variant="contained"
                          size="small"
                          color="success"
                          startIcon={<RateReviewIcon />}
                          disabled={openingReview}
                          onClick={(e) => {
                            e.stopPropagation();
                            handleOpenReview(job.id);
                          }}
                          fullWidth
                        >
                          Revisar e Salvar Prova
                        </Button>
                      )}
                    </Stack>
                  </Paper>
                );
              })}
            </Stack>
          )}
        </Box>

        {/* Coluna Direita: Questões extraídas em tempo real */}
        <Box sx={{ flex: 1, p: 2.5, overflowY: 'auto', minWidth: 0 }}>
          {!activeSummary ? (
            <Box sx={{ py: 6, textAlign: 'center' }}>
              <Typography color="text.secondary">
                Selecione uma prova na fila para acompanhar as questões extraídas.
              </Typography>
            </Box>
          ) : (
            <Stack spacing={2}>
              <Stack
                direction={{ xs: 'column', sm: 'row' }}
                justifyContent="space-between"
                alignItems={{ xs: 'flex-start', sm: 'center' }}
                spacing={1}
              >
                <Box>
                  <Typography variant="h6" sx={{ fontWeight: 800 }}>
                    {activeSummary.testName} ({activeSummary.year})
                  </Typography>
                  <Typography variant="caption" color="text.secondary">
                    {questions.length} questões extraídas até o momento
                    {activeSummary.totalPages > 0 ? ` · ${activeSummary.totalPages} páginas` : ''}
                    {activeSummary.hasAnswerKey ? ' · Com gabarito anexado' : ''}
                  </Typography>
                </Box>

                <Stack direction="row" spacing={1} alignItems="center">
                  {(activeSummary.status === 'PROCESSING' || activeSummary.status === 'QUEUED') && (
                    <Button
                      variant="outlined"
                      color="error"
                      size="small"
                      startIcon={<CancelOutlinedIcon />}
                      disabled={cancellingJobId === activeSummary.id}
                      onClick={() => handleCancelOrRemove(activeSummary.id)}
                    >
                      {cancellingJobId === activeSummary.id ? 'Cancelando...' : 'Cancelar processamento'}
                    </Button>
                  )}

                  {activeSummary.status === 'READY_FOR_REVIEW' && (
                    <Button
                      variant="contained"
                      color="success"
                      startIcon={<RateReviewIcon />}
                      disabled={openingReview}
                      onClick={() => handleOpenReview(activeSummary.id)}
                    >
                      Revisar e Salvar Prova
                    </Button>
                  )}
                </Stack>
              </Stack>

              {activeSummary.status === 'FAILED' && (
                <Alert severity="error">
                  Não foi possível concluir o processamento desta prova. Tente enviar novamente em instantes.
                </Alert>
              )}

              {activeSummary.extractionEngine === 'legacy' && activeSummary.fallbackReason && (
                <Alert severity="warning">
                  A leitura por IA não estava disponível neste envio, então utilizamos o Leitor Clássico automaticamente.
                </Alert>
              )}

              {loadingDetail && questions.length === 0 ? (
                <Box sx={{ py: 6, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 1.5 }}>
                  <CircularProgress size={28} />
                  <Typography variant="body2" color="text.secondary">
                    Carregando progresso...
                  </Typography>
                </Box>
              ) : questions.length === 0 ? (
                <Box sx={{ py: 6, textAlign: 'center' }}>
                  <AISparkleIcon
                    animated={activeSummary.status === 'PROCESSING'}
                    fontSize="large"
                    sx={{ mb: 1, color: isDark ? '#c4b5fd' : '#7c3aed' }}
                  />
                  <Typography variant="body1" sx={{ fontWeight: 600 }}>
                    {activeSummary.status === 'QUEUED'
                      ? 'Esta prova está aguardando sua vez na fila.'
                      : 'Os primeiros blocos de questões estão sendo analisados...'}
                  </Typography>
                  <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
                    As questões aparecerão aqui automaticamente assim que cada bloco for concluído.
                  </Typography>
                </Box>
              ) : (
                <Stack spacing={1.5}>
                  {questions.map((q, idx) => (
                    <Paper
                      key={`${q.identifier}_${idx}`}
                      variant="outlined"
                      sx={{ p: 2, borderRadius: 2 }}
                    >
                      <Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap" sx={{ mb: 1 }}>
                        <Chip
                          label={
                            q.questionType === 'DISCURSIVE'
                              ? q.identifier || 'Discursiva'
                              : `Questão ${q.identifier || idx + 1}`
                          }
                          size="small"
                          color={q.questionType === 'DISCURSIVE' ? 'secondary' : 'primary'}
                          sx={{ fontWeight: 700 }}
                        />
                        {q.questionType === 'DISCURSIVE' && (
                          <Chip
                            label="Discursiva"
                            size="small"
                            color="secondary"
                            variant="outlined"
                            sx={{ fontWeight: 700 }}
                          />
                        )}
                        {q.section && (
                          <Chip label={q.section} size="small" variant="outlined" />
                        )}
                      </Stack>

                      <FormattedText text={q.enunciado || ''} fontSize="0.95rem" lineHeight={1.6} />

                      {q.alternatives && q.alternatives.length > 0 && (
                        <Stack spacing={0.5} sx={{ mt: 1.5 }}>
                          {q.alternatives.map((alt) => (
                            <Box
                              key={alt.identifier}
                              sx={{
                                display: 'flex',
                                gap: 1,
                                alignItems: 'baseline',
                                px: 1,
                                py: 0.4,
                                borderRadius: 1,
                                bgcolor: isDark ? 'rgba(255,255,255,0.03)' : 'rgba(0,0,0,0.02)',
                              }}
                            >
                              <Typography variant="body2" sx={{ fontWeight: 700, flexShrink: 0 }}>
                                ({alt.identifier})
                              </Typography>
                              <FormattedText text={alt.text || ''} fontSize="0.9rem" inline />
                            </Box>
                          ))}
                        </Stack>
                      )}
                    </Paper>
                  ))}
                </Stack>
              )}
            </Stack>
          )}
        </Box>
      </DialogContent>

      <DialogActions sx={{ px: 2.5, py: 1.5 }}>
        <Button onClick={closeMonitor}>Fechar (continuar em segundo plano)</Button>
      </DialogActions>
    </Dialog>
  );
};
