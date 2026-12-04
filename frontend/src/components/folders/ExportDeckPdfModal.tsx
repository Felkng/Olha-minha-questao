import React, { useEffect, useState } from 'react';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  Button,
  Stack,
  Typography,
  FormControl,
  FormLabel,
  RadioGroup,
  FormControlLabel,
  Radio,
  Switch,
  Box,
  Chip,
  Alert,
  CircularProgress,
  Divider,
} from '@mui/material';
import PictureAsPdfIcon from '@mui/icons-material/PictureAsPdf';
import DownloadIcon from '@mui/icons-material/Download';
import { Folder } from '../../types';
import { exportFlashcardDeckPdf } from '../../services/api';
import { PALETTE_COLORS } from '../../theme/theme';

export interface ActiveDeckFilters {
  areaId?: number | '';
  subjectId?: number | '';
  search?: string;
}

interface ExportDeckPdfModalProps {
  open: boolean;
  folder: Folder | null;
  cardCount?: number;
  activeFilters?: ActiveDeckFilters;
  onClose: () => void;
}

export const ExportDeckPdfModal: React.FC<ExportDeckPdfModalProps> = ({
  open,
  folder,
  cardCount,
  activeFilters,
  onClose,
}) => {
  const [groupBy, setGroupBy] = useState<'AREA_SUBJECT' | 'NONE'>('AREA_SUBJECT');
  const [layout, setLayout] = useState<'SUMMARY' | 'COMPACT'>('SUMMARY');
  const [includeToc, setIncludeToc] = useState<boolean>(true);
  const [includeAnswers, setIncludeAnswers] = useState<boolean>(true);
  const [includeMetadata, setIncludeMetadata] = useState<boolean>(true);
  const [applyActiveFilters, setApplyActiveFilters] = useState<boolean>(true);

  const [exporting, setExporting] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);

  const hasActiveFilters = Boolean(
    activeFilters?.areaId || activeFilters?.subjectId || activeFilters?.search?.trim()
  );

  useEffect(() => {
    if (open) {
      setError(null);
      setApplyActiveFilters(hasActiveFilters);
    }
  }, [open, hasActiveFilters]);

  const handleExport = async () => {
    if (!folder) return;
    setExporting(true);
    setError(null);

    try {
      await exportFlashcardDeckPdf(folder.id, folder.name, {
        groupBy,
        layout,
        includeToc: groupBy === 'AREA_SUBJECT' ? includeToc : false,
        includeAnswers,
        includeMetadata,
        areaId: applyActiveFilters && hasActiveFilters ? activeFilters?.areaId : undefined,
        subjectId: applyActiveFilters && hasActiveFilters ? activeFilters?.subjectId : undefined,
        search: applyActiveFilters && hasActiveFilters ? activeFilters?.search : undefined,
      });
      onClose();
    } catch (err) {
      console.error('Erro ao exportar deck em PDF:', err);
      setError('Não foi possível gerar o PDF do deck. Tente novamente em instantes.');
    } finally {
      setExporting(false);
    }
  };

  const displayCount = cardCount ?? folder?.flashcardCount ?? 0;

  return (
    <Dialog open={open} onClose={exporting ? undefined : onClose} maxWidth="sm" fullWidth>
      <DialogTitle sx={{ display: 'flex', alignItems: 'center', gap: 1.2, fontWeight: 800 }}>
        <PictureAsPdfIcon sx={{ color: PALETTE_COLORS.danger }} />
        Exportar Resumo em PDF
      </DialogTitle>

      <DialogContent dividers>
        {folder && (
          <Stack spacing={2.5}>
            {/* Resumo do Deck */}
            <Box
              sx={{
                p: 2,
                borderRadius: 2,
                border: '1px solid',
                borderColor: 'divider',
                borderLeft: `5px solid ${folder.color || PALETTE_COLORS.primary}`,
                backgroundColor: 'action.hover',
              }}
            >
              <Stack direction="row" justifyContent="space-between" alignItems="center" spacing={1}>
                <Typography variant="subtitle1" sx={{ fontWeight: 800, wordBreak: 'break-word' }}>
                  {folder.name}
                </Typography>
                <Chip
                  size="small"
                  label={`${displayCount} ${displayCount === 1 ? 'card' : 'cards'}`}
                  sx={{
                    fontWeight: 700,
                    backgroundColor: `${folder.color || PALETTE_COLORS.primary}25`,
                    color: folder.color || PALETTE_COLORS.primary,
                    flexShrink: 0,
                  }}
                />
              </Stack>
              {folder.description && (
                <Typography variant="body2" sx={{ color: 'text.secondary', mt: 0.5 }}>
                  {folder.description}
                </Typography>
              )}
            </Box>

            {error && (
              <Alert severity="error" sx={{ borderRadius: 2 }}>
                {error}
              </Alert>
            )}

            {/* Organização */}
            <FormControl component="fieldset">
              <FormLabel sx={{ fontWeight: 700, mb: 0.5, color: 'text.primary' }}>
                Organização do documento
              </FormLabel>
              <RadioGroup
                value={groupBy}
                onChange={(e) => setGroupBy(e.target.value as 'AREA_SUBJECT' | 'NONE')}
              >
                <FormControlLabel
                  value="AREA_SUBJECT"
                  control={<Radio size="small" />}
                  label={
                    <Box>
                      <Typography variant="body2" sx={{ fontWeight: 600 }}>
                        Agrupado por Área e Matéria (Recomendado)
                      </Typography>
                      <Typography variant="caption" sx={{ color: 'text.secondary' }}>
                        Separa os flashcards em seções organizadas por área e matéria para facilitar a revisão.
                      </Typography>
                    </Box>
                  }
                />
                <FormControlLabel
                  value="NONE"
                  control={<Radio size="small" />}
                  label={
                    <Box>
                      <Typography variant="body2" sx={{ fontWeight: 600 }}>
                        Ordem atual do deck
                      </Typography>
                      <Typography variant="caption" sx={{ color: 'text.secondary' }}>
                        Lista todos os flashcards na sequência exibida no deck, mantendo os badges de área e matéria.
                      </Typography>
                    </Box>
                  }
                />
              </RadioGroup>
            </FormControl>

            <Divider />

            {/* Layout */}
            <FormControl component="fieldset">
              <FormLabel sx={{ fontWeight: 700, mb: 0.5, color: 'text.primary' }}>
                Estilo visual
              </FormLabel>
              <RadioGroup
                value={layout}
                onChange={(e) => setLayout(e.target.value as 'SUMMARY' | 'COMPACT')}
              >
                <FormControlLabel
                  value="SUMMARY"
                  control={<Radio size="small" />}
                  label={
                    <Box>
                      <Typography variant="body2" sx={{ fontWeight: 600 }}>
                        Apostila / Resumo
                      </Typography>
                      <Typography variant="caption" sx={{ color: 'text.secondary' }}>
                        Pergunta em destaque com resposta logo abaixo e espaçamento confortável para leitura.
                      </Typography>
                    </Box>
                  }
                />
                <FormControlLabel
                  value="COMPACT"
                  control={<Radio size="small" />}
                  label={
                    <Box>
                      <Typography variant="body2" sx={{ fontWeight: 600 }}>
                        Compacto
                      </Typography>
                      <Typography variant="caption" sx={{ color: 'text.secondary' }}>
                        Fonte e margens reduzidas para encaixar mais flashcards por página e economizar impressão.
                      </Typography>
                    </Box>
                  }
                />
              </RadioGroup>
            </FormControl>

            <Divider />

            {/* Opções adicionais */}
            <Stack spacing={0.5}>
              <Typography variant="subtitle2" sx={{ fontWeight: 700, mb: 0.5 }}>
                Conteúdo incluído
              </Typography>

              <FormControlLabel
                control={
                  <Switch
                    checked={groupBy === 'AREA_SUBJECT' && includeToc}
                    onChange={(e) => setIncludeToc(e.target.checked)}
                    disabled={groupBy !== 'AREA_SUBJECT'}
                    size="small"
                  />
                }
                label={
                  <Typography variant="body2" sx={{ color: groupBy !== 'AREA_SUBJECT' ? 'text.disabled' : 'text.primary' }}>
                    Incluir sumário de Áreas e Matérias no início
                  </Typography>
                }
              />

              <FormControlLabel
                control={
                  <Switch
                    checked={includeAnswers}
                    onChange={(e) => setIncludeAnswers(e.target.checked)}
                    size="small"
                  />
                }
                label={
                  <Typography variant="body2">
                    Incluir respostas (desmarque para folha de revisão somente com perguntas)
                  </Typography>
                }
              />

              <FormControlLabel
                control={
                  <Switch
                    checked={includeMetadata}
                    onChange={(e) => setIncludeMetadata(e.target.checked)}
                    size="small"
                  />
                }
                label={
                  <Typography variant="body2">
                    Incluir autor e data de atualização
                  </Typography>
                }
              />

              {hasActiveFilters && (
                <FormControlLabel
                  control={
                    <Switch
                      checked={applyActiveFilters}
                      onChange={(e) => setApplyActiveFilters(e.target.checked)}
                      size="small"
                    />
                  }
                  label={
                    <Typography variant="body2" sx={{ fontWeight: 600, color: PALETTE_COLORS.primary }}>
                      Exportar apenas os flashcards dos filtros ativos na tela
                    </Typography>
                  }
                />
              )}
            </Stack>
          </Stack>
        )}
      </DialogContent>

      <DialogActions sx={{ px: 3, py: 2 }}>
        <Button onClick={onClose} disabled={exporting} sx={{ fontWeight: 600 }}>
          Cancelar
        </Button>
        <Button
          variant="contained"
          onClick={handleExport}
          disabled={exporting || !folder || displayCount === 0}
          startIcon={exporting ? <CircularProgress size={18} color="inherit" /> : <DownloadIcon />}
          sx={{
            fontWeight: 700,
            borderRadius: 2,
            backgroundColor: PALETTE_COLORS.primary,
            color: '#1a1e24',
          }}
        >
          {exporting ? 'Gerando PDF...' : 'Gerar e Baixar PDF'}
        </Button>
      </DialogActions>
    </Dialog>
  );
};
