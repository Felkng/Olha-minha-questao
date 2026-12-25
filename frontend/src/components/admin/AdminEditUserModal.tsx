import React, { useEffect, useState } from 'react';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  TextField,
  Button,
  Box,
  Typography,
  IconButton,
  InputAdornment,
  Divider,
  FormControl,
  InputLabel,
  Select,
  MenuItem,
  FormControlLabel,
  Switch,
  CircularProgress,
  Stack,
  Paper,
} from '@mui/material';
import CloseIcon from '@mui/icons-material/Close';
import Visibility from '@mui/icons-material/Visibility';
import VisibilityOff from '@mui/icons-material/VisibilityOff';
import PersonOutlineIcon from '@mui/icons-material/PersonOutline';
import EmailOutlinedIcon from '@mui/icons-material/EmailOutlined';
import LockOutlinedIcon from '@mui/icons-material/LockOutlined';
import SaveIcon from '@mui/icons-material/Save';
import { updateUser } from '../../services/api';
import { UserSummary, UserUpdateRequest } from '../../types';
import { PALETTE_COLORS } from '../../theme/theme';
import { useNotification } from '../../context/NotificationContext';

interface AdminEditUserModalProps {
  open: boolean;
  user: UserSummary | null;
  onClose: () => void;
  onUpdated: (updatedUser: UserSummary) => void;
}

export const AdminEditUserModal: React.FC<AdminEditUserModalProps> = ({
  open,
  user,
  onClose,
  onUpdated,
}) => {
  const { notifyError, notifySuccess } = useNotification();

  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [role, setRole] = useState<'ADMIN' | 'GENERAL'>('GENERAL');
  const [isBlocked, setIsBlocked] = useState(false);

  const [changePassword, setChangePassword] = useState(false);
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showNewPassword, setShowNewPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);

  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (open && user) {
      setName(user.name || '');
      setEmail(user.email || '');
      setRole(user.role || 'GENERAL');
      setIsBlocked(Boolean(user.isBlocked));
      setChangePassword(false);
      setNewPassword('');
      setConfirmPassword('');
      setShowNewPassword(false);
      setShowConfirmPassword(false);
    }
  }, [open, user]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!user) return;

    const trimmedName = name.trim();
    const trimmedEmail = email.trim();

    if (!trimmedName) {
      notifyError('O nome não pode ficar em branco.');
      return;
    }

    if (!trimmedEmail) {
      notifyError('O e-mail não pode ficar em branco.');
      return;
    }

    const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
    if (!emailRegex.test(trimmedEmail)) {
      notifyError('Informe um endereço de e-mail válido.');
      return;
    }

    const payload: UserUpdateRequest = {
      name: trimmedName,
      email: trimmedEmail,
      role,
      isBlocked,
    };

    if (changePassword) {
      if (!newPassword.trim()) {
        notifyError('Informe a nova senha desejada.');
        return;
      }
      if (newPassword.trim().length < 6) {
        notifyError('A nova senha deve ter no mínimo 6 caracteres.');
        return;
      }
      if (newPassword !== confirmPassword) {
        notifyError('A confirmação da nova senha não confere.');
        return;
      }
      payload.newPassword = newPassword.trim();
    }

    setSaving(true);
    try {
      const updated = await updateUser(user.id, payload);
      notifySuccess(`Informações de ${updated.name} atualizadas com sucesso!`);
      onUpdated(updated);
      onClose();
    } catch (err: any) {
      notifyError(
        err?.response?.data?.message || 'Não foi possível atualizar as informações do usuário.'
      );
    } finally {
      setSaving(false);
    }
  };

  return (
    <Dialog
      open={open}
      onClose={!saving ? onClose : undefined}
      maxWidth="sm"
      fullWidth
      PaperProps={{ sx: { borderRadius: 1, p: 1 } }}
    >
      <form onSubmit={handleSubmit}>
        <DialogTitle
          sx={{
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'center',
            pb: 1,
          }}
        >
          <Box>
            <Typography variant="h6" fontWeight="bold">
              Editar Usuário #{user?.id}
            </Typography>
            <Typography variant="body2" color="text.secondary">
              Altere nome, e-mail, cargo, status ou redefina a senha de acesso
            </Typography>
          </Box>
          <IconButton onClick={onClose} disabled={saving} size="small">
            <CloseIcon />
          </IconButton>
        </DialogTitle>

        <DialogContent dividers sx={{ py: 3 }}>
          <Stack spacing={2.5}>
            <TextField
              label="Nome Completo"
              value={name}
              onChange={(e) => setName(e.target.value)}
              fullWidth
              required
              disabled={saving}
              InputProps={{
                startAdornment: (
                  <InputAdornment position="start">
                    <PersonOutlineIcon color="action" />
                  </InputAdornment>
                ),
              }}
            />

            <TextField
              label="E-mail"
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              fullWidth
              required
              disabled={saving}
              InputProps={{
                startAdornment: (
                  <InputAdornment position="start">
                    <EmailOutlinedIcon color="action" />
                  </InputAdornment>
                ),
              }}
            />

            <FormControl fullWidth disabled={saving}>
              <InputLabel>Cargo</InputLabel>
              <Select
                value={role}
                label="Cargo"
                onChange={(e) => setRole(e.target.value as 'ADMIN' | 'GENERAL')}
              >
                <MenuItem value="GENERAL">Usuário Comum</MenuItem>
                <MenuItem value="ADMIN">Administrador</MenuItem>
              </Select>
            </FormControl>

            <Paper
              elevation={0}
              sx={{
                p: 1.5,
                borderRadius: 1,
                border: '1px solid',
                borderColor: 'divider',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
              }}
            >
              <Box>
                <Typography variant="body2" sx={{ fontWeight: 700 }}>
                  Status da conta: {isBlocked ? 'Bloqueada' : 'Ativa'}
                </Typography>
                <Typography variant="caption" color="text.secondary">
                  {isBlocked
                    ? 'O usuário não conseguirá acessar a plataforma enquanto estiver bloqueado'
                    : 'O usuário pode acessar normalmente a plataforma'}
                </Typography>
              </Box>
              <FormControlLabel
                control={
                  <Switch
                    checked={isBlocked}
                    onChange={(e) => setIsBlocked(e.target.checked)}
                    color="error"
                    disabled={saving}
                  />
                }
                label={isBlocked ? 'Bloqueado' : 'Ativo'}
                sx={{ m: 0 }}
              />
            </Paper>

            <Divider />

            <Box>
              <FormControlLabel
                control={
                  <Switch
                    checked={changePassword}
                    onChange={(e) => {
                      setChangePassword(e.target.checked);
                      if (!e.target.checked) {
                        setNewPassword('');
                        setConfirmPassword('');
                      }
                    }}
                    color="primary"
                    disabled={saving}
                  />
                }
                label={
                  <Typography variant="subtitle2" fontWeight={700}>
                    Alterar senha do usuário
                  </Typography>
                }
              />

              {changePassword && (
                <Stack spacing={2} sx={{ mt: 2 }}>
                  <TextField
                    label="Nova Senha"
                    type={showNewPassword ? 'text' : 'password'}
                    value={newPassword}
                    onChange={(e) => setNewPassword(e.target.value)}
                    fullWidth
                    required
                    disabled={saving}
                    helperText="Mínimo de 6 caracteres"
                    InputProps={{
                      startAdornment: (
                        <InputAdornment position="start">
                          <LockOutlinedIcon color="action" />
                        </InputAdornment>
                      ),
                      endAdornment: (
                        <InputAdornment position="end">
                          <IconButton
                            onClick={() => setShowNewPassword((prev) => !prev)}
                            edge="end"
                            size="small"
                          >
                            {showNewPassword ? <VisibilityOff /> : <Visibility />}
                          </IconButton>
                        </InputAdornment>
                      ),
                    }}
                  />

                  <TextField
                    label="Confirmar Nova Senha"
                    type={showConfirmPassword ? 'text' : 'password'}
                    value={confirmPassword}
                    onChange={(e) => setConfirmPassword(e.target.value)}
                    fullWidth
                    required
                    disabled={saving}
                    InputProps={{
                      startAdornment: (
                        <InputAdornment position="start">
                          <LockOutlinedIcon color="action" />
                        </InputAdornment>
                      ),
                      endAdornment: (
                        <InputAdornment position="end">
                          <IconButton
                            onClick={() => setShowConfirmPassword((prev) => !prev)}
                            edge="end"
                            size="small"
                          >
                            {showConfirmPassword ? <VisibilityOff /> : <Visibility />}
                          </IconButton>
                        </InputAdornment>
                      ),
                    }}
                  />
                </Stack>
              )}
            </Box>
          </Stack>
        </DialogContent>

        <DialogActions sx={{ px: 3, py: 2 }}>
          <Button onClick={onClose} disabled={saving} sx={{ color: 'text.secondary' }}>
            Cancelar
          </Button>
          <Button
            type="submit"
            variant="contained"
            disabled={saving}
            startIcon={saving ? <CircularProgress size={18} color="inherit" /> : <SaveIcon />}
            sx={{
              fontWeight: 700,
              backgroundColor: PALETTE_COLORS.primary,
              color: '#1e1c14',
              '&:hover': { backgroundColor: '#c4a350' },
            }}
          >
            {saving ? 'Salvando...' : 'Salvar Alterações'}
          </Button>
        </DialogActions>
      </form>
    </Dialog>
  );
};
