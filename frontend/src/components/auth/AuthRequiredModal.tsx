import React from 'react';
import {
  Box,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  IconButton,
  Stack,
  Typography,
} from '@mui/material';
import CloseIcon from '@mui/icons-material/Close';
import LockOutlinedIcon from '@mui/icons-material/LockOutlined';
import LoginIcon from '@mui/icons-material/Login';
import PersonAddAlt1Icon from '@mui/icons-material/PersonAddAlt1';
import { PALETTE_COLORS } from '../../theme/theme';

interface AuthRequiredModalProps {
  open: boolean;
  actionLabel: string;
  onClose: () => void;
  onLoginClick: () => void;
  onRegisterClick: () => void;
}

export const AuthRequiredModal: React.FC<AuthRequiredModalProps> = ({
  open,
  actionLabel,
  onClose,
  onLoginClick,
  onRegisterClick,
}) => {
  return (
    <Dialog
      open={open}
      onClose={onClose}
      maxWidth="xs"
      fullWidth
      PaperProps={{ sx: { borderRadius: 1, p: 0.5 } }}
    >
      <DialogTitle
        sx={{
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          pb: 1,
        }}
      >
        <Stack direction="row" spacing={1.25} alignItems="center">
          <Box
            sx={{
              width: 36,
              height: 36,
              borderRadius: 1,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              bgcolor: 'rgba(217, 183, 99, 0.16)',
              color: PALETTE_COLORS.primary,
            }}
          >
            <LockOutlinedIcon fontSize="small" />
          </Box>
          <Typography variant="h6" sx={{ fontWeight: 800 }}>
            Faça login para continuar
          </Typography>
        </Stack>
        <IconButton size="small" onClick={onClose} aria-label="Fechar">
          <CloseIcon fontSize="small" />
        </IconButton>
      </DialogTitle>

      <DialogContent dividers sx={{ py: 2.5 }}>
        <Typography variant="body2" color="text.secondary" sx={{ lineHeight: 1.6 }}>
          Para{' '}
          <Box component="span" sx={{ fontWeight: 700, color: 'text.primary' }}>
            {actionLabel}
          </Box>
          , entre na sua conta ou crie uma conta gratuita na plataforma.
        </Typography>

        <Stack spacing={1.5} sx={{ mt: 2.5 }}>
          <Button
            variant="contained"
            fullWidth
            startIcon={<LoginIcon />}
            onClick={onLoginClick}
            sx={{
              fontWeight: 700,
              py: 1.1,
              backgroundColor: PALETTE_COLORS.primary,
              color: '#1e1c14',
              '&:hover': { backgroundColor: '#c4a350' },
            }}
          >
            Entrar na minha conta
          </Button>
          <Button
            variant="outlined"
            fullWidth
            startIcon={<PersonAddAlt1Icon />}
            onClick={onRegisterClick}
            sx={{
              fontWeight: 700,
              py: 1.1,
              borderColor: 'divider',
              color: 'text.primary',
              '&:hover': { borderColor: PALETTE_COLORS.primary },
            }}
          >
            Criar conta gratuita
          </Button>
        </Stack>
      </DialogContent>

      <DialogActions sx={{ px: 2.5, py: 1.5 }}>
        <Button onClick={onClose} sx={{ color: 'text.secondary', fontWeight: 600 }}>
          Agora não
        </Button>
      </DialogActions>
    </Dialog>
  );
};
