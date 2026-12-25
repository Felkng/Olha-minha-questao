import React, { useEffect, useState } from 'react';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  Button,
  TextField,
  Stack,
  FormControl,
  InputLabel,
  Select,
  MenuItem,
  Switch,
  FormControlLabel,
  Box,
  Paper,
  Typography,
  IconButton,
  Tooltip,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import { Area, Origin } from '../../types';
import { createTest, getAreas, getOrigins } from '../../services/api';
import { PALETTE_COLORS } from '../../theme/theme';
import { useNotification } from '../../context/NotificationContext';
import { useAuth } from '../../context/AuthContext';
import { CreateOriginModal } from './CreateOriginModal';
import { CreateAreaModal } from './CreateAreaModal';

interface CreateTestModalProps {
  open: boolean;
  onClose: () => void;
  onCreated?: () => void;
}

export const CreateTestModal: React.FC<CreateTestModalProps> = ({
  open,
  onClose,
  onCreated,
}) => {
  const { notifyError, notifySuccess } = useNotification();
  const { requireAuth } = useAuth();
  const [name, setName] = useState('');
  const [year, setYear] = useState<number | ''>(new Date().getFullYear());
  const [originId, setOriginId] = useState<number | ''>('');
  const [areaId, setAreaId] = useState<number | ''>('');
  const [description, setDescription] = useState('');
  const [isPublic, setIsPublic] = useState(true);

  const [origins, setOrigins] = useState<Origin[]>([]);
  const [areas, setAreas] = useState<Area[]>([]);
  const [loading, setLoading] = useState(false);
  const [openCreateOrigin, setOpenCreateOrigin] = useState(false);
  const [openCreateArea, setOpenCreateArea] = useState(false);

  useEffect(() => {
    if (open) {
      loadOptions();
    }
  }, [open]);

  const loadOptions = async () => {
    try {
      const [oList, aList] = await Promise.all([getOrigins(), getAreas()]);
      setOrigins(oList);
      setAreas(aList);
    } catch (err) {
      console.error('Erro ao carregar opções:', err);
    }
  };

  const handleSubmit = async () => {
    if (!name.trim() || !year || !originId || !areaId) return;
    setLoading(true);
    try {
      await createTest({
        name: name.trim(),
        year: Number(year),
        originId: Number(originId),
        areaId: Number(areaId),
        description: description.trim(),
        isPublic,
      });
      setName('');
      setDescription('');
      setOriginId('');
      setAreaId('');
      setIsPublic(true);
      notifySuccess('Prova cadastrada com sucesso!');
      onClose();
      if (onCreated) onCreated();
    } catch (err: any) {
      console.error('Erro ao criar prova:', err);
      notifyError(err.response?.data?.message || 'Erro ao cadastrar a prova.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <>
    <Dialog open={open} onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle sx={{ fontWeight: 800 }}>Cadastrar Nova Prova / Simulado</DialogTitle>
      <DialogContent dividers>
        <Stack spacing={2} sx={{ mt: 1 }}>
          <TextField
            label="Nome da Prova (ex: ENEM 2024 - Caderno Azul)"
            value={name}
            onChange={(e) => setName(e.target.value)}
            fullWidth
            required
            size="small"
          />

          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField
              label="Ano"
              type="number"
              value={year}
              onChange={(e) => setYear(e.target.value ? Number(e.target.value) : '')}
              fullWidth
              required
              size="small"
            />

            <Box sx={{ display: 'flex', gap: 0.5, flex: 1, width: '100%', alignItems: 'center' }}>
              <FormControl fullWidth required size="small">
                <InputLabel>Banca</InputLabel>
                <Select
                  value={originId}
                  label="Banca"
                  onChange={(e) => setOriginId(e.target.value as number)}
                >
                  {origins.map((o) => (
                    <MenuItem key={o.id} value={o.id}>
                      {o.name}
                    </MenuItem>
                  ))}
                </Select>
              </FormControl>
              <Tooltip title="Cadastrar nova Banca">
                <IconButton
                  color="primary"
                  onClick={() => requireAuth('cadastrar uma banca', () => setOpenCreateOrigin(true))}
                  sx={{ border: '1px solid', borderColor: 'divider', borderRadius: 1, p: '7px' }}
                >
                  <AddIcon fontSize="small" />
                </IconButton>
              </Tooltip>
            </Box>

            <Box sx={{ display: 'flex', gap: 0.5, flex: 1, width: '100%', alignItems: 'center' }}>
              <FormControl fullWidth required size="small">
                <InputLabel>Área</InputLabel>
                <Select
                  value={areaId}
                  label="Área"
                  onChange={(e) => setAreaId(e.target.value as number)}
                >
                  {areas.map((a) => (
                    <MenuItem key={a.id} value={a.id}>
                      {a.name}
                    </MenuItem>
                  ))}
                </Select>
              </FormControl>
              <Tooltip title="Cadastrar nova Área">
                <IconButton
                  color="primary"
                  onClick={() => requireAuth('cadastrar uma área', () => setOpenCreateArea(true))}
                  sx={{ border: '1px solid', borderColor: 'divider', borderRadius: 1, p: '7px' }}
                >
                  <AddIcon fontSize="small" />
                </IconButton>
              </Tooltip>
            </Box>
          </Stack>

          <TextField
            label="Descrição (opcional)"
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            fullWidth
            multiline
            rows={3}
            size="small"
          />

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
                Visibilidade: {isPublic ? 'Pública' : 'Privada'}
              </Typography>
              <Typography variant="caption" sx={{ color: 'text.secondary' }}>
                {isPublic
                  ? 'Visível para todos os usuários da plataforma'
                  : 'Visível apenas para você'}
              </Typography>
            </Box>
            <FormControlLabel
              control={
                <Switch
                  checked={isPublic}
                  onChange={(e) => setIsPublic(e.target.checked)}
                  color="primary"
                />
              }
              label={isPublic ? 'Pública' : 'Privada'}
              sx={{ m: 0 }}
            />
          </Paper>
        </Stack>
      </DialogContent>
      <DialogActions sx={{ p: 2 }}>
        <Button onClick={onClose} sx={{ color: 'text.secondary' }}>
          Cancelar
        </Button>
        <Button
          variant="contained"
          onClick={handleSubmit}
          disabled={!name.trim() || !year || !originId || !areaId || loading}
          sx={{ fontWeight: 700, backgroundColor: PALETTE_COLORS.primary }}
        >
          {loading ? 'Salvando...' : 'Cadastrar Prova'}
        </Button>
      </DialogActions>
    </Dialog>

    <CreateOriginModal
      open={openCreateOrigin}
      onClose={() => setOpenCreateOrigin(false)}
      onCreated={(newOrigin) => {
        if (newOrigin) {
          setOrigins((prev) => [...prev, newOrigin]);
          setOriginId(newOrigin.id);
        }
        setOpenCreateOrigin(false);
      }}
    />

    <CreateAreaModal
      open={openCreateArea}
      onClose={() => setOpenCreateArea(false)}
      onCreated={(newArea) => {
        if (newArea) {
          setAreas((prev) => [...prev, newArea]);
          setAreaId(newArea.id);
        }
        setOpenCreateArea(false);
      }}
    />
    </>
  );
};
