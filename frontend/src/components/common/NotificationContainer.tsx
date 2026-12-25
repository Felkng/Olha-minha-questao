import React, { useEffect, useRef, useState } from 'react';
import {
  Box,
  IconButton,
  Paper,
  Stack,
  Typography,
  useTheme,
} from '@mui/material';
import CloseIcon from '@mui/icons-material/Close';
import CheckCircleOutlineIcon from '@mui/icons-material/CheckCircleOutline';
import ErrorOutlineIcon from '@mui/icons-material/ErrorOutline';
import NotificationsNoneIcon from '@mui/icons-material/NotificationsNone';
import {
  NotificationItem,
  useNotification,
} from '../../context/NotificationContext';
import { useExamImport } from '../../context/ExamImportContext';
import { useAppTheme } from '../../theme/ThemeContext';

interface NotificationToastProps {
  item: NotificationItem;
  onDismiss: (id: string) => void;
}

const NotificationToast: React.FC<NotificationToastProps> = ({ item, onDismiss }) => {
  const theme = useTheme();
  const { mode } = useAppTheme();
  const isDark = mode === 'dark';

  const [progress, setProgress] = useState(100);
  const pausedRef = useRef(false);
  const remainingRef = useRef(item.durationMs);
  const lastFrameRef = useRef<number | null>(null);
  const dismissedRef = useRef(false);

  useEffect(() => {
    remainingRef.current = item.durationMs;
    lastFrameRef.current = null;
    dismissedRef.current = false;

    let rafId = 0;

    const tick = (now: number) => {
      if (dismissedRef.current) return;

      if (lastFrameRef.current !== null && !pausedRef.current) {
        const delta = now - lastFrameRef.current;
        remainingRef.current = Math.max(0, remainingRef.current - delta);
        const pct = (remainingRef.current / item.durationMs) * 100;
        setProgress(pct);

        if (remainingRef.current <= 0) {
          dismissedRef.current = true;
          onDismiss(item.id);
          return;
        }
      }

      lastFrameRef.current = now;
      rafId = window.requestAnimationFrame(tick);
    };

    rafId = window.requestAnimationFrame(tick);
    return () => {
      window.cancelAnimationFrame(rafId);
    };
  }, [item.id, item.durationMs, onDismiss]);

  const mainColor = theme.palette[item.type].main;

  const renderIcon = () => {
    const iconSx = { fontSize: 20, color: mainColor, flexShrink: 0, mt: 0.1 };
    if (item.type === 'success') {
      return <CheckCircleOutlineIcon sx={iconSx} />;
    }
    if (item.type === 'error') {
      return <ErrorOutlineIcon sx={iconSx} />;
    }
    return <NotificationsNoneIcon sx={iconSx} />;
  };

  return (
    <Paper
      elevation={8}
      role={item.type === 'error' ? 'alert' : 'status'}
      onMouseEnter={() => {
        pausedRef.current = true;
      }}
      onMouseLeave={() => {
        pausedRef.current = false;
      }}
      sx={{
        position: 'relative',
        overflow: 'hidden',
        width: { xs: 'calc(100vw - 32px)', sm: 376 },
        borderRadius: 1,
        border: '1px solid',
        borderColor: 'divider',
        bgcolor: isDark ? 'rgba(26, 30, 38, 0.97)' : 'rgba(255, 255, 255, 0.98)',
        backdropFilter: 'blur(8px)',
        boxShadow: isDark
          ? '0 10px 28px rgba(0, 0, 0, 0.5)'
          : '0 10px 28px rgba(0, 0, 0, 0.12)',
        animation: 'omqToastSlideIn 0.22s ease-out',
        '@keyframes omqToastSlideIn': {
          from: {
            opacity: 0,
            transform: 'translateX(24px)',
          },
          to: {
            opacity: 1,
            transform: 'translateX(0)',
          },
        },
      }}
    >
      <Stack
        direction="row"
        alignItems="flex-start"
        spacing={1.25}
        sx={{ px: 2, pt: 1.5, pb: 1.75 }}
      >
        {renderIcon()}
        <Typography
          variant="body2"
          sx={{
            flex: 1,
            minWidth: 0,
            fontWeight: 600,
            lineHeight: 1.45,
            color: 'text.primary',
            wordBreak: 'break-word',
          }}
        >
          {item.message}
        </Typography>
        <IconButton
          size="small"
          aria-label="Fechar notificação"
          onClick={() => {
            dismissedRef.current = true;
            onDismiss(item.id);
          }}
          sx={{
            p: 0.35,
            mt: -0.25,
            mr: -0.5,
            color: 'text.secondary',
            '&:hover': {
              color: 'text.primary',
              bgcolor: isDark ? 'rgba(255, 255, 255, 0.08)' : 'rgba(0, 0, 0, 0.06)',
            },
          }}
        >
          <CloseIcon sx={{ fontSize: 17 }} />
        </IconButton>
      </Stack>

      {/* Automatic countdown slider */}
      <Box
        sx={{
          width: '100%',
          height: 4,
          bgcolor: isDark ? 'rgba(255, 255, 255, 0.08)' : 'rgba(0, 0, 0, 0.07)',
        }}
      >
        <Box
          sx={{
            height: '100%',
            width: `${Math.max(0, Math.min(100, progress))}%`,
            bgcolor: mainColor,
            transition: 'none',
          }}
        />
      </Box>
    </Paper>
  );
};

export const NotificationContainer: React.FC = () => {
  const { notifications, dismissNotification } = useNotification();
  const { visibleJobs, monitorOpen } = useExamImport();

  if (notifications.length === 0) {
    return null;
  }

  const floatingWidgetVisible = visibleJobs.length > 0 && !monitorOpen;

  return (
    <Stack
      spacing={1.25}
      sx={{
        position: 'fixed',
        bottom: floatingWidgetVisible ? 152 : 24,
        right: { xs: 16, sm: 24 },
        zIndex: 1500,
        pointerEvents: 'none',
        transition: 'bottom 0.2s ease',
        '& > *': {
          pointerEvents: 'auto',
        },
      }}
    >
      {notifications.map((item) => (
        <NotificationToast
          key={item.id}
          item={item}
          onDismiss={dismissNotification}
        />
      ))}
    </Stack>
  );
};
