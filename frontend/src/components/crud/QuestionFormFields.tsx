import React, { useRef, useState } from 'react';
import {
  Box,
  Stack,
  TextField,
  Typography,
  Button,
  IconButton,
  Chip,
  Paper,
  Radio,
  FormControlLabel,
  Tooltip,
  FormControl,
  InputLabel,
  Select,
  MenuItem,
  Switch,
  FormHelperText,
} from '@mui/material';
import CloudUploadOutlinedIcon from '@mui/icons-material/CloudUploadOutlined';
import DeleteOutlineIcon from '@mui/icons-material/DeleteOutline';
import ImageIcon from '@mui/icons-material/Image';
import AddIcon from '@mui/icons-material/Add';
import MenuBookIcon from '@mui/icons-material/MenuBook';
import CloseIcon from '@mui/icons-material/Close';
import { Area, Origin, Subject, Test } from '../../types';
import { PALETTE_COLORS } from '../../theme/theme';
import { ZoomableImage } from '../common/ZoomableImage';
import { FormattedText } from '../common/FormattedText';
import {
  FormAlternative,
  extractImagesFromDataTransfer,
  processImageFiles,
} from '../../utils/questionFormUtils';

export interface QuestionMetadataProps {
  year: number | '';
  onYearChange: (val: number | '') => void;
  originId: number | '';
  onOriginChange: (val: number | '') => void;
  origins: Origin[];
  areaId: number | '';
  onAreaChange: (val: number | '') => void;
  areas: Area[];
  subjectId: number | '';
  onSubjectChange: (val: number | '') => void;
  subjects: Subject[];
  testId: number | '';
  onTestChange: (val: number | '') => void;
  tests: Test[];
  isPublic: boolean;
  onIsPublicChange: (val: boolean) => void;
  isAdmin?: boolean;
}

export interface QuestionFormFieldsProps {
  // Identificador da questão
  identifier: string;
  onIdentifierChange: (val: string) => void;
  identifierError?: boolean;
  identifierHelperText?: string;
  showIdentifier?: boolean;
  identifierPlaceholder?: string;

  // Enunciado
  enunciado: string;
  onEnunciadoChange: (val: string) => void;

  // Imagens do Enunciado
  images: string[];
  onImagesChange: (updater: string[] | ((prev: string[]) => string[])) => void;

  // Alternativas
  hideAlternatives?: boolean;
  alternatives: FormAlternative[];
  onAlternativesChange: (updater: FormAlternative[] | ((prev: FormAlternative[]) => FormAlternative[])) => void;

  // Alternativa Correta & Anulada
  correctAltIndex: number;
  onCorrectAltIndexChange: (idx: number) => void;
  isAnnulled?: boolean;
  onIsAnnulledChange?: (annulled: boolean) => void;
  showAnnulledSwitch?: boolean;

  // Referência Textual (opcional)
  textualReferences?: { id?: number; title?: string; content?: string }[];
  textualReferenceValue?: number | string | null;
  onTextualReferenceChange?: (val: number | null) => void;
  textualReferenceValues?: number[];
  onTextualReferencesChange?: (vals: number[]) => void;

  // Metadados adicionais
  metadata?: QuestionMetadataProps;
  showMetadata?: boolean;
}

export const QuestionFormFields: React.FC<QuestionFormFieldsProps> = ({
  identifier,
  onIdentifierChange,
  identifierError = false,
  identifierHelperText = '',
  showIdentifier = true,
  identifierPlaceholder = 'ex: Q-101',

  enunciado,
  onEnunciadoChange,

  images = [],
  onImagesChange,

  hideAlternatives = false,
  alternatives = [],
  onAlternativesChange,

  correctAltIndex = 0,
  onCorrectAltIndexChange,

  isAnnulled = false,
  onIsAnnulledChange,
  showAnnulledSwitch = false,

  textualReferences = [],
  textualReferenceValue = null,
  onTextualReferenceChange,
  textualReferenceValues,
  onTextualReferencesChange,

  metadata,
  showMetadata = false,
}) => {
  // Refs para inputs de imagem
  const questionFileInputRef = useRef<HTMLInputElement>(null);
  const altFileInputRefs = useRef<{ [key: number]: HTMLInputElement | null }>({});

  const [isDraggingQuestion, setIsDraggingQuestion] = useState(false);
  const [draggingAltIndex, setDraggingAltIndex] = useState<number | null>(null);

  // --- Handlers para imagens do enunciado ---
  const handleAddQuestionImages = (files: FileList | File[]) => {
    processImageFiles(files, (newUrls) => {
      onImagesChange((prev) => [...prev, ...newUrls]);
    });
  };

  const handleRemoveQuestionImage = (index: number) => {
    onImagesChange((prev) => prev.filter((_, idx) => idx !== index));
  };

  const handleQuestionPaste = (e: React.ClipboardEvent) => {
    const files = extractImagesFromDataTransfer(e.clipboardData);
    if (files.length > 0) {
      e.preventDefault();
      e.stopPropagation();
      handleAddQuestionImages(files);
    }
  };

  // --- Handlers para alternativas ---
  const handleAltIdentifierChange = (altIndex: number, rawIdentifier: string) => {
    const cleaned = rawIdentifier.slice(0, 10).toUpperCase();
    onAlternativesChange((prev) => {
      const copy = [...prev];
      if (copy[altIndex]) {
        copy[altIndex] = { ...copy[altIndex], identifier: cleaned };
      }
      return copy;
    });
  };

  const handleAltTextChange = (altIndex: number, text: string) => {
    onAlternativesChange((prev) => {
      const copy = [...prev];
      if (copy[altIndex]) {
        copy[altIndex] = { ...copy[altIndex], text };
      }
      return copy;
    });
  };

  const handleAddAltImages = (altIndex: number, files: FileList | File[]) => {
    processImageFiles(files, (newUrls) => {
      onAlternativesChange((prev) => {
        const copy = [...prev];
        if (copy[altIndex]) {
          const currentImgs = copy[altIndex].images || [];
          copy[altIndex] = { ...copy[altIndex], images: [...currentImgs, ...newUrls] };
        }
        return copy;
      });
    });
  };

  const handleRemoveAltImage = (altIndex: number, imgIndex: number) => {
    onAlternativesChange((prev) => {
      const copy = [...prev];
      if (copy[altIndex]) {
        const currentImgs = copy[altIndex].images || [];
        copy[altIndex] = {
          ...copy[altIndex],
          images: currentImgs.filter((_, idx) => idx !== imgIndex),
        };
      }
      return copy;
    });
  };

  const handleAltPaste = (altIndex: number, e: React.ClipboardEvent) => {
    const files = extractImagesFromDataTransfer(e.clipboardData);
    if (files.length > 0) {
      e.preventDefault();
      e.stopPropagation();
      handleAddAltImages(altIndex, files);
    }
  };

  const handleAddAlternative = () => {
    const letters = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ';
    const nextIdentifier = letters[alternatives.length % letters.length] || `Alt ${alternatives.length + 1}`;
    onAlternativesChange((prev) => [
      ...prev,
      { identifier: nextIdentifier, text: '', images: [], isCorrect: false },
    ]);
  };

  const handleRemoveAlternative = (index: number) => {
    if (alternatives.length <= 2) return;
    const updated = alternatives.filter((_, i) => i !== index);
    onAlternativesChange(updated);
    if (correctAltIndex === index) {
      onCorrectAltIndexChange(0);
    } else if (correctAltIndex > index) {
      onCorrectAltIndexChange(correctAltIndex - 1);
    }
  };

  return (
    <Stack spacing={2.5}>
      {/* 1. SEÇÃO DE METADADOS (quando showMetadata for true) */}
      {showMetadata && metadata && (
        <Stack spacing={2}>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            {showIdentifier && (
              <TextField
                label="Identificador da Questão"
                value={identifier}
                onChange={(e) => onIdentifierChange(e.target.value)}
                placeholder={identifierPlaceholder}
                fullWidth
                size="small"
                error={identifierError}
                helperText={identifierHelperText}
              />
            )}
            <TextField
              label="Ano"
              type="number"
              value={metadata.year}
              onChange={(e) => metadata.onYearChange(e.target.value ? Number(e.target.value) : '')}
              fullWidth
              required
              size="small"
            />
          </Stack>

          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            {metadata.isAdmin && (
              <FormControl fullWidth size="small">
                <InputLabel>Banca (Opcional - Admin)</InputLabel>
                <Select
                  value={metadata.originId}
                  label="Banca (Opcional - Admin)"
                  onChange={(e) => metadata.onOriginChange(e.target.value as number)}
                >
                  <MenuItem value="">Nenhuma Banca (Questão Avulsa)</MenuItem>
                  {metadata.origins.map((o) => (
                    <MenuItem key={o.id} value={o.id}>
                      {o.name}
                    </MenuItem>
                  ))}
                </Select>
              </FormControl>
            )}

            <FormControl fullWidth required size="small">
              <InputLabel>Área</InputLabel>
              <Select
                value={metadata.areaId}
                label="Área"
                onChange={(e) => metadata.onAreaChange(e.target.value as number)}
              >
                {metadata.areas.map((a) => (
                  <MenuItem key={a.id} value={a.id}>
                    {a.name}
                  </MenuItem>
                ))}
              </Select>
            </FormControl>

            <FormControl fullWidth size="small" disabled={!metadata.areaId}>
              <InputLabel>Matéria (Opcional)</InputLabel>
              <Select
                value={metadata.subjectId}
                label="Matéria (Opcional)"
                onChange={(e) => metadata.onSubjectChange(e.target.value as number)}
              >
                <MenuItem value="">Nenhuma Matéria</MenuItem>
                {metadata.subjects.map((s) => (
                  <MenuItem key={s.id} value={s.id}>
                    {s.name}
                  </MenuItem>
                ))}
              </Select>
            </FormControl>
          </Stack>

          <FormControl fullWidth size="small">
            <InputLabel>
              {metadata.isAdmin ? 'Prova Vinculada (Opcional)' : 'Minhas Provas Vinculadas (Opcional)'}
            </InputLabel>
            <Select
              value={metadata.testId}
              label={metadata.isAdmin ? 'Prova Vinculada (Opcional)' : 'Minhas Provas Vinculadas (Opcional)'}
              onChange={(e) => metadata.onTestChange(e.target.value as number)}
            >
              <MenuItem value="">Nenhuma Prova (Questão Avulsa)</MenuItem>
              {metadata.tests.map((t) => (
                <MenuItem key={t.id} value={t.id}>
                  {t.name} ({t.year})
                </MenuItem>
              ))}
            </Select>
            {!metadata.isAdmin && metadata.tests.length === 0 && (
              <FormHelperText>
                Você ainda não criou nenhuma prova. Questões criadas ficarão como questões avulsas ou crie uma prova primeiro.
              </FormHelperText>
            )}
          </FormControl>

          {/* Switch de Visibilidade */}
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
                Visibilidade: {metadata.isPublic ? 'Pública' : 'Privada'}
              </Typography>
              <Typography variant="caption" sx={{ color: 'text.secondary' }}>
                {metadata.isPublic
                  ? 'Visível para todos os usuários da plataforma'
                  : 'Visível apenas para você'}
              </Typography>
            </Box>
            <FormControlLabel
              control={
                <Switch
                  checked={metadata.isPublic}
                  onChange={(e) => metadata.onIsPublicChange(e.target.checked)}
                  color="primary"
                />
              }
              label={metadata.isPublic ? 'Pública' : 'Privada'}
              sx={{ m: 0 }}
            />
          </Paper>
        </Stack>
      )}

      {/* Switch de Questão Anulada (quando showAnnulledSwitch for true) */}
      {showAnnulledSwitch && onIsAnnulledChange && (
        <Paper
          elevation={0}
          sx={{
            p: 1.5,
            borderRadius: 1,
            border: '1px solid',
            borderColor: isAnnulled ? PALETTE_COLORS.warning : 'divider',
            backgroundColor: isAnnulled ? 'rgba(255, 152, 0, 0.08)' : 'transparent',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
          }}
        >
          <Box>
            <Typography variant="body2" sx={{ fontWeight: 700, color: isAnnulled ? 'warning.main' : 'text.primary' }}>
              Questão Anulada
            </Typography>
            <Typography variant="caption" sx={{ color: 'text.secondary' }}>
              {isAnnulled
                ? 'Todas as alternativas são corretas e qualquer resposta pontua no simulado'
                : 'Marcar esta questão como anulada pela banca'}
            </Typography>
          </Box>
          <FormControlLabel
            control={
              <Switch
                checked={isAnnulled}
                onChange={(e) => onIsAnnulledChange(e.target.checked)}
                color="warning"
              />
            }
            label={isAnnulled ? 'Anulada' : 'Normal'}
            sx={{ m: 0 }}
          />
        </Paper>
      )}

      {/* 2. IDENTIFICADOR SEPARADO (quando showMetadata for false, ex: no wizard) */}
      {!showMetadata && showIdentifier && (
        <TextField
          label="Número / Identificador da Questão"
          value={identifier}
          onChange={(e) => onIdentifierChange(e.target.value)}
          size="small"
          sx={{ maxWidth: 220 }}
          error={identifierError}
          helperText={identifierHelperText}
          placeholder={identifierPlaceholder}
        />
      )}

      {/* 3. ENUNCIADO DA QUESTÃO */}
      <TextField
        label="Enunciado da Questão"
        value={enunciado}
        onChange={(e) => onEnunciadoChange(e.target.value)}
        onPaste={handleQuestionPaste}
        fullWidth
        required
        multiline
        rows={4}
        size="small"
        placeholder="Digite o enunciado completo da questão (ou cole texto/imagens com Ctrl+V)..."
      />

      {/* 4. SEÇÃO DE INSERÇÃO E PRÉ-VISUALIZAÇÃO DE IMAGENS DO ENUNCIADO */}
      <Box>
        <input
          type="file"
          ref={questionFileInputRef}
          accept="image/*"
          multiple
          style={{ display: 'none' }}
          onClick={(e) => {
            (e.target as HTMLInputElement).value = '';
          }}
          onChange={(e) => {
            if (e.target.files && e.target.files.length > 0) {
              handleAddQuestionImages(e.target.files);
            }
          }}
        />

        {/* Drop & Paste Zone */}
        <Paper
          elevation={0}
          tabIndex={0}
          onPaste={handleQuestionPaste}
          onDragOver={(e) => {
            e.preventDefault();
            setIsDraggingQuestion(true);
          }}
          onDragLeave={() => setIsDraggingQuestion(false)}
          onDrop={(e) => {
            e.preventDefault();
            setIsDraggingQuestion(false);
            if (e.dataTransfer.files && e.dataTransfer.files.length > 0) {
              handleAddQuestionImages(e.dataTransfer.files);
            }
          }}
          onClick={() => questionFileInputRef.current?.click()}
          sx={{
            p: 1.5,
            textAlign: 'center',
            cursor: 'pointer',
            borderRadius: 1,
            border: '2px dashed',
            borderColor: isDraggingQuestion ? PALETTE_COLORS.primary : 'divider',
            backgroundColor: isDraggingQuestion
              ? 'rgba(217, 183, 99, 0.08)'
              : 'rgba(0, 0, 0, 0.02)',
            transition: 'all 0.2s ease',
            '&:hover': {
              borderColor: PALETTE_COLORS.primary,
              backgroundColor: 'rgba(217, 183, 99, 0.05)',
            },
          }}
        >
          <Stack direction="row" spacing={1.5} alignItems="center" justifyContent="center">
            <CloudUploadOutlinedIcon sx={{ color: PALETTE_COLORS.primary, fontSize: 26 }} />
            <Box sx={{ textAlign: 'left' }}>
              <Typography variant="body2" fontWeight={700} sx={{ fontSize: '0.85rem' }}>
                Clique para anexar imagens, arraste arquivos aqui ou cole com{' '}
                <Box component="span" sx={{ color: PALETTE_COLORS.primary }}>
                  Ctrl+V
                </Box>
              </Typography>
              <Typography variant="caption" color="text.secondary">
                Suporta imagens em PNG, JPG, WEBP e colagens diretas da área de transferência
              </Typography>
            </Box>
          </Stack>
        </Paper>

        {/* Galeria de imagens anexadas ao enunciado */}
        {images.length > 0 && (
          <Box
            sx={{
              mt: 1.5,
              p: 1.5,
              border: '1px solid',
              borderColor: 'divider',
              borderRadius: 1,
              bgcolor: 'action.hover',
            }}
          >
            <Typography variant="caption" sx={{ fontWeight: 700, color: 'text.secondary', display: 'block', mb: 1 }}>
              Imagens / Diagramas anexados ao enunciado ({images.length}):
            </Typography>
            <Stack direction="row" spacing={1.5} flexWrap="wrap">
              {images.map((imgUrl, imgIdx) => (
                <Box
                  key={imgIdx}
                  sx={{
                    position: 'relative',
                    display: 'inline-block',
                    borderRadius: 1,
                    overflow: 'hidden',
                    border: '1px solid',
                    borderColor: 'divider',
                    bgcolor: 'background.paper',
                  }}
                >
                  <ZoomableImage
                    src={imgUrl}
                    alt={`Figura ${imgIdx + 1} da Questão ${identifier || ''}`}
                    maxHeight={140}
                    maxWidth={260}
                  />
                  <Chip
                    size="small"
                    label={`Figura ${imgIdx + 1}`}
                    sx={{
                      position: 'absolute',
                      bottom: 6,
                      left: 6,
                      height: 20,
                      fontSize: '0.68rem',
                      fontWeight: 700,
                      backgroundColor: 'rgba(0, 0, 0, 0.7)',
                      color: '#ffffff',
                    }}
                  />
                  <IconButton
                    size="small"
                    onClick={(e) => {
                      e.stopPropagation();
                      handleRemoveQuestionImage(imgIdx);
                    }}
                    sx={{
                      position: 'absolute',
                      top: 4,
                      right: 4,
                      bgcolor: 'rgba(0, 0, 0, 0.65)',
                      color: '#fff',
                      p: 0.4,
                      zIndex: 2,
                      '&:hover': { bgcolor: 'error.main' },
                    }}
                    title="Remover imagem do enunciado"
                  >
                    <CloseIcon sx={{ fontSize: 16 }} />
                  </IconButton>
                </Box>
              ))}
            </Stack>
          </Box>
        )}
      </Box>

      {/* 5. REFERÊNCIA TEXTUAL (se houver opções fornecidas) */}
      {textualReferences && textualReferences.length > 0 && (onTextualReferencesChange || onTextualReferenceChange) && (
        <Box sx={{ mt: 0.5, mb: 0.5 }}>
          {onTextualReferencesChange ? (
            <>
              <FormControl fullWidth size="small">
                <InputLabel>Textos de Apoio / Referências Textuais (Opcional)</InputLabel>
                <Select
                  multiple
                  value={textualReferenceValues || []}
                  label="Textos de Apoio / Referências Textuais (Opcional)"
                  onChange={(e) => {
                    const raw = e.target.value;
                    const list = (Array.isArray(raw) ? raw : [raw])
                      .filter((v) => v !== '' && v !== null && v !== undefined)
                      .map(Number);
                    onTextualReferencesChange(list);
                  }}
                  renderValue={(selected) => {
                    const arr = Array.isArray(selected) ? selected : [];
                    if (arr.length === 0) return <em>Nenhum texto de apoio</em>;
                    return (
                      <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 0.5 }}>
                        {arr.map((val) => {
                          const ref = textualReferences.find((r, idx) => (r.id !== undefined ? r.id : idx) === val) || textualReferences[val];
                          return (
                            <Chip
                              key={val}
                              size="small"
                              icon={<MenuBookIcon sx={{ fontSize: '0.85rem !important' }} />}
                              label={ref?.title || `Texto ${val + 1}`}
                              sx={{ height: 22 }}
                            />
                          );
                        })}
                      </Box>
                    );
                  }}
                >
                  {textualReferences.map((ref, rIdx) => {
                    const itemVal = ref.id !== undefined ? ref.id : rIdx;
                    return (
                      <MenuItem key={itemVal} value={itemVal}>
                        {ref.title || `Texto ${rIdx + 1}`}
                      </MenuItem>
                    );
                  })}
                </Select>
              </FormControl>

              {(textualReferenceValues || []).length > 0 && (
                <Stack spacing={1} sx={{ mt: 1 }}>
                  {(textualReferenceValues || []).map((val) => {
                    const ref = textualReferences.find((r, idx) => (r.id !== undefined ? r.id : idx) === val) || textualReferences[val];
                    if (!ref) return null;
                    return (
                      <Paper key={val} variant="outlined" sx={{ p: 1.5, bgcolor: 'action.hover', borderRadius: 1 }}>
                        <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 0.75 }}>
                          <MenuBookIcon fontSize="small" color="primary" />
                          <Typography variant="subtitle2" sx={{ fontWeight: 700 }}>
                            {ref.title || `Texto ${val + 1}`}
                          </Typography>
                        </Stack>
                        {ref.content && (
                          <Box sx={{ maxHeight: 240, overflowY: 'auto' }}>
                            <FormattedText text={ref.content} fontSize="0.85rem" lineHeight={1.55} />
                          </Box>
                        )}
                      </Paper>
                    );
                  })}
                </Stack>
              )}
            </>
          ) : (
            <>
              <FormControl fullWidth size="small">
                <InputLabel>Texto de Apoio / Referência Textual (Opcional)</InputLabel>
                <Select
                  value={textualReferenceValue !== undefined && textualReferenceValue !== null ? textualReferenceValue : ''}
                  label="Texto de Apoio / Referência Textual (Opcional)"
                  onChange={(e) => {
                    const val = e.target.value;
                    onTextualReferenceChange!(val === '' ? null : Number(val));
                  }}
                >
                  <MenuItem value="">
                    <em>Nenhum texto de apoio</em>
                  </MenuItem>
                  {textualReferences.map((ref, rIdx) => (
                    <MenuItem key={ref.id || rIdx} value={ref.id !== undefined ? ref.id : rIdx}>
                      {ref.title || `Texto ${rIdx + 1}`}
                    </MenuItem>
                  ))}
                </Select>
              </FormControl>
              {textualReferenceValue !== null && textualReferenceValue !== undefined && textualReferences[Number(textualReferenceValue)] && (
                <Paper variant="outlined" sx={{ p: 1.5, mt: 1, bgcolor: 'action.hover', borderRadius: 1 }}>
                  <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 0.75 }}>
                    <MenuBookIcon fontSize="small" color="primary" />
                    <Typography variant="subtitle2" sx={{ fontWeight: 700 }}>
                      {textualReferences[Number(textualReferenceValue)].title || `Texto ${Number(textualReferenceValue) + 1}`}
                    </Typography>
                  </Stack>
                  {textualReferences[Number(textualReferenceValue)].content && (
                    <Box sx={{ maxHeight: 240, overflowY: 'auto' }}>
                      <FormattedText
                        text={textualReferences[Number(textualReferenceValue)].content || ''}
                        fontSize="0.85rem"
                        lineHeight={1.55}
                      />
                    </Box>
                  )}
                </Paper>
              )}
            </>
          )}
        </Box>
      )}

      {/* 6. SEÇÃO DE ALTERNATIVAS DA QUESTÃO */}
      {!hideAlternatives && (() => {
        const altIdCounts: Record<string, number> = {};
        alternatives.forEach((a) => {
          const norm = (a.identifier || '').trim().toUpperCase();
          if (norm) {
            altIdCounts[norm] = (altIdCounts[norm] || 0) + 1;
          }
        });
        const duplicateAltIds = Object.keys(altIdCounts).filter((k) => altIdCounts[k] > 1);
        const hasEmptyAltId = alternatives.some((a) => !(a.identifier || '').trim());

        return (
      <Box>
        <Typography variant="subtitle2" sx={{ fontWeight: 800, mb: 1 }}>
          ALTERNATIVAS DA QUESTÃO{' '}
          {isAnnulled
            ? '(Questão Anulada: todas pontuam)'
            : '(Mínimo de 2 alternativas. Selecione a opção correta no botão de rádio):'}
        </Typography>

        <Stack spacing={1.5}>
          {alternatives.map((alt, aIndex) => {
            const isCorrect = !isAnnulled && correctAltIndex === aIndex;
            const isDraggingThis = draggingAltIndex === aIndex;
            const normAltId = (alt.identifier || '').trim().toUpperCase();
            const isAltIdEmpty = !normAltId;
            const isAltIdDuplicate = Boolean(normAltId && altIdCounts[normAltId] > 1);
            const hasAltIdError = isAltIdEmpty || isAltIdDuplicate;

            return (
              <Paper
                key={aIndex}
                variant="outlined"
                sx={{
                  p: 1.25,
                  borderRadius: 1,
                  borderColor: hasAltIdError
                    ? 'error.main'
                    : isAnnulled
                    ? PALETTE_COLORS.warning
                    : isCorrect
                    ? PALETTE_COLORS.success
                    : isDraggingThis
                    ? PALETTE_COLORS.primary
                    : 'divider',
                  backgroundColor: hasAltIdError
                    ? 'rgba(244, 67, 54, 0.05)'
                    : isAnnulled
                    ? 'rgba(255, 152, 0, 0.05)'
                    : isCorrect
                    ? 'rgba(75, 241, 81, 0.08)'
                    : isDraggingThis
                    ? 'rgba(217, 183, 99, 0.06)'
                    : 'background.paper',
                  transition: 'all 0.2s ease',
                  '&:focus-within': {
                    borderColor: hasAltIdError
                      ? 'error.main'
                      : isAnnulled
                      ? PALETTE_COLORS.warning
                      : isCorrect
                      ? PALETTE_COLORS.success
                      : PALETTE_COLORS.primary,
                  },
                }}
                onDragOver={(e) => {
                  e.preventDefault();
                  e.stopPropagation();
                  setDraggingAltIndex(aIndex);
                }}
                onDragLeave={() => {
                  if (draggingAltIndex === aIndex) setDraggingAltIndex(null);
                }}
                onDrop={(e) => {
                  e.preventDefault();
                  e.stopPropagation();
                  setDraggingAltIndex(null);
                  if (e.dataTransfer.files && e.dataTransfer.files.length > 0) {
                    handleAddAltImages(aIndex, e.dataTransfer.files);
                  }
                }}
              >
                {/* Linha Principal da Alternativa */}
                <Stack direction="row" spacing={1} alignItems="center">
                  {/* Radio de seleção da correta */}
                  <Radio
                    size="small"
                    color="success"
                    checked={isCorrect}
                    disabled={isAnnulled}
                    onChange={() => onCorrectAltIndexChange(aIndex)}
                    title={isAnnulled ? 'Questão anulada' : `Marcar alternativa ${alt.identifier} como correta`}
                    sx={{ p: 0.5 }}
                  />

                  {/* Identificador Editável da Alternativa */}
                  <Tooltip
                    title={
                      isAltIdEmpty
                        ? 'Informe o identificador da alternativa (ex: A, B, C)'
                        : isAltIdDuplicate
                        ? `Identificador "${normAltId}" repetido nesta questão`
                        : 'Clique para editar o identificador da alternativa'
                    }
                  >
                    <TextField
                      value={alt.identifier}
                      onChange={(e) => handleAltIdentifierChange(aIndex, e.target.value)}
                      size="small"
                      error={hasAltIdError}
                      placeholder="A"
                      inputProps={{
                        maxLength: 10,
                        'aria-label': `Identificador da alternativa ${aIndex + 1}`,
                        style: {
                          textAlign: 'center',
                          fontWeight: 700,
                          padding: '6px 4px',
                        },
                      }}
                      sx={{
                        width: 64,
                        flexShrink: 0,
                        '& .MuiOutlinedInput-root': {
                          backgroundColor: hasAltIdError
                            ? 'rgba(244, 67, 54, 0.08)'
                            : isCorrect
                            ? 'rgba(75, 241, 81, 0.16)'
                            : undefined,
                        },
                      }}
                    />
                  </Tooltip>

                  {/* Input de Texto */}
                  <TextField
                    value={alt.text}
                    onChange={(e) => handleAltTextChange(aIndex, e.target.value)}
                    onPaste={(e) => handleAltPaste(aIndex, e)}
                    placeholder={`Texto da alternativa ${alt.identifier || aIndex + 1} (ou cole imagem com Ctrl+V)`}
                    size="small"
                    fullWidth
                  />

                  {/* Input de Arquivo Oculto para a Alternativa */}
                  <input
                    type="file"
                    accept="image/*"
                    multiple
                    ref={(el) => {
                      altFileInputRefs.current[aIndex] = el;
                    }}
                    style={{ display: 'none' }}
                    onClick={(e) => {
                      (e.target as HTMLInputElement).value = '';
                    }}
                    onChange={(e) => {
                      if (e.target.files && e.target.files.length > 0) {
                        handleAddAltImages(aIndex, e.target.files);
                      }
                    }}
                  />

                  {/* Botão de Anexar Imagem */}
                  <Tooltip title="Anexar imagem à alternativa (ou cole com Ctrl+V)">
                    <IconButton
                      size="small"
                      color={alt.images && alt.images.length > 0 ? 'primary' : 'default'}
                      onClick={() => {
                        altFileInputRefs.current[aIndex]?.click();
                      }}
                    >
                      <ImageIcon fontSize="small" />
                    </IconButton>
                  </Tooltip>

                  {/* Botão de Remover Alternativa */}
                  <Tooltip title="Remover alternativa">
                    <span>
                      <IconButton
                        size="small"
                        color="error"
                        disabled={alternatives.length <= 2}
                        onClick={() => handleRemoveAlternative(aIndex)}
                      >
                        <DeleteOutlineIcon fontSize="small" />
                      </IconButton>
                    </span>
                  </Tooltip>
                </Stack>

                {/* Galeria de Imagens da Alternativa */}
                {alt.images && alt.images.length > 0 && (
                  <Box sx={{ mt: 1, pl: 5 }}>
                    <Stack direction="row" spacing={1} flexWrap="wrap">
                      {alt.images.map((imgUrl, imgIdx) => (
                        <Box
                          key={imgIdx}
                          sx={{
                            position: 'relative',
                            display: 'inline-block',
                            borderRadius: 1,
                            overflow: 'hidden',
                            border: '1px solid',
                            borderColor: 'divider',
                            bgcolor: 'background.default',
                          }}
                        >
                          <ZoomableImage
                            src={imgUrl}
                            alt={`Figura ${imgIdx + 1} da Alternativa ${alt.identifier}`}
                            maxHeight={80}
                            maxWidth={160}
                          />
                          <IconButton
                            size="small"
                            onClick={() => handleRemoveAltImage(aIndex, imgIdx)}
                            sx={{
                              position: 'absolute',
                              top: 2,
                              right: 2,
                              bgcolor: 'rgba(0, 0, 0, 0.65)',
                              color: '#fff',
                              p: 0.3,
                              zIndex: 2,
                              '&:hover': { bgcolor: 'error.main' },
                            }}
                            title="Remover imagem da alternativa"
                          >
                            <CloseIcon sx={{ fontSize: 14 }} />
                          </IconButton>
                        </Box>
                      ))}
                    </Stack>
                  </Box>
                )}
              </Paper>
            );
          })}
        </Stack>

        {(duplicateAltIds.length > 0 || hasEmptyAltId) && (
          <Typography variant="caption" color="error" sx={{ display: 'block', mt: 1, fontWeight: 600 }}>
            {duplicateAltIds.length > 0
              ? `Existem identificadores de alternativas repetidos (${duplicateAltIds.join(', ')}). Edite os identificadores para que sejam únicos.`
              : 'Todas as alternativas devem possuir um identificador preenchido.'}
          </Typography>
        )}

        <Button
          startIcon={<AddIcon />}
          onClick={handleAddAlternative}
          sx={{ alignSelf: 'flex-start', fontWeight: 700, mt: 1.5 }}
          size="small"
        >
          Adicionar Alternativa
        </Button>
      </Box>
        );
      })()}
    </Stack>
  );
};
