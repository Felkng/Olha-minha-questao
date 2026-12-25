import React, { createContext, useCallback, useContext, useMemo, useRef, useState } from 'react';

export type NotificationType = 'success' | 'primary' | 'error';

export interface NotificationItem {
  id: string;
  message: string;
  type: NotificationType;
  durationMs: number;
}

interface NotificationContextValue {
  notifications: NotificationItem[];
  notify: (message: string, type?: NotificationType, durationMs?: number) => void;
  notifySuccess: (message: string, durationMs?: number) => void;
  notifyPrimary: (message: string, durationMs?: number) => void;
  notifyError: (message: string, durationMs?: number) => void;
  dismissNotification: (id: string) => void;
}

const MAX_NOTIFICATIONS = 4;
const DEFAULT_DURATIONS: Record<NotificationType, number> = {
  success: 4000,
  primary: 4000,
  error: 5000,
};

const NotificationContext = createContext<NotificationContextValue | undefined>(undefined);

export const NotificationProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const idCounterRef = useRef(0);

  const dismissNotification = useCallback((id: string) => {
    setNotifications((prev) => prev.filter((item) => item.id !== id));
  }, []);

  const notify = useCallback(
    (message: string, type: NotificationType = 'primary', durationMs?: number) => {
      const trimmed = message?.trim();
      if (!trimmed) return;
      idCounterRef.current += 1;
      const id = `notif-${Date.now()}-${idCounterRef.current}`;
      const duration = durationMs ?? DEFAULT_DURATIONS[type];

      setNotifications((prev) => {
        const next: NotificationItem[] = [
          ...prev,
          { id, message: trimmed, type, durationMs: Math.max(1000, duration) },
        ];
        if (next.length > MAX_NOTIFICATIONS) {
          return next.slice(next.length - MAX_NOTIFICATIONS);
        }
        return next;
      });
    },
    []
  );

  const notifySuccess = useCallback(
    (message: string, durationMs?: number) => notify(message, 'success', durationMs),
    [notify]
  );

  const notifyPrimary = useCallback(
    (message: string, durationMs?: number) => notify(message, 'primary', durationMs),
    [notify]
  );

  const notifyError = useCallback(
    (message: string, durationMs?: number) => notify(message, 'error', durationMs),
    [notify]
  );

  const value = useMemo<NotificationContextValue>(
    () => ({
      notifications,
      notify,
      notifySuccess,
      notifyPrimary,
      notifyError,
      dismissNotification,
    }),
    [notifications, notify, notifySuccess, notifyPrimary, notifyError, dismissNotification]
  );

  return (
    <NotificationContext.Provider value={value}>
      {children}
    </NotificationContext.Provider>
  );
};

export const useNotification = (): NotificationContextValue => {
  const ctx = useContext(NotificationContext);
  if (!ctx) {
    throw new Error('useNotification must be used within a NotificationProvider');
  }
  return ctx;
};
