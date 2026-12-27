import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import { ExamImportJobDetail, ExamImportJobSummary } from '../types';
import {
  cancelOrDeleteExamImportJob,
  completeExamImportJob,
  enqueueExamImportJob,
  EnqueueExamImportPayload,
  getExamImportJobDetail,
  getMyExamImportJobs,
  retryExamImportAnswerKey,
  retryExamImportBatch,
  retryExamImportJob,
  retryExamImportTextualMapping,
  updateExamImportJobPriority,
} from '../services/api';
import { useAuth } from './AuthContext';

interface ExamImportContextValue {
  jobs: ExamImportJobSummary[];
  visibleJobs: ExamImportJobSummary[];
  monitorOpen: boolean;
  selectedJobId: number | null;
  reviewJob: ExamImportJobDetail | null;
  refreshJobs: () => Promise<void>;
  enqueueJob: (payload: EnqueueExamImportPayload) => Promise<ExamImportJobSummary>;
  changeJobPriority: (jobId: number, priority: number) => Promise<void>;
  cancelOrRemoveJob: (jobId: number) => Promise<void>;
  retryJob: (jobId: number, mode?: 'FAILED_ONLY' | 'FULL') => Promise<ExamImportJobSummary>;
  retryBatch: (jobId: number, batchIndex: number) => Promise<ExamImportJobSummary>;
  retryAnswerKey: (jobId: number) => Promise<ExamImportJobSummary>;
  retryTextualMapping: (jobId: number) => Promise<ExamImportJobSummary>;
  markJobCompleted: (jobId: number, createdTestId?: number | null) => Promise<void>;
  openMonitor: (jobId?: number) => void;
  closeMonitor: () => void;
  openReviewForJob: (jobId: number) => Promise<void>;
  closeReviewWizard: () => void;
}

const ExamImportContext = createContext<ExamImportContextValue | undefined>(undefined);

export const ExamImportProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const { user } = useAuth();
  const [jobs, setJobs] = useState<ExamImportJobSummary[]>([]);
  const [monitorOpen, setMonitorOpen] = useState(false);
  const [selectedJobId, setSelectedJobId] = useState<number | null>(null);
  const [reviewJob, setReviewJob] = useState<ExamImportJobDetail | null>(null);

  const refreshJobs = useCallback(async () => {
    if (!user) {
      setJobs([]);
      return;
    }
    try {
      const list = await getMyExamImportJobs();
      setJobs(list);
    } catch (err) {
      console.error('Erro ao consultar fila de processamento de provas:', err);
    }
  }, [user]);

  useEffect(() => {
    refreshJobs();
  }, [refreshJobs]);

  const hasActiveJobs = useMemo(
    () => jobs.some((j) => j.status === 'QUEUED' || j.status === 'PROCESSING'),
    [jobs]
  );

  useEffect(() => {
    if (!user || (!hasActiveJobs && !monitorOpen)) {
      return;
    }
    const timer = window.setInterval(() => {
      refreshJobs();
    }, 2500);
    return () => window.clearInterval(timer);
  }, [user, hasActiveJobs, monitorOpen, refreshJobs]);

  const visibleJobs = useMemo(
    () =>
      jobs.filter(
        (j) =>
          j.status === 'PROCESSING' ||
          j.status === 'QUEUED' ||
          j.status === 'READY_FOR_REVIEW' ||
          j.status === 'FAILED'
      ),
    [jobs]
  );

  const enqueueJob = useCallback(
    async (payload: EnqueueExamImportPayload) => {
      const created = await enqueueExamImportJob(payload);
      setJobs((prev) => [created, ...prev.filter((j) => j.id !== created.id)]);
      setSelectedJobId(created.id);
      return created;
    },
    []
  );

  const changeJobPriority = useCallback(
    async (jobId: number, priority: number) => {
      await updateExamImportJobPriority(jobId, priority);
      await refreshJobs();
    },
    [refreshJobs]
  );

  const cancelOrRemoveJob = useCallback(
    async (jobId: number) => {
      await cancelOrDeleteExamImportJob(jobId);
      setJobs((prev) => prev.filter((j) => j.id !== jobId));
      setSelectedJobId((prev) => (prev === jobId ? null : prev));
    },
    []
  );

  const retryJob = useCallback(
    async (jobId: number, mode: 'FAILED_ONLY' | 'FULL' = 'FAILED_ONLY') => {
      const updated = await retryExamImportJob(jobId, mode);
      setJobs((prev) => [updated, ...prev.filter((j) => j.id !== updated.id)]);
      return updated;
    },
    []
  );

  const retryBatch = useCallback(
    async (jobId: number, batchIndex: number) => {
      const updated = await retryExamImportBatch(jobId, batchIndex);
      setJobs((prev) => [updated, ...prev.filter((j) => j.id !== updated.id)]);
      return updated;
    },
    []
  );

  const retryAnswerKey = useCallback(
    async (jobId: number) => {
      const updated = await retryExamImportAnswerKey(jobId);
      setJobs((prev) => [updated, ...prev.filter((j) => j.id !== updated.id)]);
      return updated;
    },
    []
  );

  const retryTextualMapping = useCallback(
    async (jobId: number) => {
      const updated = await retryExamImportTextualMapping(jobId);
      setJobs((prev) => [updated, ...prev.filter((j) => j.id !== updated.id)]);
      return updated;
    },
    []
  );

  const markJobCompleted = useCallback(
    async (jobId: number, createdTestId?: number | null) => {
      await completeExamImportJob(jobId, createdTestId);
      setReviewJob(null);
      await refreshJobs();
    },
    [refreshJobs]
  );

  const openMonitor = useCallback((jobId?: number) => {
    if (jobId !== undefined) {
      setSelectedJobId(jobId);
    }
    setMonitorOpen(true);
  }, []);

  const closeMonitor = useCallback(() => {
    setMonitorOpen(false);
  }, []);

  const openReviewForJob = useCallback(async (jobId: number) => {
    const detail = await getExamImportJobDetail(jobId);
    setMonitorOpen(false);
    setReviewJob(detail);
  }, []);

  const closeReviewWizard = useCallback(() => {
    setReviewJob(null);
  }, []);

  const value = useMemo<ExamImportContextValue>(
    () => ({
      jobs,
      visibleJobs,
      monitorOpen,
      selectedJobId,
      reviewJob,
      refreshJobs,
      enqueueJob,
      changeJobPriority,
      cancelOrRemoveJob,
      retryJob,
      retryBatch,
      retryAnswerKey,
      retryTextualMapping,
      markJobCompleted,
      openMonitor,
      closeMonitor,
      openReviewForJob,
      closeReviewWizard,
    }),
    [
      jobs,
      visibleJobs,
      monitorOpen,
      selectedJobId,
      reviewJob,
      refreshJobs,
      enqueueJob,
      changeJobPriority,
      cancelOrRemoveJob,
      retryJob,
      retryBatch,
      retryAnswerKey,
      retryTextualMapping,
      markJobCompleted,
      openMonitor,
      closeMonitor,
      openReviewForJob,
      closeReviewWizard,
    ]
  );

  return <ExamImportContext.Provider value={value}>{children}</ExamImportContext.Provider>;
};

export const useExamImport = (): ExamImportContextValue => {
  const ctx = useContext(ExamImportContext);
  if (!ctx) {
    throw new Error('useExamImport must be used within an ExamImportProvider');
  }
  return ctx;
};
