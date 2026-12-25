import React, { useState } from 'react';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  Button,
  TextField,
  Stack,
} from '@mui/material';
import { createArea } from '../../services/api';
import { PALETTE_COLORS } from '../../theme/theme';
import { Area } from '../../types';
import { useNotification } from '../../context/NotificationContext';

interface CreateAreaModalProps {
  open: boolean;
  onClose: () => void;
  onCreated?: (area?: Area) => void;
}

export const CreateAreaModal: React.FC<CreateAreaModalProps> = ({
  open,
  onClose,
  onCreated,
}) => {
  const { notifySuccess, notifyError } = useNotification();
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [loading, setLoading] = useState(false);

  const handleSubmit = async () => {
    if (!name.trim()) return;
    setLoading(true);
    try {
      const created = await createArea({ name: name.trim(), description: description.trim() });
      setName('');
      setDescription('');
      notifySuccess('Área cadastrada com sucesso!');
      onClose();
      if (onCreated) onCreated(created);
    } catch (err: any) {
      console.error('Erro ao criar área:', err);
      notifyError(err?.response?.data?.message || 'Não foi possível cadastrar a área.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <Dialog open={open} onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle sx={{ fontWeight: 800 }}>Cadastrar Nova Área do Conhecimento</DialogTitle>
      <DialogContent dividers>
        <Stack spacing={2} sx={{ mt: 1 }}>
          <TextField
            label="Nome da Área (ex: Ciências da Natureza, Exatas)"
            value={name}
            onChange={(e) => setName(e.target.value)}
            fullWidth
            required
          />
          <TextField
            label="Descrição (opcional)"
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            fullWidth
            multiline
            rows={3}
          />
        </Stack>
      </DialogContent>
      <DialogActions sx={{ p: 2 }}>
        <Button onClick={onClose} sx={{ color: 'text.secondary' }}>
          Cancelar
        </Button>
        <Button
          variant="contained"
          onClick={handleSubmit}
          disabled={!name.trim() || loading}
          sx={{ fontWeight: 700, backgroundColor: PALETTE_COLORS.primary }}
        >
          {loading ? 'Salvando...' : 'Cadastrar Área'}
        </Button>
      </DialogActions>
    </Dialog>
  );
};
